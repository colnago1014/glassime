package com.colna.glassime

/**
 * 三种键盘页：
 *  - 字母页：QWERTY + 底排（?123 / 语言·输入法 / 逗号 / 空格 / 句号 / 回车）
 *  - 数字页：左边一列数学符号（+ - × ÷），中间 1-9，右下角小数点和退格
 *  - 符号页：常用符号 + 中文标点，底排可切回数字或字母
 */
object KeyboardLayout {

    const val MODE_LETTERS = 0
    const val MODE_NUMBERS = 1
    const val MODE_SYMBOLS = 2

    fun rows(mode: Int, shiftOn: Boolean): List<List<Key>> = when (mode) {
        MODE_NUMBERS -> numbers()
        MODE_SYMBOLS -> symbols()
        else -> letters(shiftOn)
    }

    private fun letters(shiftOn: Boolean): List<List<Key>> {
        val rows = ArrayList<List<Key>>()
        rows.add(chars("qwertyuiop"))
        rows.add(chars("asdfghjkl"))

        val third = ArrayList<Key>()
        third.add(Key.special(Key.T_SHIFT, if (shiftOn) "⇪" else "⇧", 1.7f))
        third.addAll(chars("zxcvbnm"))
        third.add(Key.special(Key.T_BACKSPACE, "⌫", 1.7f))
        rows.add(third)

        val bottom = ArrayList<Key>()
        bottom.add(Key.special(Key.T_MODE, "?123", 1.4f, "n"))
        bottom.add(Key(Key.T_LANGIME, "🌐", null, 1.0f))
        bottom.add(Key.ch(",", 0.9f))
        bottom.add(Key(Key.T_SPACE, "space", " ", 3.4f))
        bottom.add(Key.ch(".", 0.9f))
        bottom.add(Key.special(Key.T_ENTER, "⏎", 1.5f))
        rows.add(bottom)
        return rows
    }

    /**
     * 数字页（4 × 4）：
     *   + 1 2 3
     *   - 4 5 6
     *   × 7 8 9
     *   ÷ 0 . ⌫
     * 左边一列是数学符号，小数点和退格都在右边。
     */
    private fun numbers(): List<List<Key>> {
        val rows = ArrayList<List<Key>>()

        rows.add(listOf(Key.ch("+"), Key.ch("1"), Key.ch("2"), Key.ch("3")))
        rows.add(listOf(Key.ch("-"), Key.ch("4"), Key.ch("5"), Key.ch("6")))
        rows.add(listOf(Key.ch("×"), Key.ch("7"), Key.ch("8"), Key.ch("9")))
        rows.add(
            listOf(
                Key.ch("÷"),
                Key.ch("0"),
                Key.ch(".", 1f),
                Key.special(Key.T_BACKSPACE, "⌫", 1f),
            ),
        )

        val bottom = ArrayList<Key>()
        bottom.add(Key.special(Key.T_MODE, "符号", 1.3f, "s"))
        bottom.add(Key.special(Key.T_MODE, "ABC", 1.3f, "l"))
        bottom.add(Key(Key.T_EMOJI, "☺", null, 0.9f))
        bottom.add(Key(Key.T_SPACE, "space", " ", 2.4f))
        bottom.add(Key.special(Key.T_ENTER, "⏎", 1.3f))
        rows.add(bottom)
        return rows
    }

    private fun symbols(): List<List<Key>> {
        val rows = ArrayList<List<Key>>()
        rows.add(chars("-/:;()¥&@\""))
        rows.add(chars("#$%+=*?!~`"))
        rows.add(chars("《》「」『』【】…—"))

        val bottom = ArrayList<Key>()
        bottom.add(Key.special(Key.T_MODE, "123", 1.3f, "n"))
        bottom.add(Key.special(Key.T_MODE, "ABC", 1.3f, "l"))
        bottom.add(Key(Key.T_EMOJI, "☺", null, 0.9f))
        bottom.add(Key.ch(",", 0.9f))
        bottom.add(Key(Key.T_SPACE, "space", " ", 2.4f))
        bottom.add(Key.ch(".", 0.9f))
        bottom.add(Key.special(Key.T_ENTER, "⏎", 1.4f))
        rows.add(bottom)
        return rows
    }

    private fun chars(source: String): List<Key> = source.map { Key.ch(it.toString()) }
}
