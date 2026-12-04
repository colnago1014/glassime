package com.colna.glassime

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

        /** strength: Haptics.LIGHT / Haptics.MEDIUM */
        fun onFeedback(strength: Int)
    }

    private val density = resources.displayMetrics.density
    private val handler = Handler(Looper.getMainLooper())

    private val keyPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1f)
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    }
    private val pressedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    private val keys = ArrayList<Key>()
    private val rects = ArrayList<RectF>()

    var listener: Listener? = null

    private var symbolsMode = false
    private var shiftState = 0 // 0 关闭 / 1 单击大写 / 2 锁定大写
    private var pressed = -1
    private var longPressConsumed = false
    private var repeatActive = false
    private var lastShiftTap = 0L
    private var dark = false
    private var glass = true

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

    private fun dp(value: Float) = value * density

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        layoutKeys(w, h)
    }

    private fun layoutKeys(w: Int, h: Int) {
        keys.clear()
        rects.clear()

        val rows = KeyboardLayout.rows(symbolsMode, shiftState != 0)
        val rowCount = rows.size

        val sidePad = dp(4f)
        val hGap = dp(3f)
        val vGap = dp(6f)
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
    }

    private fun keyTextColor(key: Key): Int {
        if (key.type == Key.T_ENTER || (key.type == Key.T_SHIFT && shiftState != 0)) {
            return 0xFFFFFFFF.toInt()
        }
        return if (dark) 0xFFF2F3F5.toInt() else 0xFF1B1D24.toInt()
    }

    private fun isModifierKey(key: Key): Boolean = when (key.type) {
        Key.T_SHIFT, Key.T_BACKSPACE, Key.T_MODE, Key.T_SETTINGS, Key.T_CLIPBOARD, Key.T_HIDE -> true
        else -> false
    }

    private fun drawKey(canvas: Canvas, index: Int, key: Key, r: RectF) {
        val radius = dp(9f)
        val pressedNow = index == pressed

        // 底部一条淡淡的投影，按键才有一点厚度
        val shadow = RectF(r)
        shadow.offset(0f, dp(1.5f))
        keyPaint.shader = null
        keyPaint.color = if (dark) 0x33000000 else 0x1A000000
        canvas.drawRoundRect(shadow, radius, radius, keyPaint)

        val accentActive = key.type == Key.T_ENTER || (key.type == Key.T_SHIFT && shiftState != 0)
        if (accentActive) {
            keyPaint.shader = LinearGradient(
                r.left, r.top, r.left, r.bottom,
                if (pressedNow) 0xFF2B6CB0.toInt() else 0xFF4A8FE0.toInt(),
                0xFF2B6CB0.toInt(),
                Shader.TileMode.CLAMP,
            )
        } else if (!glass) {
            // 没有模糊可用时用实色，避免半透明叠在花花绿绿的背景上糊成一团
            keyPaint.shader = null
            keyPaint.color = when {
                pressedNow -> if (dark) 0xFF3A3D45.toInt() else 0xFFD3D8DF.toInt()
                isModifierKey(key) -> if (dark) 0xFF2B2E35.toInt() else 0xFFE1E5EA.toInt()
                else -> if (dark) 0xFF34373F.toInt() else 0xFFF7F9FB.toInt()
            }
        } else {
            val top: Int
            val bottom: Int
            if (pressedNow) {
                top = if (dark) 0x66FFFFFF else 0x59FFFFFF
                bottom = top
            } else if (isModifierKey(key)) {
                if (dark) {
                    top = 0x2EFFFFFF
                    bottom = 0x0FFFFFFF
                } else {
                    top = 0xB8FFFFFF.toInt()
                    bottom = 0x6BFFFFFF
                }
            } else {
                if (dark) {
                    top = 0x3DFFFFFF
                    bottom = 0x14FFFFFF
                } else {
                    top = 0xF0FFFFFF.toInt()
                    bottom = 0xA6FFFFFF.toInt()
                }
            }
            keyPaint.shader = LinearGradient(r.left, r.top, r.left, r.bottom, top, bottom, Shader.TileMode.CLAMP)
        }
        canvas.drawRoundRect(r, radius, radius, keyPaint)
        keyPaint.shader = null

        // 玻璃边缘：上面一道亮边，下面一道暗边
        strokePaint.color = if (dark) 0x55FFFFFF else 0xCCFFFFFF.toInt()
        canvas.drawRoundRect(r, radius, radius, strokePaint)

        var label = key.label
        labelPaint.color = keyTextColor(key)

        var textSize = minOf(r.height() * 0.44f, r.width() * 0.56f)
        if (key.type == Key.T_SPACE) {
            textSize = minOf(r.height() * 0.26f, r.width() * 0.2f)
            label = "space"
        }
        labelPaint.textSize = textSize

        val measured = labelPaint.measureText(label)
        val maxWidth = r.width() * 0.84f
        if (measured > maxWidth && maxWidth > 0) {
            labelPaint.textSize = textSize * maxWidth / measured
        }

        val baseline = r.centerY() - (labelPaint.ascent() + labelPaint.descent()) / 2f
        canvas.drawText(label, r.centerX(), baseline, labelPaint)

        // 锁定大写时在 Shift 位置点一个小圆点
        if (key.type == Key.T_SHIFT && shiftState == 2) {
            pressedPaint.color = if (dark) 0xFF7FB2E5.toInt() else 0xFFFFFFFF.toInt()
            canvas.drawCircle(r.centerX(), r.bottom - dp(8f), dp(2.2f), pressedPaint)
        }
    }

    private fun indexAt(x: Float, y: Float): Int {
        for (i in rects.indices) {
            if (rects[i].contains(x, y)) return i
        }
        return -1
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val index = indexAt(event.x, event.y)
                if (index < 0) return false
                pressed = index
                longPressConsumed = false
                invalidate()
                val key = keys[index]
                emitFeedback(key)
                if (key.type == Key.T_BACKSPACE) {
                    repeatActive = true
                    handler.postDelayed(repeater, REPEAT_DELAY_MS)
                }
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (pressed < 0) return true
                val index = indexAt(event.x, event.y)
                if (index != pressed) {
                    cancelRepeat()
                    pressed = index
                    invalidate()
                }
                return true
            }

            MotionEvent.ACTION_UP -> {
                cancelRepeat()
                if (pressed >= 0) {
                    val index = pressed
                    pressed = -1
                    invalidate()
                    if (index < keys.size && indexAt(event.x, event.y) == index) {
                        val skip = longPressConsumed && keys[index].type == Key.T_BACKSPACE
                        if (!skip) dispatch(keys[index])
                    }
                }
                longPressConsumed = false
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                cancelRepeat()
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
                symbolsMode = !symbolsMode
                shiftState = 0
                rebuildLabels()
            }

            Key.T_CLIPBOARD -> listener.onClipboard()
            Key.T_SETTINGS -> listener.onSettings()
            Key.T_HIDE -> listener.onHide()
        }
    }

    companion object {
        private const val REPEAT_DELAY_MS = 380L
        private const val REPEAT_INTERVAL_MS = 55L
    }
}
