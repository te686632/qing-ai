# Qing AI 助手（鸿蒙 + 安卓双端作品）

独立开发的双端 AI 助手 App：鸿蒙 ArkTS 版 + 安卓 Kotlin 版，共用一个 Python 标准库后端（零第三方依赖），接入智谱 GLM 免费模型。

## 功能
- AI 聊天（多轮上下文、历史保存、失败重试）
- 图片识别（智谱视觉模型 glm-4.6v-flash）
- 语音输入（App 内录音上传，后端本地 SenseVoice 识别，不依赖谷歌服务；也支持键盘自带语音）
- 老年人简洁模式（大字、大按钮、回复简洁、语音自动发送）
- 触摸玻璃 bubble 反馈（参考 iOS 26 Liquid Glass / ColorOS 17）
- 字体大小设置、专属 LOGO、后台问答记录页（密码保护）

## 快速开始
1. 后端：`cp backend/.env.example backend/.env` 填入自己的智谱 API Key，`python3 backend/server.py`
2. 安卓：把 `MainActivity.kt` 里的 `BACKEND_URL` 改成你的后端地址，用 Android Studio 或 `build-apk.sh` 构建
3. 鸿蒙：DevEco Studio 新建 Empty Ability 工程，覆盖 `Index.ets`，合并权限片段，改 `BACKEND_URL` 后 Run

> 注意：代码里的后端地址是占位符 `https://your-backend.example.com`，API Key 只放环境变量，不要提交到仓库。

## 简历描述
独立开发双端（HarmonyOS ArkTS + Android Kotlin）AI 助手应用，后端 Python 部署于云服务器，接入大模型聊天/视觉 API 与本地语音识别，实现老年人无障碍模式与后台日志管理。

---
## 架构（文字版）

```
┌─────────────────┐     ┌─────────────────┐
│  鸿蒙 App        │     │  安卓 App        │
│  ArkTS / ArkUI   │     │  Kotlin 原生 View │
│  Index.ets       │     │  MainActivity.kt       │
└────────┬────────┘     └────────┬────────┘
         │  POST /chat {message, model:"glm", history}
         └───────────┬───────────┘
                     ▼
         ┌───────────────────────┐
         │  Python 后端 server.py │
         │  标准库零依赖 / CORS    │
         │  Key 只在环境变量里     │
         └───────────┬───────────┘
                     ▼
         ┌───────────────────────┐
         │  智谱 GLM 大模型 API    │
         └───────────────────────┘
```

设计要点：**API Key 不进 App**，只放在后端环境变量。换模型、限流、加缓存都只改后端，双端不用发版。

## 功能清单（v3）
- [x] 双端聊天界面：消息气泡（左右区分）、输入框、发送按钮
- [x] **只接智谱 GLM**：双端请求 `model` 固定 `"glm"`，无模型切换 UI
- [x] **安卓毛玻璃 UI**：渐变光晕背景 + RenderEffect 模糊 + 磨砂卡片/气泡/浮动输入栏
- [x] **本地历史持久化**：鸿蒙 Preferences、安卓 SharedPreferences 保存对话，重启自动恢复；一键清空对话
- [x] **发送失败重试**：失败出现重试条，点重试重发原文，不重复气泡、错误不污染上下文
- [x] 加载状态（鸿蒙 LoadingProgress / 安卓按钮禁用+文案）
- [x] 多轮上下文：history 随请求发送，AI 记得前面聊了什么
- [x] 错误处理：后端没启动、没设 Key、网络失败都有明确提示，不崩溃
- [x] 后端健康检查 `GET /health`、CORS、冒烟测试
- [x] 后端已部署服务器，双端 `BACKEND_URL` 指向服务器地址

## 目录
```
qing-ai-app/
├── backend/    server.py + test_server.py + README
├── harmony/    entry/src/main/ets/pages/Index.ets + README（DevEco 导入步骤）
└── android/    MainActivity.kt + AndroidManifest.xml + build.gradle.snippet + README
```

## 快速开始
1. 后端：`export ZHIPU_API_KEY=你的智谱Key && python3 backend/server.py`（或直接用已部署的服务器后端）
2. 鸿蒙：按 `harmony/README.md` 导入 DevEco Studio，确认 `BACKEND_URL`，Run。
3. 安卓：按 `android/README.md` 导入 Android Studio，确认 `BACKEND_URL`，Run 到真机；或直接装打包好的 APK。

## 简历描述示例
> **AI 助手 App（鸿蒙 + 安卓双端）** — 独立开发
> 使用 ArkTS/ArkUI 开发鸿蒙端、Kotlin 原生 View 开发安卓端，共用 Python 标准库后端接入智谱 GLM 大模型 API；安卓端实现毛玻璃设计（渐变光晕背景 + RenderEffect 高斯模糊 + 磨砂卡片）；实现多轮上下文对话、本地历史持久化（Preferences / SharedPreferences）、发送失败重试与完整错误状态处理；API Key 隔离在后端环境变量，客户端零密钥；后端含健康检查接口与自动化冒烟测试，已部署服务器、双端真机自用演示。

一句话版：独立开发鸿蒙+安卓双端 AI 助手 App，后端 Python 接入智谱 GLM，安卓毛玻璃 UI，本地历史、多轮对话，已真机运行。

## 演示脚本（面试/毕设答辩，约 2 分钟）
1. 打开安卓版，展示毛玻璃界面，发「用一句话介绍你自己」→ AI 回复，指出加载状态。
2. 追问「我刚才问了什么？」→ AI 能答上来，说明多轮上下文 history 的实现。
3. 杀掉 App 重开 → 历史还在，展示本地持久化；点「清空」重置。
4. 切到鸿蒙端发同一问题 → 说明双端共用后端、逻辑复用。
5. 展示代码结构：Key 只在后端环境变量、`/health` 健康检查、冒烟测试跑通。
6. 收尾：讲后续计划（流式输出、多会话）。

## 后续迭代路线
1. **流式输出**（SSE）：AI 边生成边显示，体验接近主流产品。
2. ~~本地历史存储~~ ✅ 已做（Preferences / SharedPreferences）；下一步多会话列表。
3. ~~后端部署上线~~ ✅ 已部署服务器，双端填服务器地址，随时随地能用；下一步 HTTPS。
4. **账号与云同步**：接 Neon 免费 Postgres 存对话，多端同步。
5. **UI 打磨**：Markdown 渲染、代码块高亮、语音输入、深色模式；鸿蒙端同步毛玻璃风格。
6. **上架/开源**：代码推 GitHub（README 放演示视频），安卓打 APK 分享，鸿蒙走应用市场或毕设提交。

## 你需要自己填的
- 自己的智谱 API Key → 后端环境变量 `ZHIPU_API_KEY`（不要写进代码、不要提交 GitHub）
- 后端地址 → 鸿蒙 `Index.ets` 的 `BACKEND_URL`、安卓 `MainActivity.kt` 的 `BACKEND_URL`

## v6（2026-12-26）语音输入 + 图片识别
- 后端新增 `POST /vision`：`{image_base64, prompt}` -> `{reply, model}`，智谱视觉 `glm-4.6v-flash`（免费，实测可用），拥挤时自动切 `glm-4v-flash`；请求体上限约 7MB，图片 base64 上限 6MB。
- 安卓 v6.0（versionCode 6）：输入栏新增「图」「音」按钮。图：系统选图，压缩到最长边 1024px / JPEG 80 后发送，气泡显示图片+问题+识别结果，历史存 `[图片] 问题`。音：系统 SpeechRecognizer 中文识别，点击说话、转文字填入输入框（不自动发送），含 RECORD_AUDIO 运行时权限申请与错误提示。
- 鸿蒙：同步图片选图->/vision（PhotoViewPicker，未真机实测）；语音因 CoreSpeechKit 需自采音频，暂留待真机联调。

## v8（2026-12-26）语音改录音上传识别
- 国内安卓谷歌语音识别调不出来，弃用 SpeechRecognizer/RecognizerIntent。
- 安卓 v8.0（versionCode 8）：点「音」开始录音（AudioRecord 16kHz 单声道 WAV），按钮显示「停Ns」计时，再点停止上传后端 `/asr`，识别文字填入输入框不自动发送，最长60秒。
- 后端 `POST /asr`：本地 sherpa-onnx + SenseVoiceSmall int8 模型（`/root/qing-ai/models/sense-voice/`），免费、无需 API Key；wav 原生解码，m4a/mp3 走 ffmpeg 转码。

## v9 老年人模式
设置（右上角齿轮）→「老年人模式」开关。开启后大字（气泡23sp/输入20sp）、红色大「说话」按钮、隐藏图片按钮、高对比气泡；语音录完自动发送；后端 /chat 传 elderly=true，回复大白话最多三句。语音加了音量自检、超时/断网中文提示、切后台自动停录。

## 鸿蒙版 v9 同步（2026-12-26）
鸿蒙 ArkTS 版对齐安卓 v9：聊天、图片识别（PhotoViewPicker→/vision）、语音录音上传识别（AVRecorder 录 m4a→/asr，麦克风权限声明+运行时申请）、设置字体三档、老年人模式（大字/红色大说话按钮/隐藏图片/elderly=true/录完自动发）、Preferences 历史保存。权限片段见 harmony/module-permissions.snippet.json5。无 DevEco 环境，未真机编译实测。
