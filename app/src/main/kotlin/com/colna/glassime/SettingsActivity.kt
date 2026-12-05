package com.colna.glassime

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.CompoundButton
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView

/** 设置页，全代码搭 UI，省得引 AppCompat。 */
class SettingsActivity : Activity() {

    private lateinit var prefs: Prefs
    private var syncStatusView: TextView? = null

    private var colorBg = 0
    private var colorTitle = 0
    private var colorSub = 0
    private var colorAccent = 0
    private var colorCard = 0

    private fun dp(value: Float) = (value * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)

        val dark = Theme.isDark(this, prefs)
        setTheme(if (dark) R.style.AppTheme_Settings_Dark else R.style.AppTheme_Settings)
        colorBg = if (dark) 0xFF17181C.toInt() else 0xFFF6F7FA.toInt()
        colorTitle = if (dark) 0xFFF2F3F5.toInt() else 0xFF15171C.toInt()
        colorSub = if (dark) 0xFF9AA0A8.toInt() else 0xFF6B7178.toInt()
        colorAccent = if (dark) 0xFF7FB2E5.toInt() else 0xFF2B6CB0.toInt()
        colorCard = if (dark) 0xFF22242A.toInt() else 0xFFFFFFFF.toInt()

        val scrollView = ScrollView(this).apply { setBackgroundColor(colorBg) }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20f), dp(28f), dp(20f), dp(40f))
        }

        val title = TextView(this).apply {
            setText(R.string.settings_title)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f)
            setTextColor(colorTitle)
            typeface = Typeface.DEFAULT_BOLD
        }
        root.addView(title)

        val subtitle = TextView(this).apply {
            text = "玻璃、震动、音效、剪贴板，都在这里调。"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(colorSub)
            setPadding(0, dp(6f), 0, dp(6f))
        }
        root.addView(subtitle)

        root.addView(section("怎么开起来"))
        root.addView(button("在系统设置里启用磨砂键盘") {
            startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
        })
        root.addView(button("切换到现在用的输入法") {
            val manager = getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager
            manager?.showInputMethodPicker()
        })

        root.addView(section("手感"))
        addSwitch(root, "按键震动", "每按一下给一点反馈", prefs.hapticsEnabled) { checked ->
            prefs.hapticsEnabled = checked
        }
        addSwitch(root, "按键音效", "系统铃声静音时自动改走媒体音量", prefs.soundEnabled) { checked ->
            prefs.soundEnabled = checked
        }

        root.addView(section("外观"))
        root.addView(button("主题：${Theme.label(prefs.themeMode)}（点一下切换）") {
            prefs.themeMode = (prefs.themeMode + 1) % 3
            recreate()
        })

        addSwitch(root, "跟随壁纸取色", "从壁纸主色派生回车和 Shift 的颜色", prefs.dynamicColor) { checked ->
            prefs.dynamicColor = checked
        }

        addSwitch(root, "中文拼音输入", "开启后字母先进候选栏；键盘右上角「中/EN」也能随时切", prefs.chineseMode) { checked ->
            prefs.chineseMode = checked
        }

        val blurSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        val blurSwitch = addSwitch(
            root,
            "窗口磨砂",
            if (blurSupported) "Android 12 以上才会真的模糊背后的内容" else "你的系统版本不支持，只能用半透明",
            blurSupported && prefs.blurEnabled,
        ) { checked -> prefs.blurEnabled = checked }
        blurSwitch.isEnabled = blurSupported

        val strengthLabel = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(colorSub)
            setPadding(0, dp(16f), 0, dp(4f))
            text = "模糊强度：${prefs.blurStrength}%"
        }
        root.addView(strengthLabel)

        val seekBar = SeekBar(this).apply {
            max = 100
            progress = prefs.blurStrength
            isEnabled = blurSupported
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                    strengthLabel.text = "模糊强度：$progress%"
                }

                override fun onStartTrackingTouch(bar: SeekBar) = Unit

                override fun onStopTrackingTouch(bar: SeekBar) {
                    prefs.blurStrength = bar.progress
                }
            })
        }
        root.addView(seekBar)

        root.addView(button("预览磨砂玻璃效果") {
            startActivity(Intent(this, GlassPreviewActivity::class.java))
        })

        root.addView(section("键盘底栏"))
        val padLabel = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(colorSub)
            setPadding(0, dp(16f), 0, dp(4f))
            text = "键盘抬高：${prefs.bottomPadDp}dp"
        }
        root.addView(padLabel)
        val padSeek = SeekBar(this).apply {
            max = 60
            progress = prefs.bottomPadDp
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                    padLabel.text = "键盘抬高：${progress}dp（手机上键盘太靠下就调大）"
                }

                override fun onStartTrackingTouch(bar: SeekBar) = Unit

                override fun onStopTrackingTouch(bar: SeekBar) {
                    prefs.bottomPadDp = bar.progress
                }
            })
        }
        root.addView(padSeek)

        root.addView(section("按键手势"))
        val presetNames = arrayOf("数字上滑 / 标点下滑", "标点上滑 / 数字下滑", "括号上滑 / 数学符号下滑")
        root.addView(button("字母键滑动符号：${presetNames[prefs.swipePreset % presetNames.size]}（点一下切换）") {
            prefs.swipePreset = (prefs.swipePreset + 1) % presetNames.size
            recreate()
        })

        root.addView(section("剪贴板"))
        val clipNote = TextView(this).apply {
            text = "键盘顶部那条就是最近一条剪贴板，点一下直接粘贴，长按翻历史。"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(colorSub)
            setLineSpacing(dp(3f).toFloat(), 1f)
        }
        root.addView(clipNote)

        root.addView(section("跨设备剪贴板"))
        addSwitch(root, "开启局域网同步", "同一 WiFi 下自动发现装了磨砂键盘的设备", SyncService.running) { checked ->
            if (checked) startSyncElseExplain() else stopSync()
            refreshSyncStatus()
        }
        syncStatusView = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(colorAccent)
            setPadding(0, dp(4f), 0, dp(10f))
        }
        root.addView(syncStatusView)

        val syncNote = TextView(this).apply {
            text = "两台设备填同一个配对口令才会互通。剪贴板内容用 AES-GCM 加密，" +
                "密钥由两端 ECDH 协商、口令只当盐，不走网络。"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(colorSub)
            setLineSpacing(dp(3f).toFloat(), 1f)
            setPadding(0, 0, 0, dp(8f))
        }
        root.addView(syncNote)

        root.addView(field("设备名", prefs.deviceName) { value ->
            if (value.isNotEmpty()) prefs.deviceName = value
        })
        root.addView(field("配对口令（两端一致）", prefs.syncPassphrase) { value ->
            if (value.isNotEmpty()) prefs.syncPassphrase = value
        })
        root.addView(button("换一个随机口令") {
            prefs.syncPassphrase = ""
            recreate()
        })

        addSwitch(root, "收到后直接写入系统剪贴板", "关掉就只进历史，不覆盖你当前剪贴板", prefs.syncAutoPaste) { checked ->
            prefs.syncAutoPaste = checked
        }

        val version = TextView(this).apply {
            text = "磨砂键盘 v0.4.0"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(colorSub)
            setPadding(0, dp(32f), 0, 0)
        }
        root.addView(version)

        scrollView.addView(
            root,
            android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ),
        )
        setContentView(scrollView)
        refreshSyncStatus()
    }

    override fun onResume() {
        super.onResume()
        refreshSyncStatus()
    }

    private fun refreshSyncStatus() {
        val view = syncStatusView ?: return
        view.text = if (SyncService.running) {
            "${SyncService.statusLine} · 已连 ${SyncService.peerCount} 台"
        } else {
            "状态：未开启"
        }
    }

    private fun startSyncElseExplain() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1001)
        }
        val intent = Intent(this, SyncService::class.java).setAction(SyncService.ACTION_START)
        startForegroundService(intent)
    }

    private fun stopSync() {
        val intent = Intent(this, SyncService::class.java).setAction(SyncService.ACTION_STOP)
        startService(intent)
    }

    private fun section(text: String): TextView = TextView(this).apply {
        setText(text)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        setTextColor(colorAccent)
        typeface = Typeface.DEFAULT_BOLD
        setPadding(0, dp(22f), 0, dp(10f))
    }

    private fun button(text: String, onClick: () -> Unit): Button = Button(this).apply {
        setText(text)
        isAllCaps = false
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        gravity = Gravity.CENTER_VERTICAL or Gravity.START
        setPadding(dp(16f), 0, dp(16f), 0)
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(50f)).apply {
            bottomMargin = dp(8f)
        }
        setOnClickListener { onClick() }
    }

    private fun field(label: String, initial: String, onCommit: (String) -> Unit): View {
        val wrapper = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(10f), 0, dp(4f))
        }
        val caption = TextView(this).apply {
            text = label
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(colorSub)
        }
        val input = EditText(this).apply {
            setText(initial)
            setSingleLine(true)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTextColor(colorTitle)
            setPadding(dp(8f), dp(8f), dp(8f), dp(8f))
            setOnFocusChangeListener { _, hasFocus ->
                if (!hasFocus) onCommit(text.toString().trim())
            }
        }
        wrapper.addView(caption)
        wrapper.addView(input)
        return wrapper
    }

    private fun addSwitch(
        root: LinearLayout,
        title: String,
        subtitle: String,
        checked: Boolean,
        onChange: (Boolean) -> Unit,
    ): Switch {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(10f), 0, dp(10f))
        }

        val toggle = Switch(this).apply {
            text = title
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTextColor(colorTitle)
            isChecked = checked
            setPadding(dp(2f), 0, dp(2f), 0)
            setOnCheckedChangeListener { _: CompoundButton, value: Boolean -> onChange(value) }
        }

        val hint = TextView(this).apply {
            text = subtitle
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(colorSub)
            setPadding(dp(14f), 0, 0, 0)
        }

        row.addView(
            toggle,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
        )
        row.addView(hint)
        root.addView(row)
        return toggle
    }
}
