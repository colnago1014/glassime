package com.colna.glassime

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.SoundPool
import android.util.Log

/**
 * 按键音。两个 SoundPool：
 * - 首选系统触感音通道（标准做法）
 * - 如果系统铃声被静音了，就退回媒体音量通道，免得用户觉得键盘没声音
 */
class SoundFx(context: Context) {

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    private val sonificationUsage = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

    private val mediaUsage = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

    private val soundPool: SoundPool = SoundPool.Builder()
        .setMaxStreams(6)
        .setAudioAttributes(sonificationUsage)
        .build()

    private val fallbackPool: SoundPool = SoundPool.Builder()
        .setMaxStreams(6)
        .setAudioAttributes(mediaUsage)
        .build()

    @Volatile
    private var primaryId = 0

    @Volatile
    private var fallbackId = 0

    var enabled = true

    init {
        primaryId = soundPool.load(context.applicationContext, R.raw.key_click, 1)
        fallbackId = fallbackPool.load(context.applicationContext, R.raw.key_click, 1)
        soundPool.setOnLoadCompleteListener { _, _, status ->
            Log.d("GlassIME", "sound pool loaded=$status")
        }
    }

    fun play(rate: Float) {
        if (!enabled) return
        val systemVolume = audioManager?.getStreamVolume(AudioManager.STREAM_SYSTEM) ?: 1
        val pitch = rate.coerceIn(0.7f, 1.3f)
        try {
            if (systemVolume > 0 && primaryId != 0) {
                Log.d("GlassIME", "play primary rate=$pitch")
                soundPool.play(primaryId, 0.55f, 0.55f, 1, 0, pitch)
            } else if (fallbackId != 0) {
                Log.d("GlassIME", "play fallback rate=$pitch")
                fallbackPool.play(fallbackId, 0.45f, 0.45f, 1, 0, pitch)
            }
        } catch (_: Throwable) {
            // 音频服务偶尔会抽风，忽略
        }
    }
}
