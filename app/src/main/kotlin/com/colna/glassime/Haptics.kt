package com.colna.glassime

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/** 按键震动。优先用系统预置的 TICK/CLICK，手感和各家 ROM 的调校一致。 */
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

    fun tick(strength: Int) {
        val v = vibrator ?: return
        if (!enabled) return
        try {
            when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
                    val effect = if (strength == LIGHT) VibrationEffect.EFFECT_TICK else VibrationEffect.EFFECT_CLICK
                    v.vibrate(VibrationEffect.createPredefined(effect))
                }
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.O -> {
                    val ms = if (strength == LIGHT) 7L else 14L
                    val amplitude = if (strength == LIGHT) 70 else 140
                    v.vibrate(VibrationEffect.createOneShot(ms, amplitude))
                }
                else -> {
                    @Suppress("DEPRECATION")
                    v.vibrate(if (strength == LIGHT) 7L else 14L)
                }
            }
        } catch (_: Throwable) {
            // 某些 ROM 在后台禁震动，别让输入法崩掉
        }
    }
}
