package com.colna.glassime

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * 可滑动的符号面板：分类列出常用符号，点一下直接上屏，面板保持打开。
 * 结构参考主流输入法：顶部标题 + 收起，下面是可以上下滚动的符号网格。
 */
class SymbolPanel(private val service: GlassImeService) : LinearLayout(service) {

    private val title = TextView(service)
    private val emojiButton = TextView(service)
    private val closeButton = TextView(service)

    /** 从符号面板跳去表情面板。 */
    var onEmoji: (() -> Unit)? = null
    private val grid = GridLayout(service)
    private var dark = false

    private val groups: List<Pair<String, List<String>>> = listOf(
        "常用标点" to listOf(
            "，", "。", "！", "？", "、", "；", "：", "“", "”", "‘", "’",
            "（", "）", "【", "】", "《", "》", "〈", "〉", "「", "」", "『", "』",
            "…", "—", "·", "～", "￥", "＄", "％", "＃", "＠", "＆", "＊",
        ),
        "英文符号" to listOf(
            ",", ".", "!", "?", ";", ":", "\"", "'", "(", ")", "[", "]",
            "{", "}", "<", ">", "/", "\\", "|", "~", "`", "@", "#", "$",
            "%", "^", "&", "*", "-", "_", "+", "=",
        ),
        "数学" to listOf(
            "+", "−", "×", "÷", "=", "≠", "≈", "≡", "≤", "≥", "<", ">",
            "±", "∞", "√", "∑", "∏", "∫", "π", "°", "‰", "％", "∵", "∴",
        ),
        "数字序号 / 箭头" to listOf(
            "①", "②", "③", "④", "⑤", "⑥", "⑦", "⑧", "⑨", "⑩",
            "Ⅰ", "Ⅱ", "Ⅲ", "Ⅳ", "Ⅴ", "→", "←", "↑", "↓", "↔", "⇒", "⇐",
        ),
        "货币 / 其他" to listOf(
            "¥", "$", "€", "£", "₩", "₽", "©", "®", "™", "✓", "✗", "★",
            "☆", "♦", "♠", "♥", "♣", "♪", "♫", "※", "§", "¶", "†", "‡",
        ),
    )

    private val density = resources.displayMetrics.density

    init {
        orientation = VERTICAL
        visibility = GONE
        isClickable = true

        val header = LinearLayout(service).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(20f), 0, dp(12f), 0)
        }
        title.apply {
            text = "符号"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.DEFAULT_BOLD
        }
        emojiButton.apply {
            text = "☺"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            setPadding(dp(10f), dp(6f), dp(10f), dp(6f))
            setOnClickListener { onEmoji?.invoke() }
        }
        closeButton.apply {
            text = "收起"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding(dp(12f), dp(8f), dp(12f), dp(8f))
            setOnClickListener { hide() }
        }
        header.addView(title, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(emojiButton)
        header.addView(closeButton)
        addView(header, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(46f)))

        grid.columnCount = COLUMNS
        grid.setPadding(dp(10f), dp(4f), dp(10f), dp(20f))

        val scroll = ScrollView(service).apply { isFillViewport = true }
        scroll.addView(
            grid,
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
        )
        addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        buildGrid()
    }

    private fun buildGrid() {
        grid.removeAllViews()
        for ((groupName, symbols) in groups) {
            val label = TextView(service).apply {
                text = groupName
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            }
            val labelParams = GridLayout.LayoutParams().apply {
                width = ViewGroup.LayoutParams.MATCH_PARENT
                height = ViewGroup.LayoutParams.WRAP_CONTENT
                columnSpec = GridLayout.spec(0, COLUMNS)
                setMargins(0, dp(10f), 0, dp(2f))
            }
            grid.addView(label, labelParams)

            for (symbol in symbols) {
                val cell = TextView(service).apply {
                    text = symbol
                    tag = CELL_TAG
                    gravity = Gravity.CENTER
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 19f)
                    isClickable = true
                    setOnClickListener { commit(symbol) }
                }
                val cellParams = GridLayout.LayoutParams().apply {
                    width = 0
                    height = dp(46f)
                    columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                    setMargins(dp(2f), dp(2f), dp(2f), dp(2f))
                }
                grid.addView(cell, cellParams)
            }
        }
    }

    private fun commit(symbol: String) {
        service.commitText(symbol)
        service.feedback(this, Haptics.LIGHT)
    }

    fun toggle() {
        if (visibility == VISIBLE) hide() else show()
    }

    fun show() {
        visibility = VISIBLE
        applyColors()
    }

    fun hide() {
        visibility = GONE
    }

    fun setDark(isDark: Boolean) {
        dark = isDark
        applyColors()
    }

    private fun applyColors() {
        val accent = Theme.accent(service, service.prefs)
        background = GradientDrawable().apply {
            setColor(if (dark) 0xF2121418.toInt() else 0xF2F7F8FA.toInt())
            cornerRadii = floatArrayOf(
                dp(22f).toFloat(), dp(22f).toFloat(),
                dp(22f).toFloat(), dp(22f).toFloat(),
                0f, 0f, 0f, 0f,
            )
        }
        title.setTextColor(if (dark) 0xFFF2F3F5.toInt() else 0xFF15171C.toInt())
        closeButton.setTextColor(accent)
        emojiButton.setTextColor(if (dark) 0xFFE8EAED.toInt() else 0xFF1B1D24.toInt())
        val cellColor = if (dark) 0xFF2A2D33.toInt() else 0xFFFFFFFF.toInt()
        val textColor = if (dark) 0xFFE8EAED.toInt() else 0xFF1B1D24.toInt()
        for (i in 0 until grid.childCount) {
            val child = grid.getChildAt(i) as? TextView ?: continue
            if (child.tag == CELL_TAG) {
                child.setTextColor(textColor)
                child.background = GradientDrawable().apply {
                    setColor(cellColor)
                    cornerRadius = dp(10f).toFloat()
                }
            } else {
                child.setTextColor(if (dark) 0xFF9AA0A6.toInt() else 0xFF6B7178.toInt())
            }
        }
    }

    private fun dp(value: Float): Int = (value * density).toInt()

    companion object {
        private const val COLUMNS = 8
        private const val CELL_TAG = "symbol_cell"
    }
}
