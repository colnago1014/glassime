package com.colna.glassime;

import java.util.ArrayList;
import java.util.List;

/** 键盘行定义。目前两页：英文 + 数字符号。 */
public final class KeyboardLayout {

    private KeyboardLayout() {
    }

    public static List<List<Key>> rows(boolean symbols, boolean shiftOn) {
        List<List<Key>> rows = new ArrayList<>();
        if (!symbols) {
            rows.add(chars("qwertyuiop"));
            rows.add(chars("asdfghjkl"));

            List<Key> third = new ArrayList<>();
            third.add(Key.special(Key.T_SHIFT, shiftOn ? "⇪" : "⇧", 1.7f));
            third.addAll(chars("zxcvbnm"));
            third.add(Key.special(Key.T_BACKSPACE, "⌫", 1.7f));
            rows.add(third);

            List<Key> bottom = new ArrayList<>();
            bottom.add(Key.special(Key.T_MODE, "?123", 1.7f));
            bottom.add(Key.ch(","));
            bottom.add(new Key(Key.T_SPACE, "space", " ", 4.3f));
            bottom.add(Key.ch("."));
            bottom.add(Key.special(Key.T_ENTER, "⏎", 1.7f));
            rows.add(bottom);
        } else {
            rows.add(chars("1234567890"));
            rows.add(chars("-/:;()¥&@\""));

            List<Key> third = new ArrayList<>();
            third.add(Key.ch("#"));
            third.add(Key.ch("$"));
            third.add(Key.ch("%"));
            third.add(Key.ch("+"));
            third.add(Key.ch("="));
            third.add(Key.ch("*"));
            third.add(Key.ch("?"));
            third.add(Key.ch("!"));
            third.add(Key.special(Key.T_BACKSPACE, "⌫", 1.7f));
            rows.add(third);

            List<Key> bottom = new ArrayList<>();
            bottom.add(Key.special(Key.T_MODE, "ABC", 1.7f));
            bottom.add(Key.ch(","));
            bottom.add(new Key(Key.T_SPACE, "space", " ", 4.3f));
            bottom.add(Key.ch("."));
            bottom.add(Key.special(Key.T_ENTER, "⏎", 1.7f));
            rows.add(bottom);
        }
        return rows;
    }

    private static List<Key> chars(String source) {
        List<Key> keys = new ArrayList<>();
        for (int i = 0; i < source.length(); i++) {
            keys.add(Key.ch(String.valueOf(source.charAt(i))));
        }
        return keys;
    }
}
