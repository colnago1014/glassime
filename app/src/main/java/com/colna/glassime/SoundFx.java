package com.colna.glassime;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.SoundPool;

/** 按键音。SoundPool 预加载，每次播放轻微变调，避免机械重复感。 */
public final class SoundFx {

    private static final int MAX_STREAMS = 6;

    private final SoundPool pool;
    private final AudioManager audioManager;
    private final int soundId;
    private boolean enabled = true;
    private boolean loaded = false;

    public SoundFx(Context context) {
        AudioAttributes attributes = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build();
        pool = new SoundPool.Builder()
                .setMaxStreams(MAX_STREAMS)
                .setAudioAttributes(attributes)
                .build();
        pool.setOnLoadCompleteListener((soundPool, sampleId, status) -> loaded = status == 0);
        soundId = pool.load(context.getApplicationContext(), R.raw.key_click, 1);
        audioManager = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
    }

    public void setEnabled(boolean value) {
        enabled = value;
    }

    public void play(float rate) {
        if (!enabled || !loaded) {
            return;
        }
        if (audioManager != null && audioManager.getStreamVolume(AudioManager.STREAM_SYSTEM) == 0) {
            return; // 系统触感音效关掉时别出声
        }
        try {
            pool.play(soundId, 0.55f, 0.55f, 1, 0, Math.max(0.7f, Math.min(1.3f, rate)));
        } catch (Throwable ignored) {
            // 音频服务偶尔会抽风，忽略
        }
    }
}
