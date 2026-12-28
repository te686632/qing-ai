package com.qing.antimotion

import android.app.*
import android.content.*
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.hardware.*
import android.net.Uri
import android.os.*
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.view.*
import android.widget.*
import kotlin.math.*
import java.io.*
import java.net.*
import org.json.JSONObject

class MainActivity : Activity() {
    companion object {
        const val BACKEND = "https://your-feedback-server.example.com"
        const val VERSION_CODE = 11
        const val VERSION_NAME = "2.0"
        // 更新检查走 GitHub 国内镜像（国外服务器国内连不上），逐个试，最后兜底原服务器
        val UPDATE_URLS = arrayOf(
            "https://gh-proxy.com/https://raw.githubusercontent.com/te686632/qing-ai/main/anti-motion-app/version.json",
            "https://ghproxy.net/https://raw.githubusercontent.com/te686632/qing-ai/main/anti-motion-app/version.json",
            "https://cdn.jsdelivr.net/gh/te686632/qing-ai@main/anti-motion-app/version.json",
            "https://raw.githubusercontent.com/te686632/qing-ai/main/anti-motion-app/version.json",
            "$BACKEND/antimotion/version"
        )
        // 反馈走国内可达的邮件通道（原服务器国内连不上），失败再兜底原服务器
        const val FEEDBACK_URL = "https://formsubmit.co/ajax/89bed66080c9d3261b1716843b8f2574"
        val REPLY_URLS = arrayOf(
            "https://gh-proxy.com/https://raw.githubusercontent.com/te686632/qing-ai/main/anti-motion-app/replies.json",
            "https://ghproxy.net/https://raw.githubusercontent.com/te686632/qing-ai/main/anti-motion-app/replies.json",
            "https://cdn.jsdelivr.net/gh/te686632/qing-ai@main/anti-motion-app/replies.json",
            "https://raw.githubusercontent.com/te686632/qing-ai/main/anti-motion-app/replies.json"
        )
    }
    private var feedbackImageUri: Uri? = null
    private var feedbackImageLabel: TextView? = null
    private lateinit var btn: Button
    private lateinit var status: TextView
    private lateinit var introText: TextView
    private lateinit var styleTitle: TextView
    private lateinit var subtitleText: TextView
    private val stylePlainNames = arrayOf("小花", "小蓝点", "小绿点", "粉点")
    private val styleEmojis = arrayOf("🌸", "🔵", "🟢", "🩷")
    private fun currentStyle() =
        getSharedPreferences("cfg", MODE_PRIVATE).getInt("style", 0).coerceIn(0, 3)
    private fun updateStyleTexts() {
        val idx = currentStyle()
        val name = stylePlainNames[idx]
        subtitleText.text = "🍬 薄荷清凉 · 坐车看手机也不晕 ${styleEmojis[idx]}"
        introText.text = "坐车看手机时开启。\n屏幕四边${name}随车辆运动反向移动，\n帮眼睛感知加速、刹车和转弯，减轻晕车。\n\n基于 iOS「车辆运动提示」原理。\n${name}不挡操作；首次开启需授权悬浮窗。\n下拉快捷设置可添加「防晕车」开关。"
        styleTitle.text = "\n${styleEmojis[idx]} 样式选择：${name}（切换实时生效）"
        if (::status.isInitialized && running()) {
            status.text = "✅ 已开启，${name}在屏幕四边"
        }
    }
    private fun glassCard(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(56, 48, 56, 48)
        background = GradientDrawable().apply {
            cornerRadius = 72f
            setColor(Color.argb(242, 255, 255, 255)) // 奶白卡片
            setStroke(3, Color.parseColor("#B9EAD2")) // 薄荷描边
        }
        elevation = 8f
    }
    private fun glassBtn(primary: Boolean): GradientDrawable = GradientDrawable(
        GradientDrawable.Orientation.TL_BR,
        if (primary) intArrayOf(Color.parseColor("#6EE7B7"), Color.parseColor("#10B981"), Color.parseColor("#059669"))
        else intArrayOf(Color.WHITE, Color.parseColor("#ECFDF5"))
    ).apply {
        if (primary) shape = GradientDrawable.OVAL // 薄荷糖大圆钮
        cornerRadius = 72f
        setStroke(if (primary) 10 else 3,
            if (primary) Color.WHITE else Color.parseColor("#A7E8C8"))
    }
    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(56, 110, 56, 72)
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.parseColor("#D1FAE5"), Color.parseColor("#ECFDF5"),
                    Color.parseColor("#FFF9E8"))
            )
        }
        root.addView(TextView(this).apply {
            text = "🌿 防晕车"; textSize = 36f; typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#14532D")); setPadding(8, 0, 8, 8)
        })
        subtitleText = TextView(this).apply {
            text = "🍬 薄荷清凉 · 坐车看手机也不晕 🌸"; textSize = 15f
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#2F7A57")); setPadding(12, 0, 8, 40)
        }
        root.addView(subtitleText)
        val card1 = glassCard()
        introText = TextView(this).apply {
            text = ""
            textSize = 16f; gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#1E4634")); setLineSpacing(6f, 1.15f)
        }
        card1.addView(introText)
        root.addView(card1)
        val card2 = glassCard().apply {
            (layoutParams ?: LinearLayout.LayoutParams(-1,-2)).also{}
        }
        status = TextView(this).apply { textSize = 15f; gravity = Gravity.CENTER; setPadding(8, 8, 8, 28) }
        card2.addView(status)
        btn = Button(this).apply {
            textSize = 20f; setPadding(0, 42, 0, 42)
            setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD
            background = glassBtn(true); stateListAnimator = null
            setOnClickListener { toggle() }
        }
        card2.addView(btn, LinearLayout.LayoutParams(460, 460).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = 12; bottomMargin = 12 })
        styleTitle = TextView(this).apply {
            text = ""; textSize = 16f
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#14532D"))
        }
        card2.addView(styleTitle)
        val prefs = getSharedPreferences("cfg", MODE_PRIVATE)
        val names = arrayOf("🌸 小花", "🔵 小蓝点", "🟢 小绿点", "🩷 粉点")
        val styleBtns = mutableListOf<RadioButton>()
        val styleGrid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        for (row in 0 until 2) {
            val rowLayout = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            for (col in 0 until 2) {
                val idx = row * 2 + col
                val rb = RadioButton(this).apply {
                    text = names[idx]; textSize = 15f
                    gravity = Gravity.CENTER
                    setTextColor(Color.parseColor("#1E4634"))
                    buttonTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#10B981"))
                    setOnClickListener {
                        styleBtns.forEachIndexed { i, b -> b.isChecked = i == idx }
                        prefs.edit().putInt("style", idx).apply()
                        updateStyleTexts()
                        if (running()) startService(Intent(this@MainActivity, OverlayService::class.java).setAction("STYLE"))
                    }
                }
                styleBtns.add(rb)
                rowLayout.addView(rb, LinearLayout.LayoutParams(0, -2, 1f))
            }
            styleGrid.addView(rowLayout, LinearLayout.LayoutParams(-1, -2))
        }
        styleBtns.forEachIndexed { i, b -> b.isChecked = i == prefs.getInt("style", 0) }
        card2.addView(styleGrid)
        updateStyleTexts()
        root.addView(card2, LinearLayout.LayoutParams(-1,-2).apply{ topMargin=44 })
        root.addView(Button(this).apply {
            text = "❤️ 打赏支持"; textSize = 17f; setPadding(0, 36, 0, 36)
            setTextColor(Color.parseColor("#14532D")); background = glassBtn(false); stateListAnimator = null
            setOnClickListener { showDonate() }
        }, LinearLayout.LayoutParams(-1,-2).apply{ topMargin=44 })
        val fbRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fbRow.addView(Button(this).apply {
            text = "💬 反馈"; textSize = 17f; setPadding(0, 36, 0, 36)
            setTextColor(Color.parseColor("#14532D")); background = glassBtn(false); stateListAnimator = null
            setOnClickListener { showFeedback() }
        }, LinearLayout.LayoutParams(0,-2,1f).apply{ rightMargin=22 })
        fbRow.addView(Button(this).apply {
            text = "📩 查看回复"; textSize = 17f; setPadding(0, 36, 0, 36)
            setTextColor(Color.parseColor("#14532D")); background = glassBtn(false); stateListAnimator = null
            setOnClickListener { checkReply() }
        }, LinearLayout.LayoutParams(0,-2,1f))
        root.addView(fbRow, LinearLayout.LayoutParams(-1,-2).apply{ topMargin=44 })
        val card3 = glassCard()
        card3.addView(TextView(this).apply {
            text = "【免责条款】\n本应用仅辅助缓解乘车不适，非医疗器械，不能治疗晕车，效果因人而异。\n如有严重晕车、头晕呕吐、耳部/神经系统疾病、孕期等症状，请勿依赖本应用，及时就医。\n乘车安全自负；驾驶员请勿使用本应用。\n使用本应用即视为知悉并同意以上条款。"
            textSize = 14f; setTextColor(Color.parseColor("#476B58")); setLineSpacing(5f,1.15f)
        })
        root.addView(card3, LinearLayout.LayoutParams(-1,-2).apply{ topMargin=44 })
        val card4 = glassCard()
        card4.addView(TextView(this).apply {
            text = "【关于作者】"; textSize = 16f; gravity = Gravity.CENTER
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#14532D"))
        })
        card4.addView(TextView(this).apply {
            text = "作者：Qing"; textSize = 15f; gravity = Gravity.CENTER
            setPadding(0, 20, 0, 8)
            setTextColor(Color.parseColor("#1E4634"))
        })
        card4.addView(TextView(this).apply {
            text = "GitHub：te686632"; textSize = 15f; gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#059669"))
            paintFlags = paintFlags or Paint.UNDERLINE_TEXT_FLAG
            setPadding(0, 8, 0, 8)
            setOnClickListener {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/te686632")))
            }
        })
        card4.addView(TextView(this).apply {
            text = "版本：$VERSION_NAME"; textSize = 14f; gravity = Gravity.CENTER
            setPadding(0, 8, 0, 8); setTextColor(Color.parseColor("#5B7A6A"))
        })
        card4.addView(Button(this).apply {
            text = "🔄 检查更新"; textSize = 15f; setPadding(0, 24, 0, 24)
            setTextColor(Color.parseColor("#14532D")); background = glassBtn(false); stateListAnimator = null
            setOnClickListener { checkUpdate(true) }
        })
        root.addView(card4, LinearLayout.LayoutParams(-1,-2).apply{ topMargin=44 })
        val scroll = ScrollView(this).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.parseColor("#D1FAE5"), Color.parseColor("#ECFDF5"),
                    Color.parseColor("#FFF9E8")))
            addView(root)
        }
        setContentView(scroll)
        if (!prefs.getBoolean("disclaimer_agreed", false)) showDisclaimer(prefs)
        else checkUpdate(false)
        handleTileStart(intent)
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 1)
        }
    }
    override fun onNewIntent(i: Intent?) { super.onNewIntent(i); setIntent(i); handleTileStart(i) }
    private fun handleTileStart(i: Intent?) {
        if (i?.getBooleanExtra("tile_start", false) != true) return
        if (!running() && Settings.canDrawOverlays(this) &&
            getSharedPreferences("cfg", MODE_PRIVATE).getBoolean("disclaimer_agreed", false)) {
            val svc = Intent(this, OverlayService::class.java)
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(svc) else startService(svc)
            Handler(mainLooper).postDelayed({ refresh() }, 500)
        }
    }
    private fun showDisclaimer(prefs: SharedPreferences) {
        AlertDialog.Builder(this)
            .setTitle("免责条款")
            .setMessage("本应用基于 iOS「车辆运动提示」原理，屏幕边缘标记随车辆加速度反向移动，缓解视觉与前庭不一致。\n\n仅辅助缓解乘车不适，非医疗器械，不能治疗晕车，效果因人而异。\n\n如有严重晕车、头晕呕吐、耳部/神经系统疾病、孕期等症状，请勿依赖本应用，及时就医。\n\n乘车安全自负；驾驶员请勿使用。")
            .setCancelable(false)
            .setPositiveButton("我同意") { _, _ ->
                prefs.edit().putBoolean("disclaimer_agreed", true).apply(); checkUpdate(false)
            }
            .setNegativeButton("不同意") { _, _ -> finish() }
            .show()
    }

    private fun fetchJson(url: String): JSONObject {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 8000; conn.readTimeout = 8000
        conn.instanceFollowRedirects = true
        conn.setRequestProperty("User-Agent", "AntiMotion/$VERSION_NAME")
        if (conn.responseCode !in 200..299) throw Exception("服务器 ${conn.responseCode}")
        return JSONObject(conn.inputStream.bufferedReader().readText())
    }
    private fun checkUpdate(manual: Boolean) {
        if (manual) Toast.makeText(this, "检查更新中…", Toast.LENGTH_SHORT).show()
        Thread {
            var lastErr: Exception? = null
            var json: JSONObject? = null
            for (u in UPDATE_URLS) {
                try { json = fetchJson(u); break } catch (e: Exception) { lastErr = e }
            }
            if (json == null) {
                if (manual) runOnUiThread {
                    Toast.makeText(this, "检查更新失败：${lastErr?.message}", Toast.LENGTH_LONG).show()
                }
                return@Thread
            }
            val code = json.optInt("versionCode", VERSION_CODE)
            val name = json.optString("versionName", VERSION_NAME)
            val notes = json.optString("notes", "")
            val urls = mutableListOf<String>()
            json.optJSONArray("download_urls")?.let { arr ->
                for (i in 0 until arr.length()) arr.optString(i).takeIf { it.isNotEmpty() }?.let { urls.add(it) }
            }
            json.optString("download_url").takeIf { it.isNotEmpty() && it !in urls }?.let { urls.add(it) }
            if (urls.isEmpty()) urls.add("$BACKEND/antimotion/download")
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (code > VERSION_CODE) {
                    AlertDialog.Builder(this).setTitle("发现新版本 $name")
                        .setMessage("当前版本 $VERSION_NAME" + if (notes.isNotEmpty()) "\n\n$notes" else "")
                        .setPositiveButton("下载更新") { _, _ -> downloadAndInstall(urls) }
                        .setNegativeButton("稍后再说", null).show()
                } else if (manual) {
                    AlertDialog.Builder(this).setTitle("已是最新版本")
                        .setMessage("当前版本 $VERSION_NAME").setPositiveButton("好", null).show()
                }
            }
        }.start()
    }
    private fun downloadAndInstall(urls: List<String>) {
        val dlg = AlertDialog.Builder(this).setTitle("下载更新中…")
            .setMessage("正在下载，请稍等").setCancelable(false).create()
        dlg.show()
        Thread {
            var lastErr: Exception? = null
            var ok = false
            val outFile = File(cacheDir, "update.apk")
            for (u in urls) {
                try {
                    val conn = URL(u).openConnection() as HttpURLConnection
                    conn.connectTimeout = 10000; conn.readTimeout = 60000
                    conn.instanceFollowRedirects = true
                    conn.setRequestProperty("User-Agent", "AntiMotion/$VERSION_NAME")
                    if (conn.responseCode !in 200..299) throw Exception("服务器 ${conn.responseCode}")
                    // GitHub 仓库里 APK 以 base64 文本存放（.b64），下载后解码还原
                    val input: InputStream = if (u.contains(".b64"))
                        android.util.Base64InputStream(conn.inputStream, android.util.Base64.DEFAULT)
                    else conn.inputStream
                    input.use { ins -> outFile.outputStream().use { ins.copyTo(it) } }
                    if (outFile.length() < 100_000) throw Exception("下载文件太小")
                    ok = true; break
                } catch (e: Exception) { lastErr = e }
            }
            runOnUiThread {
                dlg.dismiss()
                if (!ok) {
                    Toast.makeText(this, "下载失败：${lastErr?.message}", Toast.LENGTH_LONG).show()
                    return@runOnUiThread
                }
                installApk(outFile)
            }
        }.start()
    }
    private fun installApk(file: File) {
        if (Build.VERSION.SDK_INT >= 26 && !packageManager.canRequestPackageInstalls()) {
            Toast.makeText(this, "请允许「安装未知应用」后，再点一次检查更新", Toast.LENGTH_LONG).show()
            try {
                startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:$packageName")))
            } catch (e: Exception) { }
            return
        }
        val uri = Uri.parse("content://com.qing.antimotion.apkprovider/update.apk")
        val i = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try { startActivity(i) }
        catch (e: Exception) { Toast.makeText(this, "打不开安装界面：${e.message}", Toast.LENGTH_LONG).show() }
    }
    private fun showDonate() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(40, 24, 40, 8)
        }
        val img = ImageView(this).apply {
            adjustViewBounds = true; scaleType = ImageView.ScaleType.FIT_CENTER
            val resId = resources.getIdentifier("donate", "drawable", packageName)
            if (resId != 0) setImageResource(resId)
        }
        val dm = resources.displayMetrics
        box.addView(img, LinearLayout.LayoutParams(-1, (dm.heightPixels * 0.62).toInt()))
        box.addView(TextView(this).apply {
            text = "❤️ 感谢支持！保存图片后，打开支付宝扫一扫选相册即可打赏。"
            textSize = 14f; gravity = Gravity.CENTER; setPadding(8, 24, 8, 8)
            setTextColor(Color.parseColor("#476B58"))
        })
        val scroll = ScrollView(this).apply { addView(box) }
        AlertDialog.Builder(this).setTitle("打赏支持")
            .setView(scroll)
            .setPositiveButton("保存图片") { _, _ -> saveDonateImage() }
            .setNegativeButton("关闭", null).show()
    }
    private fun saveDonateImage() {
        try {
            val resId = resources.getIdentifier("donate", "drawable", packageName)
            val bmp = BitmapFactory.decodeResource(resources, resId)
                ?: throw Exception("图片读取失败")
            val name = "fang-yun-che-donate.jpg"
            if (Build.VERSION.SDK_INT >= 29) {
                val values = ContentValues().apply {
                    put(android.provider.MediaStore.Images.Media.DISPLAY_NAME, name)
                    put(android.provider.MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                    put(android.provider.MediaStore.Images.Media.RELATIVE_PATH,
                        android.os.Environment.DIRECTORY_PICTURES + "/防晕车")
                }
                val uri = contentResolver.insert(
                    android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: throw Exception("保存失败")
                contentResolver.openOutputStream(uri)?.use {
                    bmp.compress(Bitmap.CompressFormat.JPEG, 95, it)
                } ?: throw Exception("保存失败")
            } else {
                @Suppress("DEPRECATION")
                android.provider.MediaStore.Images.Media.insertImage(
                    contentResolver, bmp, name, "防晕车打赏")
            }
            Toast.makeText(this, "已保存到相册，打开支付宝扫一扫选它 ❤️",
                Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            Toast.makeText(this, "保存失败：${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        super.onActivityResult(req, res, data)
        if (req == 42 && res == RESULT_OK) {
            feedbackImageUri = data?.data
            feedbackImageLabel?.text = if (feedbackImageUri != null) "✅ 已选截图（可重新选）" else "未选截图"
        }
    }
    private fun showFeedback() {
        feedbackImageUri = null
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(56, 40, 56, 24)
        }
        val input = EditText(this).apply {
            hint = "说说遇到的问题或建议…"; minLines = 3; gravity = Gravity.TOP
        }
        box.addView(input)
        feedbackImageLabel = TextView(this).apply {
            text = "未选截图"; setPadding(0, 24, 0, 8); setTextColor(Color.parseColor("#666666"))
        }
        box.addView(feedbackImageLabel)
        box.addView(Button(this).apply {
            text = "🖼️ 选截图（可选）"
            setOnClickListener {
                val i = Intent(Intent.ACTION_GET_CONTENT).apply { type = "image/*" }
                startActivityForResult(Intent.createChooser(i, "选择截图"), 42)
            }
        })
        box.addView(TextView(this).apply {
            text = "\n隐私说明：提交后，文字和所选截图会发送到开发者邮箱用于处理反馈，请勿包含密码、验证码等敏感信息。"
            textSize = 13f; setTextColor(Color.parseColor("#888888"))
        })
        val dlg = AlertDialog.Builder(this).setTitle("反馈").setView(box)
            .setNegativeButton("取消", null).create()
        box.addView(Button(this).apply {
            text = "提交反馈"
            setOnClickListener {
                val text = input.text.toString().trim()
                if (text.isEmpty() && feedbackImageUri == null) {
                    Toast.makeText(this@MainActivity, "先写点内容或选张截图", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                isEnabled = false; this.text = "提交中…"
                submitFeedback(text, feedbackImageUri) { ok, msg ->
                    runOnUiThread {
                        if (ok) { dlg.dismiss()
                            AlertDialog.Builder(this@MainActivity).setTitle("提交成功")
                                .setMessage(msg + "\n\n点「查看回复」可看处理回复。")
                                .setPositiveButton("好", null).show()
                        } else { isEnabled = true; this.text = "提交反馈"
                            Toast.makeText(this@MainActivity, msg, Toast.LENGTH_LONG).show() }
                    }
                }
            }
        })
        dlg.show()
    }
    private fun imageJpegBytes(uri: Uri): ByteArray {
        val bmp = contentResolver.openInputStream(uri).use { BitmapFactory.decodeStream(it) }
            ?: throw Exception("截图读取失败")
        val max = 1280
        val scale = min(1f, max.toFloat() / max(bmp.width, bmp.height))
        val out = if (scale < 1f) Bitmap.createScaledBitmap(
            bmp, (bmp.width * scale).toInt(), (bmp.height * scale).toInt(), true) else bmp
        val baos = ByteArrayOutputStream()
        out.compress(Bitmap.CompressFormat.JPEG, 80, baos)
        return baos.toByteArray()
    }
    private fun imageBase64(uri: Uri): String =
        android.util.Base64.encodeToString(imageJpegBytes(uri), android.util.Base64.NO_WRAP)
    private fun submitFeedback(text: String, uri: Uri?, cb: (Boolean, String) -> Unit) {
        Thread {
            val id = "fb-" + System.currentTimeMillis().toString(36) + "-" +
                (1000..9999).random()
            var lastErr = ""
            // 主通道：国内可达的邮件反馈（截图作附件）
            try {
                val boundary = "----AntiMotion" + System.currentTimeMillis()
                val conn = URL(FEEDBACK_URL).openConnection() as HttpURLConnection
                conn.requestMethod = "POST"; conn.connectTimeout = 15000; conn.readTimeout = 30000
                conn.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
                conn.setRequestProperty("Accept", "application/json")
                conn.setRequestProperty("Referer", "https://github.com/te686632/qing-ai")
                conn.setRequestProperty("Origin", "https://github.com")
                conn.doOutput = true
                conn.outputStream.use { out ->
                    fun field(name: String, value: String) {
                        out.write(("--$boundary\r\nContent-Disposition: form-data; name=\"$name\"\r\n\r\n$value\r\n").toByteArray(Charsets.UTF_8))
                    }
                    field("_subject", "防晕车反馈 $id")
                    field("_captcha", "false")
                    field("feedback_id", id)
                    field("app_version", VERSION_NAME)
                    field("message", text.ifEmpty { "（只发了截图）" })
                    if (uri != null) {
                        out.write(("--$boundary\r\nContent-Disposition: form-data; name=\"attachment\"; filename=\"screenshot.jpg\"\r\nContent-Type: image/jpeg\r\n\r\n").toByteArray(Charsets.UTF_8))
                        out.write(imageJpegBytes(uri)); out.write("\r\n".toByteArray())
                    }
                    out.write(("--$boundary--\r\n").toByteArray())
                }
                val resp = (if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream)
                    ?.bufferedReader()?.readText() ?: ""
                val json = try { JSONObject(resp) } catch (e: Exception) { JSONObject() }
                if (conn.responseCode in 200..299 && json.optString("success") == "true") {
                    saveFeedback(id, text); cb(true, "反馈ID：$id"); return@Thread
                }
                lastErr = json.optString("message", resp).take(120)
            } catch (e: Exception) { lastErr = e.message ?: "网络错误" }
            // 兜底：原服务器（国内可能连不上）
            try {
                val body = JSONObject().put("text", text).put("app_version", VERSION_NAME)
                if (uri != null) body.put("image_base64", imageBase64(uri)).put("image_ext", "jpg")
                val conn = URL("$BACKEND/feedback").openConnection() as HttpURLConnection
                conn.requestMethod = "POST"; conn.connectTimeout = 10000; conn.readTimeout = 20000
                conn.setRequestProperty("Content-Type", "application/json"); conn.doOutput = true
                conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                val resp = (if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream)
                    .bufferedReader().readText()
                val json = JSONObject(resp)
                if (conn.responseCode in 200..299) {
                    val sid = json.optString("id").ifEmpty { id }
                    saveFeedback(sid, text); cb(true, "反馈ID：$sid"); return@Thread
                }
                lastErr = json.optString("error", resp)
            } catch (e: Exception) { if (lastErr.isEmpty()) lastErr = e.message ?: "网络错误" }
            cb(false, "提交失败：$lastErr")
        }.start()
    }
    private fun saveFeedback(id: String, text: String) {
        getSharedPreferences("cfg", MODE_PRIVATE).edit()
            .putString("last_feedback_id", id)
            .putString("last_feedback_text", text).apply()
    }
    private fun checkReply() {
        val prefs = getSharedPreferences("cfg", MODE_PRIVATE)
        val id = prefs.getString("last_feedback_id", "") ?: ""
        if (id.isEmpty()) {
            Toast.makeText(this, "还没提交过反馈", Toast.LENGTH_SHORT).show(); return
        }
        val myText = prefs.getString("last_feedback_text", "") ?: ""
        Toast.makeText(this, "查询中…", Toast.LENGTH_SHORT).show()
        Thread {
            var reply = ""
            // 回复走 GitHub 国内镜像，和更新检查同一条路
            for (u in REPLY_URLS) {
                try {
                    val conn = URL(u).openConnection() as HttpURLConnection
                    conn.connectTimeout = 10000; conn.readTimeout = 15000
                    conn.setRequestProperty("User-Agent", "AntiMotion/$VERSION_NAME")
                    if (conn.responseCode in 200..299) {
                        val json = JSONObject(conn.inputStream.bufferedReader().readText())
                        reply = json.optJSONObject("replies")?.optString(id) ?: ""
                        break
                    }
                } catch (e: Exception) { /* 试下一个镜像 */ }
            }
            if (reply.isEmpty()) {
                try {
                    val conn = URL("$BACKEND/feedback/$id").openConnection() as HttpURLConnection
                    conn.connectTimeout = 8000; conn.readTimeout = 12000
                    if (conn.responseCode in 200..299) {
                        reply = JSONObject(conn.inputStream.bufferedReader().readText())
                            .optString("reply")
                    }
                } catch (e: Exception) { /* 国内连不上就当还没回复 */ }
            }
            val msg = "你的反馈：\n${myText.ifEmpty { "（截图反馈）" }}\n\n" +
                if (reply.isEmpty()) "⏳ 还没回复，稍后再来看看" else "📩 回复：$reply"
            runOnUiThread {
                AlertDialog.Builder(this).setTitle("反馈回复").setMessage(msg)
                    .setPositiveButton("好", null).show()
            }
        }.start()
    }
    override fun onResume() { super.onResume(); refresh() }
    private fun running() = OverlayService.running
    private fun refresh() {
        if (running()) {
            btn.text = "关闭防晕车"
            status.text = "✅ 已开启，${stylePlainNames[currentStyle()]}在屏幕四边"
            status.setTextColor(Color.parseColor("#059669"))
        } else {
            btn.text = "开启防晕车"
            status.text = if (Settings.canDrawOverlays(this)) "未开启" else "未开启（需先授权悬浮窗）"
            status.setTextColor(Color.parseColor("#5B7A6A"))
        }
    }
    private fun toggle() {
        val prefs = getSharedPreferences("cfg", MODE_PRIVATE)
        if (!prefs.getBoolean("disclaimer_agreed", false)) { showDisclaimer(prefs); return }
        if (running()) {
            stopService(Intent(this, OverlayService::class.java))
            Handler(mainLooper).postDelayed({ refresh() }, 300)
            return
        }
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "请允许「显示在其他应用上层」后返回", Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")))
            return
        }
        val i = Intent(this, OverlayService::class.java)
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(i) else startService(i)
        Handler(mainLooper).postDelayed({ refresh() }, 500)
    }
}


class AntiMotionTileService : TileService() {
    private fun updateTile() {
        qsTile?.apply {
            state = if (OverlayService.running) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            label = "防晕车"
            if (Build.VERSION.SDK_INT >= 29) subtitle = if (OverlayService.running) "已开启" else "已关闭"
            updateTile()
        }
    }
    override fun onStartListening() { super.onStartListening(); updateTile() }
    override fun onTileAdded() { super.onTileAdded(); updateTile() }
    override fun onClick() {
        super.onClick()
        if (OverlayService.running) {
            stopService(Intent(this, OverlayService::class.java))
            Handler(mainLooper).postDelayed({ updateTile() }, 400)
            return
        }
        if (!Settings.canDrawOverlays(this) ||
            !getSharedPreferences("cfg", MODE_PRIVATE).getBoolean("disclaimer_agreed", false)) {
            openApp(false); return
        }
        try {
            val svc = Intent(this, OverlayService::class.java)
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(svc) else startService(svc)
            Handler(mainLooper).postDelayed({ updateTile() }, 500)
        } catch (e: Exception) {
            openApp(true)
        }
    }
    private fun openApp(autoStart: Boolean) {
        val i = Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra("tile_start", autoStart)
        if (Build.VERSION.SDK_INT >= 34) {
            val pi = PendingIntent.getActivity(this, 2, i,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            startActivityAndCollapse(pi)
        } else {
            @Suppress("DEPRECATION") startActivityAndCollapse(i)
        }
    }
}

// 把下载好的 update.apk 提供给系统安装器
class ApkProvider : ContentProvider() {
    override fun onCreate() = true
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val f = File(context!!.cacheDir, "update.apk")
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)
    }
    override fun getType(uri: Uri) = "application/vnd.android.package-archive"
    override fun query(uri: Uri, p: Array<out String>?, s: String?,
                       a: Array<out String>?, o: String?): android.database.Cursor? = null
    override fun insert(uri: Uri, v: ContentValues?): Uri? = null
    override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0
}

class FlowerView(ctx: Context) : View(ctx) {
    var ox = 0f; var oy = 0f
    @Volatile var style = 0
    private val petal = Paint(Paint.ANTI_ALIAS_FLAG)
    private val center = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(200, 255, 193, 7) }
    private val colors = intArrayOf(
        Color.argb(170, 244, 114, 182), // 粉
        Color.argb(170, 250, 204, 21),  // 黄
        Color.argb(170, 167, 139, 250), // 紫
        Color.argb(170, 96, 165, 250),  // 蓝
        Color.argb(170, 52, 211, 153)   // 绿
    )
    private fun flower(c: Canvas, cx: Float, cy: Float, r: Float, seed: Int) {
        if (style != 0) {
            petal.color = when (style) {
                1 -> Color.argb(180, 37, 99, 235)
                2 -> Color.argb(180, 22, 163, 74)
                else -> Color.argb(180, 236, 72, 153)
            }
            c.drawCircle(cx, cy, r * 0.55f, petal)
            return
        }
        for (i in 0 until 5) {
            val a = (i * 72.0 - 90.0) * PI / 180.0
            petal.color = colors[(seed + i) % colors.size]
            c.drawCircle(cx + (cos(a) * r * 0.62).toFloat(),
                         cy + (sin(a) * r * 0.62).toFloat(), r * 0.55f, petal)
        }
        c.drawCircle(cx, cy, r * 0.38f, center)
    }
    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        val m = 56f; val r = 34f
        var seed = 0
        // 上下边
        var x = m
        while (x < w - m + 1) {
            flower(c, x + ox, m + oy, r, seed++)
            flower(c, x + ox, h - m + oy, r, seed++)
            x += 190f
        }
        // 左右边
        var y = m + 190f
        while (y < h - m - 90f) {
            flower(c, m + ox, y + oy, r, seed++)
            flower(c, w - m + ox, y + oy, r, seed++)
            y += 190f
        }
    }
}

class OverlayService : Service(), SensorEventListener {
    companion object { @Volatile var running = false }
    private lateinit var wm: WindowManager
    private var view: FlowerView? = null
    private lateinit var sm: SensorManager
    private var sensor: Sensor? = null
    private var linear = true
    private val gravity = FloatArray(3)
    private var sx = 0f; private var sy = 0f
    private var tx = 0f; private var ty = 0f

    override fun onBind(i: Intent?) = null

    private fun styleName(): String {
        val idx = getSharedPreferences("cfg", MODE_PRIVATE).getInt("style", 0).coerceIn(0, 3)
        return arrayOf("小花", "小蓝点", "小绿点", "粉点")[idx]
    }
    private fun buildNotification(): Notification {
        val stop = PendingIntent.getService(this, 0,
            Intent(this, OverlayService::class.java).setAction("STOP"),
            PendingIntent.FLAG_IMMUTABLE)
        val open = PendingIntent.getActivity(this, 1,
            Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, "flower")
            .setContentTitle("防晕车运行中")
            .setContentText("点此打开，点停止关闭${styleName()}")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentIntent(open)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "停止", stop)
            .setOngoing(true)
            .build()
    }
    override fun onCreate() {
        super.onCreate()
        running = true
        try { TileService.requestListeningState(this,
            ComponentName(this, AntiMotionTileService::class.java)) } catch (_: Exception) {}
        // 通知
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(NotificationChannel(
                "flower", "防晕车", NotificationManager.IMPORTANCE_LOW))
        }
        val n = buildNotification()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, n,
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else startForeground(1, n)

        // 悬浮窗
        wm = getSystemService(WindowManager::class.java)
        val v = FlowerView(this)
        v.style = getSharedPreferences("cfg", MODE_PRIVATE).getInt("style", 0)
        val type = if (Build.VERSION.SDK_INT >= 26)
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT, type,
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT)
        lp.gravity = Gravity.TOP or Gravity.START
        wm.addView(v, lp)
        view = v

        // 传感器
        sm = getSystemService(SensorManager::class.java)
        sensor = sm.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)
        if (sensor == null) {
            linear = false
            sensor = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        }
        sensor?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
    }

    override fun onStartCommand(i: Intent?, flags: Int, startId: Int): Int {
        if (i?.action == "STOP") { stopSelf(); return START_NOT_STICKY }
        if (i?.action == "STYLE") {
            view?.let {
                it.style = getSharedPreferences("cfg", MODE_PRIVATE).getInt("style", 0)
                it.invalidate()
            }
            getSystemService(NotificationManager::class.java).notify(1, buildNotification())
        }
        return START_STICKY
    }

    override fun onSensorChanged(e: SensorEvent) {
        var ax = e.values[0]; var ay = e.values[1]
        if (!linear) {
            for (i in 0..2) gravity[i] = gravity[i] * 0.9f + e.values[i] * 0.1f
            ax = e.values[0] - gravity[0]
            ay = e.values[1] - gravity[1]
        }
        // 反向平移：加速时标记向后（下），刹车向前（上），转弯反向
        // 手机竖屏：ay 为前后方向加速度（加速时为正方向感知），ax 为左右
        tx = (-ax * 14f).coerceIn(-70f, 70f)
        ty = (ay * 14f).coerceIn(-70f, 70f)
        // 平滑滤波
        sx += (tx - sx) * 0.08f
        sy += (ty - sy) * 0.08f
        if (abs(sx) < 0.5f) sx = 0f
        if (abs(sy) < 0.5f) sy = 0f
        view?.let { it.ox = sx; it.oy = sy; it.invalidate() }
    }
    override fun onAccuracyChanged(s: Sensor?, a: Int) {}

    override fun onDestroy() {
        running = false
        try { TileService.requestListeningState(this,
            ComponentName(this, AntiMotionTileService::class.java)) } catch (_: Exception) {}
        try { sm.unregisterListener(this) } catch (_: Exception) {}
        view?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        view = null
        super.onDestroy()
    }
}
