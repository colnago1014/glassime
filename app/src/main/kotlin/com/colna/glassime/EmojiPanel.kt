package com.colna.glassime

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** 表情面板：上面是最近用过的，下面是常用表情。 */
class EmojiPanel(private val service: GlassImeService) : LinearLayout(service) {

    companion object {
        private const val PREFS = "glassime_emoji"
        private const val KEY_RECENT = "recent"
        private const val MAX_RECENT = 16
        private const val COLUMNS = 8

        private val ALL = listOf(
            "😀", "😃", "😄", "😁", "😆", "😅", "🤣", "😂",
            "🙂", "🙃", "😉", "😊", "😇", "🥰", "😍", "🤩",
            "😘", "😗", "😚", "😙", "🥲", "😋", "😛", "😜",
            "🤪", "😝", "🤑", "🤗", "🤭", "🤫", "🤔", "🤐",
            "🤨", "😐", "😑", "😶", "😏", "😒", "🙄", "😬",
            "😮", "😯", "😲", "😳", "🥺", "😦", "😧", "😨",
            "😰", "😥", "😢", "😭", "😱", "😖", "😣", "😞",
            "😓", "😩", "😫", "🥱", "😤", "😡", "😠", "🤬",
            "👍", "👎", "👌", "✌️", "🤞", "🤟", "🤘", "👏",
            "🙌", "👐", "🤲", "🙏", "🤝", "💪", "👀", "🧠",
            "❤️", "🧡", "💛", "💚", "💙", "💜", "🖤", "🤍",
            "💔", "💯", "🔥", "✨", "🎉", "🎊", "🎁", "🌈",
            "☀️", "🌙", "⭐", "🌸", "🍀", "🌊", "❄️", "⚡",
            "🍎", "🍊", "🍋", "🍉", "🍇", "🍓", "🍒", "🥑",
            "🍞", "🥐", "🍕", "🍔", "🍟", "🍣", "🍜", "🍰",
            "☕", "🍺", "🥤", "🍻", "🎮", "🎧", "🎵", "📷",
            "💻", "📱", "⌚", "🚀", "✈️", "🚗", "🏠", "💤",
        )
    }

    private val density = resources.displayMetrics.density
    private val prefs = service.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val content = LinearLayout(service)
    private val recentRow = LinearLayout(service)
    private val recentLabel = TextView(service)
    private val title = TextView(service)
    private val closeButton = TextView(service)
    private var dark = false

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
            text = "表情"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        }

        closeButton.apply {
            text = "收起"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding(dp(12f), dp(8f), dp(12f), dp(8f))
            setOnClickListener { hide() }
        }

        header.addView(title, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(closeButton)

        recentLabel.apply {
            text = "最近使用"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setPadding(dp(20f), dp(8f), dp(20f), dp(4f))
        }

        recentRow.apply {
            orientation = HORIZONTAL
            setPadding(dp(12f), 0, dp(12f), dp(6f))
        }

        content.apply {
            orientation = VERTICAL
            setPadding(dp(12f), 0, dp(12f), dp(18f))
        }

        val scroll = ScrollView(service).apply { isFillViewport = true }
        scroll.addView(content, android.widget.FrameLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT,
        ))

        val body = LinearLayout(service).apply { orientation = VERTICAL }
        body.addView(recentLabel)
        body.addView(recentRow)
        body.addView(scroll, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f,
        ))

        addView(header, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(52f),
        ))
        addView(body, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f,
        ))
        setDark(false)
    }

    fun setDark(dark: Boolean) {
        this.dark = dark
        title.setTextColor(if (dark) 0xFFF2F3F5.toInt() else 0xFF1B1D24.toInt())
        recentLabel.setTextColor(if (dark) 0xFF8E939B.toInt() else 0xFF8A9099.toInt())
        closeButton.setTextColor(if (dark) 0xFF7FB2E5.toInt() else 0xFF2B6CB0.toInt())
        background = GradientDrawable().apply {
            setColor(if (dark) 0xFF17191D.toInt() else 0xFFFFFFFF.toInt())
            cornerRadii = floatArrayOf(dp(22f).toFloat(), dp(22f).toFloat(), dp(22f).toFloat(), dp(22f).toFloat(), 0f, 0f, 0f, 0f)
        }
        rebuild()
    }

    fun toggle() {
        if (visibility == VISIBLE) hide() else show()
    }

    fun show() {
        rebuild()
        visibility = VISIBLE
        bringToFront()
        alpha = 0f
        translationY = dp(18f).toFloat()
        animate().alpha(1f).translationY(0f).setDuration(140).start()
    }

    fun hide() {
        if (visibility != VISIBLE) return
        animate().alpha(0f).translationY(dp(18f).toFloat()).setDuration(110)
            .withEndAction { visibility = GONE }.start()
    }

    private fun rebuild() {
        val recent = loadRecent()
        recentRow.removeAllViews()
        recentLabel.visibility = if (recent.isEmpty()) GONE else VISIBLE
        recentRow.visibility = if (recent.isEmpty()) GONE else VISIBLE
        for (e in recent) {
            recentRow.addView(emojiCell(e), cellParams())
        }

        content.removeAllViews()
        var row: LinearLayout? = null
        for ((index, e) in ALL.withIndex()) {
            if (index % COLUMNS == 0) {
                row = LinearLayout(service).apply { orientation = HORIZONTAL }
                content.addView(row, LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT,
                ))
            }
            row?.addView(emojiCell(e), cellParams())
        }
    }

    private fun cellParams() = LinearLayout.LayoutParams(0, dp(46f), 1f)

    private fun emojiCell(emoji: String): TextView = TextView(service).apply {
        text = emoji
        gravity = Gravity.CENTER
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
        setOnClickListener {
            service.commitText(emoji)
            remember(emoji)
            service.feedback(null, Haptics.LIGHT)
        }
    }

    private fun remember(emoji: String) {
        val recent = loadRecent().toMutableList()
        recent.remove(emoji)
        recent.add(0, emoji)
        while (recent.size > MAX_RECENT) recent.removeAt(recent.size - 1)
        prefs.edit().putString(KEY_RECENT, TextUtils.join("\u0001", recent)).apply()
        post { rebuild() }
    }

    private fun loadRecent(): List<String> {
        val raw = prefs.getString(KEY_RECENT, null) ?: return emptyList()
        return raw.split('\u0001').filter { it.isNotEmpty() }
    }

    private fun dp(value: Float) = (value * density).toInt()
}
