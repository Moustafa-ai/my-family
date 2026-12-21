package com.myfamily.app

import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalLayoutDirection
import com.myfamily.app.data.FamilyEvent
import com.myfamily.app.data.FamilyRepo
import com.myfamily.app.data.Prefs
import com.myfamily.app.ui.MyFamilyTheme

class AlertActivity : ComponentActivity() {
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

        val from = intent.getStringExtra("from") ?: ""
        val name = intent.getStringExtra("name") ?: "حد من العيلة"
        val type = intent.getStringExtra("type") ?: "call"
        val lat = intent.getDoubleExtra("lat", Double.NaN)
        val lng = intent.getDoubleExtra("lng", Double.NaN)

        setContent {
            MyFamilyTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    AlertScreen(
                        name = name,
                        sos = type == "sos",
                        hasLoc = !lat.isNaN() && !lng.isNaN(),
                        onMap = { openMapPoint(this, lat, lng, name) },
                        onDismiss = { ack(from) },
                    )
                }
            }
        }
    }

    override fun onDestroy() {
        if (isFinishing) {
            AlertPlayer.stop(this)
            Notifier.cancelAlert(this)
        }
        super.onDestroy()
    }

    private fun ack(to: String) {
        AlertPlayer.stop(this)
        Notifier.cancelAlert(this)
        val me = Prefs.memberId(this)
        if (to.isNotEmpty() && me.isNotEmpty() && FamilyRepo.signedIn) {
            FamilyRepo.send(
                FamilyEvent(
                    type = "msg", from = me, fromName = Prefs.name(this), to = to,
                    text = "👍 سمعتك! أنا جاي", ts = System.currentTimeMillis()
                )
            )
        }
        finish()
    }
}

@Composable
private fun AlertScreen(name: String, sos: Boolean, hasLoc: Boolean, onMap: () -> Unit, onDismiss: () -> Unit) {
    val pulse = rememberInfiniteTransition(label = "pulse")
    val s by pulse.animateFloat(
        initialValue = 0.85f, targetValue = 1.15f,
        animationSpec = infiniteRepeatable(tween(600), RepeatMode.Reverse), label = "s"
    )
    val brush = if (sos) Brush.verticalGradient(listOf(Color(0xFFB71C1C), Color(0xFFFF4757)))
    else Brush.verticalGradient(listOf(Color(0xFFFF5C93), Color(0xFFFF9F43)))

    Column(
        Modifier.fillMaxSize().background(brush).statusBarsPadding().navigationBarsPadding().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(if (sos) "🆘" else "📣", fontSize = 120.sp, modifier = Modifier.scale(s))
        Spacer(Modifier.height(24.dp))
        Text(
            if (sos) "$name محتاج مساعدة!" else "$name بينادي عليك!",
            color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(40.dp))
        if (sos && hasLoc) {
            Box(
                Modifier.fillMaxWidth().height(64.dp).background(Color.White.copy(alpha = 0.25f), RoundedCornerShape(24.dp))
                    .clickable(onClick = onMap),
                contentAlignment = Alignment.Center,
            ) { Text("🗺️ افتح مكانه", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold) }
            Spacer(Modifier.height(16.dp))
        }
        Box(
            Modifier.fillMaxWidth().height(88.dp).background(Color.White, RoundedCornerShape(32.dp)).clickable(onClick = onDismiss),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                if (sos) "✅ تمام، شفت" else "👍 سمعتك!",
                color = Color(0xFF241B4B), fontSize = 28.sp, fontWeight = FontWeight.ExtraBold
            )
        }
    }
}
