package com.example.christmasmr.p14ed8f63.scene

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.SoundPool
import com.example.christmasmr.p14ed8f63.R

/**
 * 轻量音频管理：SoundPool 播放铃铛 / 星光 / 拆包装等短音效，
 * MediaPlayer 循环播放轻柔圣诞背景音乐（在圣诞树挂满点亮后开始播放）。
 */
class AudioManager(private val context: Context) {

    private var pool: SoundPool? = null
    private var bellId = 0
    private var chimeId = 0
    private var popId = 0
    private var poolReady = false

    private var bgm: MediaPlayer? = null
    private var bgmStarted = false
    private var released = false

    init {
        try {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            val sp = SoundPool.Builder().setMaxStreams(5).setAudioAttributes(attrs).build()
            sp.setOnLoadCompleteListener { _, _, status ->
                if (status == 0) poolReady = true
            }
            bellId = sp.load(context, R.raw.bell, 1)
            chimeId = sp.load(context, R.raw.chime, 1)
            popId = sp.load(context, R.raw.pop, 1)
            pool = sp
        } catch (t: Throwable) {
            pool = null
        }
    }

    private fun play(id: Int, volume: Float, rate: Float = 1f) {
        if (released) return
        try {
            pool?.play(id, volume.coerceIn(0f, 1f), volume.coerceIn(0f, 1f), 1, 0, rate)
        } catch (_: Throwable) {
        }
    }

    fun playBell(volume: Float = 0.8f) = play(bellId, volume, 1f)

    fun playChime(volume: Float = 0.8f) = play(chimeId, volume, 1f)

    fun playPop(volume: Float = 0.7f) = play(popId, volume, 1f + (Math.random().toFloat() - 0.5f) * 0.08f)

    fun startMusic() {
        if (released || bgmStarted) return
        try {
            val player = MediaPlayer.create(context, R.raw.bgm_christmas) ?: return
            player.isLooping = true
            player.setVolume(0.30f, 0.30f)
            player.start()
            bgm = player
            bgmStarted = true
        } catch (_: Throwable) {
            bgmStarted = false
        }
    }

    fun stopMusic() {
        try {
            bgm?.stop()
        } catch (_: Throwable) {
        }
        try {
            bgm?.release()
        } catch (_: Throwable) {
        }
        bgm = null
        bgmStarted = false
    }

    fun release() {
        released = true
        stopMusic()
        try {
            pool?.release()
        } catch (_: Throwable) {
        }
        pool = null
    }
}
