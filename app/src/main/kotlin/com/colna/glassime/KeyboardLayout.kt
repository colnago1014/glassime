package com.colna.glassime

/** 键盘行定义。目前两页：英文 + 数字符号。 */
object KeyboardLayout {

    fun rows(symbols: Boolean, shiftOn: Boolean): List<List<Key>> {
        val rows = ArrayList<List<Key>>()
        if (!symbols) {
            rows.add(chars("qwertyuiop"))
            rows.add(chars("asdfghjkl"))

            val third = ArrayList<Key>()
            third.add(Key.special(Key.T_SHIFT, if (shiftOn) "⇪" else "⇧", 1.7f))
            third.addAll(chars("zxcvbnm"))
            third.add(Key.special(Key.T_BACKSPACE, "⌫", 1.7f))
            rows.add(third)

            val bottom = ArrayList<Key>()
            bottom.add(Key.special(Key.T_MODE, "?123", 1.5f))
            bottom.add(Key(Key.T_EMOJI, "☺", null, 1.0f))
            bottom.add(Key.ch(",", 0.9f))
            bottom.add(Key(Key.T_SPACE, "space", " ", 3.6f))
            bottom.add(Key.ch(".", 0.9f))
            bottom.add(Key.special(Key.T_ENTER, "⏎", 1.5f))
            rows.add(bottom)
        } else {
            rows.add(chars("1234567890"))
            rows.add(chars("-/:;()¥&@\""))

            val third = ArrayList<Key>()
            for (c in "#$%+=*?!") {
                third.add(Key.ch(c.toString()))
            }
            third.add(Key.special(Key.T_BACKSPACE, "⌫", 1.7f))
            rows.add(third)

            val bottom = ArrayList<Key>()
            bottom.add(Key.special(Key.T_MODE, "ABC", 1.5f))
            bottom.add(Key(Key.T_EMOJI, "☺", null, 1.0f))
            bottom.add(Key.ch(",", 0.9f))
            bottom.add(Key(Key.T_SPACE, "space", " ", 3.6f))
            bottom.add(Key.ch(".", 0.9f))
            bottom.add(Key.special(Key.T_ENTER, "⏎", 1.5f))
            rows.add(bottom)
        }
        return rows
    }

    private fun chars(source: String): List<Key> = source.map { Key.ch(it.toString()) }
}
