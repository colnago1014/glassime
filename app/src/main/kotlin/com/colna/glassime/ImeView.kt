package com.colna.glassime

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.widget.TextView

/** 输入法的那块玻璃：背景、剪贴板条、键盘、历史面板都在这。 */
class ImeView(private val service: GlassImeService) : ViewGroup(service) {

    private val density = resources.displayMetrics.density

    private val surface: KeySurface
    private val clipPill: TextView
    private val gear: TextView
    private val panel: ClipboardPanel
    private val emojiPanel: EmojiPanel
    private val langButton: TextView
    private val symbolPanel: SymbolPanel
    private val candidateScroll: android.widget.HorizontalScrollView
    private val candidateRow: android.widget.LinearLayout

    private val composing = StringBuilder()
    private val englishWord = StringBuilder()
    private var candidates: List<String> = emptyList()

    // 英文模式：双空格句号计时
    private var lastSpaceAt = 0L

    /** 会成对出现的符号：打左边那个，自动补右边并把光标停在中间。 */
    private val pairedSymbols: Map<String, Pair<String, String>> = mapOf(
        "\"" to ("\u201C" to "\u201D"),
        "'" to ("\u2018" to "\u2019"),
        "(" to ("(" to ")"),
        "[" to ("[" to "]"),
        "{" to ("{" to "}"),
        "（" to ("（" to "）"),
        "【" to ("【" to "】"),
        "《" to ("《" to "》"),
        "〈" to ("〈" to "〉"),
        "「" to ("「" to "」"),
        "『" to ("『" to "』"),
    )

    /** 收符号 → 对应的开符号，用于「光标已在中间时补收尾」。 */
    private val closingParents: Map<String, String> = mapOf(
        ")" to "(", "]" to "[", "}" to "{",
        "）" to "（", "】" to "【", "》" to "《", "〉" to "〈",
        "」" to "「", "』" to "『", "\u201D" to "\u201C", "\u2019" to "\u2018",
    )
    // 尺寸/候选变化日志去重
    private var lastLoggedDp = -1
    private var lastLoggedH = -1
    private var lastLoggedCands = ""

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val edgePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bubblePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bubbleTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
    }
    private val bgPath = Path()
    private val bgRect = RectF()

    private var dark = false
    private var glassActive = true
    private var accentColor = 0xFF3B70E8.toInt()

    private val clipListener: () -> Unit = { refreshClipPill() }

    init {
        setWillNotDraw(false)
        clipToPadding = false

        surface = KeySurface(service).apply {
            listener = object : KeySurface.Listener {
                override fun onText(text: String) {
                    if (text.isEmpty()) return
                    android.util.Log.d("GlassIME", "onText: " + text)
                    if (service.prefs.chineseMode) {
                        if (RimeEngine.isReady()) {
                            handleRimeText(text)
                            return
                        }
                        if (text == " ") {
                            commitComposition()
                            return
                        }
                        if (text.length == 1 && text[0].isLetter()) {
                            composing.append(text.lowercase())
                            service.setComposingText(composing.toString())
                            refreshCandidates()
                            return
                        }
                        // 标点之类：先把拼音串上屏，再输入标点（成对符号自动补全并停在中间）
                        if (composing.isNotEmpty()) commitComposition()
                        if (!commitPaired(text)) service.commitText(text)
                        return
                    }

                    // 英文：字母直接上屏，同时记下当前单词做补全
                    if (text.length == 1 && text[0].isLetter()) {
                        englishWord.append(text.lowercase())
                        service.commitText(text)
                        refreshCandidates()
                        return
                    }
                    if (text == " ") {
                        // 双空格 → 「句号 + 空格」，并自动大写下一个字母
                        val now = android.os.SystemClock.uptimeMillis()
                        if (now - lastSpaceAt < 700L && service.textBeforeCursor(1) == " ") {
                            service.backspace()
                            service.commitText(". ")
                            surface.setShiftOnce()
                        } else {
                            service.commitText(" ")
                        }
                        lastSpaceAt = now
                        englishWord.clear()
                        refreshCandidates()
                        return
                    }
                    englishWord.clear()
                    // 成对符号先处理：不加尾随空格，也不触发自动大写
                    if (commitPaired(text)) {
                        refreshCandidates()
                        return
                    }
                    if (text in ".!?…") {
                        // 句尾标点：标点 + 空格 + 自动大写
                        service.commitText("$text ")
                        surface.setShiftOnce()
                    } else if (text in ",;:，；：") {
                        // 其他标点：标点 + 空格，不大写
                        service.commitText("$text ")
                    } else {
                        service.commitText(text)
                    }
                    refreshCandidates()
                }

                override fun onBackspace() {
                    if (service.prefs.chineseMode) {
                        if (RimeEngine.isReady()) {
                            if (RimeEngine.rawInput().isNotEmpty()) {
                                RimeEngine.backspace()
                                syncRimeState()
                                return
                            }
                        } else if (composing.isNotEmpty()) {
                            composing.deleteCharAt(composing.length - 1)
                            if (composing.isEmpty()) {
                                service.finishComposing()
                            } else {
                                service.setComposingText(composing.toString())
                            }
                            refreshCandidates()
                            return
                        }
                    } else if (englishWord.isNotEmpty()) {
                        englishWord.deleteCharAt(englishWord.length - 1)
                        service.backspace()
                        refreshCandidates()
                        return
                    }
                    service.backspace()
                }

                override fun onEnter() {
                    if (service.prefs.chineseMode && RimeEngine.isReady() && RimeEngine.rawInput().isNotEmpty()) {
                        commitRimeText()
                    } else if (composing.isNotEmpty()) {
                        commitComposition()
                    }
                    englishWord.clear()
                    refreshCandidates()
                    service.enter()
                }
                override fun onHide() = service.requestHideSelf(0)
                override fun onClipboard() {
                    emojiPanel.hide()
                    symbolPanel.hide()
                    panel.toggle(service.clips.items())
                }
                override fun onSettings() = service.openSettings()
                override fun onEmoji() {
                    panel.hide()
                    symbolPanel.hide()
                    emojiPanel.toggle()
                }

                /** 语言键：点一下切中英，长按切系统输入法。 */
                override fun onLanguage() = toggleLanguage()

                override fun onSwitchIme() = service.showImePicker()

                override fun onSymbols() {
                    panel.hide()
                    emojiPanel.hide()
                    symbolPanel.toggle()
                }

                override fun onCursorMove(steps: Int) = service.moveCursor(steps)
                override fun onFeedback(strength: Int) = service.feedback(this@ImeView, strength)
            }
        }

        clipPill = TextView(service).apply {
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.CENTER_VERTICAL
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            letterSpacing = 0.02f
            setPadding(dp(14).toInt(), 0, dp(14).toInt(), 0)
        }

        gear = TextView(service).apply {
            text = "⚙"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            isClickable = true
            setOnClickListener { service.openSettings() }
        }

        langButton = TextView(service).apply {
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            isClickable = true
            setOnClickListener { toggleLanguage() }
        }

        candidateRow = android.widget.LinearLayout(service).apply {
            orientation = android.widget.LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4f).toInt(), 0, dp(4f).toInt(), 0)
        }

        candidateScroll = android.widget.HorizontalScrollView(service).apply {
            isHorizontalScrollBarEnabled = false
            visibility = GONE
            addView(candidateRow)
        }

        PinyinEngine.setOnLoaded { post { refreshCandidates() } }

        panel = ClipboardPanel(service)
        emojiPanel = EmojiPanel(service)
        symbolPanel = SymbolPanel(service).apply {
            onEmoji = {
                symbolPanel.hide()
                emojiPanel.show()
            }
        }

        surface.onPressVisualChanged = { invalidate() }

        addView(surface)
        addView(clipPill)
        addView(candidateScroll)
        addView(langButton)
        addView(gear)
        addView(panel)
        addView(emojiPanel)
        addView(symbolPanel)
    }

    fun onShow() {
        dark = Theme.isDark(service, service.prefs)
        glassActive = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S &&
            service.prefs.blurEnabled
        edgePaint.strokeWidth = dp(1f)
        surface.setDark(dark)
        surface.setGlass(glassActive)
        accentColor = Theme.accent(service, service.prefs)
        surface.setAccent(accentColor)
        emojiPanel.setDark(dark)
        symbolPanel.setDark(dark)
        applyColors()
        service.clips.addListener(clipListener)
        refreshClipPill()
        composing.clear()
        englishWord.clear()
        updateLangButton()
        refreshCandidates()
        PinyinEngine.warmUp(service)
        surface.setSwipeStyle(service.prefs.swipeStyle)
        surface.setChineseMode(service.prefs.chineseMode)
        // Rime 首次启动要复制数据 + 部署词库，放后台；就绪后自动生效
        if (!RimeEngine.isReady()) {
            Thread {
                RimeEngine.ensureStarted(service)
                post {
                    RimeEngine.clear()
                    refreshCandidates()
                }
            }.apply { isDaemon = true }.start()
        } else {
            RimeEngine.clear()
        }

        // 上浮入场
        alpha = 0f
        translationY = dp(22f)
        animate().alpha(1f).translationY(0f).setDuration(180).start()
    }

    fun onHide() {
        service.clips.removeListener(clipListener)
        panel.hide()
        emojiPanel.hide()
        surface.cancelPopup()
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        // 系统切深浅色时键盘跟着换
        val nowDark = Theme.isDark(service, service.prefs)
        if (nowDark != dark) {
            dark = nowDark
            surface.setDark(dark)
            applyColors()
            invalidate()
        }
    }

    private fun applyColors() {
        val textColor = if (dark) 0xFFA9AEB8.toInt() else 0xFF6B7178.toInt()
        val gearColor = if (dark) 0xFF8E939B.toInt() else 0xFF9AA0A8.toInt()
        clipPill.setTextColor(textColor)
        gear.setTextColor(gearColor)
        clipPill.background = pillBackground(if (dark) 0x1FFFFFFF else 0x66FFFFFF)
        panel.setDark(dark)
        invalidate()
    }

    private fun pillBackground(color: Int): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(15f)
        setColor(color)
    }

    @SuppressLint("SetTextI18n")
    fun refreshClipPill() {
        val latest = service.clips.latest()
        clipPill.text = if (latest.isNullOrEmpty()) {
            resources.getString(R.string.clipboard_empty)
        } else {
            latest.replace('\n', ' ')
        }
        clipPill.setOnClickListener { service.pasteLatestClip() }
        clipPill.setOnLongClickListener {
            emojiPanel.hide()
            panel.show(service.clips.items())
            true
        }
    }

    private fun dp(value: Int): Int = (value * density).toInt()

    private fun dp(value: Float): Float = value * density

    private fun toggleLanguage() {
        // 切换前把还在拼的内容清掉，避免拼音留在输入框里
        if (RimeEngine.isReady()) {
            RimeEngine.clear()
            service.clearComposing()
        }
        service.prefs.chineseMode = !service.prefs.chineseMode
        surface.setChineseMode(service.prefs.chineseMode)
        android.util.Log.d("GlassIME", "lang toggled -> chineseMode=${service.prefs.chineseMode}")
        composing.clear()
        englishWord.clear()
        refreshCandidates()
        updateLangButton()
        service.feedback(this, Haptics.LIGHT)
    }

    private fun updateLangButton() {
        langButton.text = if (service.prefs.chineseMode) "中" else "EN"
        langButton.setTextColor(
            if (service.prefs.chineseMode) {
                if (dark) Theme.blend(accentColor, 0xFFFFFFFF.toInt(), 0.3f) else accentColor
            } else {
                if (dark) 0xFF8E939B.toInt() else 0xFF8A9099.toInt()
            },
        )
    }

    /** 把当前拼音串上屏：优先第一个候选，没有候选就上原始字母。 */
    private fun commitComposition() {
        val raw = composing.toString()
        if (raw.isEmpty()) return
        val word = candidates.firstOrNull() ?: raw
        service.commitReplacingComposing(word)
        composing.clear()
        refreshCandidates()
    }

    private fun refreshCandidates() {
        val rimeReady = RimeEngine.isReady()
        val rimeComposing = rimeReady && RimeEngine.rawInput().isNotEmpty()
        val chineseActive = service.prefs.chineseMode && (rimeComposing || composing.isNotEmpty())
        val englishActive = !service.prefs.chineseMode && englishWord.length >= 2
        val active = chineseActive || englishActive
        clipPill.visibility = if (active) INVISIBLE else VISIBLE
        candidateScroll.visibility = if (active) VISIBLE else GONE
        candidateRow.removeAllViews()
        candidateScroll.scrollTo(0, 0)
        if (!active) {
            candidates = emptyList()
            return
        }

        candidates = when {
            chineseActive && rimeReady -> RimeEngine.candidates(30)
            chineseActive -> PinyinEngine.suggest(service, composing.toString())
            else -> EnglishEngine.suggest(service, englishWord.toString())
        }

        if (candidates.isEmpty()) {
            if (chineseActive) {
                val fallback = if (rimeReady) RimeEngine.rawInput() else composing.toString()
                candidateRow.addView(candidateChip(fallback, primary = false, number = 0) {
                    if (rimeReady) commitRimeText() else commitComposition()
                })
            }
            return
        }
        val candKey = candidates.joinToString("|")
        if (candKey != lastLoggedCands) {
            lastLoggedCands = candKey
            android.util.Log.d("GlassIME", "candidates: $candKey")
        }
        candidates.forEachIndexed { index, word ->
            val primary = index == 0
            candidateRow.addView(candidateChip(word, primary, index + 1) {
                if (chineseActive && rimeReady) {
                    commitRimeCandidate(index)
                } else if (chineseActive) {
                    service.commitReplacingComposing(word)
                    composing.clear()
                    refreshCandidates()
                } else {
                    applyEnglishSuggestion(word)
                }
                service.feedback(this, Haptics.LIGHT)
            })
        }
    }

    // ---- Rime 路径 ----

    private fun handleRimeText(text: String) {
        when {
            text == " " -> {
                if (RimeEngine.rawInput().isNotEmpty()) {
                    commitRimeText()
                } else {
                    service.commitText(" ")
                }
            }
            text.length == 1 && text[0].isLetter() -> {
                RimeEngine.sendChar(text[0])
                syncRimeState()
            }
            else -> {
                // 标点：先把当前候选上屏，再输入标点（成对符号自动补全并停在中间）
                if (RimeEngine.rawInput().isNotEmpty()) commitRimeText()
                if (!commitPaired(text)) service.commitText(text)
            }
        }
    }

    /** 成对符号：'(' → '()'，上屏后光标停在中间；引号连按两次补收尾。 */
    private fun commitPaired(text: String): Boolean {
        val pair = pairedSymbols[text]
        if (pair != null) {
            val (open, close) = pair
            // 光标正好在「开符号 + 收符号」中间，再打收符号就跳过去，不重复插
            if (service.textBeforeCursor(1) == open && service.textAfterCursor(1) == close) {
                service.moveCursorBy(1)
                return true
            }
            service.commitText(open + close)
            service.moveCursorBy(-1)
            return true
        }
        val open = closingParents[text] ?: return false
        if (service.textBeforeCursor(1) == open) {
            // 前面已经是开符号（光标在中间），补上收符号
            service.commitText(text)
            return true
        }
        return false
    }

    /** 把 Rime 的组合状态同步到输入框和候选栏。 */
    private fun syncRimeState() {
        val raw = RimeEngine.rawInput()
        val preedit = RimeEngine.preedit().ifEmpty { raw }
        composing.clear()
        if (raw.isNotEmpty()) composing.append(raw)
        if (preedit.isEmpty()) {
            service.finishComposing()
        } else {
            service.setComposingText(preedit)
        }
        refreshCandidates()
    }

    private fun commitRimeCandidate(index: Int) {
        val text = RimeEngine.select(index)
        if (!text.isNullOrEmpty()) {
            service.commitReplacingComposing(text)
        } else {
            service.clearComposing()
        }
        composing.clear()
        refreshCandidates()
    }

    /** 空格/回车：提交当前拼写（优先第一个候选）。 */
    private fun commitRimeText() {
        var text = RimeEngine.select(0)
        if (text == null) text = RimeEngine.commitComposition()
        if (!text.isNullOrEmpty()) {
            service.commitReplacingComposing(text)
        } else {
            service.clearComposing()
        }
        composing.clear()
        refreshCandidates()
    }

    /** 用补全的词替换掉刚打的半截单词。 */
    private fun applyEnglishSuggestion(word: String) {
        val typed = englishWord.toString()
        if (typed.isEmpty()) return
        if (service.textBeforeCursor(typed.length) == typed) {
            service.deleteBefore(typed.length)
        }
        service.commitText("$word ")
        englishWord.clear()
        refreshCandidates()
    }

    private fun candidateChip(text: String, primary: Boolean, number: Int, onClick: () -> Unit): TextView =
        TextView(service).apply {
            if (number > 0) {
                // 主流中文输入法风格：候选前面带小号序号
                val label = "$number. $text"
                val span = android.text.SpannableString(label)
                span.setSpan(
                    android.text.style.RelativeSizeSpan(0.6f), 0, label.indexOf(' '),
                    android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                )
                span.setSpan(
                    android.text.style.ForegroundColorSpan(
                        if (dark) 0xFF9AA0A6.toInt() else 0xFF9AA0A6.toInt(),
                    ),
                    0, label.indexOf(' '),
                    android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                )
                setText(span)
            } else {
                setText(text)
            }
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            setPadding(dp(12f).toInt(), 0, dp(12f).toInt(), 0)
            setTextColor(
                when {
                    primary -> if (dark) Theme.blend(accentColor, 0xFFFFFFFF.toInt(), 0.3f) else accentColor
                    dark -> 0xFFE8EAED.toInt()
                    else -> 0xFF1B1D24.toInt()
                },
            )
            layoutParams = android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
                android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
            )
            setOnClickListener { onClick() }
        }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val maxHeight = MeasureSpec.getSize(heightMeasureSpec)
        val mode = MeasureSpec.getMode(heightMeasureSpec)
        val metrics = resources.displayMetrics

        // 用屏幕宽高判断方向；不能用系统给的 maxHeight，它会随着窗口高度来回变。
        // 键盘高度按设备类型区分：
        //  - 平板（最短边 >= 600dp）维持原来的大键盘比例（长边 34%）
        //  - 手机用紧凑公式，避免按键跟着屏高变得巨大
        val portrait = metrics.heightPixels >= metrics.widthPixels
        val longSideDp = maxOf(metrics.widthPixels, metrics.heightPixels) / density
        val shortSideDp = minOf(metrics.widthPixels, metrics.heightPixels) / density
        val isTablet = shortSideDp >= 600f
        val keyboardDp = if (isTablet) {
            ((if (portrait) longSideDp else shortSideDp) * 0.34f).coerceIn(250f, 430f)
        } else if (portrait) {
            (shortSideDp * 0.58f).coerceIn(190f, 285f)
        } else {
            (shortSideDp * 0.55f).coerceIn(160f, 230f)
        }
        val bottomPad = service.prefs.bottomPadDp
        var height = dp(CLIP_BAR_HEIGHT_DP + keyboardDp + bottomPad).toInt()
        if (mode != MeasureSpec.UNSPECIFIED) {
            height = minOf(height, maxHeight)
        }
        if (lastLoggedDp != keyboardDp.toInt() || lastLoggedH != height) {
            lastLoggedDp = keyboardDp.toInt()
            lastLoggedH = height
            android.util.Log.d(
                "GlassIME",
                "ime size: portrait=$portrait shortSide=${shortSideDp.toInt()}dp keyboard=${keyboardDp.toInt()}dp pad=${bottomPad}dp bar=${CLIP_BAR_HEIGHT_DP}dp total=${height}px",
            )
        }
        setMeasuredDimension(width, height)

        val exactlyW = MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY)
        val exactlyH = MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY)
        surface.measure(exactlyW, exactlyH)
        clipPill.measure(
            MeasureSpec.makeMeasureSpec(width - dp(110f).toInt(), MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(dp(30f).toInt(), MeasureSpec.EXACTLY),
        )
        candidateScroll.measure(
            MeasureSpec.makeMeasureSpec(width - dp(110f).toInt(), MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(dp(32f).toInt(), MeasureSpec.EXACTLY),
        )
        langButton.measure(
            MeasureSpec.makeMeasureSpec(dp(44f).toInt(), MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(dp(30f).toInt(), MeasureSpec.EXACTLY),
        )
        gear.measure(
            MeasureSpec.makeMeasureSpec(dp(44f).toInt(), MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(dp(40f).toInt(), MeasureSpec.EXACTLY),
        )
        panel.measure(exactlyW, exactlyH)
        emojiPanel.measure(exactlyW, exactlyH)
        symbolPanel.measure(
            exactlyW,
            MeasureSpec.makeMeasureSpec((height - dp(CLIP_BAR_HEIGHT_DP).toInt()).coerceAtLeast(1), MeasureSpec.EXACTLY),
        )
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val width = r - l
        val height = b - t
        val barH = dp(CLIP_BAR_HEIGHT_DP).toInt()
        val bottomGap = dp(4f).toInt()
        val bottomPad = dp(service.prefs.bottomPadDp.toFloat()).toInt()

        clipPill.layout(dp(6f).toInt(), dp(7f).toInt(), width - dp(104f).toInt(), dp(37f).toInt())
        candidateScroll.layout(dp(6f).toInt(), dp(7f).toInt(), width - dp(104f).toInt(), dp(39f).toInt())
        langButton.layout(width - dp(98f).toInt(), dp(7f).toInt(), width - dp(54f).toInt(), dp(37f).toInt())
        gear.layout(width - dp(52f).toInt(), dp(4f).toInt(), width - dp(4f).toInt(), dp(40f).toInt())

        // 底下留出可调高度的抬高底栏（手机上手势条区域不够高时用）
        surface.layout(0, barH, width, height - bottomGap - bottomPad)
        panel.layout(0, 0, width, height)
        emojiPanel.layout(0, 0, width, height)
        symbolPanel.layout(0, barH, width, height)
    }

    override fun generateDefaultLayoutParams(): LayoutParams =
        LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)

    override fun generateLayoutParams(attrs: android.util.AttributeSet): LayoutParams =
        LayoutParams(context, attrs)

    override fun generateLayoutParams(p: LayoutParams): LayoutParams = p

    /** 符号页盖住键盘时把按键层隐藏，避免两层叠在一起糊成一片。 */
    private fun syncSymbolPageLayers() {
        val target = if (symbolPanel.visibility == android.view.View.VISIBLE) {
            android.view.View.INVISIBLE
        } else {
            android.view.View.VISIBLE
        }
        if (surface.visibility != target) surface.visibility = target
    }

    override fun dispatchDraw(canvas: Canvas) {
        syncSymbolPageLayers()
        // 输入法窗口不一定收得到 onConfigurationChanged，
        // 每帧顺手对一下主题，系统切深浅色时不会出现「面板黑了、按键还是白的」
        val nowDark = Theme.isDark(service, service.prefs)
        if (nowDark != dark) {
            dark = nowDark
            surface.setDark(dark)
            emojiPanel.setDark(dark)
        symbolPanel.setDark(dark)
            applyColors()
        }
        super.dispatchDraw(canvas)
        drawKeyBubble(canvas)
        drawVariantPopup(canvas)
    }

    /** 长按字母弹出的变体条。 */
    private fun drawVariantPopup(canvas: Canvas) {
        if (!surface.isPopupActive()) return
        val row = surface.popupRowRect() ?: return
        val variants = surface.popupVariants()
        if (variants.isEmpty()) return
        val selected = surface.popupSelected()

        val top0 = surface.top.toFloat()
        val r = RectF(row.left, row.top + top0, row.right, row.bottom + top0)
        val pad = dp(6f)
        val container = RectF(r.left - pad, r.top - pad, r.right + pad, r.bottom + pad)
        if (container.top < dp(4f)) {
            val shift = dp(4f) - container.top
            container.offset(0f, shift)
            r.offset(0f, shift)
        }

        bubblePaint.shader = null
        bubblePaint.color = if (dark) 0x66000000 else 0x33000000
        val shadow = RectF(container)
        shadow.offset(0f, dp(4f))
        canvas.drawRoundRect(shadow, dp(18f), dp(18f), bubblePaint)

        bubblePaint.color = if (dark) 0xF71C1F25.toInt() else 0xF7FFFFFF.toInt()
        canvas.drawRoundRect(container, dp(18f), dp(18f), bubblePaint)

        edgePaint.color = if (dark) 0x33FFFFFF else 0xCCFFFFFF.toInt()
        edgePaint.style = Paint.Style.STROKE
        canvas.drawRoundRect(container, dp(18f), dp(18f), edgePaint)

        val itemW = r.width() / variants.size
        for (i in variants.indices) {
            val cx = r.left + itemW * (i + 0.5f)
            if (i == selected) {
                bubblePaint.color = (0x33 shl 24) or (accentColor and 0xFFFFFF)
                canvas.drawRoundRect(
                    RectF(cx - itemW / 2f + dp(2f), r.top, cx + itemW / 2f - dp(2f), r.bottom),
                    dp(12f), dp(12f), bubblePaint,
                )
            }
            bubbleTextPaint.color = if (dark) 0xFFF5F6F8.toInt() else 0xFF101215.toInt()
            bubbleTextPaint.textSize = minOf(r.height() * 0.54f, itemW * 0.62f)
            val baseline = r.centerY() - (bubbleTextPaint.ascent() + bubbleTextPaint.descent()) / 2f
            canvas.drawText(variants[i], cx, baseline, bubbleTextPaint)
        }
    }

    /** 按下的字母在键上方浮起来，画在父容器上才能越出键盘的边界。 */
    private fun drawKeyBubble(canvas: Canvas) {
        if (surface.isPopupActive()) return
        val label = surface.previewLabel() ?: return
        val keyRect = surface.previewRect() ?: return
        val progress = surface.previewProgress()
        if (progress <= 0.05f) return

        val top0 = surface.top.toFloat()
        val r = RectF(keyRect.left, keyRect.top + top0, keyRect.right, keyRect.bottom + top0)

        val bubbleH = r.height() * 1.18f
        val bubbleW = r.width() * 1.06f
        val cx = r.centerX()
        val preferredTop = r.top - bubbleH - dp(6f)
        val top = maxOf(preferredTop, dp(4f))
        val scale = 0.9f + 0.1f * progress
        val halfW = bubbleW / 2f * scale
        val halfH = bubbleH / 2f * scale
        val centerY = top + bubbleH / 2f
        val bubble = RectF(cx - halfW, centerY - halfH, cx + halfW, centerY + halfH)

        // 投影
        bubblePaint.shader = null
        bubblePaint.color = if (dark) 0x66000000 else 0x33000000
        val shadow = RectF(bubble)
        shadow.offset(0f, dp(3f))
        canvas.drawRoundRect(shadow, dp(14f), dp(14f), bubblePaint)

        bubblePaint.shader = LinearGradient(
            bubble.left, bubble.top, bubble.left, bubble.bottom,
            if (dark) 0xFF2A2E36.toInt() else 0xFFFFFFFF.toInt(),
            if (dark) 0xFF1B1E24.toInt() else 0xFFEFF3F8.toInt(),
            Shader.TileMode.CLAMP,
        )
        canvas.drawRoundRect(bubble, dp(14f), dp(14f), bubblePaint)
        bubblePaint.shader = null

        edgePaint.color = if (dark) 0x40FFFFFF else 0xE6FFFFFF.toInt()
        edgePaint.style = Paint.Style.STROKE
        canvas.drawRoundRect(bubble, dp(14f), dp(14f), edgePaint)

        bubbleTextPaint.color = if (dark) 0xFFF5F6F8.toInt() else 0xFF101215.toInt()
        bubbleTextPaint.textSize = minOf(bubble.height() * 0.5f, bubble.width() * 0.6f)
        val baseline = bubble.centerY() - (bubbleTextPaint.ascent() + bubbleTextPaint.descent()) / 2f
        canvas.drawText(label, bubble.centerX(), baseline, bubbleTextPaint)
    }

    override fun onDraw(canvas: Canvas) {
        val w = width
        val h = height
        val radius = dp(30f)

        bgPath.reset()
        bgRect.set(0f, 0f, w.toFloat(), h + radius)
        bgPath.addRoundRect(bgRect, floatArrayOf(radius, radius, radius, radius, 0f, 0f, 0f, 0f), Path.Direction.CW)

        bgPaint.shader = when {
            !glassActive && dark ->
                LinearGradient(0f, 0f, 0f, h.toFloat(), 0xFF15171C.toInt(), 0xFF15171C.toInt(), Shader.TileMode.CLAMP)
            !glassActive ->
                LinearGradient(0f, 0f, 0f, h.toFloat(), 0xFFF4F6F9.toInt(), 0xFFF4F6F9.toInt(), Shader.TileMode.CLAMP)
            dark ->
                LinearGradient(0f, 0f, 0f, h.toFloat(), 0xEE17191E.toInt(), 0xE0111317.toInt(), Shader.TileMode.CLAMP)
            else ->
                LinearGradient(0f, 0f, 0f, h.toFloat(), 0xDCF7F9FC.toInt(), 0xCCEFF3F7.toInt(), Shader.TileMode.CLAMP)
        }
        canvas.drawPath(bgPath, bgPaint)

        // 顶部一条高光，玻璃的边
        edgePaint.color = if (dark) 0x1FFFFFFF else 0x59FFFFFF
        edgePaint.style = Paint.Style.STROKE
        canvas.drawPath(bgPath, edgePaint)

        // 顶上那根小横条，暗示可以拖动
        handlePaint.color = if (dark) 0x2EFFFFFF else 0x1F000000
        canvas.drawRoundRect(
            RectF(w / 2f - dp(20f), dp(6f), w / 2f + dp(20f), dp(10f)),
            dp(2f), dp(2f), handlePaint,
        )

        super.onDraw(canvas)
    }

    companion object {
        private const val CLIP_BAR_HEIGHT_DP = 46f
        private const val LIMIT_CANDIDATES = 9
    }
}
