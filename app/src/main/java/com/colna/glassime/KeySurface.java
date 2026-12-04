package com.colna.glassime;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/**
 * 键盘本体：自己画每一颗键，自己处理触摸。
 * 不用 KeyboardView 是因为它已经废弃，而且按键的音效震动钩子不够细。
 */
public final class KeySurface extends View {

    public interface Listener {
        void onText(String text);

        void onBackspace();

        void onEnter();

        void onHide();

        void onClipboard();

        void onSettings();

        /** strength: Haptics.LIGHT / MEDIUM */
        void onFeedback(int strength);
    }

    private static final long REPEAT_DELAY_MS = 380L;
    private static final long REPEAT_INTERVAL_MS = 55L;

    private final float density;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private final Paint keyPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pressedPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final List<Key> keys = new ArrayList<>();
    private final List<RectF> rects = new ArrayList<>();

    private Listener listener;
    private boolean symbolsMode;
    private int shiftState; // 0 关闭 / 1 单击大写 / 2 锁定大写
    private int pressed = -1;
    private boolean longPressConsumed;
    private boolean repeatActive;
    private long lastShiftTap;
    private boolean dark;

    private final Runnable repeater = new Runnable() {
        @Override
        public void run() {
            if (!repeatActive) {
                return;
            }
            longPressConsumed = true;
            if (listener != null) {
                listener.onBackspace();
                listener.onFeedback(Haptics.LIGHT);
            }
            handler.postDelayed(this, REPEAT_INTERVAL_MS);
        }
    };

    public KeySurface(Context context) {
        super(context);
        density = getResources().getDisplayMetrics().density;
        setClickable(true);
        setFocusable(false);
        labelPaint.setTextAlign(Paint.Align.CENTER);
        labelPaint.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeWidth(dp(1f));
        pressedPaint.setStyle(Paint.Style.FILL);
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    public void setDark(boolean dark) {
        this.dark = dark;
        invalidate();
    }

    private float dp(float value) {
        return value * density;
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        layoutKeys(w, h);
    }

    private void layoutKeys(int w, int h) {
        keys.clear();
        rects.clear();

        List<List<Key>> rows = KeyboardLayout.rows(symbolsMode, shiftState != 0);
        int rowCount = rows.size();

        float sidePad = dp(4f);
        float hGap = dp(3f);
        float vGap = dp(6f);
        float rowHeight = (h - vGap * (rowCount - 1)) / rowCount;

        float y = 0f;
        for (List<Key> row : rows) {
            float totalWeight = 0f;
            for (Key key : row) {
                totalWeight += key.weight;
            }
            float available = w - sidePad * 2 - hGap * (row.size() - 1);
            float x = sidePad;
            for (Key key : row) {
                float width = available * key.weight / totalWeight;
                rects.add(new RectF(x, y, x + width, y + rowHeight));
                keys.add(key);
                x += width + hGap;
            }
            y += rowHeight + vGap;
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        for (int i = 0; i < keys.size(); i++) {
            drawKey(canvas, i, keys.get(i), rects.get(i));
        }
    }

    private int keyFillColor(Key key, boolean isPressed) {
        if (isPressed) {
            return dark ? 0x33FFFFFF : 0x33000000;
        }
        switch (key.type) {
            case Key.T_ENTER:
                return dark ? 0xCC7FB2E5 : 0xFF2B6CB0;
            case Key.T_SHIFT:
                return shiftState != 0
                        ? (dark ? 0xCC7FB2E5 : 0xFF2B6CB0)
                        : (dark ? 0x1FFFFFFF : 0x8CFFFFFF);
            case Key.T_BACKSPACE:
            case Key.T_MODE:
            case Key.T_SETTINGS:
            case Key.T_CLIPBOARD:
            case Key.T_HIDE:
                return dark ? 0x1FFFFFFF : 0x59FFFFFF;
            default:
                return dark ? 0x14FFFFFF : 0x8CFFFFFF;
        }
    }

    private int keyTextColor(Key key) {
        if ((key.type == Key.T_ENTER) || (key.type == Key.T_SHIFT && shiftState != 0)) {
            return 0xFFFFFFFF;
        }
        return dark ? 0xFFF2F3F5 : 0xFF1B1D24;
    }

    private void drawKey(Canvas canvas, int index, Key key, RectF r) {
        float radius = dp(9f);
        keyPaint.setColor(keyFillColor(key, index == pressed));
        canvas.drawRoundRect(r, radius, radius, keyPaint);

        if (key.type != Key.T_ENTER && key.type != Key.T_SHIFT) {
            strokePaint.setColor(dark ? 0x1AFFFFFF : 0x40FFFFFF);
            canvas.drawRoundRect(r, radius, radius, strokePaint);
        }

        String label = key.label;
        labelPaint.setColor(keyTextColor(key));

        float textSize = Math.min(r.height() * 0.44f, r.width() * 0.56f);
        if (key.type == Key.T_SPACE) {
            textSize = Math.min(r.height() * 0.26f, r.width() * 0.2f);
            label = "space";
        }
        labelPaint.setTextSize(textSize);

        float measured = labelPaint.measureText(label);
        float maxWidth = r.width() * 0.84f;
        if (measured > maxWidth && maxWidth > 0) {
            labelPaint.setTextSize(textSize * maxWidth / measured);
        }

        float baseline = r.centerY() - (labelPaint.ascent() + labelPaint.descent()) / 2f;
        canvas.drawText(label, r.centerX(), baseline, labelPaint);

        // 锁定大写时在 Shift 下方点一个小圆点
        if (key.type == Key.T_SHIFT && shiftState == 2) {
            pressedPaint.setColor(dark ? 0xFF7FB2E5 : 0xFFFFFFFF);
            canvas.drawCircle(r.centerX(), r.bottom - dp(8f), dp(2.2f), pressedPaint);
        }
    }

    private int indexAt(float x, float y) {
        for (int i = 0; i < rects.size(); i++) {
            if (rects.get(i).contains(x, y)) {
                return i;
            }
        }
        return -1;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                int index = indexAt(event.getX(), event.getY());
                if (index < 0) {
                    return false;
                }
                pressed = index;
                longPressConsumed = false;
                invalidate();
                Key key = keys.get(index);
                emitFeedback(key);
                if (key.type == Key.T_BACKSPACE) {
                    repeatActive = true;
                    handler.postDelayed(repeater, REPEAT_DELAY_MS);
                }
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                if (pressed < 0) {
                    return true;
                }
                int index = indexAt(event.getX(), event.getY());
                if (index != pressed) {
                    cancelRepeat();
                    pressed = index;
                    invalidate();
                }
                return true;
            }
            case MotionEvent.ACTION_UP: {
                cancelRepeat();
                if (pressed >= 0) {
                    int index = pressed;
                    pressed = -1;
                    invalidate();
                    if (index < keys.size() && indexAt(event.getX(), event.getY()) == index) {
                        boolean skip = longPressConsumed && keys.get(index).type == Key.T_BACKSPACE;
                        if (!skip) {
                            dispatch(keys.get(index));
                        }
                    }
                }
                longPressConsumed = false;
                return true;
            }
            case MotionEvent.ACTION_CANCEL: {
                cancelRepeat();
                pressed = -1;
                longPressConsumed = false;
                invalidate();
                return true;
            }
            default:
                return super.onTouchEvent(event);
        }
    }

    private void cancelRepeat() {
        repeatActive = false;
        handler.removeCallbacks(repeater);
    }

    private void emitFeedback(Key key) {
        if (listener == null) {
            return;
        }
        int strength = (key.type == Key.T_BACKSPACE || key.type == Key.T_ENTER)
                ? Haptics.MEDIUM
                : Haptics.LIGHT;
        listener.onFeedback(strength);
    }

    private void dispatch(Key key) {
        if (listener == null) {
            return;
        }
        switch (key.type) {
            case Key.T_CHAR: {
                String text = key.value;
                if (shiftState != 0 && text.length() == 1 && Character.isLetter(text.charAt(0))) {
                    text = text.toUpperCase();
                }
                listener.onText(text);
                if (shiftState == 1) {
                    shiftState = 0;
                    rebuildLabels();
                }
                break;
            }
            case Key.T_SHIFT: {
                long now = System.currentTimeMillis();
                if (now - lastShiftTap < 320L && shiftState != 0) {
                    shiftState = 2;
                } else {
                    shiftState = shiftState == 0 ? 1 : 0;
                }
                lastShiftTap = now;
                rebuildLabels();
                break;
            }
            case Key.T_BACKSPACE:
                listener.onBackspace();
                break;
            case Key.T_ENTER:
                listener.onEnter();
                break;
            case Key.T_SPACE:
                listener.onText(" ");
                break;
            case Key.T_MODE: {
                symbolsMode = !symbolsMode;
                shiftState = 0;
                rebuildLabels();
                break;
            }
            case Key.T_CLIPBOARD:
                listener.onClipboard();
                break;
            case Key.T_SETTINGS:
                listener.onSettings();
                break;
            case Key.T_HIDE:
                listener.onHide();
                break;
            default:
                break;
        }
    }

    private void rebuildLabels() {
        layoutKeys(getWidth(), getHeight());
        invalidate();
    }
}
