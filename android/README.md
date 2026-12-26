# 安卓版（Kotlin）

## 文件
- `app/src/main/java/com/qing/aiassistant/MainActivity.kt`：单 Activity v3 毛玻璃版（只接智谱 GLM、清空、本地历史、失败重试），聊天 UI 用原生 View 代码构建，`HttpURLConnection` 子线程调后端，零第三方依赖。
- `app/src/main/AndroidManifest.xml`：含 INTERNET 权限和明文 HTTP 调试开关。
- `build.gradle.snippet`：Gradle 关键片段（核对用，Android Studio 新建工程一般已生成）。

## 毛玻璃设计（v3）
参考 Android 17 / Material 3 Expressive：
- 底层自定义 View 画蓝紫粉对角渐变（#7DD3FC→#818CF8→#C084FC→#F9A8D4）+ 4 个 RadialGradient 光晕球；Android 12+（SDK>=31）对背景层 `setRenderEffect(RenderEffect.createBlurEffect(60f, 60f, CLAMP))` 高斯模糊，低版本不模糊降级；其上加半透明白罩层。
- 磨砂标题卡：半透明白 GradientDrawable（大圆角 28dp、白描边）+ elevation 柔和阴影，标题「Qing AI 助手」+ 副标题「智谱 GLM · 毛玻璃」，右侧胶囊「清空」按钮。
- 气泡：用户 = 蓝紫粉渐变（#4F7CFF→#8B5CF6→#EC4899，带透明度）白字大圆角 26dp；AI = 半透明白磨砂深色字；最大宽 82%。
- 浮动磨砂输入栏：半透明白大圆角 32dp + 阴影，EditText 透明底，发送 = 渐变胶囊按钮；失败重试条磨砂粉色。
- 状态栏/导航栏透明全屏铺满，按系统栏 inset 留白；全部尺寸用 dp() 换算。

## 导入 Android Studio 步骤
1. Android Studio → New Project → **Empty Views Activity**，语言选 **Kotlin**，包名填 `com.qing.aiassistant`，Minimum SDK 选 API 24 或更高。
2. 把 `MainActivity.kt` 复制到工程 `app/src/main/java/com/qing/aiassistant/` 覆盖同名文件。
3. 把 `AndroidManifest.xml` 内容合并进工程的 Manifest（重点：INTERNET 权限、`usesCleartextTraffic="true"`、MainActivity 的 LAUNCHER 入口）。新建工程默认已有入口，主要补权限和明文开关。
4. 确认后端地址：`MainActivity.kt` 顶部 `BACKEND_URL`（已指向部署好的服务器）。
5. Run 到模拟器或真机（真我 GT7 开 USB 调试即可）。

## 后端地址怎么填
- **已部署服务器**（当前默认）：`https://your-backend.example.com`
- **安卓模拟器**访问电脑后端：`http://10.0.2.2:8000`（10.0.2.2 是模拟器眼里的电脑）
- **真机**：手机电脑同一 Wi-Fi，填电脑局域网 IP，如 `http://192.168.1.10:8000`
- 上 HTTPS 后把 Manifest 的 `usesCleartextTraffic` 改回 false。

## 说明
- 只接智谱 GLM，请求 body 的 `model` 固定 `"glm"`，无模型切换 UI。
- API Key 不在 App 里，只在后端环境变量中。
- 历史对话随请求发送，AI 有上下文记忆；SharedPreferences 本地保存，重启恢复。
- 发送失败出现磨砂粉色重试条，点「重试」重发原文；错误气泡不进 history，不污染上下文。
