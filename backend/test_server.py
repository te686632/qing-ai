#!/usr/bin/env python3
"""Smoke tests for server.py v2. Run: python3 test_server.py

Tests /health, /models, CORS, missing-key errors for each model,
unknown-model validation. Does NOT call real APIs (no keys needed).
"""

import json
import os
import threading
import unittest
import urllib.error
import urllib.request
from http.server import ThreadingHTTPServer

os.environ.pop("ZHIPU_API_KEY", None)  # ensure no-key paths
os.environ.pop("ARK_API_KEY", None)

import server  # noqa: E402


class SmokeTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.httpd = ThreadingHTTPServer(("127.0.0.1", 0), server.Handler)
        cls.port = cls.httpd.server_address[1]
        cls.thread = threading.Thread(target=cls.httpd.serve_forever, daemon=True)
        cls.thread.start()

    @classmethod
    def tearDownClass(cls):
        cls.httpd.shutdown()

    def _request(self, method, path, body=None):
        url = f"http://127.0.0.1:{self.port}{path}"
        data = json.dumps(body).encode() if body is not None else None
        req = urllib.request.Request(
            url, data=data, method=method,
            headers={"Content-Type": "application/json"},
        )
        try:
            with urllib.request.urlopen(req, timeout=5) as resp:
                return resp.status, dict(resp.headers), json.loads(resp.read() or b"{}")
        except urllib.error.HTTPError as exc:
            return exc.code, dict(exc.headers), json.loads(exc.read() or b"{}")

    def test_health(self):
        status, headers, body = self._request("GET", "/health")
        self.assertEqual(status, 200)
        self.assertEqual(body["status"], "ok")
        self.assertEqual(body["model"], "glm-4.7-flash")
        self.assertFalse(body["has_key"])
        self.assertEqual(body["default_model"], "glm")
        self.assertEqual([m["id"] for m in body["models"]],
                         ["glm", "doubao", "deepseek"])
        self.assertEqual(headers.get("Access-Control-Allow-Origin"), "*")

    def test_models(self):
        status, _, body = self._request("GET", "/models")
        self.assertEqual(status, 200)
        self.assertEqual(body["default"], "glm")
        by_id = {m["id"]: m for m in body["models"]}
        self.assertEqual(by_id["glm"]["model"], "glm-4.7-flash")
        self.assertEqual(by_id["doubao"]["model"], "doubao-seed-2-1-lite-260915")
        self.assertEqual(by_id["deepseek"]["model"], "deepseek-v4-1-flash-261214")
        for m in body["models"]:
            self.assertFalse(m["has_key"])  # no keys in test env

    def test_chat_default_model_without_key(self):
        status, _, body = self._request(
            "POST", "/chat", {"message": "你好", "history": []})
        self.assertEqual(status, 500)
        self.assertIn("ZHIPU_API_KEY", body["error"])
        self.assertEqual(body["model"], "glm")

    def test_chat_doubao_without_key(self):
        status, _, body = self._request(
            "POST", "/chat", {"message": "你好", "model": "doubao", "history": []})
        self.assertEqual(status, 500)
        self.assertIn("ARK_API_KEY", body["error"])
        self.assertEqual(body["model"], "doubao")

    def test_chat_deepseek_without_key(self):
        status, _, body = self._request(
            "POST", "/chat", {"message": "你好", "model": "deepseek", "history": []})
        self.assertEqual(status, 500)
        self.assertIn("ARK_API_KEY", body["error"])
        self.assertEqual(body["model"], "deepseek")

    def test_chat_unknown_model(self):
        status, _, body = self._request(
            "POST", "/chat", {"message": "你好", "model": "gpt-99"})
        self.assertEqual(status, 400)
        self.assertIn("unknown model", body["error"])

    def test_chat_empty_message(self):
        status, _, body = self._request("POST", "/chat", {"message": "  "})
        self.assertEqual(status, 400)
        self.assertIn("message", body["error"])

    def test_not_found(self):
        status, _, _ = self._request("GET", "/nope")
        self.assertEqual(status, 404)


if __name__ == "__main__":
    unittest.main(verbosity=2)
