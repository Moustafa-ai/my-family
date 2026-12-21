package com.myfamily.app

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator

/** بيشغّل صوت إنذار عالي + اهتزاز لحد ما حد يوقفه (أو 90 ثانية). */
object AlertPlayer {
    private var player: MediaPlayer? = null
    private var oldVolume = -1
    private val handler = Handler(Looper.getMainLooper())
    private val autoStop = Runnable { stop(appCtx) }
    private lateinit var appCtx: Context

    val isPlaying: Boolean get() = player != null

    @Suppress("DEPRECATION")
    fun start(ctx: Context) {
        appCtx = ctx.applicationContext
        stop(appCtx)
        try {
            val am = appCtx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            try {
                oldVolume = am.getStreamVolume(AudioManager.STREAM_ALARM)
                am.setStreamVolume(AudioManager.STREAM_ALARM, am.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0)
            } catch (_: Exception) {
            }
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            val mp = MediaPlayer()
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            mp.setDataSource(appCtx, uri)
            mp.isLooping = true
            mp.prepare()
            mp.start()
            player = mp
        } catch (e: Exception) {
            android.util.Log.w("AlertPlayer", "sound failed", e)
        }
        try {
            val v = appCtx.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            v.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 800, 400, 800, 400), 0))
        } catch (_: Exception) {
        }
        handler.removeCallbacks(autoStop)
        handler.postDelayed(autoStop, 90_000L)
    }

    fun stop(ctx: Context) {
        handler.removeCallbacks(autoStop)
        try { player?.stop() } catch (_: Exception) {}
        try { player?.release() } catch (_: Exception) {}
        player = null
        try { (ctx.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator).cancel() } catch (_: Exception) {}
        if (oldVolume >= 0) {
            try {
                (ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager)
                    .setStreamVolume(AudioManager.STREAM_ALARM, oldVolume, 0)
            } catch (_: Exception) {
            }
            oldVolume = -1
        }
    }
}
