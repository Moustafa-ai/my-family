package com.myfamily.app.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.myfamily.app.CallActivity
import com.myfamily.app.CallManager
import com.myfamily.app.CallUiState
import com.myfamily.app.data.Member
import com.myfamily.app.toast

/** بيرجع دالة بتبدأ مكالمة صوتية مع فرد (وبتطلب إذن الميكروفون لو لسه). */
@Composable
fun rememberStartCall(me: Member, members: List<Member>): (String) -> Unit {
    val ctx = LocalContext.current
    var target by rememberSaveable { mutableStateOf("") }

    fun place(toId: String) {
        if (CallManager.state.value != CallUiState.Idle) {
            toast(ctx, "في مكالمة شغالة بالفعل")
            return
        }
        val peer = members.firstOrNull { it.id == toId }
        CallManager.startOutgoing(ctx, me.id, toId, peer?.name ?: "", peer?.emoji ?: "🙂")
        ctx.startActivity(Intent(ctx, CallActivity::class.java))
    }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) place(target) else toast(ctx, "محتاجين إذن الميكروفون عشان تعمل مكالمة")
    }

    return { toId ->
        target = toId
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) place(toId)
        else launcher.launch(Manifest.permission.RECORD_AUDIO)
    }
}
