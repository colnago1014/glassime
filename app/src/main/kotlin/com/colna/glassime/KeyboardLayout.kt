package com.colna.glassime

/**
 * 三种键盘页：
 *  - 字母页：QWERTY + 底排（?123 / emoji / 逗号 / 空格 / 句号 / 回车）
 *  - 数字页：九宫格 1-9 + 底排（ABC / 符号 / 0 / . / ⌫ / 回车）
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
        bottom.add(Key.special(Key.T_MODE, "?123", 1.5f, "n"))
        bottom.add(Key(Key.T_EMOJI, "☺", null, 1.0f))
        bottom.add(Key.ch(",", 0.9f))
        bottom.add(Key(Key.T_SPACE, "space", " ", 3.6f))
        bottom.add(Key.ch(".", 0.9f))
        bottom.add(Key.special(Key.T_ENTER, "⏎", 1.5f))
        rows.add(bottom)
        return rows
    }

    /** 九宫格数字页：1-9 三列，底下是 0、小数点、退格。 */
    private fun numbers(): List<List<Key>> {
        val rows = ArrayList<List<Key>>()
        rows.add(chars("123"))
        rows.add(chars("456"))
        rows.add(chars("789"))

        val bottom = ArrayList<Key>()
        bottom.add(Key.special(Key.T_MODE, "ABC", 1.4f, "l"))
        bottom.add(Key.special(Key.T_MODE, "符号", 1.4f, "s"))
        bottom.add(Key.ch("0", 1.2f))
        bottom.add(Key.ch(".", 0.9f))
        bottom.add(Key.special(Key.T_BACKSPACE, "⌫", 1.4f))
        bottom.add(Key.special(Key.T_ENTER, "⏎", 1.5f))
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
        bottom.add(Key(Key.T_EMOJI, "☺", null, 1.0f))
        bottom.add(Key.ch(",", 0.9f))
        bottom.add(Key(Key.T_SPACE, "space", " ", 2.6f))
        bottom.add(Key.ch(".", 0.9f))
        bottom.add(Key.special(Key.T_ENTER, "⏎", 1.5f))
        rows.add(bottom)
        return rows
    }

    private fun chars(source: String): List<Key> = source.map { Key.ch(it.toString()) }
}
