# 鸿蒙版（ArkTS）v9

与安卓 v9 功能对齐：聊天、图片识别、语音录音上传识别、设置字体、老年人简洁模式。

## 文件
- `entry/src/main/ets/pages/Index.ets`：完整页面 v9（聊天/识图/语音/设置/老年人模式/本地历史/失败重试）。
- `module-permissions.snippet.json5`：要合并进工程 `module.json5` 的权限声明片段。

## 功能清单
- [x] 聊天：只接智谱 GLM，`model` 固定 `'glm'`，多轮 history，失败重试不重复气泡
- [x] 图片识别：PhotoViewPicker 选图 → base64 → `POST /vision`（智谱 glm-4.6v-flash）；输入框有文字按问题答，空则自动描述+提取文字；超 4MB 图片拦住提示（鸿蒙版暂不压缩）
- [x] 语音输入：AVRecorder 录 m4a（16kHz 单声道）→ base64 → `POST /asr`（后端 SenseVoice 识别）；普通模式识别文字填输入框不自动发，最长 60 秒自动停，声音太小有提示
- [x] 设置：⚙ 面板里字体小/中/大（气泡 14/16/19）、清空对话
- [x] 老年人模式：设置里开关，Preferences 保存；大字（气泡 23/输入 20）、红色大号「说话」按钮、隐藏图片按钮、高对比气泡；`/chat` 传 `elderly=true` 回复大白话最多三句；语音录完自动发送
- [x] 本地历史：Preferences 保存对话/字体/老年人模式，重启恢复

## 导入 DevEco Studio 步骤
1. 打开 DevEco Studio → Create Project → **Application / Empty Ability**，语言 ArkTS（或打开学校现有鸿蒙工程）。
2. 把 `Index.ets` 复制到工程 `entry/src/main/ets/pages/Index.ets` 覆盖同名文件。
3. 确认 `EntryAbility.ets` 加载 `pages/Index`（Empty Ability 默认就是）。
4. **加权限**：按 `module-permissions.snippet.json5` 把 `requestPermissions`（INTERNET + MICROPHONE）合并进 `entry/src/main/module.json5` 的 `module` 对象，并在 `resources/base/element/string.json` 加 `mic_reason` 字符串。麦克风运行时还会弹窗申请，代码里已用 `abilityAccessCtrl.requestPermissionsFromUser` 处理。
5. 确认后端地址：`Index.ets` 顶部 `BACKEND_URL`（已指向部署好的服务器 `https://your-backend.example.com`）。
6. 点 Run，用模拟器或真机运行。语音/选图建议真机测（模拟器麦克风和图库不一定可用）。

## 后端地址怎么填
- **已部署服务器**（默认）：`https://your-backend.example.com`
- **模拟器**访问电脑后端：`http://127.0.0.1:8000`（部分模拟器需电脑局域网 IP）
- **真机**：手机电脑同 Wi-Fi，填电脑局域网 IP，如 `http://192.168.1.10:8000`
- 鸿蒙对明文 HTTP 有限制，正式发布建议后端上 HTTPS；本地调试一般可通，如被拦截查 DevEco 网络安全配置。

## 说明 / 未实测项
- **未真机编译实测**：开发环境没有 DevEco Studio，代码按 HarmonyOS NEXT 官方 API 写法（AVRecorder、PhotoViewPicker、abilityAccessCtrl、Preferences），语法自查过；首次在 DevEco 打开如有报错，把报错截图发回来修。
- 语音不用系统识别（国内谷歌识别调不出来，安卓版已验证），录音上传自家后端 SenseVoice，免费。
- API Key 不在 App 里，只在后端环境变量；App 只调自己的后端。
