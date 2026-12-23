package com.myfamily.app

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.VibrationEffect
import android.os.Vibrator
import com.myfamily.app.data.Prefs
import java.io.File

/** رنة المكالمة الواردة (أو تجربتها من الإعدادات). بتحترم وضع الصامت والهزاز. */
object Ringer {
    const val CUSTOM_FILE = "ringtone_custom"
    private var player: MediaPlayer? = null
    private var vibrator: Vibrator? = null

    fun start(ctx: Context) {
        stop()
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        if (am.ringerMode == AudioManager.RINGER_MODE_NORMAL) {
            // لو الرنة المختارة مش شغالة نرجع لرنة الموبايل
            if (!play(ctx, chosen(ctx))) play(ctx, systemDefault())
        }
        if (am.ringerMode != AudioManager.RINGER_MODE_SILENT) {
            try {
                @Suppress("DEPRECATION")
                val v = ctx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                v?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 700, 500), 0))
                vibrator = v
            } catch (_: Exception) {
            }
        }
    }

    private fun systemDefault(): Uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)

    private fun chosen(ctx: Context): Uri = when (val v = Prefs.ringtone(ctx)) {
        "" -> systemDefault()
        "file" -> Uri.fromFile(File(ctx.filesDir, CUSTOM_FILE))
        else -> Uri.parse(v)
    }

    private fun play(ctx: Context, uri: Uri): Boolean {
        val mp = MediaPlayer()
        return try {
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            mp.setDataSource(ctx.applicationContext, uri)
            mp.isLooping = true
            mp.prepare()
            mp.start()
            player = mp
            true
        } catch (e: Exception) {
            mp.release()
            false
        }
    }

    fun stop() {
        try { player?.stop() } catch (_: Exception) {}
        try { player?.release() } catch (_: Exception) {}
        player = null
        try { vibrator?.cancel() } catch (_: Exception) {}
        vibrator = null
    }
}
