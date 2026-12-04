package com.colna.glassime;

import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;

/** 剪贴板历史抽屉，盖在键盘上面。 */
public final class ClipboardPanel extends LinearLayout {

    private final GlassImeService service;
    private final LinearLayout rows;
    private final ScrollView scroll;
    private final TextView title;
    private final TextView clearButton;
    private final TextView closeButton;
    private final float density;
    private boolean dark;

    public ClipboardPanel(GlassImeService service) {
        super(service);
        this.service = service;
        this.density = getResources().getDisplayMetrics().density;
        setOrientation(VERTICAL);
        setVisibility(GONE);
        setClickable(true);

        LinearLayout header = new LinearLayout(service);
        header.setOrientation(HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding((int) dp(20), 0, (int) dp(12), 0);

        title = new TextView(service);
        title.setText(R.string.clipboard_title);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        title.setTypeface(title.getTypeface(), android.graphics.Typeface.BOLD);

        clearButton = new TextView(service);
        clearButton.setText(R.string.clipboard_clear);
        clearButton.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        clearButton.setPadding((int) dp(12), (int) dp(8), (int) dp(12), (int) dp(8));
        clearButton.setOnClickListener(v -> {
            service.clips().clear();
            rebuild(service.clips().items());
        });

        closeButton = new TextView(service);
        closeButton.setText(R.string.clipboard_close);
        closeButton.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        closeButton.setPadding((int) dp(12), (int) dp(8), (int) dp(12), (int) dp(8));
        closeButton.setOnClickListener(v -> hide());

        header.addView(title, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        header.addView(clearButton);
        header.addView(closeButton);

        rows = new LinearLayout(service);
        rows.setOrientation(VERTICAL);
        rows.setPadding((int) dp(12), (int) dp(4), (int) dp(12), (int) dp(16));

        scroll = new ScrollView(service);
        scroll.setFillViewport(true);
        scroll.addView(rows, new ScrollView.LayoutParams(
                ScrollView.LayoutParams.MATCH_PARENT, ScrollView.LayoutParams.WRAP_CONTENT));

        addView(header, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, (int) dp(52)));
        addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
    }

    public void setDark(boolean dark) {
        this.dark = dark;
        title.setTextColor(dark ? 0xFFF2F3F5 : 0xFF1B1D24);
        clearButton.setTextColor(dark ? 0xFF7FB2E5 : 0xFF2B6CB0);
        closeButton.setTextColor(dark ? 0xFF7FB2E5 : 0xFF2B6CB0);
        updateBackground();
    }

    private void updateBackground() {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(dark ? 0xF716181D : 0xF7FAFBFC);
        drawable.setCornerRadii(new float[]{
                dp(22), dp(22), dp(22), dp(22), 0, 0, 0, 0
        });
        setBackground(drawable);
    }

    public void toggle(List<String> items) {
        if (getVisibility() == VISIBLE) {
            hide();
        } else {
            show(items);
        }
    }

    public void show(List<String> items) {
        rebuild(items);
        setVisibility(VISIBLE);
        bringToFront();
        setAlpha(0f);
        setTranslationY(dp(18));
        animate().alpha(1f).translationY(0f).setDuration(140).start();
    }

    public void hide() {
        if (getVisibility() != VISIBLE) {
            return;
        }
        animate().alpha(0f).translationY(dp(18)).setDuration(110)
                .withEndAction(() -> setVisibility(GONE)).start();
    }

    private void rebuild(List<String> items) {
        rows.removeAllViews();
        if (items.isEmpty()) {
            TextView empty = new TextView(service);
            empty.setText(R.string.clipboard_empty);
            empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(0, (int) dp(40), 0, (int) dp(40));
            empty.setTextColor(dark ? 0xFF8E939B : 0xFF8A9099);
            rows.addView(empty);
            return;
        }
        for (String item : items) {
            rows.addView(buildRow(item));
        }
    }

    private View buildRow(final String item) {
        TextView row = new TextView(service);
        row.setText(item.replace('\n', ' '));
        row.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        row.setTextColor(dark ? 0xFFE6E8EB : 0xFF22252B);
        row.setEllipsize(TextUtils.TruncateAt.END);
        row.setMaxLines(2);
        row.setPadding((int) dp(14), (int) dp(12), (int) dp(14), (int) dp(12));

        GradientDrawable background = new GradientDrawable();
        background.setCornerRadius(dp(12));
        background.setColor(dark ? 0x1FFFFFFF : 0x66FFFFFF);
        row.setBackground(background);

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = (int) dp(8);
        row.setLayoutParams(params);

        row.setOnClickListener(v -> {
            service.commitText(item);
            hide();
        });
        return row;
    }

    private float dp(float value) {
        return value * density;
    }
}
