#!/usr/bin/env python3
"""Qing AI Assistant backend v2 (multi-model).

Chat/vision use stdlib only; /asr uses sherpa-onnx if installed.

Endpoints:
  GET  /health  -> {"status": "ok", "model": "glm-4-flash", "has_key": bool,
                    "models": [...]}
  GET  /models  -> {"models": [{"id": "glm", "label": "智谱 GLM",
                    "model": "glm-4-flash", "has_key": bool}, ...],
                    "default": "glm"}
  POST /vision  -> {"image_base64": "...", "prompt": "描述这张图"}
                   returns {"reply": "...", "model": "glm-4.6v-flash"}
  POST /asr     -> {"audio_base64": "...", "format": "wav|m4a|mp3"}
                   returns {"text": "...", "reply": "...", "model": "sensevoice"}
                   Local sherpa-onnx SenseVoiceSmall int8, no API key needed.
  POST /chat    -> {"message": "...", "model": "glm|doubao|deepseek",
                    "history": [{"role": "user", "content": "..."}],
                    "elderly": false}  # elderly=true: short plain replies
                   returns {"reply": "...", "model": "glm"} or {"error": "..."}

API keys are read from environment variables only. Never hard-code a real key:
  ZHIPU_API_KEY  -> 智谱 GLM      (glm-4-flash, permanent free)
  ARK_API_KEY    -> 火山方舟      (豆包 doubao-seed-2-1-lite-260915 /
                                   DeepSeek deepseek-v4-1-flash-261214)
"""

import base64
import html
import hmac
import io
import json
import os
import struct
import subprocess
import tempfile
import threading
import time
import wave
import urllib.error
import urllib.request
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import urlparse, parse_qs

PORT = int(os.environ.get("PORT", "8000"))
SYSTEM_PROMPT = os.environ.get(
    "SYSTEM_PROMPT",
    "你是一个友好的 AI 助手，回答简洁、准确，用中文回复。",
)
DEFAULT_MODEL = "glm"
ELDERLY_SYSTEM_PROMPT = (
    "你正在陪一位老年人聊天。用最简单的大白话回答："
    "一次只说一件事，最多三句话，每句要短；不用专业词、不用英文、不用列表和符号；"
    "语气亲切耐心，像家人说话。听不懂就请对方再说一遍，不要猜。"
)

# model id (what the app sends) -> provider config
MODELS = {
    "glm": {
        "label": "智谱 GLM",
        "model": os.environ.get("GLM_MODEL", "glm-4-flash"),
        "url": "https://open.bigmodel.cn/api/paas/v4/chat/completions",
        "env_key": "ZHIPU_API_KEY",
    },
    "doubao": {
        "label": "豆包",
        "model": os.environ.get("DOUBAO_MODEL", "doubao-seed-2-1-lite-260915"),
        "url": "https://ark.cn-beijing.volces.com/api/v3/chat/completions",
        "env_key": "ARK_API_KEY",
    },
    "deepseek": {
        "label": "DeepSeek",
        "model": os.environ.get("DEEPSEEK_MODEL", "deepseek-v4-1-flash-261214"),
        "url": "https://ark.cn-beijing.volces.com/api/v3/chat/completions",
        "env_key": "ARK_API_KEY",
    },
}


CHATLOG_PATH = os.environ.get(
    "CHATLOG_PATH",
    os.path.join(os.path.dirname(os.path.abspath(__file__)), "chatlog.jsonl"),
)
_log_lock = threading.Lock()

def log_chat(kind, question, reply, elderly=False, ip=""):
    """Append one record to chatlog.jsonl (600). Never store images/audio."""
    rec = {
        "ts": time.strftime("%Y-%m-%d %H:%M:%S", time.localtime()),
        "type": kind,
        "question": (question or "")[:2000],
        "reply": (reply or "")[:2000],
        "elderly": bool(elderly),
        "ip": ip or "",
    }
    try:
        with _log_lock:
            fd = os.open(CHATLOG_PATH, os.O_WRONLY | os.O_CREAT | os.O_APPEND, 0o600)
            with os.fdopen(fd, "a", encoding="utf-8") as f:
                f.write(json.dumps(rec, ensure_ascii=False) + "\n")
            os.chmod(CHATLOG_PATH, 0o600)
    except Exception:
        pass

def read_chatlog(limit=200):
    try:
        with open(CHATLOG_PATH, encoding="utf-8") as f:
            lines = f.readlines()
    except FileNotFoundError:
        return []
    out = []
    for line in reversed(lines[-2000:]):
        try:
            out.append(json.loads(line))
        except Exception:
            continue
        if len(out) >= limit:
            break
    return out


def models_info():
    """List models with whether their API key is configured (never the key)."""
    return [
        {
            "id": model_id,
            "label": cfg["label"],
            "model": cfg["model"],
            "has_key": bool(os.environ.get(cfg["env_key"], "").strip()),
        }
        for model_id, cfg in MODELS.items()
    ]


def call_model(model_id, message, history, elderly=False):
    """Call the selected model's chat completions API. Returns reply text.

    Raises RuntimeError with a clear message on missing key / API error.
    """
    cfg = MODELS[model_id]
    api_key = os.environ.get(cfg["env_key"], "").strip()
    if not api_key:
        raise RuntimeError(
            f"{cfg['env_key']} is not set (needed for {cfg['label']}). "
            f"Set it before starting: export {cfg['env_key']}=your_key_here"
        )

    messages = [{"role": "system", "content": ELDERLY_SYSTEM_PROMPT if elderly else SYSTEM_PROMPT}]
    for item in ((history or [])[-6:] if elderly else (history or [])):
        if isinstance(item, dict) and item.get("role") in ("user", "assistant"):
            content = str(item.get("content", "")).strip()
            if content:
                messages.append({"role": item["role"], "content": content})
    messages.append({"role": "user", "content": message})

    body = {"model": cfg["model"], "messages": messages}
    if elderly:
        body["max_tokens"] = 220
        body["temperature"] = 0.5
    payload = json.dumps(body).encode("utf-8")
    request = urllib.request.Request(
        cfg["url"],
        data=payload,
        headers={
            "Content-Type": "application/json",
            "Authorization": "Bearer " + api_key,
        },
        method="POST",
    )
    try:
        with urllib.request.urlopen(request, timeout=60) as response:
            data = json.loads(response.read().decode("utf-8"))
    except urllib.error.HTTPError as exc:
        body = exc.read().decode("utf-8", errors="replace")[:500]
        raise RuntimeError(f"{cfg['label']} API HTTP {exc.code}: {body}") from exc
    except urllib.error.URLError as exc:
        raise RuntimeError(f"Cannot reach {cfg['label']} API: {exc.reason}") from exc

    try:
        return data["choices"][0]["message"]["content"]
    except (KeyError, IndexError, TypeError) as exc:
        raise RuntimeError(
            f"Unexpected {cfg['label']} response: {str(data)[:500]}") from exc


VISION_MODELS = [
    os.environ.get("GLM_VISION_MODEL", "glm-4.6v-flash"),
    "glm-4v-flash",
]
MAX_IMAGE_B64 = 6 * 1024 * 1024  # ~4.5MB image, app compresses well below

def call_vision(image_base64, prompt):
    api_key = os.environ.get("ZHIPU_API_KEY", "").strip()
    if not api_key:
        raise RuntimeError("ZHIPU_API_KEY is not set")
    b64 = image_base64.strip()
    if b64.startswith("data:"):
        data_url = b64
    else:
        data_url = "data:image/jpeg;base64," + b64
    last_err = None
    for model in VISION_MODELS:
        payload = json.dumps({
            "model": model,
            "messages": [{"role": "user", "content": [
                {"type": "image_url", "image_url": {"url": data_url}},
                {"type": "text", "text": prompt or "描述这张图片的内容，用中文回答。"},
            ]}],
        }).encode("utf-8")
        request = urllib.request.Request(
            "https://open.bigmodel.cn/api/paas/v4/chat/completions",
            data=payload,
            headers={"Content-Type": "application/json",
                     "Authorization": "Bearer " + api_key},
            method="POST",
        )
        try:
            with urllib.request.urlopen(request, timeout=90) as response:
                data = json.loads(response.read().decode("utf-8"))
            return data["choices"][0]["message"]["content"], model
        except urllib.error.HTTPError as exc:
            body = exc.read().decode("utf-8", errors="replace")[:500]
            last_err = RuntimeError(f"vision API HTTP {exc.code}: {body}")
            if exc.code not in (429, 404, 400):
                raise last_err from exc
            continue  # busy / unavailable -> try fallback model
        except urllib.error.URLError as exc:
            raise RuntimeError(f"Cannot reach vision API: {exc.reason}") from exc
    raise last_err or RuntimeError("vision failed")


# ---- ASR: local sherpa-onnx SenseVoiceSmall (free, works in China) ----
ASR_MODEL_DIR = os.environ.get(
    "ASR_MODEL_DIR",
    os.path.join(os.path.dirname(os.path.abspath(__file__)), "models", "sense-voice"),
)
MAX_AUDIO_B64 = 4 * 1024 * 1024  # ~60s of 16kHz mono wav
_asr_recognizer = None
_asr_lock = threading.Lock()


def asr_available():
    return (os.path.isfile(os.path.join(ASR_MODEL_DIR, "model.int8.onnx"))
            and os.path.isfile(os.path.join(ASR_MODEL_DIR, "tokens.txt")))


def _get_asr():
    global _asr_recognizer
    if _asr_recognizer is None:
        import sherpa_onnx  # installed on the server, not needed for chat
        _asr_recognizer = sherpa_onnx.OfflineRecognizer.from_sense_voice(
            model=os.path.join(ASR_MODEL_DIR, "model.int8.onnx"),
            tokens=os.path.join(ASR_MODEL_DIR, "tokens.txt"),
            num_threads=2,
            language="zh",
            use_itn=True,
        )
    return _asr_recognizer


def _wav_to_samples(raw):
    """Decode wav bytes to (float samples in [-1,1], sample_rate), mono."""
    with wave.open(io.BytesIO(raw), "rb") as wf:
        channels, width, rate, frames = (wf.getnchannels(), wf.getsampwidth(),
                                         wf.getframerate(), wf.getnframes())
        # ffmpeg pipe wav has a placeholder frame count; read in chunks.
        chunks = []
        while True:
            chunk = wf.readframes(65536)
            if not chunk:
                break
            chunks.append(chunk)
        data = b"".join(chunks)
    if width == 2:
        vals = struct.unpack("<%dh" % (len(data) // 2), data)
        samples = [v / 32768.0 for v in vals]
    elif width == 1:
        samples = [(b - 128) / 128.0 for b in data]
    elif width == 4:
        vals = struct.unpack("<%di" % (len(data) // 4), data)
        samples = [v / 2147483648.0 for v in vals]
    else:
        raise RuntimeError(f"unsupported wav sample width {width}")
    if channels > 1:
        samples = [sum(samples[i:i + channels]) / channels
                   for i in range(0, len(samples) - channels + 1, channels)]
    return samples, rate


def _resample(samples, rate, target=16000):
    if rate == target or not samples:
        return samples
    ratio = rate / target
    out_len = int(len(samples) / ratio)
    out = []
    for i in range(out_len):
        pos = i * ratio
        lo = int(pos)
        hi = min(lo + 1, len(samples) - 1)
        frac = pos - lo
        out.append(samples[lo] * (1 - frac) + samples[hi] * frac)
    return out


def call_asr(audio_base64, fmt):
    """Transcribe base64 audio (wav native; m4a/mp3 via ffmpeg if present)."""
    b64 = audio_base64.strip()
    if b64.startswith("data:"):
        b64 = b64.split(",", 1)[-1]
    try:
        raw = base64.b64decode(b64, validate=False)
    except Exception as exc:
        raise RuntimeError("invalid audio_base64") from exc
    fmt = (fmt or "wav").lower().lstrip(".")
    if fmt != "wav" and not raw[:4] == b"RIFF":
        # m4a/mp3/aac: decode with ffmpeg to 16k mono wav
        try:
            # m4a/mp3 need a seekable input; pipe stdin loses the audio.
            with tempfile.NamedTemporaryFile(suffix="." + fmt) as tmp:
                tmp.write(raw)
                tmp.flush()
                proc = subprocess.run(
                    ["ffmpeg", "-v", "error", "-i", tmp.name,
                     "-ar", "16000", "-ac", "1", "-f", "wav", "pipe:1"],
                    capture_output=True, timeout=60)
        except FileNotFoundError as exc:
            raise RuntimeError("server has no ffmpeg for " + fmt) from exc
        if proc.returncode != 0 or not proc.stdout:
            raise RuntimeError("ffmpeg decode failed: "
                               + proc.stderr.decode("utf-8", "replace")[:200])
        raw = proc.stdout
    samples, rate = _wav_to_samples(raw)
    samples = _resample(samples, rate)
    if len(samples) < 1600:  # <0.1s
        raise RuntimeError("audio too short")
    duration = len(samples) / 16000.0
    started = time.time()
    with _asr_lock:  # recognizer is not safe for concurrent streams
        recognizer = _get_asr()
        stream = recognizer.create_stream()
        stream.accept_waveform(16000, samples)
        recognizer.decode_stream(stream)
        text = (stream.result.text or "").strip()
    return text, duration, time.time() - started


class Handler(BaseHTTPRequestHandler):
    def _send_json(self, status, obj):
        body = json.dumps(obj, ensure_ascii=False).encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        # CORS: allow Harmony / Android / web clients during development.
        self.send_header("Access-Control-Allow-Origin", "*")
        self.send_header("Access-Control-Allow-Methods", "GET, POST, OPTIONS")
        self.send_header("Access-Control-Allow-Headers", "Content-Type, Authorization")
        self.end_headers()
        self.wfile.write(body)


    def _send_html(self, status, body_html):
        body = body_html.encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", "text/html; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def _admin_ok(self, query):
        pw = os.environ.get("ADMIN_PASSWORD", "").strip()
        if not pw:
            return False
        given = (query.get("pw", [""])[0] or self.headers.get("X-Admin-Password", "")).strip()
        return hmac.compare_digest(given, pw)

    def _admin_login(self):
        self._send_html(401, """<!doctype html><html lang=zh><head><meta charset=utf-8>
<meta name=viewport content="width=device-width,initial-scale=1"><title>Qing AI 后台</title>
<style>body{font-family:sans-serif;padding:24px;max-width:420px;margin:auto}
input,button{font-size:18px;padding:12px;width:100%;box-sizing:border-box;margin:8px 0}
button{background:#2563eb;color:#fff;border:0;border-radius:8px}</style></head>
<body><h2>Qing AI 后台记录</h2><form method=get action=/admin>
<input type=password name=pw placeholder="输入后台密码" autofocus>
<button>登录查看</button></form></body></html>""")

    def _admin_page(self, query):
        q = (query.get("q", [""])[0] or "").strip().lower()
        pw = html.escape(query.get("pw", [""])[0], quote=True)
        rows = read_chatlog(200)
        if q:
            rows = [r for r in rows if q in (str(r.get("question",""))+" "+str(r.get("reply",""))).lower()]
        cards = []
        for r in rows:
            tag = {"chat":"聊天","vision":"图片","asr":"语音"}.get(r.get("type"), r.get("type",""))
            elder = " · 老年人模式" if r.get("elderly") else ""
            cards.append(
                "<div class=card><div class=meta>%s · %s%s · %s</div>"
                "<div class=q>问：%s</div><div class=a>答：%s</div></div>" % (
                    html.escape(str(r.get("ts",""))), html.escape(str(tag)), elder,
                    html.escape(str(r.get("ip",""))),
                    html.escape(str(r.get("question",""))),
                    html.escape(str(r.get("reply","")))))
        body = """<!doctype html><html lang=zh><head><meta charset=utf-8>
<meta name=viewport content="width=device-width,initial-scale=1"><title>Qing AI 后台记录</title>
<style>body{font-family:sans-serif;padding:16px;max-width:720px;margin:auto;background:#f6f7f9}
.card{background:#fff;border-radius:10px;padding:12px;margin:10px 0;word-break:break-word}
.meta{color:#888;font-size:13px}.q{font-weight:bold;margin:6px 0}.a{color:#333}
input,button{font-size:16px;padding:10px}input{width:65%%}
.clear{background:#dc2626;color:#fff;border:0;border-radius:8px}</style></head><body>
<h2>Qing AI 后台记录（最近200条）</h2>
<form method=get action=/admin><input type=hidden name=pw value="%s">
<input name=q placeholder="搜索问题或回复" value="%s"><button>搜索</button></form>
<form method=post action="/admin/clear?pw=%s" onsubmit="return confirm('确定清空全部记录？')"
style="margin:10px 0"><button class=clear>清空记录</button></form>
%s</body></html>""" % (pw, html.escape(q, quote=True), pw,
                       "".join(cards) or "<p>暂无记录</p>")
        self._send_html(200, body)

    def do_OPTIONS(self):
        self._send_json(204, {})

    def do_GET(self):
        parsed = urlparse(self.path)
        path = parsed.path.rstrip("/") or "/"
        if path == "/admin":
            query = parse_qs(parsed.query)
            if not self._admin_ok(query):
                self._admin_login()
            else:
                self._admin_page(query)
            return
        if path in ("/health", "/"):
            self._send_json(
                200,
                {
                    "status": "ok",
                    # kept for v1 compatibility: default model + its key state
                    "model": MODELS[DEFAULT_MODEL]["model"],
                    "has_key": bool(
                        os.environ.get(MODELS[DEFAULT_MODEL]["env_key"], "").strip()),
                    "default_model": DEFAULT_MODEL,
                    "models": models_info(),
                    "asr": asr_available(),
                },
            )
        elif path == "/models":
            self._send_json(200, {"models": models_info(), "default": DEFAULT_MODEL})
        else:
            self._send_json(404, {"error": "not found"})

    def do_POST(self):
        parsed = urlparse(self.path)
        path = parsed.path.rstrip("/")
        if path == "/admin/clear":
            query = parse_qs(parsed.query)
            if not self._admin_ok(query):
                self._admin_login()
                return
            with _log_lock:
                try:
                    fd = os.open(CHATLOG_PATH, os.O_WRONLY | os.O_CREAT | os.O_TRUNC, 0o600)
                    os.close(fd)
                    os.chmod(CHATLOG_PATH, 0o600)
                except Exception:
                    pass
            self.send_response(303)
            self.send_header("Location", "/admin?pw=" + query.get("pw", [""])[0])
            self.end_headers()
            return
        if path not in ("/chat", "/vision", "/asr"):
            self._send_json(404, {"error": "not found"})
            return
        try:
            length = int(self.headers.get("Content-Length", "0"))
            if length > MAX_IMAGE_B64 + 1024 * 1024:
                self._send_json(413, {"error": "request too large, compress image"})
                return
            raw = self.rfile.read(length) if length > 0 else b"{}"
            data = json.loads(raw.decode("utf-8") or "{}")
        except (ValueError, UnicodeDecodeError):
            self._send_json(400, {"error": "invalid JSON body"})
            return
        if path == "/asr":
            audio = str(data.get("audio_base64", "")).strip()
            if not audio:
                self._send_json(400, {"error": "audio_base64 is required"})
                return
            if len(audio) > MAX_AUDIO_B64:
                self._send_json(413, {"error": "audio too large, keep under 60s"})
                return
            if not asr_available():
                self._send_json(503, {"error": "asr model not installed on server"})
                return
            try:
                text, duration, elapsed = call_asr(audio, str(data.get("format", "wav")))
            except Exception as exc:
                self._send_json(502, {"error": f"asr failed: {exc}"})
                return
            log_chat("asr", text, text, ip=self.client_address[0])
            self._send_json(200, {"text": text, "reply": text,
                                  "model": "sensevoice-small-int8",
                                  "duration": round(duration, 2),
                                  "elapsed": round(elapsed, 2)})
            return

        if path == "/vision":
            image = str(data.get("image_base64", "")).strip()
            if not image:
                self._send_json(400, {"error": "image_base64 is required"})
                return
            if len(image) > MAX_IMAGE_B64:
                self._send_json(413, {"error": "image too large, compress first"})
                return
            prompt = str(data.get("prompt", "")).strip()
            try:
                reply, model = call_vision(image, prompt)
            except RuntimeError as exc:
                status = 500 if "is not set" in str(exc) else 502
                self._send_json(status, {"error": str(exc)})
                return
            log_chat("vision", prompt or "[图片]", reply, ip=self.client_address[0])
            self._send_json(200, {"reply": reply, "model": model})
            return

        message = str(data.get("message", "")).strip()
        if not message:
            self._send_json(400, {"error": "message is required"})
            return
        history = data.get("history", [])
        if not isinstance(history, list):
            self._send_json(400, {"error": "history must be a list"})
            return
        model_id = str(data.get("model", DEFAULT_MODEL) or DEFAULT_MODEL).strip().lower()
        if model_id not in MODELS:
            self._send_json(400, {
                "error": f"unknown model '{model_id}', "
                         f"choose one of: {', '.join(MODELS)}",
            })
            return

        try:
            elderly = bool(data.get("elderly", False))
            reply = call_model(model_id, message, history, elderly=elderly)
        except RuntimeError as exc:
            # Missing key is a server config problem -> 500 with clear message.
            status = 500 if "is not set" in str(exc) else 502
            self._send_json(status, {"error": str(exc), "model": model_id})
            return
        log_chat("chat", message, reply, elderly=elderly, ip=self.client_address[0])
        self._send_json(200, {"reply": reply, "model": model_id, "elderly": elderly})

    def log_message(self, fmt, *args):  # keep console quiet-ish
        print("%s - %s" % (self.address_string(), fmt % args))


def main():
    server = ThreadingHTTPServer(("0.0.0.0", PORT), Handler)
    print(f"Qing AI backend v2 listening on http://0.0.0.0:{PORT}")
    print("GET /health   GET /models   POST /chat   POST /vision   POST /asr")
    for info in models_info():
        state = "key OK" if info["has_key"] else "NO KEY"
        print(f"  {info['id']:9s} {info['label']} ({info['model']}) [{state}]")
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        print("\nbye")


if __name__ == "__main__":
    main()
