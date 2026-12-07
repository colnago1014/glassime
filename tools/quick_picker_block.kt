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
                dark -> 0xF22A2D34.toInt()
                else -> 0xFAFFFFFF.toInt()
            }
            bubblePaint.alpha = alpha
            canvas.drawRoundRect(rect, dp(12f), dp(12f), bubblePaint)
            bubblePaint.alpha = 255
            if (selected) {
                strokePaint.color = if (dark) 0x66FFFFFF else 0x4D000000
                strokePaint.alpha = alpha
                canvas.drawRoundRect(rect, dp(12f), dp(12f), strokePaint)
                strokePaint.alpha = 255
            }
            bubbleTextPaint.color =
                if (selected) 0xFFFFFFFF.toInt() else if (dark) 0xFFE8EAED.toInt() else 0xFF1B1D24.toInt()
            bubbleTextPaint.alpha = alpha
            val sizeByHeight = rect.height() * 0.52f
            val sizeByWidth = rect.width() * 0.42f
            bubbleTextPaint.textSize = minOf(sizeByHeight, sizeByWidth).coerceAtLeast(dp(14f))
            val baseline = rect.centerY() - (bubbleTextPaint.ascent() + bubbleTextPaint.descent()) / 2f
            canvas.drawText(quickSymbols[index], rect.centerX(), baseline, bubbleTextPaint)
            bubbleTextPaint.alpha = 255
        }
    }

