package com.colna.glassime

/** 一个键的定义。weight 决定它在同一行里占多宽。 */
class Key(
    @JvmField val type: Int,
    @JvmField val label: String,
    @JvmField val value: String?,
    @JvmField val weight: Float,
) {
    companion object {
        const val T_CHAR = 0
        const val T_SHIFT = 1
        const val T_BACKSPACE = 2
        const val T_ENTER = 3
        const val T_SPACE = 4
        const val T_MODE = 5
        const val T_CLIPBOARD = 6
        const val T_SETTINGS = 7
        const val T_HIDE = 8
        const val T_EMOJI = 9

        /** 语音/输入法组合键：点一下切中英，长按切系统输入法。 */
        const val T_LANGIME = 10

        /** 打开可滑动的符号面板。 */
        const val T_SYMBOL = 11

        /** 句号/逗号合并键：中文出「。」，英文出「.」。 */
        const val T_PUNCT = 12

        @JvmStatic
        fun ch(value: String, weight: Float = 1f) = Key(T_CHAR, value, value, weight)

        @JvmStatic
        fun special(type: Int, label: String, weight: Float = 1.5f, value: String? = null) =
            Key(type, label, value, weight)
    }
}
