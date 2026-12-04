package com.colna.glassime;

import android.app.Activity;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

/** 设置页，全代码搭 UI，省得引 AppCompat。 */
public final class SettingsActivity extends Activity {

    private Prefs prefs;

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = new Prefs(this);

        ScrollView scrollView = new ScrollView(this);
        scrollView.setBackgroundColor(0xFFF6F7FA);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding((int) dp(20), (int) dp(28), (int) dp(20), (int) dp(40));

        TextView title = new TextView(this);
        title.setText(R.string.settings_title);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f);
        title.setTextColor(0xFF15171C);
        title.setTypeface(title.getTypeface(), android.graphics.Typeface.BOLD);
        root.addView(title);

        TextView subtitle = new TextView(this);
        subtitle.setText("玻璃、震动、音效、剪贴板，都在这里调。");
        subtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        subtitle.setTextColor(0xFF6B7178);
        subtitle.setPadding(0, (int) dp(6), 0, (int) dp(6));
        root.addView(subtitle);

        root.addView(section("怎么开起来"));
        root.addView(button("在系统设置里启用磨砂键盘", v ->
                startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))));
        root.addView(button("切换到现在用的输入法", v -> {
            InputMethodManager manager =
                    (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (manager != null) {
                manager.showInputMethodPicker();
            }
        }));

        root.addView(section("手感"));
        addSwitch(root, "按键震动", "每按一下给一点反馈", prefs.hapticsEnabled(),
                (button, checked) -> prefs.setHapticsEnabled(checked));
        addSwitch(root, "按键音效", "跟着系统触感音效走，系统静音就不响", prefs.soundEnabled(),
                (button, checked) -> prefs.setSoundEnabled(checked));

        root.addView(section("玻璃"));
        boolean blurSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S;
        Switch blurSwitch = addSwitch(root, "窗口磨砂",
                blurSupported ? "Android 12 以上才会真的模糊背后的内容" : "你的系统版本不支持，只能用半透明",
                blurSupported && prefs.blurEnabled(),
                (button, checked) -> prefs.setBlurEnabled(checked));
        blurSwitch.setEnabled(blurSupported);

        addSwitch(root, "深色玻璃", "夜里不刺眼", prefs.darkGlass(),
                (button, checked) -> prefs.setDarkGlass(checked));

        final TextView strengthLabel = new TextView(this);
        strengthLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        strengthLabel.setTextColor(0xFF6B7178);
        strengthLabel.setPadding(0, (int) dp(16), 0, (int) dp(4));
        strengthLabel.setText("模糊强度：" + prefs.blurStrength() + "%");
        root.addView(strengthLabel);

        final SeekBar seekBar = new SeekBar(this);
        seekBar.setMax(100);
        seekBar.setProgress(prefs.blurStrength());
        seekBar.setEnabled(blurSupported);
        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                strengthLabel.setText("模糊强度：" + progress + "%");
            }

            @Override
            public void onStartTrackingTouch(SeekBar bar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar bar) {
                prefs.setBlurStrength(bar.getProgress());
            }
        });
        root.addView(seekBar);

        root.addView(section("剪贴板"));
        TextView clipNote = new TextView(this);
        clipNote.setText("键盘顶部那条就是最近一条剪贴板，点一下直接粘贴，长按翻历史。"
                + "历史只存在本机，跨设备同步还没接。");
        clipNote.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        clipNote.setTextColor(0xFF6B7178);
        clipNote.setLineSpacing(dp(3), 1f);
        root.addView(clipNote);

        TextView version = new TextView(this);
        version.setText("磨砂键盘 v0.1.0");
        version.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        version.setTextColor(0xFF9AA0A8);
        version.setPadding(0, (int) dp(32), 0, 0);
        root.addView(version);

        scrollView.addView(root, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(scrollView);
    }

    private TextView section(String text) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        view.setTextColor(0xFF2B6CB0);
        view.setTypeface(view.getTypeface(), android.graphics.Typeface.BOLD);
        view.setPadding(0, (int) dp(22), 0, (int) dp(10));
        return view;
    }

    private Button button(String text, android.view.View.OnClickListener listener) {
        Button button = new Button(this);
        button.setText(text);
        button.setAllCaps(false);
        button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        button.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        button.setPadding((int) dp(16), 0, (int) dp(16), 0);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, (int) dp(50));
        params.bottomMargin = (int) dp(8);
        button.setLayoutParams(params);
        button.setOnClickListener(listener);
        return button;
    }

    private Switch addSwitch(LinearLayout root, String title, String subtitle, boolean checked,
                             CompoundButton.OnCheckedChangeListener listener) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(0, (int) dp(10), 0, (int) dp(10));

        Switch toggle = new Switch(this);
        toggle.setText(title);
        toggle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        toggle.setTextColor(0xFF1B1D24);
        toggle.setChecked(checked);
        toggle.setPadding((int) dp(2), 0, (int) dp(2), 0);
        toggle.setOnCheckedChangeListener(listener);

        TextView hint = new TextView(this);
        hint.setText(subtitle);
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        hint.setTextColor(0xFF8A9099);
        hint.setPadding((int) dp(14), 0, 0, 0);

        row.addView(toggle, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        row.addView(hint);
        root.addView(row);
        return toggle;
    }
}
