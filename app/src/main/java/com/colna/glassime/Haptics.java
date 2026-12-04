package com.colna.glassime;

import android.content.Context;
import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;

/** 按键震动。优先用系统预置的 TICK/CLICK，手感和各家 ROM 调校一致。 */
public final class Haptics {

    public static final int LIGHT = 0;
    public static final int MEDIUM = 1;

    private final Vibrator vibrator;
    private boolean enabled;

    public Haptics(Context context) {
        Vibrator v = null;
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                VibratorManager manager =
                        (VibratorManager) context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE);
                if (manager != null) {
                    v = manager.getDefaultVibrator();
                }
            } else {
                v = (Vibrator) context.getSystemService(Context.VIBRATOR_SERVICE);
            }
        } catch (Throwable ignored) {
            v = null;
        }
        vibrator = v;
        enabled = v != null && v.hasVibrator();
    }

    public void setEnabled(boolean value) {
        enabled = value && vibrator != null && vibrator.hasVibrator();
    }

    public boolean isAvailable() {
        return vibrator != null && vibrator.hasVibrator();
    }

    public void tick(int strength) {
        if (!enabled || vibrator == null) {
            return;
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                int predefined = strength == LIGHT
                        ? VibrationEffect.EFFECT_TICK
                        : VibrationEffect.EFFECT_CLICK;
                vibrator.vibrate(VibrationEffect.createPredefined(predefined));
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                int ms = strength == LIGHT ? 7 : 14;
                int amplitude = strength == LIGHT ? 70 : 140;
                vibrator.vibrate(VibrationEffect.createOneShot(ms, amplitude));
            } else {
                vibrator.vibrate(strength == LIGHT ? 7 : 14);
            }
        } catch (Throwable ignored) {
            // 某些 ROM 会在后台禁震动，别让输入法崩掉
        }
    }
}
