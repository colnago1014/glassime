package com.colna.glassime;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/** 输入法的那块玻璃：背景、剪贴板条、键盘、历史面板都在这。 */
public final class ImeView extends ViewGroup implements ClipboardStore.Listener {

    private static final int CLIP_BAR_HEIGHT_DP = 44;
    private static final int KEYBOARD_HEIGHT_DP = 4 * 56 + 12;

    private final GlassImeService service;
    private final KeySurface surface;
    private final TextView clipPill;
    private final TextView gear;
    private final ClipboardPanel panel;

    private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint handlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path bgPath = new Path();
    private final RectF bgRect = new RectF();
    private final float density;

    private boolean dark;

    public ImeView(GlassImeService service) {
        super(service);
        this.service = service;
        this.density = getResources().getDisplayMetrics().density;
        setWillNotDraw(false);
        setClipToPadding(false);

        surface = new KeySurface(service);
        surface.setListener(new KeySurface.Listener() {
            @Override
            public void onText(String text) {
                ImeView.this.service.commitText(text);
            }

            @Override
            public void onBackspace() {
                ImeView.this.service.backspace();
            }

            @Override
            public void onEnter() {
                ImeView.this.service.enter();
            }

            @Override
            public void onHide() {
                ImeView.this.service.requestHideSelf(0);
            }

            @Override
            public void onClipboard() {
                panel.toggle(ImeView.this.service.clips().items());
            }

            @Override
            public void onSettings() {
                ImeView.this.service.openSettings();
            }

            @Override
            public void onFeedback(int strength) {
                ImeView.this.service.feedback(strength);
            }
        });

        clipPill = new TextView(service);
        clipPill.setSingleLine(true);
        clipPill.setEllipsize(TextUtils.TruncateAt.END);
        clipPill.setGravity(Gravity.CENTER_VERTICAL);
        clipPill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        clipPill.setPadding((int) dp(12), 0, (int) dp(12), 0);

        gear = new TextView(service);
        gear.setText("⚙");
        gear.setGravity(Gravity.CENTER);
        gear.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f);
        gear.setClickable(true);
        gear.setOnClickListener(v -> service.openSettings());

        panel = new ClipboardPanel(service);

        addView(surface);
        addView(clipPill);
        addView(gear);
        addView(panel);
    }

    public void onShow() {
        dark = service.prefs().darkGlass();
        edgePaint.setStrokeWidth(dp(1f));
        surface.setDark(dark);
        applyColors();
        service.clips().addListener(this);
        refreshClipPill();
    }

    public void onHide() {
        service.clips().removeListener(this);
        panel.hide();
    }

    private void applyColors() {
        int textColor = dark ? 0xFFC9CDD4 : 0xFF4A4F57;
        clipPill.setTextColor(textColor);
        gear.setTextColor(textColor);
        clipPill.setBackground(makePillBackground(dark ? 0x1AFFFFFF : 0x59FFFFFF));
        panel.setDark(dark);
        invalidate();
    }

    private android.graphics.drawable.GradientDrawable makePillBackground(int color) {
        android.graphics.drawable.GradientDrawable drawable =
                new android.graphics.drawable.GradientDrawable();
        drawable.setShape(android.graphics.drawable.GradientDrawable.RECTANGLE);
        drawable.setCornerRadius(dp(15));
        drawable.setColor(color);
        return drawable;
    }

    public void refreshClipPill() {
        String latest = service.clips().latest();
        if (latest == null || latest.isEmpty()) {
            clipPill.setText(R.string.clipboard_empty);
        } else {
            clipPill.setText(latest.replace('\n', ' '));
        }
        clipPill.setOnClickListener(v -> service.pasteLatestClip());
        clipPill.setOnLongClickListener(v -> {
            panel.show(service.clips().items());
            return true;
        });
    }

    @Override
    public void onClipboardChanged() {
        refreshClipPill();
    }

    private float dp(float value) {
        return value * density;
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = MeasureSpec.getSize(widthMeasureSpec);
        int height = (int) dp(CLIP_BAR_HEIGHT_DP + KEYBOARD_HEIGHT_DP);
        setMeasuredDimension(width, height);

        int exactlyW = MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY);
        int exactlyH = MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY);
        surface.measure(exactlyW, exactlyH);
        clipPill.measure(
                MeasureSpec.makeMeasureSpec(width - (int) dp(48), MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec((int) dp(30), MeasureSpec.EXACTLY));
        gear.measure(
                MeasureSpec.makeMeasureSpec((int) dp(44), MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec((int) dp(40), MeasureSpec.EXACTLY));
        panel.measure(exactlyW, exactlyH);
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int width = r - l;
        int height = b - t;
        int barH = (int) dp(CLIP_BAR_HEIGHT_DP);
        int bottomGap = (int) dp(4);

        clipPill.layout((int) dp(6), (int) dp(7), width - (int) dp(50), (int) dp(37));
        gear.layout(width - (int) dp(48), (int) dp(4), width - (int) dp(4), (int) dp(40));

        surface.layout(0, barH, width, height - bottomGap);
        panel.layout(0, 0, width, height);
    }

    @Override
    protected LayoutParams generateDefaultLayoutParams() {
        return new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT);
    }

    @Override
    public LayoutParams generateLayoutParams(android.util.AttributeSet attrs) {
        return new LayoutParams(getContext(), attrs);
    }

    @Override
    protected LayoutParams generateLayoutParams(LayoutParams p) {
        return p;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        float radius = dp(26);

        bgPath.reset();
        bgRect.set(0, 0, w, h + radius);
        bgPath.addRoundRect(bgRect, new float[]{
                radius, radius, radius, radius, 0f, 0f, 0f, 0f
        }, Path.Direction.CW);

        if (dark) {
            bgPaint.setShader(new LinearGradient(0, 0, 0, h,
                    0xF216181D, 0xE616181D, Shader.TileMode.CLAMP));
        } else {
            bgPaint.setShader(new LinearGradient(0, 0, 0, h,
                    0xF2FFFFFF, 0xDDF5F7FA, Shader.TileMode.CLAMP));
        }
        canvas.drawPath(bgPath, bgPaint);

        // 顶部一条高光，玻璃的边
        edgePaint.setColor(dark ? 0x24FFFFFF : 0x88FFFFFF);
        edgePaint.setStyle(Paint.Style.STROKE);
        canvas.drawPath(bgPath, edgePaint);

        // 顶上那根小横条，暗示可以拖动
        handlePaint.setColor(dark ? 0x33FFFFFF : 0x26000000);
        canvas.drawRoundRect(new RectF(w / 2f - dp(18), dp(5), w / 2f + dp(18), dp(9)),
                dp(2), dp(2), handlePaint);

        super.onDraw(canvas);
    }
}
