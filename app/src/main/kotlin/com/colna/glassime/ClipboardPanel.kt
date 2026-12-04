package com.colna.glassime

import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** 剪贴板历史抽屉，盖在键盘上面。 */
class ClipboardPanel(private val service: GlassImeService) : LinearLayout(service) {

    private val density = resources.displayMetrics.density
    private val rows = LinearLayout(service)
    private val scroll = ScrollView(service)
    private val title = TextView(service)
    private val clearButton = TextView(service)
    private val closeButton = TextView(service)
    private var dark = false

    init {
        orientation = VERTICAL
        visibility = GONE
        isClickable = true

        val header = LinearLayout(service).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(20), 0, dp(12), 0)
        }

        title.apply {
            setText(R.string.clipboard_title)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.DEFAULT_BOLD
        }

        clearButton.apply {
            setText(R.string.clipboard_clear)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            setOnClickListener {
                service.clips.clear()
                rebuild(service.clips.items())
            }
        }

        closeButton.apply {
            setText(R.string.clipboard_close)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            setOnClickListener { hide() }
        }

        header.addView(title, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(clearButton)
        header.addView(closeButton)

        rows.apply {
            orientation = VERTICAL
            setPadding(dp(12), dp(4), dp(12), dp(16))
        }

        scroll.isFillViewport = true
        scroll.addView(
            rows,
            android.widget.FrameLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ),
        )

        addView(header, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(52)))
        addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
    }

    fun setDark(dark: Boolean) {
        this.dark = dark
        title.setTextColor(if (dark) 0xFFF2F3F5.toInt() else 0xFF1B1D24.toInt())
        clearButton.setTextColor(if (dark) 0xFF7FB2E5.toInt() else 0xFF2B6CB0.toInt())
        closeButton.setTextColor(if (dark) 0xFF7FB2E5.toInt() else 0xFF2B6CB0.toInt())
        updateBackground()
    }

    private fun updateBackground() {
        background = GradientDrawable().apply {
            setColor(if (dark) 0xF716181D.toInt() else 0xF7FAFBFC.toInt())
            cornerRadii = floatArrayOf(dp(22f), dp(22f), dp(22f), dp(22f), 0f, 0f, 0f, 0f)
        }
    }

    fun toggle(items: List<String>) {
        if (visibility == VISIBLE) hide() else show(items)
    }

    fun show(items: List<String>) {
        rebuild(items)
        visibility = VISIBLE
        bringToFront()
        alpha = 0f
        translationY = dp(18f)
        animate().alpha(1f).translationY(0f).setDuration(140).start()
    }

    fun hide() {
        if (visibility != VISIBLE) return
        animate().alpha(0f).translationY(dp(18f)).setDuration(110)
            .withEndAction { visibility = GONE }.start()
    }

    private fun rebuild(items: List<String>) {
        rows.removeAllViews()
        if (items.isEmpty()) {
            val empty = TextView(service).apply {
                setText(R.string.clipboard_empty)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                gravity = Gravity.CENTER
                setPadding(0, dp(40), 0, dp(40))
                setTextColor(if (dark) 0xFF8E939B.toInt() else 0xFF8A9099.toInt())
            }
            rows.addView(empty)
            return
        }
        items.forEach { rows.addView(buildRow(it)) }
    }

    private fun buildRow(item: String): View {
        val row = TextView(service).apply {
            text = item.replace('\n', ' ')
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(if (dark) 0xFFE6E8EB.toInt() else 0xFF22252B.toInt())
            ellipsize = TextUtils.TruncateAt.END
            maxLines = 2
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = GradientDrawable().apply {
                cornerRadius = dp(12f)
                setColor(if (dark) 0x1FFFFFFF else 0x66FFFFFF.toInt())
            }
        }

        val params = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT,
        )
        params.bottomMargin = dp(8)
        row.layoutParams = params

        row.setOnClickListener {
            service.commitText(item)
            hide()
        }
        return row
    }

    private fun dp(value: Int): Int = (value * density).toInt()

    private fun dp(value: Float): Float = value * density
}
