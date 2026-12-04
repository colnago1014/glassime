package com.colna.glassime

import android.content.Context
import android.os.Build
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
class Haptics(context: Context) {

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

    fun tick(view: View?, strength: Int) {
        if (!enabled) return

        val constant = if (strength == LIGHT) {
            HapticFeedbackConstants.KEYBOARD_TAP
        } else {
            HapticFeedbackConstants.LONG_PRESS
        }
        if (view != null) {
            try {
                val handled = view.performHapticFeedback(
                    constant,
                    HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING,
                )
                if (handled) return
            } catch (_: Throwable) {
                // 掉到下面的 Vibrator 兜底
            }
        }
        vibrateDirect(strength)
    }

    private fun vibrateDirect(strength: Int) {
        val v = vibrator ?: return
        try {
            val ms = if (strength == LIGHT) 8L else 16L
            val amplitude = if (strength == LIGHT) 90 else 180
            val effect = if (v.hasAmplitudeControl()) {
                VibrationEffect.createOneShot(ms, amplitude)
            } else {
                VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE)
            }
            v.vibrate(effect)
        } catch (_: Throwable) {
            // 某些 ROM 在后台禁震动，别让输入法崩掉
        }
    }
}
