package com.colna.glassime

import android.content.Context
import android.content.res.Configuration

/** 主题状态：跟随系统 / 强制浅色 / 强制深色。 */
object Theme {

    const val MODE_SYSTEM = 0
    const val MODE_LIGHT = 1
    const val MODE_DARK = 2

    fun isDark(context: Context, prefs: Prefs): Boolean = when (prefs.themeMode) {
        MODE_LIGHT -> false
        MODE_DARK -> true
        else -> (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
    }

    fun label(mode: Int): String = when (mode) {
        MODE_LIGHT -> "浅色"
        MODE_DARK -> "深色"
        else -> "跟随系统"
    }
}
