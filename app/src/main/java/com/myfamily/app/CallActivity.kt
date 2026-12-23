package com.myfamily.app

import android.Manifest
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.myfamily.app.ui.MyFamilyTheme
import kotlinx.coroutines.delay

class CallActivity : ComponentActivity() {
    private var ringtone: Ringtone? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        enableEdgeToEdge()

        setContent {
            MyFamilyTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    CallScreen(onFinish = { finish() })
                }
            }
        }
    }

    override fun onDestroy() {
        stopRing()
        if (CallManager.state.value is CallUiState.Ringing) CallManager.decline()
        super.onDestroy()
    }

    fun startRing() {
        if (ringtone?.isPlaying == true) return
        try {
            val uri = RingtoneManager.getActualDefaultRingtoneUri(this, RingtoneManager.TYPE_RINGTONE)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            val r = RingtoneManager.getRingtone(this, uri)
            ringtone = r
            r.audioAttributes = android.media.AudioAttributes.Builder()
                .setUsage(android.media.AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            r.play()
            (getSystemService(AUDIO_SERVICE) as AudioManager).let {
                try { (getSystemService(android.content.Context.VIBRATOR_SERVICE) as? android.os.Vibrator)
                    ?.vibrate(android.os.VibrationEffect.createWaveform(longArrayOf(0, 700, 500), 0)) } catch (_: Exception) {}
            }
        } catch (_: Exception) {
        }
    }

    fun stopRing() {
        try { ringtone?.stop() } catch (_: Exception) {}
        ringtone = null
        try { (getSystemService(android.content.Context.VIBRATOR_SERVICE) as? android.os.Vibrator)?.cancel() } catch (_: Exception) {}
    }
}

@Composable
private fun CallScreen(onFinish: () -> Unit) {
    val ctx = LocalContext.current
    val activity = ctx as CallActivity
    val state by CallManager.state.collectAsState()

    LaunchedEffect(state) {
        when (val s = state) {
            is CallUiState.Ringing -> if (s.incoming) activity.startRing() else activity.stopRing()
            else -> activity.stopRing()
        }
        if (state is CallUiState.Idle) onFinish()
    }

    when (val s = state) {
        CallUiState.Idle -> {}
        is CallUiState.Ringing -> RingingScreen(s)
        is CallUiState.Connecting -> ConnectingScreen(s.peerName, s.peerEmoji)
        is CallUiState.InCall -> InCallScreen(s)
        is CallUiState.Ended -> EndedScreen(s.reason)
    }
}

@Composable
private fun CallBg(brush: Brush, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().background(brush).statusBarsPadding().navigationBarsPadding().padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        content = content,
    )
}

@Composable
private fun PeerHeader(name: String, emoji: String, subtitle: String) {
    Text(emoji, fontSize = 90.sp)
    Spacer(Modifier.height(16.dp))
    Text(name, color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold)
    Spacer(Modifier.height(6.dp))
    Text(subtitle, color = Color.White.copy(alpha = 0.85f), fontSize = 16.sp)
}

@Composable
private fun RingingScreen(s: CallUiState.Ringing) {
    val ctx = LocalContext.current
    // لو إذن الميكروفون لسه متمنحش، بنطلبه بدل ما نرفض المكالمة
    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) CallManager.accept(ctx) else CallManager.decline()
    }
    CallBg(Brush.verticalGradient(listOf(Color(0xFF6C4DFF), Color(0xFFFF5C93)))) {
        PeerHeader(s.peerName, s.peerEmoji, if (s.incoming) "📞 مكالمة واردة" else "⏳ بنجهز المكالمة…")
        Spacer(Modifier.height(48.dp))
        if (s.incoming) {
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                CallFab("❌", Color(0xFFFF4757)) { CallManager.decline() }
                CallFab("✅", Color(0xFF2ED573)) {
                    val ok = ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                    if (ok) CallManager.accept(ctx) else micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            }
        }
    }
}

@Composable
private fun ConnectingScreen(name: String, emoji: String) {
    CallBg(Brush.verticalGradient(listOf(Color(0xFF6C4DFF), Color(0xFF3DB8FF)))) {
        PeerHeader(name, emoji, "⏳ جاري الاتصال…")
        Spacer(Modifier.height(48.dp))
        CallFab("❌", Color(0xFFFF4757)) { CallManager.hangup() }
    }
}

@Composable
private fun InCallScreen(s: CallUiState.InCall) {
    val ctx = LocalContext.current
    var muted by remember { mutableStateOf(CallManager.isMuted) }
    var speaker by remember { mutableStateOf(CallManager.isSpeakerOn) }
    var elapsed by remember { mutableLongStateOf(0L) }

    LaunchedEffect(s.startedAt) {
        while (true) {
            elapsed = (System.currentTimeMillis() - s.startedAt) / 1000
            delay(1000)
        }
    }

    CallBg(Brush.verticalGradient(listOf(Color(0xFF1DD3B0), Color(0xFF3DB8FF)))) {
        PeerHeader(s.peerName, s.peerEmoji, "🟢 متصل · %d:%02d".format(elapsed / 60, elapsed % 60))
        Spacer(Modifier.height(40.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            CallFab(if (muted) "🔇" else "🎙️", Color.White.copy(alpha = 0.25f)) { muted = CallManager.toggleMute() }
            CallFab(if (speaker) "🔊" else "📱", Color.White.copy(alpha = 0.25f)) { speaker = CallManager.toggleSpeaker(ctx) }
        }
        Spacer(Modifier.height(32.dp))
        CallFab("📵", Color(0xFFFF4757)) { CallManager.hangup() }
    }
}

@Composable
private fun EndedScreen(reason: String) {
    CallBg(Brush.verticalGradient(listOf(Color(0xFF8A84A8), Color(0xFF241B4B)))) {
        Text("📴", fontSize = 70.sp)
        Spacer(Modifier.height(16.dp))
        Text(reason, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun CallFab(emoji: String, color: Color, onClick: () -> Unit) {
    Box(
        Modifier.size(72.dp).background(color, shape = androidx.compose.foundation.shape.CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(emoji, fontSize = 30.sp) }
}
