package com.colna.glassime;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;

import java.util.ArrayList;
import java.util.List;

/** 本机剪贴板历史。跨设备同步是下一步，这里先把数据层留好接口。 */
public final class ClipboardStore {

    private static final int MAX_ITEMS = 30;
    private static final String KEY = "items";

    public interface Listener {
        void onClipboardChanged();
    }

    private final Context context;
    private final ClipboardManager clipboardManager;
    private final SharedPreferences prefs;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ArrayList<String> items = new ArrayList<>();
    private final ArrayList<Listener> listeners = new ArrayList<>();

    public ClipboardStore(Context context) {
        this.context = context.getApplicationContext();
        this.clipboardManager = (ClipboardManager)
                this.context.getSystemService(Context.CLIPBOARD_SERVICE);
        this.prefs = this.context.getSharedPreferences("glassime_clipboard", Context.MODE_PRIVATE);
        load();
        if (clipboardManager != null) {
            clipboardManager.addPrimaryClipChangedListener(this::onSystemClipboardChanged);
        }
    }

    public void addListener(Listener listener) {
        if (!listeners.contains(listener)) {
            listeners.add(listener);
        }
    }

    public void removeListener(Listener listener) {
        listeners.remove(listener);
    }

    private void onSystemClipboardChanged() {
        try {
            ClipData clip = clipboardManager.getPrimaryClip();
            if (clip == null || clip.getItemCount() == 0) {
                return;
            }
            CharSequence text = clip.getItemAt(0).coerceToText(context);
            if (text == null) {
                return;
            }
            String value = text.toString().trim();
            if (value.isEmpty() || value.length() > 20000) {
                return;
            }
            add(value);
        } catch (Throwable ignored) {
            // 某些输入框会抛 SecurityException，忽略
        }
    }

    public void add(String value) {
        items.remove(value);
        items.add(0, value);
        while (items.size() > MAX_ITEMS) {
            items.remove(items.size() - 1);
        }
        save();
        notifyListeners();
    }

    public List<String> items() {
        return new ArrayList<>(items);
    }

    public String latest() {
        return items.isEmpty() ? null : items.get(0);
    }

    public void clear() {
        items.clear();
        save();
        notifyListeners();
    }

    private void notifyListeners() {
        mainHandler.post(() -> {
            for (Listener listener : new ArrayList<>(listeners)) {
                listener.onClipboardChanged();
            }
        });
    }

    private void load() {
        try {
            String raw = prefs.getString(KEY, null);
            if (raw == null) {
                return;
            }
            JSONArray array = new JSONArray(raw);
            for (int i = 0; i < array.length() && i < MAX_ITEMS; i++) {
                String value = array.optString(i, null);
                if (value != null && !value.isEmpty()) {
                    items.add(value);
                }
            }
        } catch (Throwable ignored) {
            // 历史损坏就直接从空开始
        }
    }

    private void save() {
        JSONArray array = new JSONArray();
        for (String item : items) {
            array.put(item);
        }
        prefs.edit().putString(KEY, array.toString()).apply();
    }
}
