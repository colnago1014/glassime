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

    fun accent(context: Context, prefs: Prefs): Int {
        if (!prefs.dynamicColor) return DEFAULT_ACCENT
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.S) return DEFAULT_ACCENT
        return try {
            val wm = android.app.WallpaperManager.getInstance(context)
            val colors = wm.getWallpaperColors(android.app.WallpaperManager.FLAG_SYSTEM)
                ?: return DEFAULT_ACCENT
            tune(colors.primaryColor.toArgb())
        } catch (_: Throwable) {
            DEFAULT_ACCENT
        }
    }

    /** 壁纸主色经常太淡、太灰或太暗，统一拉到够鲜艳又不太刺眼的区间。 */
    private fun tune(color: Int): Int {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(color, hsv)
        hsv[1] = hsv[1].coerceIn(0.62f, 0.82f)
        hsv[2] = hsv[2].coerceIn(0.72f, 0.88f)
        return android.graphics.Color.HSVToColor(hsv)
    }

    fun darker(color: Int, factor: Float = 0.78f): Int {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(color, hsv)
        hsv[2] = (hsv[2] * factor).coerceIn(0f, 1f)
        return android.graphics.Color.HSVToColor(hsv)
    }

    fun blend(from: Int, to: Int, t: Float): Int {
        val r = (android.graphics.Color.red(from) * (1 - t) + android.graphics.Color.red(to) * t).toInt()
        val g = (android.graphics.Color.green(from) * (1 - t) + android.graphics.Color.green(to) * t).toInt()
        val b = (android.graphics.Color.blue(from) * (1 - t) + android.graphics.Color.blue(to) * t).toInt()
        return android.graphics.Color.rgb(r, g, b)
    }

    private const val DEFAULT_ACCENT = -12914456 // 0xFF3B70E8
}
