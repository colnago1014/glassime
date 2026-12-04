package com.colna.glassime;

/** 一个键的定义。weight 决定它在同一行里占多宽。 */
public final class Key {

    public static final int T_CHAR = 0;
    public static final int T_SHIFT = 1;
    public static final int T_BACKSPACE = 2;
    public static final int T_ENTER = 3;
    public static final int T_SPACE = 4;
    public static final int T_MODE = 5;
    public static final int T_CLIPBOARD = 6;
    public static final int T_SETTINGS = 7;
    public static final int T_HIDE = 8;

    public final int type;
    public final String label;
    public final String value;
    public final float weight;

    public Key(int type, String label, String value, float weight) {
        this.type = type;
        this.label = label;
        this.value = value;
        this.weight = weight;
    }

    public static Key ch(String value) {
        return new Key(T_CHAR, value, value, 1f);
    }

    public static Key ch(String value, float weight) {
        return new Key(T_CHAR, value, value, weight);
    }

    public static Key special(int type, String label) {
        return new Key(type, label, null, 1.5f);
    }

    public static Key special(int type, String label, float weight) {
        return new Key(type, label, null, weight);
    }
}
