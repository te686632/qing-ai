package com.qing.aiassistant

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.provider.Settings
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Base64
import android.widget.ImageView
import android.widget.Toast
import java.io.ByteArrayOutputStream
import android.app.Dialog
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.WindowManager
import android.view.MotionEvent
import android.view.animation.OvershootInterpolator
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

/**
 * Qing AI 助手 v10（老年人简洁模式：大字大按钮、语音录完自动发送、回复更简洁；语音录音上传后端识别，图片识别） - 安卓版（单 Activity，原生 View 代码构建 UI，零第三方依赖）
 *
 * 设计：Liquid Glass 触摸反馈（参考 iOS 26 / ColorOS 17）
 * 静态界面简洁：柔和渐变光晕背景 + 简洁标题，不堆静态磨砂卡。
 * 玻璃感来自触摸瞬间：按下弹性放大（spring 回弹）、高光光斑跟随手指、
 * 边缘折射亮边增强，松手弹性恢复。发送/清空/重试按钮、消息气泡、
 * 输入栏都挂同一套 GlassTouch 反馈。
 *
 * 功能：只接智谱 GLM（请求 model 固定 "glm"）、右上角设置（字体小/中/大、
 * 清空对话）、专属 LOGO（Q + 玻璃对话气泡）、
 * SharedPreferences 本地保存历史与字号（重启恢复）、发送失败重试。
 *
 * 改后端地址：修改下面 BACKEND_URL。
 */
class MainActivity : Activity() {

    companion object {
        private const val BACKEND_URL = "https://your-backend.example.com"
        private const val PREF_NAME = "qing_ai_store"
        private const val KEY_HISTORY = "history_json"
        private const val KEY_FONT_LEVEL = "font_level" // 0小 1中 2大
        private const val KEY_ELDERLY = "elderly_mode"
        private const val WELCOME = "你好，我是 Qing 的 AI 助手，问我点什么吧。点「音」说话，点「图」发图片让我看。"
        private const val REQ_PICK_IMAGE = 1001
        private const val REQ_RECORD_AUDIO = 1002
    }

    private lateinit var messageContainer: LinearLayout
    private lateinit var scrollView: ScrollView
    private lateinit var input: EditText
    private lateinit var sendButton: TextView
    private lateinit var retryRow: LinearLayout
    private val history = mutableListOf<Pair<String, String>>() // role to content
    private var failedText: String? = null // 发送失败的原文，供重试
    private var loading = false
    private var fontLevel = 1 // 0小 1中 2大，默认中号
    private val mainHandler = Handler(Looper.getMainLooper())
    private var audioRecord: AudioRecord? = null
    private var recording = false
    private var recordThread: Thread? = null
    private var recordStartMs = 0L
    private val recordTimer = object : Runnable {
        override fun run() {
            if (!recording) return
            val sec = ((System.currentTimeMillis() - recordStartMs) / 1000).toInt()
            micButton.text = if (elderlyMode) "说完点我 ${sec}秒" else "停${sec}s"
            input.hint = if (elderlyMode) "正在听，说完再点红色按钮" else "正在录音 ${sec}秒，再点「停」识别（最长60秒）"
            if (sec >= 60) { stopRecordingAndTranscribe(); return }
            mainHandler.postDelayed(this, 500)
        }
    }
    private lateinit var micButton: TextView
    private lateinit var imageButton: TextView
    private lateinit var settingsButton: View
    private lateinit var inputBar: LinearLayout
    private var elderlyMode = false

    /** dp 转 px，全部尺寸走这里，保证各密度屏幕一致。 */
    private fun dp(v: Int): Int =
        (v * resources.displayMetrics.density + 0.5f).toInt()

    private fun dpF(v: Float): Float = v * resources.displayMetrics.density

    /** 气泡字号三档：小14 / 中16 / 大19 */
    private fun bubbleTextSize(): Float = if (elderlyMode) 23f else when (fontLevel) {
        0 -> 14f; 2 -> 19f; else -> 16f
    }

    /** 输入框字号三档：小14 / 中16 / 大18 */
    private fun inputTextSize(): Float = if (elderlyMode) 20f else when (fontLevel) {
        0 -> 14f; 2 -> 18f; else -> 16f
    }

    private fun idleMicText(): String = if (elderlyMode) "说话" else "音"

    /** 老年人模式：大字、大按钮、高对比、只留语音+发送，设置保留小入口方便关掉。 */
    private fun applyElderlyMode() {
        if (!::micButton.isInitialized) return
        imageButton.visibility = if (elderlyMode) View.GONE else View.VISIBLE
        micButton.text = if (recording) micButton.text else idleMicText()
        micButton.textSize = if (elderlyMode) 22f else 14f
        micButton.setPadding(
            if (elderlyMode) dp(26) else dp(13), if (elderlyMode) dp(18) else dp(10),
            if (elderlyMode) dp(26) else dp(13), if (elderlyMode) dp(18) else dp(10)
        )
        micButton.setTextColor(if (elderlyMode) Color.WHITE else Color.parseColor("#DB2777"))
        micButton.background = if (elderlyMode) GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(Color.parseColor("#E11D48"), Color.parseColor("#DB2777"))
        ).apply { shape = GradientDrawable.RECTANGLE; cornerRadius = dpF(999f) }
        else frosted(Color.argb(150, 253, 226, 232), 999, 170)
        sendButton.textSize = if (elderlyMode) 20f else 15f
        sendButton.setPadding(
            if (elderlyMode) dp(28) else dp(22), if (elderlyMode) dp(18) else dp(12),
            if (elderlyMode) dp(28) else dp(22), if (elderlyMode) dp(18) else dp(12)
        )
        input.textSize = inputTextSize()
        input.hint = if (elderlyMode) "点说话，或打字" else "输入消息，或点键盘麦克风说话"
        input.setTextColor(if (elderlyMode) Color.BLACK else Color.parseColor("#1E293B"))
        inputBar.background = if (elderlyMode)
            frosted(Color.argb(245, 255, 255, 255), 32, 255)
        else frosted(Color.argb(130, 255, 255, 255), 32)
        settingsButton.alpha = if (elderlyMode) 0.55f else 1f
        // 已有气泡同步大字+高对比
        for (i in 0 until messageContainer.childCount) {
            val v = messageContainer.getChildAt(i)
            if (v is TextView) {
                v.textSize = bubbleTextSize()
                v.setLineSpacing(dpF(if (elderlyMode) 6f else 3f), 1f)
                if (!elderlyMode) {
                    if (v.tag == "user") {
                        v.setTextColor(Color.WHITE); v.background = accentGradient(26)
                    } else {
                        v.setTextColor(Color.parseColor("#1E293B"))
                        v.background = frosted(Color.argb(170, 255, 255, 255), 26)
                    }
                } else {
                    if (v.tag == "user") {
                        v.setTextColor(Color.WHITE)
                        v.background = GradientDrawable().apply {
                            shape = GradientDrawable.RECTANGLE
                            setColor(Color.parseColor("#1D4ED8")); cornerRadius = dpF(26f)
                        }
                    } else {
                        v.setTextColor(Color.BLACK)
                        v.background = GradientDrawable().apply {
                            shape = GradientDrawable.RECTANGLE
                            setColor(Color.WHITE); cornerRadius = dpF(26f)
                            setStroke(dp(2), Color.parseColor("#334155"))
                        }
                    }
                }
            }
        }
    }

    /** 切换字号后立即应用到已有气泡和输入框，并持久化。 */
    private fun applyFontLevel(level: Int) {
        fontLevel = level.coerceIn(0, 2)
        getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit().putInt(KEY_FONT_LEVEL, fontLevel).apply()
        if (::messageContainer.isInitialized) {
            for (i in 0 until messageContainer.childCount) {
                (messageContainer.getChildAt(i) as? TextView)?.textSize = bubbleTextSize()
            }
        }
        if (::input.isInitialized) input.textSize = inputTextSize()
    }

    /** 磨砂底：半透明填充 + 白描边 + 大圆角。 */
    private fun frosted(fillColor: Int, radiusDp: Int, strokeAlpha: Int = 170): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(fillColor)
            cornerRadius = dpF(radiusDp.toFloat())
            setStroke(dp(1), Color.argb(strokeAlpha, 255, 255, 255))
        }

    /** 蓝紫粉对角渐变（带透明度），用户气泡和发送按钮共用。 */
    private fun accentGradient(radiusDp: Int): GradientDrawable =
        GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(
                Color.argb(235, 79, 124, 255),   // #4F7CFF
                Color.argb(235, 139, 92, 246),   // #8B5CF6
                Color.argb(235, 236, 72, 153)    // #EC4899
            )
        ).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dpF(radiusDp.toFloat())
            setStroke(dp(1), Color.argb(140, 255, 255, 255))
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loadLocal()

        // 状态栏 / 导航栏透明，内容全屏铺满到边缘
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility =
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or
                View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR

        val root = FrameLayout(this).apply {
            clipChildren = false
            clipToPadding = false
        }

        // 底层：渐变 + 光晕球；Android 12+ 高斯模糊，低版本直接降级不模糊
        val bgView = AuroraBackgroundView(this)
        if (Build.VERSION.SDK_INT >= 31) {
            bgView.setRenderEffect(
                RenderEffect.createBlurEffect(60f, 60f, Shader.TileMode.CLAMP)
            )
        }
        root.addView(
            bgView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        // 半透明白罩层：压亮背景，让上层深色文字可读
        root.addView(
            View(this).apply { setBackgroundColor(Color.argb(110, 255, 255, 255)) },
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            // 关闭裁剪：子控件按压放大时不被按原 bounds 切边（四边割裂主因）
            clipChildren = false
            clipToPadding = false
            setPadding(dp(16), dp(40), dp(16), dp(16))
        }
        // 按系统栏 inset 调整上下留白，避免标题钻到状态栏下面
        content.setOnApplyWindowInsetsListener { v, insets ->
            v.setPadding(
                dp(16),
                insets.systemWindowInsetTop + dp(12),
                dp(16),
                insets.systemWindowInsetBottom + dp(12)
            )
            insets
        }
        root.addView(
            content,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        // ---- 简洁标题行（无静态磨砂卡，玻璃感靠触摸反馈）----
        val titleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            clipChildren = false
            clipToPadding = false
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(6), dp(4), dp(2))
        }
        val titleColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        titleColumn.addView(TextView(this).apply {
            text = "Qing AI 助手"
            textSize = 22f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setTextColor(Color.parseColor("#1E293B"))
        })
        titleColumn.addView(TextView(this).apply {
            text = "智谱 GLM"
            textSize = 12.5f
            setTextColor(Color.parseColor("#64748B"))
            setPadding(0, dp(2), 0, 0)
        })
        // 专属 LOGO：Q + 玻璃对话气泡
        val logoView = LogoView(this).apply { elevation = dpF(6f) }
        titleRow.addView(
            logoView,
            LinearLayout.LayoutParams(dp(46), dp(46)).apply { rightMargin = dp(12) }
        )
        // 右上角设置按钮（齿轮，玻璃触摸反馈）；清空对话已移入设置面板
        settingsButton = GearButtonView(this).apply {
            background = frosted(Color.argb(120, 255, 255, 255), 999, 160)
            elevation = dpF(4f)
            isClickable = true
            contentDescription = "设置"
            setOnClickListener { showSettings() }
        }
        attachGlass(settingsButton, radiusDp = 999, pressScale = 1.08f)
        titleRow.addView(
            titleColumn,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        titleRow.addView(settingsButton, LinearLayout.LayoutParams(dp(44), dp(44)))
        content.addView(
            titleRow,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )

        // ---- 消息列表 ----
        scrollView = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            clipChildren = false
            clipToPadding = false
        }
        messageContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
            // 两侧留缓冲，气泡放大时不贴边
            setPadding(dp(10), dp(14), dp(10), dp(14))
        }
        scrollView.addView(messageContainer)
        // 视口裁剪层：滚动气泡不溢出到标题/输入栏，按压放大在视口内完整显示
        val scrollClip = FrameLayout(this).apply {
            clipChildren = true
            clipToPadding = true
        }
        scrollClip.addView(
            scrollView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        content.addView(
            scrollClip,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
            )
        )

        // ---- 发送失败重试条（磨砂粉色，默认隐藏）----
        retryRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            clipChildren = false
            clipToPadding = false
            gravity = Gravity.CENTER_VERTICAL
            background = frosted(Color.argb(185, 253, 226, 232), 22, 190)
            elevation = dpF(6f)
            setPadding(dp(18), dp(10), dp(10), dp(10))
            visibility = View.GONE
        }
        val retryHint = TextView(this).apply {
            text = "上一条发送失败"
            textSize = 14f
            setTextColor(Color.parseColor("#9D174D"))
        }
        val retryButton = TextView(this).apply {
            text = "重试"
            textSize = 13.5f
            gravity = Gravity.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setTextColor(Color.WHITE)
            background = accentGradient(999)
            setPadding(dp(18), dp(8), dp(18), dp(8))
            isClickable = true
            setOnClickListener { retrySend() }
        }
        attachGlass(retryButton, radiusDp = 999, pressScale = 1.05f)
        retryRow.addView(
            retryHint,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        retryRow.addView(retryButton)
        content.addView(
            retryRow,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) }
        )

        // ---- 浮动磨砂输入栏 ----
        inputBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            clipChildren = false
            clipToPadding = false
            gravity = Gravity.CENTER_VERTICAL
            background = frosted(Color.argb(130, 255, 255, 255), 32)
            elevation = dpF(14f)
            setPadding(dp(20), dp(8), dp(8), dp(8))
        }
        input = EditText(this).apply {
            hint = "输入消息，或点键盘麦克风说话"
            textSize = inputTextSize()
            setTextColor(Color.parseColor("#1E293B"))
            setHintTextColor(Color.parseColor("#94A3B8"))
            background = null
            maxLines = 4
            inputType = InputType.TYPE_CLASS_TEXT or
                InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or
                InputType.TYPE_TEXT_FLAG_MULTI_LINE
            imeOptions = EditorInfo.IME_ACTION_SEND
            setPadding(0, dp(10), dp(8), dp(10))
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_SEND) {
                    sendMessage()
                    true
                } else {
                    false
                }
            }
        }
        sendButton = TextView(this).apply {
            text = "发送"
            textSize = 15f
            gravity = Gravity.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setTextColor(Color.WHITE)
            background = accentGradient(999)
            elevation = dpF(6f)
            setPadding(dp(22), dp(12), dp(22), dp(12))
            isClickable = true
            setOnClickListener { sendMessage() }
        }
        // 图片按钮：选图发送识别
        imageButton = TextView(this).apply {
            text = "图"
            textSize = 14f
            gravity = Gravity.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setTextColor(Color.parseColor("#7C3AED"))
            background = frosted(Color.argb(150, 237, 233, 255), 999, 170)
            setPadding(dp(13), dp(10), dp(13), dp(10))
            isClickable = true
            contentDescription = "发送图片识别"
            setOnClickListener { pickImage() }
        }
        attachGlass(imageButton, radiusDp = 999, pressScale = 1.08f)
        // 语音按钮：录音上传后端识别转文字
        micButton = TextView(this).apply {
            text = "音"
            textSize = 14f
            gravity = Gravity.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setTextColor(Color.parseColor("#DB2777"))
            background = frosted(Color.argb(150, 253, 226, 232), 999, 170)
            setPadding(dp(13), dp(10), dp(13), dp(10))
            isClickable = true
            contentDescription = "语音输入"
            setOnClickListener { toggleVoice() }
        }
        attachGlass(micButton, radiusDp = 999, pressScale = 1.08f)
        attachGlass(inputBar, radiusDp = 32, pressScale = 1.02f)
        attachGlass(input, radiusDp = 32, pressScale = 1.02f, target = inputBar)
        attachGlass(sendButton, radiusDp = 999, pressScale = 1.05f)
        inputBar.addView(imageButton, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { rightMargin = dp(6) })
        inputBar.addView(micButton, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { rightMargin = dp(6) })
        inputBar.addView(
            input,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        inputBar.addView(sendButton)
        content.addView(
            inputBar,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )

        setContentView(root)

        // 恢复历史气泡；没有历史就显示欢迎语
        if (history.isEmpty()) {
            history.add("assistant" to WELCOME)
        }
        for ((role, contentText) in history) {
            addBubble(role, contentText)
        }
        applyElderlyMode()
    }

    // ---------- 本地历史：SharedPreferences 读 / 写 ----------
    private fun loadLocal() {
        val pref = getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        fontLevel = pref.getInt(KEY_FONT_LEVEL, 1).coerceIn(0, 2)
        elderlyMode = pref.getBoolean(KEY_ELDERLY, false)
        val json = pref.getString(KEY_HISTORY, null) ?: return
        try {
            val array = JSONArray(json)
            for (i in 0 until array.length()) {
                val item = array.getJSONObject(i)
                history.add(item.getString("role") to item.getString("content"))
            }
        } catch (e: Exception) {
            history.clear() // 数据损坏就从头开始，不崩溃
        }
    }

    private fun saveLocal() {
        val array = JSONArray()
        for ((role, contentText) in history) {
            array.put(JSONObject().put("role", role).put("content", contentText))
        }
        getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_HISTORY, array.toString())
            .apply()
    }


    /**
     * 设置面板：底部弹出的毛玻璃弹层。
     * 字体大小小/中/大三档（立即生效并保存）+ 清空对话（二次确认）。
     */
    private fun showSettings() {
        val dialog = Dialog(this)
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                setColor(Color.argb(225, 255, 255, 255))
                cornerRadii = floatArrayOf(
                    dpF(32f), dpF(32f), dpF(32f), dpF(32f), 0f, 0f, 0f, 0f
                )
                setStroke(dp(1), Color.argb(190, 255, 255, 255))
            }
            elevation = dpF(20f)
            setPadding(dp(24), dp(14), dp(24), dp(28))
        }
        // 顶部拖拽指示条
        panel.addView(View(this).apply {
            background = frosted(Color.argb(90, 100, 116, 139), 999, 0)
        }, LinearLayout.LayoutParams(dp(44), dp(5)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            bottomMargin = dp(18)
        })
        // LOGO + 设置标题
        val headRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            clipChildren = false
            clipToPadding = false
        }
        headRow.addView(LogoView(this), LinearLayout.LayoutParams(dp(42), dp(42)).apply {
            rightMargin = dp(12)
        })
        val headColumn = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        headColumn.addView(TextView(this).apply {
            text = "设置"
            textSize = 20f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setTextColor(Color.parseColor("#1E293B"))
        })
        headColumn.addView(TextView(this).apply {
            text = "Qing AI 助手 · 智谱 GLM"
            textSize = 12.5f
            setTextColor(Color.parseColor("#64748B"))
        })
        headRow.addView(headColumn)
        panel.addView(headRow)

        // 字体大小
        panel.addView(TextView(this).apply {
            text = "字体大小"
            textSize = 15f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setTextColor(Color.parseColor("#334155"))
            setPadding(dp(2), dp(24), 0, dp(10))
        })
        val segment = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            clipChildren = false
            clipToPadding = false
            background = frosted(Color.argb(90, 226, 232, 240), 999, 140)
            setPadding(dp(5), dp(5), dp(5), dp(5))
        }
        val labels = listOf("小", "中", "大")
        val segButtons = mutableListOf<TextView>()
        fun refreshSegment() {
            segButtons.forEachIndexed { index, btn ->
                val selected = index == fontLevel
                btn.background = if (selected) accentGradient(999)
                    else frosted(Color.TRANSPARENT, 999, 0)
                btn.setTextColor(if (selected) Color.WHITE else Color.parseColor("#475569"))
                btn.elevation = if (selected) dpF(5f) else 0f
            }
        }
        labels.forEachIndexed { index, label ->
            val btn = TextView(this).apply {
                text = label
                // 按钮字号本身就演示三档大小
                textSize = when (index) { 0 -> 14f; 2 -> 19f; else -> 16f }
                gravity = Gravity.CENTER
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                setPadding(0, dp(10), 0, dp(10))
                isClickable = true
                setOnClickListener {
                    applyFontLevel(index)
                    refreshSegment()
                }
            }
            attachGlass(btn, radiusDp = 999, pressScale = 1.05f)
            segButtons.add(btn)
            segment.addView(btn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
        refreshSegment()
        panel.addView(segment, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ))

        // 老年人模式开关：大字大按钮、只留语音+发送、回复更简洁、录完自动发送
        panel.addView(TextView(this).apply {
            text = "老年人模式"
            textSize = 15f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setTextColor(Color.parseColor("#334155"))
            setPadding(dp(2), dp(24), 0, dp(6))
        })
        panel.addView(TextView(this).apply {
            text = "字变大、按钮变大，只留说话和发送，回答更简单"
            textSize = 13f
            setTextColor(Color.parseColor("#64748B"))
            setPadding(dp(2), 0, 0, dp(10))
        })
        val elderlyToggle = TextView(this).apply {
            gravity = Gravity.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setPadding(0, dp(16), 0, dp(16))
            isClickable = true
        }
        fun refreshElderlyToggle() {
            elderlyToggle.text = if (elderlyMode) "老年人模式：开（点这里关）" else "老年人模式：关（点这里开）"
            elderlyToggle.textSize = if (elderlyMode) 19f else 16f
            elderlyToggle.setTextColor(if (elderlyMode) Color.WHITE else Color.parseColor("#334155"))
            elderlyToggle.background = if (elderlyMode) GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.parseColor("#E11D48"), Color.parseColor("#DB2777"))
            ).apply { shape = GradientDrawable.RECTANGLE; cornerRadius = dpF(999f) }
            else frosted(Color.argb(120, 226, 232, 240), 999, 160)
        }
        elderlyToggle.setOnClickListener {
            elderlyMode = !elderlyMode
            getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                .edit().putBoolean(KEY_ELDERLY, elderlyMode).apply()
            applyElderlyMode()
            refreshElderlyToggle()
            Toast.makeText(
                this,
                if (elderlyMode) "老年人模式开了，点红色说话" else "老年人模式关了",
                Toast.LENGTH_SHORT
            ).show()
        }
        refreshElderlyToggle()
        attachGlass(elderlyToggle, radiusDp = 999, pressScale = 1.03f)
        panel.addView(elderlyToggle, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ))

        // 清空对话（二次确认，防误触）
        var confirmClear = false
        val clearInSettings = TextView(this).apply {
            text = "清空对话"
            textSize = 15f
            gravity = Gravity.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setTextColor(Color.parseColor("#E11D48"))
            background = frosted(Color.argb(150, 255, 241, 242), 999, 190)
            setPadding(0, dp(14), 0, dp(14))
            isClickable = true
            setOnClickListener {
                if (!confirmClear) {
                    confirmClear = true
                    text = "确认清空？再点一次"
                    setTextColor(Color.WHITE)
                    background = GradientDrawable(
                        GradientDrawable.Orientation.TL_BR,
                        intArrayOf(Color.parseColor("#F43F5E"), Color.parseColor("#EC4899"))
                    ).apply {
                        shape = GradientDrawable.RECTANGLE
                        cornerRadius = dpF(999f)
                    }
                } else {
                    clearChat()
                    dialog.dismiss()
                }
            }
        }
        attachGlass(clearInSettings, radiusDp = 999, pressScale = 1.03f)
        panel.addView(clearInSettings, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(22) })

        dialog.setContentView(panel)
        dialog.window?.apply {
            setBackgroundDrawableResource(android.R.color.transparent)
            setGravity(Gravity.BOTTOM)
            setLayout(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.WRAP_CONTENT
            )
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            attributes = attributes.apply { dimAmount = 0.35f }
        }
        dialog.show()
    }

    private fun clearChat() {
        if (loading) return
        history.clear()
        history.add("assistant" to WELCOME)
        failedText = null
        retryRow.visibility = View.GONE
        messageContainer.removeAllViews()
        addBubble("assistant", WELCOME)
        saveLocal()
    }

    private fun addBubble(role: String, contentText: String) {
        val isUser = role == "user"
        val bubble = TextView(this).apply {
            tag = role
            text = contentText
            textSize = bubbleTextSize()
            setLineSpacing(dpF(3f), 1f)
            setPadding(dp(18), dp(12), dp(18), dp(12))
            maxWidth = (resources.displayMetrics.widthPixels * 0.82f).toInt()
            elevation = dpF(5f)
            isClickable = true
            if (elderlyMode) {
                setLineSpacing(dpF(6f), 1f)
                if (isUser) {
                    setTextColor(Color.WHITE)
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        setColor(Color.parseColor("#1D4ED8")); cornerRadius = dpF(26f)
                    }
                } else {
                    setTextColor(Color.BLACK)
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        setColor(Color.WHITE); cornerRadius = dpF(26f)
                        setStroke(dp(2), Color.parseColor("#334155"))
                    }
                }
            } else if (isUser) {
                setTextColor(Color.WHITE)
                background = accentGradient(26)
            } else {
                setTextColor(Color.parseColor("#1E293B"))
                background = frosted(Color.argb(170, 255, 255, 255), 26)
            }
        }
        val params = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            topMargin = dp(5)
            bottomMargin = dp(5)
            gravity = if (isUser) Gravity.END else Gravity.START
        }
        attachGlass(bubble, radiusDp = 26, pressScale = 1.03f)
        messageContainer.addView(bubble, params)
        scrollView.post { scrollView.fullScroll(ScrollView.FOCUS_DOWN) }
    }


    // ---------- 图片识别 ----------
    private fun pickImage() {
        if (loading) return
        val intent = Intent(Intent.ACTION_GET_CONTENT).apply { type = "image/*" }
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(Intent.createChooser(intent, "选择图片"), REQ_PICK_IMAGE)
        } catch (e: Exception) {
            Toast.makeText(this, "没有可用的相册应用", Toast.LENGTH_SHORT).show()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ_PICK_IMAGE || resultCode != RESULT_OK) return
        val uri: Uri = data?.data ?: return
        val prompt = input.text.toString().trim()
            .ifEmpty { "描述这张图片的内容，提取图中的文字（如有），用中文回答。" }
        input.setText("")
        thread {
            try {
                val bitmap = decodeScaled(uri, 1024)
                    ?: throw Exception("图片读取失败")
                val jpeg = ByteArrayOutputStream().use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 80, out)
                    out.toByteArray()
                }
                val b64 = Base64.encodeToString(jpeg, Base64.NO_WRAP)
                mainHandler.post { sendVision(bitmap, b64, prompt) }
            } catch (e: Exception) {
                mainHandler.post {
                    addBubble("assistant", "图片处理失败：${e.message}")
                }
            }
        }
    }

    /** 按最大边长缩放解码，避免大图撑爆内存和请求体。 */
    private fun decodeScaled(uri: Uri, maxSide: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, bounds)
        }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val raw = contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, opts)
        } ?: return null
        val scale = maxSide.toFloat() / maxOf(raw.width, raw.height)
        if (scale >= 1f) return raw
        return Bitmap.createScaledBitmap(
            raw, (raw.width * scale).toInt(), (raw.height * scale).toInt(), true
        )
    }

    private fun addImageBubble(bitmap: Bitmap) {
        val imageView = ImageView(this).apply {
            setImageBitmap(bitmap)
            adjustViewBounds = true
            maxWidth = dp(220)
            maxHeight = dp(280)
            elevation = dpF(5f)
            background = frosted(Color.argb(170, 255, 255, 255), 26)
            setPadding(dp(6), dp(6), dp(6), dp(6))
            isClickable = true
        }
        val params = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            topMargin = dp(5); bottomMargin = dp(5)
            gravity = Gravity.END
        }
        attachGlass(imageView, radiusDp = 26, pressScale = 1.03f)
        messageContainer.addView(imageView, params)
        scrollView.post { scrollView.fullScroll(ScrollView.FOCUS_DOWN) }
    }

    private fun sendVision(bitmap: Bitmap, b64: String, prompt: String) {
        if (loading) return
        loading = true
        sendButton.isEnabled = false
        sendButton.alpha = 0.6f
        sendButton.text = if (elderlyMode) "等一下" else "看图中"
        addImageBubble(bitmap)
        addBubble("user", prompt)
        history.add("user" to "[图片] $prompt")
        saveLocal()
        val body = JSONObject()
            .put("image_base64", b64)
            .put("prompt", if (elderlyMode) prompt + "。请用大白话，最多三句短话回答。" else prompt)
            .toString()
        thread {
            var reply: String? = null
            var error: String? = null
            try {
                reply = postJson("/vision", body)
            } catch (e: Exception) {
                error = e.message ?: "未知错误"
            }
            mainHandler.post {
                loading = false
                sendButton.isEnabled = true
                sendButton.alpha = 1f
                sendButton.text = "发送"
                if (reply != null) {
                    addBubble("assistant", reply)
                    history.add("assistant" to reply)
                } else {
                    addBubble("assistant", "图片识别失败：$error")
                }
                saveLocal()
            }
        }
    }

    // ---------- 语音输入（App内录音 -> 后端 SenseVoice 识别）----------
    // 国内安卓的谷歌语音识别调不出来，改成自己录 WAV 上传服务器识别。
    private fun toggleVoice() {
        if (recording) {
            stopRecordingAndTranscribe()
            return
        }
        if (loading) return
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(
                arrayOf(Manifest.permission.RECORD_AUDIO), REQ_RECORD_AUDIO
            )
            return
        }
        startRecording()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int, permissions: Array<out String>, grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_RECORD_AUDIO &&
            grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED
        ) {
            startRecording()
        } else if (requestCode == REQ_RECORD_AUDIO) {
            if (!shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)) {
                Toast.makeText(
                    this, "麦克风权限被关了，去设置里给 Qing AI 打开", Toast.LENGTH_LONG
                ).show()
                try {
                    startActivity(
                        Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.parse("package:$packageName")
                        )
                    )
                } catch (e: Exception) { /* 打不开设置页就算了，提示已给 */ }
            } else {
                Toast.makeText(this, "需要麦克风权限才能语音输入", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun startRecording() {
        val sampleRate = 16000
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuf <= 0) {
            Toast.makeText(this, "这台手机不支持录音", Toast.LENGTH_SHORT).show()
            return
        }
        val recorder = try {
            @Suppress("MissingPermission")
            AudioRecord(
                MediaRecorder.AudioSource.MIC, sampleRate,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
                maxOf(minBuf, sampleRate * 2)
            )
        } catch (e: Exception) {
            Toast.makeText(this, "录音启动失败：${e.message}", Toast.LENGTH_SHORT).show()
            return
        }
        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            Toast.makeText(this, "麦克风被占用或没权限，检查一下再试", Toast.LENGTH_LONG).show()
            return
        }
        audioRecord = recorder
        recording = true
        recordStartMs = System.currentTimeMillis()
        micButton.text = if (elderlyMode) "说完点我" else "停0s"
        input.hint = if (elderlyMode) "正在听，说完再点红色按钮" else "正在录音，再点「停」识别"
        mainHandler.post(recordTimer)
        recordThread = thread {
            val pcm = ByteArrayOutputStream()
            val buf = ByteArray(4096)
            try {
                recorder.startRecording()
                var readErrors = 0
                while (recording) {
                    val n = recorder.read(buf, 0, buf.size)
                    if (n > 0) pcm.write(buf, 0, n)
                    else if (n < 0) {
                        readErrors++
                        if (readErrors > 50) break // 麦克风异常，别死循环
                    }
                }
            } catch (e: Exception) { /* 停止时 read 可能抛错，忽略 */ }
            try { recorder.stop() } catch (e: Exception) {}
            recorder.release()
            val wav = buildWav(pcm.toByteArray(), sampleRate)
            mainHandler.post { transcribe(wav) }
        }
    }

    private fun stopRecordingAndTranscribe() {
        if (!recording) return
        recording = false // 录音线程退出循环后自动上传识别
        mainHandler.removeCallbacks(recordTimer)
        micButton.text = if (elderlyMode) "等一下" else "识别中"
        input.hint = if (elderlyMode) "正在听懂你说的话…" else "正在识别…"
    }

    /** PCM16 单声道 -> 标准 WAV 文件头。 */
    private fun buildWav(pcm: ByteArray, sampleRate: Int): ByteArray {
        val out = ByteArrayOutputStream()
        fun writeIntLE(v: Int) {
            out.write(v and 0xff); out.write((v shr 8) and 0xff)
            out.write((v shr 16) and 0xff); out.write((v shr 24) and 0xff)
        }
        fun writeShortLE(v: Int) {
            out.write(v and 0xff); out.write((v shr 8) and 0xff)
        }
        out.write("RIFF".toByteArray()); writeIntLE(36 + pcm.size)
        out.write("WAVE".toByteArray())
        out.write("fmt ".toByteArray()); writeIntLE(16)
        writeShortLE(1); writeShortLE(1) // PCM, mono
        writeIntLE(sampleRate); writeIntLE(sampleRate * 2)
        writeShortLE(2); writeShortLE(16)
        out.write("data".toByteArray()); writeIntLE(pcm.size)
        out.write(pcm)
        return out.toByteArray()
    }

    private fun transcribe(wav: ByteArray) {
        if (wav.size < 44 + 3200) { // 不到0.1秒
            micButton.text = idleMicText()
            input.hint = if (elderlyMode) "点说话，或打字" else "输入消息，或点键盘麦克风说话"
            Toast.makeText(this, "录得太短了，再说一次", Toast.LENGTH_SHORT).show()
            return
        }
        // 音量自检：几乎没声音多半是没对着麦克风/被静音，提前提醒
        var peak = 0
        var i = 44
        while (i + 1 < wav.size) {
            val v = ((wav[i + 1].toInt() shl 8) or (wav[i].toInt() and 0xff))
            val amp = kotlin.math.abs(if (v > 32767) v - 65536 else v)
            if (amp > peak) peak = amp
            i += 32 // 抽样检查够了
        }
        if (peak < 250) {
            micButton.text = idleMicText()
            input.hint = if (elderlyMode) "点说话，或打字" else "输入消息，或点键盘麦克风说话"
            Toast.makeText(this, "声音太小，靠近手机再说一次", Toast.LENGTH_LONG).show()
            return
        }
        micButton.isEnabled = false
        val body = JSONObject()
            .put("audio_base64", Base64.encodeToString(wav, Base64.NO_WRAP))
            .put("format", "wav")
            .toString()
        thread {
            var text: String? = null
            var error: String? = null
            try {
                text = postJson("/asr", body)
            } catch (e: Exception) {
                error = e.message ?: "未知错误"
            }
            mainHandler.post {
                micButton.isEnabled = true
                micButton.text = idleMicText()
                input.hint = if (elderlyMode) "点说话，或打字" else "输入消息，或点键盘麦克风说话"
                if (!text.isNullOrBlank()) {
                    if (elderlyMode) {
                        // 老年人模式：录完直接发送，少一步
                        input.setText(text)
                        sendMessage()
                    } else {
                        val old = input.text.toString()
                        input.setText(if (old.isEmpty()) text else old + text)
                        input.setSelection(input.text.length)
                        input.requestFocus()
                    }
                } else if (error != null) {
                    Toast.makeText(this, "语音识别失败：$error", Toast.LENGTH_LONG).show()
                } else {
                    Toast.makeText(this, "没听清，再试一次", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    override fun onPause() {
        super.onPause()
        if (recording) stopRecordingAndTranscribe()
    }

    override fun onDestroy() {
        recording = false
        mainHandler.removeCallbacks(recordTimer)
        try { audioRecord?.stop() } catch (e: Exception) {}
        audioRecord?.release()
        audioRecord = null
        super.onDestroy()
    }

    // ---------- 发送 / 重试 ----------
    private fun sendMessage() {
        val text = input.text.toString().trim()
        if (text.isEmpty() || loading) return
        input.setText("")
        doSend(text, appendUser = true)
    }

    private fun retrySend() {
        val text = failedText ?: return
        if (loading) return
        failedText = null
        retryRow.visibility = View.GONE
        // 用户气泡和 history 里都已经有这条了，重试不重复添加
        doSend(text, appendUser = false)
    }

    private fun doSend(text: String, appendUser: Boolean) {
        loading = true
        sendButton.isEnabled = false
        sendButton.alpha = 0.6f
        sendButton.text = if (elderlyMode) "等一下" else "发送中"
        retryRow.visibility = View.GONE

        // history 参数 = 发送前的对话（重试时去掉末尾已存的那条用户消息）
        val historyForRequest =
            if (appendUser) history.toList() else history.dropLast(1)
        if (appendUser) {
            addBubble("user", text)
            history.add("user" to text)
            saveLocal()
        }

        val historyArray = JSONArray()
        for ((role, contentText) in historyForRequest) {
            historyArray.put(JSONObject().put("role", role).put("content", contentText))
        }
        val body = JSONObject()
            .put("message", text)
            .put("model", "glm")
            .put("elderly", elderlyMode)
            .put("history", historyArray)
            .toString()

        // 网络请求必须在子线程
        thread {
            var reply: String? = null
            var error: String? = null
            try {
                reply = postJson("/chat", body)
            } catch (e: Exception) {
                error = e.message ?: "未知错误"
            }
            mainHandler.post {
                loading = false
                sendButton.isEnabled = true
                sendButton.alpha = 1f
                sendButton.text = "发送"
                if (reply != null) {
                    addBubble("assistant", reply)
                    history.add("assistant" to reply)
                    failedText = null
                } else {
                    // 错误气泡只显示、不进 history，免得污染上下文
                    addBubble("assistant", "出错了：$error（点下方「重试」再发一次）")
                    failedText = text
                    retryRow.visibility = View.VISIBLE
                }
                saveLocal()
            }
        }
    }

    /** 成功返回回复文本；失败抛异常，message 是给用户看的原因。 */
    private fun postJson(path: String, body: String): String {
        val conn = URL("$BACKEND_URL$path").openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.connectTimeout = 15_000
        conn.readTimeout = if (path == "/asr") 120_000 else 90_000
        conn.doOutput = true
        conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
        try {
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        } catch (e: java.net.SocketTimeoutException) {
            throw Exception("网络太慢，超时了，再试一次")
        } catch (e: java.net.UnknownHostException) {
            throw Exception("没网或找不到服务器，检查网络")
        } catch (e: java.net.ConnectException) {
            throw Exception("连不上服务器，稍后再试")
        }

        val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
        val responseText = BufferedReader(InputStreamReader(stream, Charsets.UTF_8))
            .use { it.readText() }
        val json = JSONObject(responseText)
        if (json.has("reply")) {
            return json.getString("reply")
        }
        throw Exception(json.optString("error", "未知错误（${conn.responseCode}）"))
    }


    /**
     * Liquid Glass 触摸反馈：按下弹性放大 + 跟手高光 + 折射亮边，松手回弹。
     * 高光画在 view.overlay 上层（不改布局、不挡点击），
     * OnTouchListener 返回 false，原有点击/输入/滚动行为全部保留。
     * touchView 是接收触摸的控件，target 是被放大/打光的控件（默认同一个；
     * 输入框触摸时放大整个输入栏就靠这个区分）。
     */
    private fun attachGlass(
        touchView: View,
        radiusDp: Int,
        pressScale: Float,
        target: View = touchView
    ) {
        val highlight = GlassHighlightDrawable(dpF(radiusDp.toFloat()))
        target.post {
            highlight.setBounds(0, 0, target.width, target.height)
            target.overlay.add(highlight)
        }
        target.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            highlight.setBounds(0, 0, target.width, target.height)
        }
        val spring = OvershootInterpolator(1.4f)
        val baseElevation = target.elevation
        var elevationAnimator: android.animation.ValueAnimator? = null
        fun animateElevation(to: Float, durationMs: Long) {
            elevationAnimator?.cancel()
            elevationAnimator = android.animation.ValueAnimator
                .ofFloat(target.elevation, to).apply {
                    duration = durationMs
                    addUpdateListener { target.elevation = it.animatedValue as Float }
                    start()
                }
        }
        fun press(x: Float, y: Float) {
            // 触摸坐标换算到 target 坐标系（input -> inputBar 时有偏移）
            val tx = if (target === touchView) x else x + touchView.left
            val ty = if (target === touchView) y else y + touchView.top
            highlight.touchX = tx
            highlight.touchY = ty
            highlight.animateIntensity(1f)
            target.animate().cancel()
            target.animate()
                .scaleX(pressScale).scaleY(pressScale)
                .setDuration(160).setInterpolator(spring).start()
            // 阴影只抬高一点且平滑过渡，不瞬间跳变与本体分离
            animateElevation(baseElevation + dpF(4f), 160)
        }
        fun release() {
            highlight.animateIntensity(0f)
            target.animate().cancel()
            target.animate()
                .scaleX(1f).scaleY(1f)
                .setDuration(300).setInterpolator(spring).start()
            animateElevation(baseElevation, 300)
        }
        touchView.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> press(event.x, event.y)
                MotionEvent.ACTION_MOVE -> {
                    val tx = if (target === touchView) event.x else event.x + touchView.left
                    val ty = if (target === touchView) event.y else event.y + touchView.top
                    highlight.touchX = tx
                    highlight.touchY = ty
                    highlight.invalidateSelf()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> release()
            }
            false // 不消费事件：点击、输入、滚动照常
        }
    }


    /**
     * 专属 LOGO：字母 Q 融进玻璃对话气泡。
     * 蓝紫粉渐变圆角底 + 半透明白玻璃气泡（带尾巴）+ 渐变 Q + 高光。
     * 与启动图标（adaptive icon）同一套造型。
     */
    private class LogoView(context: Context) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat(); val h = height.toFloat()
            if (w <= 0f || h <= 0f) return
            val s = minOf(w, h)
            val ox = (w - s) / 2f; val oy = (h - s) / 2f
            fun x(v: Float) = ox + s * v
            fun y(v: Float) = oy + s * v
            // 渐变圆角底
            paint.shader = LinearGradient(
                x(0f), y(0f), x(1f), y(1f),
                intArrayOf(
                    Color.parseColor("#38BDF8"), Color.parseColor("#6366F1"),
                    Color.parseColor("#A855F7"), Color.parseColor("#EC4899")
                ), null, Shader.TileMode.CLAMP
            )
            canvas.drawRoundRect(RectF(x(0.02f), y(0.02f), x(0.98f), y(0.98f)), s * 0.28f, s * 0.28f, paint)
            // 玻璃气泡（圆角矩形 + 左下尾巴）
            val bubble = Path().apply {
                addRoundRect(RectF(x(0.20f), y(0.18f), x(0.80f), y(0.68f)), s * 0.16f, s * 0.16f, Path.Direction.CW)
                moveTo(x(0.32f), y(0.66f)); lineTo(x(0.30f), y(0.84f)); lineTo(x(0.50f), y(0.66f)); close()
            }
            paint.shader = LinearGradient(
                x(0.2f), y(0.18f), x(0.8f), y(0.84f),
                intArrayOf(Color.argb(245, 255, 255, 255), Color.argb(205, 255, 255, 255)),
                null, Shader.TileMode.CLAMP
            )
            canvas.drawPath(bubble, paint)
            // Q：渐变圆环 + 右下小尾巴
            paint.shader = LinearGradient(
                x(0.32f), y(0.26f), x(0.68f), y(0.62f),
                intArrayOf(Color.parseColor("#4F7CFF"), Color.parseColor("#8B5CF6"), Color.parseColor("#EC4899")),
                null, Shader.TileMode.CLAMP
            )
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = s * 0.085f
            paint.strokeCap = Paint.Cap.ROUND
            canvas.drawCircle(x(0.50f), y(0.43f), s * 0.145f, paint)
            canvas.drawLine(x(0.565f), y(0.515f), x(0.665f), y(0.615f), paint)
            paint.style = Paint.Style.FILL
            // 玻璃高光
            paint.shader = RadialGradient(
                x(0.34f), y(0.16f), s * 0.42f,
                Color.argb(120, 255, 255, 255), Color.TRANSPARENT, Shader.TileMode.CLAMP
            )
            canvas.drawRoundRect(RectF(x(0.02f), y(0.02f), x(0.98f), y(0.98f)), s * 0.28f, s * 0.28f, paint)
            paint.shader = null
        }
    }

    /** 设置齿轮按钮：Canvas 画齿轮（8 齿 + 中心孔），不依赖 emoji 字体。 */
    private class GearButtonView(context: Context) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val cx = width / 2f; val cy = height / 2f
            val r = minOf(width, height) * 0.30f
            paint.color = Color.parseColor("#475569")
            paint.style = Paint.Style.FILL
            // 8 个齿
            for (i in 0 until 8) {
                canvas.save()
                canvas.rotate(i * 45f, cx, cy)
                canvas.drawRoundRect(
                    RectF(cx - r * 0.20f, cy - r * 1.28f, cx + r * 0.20f, cy - r * 0.78f),
                    r * 0.16f, r * 0.16f, paint
                )
                canvas.restore()
            }
            canvas.drawCircle(cx, cy, r, paint)
            // 中心孔（用背景近似色挖空，呈玻璃感）
            paint.color = Color.argb(235, 248, 250, 252)
            canvas.drawCircle(cx, cy, r * 0.42f, paint)
        }
    }

    /**
     * 玻璃高光层：以手指位置为中心的径向 specular 光斑 +
     * 随按压强度增强的边缘折射亮边，裁剪在控件圆角内。
     */
    private class GlassHighlightDrawable(private val radiusPx: Float) : Drawable() {
        var touchX = 0f
        var touchY = 0f
        private var intensity = 0f
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val edgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
        }
        private val clipPath = Path()
        private var animator: android.animation.ValueAnimator? = null

        fun animateIntensity(to: Float) {
            animator?.cancel()
            animator = android.animation.ValueAnimator.ofFloat(intensity, to).apply {
                duration = if (to > intensity) 140 else 380
                addUpdateListener {
                    intensity = it.animatedValue as Float
                    invalidateSelf()
                }
                start()
            }
        }

        override fun draw(canvas: Canvas) {
            if (intensity <= 0.01f || bounds.isEmpty) return
            val rect = RectF(bounds)
            val r = minOf(radiusPx, rect.height() / 2f, rect.width() / 2f)
            clipPath.reset()
            clipPath.addRoundRect(rect, r, r, Path.Direction.CW)
            // 用抗锯齿 Path 直接填充高光，不用 clipPath 硬裁：
            // 硬裁在硬件加速下边缘锯齿、与背景描边错位，就是四边割裂感
            val spotR = maxOf(rect.width() * 0.55f, 1f)
            fillPaint.shader = RadialGradient(
                touchX, touchY, spotR,
                intArrayOf(
                    Color.argb((110 * intensity).toInt(), 255, 255, 255),
                    Color.argb((40 * intensity).toInt(), 255, 255, 255),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawPath(clipPath, fillPaint)
            // 顶部镜面反光带
            fillPaint.shader = LinearGradient(
                0f, rect.top, 0f, rect.top + rect.height() * 0.55f,
                Color.argb((50 * intensity).toInt(), 255, 255, 255),
                Color.TRANSPARENT,
                Shader.TileMode.CLAMP
            )
            canvas.drawPath(clipPath, fillPaint)
            fillPaint.shader = null
            // 折射亮边：完全收在圆角轮廓内侧，半径随 inset 同步收缩，
            // 与背景描边同心重合，不外凸、不双边
            edgePaint.strokeWidth = 1f + 1.5f * intensity
            edgePaint.color = Color.argb((160 * intensity).toInt(), 255, 255, 255)
            val inset = edgePaint.strokeWidth / 2f + 0.5f
            canvas.drawRoundRect(
                RectF(rect.left + inset, rect.top + inset, rect.right - inset, rect.bottom - inset),
                maxOf(r - inset, 0f), maxOf(r - inset, 0f), edgePaint
            )
        }

        override fun setAlpha(alpha: Int) {}
        override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) {}
        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }

    /**
     * 底层背景：蓝紫粉对角渐变 + 4 个径向光晕球。
     * 外层在 Android 12+ 对整个 View 做 RenderEffect 高斯模糊，
     * 光晕被糊开后就是毛玻璃底图；低版本不模糊，渐变本身也好看。
     */
    private class AuroraBackgroundView(context: Context) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return

            // 对角渐变：天蓝 → 靛蓝 → 紫 → 粉
            paint.shader = LinearGradient(
                0f, 0f, w, h,
                intArrayOf(
                    Color.parseColor("#7DD3FC"),
                    Color.parseColor("#818CF8"),
                    Color.parseColor("#C084FC"),
                    Color.parseColor("#F9A8D4")
                ),
                null,
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, w, h, paint)

            // 4 个光晕球：中心浓、边缘透明到无
            drawOrb(canvas, w * 0.12f, h * 0.16f, w * 0.62f, Color.argb(120, 56, 189, 248))
            drawOrb(canvas, w * 0.92f, h * 0.30f, w * 0.66f, Color.argb(115, 139, 92, 246))
            drawOrb(canvas, w * 0.08f, h * 0.72f, w * 0.60f, Color.argb(110, 236, 72, 153))
            drawOrb(canvas, w * 0.88f, h * 0.92f, w * 0.64f, Color.argb(105, 96, 165, 250))
            paint.shader = null
        }

        private fun drawOrb(canvas: Canvas, cx: Float, cy: Float, radius: Float, color: Int) {
            paint.shader = RadialGradient(
                cx, cy, radius,
                color, Color.TRANSPARENT,
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(cx, cy, radius, paint)
        }
    }
}
