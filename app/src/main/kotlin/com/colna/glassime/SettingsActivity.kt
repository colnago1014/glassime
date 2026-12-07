package com.colna.glassime

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.CompoundButton
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.util.TypedValue

class SettingsActivity : Activity() {

    private lateinit var prefs: Prefs

    private var colorBg = 0
    private var colorTitle = 0
    private var colorSub = 0
    private var colorAccent = 0
    private var colorCard = 0
    private var colorInput = 0

    private lateinit var rowsContainer: LinearLayout
    private lateinit var emptyHint: TextView
    private lateinit var searchBox: EditText
    private lateinit var scrollView: ScrollView

    private val sections = ArrayList<Pair<TextView, MutableList<View>>>()
    private val rowKeywords = HashMap<View, String>()
    private var currentSection: String? = null

    private var syncStatusView: TextView? = null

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
        colorInput = if (dark) 0xFF2C2F36.toInt() else 0xFFEFF1F5.toInt()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(colorBg)
            setPadding(dp(18f), dp(20f), dp(18f), 0)
        }

        val title = TextView(this).apply {
            setText(R.string.settings_title)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f)
            setTextColor(colorTitle)
            typeface = Typeface.DEFAULT_BOLD
        }
        root.addView(title)

        val subtitle = TextView(this).apply {
            text = "玻璃、手感、滑动符号、剪贴板，都在这里调"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(colorSub)
            setPadding(0, dp(4f), 0, dp(12f))
        }
        root.addView(subtitle)

        searchBox = EditText(this).apply {
            hint = "搜索设置（试：上滑 / 符号 / 高度 / 模糊）"
            setSingleLine(true)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(colorTitle)
            setHintTextColor(colorSub)
            background = rounded(colorInput, 18f)
            setPadding(dp(16f), dp(10f), dp(16f), dp(10f))
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    applyFilter(s?.toString()?.trim().orEmpty())
                }

                override fun afterTextChanged(s: Editable?) = Unit
            })
        }
        root.addView(
            searchBox,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(10f)
            },
        )

        rowsContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        emptyHint = TextView(this).apply {
            text = "没有找到相关设置"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(colorSub)
            gravity = Gravity.CENTER
            setPadding(0, dp(30f), 0, dp(30f))
            visibility = View.GONE
        }
        rowsContainer.addView(emptyHint)

        buildRows()

        scrollView = ScrollView(this).apply { addView(rowsContainer) }
        root.addView(
            scrollView,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f),
        )
        setContentView(root)

        // 从 recreate 前恢复搜索词和滚动位置，不然每次切换开关都会跳回顶部
        val savedQuery = savedInstanceState?.getString(STATE_QUERY)
        if (!savedQuery.isNullOrEmpty()) {
            searchBox.setText(savedQuery)
            searchBox.setSelection(savedQuery.length)
        }
        val savedScroll = savedInstanceState?.getInt(STATE_SCROLL, 0) ?: 0
        if (savedScroll > 0) {
            scrollView.post { scrollView.scrollTo(0, savedScroll) }
        }
        refreshSyncStatus()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_QUERY, searchBox.text?.toString().orEmpty())
        outState.putInt(STATE_SCROLL, scrollView.scrollY)
    }

    // ---------- 构建各分组 ----------

    private fun buildRows() {
        addRow("怎么开起来", "输入法 启用 开启 系统设置 键盘 ime enable shurufa qiyong kaiqi", actionRow("在系统设置里启用磨砂键盘") {
            startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
        })
        addRow("怎么开起来", "切换 输入法 选择 键盘 ime switch qiehuan xuanze", actionRow("切换到现在用的输入法") {
            val manager = getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager
            manager?.showInputMethodPicker()
        })

        addRow("手感", "震动 反馈 摸 haptic vibrate 手感 zhendong fankui shougan", switchRow(
            "按键震动", "每按一下给一点反馈", prefs.hapticsEnabled,
        ) { prefs.hapticsEnabled = it }.view)
        addRow("手感", "震动 强度 力度 haptic strength zhendong qiangdu lidu", seekRow(
            "震动强度", "%", "（觉得震得轻就调大，150 是上限）", 150, prefs.hapticStrength, prefs.hapticsEnabled,
        ) { value -> prefs.hapticStrength = value })
        addRow("手感", "音效 声音 按键音 sound yinxiao shengyin anjianyin", switchRow(
            "按键音效", "系统铃声静音时自动改走媒体音量", prefs.soundEnabled,
        ) { prefs.soundEnabled = it }.view)

        addRow("外观", "主题 外观 深浅色 深色 浅色 夜间 theme dark zhuti waiguan shense qianse yese", actionRow(
            "主题：${Theme.label(prefs.themeMode)}",
        ) {
            prefs.themeMode = (prefs.themeMode + 1) % 3
            recreate()
        })
        addRow("外观", "壁纸 取色 主题色 颜色 material you dynamic bizhi quse yanse", switchRow(
            "跟随壁纸取色", "从壁纸主色派生回车和 Shift 的颜色", prefs.dynamicColor,
        ) { prefs.dynamicColor = it }.view)

        val blurSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        val blurRow = switchRow(
            "窗口磨砂",
            if (blurSupported) "Android 12 以上才会真的模糊背后的内容" else "你的系统版本不支持，只能用半透明",
            blurSupported && prefs.blurEnabled,
        ) { prefs.blurEnabled = it }
        blurRow.toggle.isEnabled = blurSupported
        addRow("外观", "磨砂 模糊 玻璃 透明 blur mosha mohu boli touming", blurRow.view)

        addRow("外观", "模糊 强度 磨砂 玻璃 strength mohu qiangdu mosha boli", seekRow(
            "模糊强度", "%", "", 100, prefs.blurStrength, blurSupported,
        ) { value -> prefs.blurStrength = value })
        addRow("外观", "预览 磨砂 玻璃 效果 preview yulan mosha boli xiaoguo", actionRow("预览磨砂玻璃效果") {
            startActivity(Intent(this, GlassPreviewActivity::class.java))
        })

        addRow("键盘", "中文 拼音 输入法 中英 英文 chinese pinyin zhongwen pinyin shurufa yingwen", switchRow(
            "中文拼音输入", "开启后字母先进候选栏；右上角「中/EN」也能随时切", prefs.chineseMode,
        ) { prefs.chineseMode = it }.view)

        addRow("键盘", "底栏 抬高 高度 键盘 位置 上移 bottom pad dilan taigao gaodu jianpan", seekRow(
            "键盘抬高", "dp", "（手机上键盘太靠下就调大）", 60, prefs.bottomPadDp, true,
        ) { value -> prefs.bottomPadDp = value })

        val styleNames = arrayOf("微信式：上滑出符号", "Gboard 式：下滑出符号", "关闭滑动符号")
        var swipeRowRef: View? = null
        val swipeRow = actionRow(
            "滑动输入符号：${styleNames[prefs.swipeStyle % styleNames.size]}",
        ) {
            prefs.swipeStyle = (prefs.swipeStyle + 1) % styleNames.size
            // 不用 recreate：原地更新文字，页面不会跳回顶部
            swipeRowRef?.let { setRowText(it, "滑动输入符号：${styleNames[prefs.swipeStyle % styleNames.size]}") }
        }
        swipeRowRef = swipeRow
        addRow(
            "键盘",
            "上滑 下滑 滑动 符号 字符 数字 gboard 微信 手势 shanghua xiahua huadong fuhao zifu shuzi shoushi",
            swipeRow,
        )

        addRow(
            "剪贴板",
            "剪贴板 粘贴 复制 历史 clipboard jiantieban zhanie fuzhi lishi",
            noteRow("键盘顶部那条就是最近一条剪贴板，点一下直接粘贴，长按翻历史。"),
        )

        addRow("跨设备剪贴板", "同步 局域网 跨设备 剪贴板 sync wifi tongbu juyuwang kuashebei", switchRow(
            "开启局域网同步", "同一 WiFi 下自动发现装了磨砂键盘的设备", SyncService.running,
        ) { checked ->
            if (checked) startSyncElseExplain() else stopSync()
            refreshSyncStatus()
        }.view)
        syncStatusView = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(colorAccent)
            setPadding(0, dp(6f), 0, 0)
        }
        addRow("跨设备剪贴板", "同步 状态 连接 设备 sync status tongbu zhuangtai lianjie", syncStatusView!!)
        addRow(
            "跨设备剪贴板",
            "同步 加密 口令 安全 原理 tongbu jiami kouling anquan",
            noteRow("两台设备填同一个配对口令才会互通。剪贴板内容用 AES-GCM 加密，密钥由两端 ECDH 协商、口令只当盐，不走网络。"),
        )
        addRow("跨设备剪贴板", "设备名 名称 同步 名字 shebeiming mingcheng", fieldRow("设备名", prefs.deviceName) { value ->
            if (value.isNotEmpty()) prefs.deviceName = value
        })
        val passRow = fieldRow("配对口令（两端一致）", prefs.syncPassphrase) { value ->
            if (value.isNotEmpty()) prefs.syncPassphrase = value
        }
        addRow("跨设备剪贴板", "口令 密码 配对 pass kouling mima peidui", passRow)
        addRow("跨设备剪贴板", "随机 口令 密码 生成 suiji kouling mima", actionRow("换一个随机口令") {
            prefs.syncPassphrase = ""
            // 原地清空输入框，不重建页面
            passRow.findViewWithTag<EditText>(TAG_FIELD_PASSPHRASE)?.setText("")
        })
        addRow("跨设备剪贴板", "自动粘贴 剪贴板 覆盖 autopaste zidong zhanie", switchRow(
            "收到后直接写入系统剪贴板", "关掉就只进历史，不覆盖你当前剪贴板", prefs.syncAutoPaste,
        ) { prefs.syncAutoPaste = it }.view)

        addRow(
            "关于",
            "版本 关于 about 开源 license gpl github banben guanyu kaiyuan",
            noteRow("磨砂键盘 v0.6.2 · GPLv3 开源\ngithub.com/colnago1014/glassime"),
        )
    }

    private fun addRow(sectionTitle: String, keywords: String, view: View) {
        if (currentSection != sectionTitle) {
            val header = TextView(this).apply {
                text = sectionTitle
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setTextColor(colorAccent)
                typeface = Typeface.DEFAULT_BOLD
                setPadding(dp(4f), dp(20f), 0, dp(8f))
            }
            rowsContainer.addView(header)
            sections.add(header to ArrayList())
            currentSection = sectionTitle
        }
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(colorCard, 16f)
            setPadding(dp(14f), dp(12f), dp(14f), dp(12f))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = dp(8f) }
        }
        card.addView(view, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        rowsContainer.addView(card)
        sections.last().second.add(card)
        rowKeywords[card] = "$sectionTitle $keywords".lowercase()
    }

    // ---------- 行控件 ----------

    private fun actionRow(text: String, onClick: () -> Unit): View = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        isClickable = true
        setOnClickListener { onClick() }
        addView(TextView(this@SettingsActivity).apply {
            this.text = text
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTextColor(colorTitle)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        addView(TextView(this@SettingsActivity).apply {
            this.text = "›"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            setTextColor(colorSub)
            setPadding(dp(8f), 0, 0, 0)
        })
    }

    private fun noteRow(text: String): View = TextView(this).apply {
        this.text = text
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        setTextColor(colorSub)
        setLineSpacing(dp(3f).toFloat(), 1f)
    }

    private class SwitchRow(val view: View, val toggle: Switch)

    private fun switchRow(
        title: String,
        subtitle: String,
        checked: Boolean,
        onChange: (Boolean) -> Unit,
    ): SwitchRow {
        val wrapper = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val toggle = Switch(this).apply {
            text = title
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTextColor(colorTitle)
            isChecked = checked
            setPadding(0, 0, 0, 0)
            setOnCheckedChangeListener { _: CompoundButton, value: Boolean -> onChange(value) }
        }
        val hint = TextView(this).apply {
            text = subtitle
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(colorSub)
            setPadding(dp(2f), dp(2f), 0, 0)
        }
        wrapper.addView(toggle)
        wrapper.addView(hint)
        return SwitchRow(wrapper, toggle)
    }

    private fun seekRow(
        title: String,
        unit: String,
        hint: String,
        max: Int,
        progress: Int,
        enabled: Boolean,
        onCommit: (Int) -> Unit,
    ): View {
        val wrapper = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val label = TextView(this).apply {
            text = "$title：$progress$unit$hint"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(colorSub)
        }
        val bar = SeekBar(this).apply {
            this.max = max
            this.progress = progress
            isEnabled = enabled
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar, value: Int, fromUser: Boolean) {
                    label.text = "$title：$value$unit$hint"
                }

                override fun onStartTrackingTouch(seekBar: SeekBar) = Unit

                override fun onStopTrackingTouch(seekBar: SeekBar) {
                    onCommit(seekBar.progress)
                }
            })
        }
        wrapper.addView(label)
        wrapper.addView(bar)
        return wrapper
    }

    private fun fieldRow(label: String, initial: String, onCommit: (String) -> Unit): View {
        val wrapper = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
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
            background = rounded(colorInput, 12f)
            setPadding(dp(12f), dp(8f), dp(12f), dp(8f))
            // 方便随机口令那里原地清空，不用重建页面
            if (label == "配对口令（两端一致）") tag = TAG_FIELD_PASSPHRASE
            setOnFocusChangeListener { _, hasFocus ->
                if (!hasFocus) onCommit(text.toString().trim())
            }
        }
        wrapper.addView(caption)
        wrapper.addView(
            input,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(6f)
            },
        )
        return wrapper
    }

    // ---------- 搜索过滤 ----------

    private fun applyFilter(query: String) {
        val q = query.lowercase()
        var anyVisible = false
        for ((header, cards) in sections) {
            var sectionVisible = false
            for (card in cards) {
                val keywords = rowKeywords[card] ?: ""
                val visible = q.isEmpty() || keywords.contains(q)
                card.visibility = if (visible) View.VISIBLE else View.GONE
                if (visible) sectionVisible = true
            }
            header.visibility = if (sectionVisible) View.VISIBLE else View.GONE
            if (sectionVisible) anyVisible = true
        }
        emptyHint.visibility = if (anyVisible || q.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun rounded(color: Int, radiusDp: Float): GradientDrawable = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radiusDp).toFloat()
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

    /** 原地改一行左侧的标题（不重建页面）。 */
    private fun setRowText(row: View, text: String) {
        ((row as? LinearLayout)?.getChildAt(0) as? TextView)?.text = text
    }

    companion object {
        private const val STATE_QUERY = "settings_query"
        private const val STATE_SCROLL = "settings_scroll"
        private const val TAG_FIELD_PASSPHRASE = "field_passphrase"
    }
}
