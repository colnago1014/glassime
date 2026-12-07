package com.colna.glassime

import android.content.Context
import android.content.SharedPreferences

/** 用户可调的开关都在这里，改完不用重启输入法就生效。 */
class Prefs(context: Context) {

    private val sp: SharedPreferences =
        context.applicationContext.getSharedPreferences("glassime_settings", Context.MODE_PRIVATE)

    /** 震动强度百分比（30-150），默认 100。 */
    var hapticStrength: Int
        get() = sp.getInt("haptic_strength", 100)
        set(value) = sp.edit().putInt("haptic_strength", value).apply()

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

    /** 0 跟随系统 / 1 浅色 / 2 深色。旧版本只有 dark_glass 布尔值，这里兼容一下。 */
    var themeMode: Int
        get() {
            val stored = sp.getInt("theme_mode", -1)
            if (stored >= 0) return stored
            return if (sp.getBoolean("dark_glass", false)) Theme.MODE_DARK else Theme.MODE_SYSTEM
        }
        set(value) = sp.edit().putInt("theme_mode", value).apply()

    /** 从壁纸主色派生强调色（Material You 风格）。 */
    var dynamicColor: Boolean
        get() = sp.getBoolean("dynamic_color", true)
        set(value) = sp.edit().putBoolean("dynamic_color", value).apply()

    /** 中文拼音模式：字母先进候选栏，选词后才上屏。 */
    var chineseMode: Boolean
        get() = sp.getBoolean("chinese_mode", true)
        set(value) = sp.edit().putBoolean("chinese_mode", value).apply()

    /** 键盘底部的抬高底栏高度（dp）：手机上键盘太靠下时调大。 */
    var bottomPadDp: Int
        get() = sp.getInt("bottom_pad", 12)
        set(value) = sp.edit().putInt("bottom_pad", value).apply()

    /** 字母键滑动符号方向：0 微信式（上滑出符号）/ 1 Gboard 式（下滑出符号）/ 2 关闭 */
    var swipeStyle: Int
        get() = sp.getInt("swipe_style", 0)
        set(value) = sp.edit().putInt("swipe_style", value).apply()

    var syncEnabled: Boolean
        get() = sp.getBoolean("sync_enabled", false)
        set(value) = sp.edit().putBoolean("sync_enabled", value).apply()

    var syncAutoPaste: Boolean
        get() = sp.getBoolean("sync_autopaste", true)
        set(value) = sp.edit().putBoolean("sync_autopaste", value).apply()

    /** 两端填一样的口令才能互通；口令不传输，只当会话密钥的 salt。 */
    var syncPassphrase: String
        get() {
            val existing = sp.getString("sync_passphrase", null)
            if (!existing.isNullOrEmpty()) return existing
            val fresh = (1..8).map { "23456789ABCDEFGHJKLMNPQRSTUVWXYZ"[java.util.Random().nextInt(32)] }.joinToString("")
            sp.edit().putString("sync_passphrase", fresh).apply()
            return fresh
        }
        set(value) = sp.edit().putString("sync_passphrase", value).apply()

    var deviceName: String
        get() = sp.getString("device_name", null)
            ?: (android.os.Build.MODEL ?: "Android")
        set(value) = sp.edit().putString("device_name", value).apply()
}
