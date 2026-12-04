package com.colna.glassime;

import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.inputmethodservice.InputMethodService;
import android.os.Build;
import android.util.TypedValue;
import android.view.KeyEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;

import java.util.Random;

/** 输入法本体：窗口、输入逻辑、音效震动、剪贴板都在这里串起来。 */
public class GlassImeService extends InputMethodService {

    private final Random random = new Random();

    private Prefs prefs;
    private Haptics haptics;
    private SoundFx sound;
    private ClipboardStore clips;
    private ImeView imeView;

    @Override
    public void onCreate() {
        super.onCreate();
        prefs = new Prefs(this);
        haptics = new Haptics(this);
        sound = new SoundFx(this);
        clips = new ClipboardStore(this);
    }

    @Override
    public View onCreateInputView() {
        imeView = new ImeView(this);
        return imeView;
    }

    @Override
    public void onStartInputView(EditorInfo info, boolean restarting) {
        super.onStartInputView(info, restarting);
        applyGlass();
        haptics.setEnabled(prefs.hapticsEnabled());
        sound.setEnabled(prefs.soundEnabled());
        if (imeView != null) {
            imeView.onShow();
        }
    }

    @Override
    public void onFinishInputView(boolean finishingInput) {
        super.onFinishInputView(finishingInput);
        if (imeView != null) {
            imeView.onHide();
        }
    }

    private void applyGlass() {
        Window window = getWindow().getWindow();
        if (window == null) {
            return;
        }
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        WindowManager.LayoutParams params = window.getAttributes();
        params.dimAmount = 0f;
        window.setAttributes(params);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && prefs.blurEnabled()) {
            try {
                window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND);
                float dp = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP,
                        prefs.blurStrength() * 1.2f, getResources().getDisplayMetrics());
                window.setBackgroundBlurRadius((int) dp);
            } catch (Throwable ignored) {
                // 有些 ROM 不开放窗口模糊，退化成半透明玻璃
            }
        }
    }

    public Prefs prefs() {
        return prefs;
    }

    public ClipboardStore clips() {
        return clips;
    }

    public void feedback(int strength) {
        haptics.tick(strength);
        sound.play(0.94f + random.nextFloat() * 0.12f);
    }

    public void commitText(String text) {
        if (text == null) {
            return;
        }
        InputConnection connection = getCurrentInputConnection();
        if (connection == null) {
            return;
        }
        connection.commitText(text, 1);
    }

    public void backspace() {
        InputConnection connection = getCurrentInputConnection();
        if (connection == null) {
            return;
        }
        CharSequence selected = connection.getSelectedText(0);
        if (selected != null && selected.length() > 0) {
            connection.commitText("", 1);
            return;
        }
        connection.deleteSurroundingText(1, 0);
    }

    public void enter() {
        InputConnection connection = getCurrentInputConnection();
        if (connection == null) {
            return;
        }
        EditorInfo info = getCurrentInputEditorInfo();
        boolean multiline = info != null
                && (info.inputType & android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0;
        int action = info != null
                ? (info.imeOptions & EditorInfo.IME_MASK_ACTION)
                : EditorInfo.IME_ACTION_NONE;
        boolean noEnterAction = info != null
                && (info.imeOptions & EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0;

        if (!multiline && !noEnterAction
                && action != EditorInfo.IME_ACTION_NONE
                && action != EditorInfo.IME_ACTION_UNSPECIFIED) {
            connection.performEditorAction(action);
            return;
        }
        connection.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER));
        connection.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER));
    }

    public void pasteLatestClip() {
        String latest = clips.latest();
        if (latest == null) {
            return;
        }
        commitText(latest);
        feedback(Haptics.LIGHT);
    }

    public void openSettings() {
        try {
            Intent intent = new Intent(this, SettingsActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
        } catch (Throwable ignored) {
            // 后台启动被系统拦了就安静失败
        }
    }
}
