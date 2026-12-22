package com.myfamily.app

import android.content.Context
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.util.Base64
import java.io.File

/** تسجيل رسالة صوتية قصيرة (AMR_NB، صغيرة الحجم) وتشغيلها. */
class VoiceRecorder(private val ctx: Context) {
    private var recorder: MediaRecorder? = null
    private var file: File? = null
    var isRecording: Boolean = false; private set

    @Suppress("DEPRECATION")
    fun start(onMaxReached: () -> Unit): Boolean {
        stop()
        val f = File(ctx.cacheDir, "voice_${System.currentTimeMillis()}.3gp")
        return try {
            val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(ctx) else MediaRecorder()
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.THREE_GPP)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AMR_NB)
            r.setMaxDuration(55_000)
            r.setOutputFile(f.absolutePath)
            r.setOnInfoListener { _, what, _ ->
                if (what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED) onMaxReached()
            }
            r.prepare()
            r.start()
            recorder = r
            file = f
            isRecording = true
            true
        } catch (e: Exception) {
            android.util.Log.w("VoiceRecorder", "start failed", e)
            isRecording = false
            false
        }
    }

    /** بيرجع الملف ومدته بالثواني، أو null لو مفيش تسجيل شغال. */
    fun stop(): Pair<File, Int>? {
        val r = recorder ?: return null
        val f = file
        recorder = null
        file = null
        isRecording = false
        return try {
            r.stop()
            r.release()
            if (f != null && f.length() > 0) {
                val dur = ((getDurationMs(f) ?: 0L) / 1000L).toInt().coerceAtLeast(1)
                f to dur
            } else null
        } catch (e: Exception) {
            try { r.release() } catch (_: Exception) {}
            null
        }
    }

    fun cancel() {
        try { recorder?.stop() } catch (_: Exception) {}
        try { recorder?.release() } catch (_: Exception) {}
        recorder = null
        file?.delete()
        file = null
        isRecording = false
    }

    private fun getDurationMs(f: File): Long? = try {
        android.media.MediaMetadataRetriever().use { mmr ->
            mmr.setDataSource(f.absolutePath)
            mmr.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
        }
    } catch (e: Exception) {
        null
    }
}

fun fileToBase64(f: File): String = Base64.encodeToString(f.readBytes(), Base64.NO_WRAP)

/** بيشغّل صوت من base64 بكتابته في ملف مؤقت أولاً. */
object VoicePlayer {
    private var player: MediaPlayer? = null
    private var onDoneCb: (() -> Unit)? = null

    val isPlaying: Boolean get() = player?.isPlaying == true

    fun play(ctx: Context, b64: String, onDone: () -> Unit) {
        stop()
        try {
            val bytes = Base64.decode(b64, Base64.NO_WRAP)
            val f = File(ctx.cacheDir, "voice_play_${System.currentTimeMillis()}.3gp")
            f.writeBytes(bytes)
            val mp = MediaPlayer()
            mp.setDataSource(f.absolutePath)
            mp.setOnCompletionListener { stop(); onDone() }
            mp.prepare()
            mp.start()
            player = mp
            onDoneCb = onDone
        } catch (e: Exception) {
            android.util.Log.w("VoicePlayer", "play failed", e)
            onDone()
        }
    }

    fun stop() {
        try { player?.stop() } catch (_: Exception) {}
        try { player?.release() } catch (_: Exception) {}
        player = null
        onDoneCb = null
    }
}
