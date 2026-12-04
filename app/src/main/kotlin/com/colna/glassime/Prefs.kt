package com.colna.glassime

import android.content.Context
import android.content.SharedPreferences

/** 用户可调的开关都在这里，改完不用重启输入法就生效。 */
class Prefs(context: Context) {

    private val sp: SharedPreferences =
        context.applicationContext.getSharedPreferences("glassime_settings", Context.MODE_PRIVATE)

    var hapticsEnabled: Boolean
        get() = sp.getBoolean("haptics", true)
        set(value) = sp.edit().putBoolean("haptics", value).apply()

    var soundEnabled: Boolean
        get() = sp.getBoolean("sound", true)
        set(value) = sp.edit().putBoolean("sound", value).apply()

    /** Android 12 起才真正支持窗口磨砂，低版本这里就算开着也会降级。 */
    var blurEnabled: Boolean
        get() = sp.getBoolean("blur", true)
        set(value) = sp.edit().putBoolean("blur", value).apply()

    /** 0..100，映射到 0..120dp 的模糊半径。 */
    var blurStrength: Int
        get() = sp.getInt("blur_strength", 55)
        set(value) = sp.edit().putInt("blur_strength", value.coerceIn(0, 100)).apply()

    var darkGlass: Boolean
        get() = sp.getBoolean("dark_glass", false)
        set(value) = sp.edit().putBoolean("dark_glass", value).apply()
}
