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

    // 上滑/下滑出符号
    private var swipeDir = 0 // 0 无 / 1 上滑 / 2 下滑
    private val swipeThreshold = dp(26f)

    // 三个符号层：数字、标点、括号、数学符号，每层覆盖 26 个字母键
    /** 数学符号列上滑可选的全部符号。 */
    private val mathSymbols = listOf(
        "+", "−", "×", "÷", "=", "≠", "≈", "≤", "≥", "±", "%", "√",
    )
    private val mathKeyValues = setOf("+", "−", "×", "÷")
    private var mathPopupActive = false
    private var mathSelected = 0
    private var mathAnchor: RectF? = null
    /** 上方空间不够时列表向下展开。 */
    private var mathDownward = false
    /**
     * 滑动符号表：26 个字母各对应一个互不重复的符号。
     * 常用的 ! ? @ # $ % & * - = 放在 a-l 这一行，括号和斜杠放 z-m。
     */
    private val symbolLayer: Map<Char, String> = buildMap {
        val letters = "qwertyuiopasdfghjklzxcvbnm"
        val symbols = "1234567890!?@#$%&*-=()[]{}/"
        letters.forEachIndexed { index, ch ->
            if (index < symbols.length) put(ch, symbols[index].toString())
        }
    }

    /** 滑动符号方向：0 = 微信式（上滑出符号）/ 1 = Gboard 式（下滑出符号）/ 2 = 关闭 */
    private var swipeStyle = 0

    fun setSwipeStyle(style: Int) {
        if (style != swipeStyle) {
            swipeStyle = style
            invalidate()
        }
    }

    private fun isMathKey(key: Key): Boolean =
        key.type == Key.T_CHAR && key.value != null && key.value in mathKeyValues

    private fun mathItemHeight(): Float {
        val anchor = mathAnchor ?: return 0f
        val available = if (mathDownward) {
            (height - anchor.bottom - dp(10f)).coerceAtLeast(0f)
        } else {
            (anchor.top - dp(10f)).coerceAtLeast(0f)
        }
        val perItem = available / mathSymbols.size
        return minOf(anchor.height() * 0.82f, perItem)
    }

    /** 手指越往上，选中越靠后的数学符号。 */
    private fun updateMathSelection(y: Float) {
        val anchor = mathAnchor ?: return
        val itemH = mathItemHeight()
        if (itemH <= 0f) return
        val steps = if (mathDownward) {
            ((y - anchor.bottom) / itemH).toInt()
        } else {
            ((anchor.top - y) / itemH).toInt()
        }
        val index = steps.coerceIn(0, mathSymbols.size - 1)
        if (index != mathSelected) {
            mathSelected = index
            listener?.onFeedback(Haptics.LIGHT)
            invalidate()
            onPressVisualChanged?.invoke()
        }
    }

    /** 画在数学列上方的一整列可选符号。 */
    private fun drawMathPopup(canvas: Canvas) {
        val anchor = mathAnchor ?: return
        val itemH = mathItemHeight()
        if (itemH < dp(18f)) return
        strokePaint.color = if (dark) 0x33FFFFFF else 0x33000000
        for (i in mathSymbols.indices) {
            val rect = if (mathDownward) {
                val top = anchor.bottom + dp(6f) + i * itemH
                RectF(anchor.left, top + dp(2f), anchor.right, top + itemH - dp(2f))
            } else {
                val itemBottom = anchor.top - dp(6f) - i * itemH
                RectF(anchor.left, itemBottom - itemH + dp(2f), anchor.right, itemBottom - dp(2f))
            }
            val selected = i == mathSelected
            bubblePaint.shader = null
            bubblePaint.color = when {
                selected -> accent
                dark -> 0xF22A2D34.toInt()
                else -> 0xFAFFFFFF.toInt()
            }
            canvas.drawRoundRect(rect, dp(11f), dp(11f), bubblePaint)
            if (selected) {
                strokePaint.color = if (dark) 0x66FFFFFF else 0x4D000000
                canvas.drawRoundRect(rect, dp(11f), dp(11f), strokePaint)
            }
            bubbleTextPaint.color = if (selected) 0xFFFFFFFF.toInt() else if (dark) 0xFFE8EAED.toInt() else 0xFF1B1D24.toInt()
            bubbleTextPaint.textSize = minOf(rect.height() * 0.56f, rect.width() * 0.6f)
            val baseline = rect.centerY() - (bubbleTextPaint.ascent() + bubbleTextPaint.descent()) / 2f
            canvas.drawText(mathSymbols[i], rect.centerX(), baseline, bubbleTextPaint)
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
        if (mathPopupActive) drawMathPopup(canvas)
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
        val itemW = maxOf(anchor.width() * 0.92f, dp(46f))
        val h = anchor.height() * 0.95f
        val totalW = itemW * popupVariants.size
        var left = anchor.centerX() - totalW / 2f
        left = left.coerceIn(dp(4f), width - totalW - dp(4f))
        val top = anchor.top - h - dp(10f)
        return RectF(left, top, left + totalW, top + h)
    }

    private fun startPopup() {
        if (pressed !in keys.indices) return
        val key = keys[pressed]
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

        var label = key.label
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
        canvas.drawText(label, rect.centerX(), baseline, labelPaint)

        // 字母键上/下角提示：按当前方案显示滑动会出什么符号
        if (mode == KeyboardLayout.MODE_LETTERS && key.type == Key.T_CHAR && swipeStyle != 2 &&
            key.value?.firstOrNull()?.isLetter() == true
        ) {
            val upStyle = swipeStyle == 0
            val symbol = altSymbol(key, if (upStyle) 1 else 2)
            if (symbol != null) {
                hintPaint.color = if (dark) 0x80FFFFFF.toInt() else 0x8A000000.toInt()
                hintPaint.textSize = minOf(rect.height() * 0.21f, rect.width() * 0.28f).coerceAtLeast(dp(8f))
                val padY = rect.height() * 0.11f
                val baseline = if (upStyle) {
                    rect.top + padY - hintPaint.ascent()
                } else {
                    rect.bottom - padY - hintPaint.descent()
                }
                canvas.drawText(symbol, rect.centerX(), baseline, hintPaint)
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
                swipeDir = 0
                animatePress(1f, 90L)
                val key = keys[index]
                emitFeedback(key)
                if (key.type == Key.T_BACKSPACE) {
                    repeatActive = true
                    handler.postDelayed(repeater, REPEAT_DELAY_MS)
                } else if (key.type == Key.T_CHAR) {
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
                // 数学符号列：向上滑弹出一列计算符号，继续上滑挑选
                if (!mathPopupActive && pressed < keys.size && isMathKey(keys[pressed])) {
                    val dy = event.y - downY
                    val dx = event.x - downX
                    if (dy < -swipeThreshold && Math.abs(dy) > Math.abs(dx)) {
                        mathPopupActive = true
                        mathSelected = 0
                        val keyRect = RectF(rects[pressed])
                        mathAnchor = keyRect
                        // 上方塞不下整列就往下展开
                        mathDownward = keyRect.top < mathSymbols.size * dp(20f)
                        handler.removeCallbacks(longPressRunnable); handler.removeCallbacks(langImeLongPress)
                        listener?.onFeedback(Haptics.LIGHT)
                        invalidate()
                        onPressVisualChanged?.invoke()
                        return true
                    }
                }
                if (mathPopupActive) {
                    updateMathSelection(event.y)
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
                if (mathPopupActive) {
                    val symbol = mathSymbols.getOrNull(mathSelected)
                    mathPopupActive = false
                    mathAnchor = null
                    pressed = -1
                    animatePress(0f, 120L)
                    invalidate()
                    onPressVisualChanged?.invoke()
                    if (!symbol.isNullOrEmpty()) listener?.onText(symbol)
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
                    if (!symbol.isNullOrEmpty()) listener?.onText(symbol)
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
                    val index = pressed
                    val wasCursorMove = cursorMoved
                    animatePress(0f, 120L)
                    pressed = -1
                    if (!wasCursorMove && index < keys.size && indexAt(event.x, event.y) == index) {
                        val skip = longPressConsumed && keys[index].type == Key.T_BACKSPACE
                        if (!skip) dispatch(keys[index])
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
                mathPopupActive = false
                mathAnchor = null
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
            Key.T_HIDE -> listener.onHide()
        }
    }

    companion object {
        private const val REPEAT_DELAY_MS = 380L
        private const val REPEAT_INTERVAL_MS = 55L
        private const val LONG_PRESS_MS = 380L
    }
}
