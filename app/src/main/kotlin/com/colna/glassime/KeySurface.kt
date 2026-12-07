package com.colna.glassime

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator

/**
 * 键盘本体：自己画每一颗键，自己处理触摸。
 * 不用 KeyboardView 是因为它已经废弃，而且按键的音效震动钩子不够细。
 */
class KeySurface(context: Context) : View(context) {

    interface Listener {
        fun onText(text: String)
        fun onBackspace()
        fun onEnter()
        fun onHide()
        fun onClipboard()
        fun onSettings()

        fun onEmoji()

        /** 切中英。 */
        fun onLanguage()

        /** 弹系统输入法选择器。 */
        fun onSwitchIme()

        /** 打开可滑动的符号面板。 */
        fun onSymbols()

        /** 空格左右滑动时移动光标，正负表示方向。 */
        fun onCursorMove(steps: Int)

        /** strength: Haptics.LIGHT / Haptics.MEDIUM */
        fun onFeedback(strength: Int)
    }

    private val density = resources.displayMetrics.density
    private val handler = Handler(Looper.getMainLooper())

    private val keyPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1f)
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
    }
    private val bubblePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    /** 键上角的小号符号提示（上滑/下滑会出什么）。 */
    private val hintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    }
    private val bubbleTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }

    private val mediumTypeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    private val regularTypeface = Typeface.create("sans-serif", Typeface.NORMAL)

    private val keys = ArrayList<Key>()
    private val rects = ArrayList<RectF>()

    var listener: Listener? = null

    private var mode = KeyboardLayout.MODE_LETTERS
    private var shiftState = 0 // 0 关闭 / 1 单击大写 / 2 锁定大写
    private var pressed = -1
    private var longPressConsumed = false
    private var repeatActive = false
    private var lastShiftTap = 0L
    private var lastLoggedW = -1
    private var lastLoggedH = -1
    private var lastLoggedMode = -1
    private var dark = false
    private var glass = true
    private var accent = 0xFF3B70E8.toInt()
    private var accentDark = 0xFF2F65D0.toInt()

    private var pressProgress = 0f
    private var pressAnimator: ValueAnimator? = null

    /** 父容器要跟着重绘，气泡才能画在键盘上方的区域里。 */
    var onPressVisualChanged: (() -> Unit)? = null

    // 长按变体
    private var popupActive = false
    private var popupVariants: List<String> = emptyList()
    private var popupSelected = 0
    private var popupAnchor: RectF? = null
    private var downX = 0f
    private var downY = 0f
    private val touchSlop = android.view.ViewConfiguration.get(context).scaledTouchSlop

    // 空格滑动移光标
    private var cursorSteps = 0
    private var cursorMoved = false
    /** 这一次按下之后手指是否真的移动超过 touchSlop。 */
    private var movedBeyondSlop = false

    // 上滑/下滑出符号
    private var swipeDir = 0 // 0 无 / 1 上滑 / 2 下滑
    private val swipeThreshold = dp(26f)

    /** 滑动符号表：26 个字母各对应一个互不重复的符号。 */
    private val symbolLayer: Map<Char, String> = buildMap {
        val letters = "qwertyuiopasdfghjklzxcvbnm"
        val symbols = "1234567890!?@#$%&*-=()[]{}/"
        letters.forEachIndexed { index, ch ->
            if (index < symbols.length) put(ch, symbols[index].toString())
        }
    }

    /** 滑动符号方向：0 = 微信式（上滑出符号）/ 1 = Gboard 式（下滑出符号）/ 2 = 关闭 */
    private var swipeStyle = 0

    /** 当前是否中文模式：决定「。」/「.」和句读键的显示。 */
    private var chineseMode = true

    fun setChineseMode(chinese: Boolean) {
        if (chinese != chineseMode) {
            chineseMode = chinese
            rebuildLabels()
        }
    }

    /** 句读键的显示文字：中文「，」，英文「,」。 */
    private fun punctLabel(): String = if (chineseMode) "，" else ","

    fun setSwipeStyle(style: Int) {
        if (style != swipeStyle) {
            swipeStyle = style
            invalidate()
        }
    }

    /** 「符号」键上滑弹出的快捷符号列表（可滚动）。 */
    private val quickSymbols = listOf(
        "，", "。", "！", "？", "、", "；", "：", "…", "—", "·",
        "“", "”", "‘", "’", "（", "）", "【", "】", "《", "》", "「", "」",
        "+", "−", "×", "÷", "=", "≠", "≈", "≤", "≥", "±", "%", "√", "°",
        "@", "#", "&", "*", "/", "\\", "|", "~", "_", "^", "￥",
    )
    private var quickActive = false
    private var quickSelected = 0
    /** 列表滚动的连续位置（以「项」为单位，带小数，用来做平滑滚动动画）。 */
    private var quickPos = 0f
    private var quickAnchor: RectF? = null
    /** 上方空间不够时向下展开。 */
    private var quickDownward = false
    /** 边缘自动滚动速度：正数往后滚，负数往前滚，单位「项/秒」。 */
    private var quickScrollSpeed = 0f
    private var quickTickerRunning = false
    /** 弹出/收起动画进度 0..1。 */
    private var quickAppear = 0f
    private var quickAnimator: ValueAnimator? = null

    private val quickTicker = object : Runnable {
        override fun run() {
            if (!quickActive) {
                quickTickerRunning = false
                return
            }
            val visible = quickVisibleCount()
            val maxPos = (quickSymbols.size - visible).coerceAtLeast(0).toFloat()
            val delta = quickScrollSpeed * TICK_MS / 1000f
            val next = (quickPos + delta).coerceIn(0f, maxPos)
            if (next != quickPos) {
                quickPos = next
                quickSelected = if (quickScrollSpeed > 0f) {
                    (quickPos.toInt() + visible - 1).coerceAtMost(quickSymbols.size - 1)
                } else {
                    quickPos.toInt().coerceAtLeast(0)
                }
                invalidate()
                onPressVisualChanged?.invoke()
            }
            if (quickScrollSpeed != 0f) {
                handler.postDelayed(this, TICK_MS.toLong())
            } else {
                quickTickerRunning = false
            }
        }
    }

    /** 字号/格子大小随屏幕高度自适应，平板大手机小但都在可读范围。 */
    private fun quickItemHeight(): Float =
        (height * 0.085f).coerceIn(dp(44f), dp(72f))

    private fun quickVisibleCount(): Int {
        val anchor = quickAnchor ?: return 1
        val itemH = quickItemHeight()
        val available = if (quickDownward) {
            (height - anchor.bottom - dp(8f)).coerceAtLeast(0f)
        } else {
            (anchor.top - dp(8f)).coerceAtLeast(0f)
        }
        return (available / itemH).toInt().coerceAtLeast(1)
    }

    private fun openQuickSymbols() {
        quickActive = true
        quickSelected = 0
        quickPos = 0f
        quickScrollSpeed = 0f
        val keyRect = if (pressed in keys.indices) RectF(rects[pressed]) else RectF()
        quickAnchor = keyRect
        quickDownward = keyRect.top < quickItemHeight() * 2f
        animateQuickAppear(1f)
    }

    /** 弹出/收起的缩放 + 淡入淡出。 */
    private fun animateQuickAppear(target: Float) {
        quickAnimator?.cancel()
        quickAnimator = ValueAnimator.ofFloat(quickAppear, target).apply {
            duration = if (target > quickAppear) 150L else 110L
            interpolator = DecelerateInterpolator()
            addUpdateListener { anim ->
                quickAppear = anim.animatedValue as Float
                invalidate()
                onPressVisualChanged?.invoke()
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    if (quickAppear <= 0.01f) {
                        quickActive = false
                        quickAnchor = null
                    }
                }
            })
        }.also { it.start() }
    }

    /**
     * 手指在窗口内 → 直接选对应项；
     * 越过窗口顶端/底端 → 边缘自动滚动，离边缘越远滚得越快。
     */
    private fun updateQuickSelection(y: Float) {
        val anchor = quickAnchor ?: return
        val itemH = quickItemHeight()
        val visible = quickVisibleCount()

        val nearEdge = if (quickDownward) anchor.bottom + dp(8f) else anchor.top - dp(8f)
        val farEdge = if (quickDownward) nearEdge + visible * itemH else nearEdge - visible * itemH

        val beyondFar = if (quickDownward) (y - farEdge) else (farEdge - y)
        val beyondNear = if (quickDownward) (nearEdge - y) else (y - nearEdge)

        when {
            beyondFar > 0f -> setQuickScroll((beyondFar / itemH * SPEED_GAIN).coerceIn(0f, MAX_SPEED))
            beyondNear > 0f -> setQuickScroll(-(beyondNear / itemH * SPEED_GAIN).coerceIn(0f, MAX_SPEED))
            else -> {
                setQuickScroll(0f)
                val local = ((nearEdge - y) / itemH * (if (quickDownward) -1f else 1f)).toInt()
                    .coerceIn(0, visible - 1)
                val index = (quickPos.toInt() + local).coerceIn(0, quickSymbols.size - 1)
                if (index != quickSelected) {
                    quickSelected = index
                    invalidate()
                    onPressVisualChanged?.invoke()
                }
            }
        }
    }

    private fun setQuickScroll(speed: Float) {
        quickScrollSpeed = speed
        if (speed != 0f) {
            if (!quickTickerRunning) {
                quickTickerRunning = true
                handler.post(quickTicker)
            }
        } else if (quickTickerRunning) {
            handler.removeCallbacks(quickTicker)
            quickTickerRunning = false
        }
    }

    private fun closeQuickSymbols() {
        setQuickScroll(0f)
        if (quickAppear > 0.01f) {
            animateQuickAppear(0f)
        } else {
            quickActive = false
            quickAnchor = null
        }
    }

    /** 画快捷符号列：连续滚动（小数偏移）+ 弹出缩放淡入。 */
    private fun drawQuickSymbols(canvas: Canvas) {
        val anchor = quickAnchor ?: return
        val appear = quickAppear.coerceIn(0f, 1f)
        if (appear <= 0.01f) return
        val itemH = quickItemHeight()
        val visible = quickVisibleCount()
        val base = quickPos.toInt().coerceAtLeast(0)
        val shift = (quickPos - base) * itemH
        // 弹出时从按键方向滑出来
        val gap = dp(8f) * appear
        val alpha = (255 * appear).toInt().coerceIn(0, 255)
        val left = anchor.left
        val right = anchor.right

        for (slot in 0 until visible + 1) {
            val index = base + slot
            if (index >= quickSymbols.size) break
            val rect = if (quickDownward) {
                val top = anchor.bottom + gap + slot * itemH - shift
                RectF(left, top + dp(2f), right, top + itemH - dp(2f))
            } else {
                val itemBottom = anchor.top - gap - slot * itemH + shift
                RectF(left, itemBottom - itemH + dp(2f), right, itemBottom - dp(2f))
            }
            if (rect.bottom < 0f || rect.top > height) continue
            val selected = index == quickSelected
            bubblePaint.shader = null
            bubblePaint.color = when {
                selected -> accent
                dark -> 0xF22A2D33.toInt()
                else -> 0xFAFFFFFF.toInt()
            }
            bubblePaint.alpha = alpha
            // 和符号页的按键一致：10dp 圆角卡片
            canvas.drawRoundRect(rect, dp(10f), dp(10f), bubblePaint)
            bubblePaint.alpha = 255
            if (selected) {
                strokePaint.color = if (dark) 0x66FFFFFF else 0x4D000000
                strokePaint.alpha = alpha
                canvas.drawRoundRect(rect, dp(10f), dp(10f), strokePaint)
                strokePaint.alpha = 255
            }
            bubbleTextPaint.color =
                if (selected) 0xFFFFFFFF.toInt() else if (dark) 0xFFE8EAED.toInt() else 0xFF1B1D24.toInt()
            bubbleTextPaint.alpha = alpha
            val sizeByHeight = rect.height() * 0.56f
            val sizeByWidth = rect.width() * 0.44f
            bubbleTextPaint.textSize = minOf(sizeByHeight, sizeByWidth).coerceAtLeast(dp(14f))
            val baseline = rect.centerY() - (bubbleTextPaint.ascent() + bubbleTextPaint.descent()) / 2f
            canvas.drawText(quickSymbols[index], rect.centerX(), baseline, bubbleTextPaint)
            bubbleTextPaint.alpha = 255
        }
    }

    private fun altSymbol(key: Key, direction: Int): String? {
        if (swipeStyle == 2) return null
        if (key.type != Key.T_CHAR) return null
        // 只认配置的那个方向：上滑式就上滑，Gboard 式就下滑
        val wanted = if (swipeStyle == 0) 1 else 2
        if (direction != wanted) return null
        val ch = key.value?.lowercase()?.firstOrNull() ?: return null
        return symbolLayer[ch]
    }

    /** 句读键长按弹出的常用标点。 */
    private val punctuationRow = listOf("。", "，", "、", "！", "？", "；", "：", "…", "“", "”")

    private val variants: Map<Char, List<String>> = mapOf(
        'a' to listOf("a", "à", "á", "â", "ä", "æ", "ã", "å"),
        'c' to listOf("c", "ç", "ć", "č"),
        'd' to listOf("d", "ď"),
        'e' to listOf("e", "è", "é", "ê", "ë", "ē", "ę"),
        'g' to listOf("g", "ğ"),
        'i' to listOf("i", "ì", "í", "î", "ï", "ī"),
        'l' to listOf("l", "ł"),
        'n' to listOf("n", "ñ", "ń"),
        'o' to listOf("o", "ò", "ó", "ô", "ö", "õ", "ø", "ō"),
        'r' to listOf("r", "ř"),
        's' to listOf("s", "ß", "ś", "š"),
        't' to listOf("t", "ť"),
        'u' to listOf("u", "ù", "ú", "û", "ü", "ū"),
        'y' to listOf("y", "ý", "ÿ"),
        'z' to listOf("z", "ź", "ž"),
    )

    private val longPressRunnable = Runnable { startPopup() }

    /** 语言键长按：弹系统输入法选择器。 */
    private val langImeLongPress = Runnable {
        if (pressed in keys.indices && keys[pressed].type == Key.T_LANGIME) {
            longPressConsumed = true
            listener?.onSwitchIme()
            invalidate()
        }
    }

    private val repeater = object : Runnable {
        override fun run() {
            if (!repeatActive) return
            longPressConsumed = true
            listener?.let {
                it.onBackspace()
                it.onFeedback(Haptics.LIGHT)
            }
            handler.postDelayed(this, REPEAT_INTERVAL_MS)
        }
    }

    init {
        isClickable = true
        isFocusable = false
    }

    fun setDark(dark: Boolean) {
        this.dark = dark
        invalidate()
    }

    /** false = 系统不支持窗口模糊（Android 12 以下），按键退化成纯色，别让人看花眼。 */
    fun setGlass(glass: Boolean) {
        this.glass = glass
        invalidate()
    }

    /** 强调色（回车 / Shift 激活 / 变体选中），默认蓝，可从壁纸取。 */
    fun setAccent(color: Int) {
        accent = color
        accentDark = Theme.darker(color)
        invalidate()
    }

    /** 让下一个字母大写一次（英文句号后自动大写用）。 */
    fun setShiftOnce() {
        if (shiftState == 0) {
            shiftState = 1
            rebuildLabels()
        }
    }

    private fun dp(value: Float) = value * density

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        layoutKeys(w, h)
    }

    private fun layoutKeys(w: Int, h: Int) {
        keys.clear()
        rects.clear()

        val rows = KeyboardLayout.rows(mode, shiftState != 0)
        val rowCount = rows.size

        val sidePad = dp(6f)
        val hGap = dp(4f)
        val vGap = dp(8f)
        val rowHeight = (h - vGap * (rowCount - 1)) / rowCount

        var y = 0f
        for (row in rows) {
            val totalWeight = row.sumOf { it.weight.toDouble() }.toFloat()
            val available = w - sidePad * 2 - hGap * (row.size - 1)
            var x = sidePad
            for (key in row) {
                val width = available * key.weight / totalWeight
                rects.add(RectF(x, y, x + width, y + rowHeight))
                keys.add(key)
                x += width + hGap
            }
            y += rowHeight + vGap
        }
        if (w != lastLoggedW || h != lastLoggedH || mode != lastLoggedMode) {
            lastLoggedW = w
            lastLoggedH = h
            lastLoggedMode = mode
            val sb = StringBuilder()
            for (i in rects.indices) {
                val k = keys[i]
                val r = rects[i]
                sb.append(k.value ?: k.type).append('@').append(r.left.toInt()).append(',').append(r.top.toInt())
                    .append('-').append(r.right.toInt()).append(',').append(r.bottom.toInt()).append(' ')
            }
            android.util.Log.d("GlassIME", "keys: $sb")
        }
    }

    private fun rebuildLabels() {
        layoutKeys(width, height)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        for (i in keys.indices) {
            drawKey(canvas, i, keys[i], rects[i])
        }
        if (quickActive) drawQuickSymbols(canvas)
    }

    /** 当前按下的字符键要显示的气泡内容；不是字符键返回 null。 */
    fun previewLabel(): String? {
        if (pressed !in keys.indices) return null
        val key = keys[pressed]
        if (swipeDir != 0) {
            return altSymbol(key, swipeDir)
        }
        if (key.type != Key.T_CHAR) return null
        var text = key.value ?: return null
        if (shiftState != 0 && text.length == 1 && text[0].isLetter()) text = text.uppercase()
        return text
    }

    fun previewRect(): RectF? = if (pressed in rects.indices) RectF(rects[pressed]) else null

    fun previewProgress(): Float = pressProgress

    // ---- 长按变体条 ----

    fun isPopupActive(): Boolean = popupActive

    fun popupVariants(): List<String> = popupVariants

    fun popupSelected(): Int = popupSelected

    /** 变体条在键盘坐标系里的位置。 */
    fun popupRowRect(): RectF? {
        val anchor = popupAnchor ?: return null
        if (popupVariants.isEmpty()) return null
        var itemW = maxOf(anchor.width() * 0.92f, dp(46f))
        val h = anchor.height() * 0.95f
        // 项目太多时按屏幕宽度缩小，避免 totalW 超过屏幕导致 coerceIn 崩溃
        val available = (width - dp(8f)).coerceAtLeast(dp(40f))
        if (itemW * popupVariants.size > available) {
            itemW = available / popupVariants.size
        }
        val totalW = itemW * popupVariants.size
        val minLeft = dp(4f)
        val maxLeft = (width - totalW - dp(4f)).coerceAtLeast(minLeft)
        var left = anchor.centerX() - totalW / 2f
        left = left.coerceIn(minLeft, maxLeft)
        val top = anchor.top - h - dp(10f)
        return RectF(left, top, left + totalW, top + h)
    }

    private fun startPopup() {
        if (pressed !in keys.indices) return
        val key = keys[pressed]
        if (key.type == Key.T_PUNCT) {
            popupVariants = punctuationRow
            popupSelected = 0
            popupAnchor = RectF(rects[pressed])
            popupActive = true
            longPressConsumed = true
            listener?.onFeedback(Haptics.LIGHT)
            invalidate()
            onPressVisualChanged?.invoke()
            return
        }
        if (key.type != Key.T_CHAR) return
        val ch = key.value?.lowercase()?.firstOrNull() ?: return
        val list = variants[ch] ?: return
        popupVariants = list
        popupSelected = 0
        popupAnchor = RectF(rects[pressed])
        popupActive = true
        longPressConsumed = true
        listener?.onFeedback(Haptics.LIGHT)
        invalidate()
        onPressVisualChanged?.invoke()
    }

    private fun updatePopupSelection(x: Float) {
        val row = popupRowRect() ?: return
        if (popupVariants.isEmpty()) return
        val itemW = row.width() / popupVariants.size
        val index = ((x - row.left) / itemW).toInt().coerceIn(0, popupVariants.size - 1)
        if (index != popupSelected) {
            popupSelected = index
            listener?.onFeedback(Haptics.LIGHT)
            invalidate()
            onPressVisualChanged?.invoke()
        }
    }

    private fun finishPopup() {
        val selected = popupVariants.getOrNull(popupSelected)
        val hadPopup = popupActive
        popupActive = false
        popupVariants = emptyList()
        popupAnchor = null
        invalidate()
        onPressVisualChanged?.invoke()
        if (hadPopup && !selected.isNullOrEmpty()) {
            listener?.onText(selected)
            listener?.onFeedback(Haptics.MEDIUM)
        }
    }

    fun cancelPopup() {
        if (!popupActive) return
        popupActive = false
        popupVariants = emptyList()
        popupAnchor = null
        invalidate()
        onPressVisualChanged?.invoke()
    }

    private fun isModifierKey(key: Key): Boolean = when (key.type) {
        Key.T_SHIFT, Key.T_BACKSPACE, Key.T_MODE, Key.T_SETTINGS, Key.T_CLIPBOARD, Key.T_HIDE,
        Key.T_EMOJI, Key.T_LANGIME, Key.T_SYMBOL -> true
        else -> false
    }

    private fun keyTextColor(key: Key): Int {
        if (key.type == Key.T_ENTER || (key.type == Key.T_SHIFT && shiftState != 0)) {
            return 0xFFFFFFFF.toInt()
        }
        return if (dark) 0xFFEDEFF2.toInt() else 0xFF15171C.toInt()
    }

    private fun drawKey(canvas: Canvas, index: Int, key: Key, r: RectF) {
        val isPressed = index == pressed
        val progress = if (isPressed) pressProgress else 0f
        // 空格和回车做成胶囊，其它键大圆角；统一不带描边
        val capsule = key.type == Key.T_SPACE || key.type == Key.T_ENTER
        val radius = if (capsule) r.height() / 2f else dp(11f)

        val rect = if (progress <= 0.001f) {
            r
        } else {
            val scale = 1f - 0.035f * progress
            val cx = r.centerX()
            val cy = r.centerY()
            val halfW = r.width() / 2f * scale
            val halfH = r.height() / 2f * scale
            RectF(cx - halfW, cy - halfH, cx + halfW, cy + halfH)
        }
        val drawRadius = if (capsule) rect.height() / 2f else dp(11f)

        val accentActive = key.type == Key.T_ENTER || (key.type == Key.T_SHIFT && shiftState != 0)
        when {
            accentActive -> {
                keyPaint.shader = LinearGradient(
                    rect.left, rect.top, rect.left, rect.bottom,
                    if (progress > 0.5f) accentDark else Theme.blend(accent, 0xFFFFFFFF.toInt(), 0.16f),
                    accentDark,
                    Shader.TileMode.CLAMP,
                )
            }
            !glass -> {
                keyPaint.shader = null
                keyPaint.color = when {
                    isModifierKey(key) -> if (dark) 0xFF2A2D33.toInt() else 0xFFEDF0F4.toInt()
                    else -> if (dark) 0xFF33363D.toInt() else 0xFFFAFBFC.toInt()
                }
            }
            else -> {
                val alpha = when {
                    isModifierKey(key) -> if (dark) 0x18FFFFFF else 0x73FFFFFF
                    else -> if (dark) 0x2EFFFFFF else 0xE6FFFFFF.toInt()
                }
                keyPaint.shader = null
                keyPaint.color = alpha
            }
        }
        canvas.drawRoundRect(rect, drawRadius, drawRadius, keyPaint)
        keyPaint.shader = null

        // 按下：一层很淡的高光，不改变形状
        if (progress > 0.01f) {
            keyPaint.color = if (accentActive) {
                ((0x26 * progress).toInt() shl 24) or 0xFFFFFF
            } else if (dark) {
                ((0x1A * progress).toInt() shl 24) or 0xFFFFFF
            } else {
                ((0x14 * progress).toInt() shl 24)
            }
            canvas.drawRoundRect(rect, drawRadius, drawRadius, keyPaint)
            keyPaint.alpha = 255
        }

        var label = if (key.type == Key.T_PUNCT) punctLabel() else key.label
        labelPaint.color = keyTextColor(key)
        labelPaint.typeface = if (isModifierKey(key) || key.type == Key.T_SPACE) regularTypeface else mediumTypeface

        var textSize = minOf(rect.height() * 0.40f, rect.width() * 0.50f)
        if (key.type == Key.T_SPACE) {
            textSize = minOf(rect.height() * 0.22f, rect.width() * 0.16f)
            label = "space"
        }
        labelPaint.textSize = textSize

        val measured = labelPaint.measureText(label)
        val maxWidth = rect.width() * 0.82f
        if (measured > maxWidth && maxWidth > 0) {
            labelPaint.textSize = textSize * maxWidth / measured
        }

        val baseline = rect.centerY() - (labelPaint.ascent() + labelPaint.descent()) / 2f
        // 有角落提示时，字母往反方向让一点，避免压到小字
        val letterKeyWithHint = mode == KeyboardLayout.MODE_LETTERS && key.type == Key.T_CHAR &&
            swipeStyle != 2 && key.value?.firstOrNull()?.isLetter() == true
        val letterShift = if (letterKeyWithHint) {
            if (swipeStyle == 0) rect.height() * 0.06f else -rect.height() * 0.06f
        } else {
            0f
        }
        canvas.drawText(label, rect.centerX(), baseline + letterShift, labelPaint)

        // 字母键角落提示：按当前方案显示滑动会出什么符号（右下角/右上角小字）
        if (letterKeyWithHint) {
            val upStyle = swipeStyle == 0
            val symbol = altSymbol(key, if (upStyle) 1 else 2)
            if (symbol != null) {
                hintPaint.textAlign = Paint.Align.RIGHT
                hintPaint.color = if (dark) 0x8CFFFFFF.toInt() else 0x8C000000.toInt()
                hintPaint.textSize = minOf(rect.height() * 0.16f, rect.width() * 0.22f)
                    .coerceIn(dp(6f), dp(11f))
                val padX = rect.width() * 0.12f
                val padY = rect.height() * 0.10f
                val hintBaseline = if (upStyle) {
                    rect.top + padY - hintPaint.ascent()
                } else {
                    rect.bottom - padY - hintPaint.descent()
                }
                canvas.drawText(symbol, rect.right - padX, hintBaseline, hintPaint)
                hintPaint.textAlign = Paint.Align.CENTER
            }
        }

        if (key.type == Key.T_SHIFT && shiftState == 2) {
            bubbleTextPaint.color = if (dark) Theme.blend(accent, 0xFFFFFFFF.toInt(), 0.35f) else accent
            canvas.drawCircle(rect.centerX(), rect.bottom - dp(9f), dp(2.2f), bubbleTextPaint)
        }
    }

    /** 按下字母时，键上方浮起一个放大气泡。 */
    private fun drawPreview(canvas: Canvas, key: Key, r: RectF, progress: Float) {
        if (key.type != Key.T_CHAR || key.value == null) return

        val bubbleH = r.height() * 1.08f
        val bubbleW = r.width() * 0.96f
        val gap = dp(8f)
        val cx = r.centerX()
        var top = r.top - bubbleH - gap
        if (top < gap) top = gap
        val rect = RectF(cx - bubbleW / 2f, top, cx + bubbleW / 2f, top + bubbleH)

        val scale = 0.86f + 0.14f * progress
        val halfW = rect.width() / 2f * scale
        val halfH = rect.height() / 2f * scale
        val scaled = RectF(cx - halfW, rect.centerY() - halfH, cx + halfW, rect.centerY() + halfH)

        bubblePaint.shader = LinearGradient(
            scaled.left, scaled.top, scaled.left, scaled.bottom,
            if (dark) 0xF22A2D34.toInt() else 0xFAFFFFFF.toInt(),
            if (dark) 0xF21C1E24.toInt() else 0xF2EDF1F6.toInt(),
            Shader.TileMode.CLAMP,
        )
        canvas.drawRoundRect(scaled, dp(12f), dp(12f), bubblePaint)
        bubblePaint.shader = null

        strokePaint.color = if (dark) 0x3DFFFFFF else 0xCCFFFFFF.toInt()
        canvas.drawRoundRect(scaled, dp(12f), dp(12f), strokePaint)

        var text = key.value ?: return
        if (shiftState != 0 && text.length == 1 && text[0].isLetter()) text = text.uppercase()
        bubbleTextPaint.color = if (dark) 0xFFF5F6F8.toInt() else 0xFF101215.toInt()
        bubbleTextPaint.textSize = minOf(scaled.height() * 0.52f, scaled.width() * 0.6f)
        val baseline = scaled.centerY() - (bubbleTextPaint.ascent() + bubbleTextPaint.descent()) / 2f
        canvas.drawText(text, scaled.centerX(), baseline, bubbleTextPaint)
    }

    private fun indexAt(x: Float, y: Float): Int {
        for (i in rects.indices) {
            if (rects[i].contains(x, y)) return i
        }
        // 手指落在键缝里（快打时很常见）：取最近的一颗键，最多容忍 14dp
        var best = -1
        var bestDist = Float.MAX_VALUE
        for (i in rects.indices) {
            val r = rects[i]
            val cx = x.coerceIn(r.left, r.right)
            val cy = y.coerceIn(r.top, r.bottom)
            val dx = x - cx
            val dy = y - cy
            val d2 = dx * dx + dy * dy
            if (d2 < bestDist) {
                bestDist = d2
                best = i
            }
        }
        return if (best >= 0 && Math.sqrt(bestDist.toDouble()) <= dp(14f)) best else -1
    }

    private fun animatePress(target: Float, duration: Long) {
        pressAnimator?.cancel()
        pressAnimator = ValueAnimator.ofFloat(pressProgress, target).apply {
            this.duration = duration
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                pressProgress = it.animatedValue as Float
                invalidate()
                onPressVisualChanged?.invoke()
            }
            start()
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val index = indexAt(event.x, event.y)
                if (index < 0) return false
                pressed = index
                longPressConsumed = false
                downX = event.x
                downY = event.y
                cursorSteps = 0
                cursorMoved = false
                movedBeyondSlop = false
                swipeDir = 0
                animatePress(1f, 90L)
                val key = keys[index]
                emitFeedback(key)
                if (key.type == Key.T_BACKSPACE) {
                    repeatActive = true
                    handler.postDelayed(repeater, REPEAT_DELAY_MS)
                } else if (key.type == Key.T_CHAR || key.type == Key.T_PUNCT) {
                    handler.postDelayed(longPressRunnable, LONG_PRESS_MS)
                } else if (key.type == Key.T_LANGIME) {
                    handler.postDelayed(langImeLongPress, LONG_PRESS_MS)
                }
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (pressed < 0) return true
                if (popupActive) {
                    updatePopupSelection(event.x)
                    return true
                }
                // 「符号」键上滑：弹出可滚动的快捷符号列
                if (!quickActive && pressed < keys.size && keys[pressed].type == Key.T_SYMBOL) {
                    val dy = event.y - downY
                    val dx = event.x - downX
                    if (dy < -swipeThreshold && Math.abs(dy) > Math.abs(dx)) {
                        handler.removeCallbacks(longPressRunnable); handler.removeCallbacks(langImeLongPress)
                        openQuickSymbols()
                        // 打开后立刻按当前位置算一次：手指停在上方不动时也能开始滚
                        updateQuickSelection(event.y)
                        listener?.onFeedback(Haptics.LIGHT)
                        invalidate()
                        onPressVisualChanged?.invoke()
                        return true
                    }
                }
                if (quickActive) {
                    updateQuickSelection(event.y)
                    return true
                }
                // 上滑/下滑出符号：竖直位移够大且明显比横向大就锁住这颗键
                if (mode == KeyboardLayout.MODE_LETTERS && pressed < keys.size &&
                    keys[pressed].type == Key.T_CHAR && swipeStyle != 2
                ) {
                    val dx = event.x - downX
                    val dy = event.y - downY
                    val wanted = if (swipeStyle == 0) 1 else 2
                    val dir = if (dy < 0) 1 else 2
                    if (dir == wanted && Math.abs(dy) > swipeThreshold && Math.abs(dy) > Math.abs(dx) * 1.1f) {
                        if (dir != swipeDir) {
                            swipeDir = dir
                            handler.removeCallbacks(longPressRunnable); handler.removeCallbacks(langImeLongPress)
                            listener?.onFeedback(Haptics.LIGHT)
                            invalidate()
                            onPressVisualChanged?.invoke()
                        }
                        return true
                    }
                    if (swipeDir != 0) return true
                }
                if (pressed < keys.size && keys[pressed].type == Key.T_SPACE) {
                    // 每滑 10dp 约等于一个字符，边走边给触感
                    val steps = ((event.x - downX) / dp(10f)).toInt()
                    if (steps != cursorSteps) {
                        val delta = steps - cursorSteps
                        cursorSteps = steps
                        cursorMoved = true
                        handler.removeCallbacks(longPressRunnable); handler.removeCallbacks(langImeLongPress)
                        listener?.onCursorMove(delta)
                        listener?.onFeedback(Haptics.LIGHT)
                    }
                    return true
                }
                if (Math.abs(event.x - downX) > touchSlop || Math.abs(event.y - downY) > touchSlop) {
                    movedBeyondSlop = true
                    handler.removeCallbacks(longPressRunnable); handler.removeCallbacks(langImeLongPress)
                }
                val index = indexAt(event.x, event.y)
                if (index != pressed) {
                    cancelRepeat()
                    pressed = index
                    pressProgress = 0f
                    if (index >= 0) animatePress(1f, 70L)
                    invalidate()
                }
                return true
            }

            MotionEvent.ACTION_UP -> {
                handler.removeCallbacks(longPressRunnable); handler.removeCallbacks(langImeLongPress)
                cancelRepeat()
                if (quickActive) {
                    val symbol = quickSymbols.getOrNull(quickSelected)
                    closeQuickSymbols()
                    pressed = -1
                    animatePress(0f, 120L)
                    invalidate()
                    onPressVisualChanged?.invoke()
                    if (!symbol.isNullOrEmpty()) {
                        listener?.onText(symbol)
                        listener?.onFeedback(Haptics.MEDIUM)
                    }
                    longPressConsumed = false
                    return true
                }
                if (swipeDir != 0) {
                    val symbol = if (pressed in keys.indices) altSymbol(keys[pressed], swipeDir) else null
                    swipeDir = 0
                    pressed = -1
                    animatePress(0f, 120L)
                    invalidate()
                    onPressVisualChanged?.invoke()
                    if (!symbol.isNullOrEmpty()) {
                        listener?.onText(symbol)
                        listener?.onFeedback(Haptics.MEDIUM)
                    }
                    longPressConsumed = false
                    return true
                }
                if (popupActive) {
                    finishPopup()
                    pressed = -1
                    longPressConsumed = false
                    return true
                }
                if (pressed >= 0) {
                    val lastPressed = pressed
                    val wasCursorMove = cursorMoved
                    animatePress(0f, 120L)
                    pressed = -1
                    // 以抬起位置为准派发：快速甩动时最后一次 MOVE 可能被节流，
                    // 旧写法要求「抬起点算出的键 == 最后按下的键」，对不上就整次丢掉（表现为卡住）
                    val upIndex = if (movedBeyondSlop) {
                        indexAt(event.x, event.y).let { if (it >= 0) it else lastPressed }
                    } else {
                        lastPressed
                    }
                    if (!wasCursorMove && upIndex in keys.indices) {
                        val key = keys[upIndex]
                        val skip = longPressConsumed && key.type == Key.T_BACKSPACE
                        if (!skip) dispatch(key)
                    }
                }
                longPressConsumed = false
                cursorMoved = false
                cursorSteps = 0
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                handler.removeCallbacks(longPressRunnable); handler.removeCallbacks(langImeLongPress)
                cancelRepeat()
                cancelPopup()
                closeQuickSymbols()
                swipeDir = 0
                animatePress(0f, 120L)
                pressed = -1
                longPressConsumed = false
                invalidate()
                return true
            }

            else -> return super.onTouchEvent(event)
        }
    }

    private fun cancelRepeat() {
        repeatActive = false
        handler.removeCallbacks(repeater)
    }

    private fun emitFeedback(key: Key) {
        val listener = listener ?: return
        val strength = if (key.type == Key.T_BACKSPACE || key.type == Key.T_ENTER) {
            Haptics.MEDIUM
        } else {
            Haptics.LIGHT
        }
        listener.onFeedback(strength)
    }

    private fun dispatch(key: Key) {
        val listener = listener ?: return
        when (key.type) {
            Key.T_CHAR -> {
                var text = key.value ?: return
                if (shiftState != 0 && text.length == 1 && text[0].isLetter()) {
                    text = text.uppercase()
                }
                listener.onText(text)
                if (shiftState == 1) {
                    shiftState = 0
                    rebuildLabels()
                }
            }

            Key.T_SHIFT -> {
                val now = System.currentTimeMillis()
                shiftState = if (now - lastShiftTap < 320L && shiftState != 0) 2 else if (shiftState == 0) 1 else 0
                lastShiftTap = now
                rebuildLabels()
            }

            Key.T_BACKSPACE -> listener.onBackspace()
            Key.T_ENTER -> listener.onEnter()
            Key.T_SPACE -> listener.onText(" ")
            Key.T_MODE -> {
                mode = when (key.value) {
                    "n" -> KeyboardLayout.MODE_NUMBERS
                    "s" -> KeyboardLayout.MODE_SYMBOLS
                    else -> KeyboardLayout.MODE_LETTERS
                }
                shiftState = 0
                rebuildLabels()
            }

            Key.T_CLIPBOARD -> listener.onClipboard()
            Key.T_SETTINGS -> listener.onSettings()
            Key.T_EMOJI -> listener.onEmoji()
            Key.T_LANGIME -> if (!longPressConsumed) listener.onLanguage()
            Key.T_SYMBOL -> listener.onSymbols()
            Key.T_PUNCT -> listener.onText(punctLabel())
            Key.T_HIDE -> listener.onHide()
        }
    }

    companion object {
        private const val REPEAT_DELAY_MS = 380L
        private const val REPEAT_INTERVAL_MS = 55L
        private const val LONG_PRESS_MS = 380L
        /** 边缘自动滚动的刷新间隔。 */
        private const val TICK_MS = 30
        /** 手指超出边缘 1 个格子 = 每秒滚 10 项。 */
        private const val SPEED_GAIN = 10f
        /** 最快每秒滚 80 项。 */
        private const val MAX_SPEED = 80f
    }
}
