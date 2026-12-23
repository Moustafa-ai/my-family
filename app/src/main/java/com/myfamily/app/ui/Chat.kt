package com.myfamily.app.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.myfamily.app.AppViewModel
import com.myfamily.app.UiState
import com.myfamily.app.VoicePlayer
import com.myfamily.app.VoiceRecorder
import com.myfamily.app.data.FamilyEvent
import com.myfamily.app.data.Member
import com.myfamily.app.data.thread
import com.myfamily.app.data.threadId
import com.myfamily.app.fileToBase64
import com.myfamily.app.openAddress
import com.myfamily.app.openMapPoint
import com.myfamily.app.openUrl
import com.myfamily.app.toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val URL_RE = Regex("https?://\\S+")

@Composable
fun ChatScreen(vm: AppViewModel, me: Member, to: String) {
    val events by vm.events.collectAsState()
    val members by vm.members.collectAsState()
    val ctx = LocalContext.current
    val thread = if (to == "all") "all" else threadId(me.id, to)
    val msgs = remember(events, thread) {
        events.filter { (it.type == "msg" || it.type == "call") && it.thread() == thread }
    }
    val byId = remember(members) { members.associateBy { it.id } }
    val listState = rememberLazyListState()
    var text by remember { mutableStateOf("") }
    var deleteFor by remember { mutableStateOf<FamilyEvent?>(null) }

    val recorder = remember { VoiceRecorder(ctx) }
    var recording by remember { mutableStateOf(false) }
    var recStartedAt by remember { mutableLongStateOf(0L) }

    fun finishRecording() {
        val res = recorder.stop()
        recording = false
        if (res != null) {
            val (file, dur) = res
            vm.sendVoice(to, fileToBase64(file), dur)
            file.delete()
        }
    }

    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) { recording = recorder.start { finishRecording() }; recStartedAt = System.currentTimeMillis() }
        else toast(ctx, "محتاجين إذن الميكروفون عشان ترسل رسالة صوتية")
    }
    val callMicLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            val peer = byId[to]
            com.myfamily.app.CallManager.startOutgoing(ctx, me.id, to, peer?.name ?: "", peer?.emoji ?: "🙂")
            ctx.startActivity(android.content.Intent(ctx, com.myfamily.app.CallActivity::class.java))
        } else toast(ctx, "محتاجين إذن الميكروفون عشان تعمل مكالمة")
    }

    DisposableEffect(to) {
        UiState.openThread = to
        onDispose {
            if (UiState.openThread == to) UiState.openThread = null
            if (recorder.isRecording) recorder.cancel()
            VoicePlayer.stop()
        }
    }
    LaunchedEffect(msgs.size, to) {
        if (msgs.isNotEmpty()) listState.scrollToItem(msgs.lastIndex)
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LazyRow(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item { SelChip("👨‍👩‍👧‍👦 العيلة", to == "all") { vm.screen.value = com.myfamily.app.Screen.Chat("all") } }
                items(members.filter { it.id != me.id }, key = { it.id }) { m ->
                    SelChip("${m.emoji} ${m.name}", to == m.id) { vm.screen.value = com.myfamily.app.Screen.Chat(m.id) }
                }
            }
            if (to != "all") {
                // ملحوظة: مش بنعمل collectAsState هنا عشان فتح شاشة الشات لوحدها
                // ميجبرش التطبيق يحمّل كلاسات الـ WebRTC؛ بنتأكد من حالة المكالمة
                // وقت الضغط على الزرار بس
                val peer = byId[to]
                RoundAction(
                    "📞", Teal.copy(alpha = 0.25f),
                    {
                        if (com.myfamily.app.CallManager.state.value != com.myfamily.app.CallUiState.Idle) {
                            toast(ctx, "في مكالمة شغالة بالفعل")
                        } else {
                            val ok = ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                            if (ok) {
                                com.myfamily.app.CallManager.startOutgoing(ctx, me.id, to, peer?.name ?: "", peer?.emoji ?: "🙂")
                                ctx.startActivity(android.content.Intent(ctx, com.myfamily.app.CallActivity::class.java))
                            } else {
                                callMicLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        }
                    },
                    44.dp,
                )
                Spacer(Modifier.width(12.dp))
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (msgs.isEmpty()) {
                item {
                    Text(
                        "ابدأ الكلام 👋", color = Soft, fontSize = 16.sp,
                        modifier = Modifier.fillMaxWidth().padding(32.dp),
                    )
                }
            }
            items(msgs, key = { it.id }) { ev ->
                Bubble(
                    ev, mine = ev.from == me.id, showName = to == "all", sender = byId[ev.from],
                    onDelete = { deleteFor = ev },
                )
            }
        }

        if (recording) {
            Row(
                Modifier.fillMaxWidth().background(Color(0xFFFFE3E6)).padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("🔴 بيسجّل…", color = Red, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp, modifier = Modifier.weight(1f))
                TextButton(onClick = { recorder.cancel(); recording = false }) { Text("إلغاء", color = Soft) }
                FilledIconButton(
                    onClick = { finishRecording() },
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = Violet),
                ) { Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "ابعت") }
            }
        } else {
            Row(
                Modifier.fillMaxWidth().background(Color.White).navigationBarsPadding().padding(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                RoundAction("📍", Teal.copy(alpha = 0.25f), { vm.sendMsg("📍 ده مكاني", to, withLoc = true) }, 42.dp)
                RoundAction("🏠", Orange.copy(alpha = 0.25f), { if (!text.startsWith("🏠 ")) text = "🏠 $text" }, 42.dp)
                OutlinedTextField(
                    value = text, onValueChange = { text = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("اكتب رسالة…") },
                    shape = RoundedCornerShape(24.dp),
                    maxLines = 4,
                )
                if (text.isBlank()) {
                    RoundAction("🎤", Pink.copy(alpha = 0.22f), {
                        val ok = ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                        if (ok) { recording = recorder.start { finishRecording() }; recStartedAt = System.currentTimeMillis() }
                        else micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }, 44.dp)
                } else {
                    FilledIconButton(
                        onClick = { vm.sendMsg(text, to); text = "" },
                        enabled = text.isNotBlank(),
                        colors = IconButtonDefaults.filledIconButtonColors(containerColor = Violet),
                    ) { Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "إرسال") }
                }
            }
        }
    }

    deleteFor?.let { ev ->
        AlertDialog(
            onDismissRequest = { deleteFor = null },
            title = { Text("تمسح الرسالة؟") },
            text = { Text("هتفضل علامة \"الرسالة اتمسحت\" يشوفها الكل، زي واتساب بالظبط.") },
            confirmButton = { TextButton(onClick = { vm.deleteMessage(ev.id); deleteFor = null }) { Text("امسح", color = Red) } },
            dismissButton = { TextButton(onClick = { deleteFor = null }) { Text("إلغاء") } },
        )
    }
}

@Composable
private fun Bubble(ev: FamilyEvent, mine: Boolean, showName: Boolean, sender: Member?, onDelete: () -> Unit) {
    val ctx = LocalContext.current
    val fmt = remember { SimpleDateFormat("h:mm a", Locale("ar", "EG")) }
    val bg = if (mine) Violet else Color.White
    val fg = if (mine) Color.White else Ink
    val url = if (ev.voice == null) URL_RE.find(ev.text)?.value else null
    val isAddress = ev.voice == null && ev.text.startsWith("🏠 ")

    Box(Modifier.fillMaxWidth(), contentAlignment = if (mine) Alignment.CenterStart else Alignment.CenterEnd) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = bg,
            shadowElevation = 2.dp,
            modifier = Modifier.widthIn(max = 300.dp),
        ) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (!mine && showName) {
                    Text(
                        "${sender?.emoji ?: "🙂"} ${ev.fromName}",
                        color = sender?.composeColor() ?: Violet, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp,
                    )
                }
                if (ev.voice != null) {
                    VoiceBubble(ev.voice, ev.durationSec, fg)
                } else {
                    Text(ev.text, color = fg, fontSize = 17.sp)
                }
                if (ev.lat != null && ev.lng != null) {
                    LinkPill("🗺️ افتح الموقع", mine) { openMapPoint(ctx, ev.lat, ev.lng, ev.fromName) }
                }
                if (url != null) LinkPill("🔗 افتح اللينك", mine) { openUrl(ctx, url) }
                if (isAddress) LinkPill("🧭 افتح العنوان في الخرائط", mine) { openAddress(ctx, ev.text.removePrefix("🏠 ")) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(fmt.format(Date(ev.ts)), color = fg.copy(alpha = 0.65f), fontSize = 11.sp, modifier = Modifier.weight(1f))
                    if (mine && !ev.deleted && ev.type == "msg") {
                        Text(
                            "🗑️", fontSize = 13.sp,
                            modifier = Modifier.clickable(onClick = onDelete).padding(start = 8.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VoiceBubble(b64: String, durationSec: Int, fg: Color) {
    var playing by remember(b64) { mutableStateOf(false) }
    val ctx = LocalContext.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(
            Modifier.size(34.dp).background(fg.copy(alpha = 0.18f), shape = androidx.compose.foundation.shape.CircleShape)
                .clickable {
                    if (playing) { VoicePlayer.stop(); playing = false }
                    else { playing = true; VoicePlayer.play(ctx, b64) { playing = false } }
                },
            contentAlignment = Alignment.Center,
        ) { Text(if (playing) "⏸️" else "▶️", fontSize = 15.sp) }
        Text("🎤 رسالة صوتية  ·  ${formatDur(durationSec)}", color = fg, fontSize = 15.sp, fontWeight = FontWeight.Bold)
    }
}

private fun formatDur(sec: Int): String = "%d:%02d".format(sec / 60, sec % 60)

@Composable
private fun LinkPill(text: String, onDark: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = if (onDark) Color.White.copy(alpha = 0.2f) else Lilac,
    ) {
        Text(
            text, color = if (onDark) Color.White else Violet, fontWeight = FontWeight.Bold, fontSize = 14.sp,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        )
    }
}
