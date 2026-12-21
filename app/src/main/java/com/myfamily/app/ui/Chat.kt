package com.myfamily.app.ui

import androidx.compose.foundation.background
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
import com.myfamily.app.AppViewModel
import com.myfamily.app.UiState
import com.myfamily.app.data.FamilyEvent
import com.myfamily.app.data.Member
import com.myfamily.app.data.thread
import com.myfamily.app.data.threadId
import com.myfamily.app.openAddress
import com.myfamily.app.openMapPoint
import com.myfamily.app.openUrl
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val URL_RE = Regex("https?://\\S+")

@Composable
fun ChatScreen(vm: AppViewModel, me: Member, to: String) {
    val events by vm.events.collectAsState()
    val members by vm.members.collectAsState()
    val thread = if (to == "all") "all" else threadId(me.id, to)
    val msgs = remember(events, thread) {
        events.filter { (it.type == "msg" || it.type == "call") && it.thread() == thread }
    }
    val byId = remember(members) { members.associateBy { it.id } }
    val listState = rememberLazyListState()
    var text by remember { mutableStateOf("") }

    DisposableEffect(to) {
        UiState.openThread = to
        onDispose { if (UiState.openThread == to) UiState.openThread = null }
    }
    LaunchedEffect(msgs.size, to) {
        if (msgs.isNotEmpty()) listState.scrollToItem(msgs.lastIndex)
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        LazyRow(
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item { SelChip("👨‍👩‍👧‍👦 العيلة", to == "all") { vm.screen.value = com.myfamily.app.Screen.Chat("all") } }
            items(members.filter { it.id != me.id }, key = { it.id }) { m ->
                SelChip("${m.emoji} ${m.name}", to == m.id) { vm.screen.value = com.myfamily.app.Screen.Chat(m.id) }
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
                Bubble(ev, mine = ev.from == me.id, showName = to == "all", sender = byId[ev.from])
            }
        }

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
            FilledIconButton(
                onClick = { vm.sendMsg(text, to); text = "" },
                enabled = text.isNotBlank(),
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = Violet),
            ) { Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "إرسال") }
        }
    }
}

@Composable
private fun Bubble(ev: FamilyEvent, mine: Boolean, showName: Boolean, sender: Member?) {
    val ctx = LocalContext.current
    val fmt = remember { SimpleDateFormat("h:mm a", Locale("ar", "EG")) }
    val bg = if (mine) Violet else Color.White
    val fg = if (mine) Color.White else Ink
    val url = URL_RE.find(ev.text)?.value
    val isAddress = ev.text.startsWith("🏠 ")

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
                Text(ev.text, color = fg, fontSize = 17.sp)
                if (ev.lat != null && ev.lng != null) {
                    LinkPill("🗺️ افتح الموقع", mine) { openMapPoint(ctx, ev.lat, ev.lng, ev.fromName) }
                }
                if (url != null) LinkPill("🔗 افتح اللينك", mine) { openUrl(ctx, url) }
                if (isAddress) LinkPill("🧭 افتح العنوان في الخرائط", mine) { openAddress(ctx, ev.text.removePrefix("🏠 ")) }
                Text(fmt.format(Date(ev.ts)), color = fg.copy(alpha = 0.65f), fontSize = 11.sp)
            }
        }
    }
}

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
