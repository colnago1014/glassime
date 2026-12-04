package com.colna.glassime;

import android.content.Context;
import android.content.SharedPreferences;

/** 用户可调的开关都放这里，改完不用重启输入法就生效。 */
public final class Prefs {

    private static final String NAME = "glassime_settings";

    private final SharedPreferences sp;

    public Prefs(Context context) {
        sp = context.getApplicationContext().getSharedPreferences(NAME, Context.MODE_PRIVATE);
    }

    public boolean hapticsEnabled() {
        return sp.getBoolean("haptics", true);
    }

    public void setHapticsEnabled(boolean enabled) {
        sp.edit().putBoolean("haptics", enabled).apply();
    }

    public boolean soundEnabled() {
        return sp.getBoolean("sound", true);
    }

    public void setSoundEnabled(boolean enabled) {
        sp.edit().putBoolean("sound", enabled).apply();
    }

    /** Android 12 起才真正支持窗口磨砂，低版本这里返回 false。 */
    public boolean blurEnabled() {
        return sp.getBoolean("blur", true);
    }

    public void setBlurEnabled(boolean enabled) {
        sp.edit().putBoolean("blur", enabled).apply();
    }

    /** 0..100，映射到 0..120dp 的模糊半径。 */
    public int blurStrength() {
        return sp.getInt("blur_strength", 55);
    }

    public void setBlurStrength(int value) {
        sp.edit().putInt("blur_strength", Math.max(0, Math.min(100, value))).apply();
    }

    public boolean darkGlass() {
        return sp.getBoolean("dark_glass", false);
    }

    public void setDarkGlass(boolean enabled) {
        sp.edit().putBoolean("dark_glass", enabled).apply();
    }
}
