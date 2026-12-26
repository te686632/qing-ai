# 后端（Python 标准库，零依赖）v2 多模型

## 启动
```bash
# 智谱 GLM（open.bigmodel.cn 创建，免费模型 glm-4.7-flash）
export ZHIPU_API_KEY=你的智谱Key
# 豆包 / DeepSeek（火山方舟 console.volcengine.com/ark 创建，一个 Key 通用）
export ARK_API_KEY=你的火山方舟Key

python3 server.py   # 默认 8000 端口，启动时会打印每个模型是否配了 Key
```

只配一个 Key 也能跑：没配 Key 的模型被选中时返回明确错误，其他模型正常。
Windows PowerShell：`$env:ZHIPU_API_KEY="你的Key"`，其余相同。

## 接口
- `GET /health` → `{"status":"ok","model":"glm-4.7-flash","has_key":true,"default_model":"glm","models":[...]}`
- `GET /models` → `{"models":[{"id":"glm","label":"智谱 GLM","model":"glm-4.7-flash","has_key":true},{"id":"doubao",...},{"id":"deepseek",...}],"default":"glm"}`
- `POST /chat`，请求体 `{"message":"你好","model":"glm","history":[{"role":"user","content":"..."}]}` → `{"reply":"...","model":"glm"}`
  - `model` 可选 `glm`（默认）/ `doubao` / `deepseek`，传错返回 400 并列出可选值
  - 没配对应 Key 返回 500 并指明缺哪个环境变量
- 支持 CORS。

## 模型对应关系
| model 参数 | 模型 | 上游接口 | 环境变量 |
|---|---|---|---|
| `glm` | glm-4.7-flash（永久免费） | open.bigmodel.cn | `ZHIPU_API_KEY` |
| `doubao` | doubao-seed-2-1-lite-260915 | ark.cn-beijing.volces.com/api/v3 | `ARK_API_KEY` |
| `deepseek` | deepseek-v4-1-flash-261214 | ark.cn-beijing.volces.com/api/v3 | `ARK_API_KEY` |

## 测试
```bash
python3 test_server.py   # 8 个冒烟用例，不调真实 API
curl http://127.0.0.1:8000/models
curl -X POST http://127.0.0.1:8000/chat -H "Content-Type: application/json" -d '{"message":"用一句话介绍你自己","model":"doubao","history":[]}'
```

## 可选环境变量
- `PORT`：端口，默认 8000
- `GLM_MODEL` / `DOUBAO_MODEL` / `DEEPSEEK_MODEL`：覆盖默认模型名
- `SYSTEM_PROMPT`：系统提示词

## 部署到服务器
把 `server.py` 传到服务器（如 Altare 免费服务器），设好两个 Key 后用 `nohup python3 server.py &` 或 systemd/cron 保活。注意云服务器要在安全组/防火墙放行端口；正式对外建议加 HTTPS 反向代理。
