package com.colna.glassime

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.SoundPool

/** 按键音。SoundPool 预加载，每次播放轻微变调，避免机械重复感。 */
class SoundFx(context: Context) {

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    private val pool: SoundPool = SoundPool.Builder()
        .setMaxStreams(6)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        )
        .build()

    private val soundId: Int
    private var loaded = false

    var enabled = true

    init {
        pool.setOnLoadCompleteListener { _, _, status -> loaded = status == 0 }
        soundId = pool.load(context.applicationContext, R.raw.key_click, 1)
    }

    fun play(rate: Float) {
        if (!enabled || !loaded) return
        if (audioManager?.getStreamVolume(AudioManager.STREAM_SYSTEM) == 0) {
            return // 系统触感音效关掉时别出声
        }
        try {
            pool.play(soundId, 0.55f, 0.55f, 1, 0, rate.coerceIn(0.7f, 1.3f))
        } catch (_: Throwable) {
            // 音频服务偶尔会抽风，忽略
        }
    }
}
