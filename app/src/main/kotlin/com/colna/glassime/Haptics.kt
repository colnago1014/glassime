package com.colna.glassime

import android.content.Context
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.HapticFeedbackConstants
import android.view.View

/**
 * 按键震动。
 *
 * 优先用 View.performHapticFeedback(KEYBOARD_TAP)：走系统触感反馈通道，
 * 各家 ROM 的强度调校和「触感反馈」总开关都会生效。
 * 系统不认（返回 false）时退回 Vibrator，用 oneShot 而不是预置效果——
 * 小米平板的预置 TICK/CLICK 会返回 IGNORED_UNSUPPORTED，等于没振。
 */
class Haptics(private val context: Context) {

    companion object {
        const val LIGHT = 0
        const val MEDIUM = 1
    }

    private val vibrator: Vibrator? = run {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                manager?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
        } catch (_: Throwable) {
            null
        }
    }

    var enabled: Boolean = vibrator?.hasVibrator() == true

    val available: Boolean
        get() = vibrator?.hasVibrator() == true

    /** 震动强度倍率：1.0 = 默认，可在设置里调。 */
    var strengthScale: Float = 1f

    fun tick(view: View?, strength: Int) {
        if (!enabled) return
        // 直接走 Vibrator：很多 ROM 关掉「触感反馈」后 performHapticFeedback 不震
        // （返回 true 但没效果），键盘就废了震动。这里统一直连，保证按一下震一下。
        vibrateDirect(strength)
    }

    /**
     * 系统「触感反馈」关着的时候，平台会把 TOUCH 用途的振动标成 ignored_for_settings 直接丢弃，
     * 这时改用闹钟通道，保证键盘自己的震动开关仍然有效。
     */
    private fun attributes(): VibrationAttributes {
        val systemTouchOn = try {
            android.provider.Settings.System.getInt(
                context.contentResolver,
                android.provider.Settings.System.HAPTIC_FEEDBACK_ENABLED,
                1,
            ) == 1
        } catch (_: Throwable) {
            true
        }
        val usage = if (systemTouchOn) {
            VibrationAttributes.USAGE_TOUCH
        } else {
            VibrationAttributes.USAGE_ALARM
        }
        return VibrationAttributes.createForUsage(usage)
    }

    private fun vibrateDirect(strength: Int) {
        val v = vibrator ?: return
        try {
            val baseMs = if (strength == LIGHT) 16L else 28L
            val baseAmp = if (strength == LIGHT) 165 else 240
            val ms = (baseMs * strengthScale).toLong().coerceIn(5L, 120L)
            val amplitude = (baseAmp * strengthScale).toInt().coerceIn(1, 255)
            val effect = if (v.hasAmplitudeControl()) {
                VibrationEffect.createOneShot(ms, amplitude)
            } else {
                VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                v.vibrate(effect, attributes())
            } else {
                v.vibrate(effect)
            }
        } catch (_: Throwable) {
            // 某些 ROM 在后台禁震动，别让输入法崩掉
        }
    }
}
