package com.myfamily.app

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/** بيشغّل صوت إنذار عالي + اهتزاز لحد ما حد يوقفه (أو 90 ثانية). */
object AlertPlayer {
    private var player: MediaPlayer? = null
    private var oldVolume = -1
    private var lastStopAt = 0L
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var appCtx: Context

    private val autoStop = Runnable { stop(appCtx) }

    // اهتزاز بدورة قصيرة (800ms كل 1.3 ثانية) بدل الاهتزاز المتكرر الأصلي،
    // عشان يقف فعلاً بمجرد ما نوقف الدورة حتى لو cancel() ما اشتغلتش على الجهاز.
    private val vibLoop = object : Runnable {
        override fun run() {
            try {
                vibrator(appCtx).vibrate(VibrationEffect.createOneShot(800, VibrationEffect.DEFAULT_AMPLITUDE))
            } catch (_: Exception) {
            }
            handler.postDelayed(this, 1300)
        }
    }

    val isPlaying: Boolean get() = player != null

    @Suppress("DEPRECATION")
    private fun vibrator(c: Context): Vibrator =
        if (Build.VERSION.SDK_INT >= 31)
            (c.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
        else c.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator

    fun start(ctx: Context) {
        appCtx = ctx.applicationContext
        // لو لسه واقفينه من أقل من 4 ثواني، يبقى ده تكرار لنفس النداء
        if (System.currentTimeMillis() - lastStopAt < 4_000L) return
        stopInternal(appCtx)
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
        handler.post(vibLoop)
        handler.removeCallbacks(autoStop)
        handler.postDelayed(autoStop, 90_000L)
    }

    /** إيقاف من المستخدم أو من المؤقّت. */
    fun stop(ctx: Context) {
        lastStopAt = System.currentTimeMillis()
        stopInternal(ctx.applicationContext)
    }

    private fun stopInternal(ctx: Context) {
        handler.removeCallbacks(autoStop)
        if (this::appCtx.isInitialized) handler.removeCallbacks(vibLoop)
        try { player?.stop() } catch (_: Exception) {}
        try { player?.release() } catch (_: Exception) {}
        player = null
        try { vibrator(ctx).cancel() } catch (_: Exception) {}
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
