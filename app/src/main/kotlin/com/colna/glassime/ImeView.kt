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

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val edgePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bgPath = Path()
    private val bgRect = RectF()

    private var dark = false
    private var glassActive = true

    private val clipListener: () -> Unit = { refreshClipPill() }

    init {
        setWillNotDraw(false)
        clipToPadding = false

        surface = KeySurface(service).apply {
            listener = object : KeySurface.Listener {
                override fun onText(text: String) = service.commitText(text)
                override fun onBackspace() = service.backspace()
                override fun onEnter() = service.enter()
                override fun onHide() = service.requestHideSelf(0)
                override fun onClipboard() = panel.toggle(service.clips.items())
                override fun onSettings() = service.openSettings()
                override fun onFeedback(strength: Int) = service.feedback(this@ImeView, strength)
            }
        }

        clipPill = TextView(service).apply {
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.CENTER_VERTICAL
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setPadding(dp(12).toInt(), 0, dp(12).toInt(), 0)
        }

        gear = TextView(service).apply {
            text = "⚙"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            isClickable = true
            setOnClickListener { service.openSettings() }
        }

        panel = ClipboardPanel(service)

        addView(surface)
        addView(clipPill)
        addView(gear)
        addView(panel)
    }

    fun onShow() {
        dark = Theme.isDark(service, service.prefs)
        glassActive = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S &&
            service.prefs.blurEnabled
        edgePaint.strokeWidth = dp(1f)
        surface.setDark(dark)
        surface.setGlass(glassActive)
        applyColors()
        service.clips.addListener(clipListener)
        refreshClipPill()
    }

    fun onHide() {
        service.clips.removeListener(clipListener)
        panel.hide()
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
        val textColor = if (dark) 0xFFC9CDD4.toInt() else 0xFF4A4F57.toInt()
        clipPill.setTextColor(textColor)
        gear.setTextColor(textColor)
        clipPill.background = pillBackground(if (dark) 0x1AFFFFFF else 0x59FFFFFF.toInt())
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
            panel.show(service.clips.items())
            true
        }
    }

    private fun dp(value: Int): Int = (value * density).toInt()

    private fun dp(value: Float): Float = value * density

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        // 键盘高度跟着屏幕走：手机大概 35%，平板上不至于矮成一条
        val screenDp = resources.displayMetrics.heightPixels / density
        val keyboardDp = (screenDp * 0.34f).coerceIn(250f, 430f)
        val height = dp(CLIP_BAR_HEIGHT_DP + keyboardDp).toInt()
        setMeasuredDimension(width, height)

        val exactlyW = MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY)
        val exactlyH = MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY)
        surface.measure(exactlyW, exactlyH)
        clipPill.measure(
            MeasureSpec.makeMeasureSpec(width - dp(48f).toInt(), MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(dp(30f).toInt(), MeasureSpec.EXACTLY),
        )
        gear.measure(
            MeasureSpec.makeMeasureSpec(dp(44f).toInt(), MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(dp(40f).toInt(), MeasureSpec.EXACTLY),
        )
        panel.measure(exactlyW, exactlyH)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val width = r - l
        val height = b - t
        val barH = dp(CLIP_BAR_HEIGHT_DP).toInt()
        val bottomGap = dp(4f).toInt()

        clipPill.layout(dp(6f).toInt(), dp(7f).toInt(), width - dp(50f).toInt(), dp(37f).toInt())
        gear.layout(width - dp(48f).toInt(), dp(4f).toInt(), width - dp(4f).toInt(), dp(40f).toInt())

        surface.layout(0, barH, width, height - bottomGap)
        panel.layout(0, 0, width, height)
    }

    override fun generateDefaultLayoutParams(): LayoutParams =
        LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)

    override fun generateLayoutParams(attrs: android.util.AttributeSet): LayoutParams =
        LayoutParams(context, attrs)

    override fun generateLayoutParams(p: LayoutParams): LayoutParams = p

    override fun onDraw(canvas: Canvas) {
        val w = width
        val h = height
        val radius = dp(26f)

        bgPath.reset()
        bgRect.set(0f, 0f, w.toFloat(), h + radius)
        bgPath.addRoundRect(bgRect, floatArrayOf(radius, radius, radius, radius, 0f, 0f, 0f, 0f), Path.Direction.CW)

        bgPaint.shader = when {
            !glassActive && dark ->
                LinearGradient(0f, 0f, 0f, h.toFloat(), 0xFF17191E.toInt(), 0xFF17191E.toInt(), Shader.TileMode.CLAMP)
            !glassActive ->
                LinearGradient(0f, 0f, 0f, h.toFloat(), 0xFFF2F5F8.toInt(), 0xFFF2F5F8.toInt(), Shader.TileMode.CLAMP)
            dark ->
                LinearGradient(0f, 0f, 0f, h.toFloat(), 0xEE16181D.toInt(), 0xDD16181D.toInt(), Shader.TileMode.CLAMP)
            else ->
                LinearGradient(0f, 0f, 0f, h.toFloat(), 0xC4EAEEF3.toInt(), 0xB4E2E7EE.toInt(), Shader.TileMode.CLAMP)
        }
        canvas.drawPath(bgPath, bgPaint)

        // 顶部一条高光，玻璃的边
        edgePaint.color = if (dark) 0x24FFFFFF else 0x88FFFFFF.toInt()
        edgePaint.style = Paint.Style.STROKE
        canvas.drawPath(bgPath, edgePaint)

        // 顶上那根小横条，暗示可以拖动
        handlePaint.color = if (dark) 0x33FFFFFF else 0x26000000
        canvas.drawRoundRect(
            RectF(w / 2f - dp(18f), dp(5f), w / 2f + dp(18f), dp(9f)),
            dp(2f), dp(2f), handlePaint,
        )

        super.onDraw(canvas)
    }

    companion object {
        private const val CLIP_BAR_HEIGHT_DP = 44f
    }
}
