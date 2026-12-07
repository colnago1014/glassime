package com.colna.glassime

import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.GridLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * 可滑动的符号面板：
 *  - 顶部：标题 + 表情入口 + 收起
 *  - 中间：按分类分组的符号网格，字号/格高按屏幕尺寸自适应
 *  - 底部：分类栏，点一下带平滑滚动跳到对应分组
 */
class SymbolPanel(private val service: GlassImeService) : LinearLayout(service) {

    private val title = TextView(service)
    private val emojiButton = TextView(service)
    private val closeButton = TextView(service)
    private val grid = GridLayout(service)
    private val scroll = ScrollView(service)
    private val tabsRow = LinearLayout(service)
    private var dark = false

    /** 从符号面板跳去表情面板。 */
    var onEmoji: (() -> Unit)? = null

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
        "序号箭头" to listOf(
            "①", "②", "③", "④", "⑤", "⑥", "⑦", "⑧", "⑨", "⑩",
            "Ⅰ", "Ⅱ", "Ⅲ", "Ⅳ", "Ⅴ", "→", "←", "↑", "↓", "↔", "⇒", "⇐",
        ),
        "货币其他" to listOf(
            "¥", "$", "€", "£", "₩", "₽", "©", "®", "™", "✓", "✗", "★",
            "☆", "♦", "♠", "♥", "♣", "♪", "♫", "※", "§", "¶", "†", "‡",
        ),
    )

    private val density = resources.displayMetrics.density
    private val labelViews = ArrayList<TextView>()
    private val tabViews = ArrayList<TextView>()
    private var selectedTab = 0

    /** 按屏幕最小宽度分档，平板格子更大、手机更紧凑。 */
    private val compact: Boolean
        get() = resources.configuration.smallestScreenWidthDp < 400

    private val cellHeight: Int
        get() = dp(if (compact) 46f else if (resources.configuration.smallestScreenWidthDp < 600) 52f else 60f)

    private val cellTextSp: Float
        get() = if (compact) 19f else if (resources.configuration.smallestScreenWidthDp < 600) 22f else 25f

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
        grid.setPadding(dp(10f), dp(4f), dp(10f), dp(12f))
        scroll.isFillViewport = true
        scroll.addView(
            grid,
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
        )
        addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        // 底部分类栏
        tabsRow.orientation = HORIZONTAL
        tabsRow.gravity = Gravity.CENTER_VERTICAL
        tabsRow.setPadding(dp(8f), 0, dp(8f), 0)
        val tabsScroll = HorizontalScrollView(service).apply {
            isHorizontalScrollBarEnabled = false
            addView(tabsRow)
        }
        addView(tabsScroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(44f)))

        buildGrid()
        buildTabs()
    }

    private fun buildGrid() {
        grid.removeAllViews()
        labelViews.clear()
        for ((groupName, symbols) in groups) {
            val label = TextView(service).apply {
                text = groupName
                setTextSize(TypedValue.COMPLEX_UNIT_SP, if (compact) 12f else 13f)
            }
            labelViews.add(label)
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
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, cellTextSp)
                    isClickable = true
                    setOnClickListener { commit(symbol) }
                }
                val cellParams = GridLayout.LayoutParams().apply {
                    width = 0
                    height = cellHeight
                    columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                    setMargins(dp(2f), dp(2f), dp(2f), dp(2f))
                }
                grid.addView(cell, cellParams)
            }
        }
    }

    private fun buildTabs() {
        tabsRow.removeAllViews()
        tabViews.clear()
        groups.forEachIndexed { index, (name, _) ->
            val tab = TextView(service).apply {
                text = name
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_SP, if (compact) 12f else 13f)
                setPadding(dp(12f), dp(6f), dp(12f), dp(6f))
                isClickable = true
                setOnClickListener {
                    selectedTab = index
                    applyTabState()
                    scrollToGroup(index)
                }
            }
            val params = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { setMargins(dp(4f), 0, dp(4f), 0) }
            tabsRow.addView(tab, params)
            tabViews.add(tab)
        }
        applyTabState()
    }

    /** 平滑滚到对应分组；位置要等布局完成才准，所以 post 一下。 */
    private fun scrollToGroup(index: Int) {
        val label = labelViews.getOrNull(index) ?: return
        scroll.post {
            val target = (label.top - dp(6f)).coerceAtLeast(0)
            scroll.smoothScrollTo(0, target)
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
        applyColors()
        visibility = VISIBLE
        // 从下往上淡入，和键盘其它面板保持一致
        translationY = dp(16f).toFloat()
        alpha = 0f
        animate().translationY(0f).alpha(1f).setDuration(150L).start()
    }

    fun hide() {
        animate().alpha(0f).translationY(dp(16f).toFloat()).setDuration(110L)
            .withEndAction {
                visibility = GONE
                alpha = 1f
                translationY = 0f
            }
            .start()
    }

    fun setDark(isDark: Boolean) {
        dark = isDark
        applyColors()
    }

    private fun applyTabState() {
        val accent = Theme.accent(service, service.prefs)
        tabViews.forEachIndexed { index, tab ->
            val active = index == selectedTab
            tab.setTextColor(
                when {
                    active -> if (dark) 0xFF12141A.toInt() else 0xFFFFFFFF.toInt()
                    dark -> 0xFFB8BDC4.toInt()
                    else -> 0xFF5A6068.toInt()
                },
            )
            tab.background = GradientDrawable().apply {
                setColor(
                    when {
                        active -> accent
                        dark -> 0xFF2A2D33.toInt()
                        else -> 0xFFEDF0F4.toInt()
                    },
                )
                cornerRadius = dp(14f).toFloat()
            }
        }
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
        applyTabState()
    }

    private fun dp(value: Float): Int = (value * density).toInt()

    companion object {
        private const val COLUMNS = 8
        private const val CELL_TAG = "symbol_cell"
    }
}
