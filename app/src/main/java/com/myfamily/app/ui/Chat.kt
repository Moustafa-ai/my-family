package com.myfamily.app.ui

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.myfamily.app.AppViewModel
import com.myfamily.app.Screen
import com.myfamily.app.UiState
import com.myfamily.app.VoicePlayer
import com.myfamily.app.VoiceRecorder
import com.myfamily.app.data.FamilyEvent
import com.myfamily.app.data.LiveActivity
import com.myfamily.app.data.Member
import com.myfamily.app.data.Prefs
import com.myfamily.app.data.Receipt
import com.myfamily.app.data.thread
import com.myfamily.app.data.threadId
import com.myfamily.app.fileToBase64
import com.myfamily.app.openAddress
import com.myfamily.app.openMapPoint
import com.myfamily.app.openUrl
import com.myfamily.app.toast
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val URL_RE = Regex("https?://\\S+")

// ---------------- خلفية الشات ----------------
const val CHAT_BG_FILE = "chat_bg"

val ChatBackgrounds: List<List<Color>>
    get() = listOf(
        listOf(Bg, Bg),
        listOf(Color(0xFFECE5DD), Color(0xFFECE5DD)),
        listOf(Color(0xFFE3F2FD), Color(0xFFF3E5F5)),
        listOf(Color(0xFFE8F5E9), Color(0xFFFFFDE7)),
        listOf(Color(0xFFFFF0F5), Color(0xFFFFE8D6)),
        listOf(Color(0xFF232946), Color(0xFF3B3F6B)),
    )

/** بيحمّل صورة الخلفية مصغّرة عشان ما تاكلش الذاكرة. */
private fun loadChatBg(file: File): Bitmap? = try {
    if (Build.VERSION.SDK_INT >= 28) {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { dec, info, _ ->
            val big = maxOf(info.size.width, info.size.height)
            dec.setTargetSampleSize((big / 1600).coerceAtLeast(1))
        }
    } else {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, o)
        o.inSampleSize = (maxOf(o.outWidth, o.outHeight) / 1600).coerceAtLeast(1)
        o.inJustDecodeBounds = false
        BitmapFactory.decodeFile(file.absolutePath, o)
    }
} catch (e: Exception) {
    null
}

@Composable
private fun ChatBackground(modifier: Modifier, content: @Composable BoxScope.() -> Unit) {
    val ctx = LocalContext.current
    val choice = remember { Prefs.chatBg(ctx) }
    val image = remember(choice) {
        if (choice == -1) loadChatBg(File(ctx.filesDir, CHAT_BG_FILE))?.asImageBitmap() else null
    }
    val colors = ChatBackgrounds.getOrElse(choice) { ChatBackgrounds[0] }
    Box(modifier.background(Brush.verticalGradient(colors))) {
        if (image != null) {
            Image(image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
        }
        content()
    }
}

// ---------------- الشاشة ----------------
@Composable
fun ChatScreen(vm: AppViewModel, me: Member, to: String) {
    val events by vm.events.collectAsState()
    val members by vm.members.collectAsState()
    val receipts by vm.receipts.collectAsState()
    val ctx = LocalContext.current
    val now = rememberNow()
    val thread = if (to == "all") "all" else threadId(me.id, to)
    val msgs = remember(events, thread) {
        events.filter { (it.type == "msg" || it.type == "call" || it.type == "calllog") && it.thread() == thread }
    }
    val byId = remember(members) { members.associateBy { it.id } }
    val peer = byId[to]
    val listState = rememberLazyListState()
    var text by remember(to) { mutableStateOf("") }
    var deleteFor by remember { mutableStateOf<FamilyEvent?>(null) }
    var attach by remember { mutableStateOf(false) }
    val startCall = rememberStartCall(me, members)
    val activities by vm.activities.collectAsState()
    var typingNow by remember(to) { mutableStateOf(false) }

    val recorder = remember { VoiceRecorder(ctx) }
    var recording by remember { mutableStateOf(false) }
    var recSeconds by remember { mutableIntStateOf(0) }

    fun finishRecording() {
        val res = recorder.stop()
        recording = false
        if (res != null) {
            val (file, dur) = res
            vm.sendVoice(to, fileToBase64(file), dur)
            file.delete()
        }
    }

    fun startRecording() {
        recording = recorder.start { finishRecording() }
        if (!recording) toast(ctx, "مقدرتش أسجّل، جرّب تاني")
    }

    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startRecording() else toast(ctx, "محتاجين إذن الميكروفون عشان ترسل رسالة صوتية")
    }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) vm.sendFile(to, uri, image = true)
    }
    val pdfPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) vm.sendFile(to, uri, image = false)
    }

    LaunchedEffect(recording) {
        recSeconds = 0
        while (recording) {
            kotlinx.coroutines.delay(1000)
            recSeconds++
        }
    }

    // "بيكتب" / "بيسجّل": بنبعتها للطرف التاني وبنجددها كل كام ثانية
    LaunchedEffect(text) {
        if (text.isNotBlank()) {
            typingNow = true
            kotlinx.coroutines.delay(5000)
        }
        typingNow = false
    }
    val myActivity = if (recording) "recording" else if (typingNow) "typing" else ""
    LaunchedEffect(myActivity, thread) {
        while (myActivity.isNotEmpty()) {
            vm.setActivity(thread, myActivity)
            kotlinx.coroutines.delay(4000)
        }
    }
    DisposableEffect(myActivity.isNotEmpty(), thread) {
        val active = myActivity.isNotEmpty()
        onDispose { if (active) vm.setActivity(thread, "") }
    }

    DisposableEffect(to) {
        UiState.openThread = to
        onDispose {
            if (UiState.openThread == to) UiState.openThread = null
            if (recorder.isRecording) recorder.cancel()
            recording = false
            VoicePlayer.stop()
        }
    }
    LaunchedEffect(msgs.size, to) {
        if (msgs.isNotEmpty()) listState.scrollToItem(msgs.lastIndex)
    }

    // "اتشافت": بنسجّلها بس والشاشة ظاهرة فعلاً قدام المستخدم
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    val lastIncoming = msgs.lastOrNull { it.from != me.id }?.ts ?: 0L
    LaunchedEffect(lastIncoming, thread, lifecycleState) {
        if (lastIncoming > 0 && lifecycleState.isAtLeast(Lifecycle.State.RESUMED)) vm.markSeen(thread, lastIncoming)
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        // ---- رأس المحادثة ----
        Row(
            Modifier.fillMaxWidth().background(HeaderBrush).statusBarsPadding().padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { vm.screen.value = Screen.Chats }) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "رجوع", tint = Color.White)
            }
            Box(Modifier.size(42.dp).clip(CircleShape).background(Color.White), contentAlignment = Alignment.Center) {
                Text(if (to == "all") "👨‍👩‍👧‍👦" else peer?.emoji ?: "🙂", fontSize = if (to == "all") 17.sp else 22.sp)
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    if (to == "all") "العيلة كلها" else peer?.name ?: "", color = Color.White,
                    fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                val live = liveText(activities, members, me.id, to)
                val sub = live ?: if (to == "all") members.joinToString("، ") { it.name }
                else peer?.let { statusText(it, now) } ?: ""
                Text(sub, color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (to != "all") {
                IconButton(onClick = { startCall(to) }) {
                    Icon(Icons.Filled.Call, contentDescription = "مكالمة صوتية", tint = Color.White)
                }
            }
        }

        ChatBackground(Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (msgs.isEmpty()) {
                    item { CenterChip("ابدأ الكلام 👋") }
                }
                itemsIndexed(msgs, key = { _, e -> e.id }) { i, ev ->
                    if (i == 0 || dayKey(msgs[i - 1].ts) != dayKey(ev.ts)) CenterChip(dayLabel(ev.ts))
                    when (ev.type) {
                        "calllog" -> CenterChip(
                            "📞 " + callSummary(ev, me.id).first + " · " + timeText(ev.ts),
                        )
                        else -> Bubble(
                            vm, me, ev, showName = to == "all", sender = byId[ev.from],
                            ticks = ticksFor(ev, me, to, thread, members, receipts),
                            canDelete = !ev.deleted && ev.type == "msg" && (me.isParent || ev.from == me.id),
                            onDelete = { deleteFor = ev },
                        )
                    }
                }
            }
        }

        // ---- شريط الكتابة ----
        Row(
            Modifier.fillMaxWidth().background(Color.White).navigationBarsPadding().padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (recording) {
                TextButton(onClick = { recorder.cancel(); recording = false }) { Text("إلغاء", color = Soft) }
                Text(
                    "🔴 بيسجّل…  ${formatDur(recSeconds)}", color = Red, fontWeight = FontWeight.Bold,
                    fontSize = 15.sp, modifier = Modifier.weight(1f),
                )
                IconAction(Icons.AutoMirrored.Filled.Send, "", Violet, { finishRecording() }, filled = true, size = 48.dp)
            } else {
                Box {
                    IconAction(Icons.Filled.Add, "", Violet, { attach = true }, size = 42.dp)
                    DropdownMenu(expanded = attach, onDismissRequest = { attach = false }) {
                        DropdownMenuItem(
                            text = { Text("📷 صورة") },
                            onClick = { attach = false; imagePicker.launch("image/*") },
                        )
                        DropdownMenuItem(
                            text = { Text("📄 ملف PDF") },
                            onClick = { attach = false; pdfPicker.launch("application/pdf") },
                        )
                        DropdownMenuItem(
                            text = { Text("ابعت موقعي") },
                            leadingIcon = { Icon(Icons.Filled.LocationOn, null, tint = Teal) },
                            onClick = { attach = false; vm.sendMsg("📍 ده مكاني", to, withLoc = true) },
                        )
                        DropdownMenuItem(
                            text = { Text("اكتب عنوان") },
                            leadingIcon = { Icon(Icons.Filled.Home, null, tint = Orange) },
                            onClick = { attach = false; if (!text.startsWith("🏠 ")) text = "🏠 $text" },
                        )
                    }
                }
                TextField(
                    value = text, onValueChange = { text = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("اكتب رسالة…", color = Soft) },
                    shape = RoundedCornerShape(24.dp),
                    maxLines = 4,
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Lilac, unfocusedContainerColor = Lilac,
                        focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                    ),
                )
                if (text.isBlank()) {
                    IconAction(AppIcons.Mic, "", Violet, {
                        val ok = ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                        if (ok) startRecording() else micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }, filled = true, size = 48.dp)
                } else {
                    IconAction(Icons.AutoMirrored.Filled.Send, "", Violet, { vm.sendMsg(text, to); text = "" }, filled = true, size = 48.dp)
                }
            }
        }
    }

    deleteFor?.let { ev ->
        AlertDialog(
            onDismissRequest = { deleteFor = null },
            title = { Text("تمسح الرسالة؟") },
            text = {
                Text(
                    when {
                        me.isParent -> "هتتمسح عند الكل، وهيفضل مكانها علامة \"الرسالة اتمسحت\"."
                        to == "all" -> "هتتمسح عند إخواتك، بس ماما وبابا هيفضلوا شايفينها."
                        peer?.isParent == true -> "هتتمسح من عندك، بس ماما وبابا هيفضلوا شايفينها."
                        else -> "هتتمسح من الشات، وهيفضل مكانها علامة إنها اتمسحت."
                    }
                )
            },
            confirmButton = { TextButton(onClick = { vm.deleteMessage(ev.id); deleteFor = null }) { Text("امسح", color = Red) } },
            dismissButton = { TextButton(onClick = { deleteFor = null }) { Text("إلغاء") } },
        )
    }
}

/** "بيكتب…" أو "بيسجّل فويس…" للمحادثة دي، أو null لو مفيش. */
fun liveText(activities: Map<String, LiveActivity>, members: List<Member>, meId: String, to: String): String? {
    val thread = if (to == "all") "all" else threadId(meId, to)
    val here = members.filter { it.id != meId && activities[it.id]?.thread == thread }
    val m = here.firstOrNull() ?: return null
    val what = if (activities[m.id]?.kind == "recording") "🎤 بيسجّل فويس…" else "✍️ بيكتب…"
    return if (to == "all") "${m.name} $what" else what
}

// ---------------- اتبعتت / اتشافت / اتسمعت ----------------
private data class Ticks(val pending: Boolean, val seenByAll: Boolean, val heardByAll: Boolean, val who: String)

private fun ticksFor(
    ev: FamilyEvent, me: Member, to: String, thread: String,
    members: List<Member>, receipts: Map<String, Receipt>,
): Ticks? {
    if (ev.from != me.id || ev.type != "msg" || ev.deleted) return null
    val others = if (to == "all") members.filter { it.id != me.id } else members.filter { it.id == to }
    val seen = others.filter { (receipts[it.id]?.seen?.get(thread) ?: 0L) >= ev.ts }
    val heard = others.filter { receipts[it.id]?.heard?.contains(ev.id) == true }
    val who = if (to != "all") "" else buildList {
        if (ev.voice != null && heard.isNotEmpty()) add("سمعه: " + heard.joinToString("، ") { it.name })
        if (seen.isNotEmpty()) add("شافها: " + seen.joinToString("، ") { it.name })
    }.joinToString("  ·  ")
    return Ticks(
        pending = ev.pending,
        seenByAll = others.isNotEmpty() && seen.size == others.size,
        heardByAll = ev.voice != null && others.isNotEmpty() && heard.size == others.size,
        who = who,
    )
}

private val SeenBlue = Color(0xFF1E9BF0)

@Composable
private fun TickMark(t: Ticks, voice: Boolean) {
    when {
        t.pending -> Text("🕓", fontSize = 11.sp)
        voice && t.heardByAll -> Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(AppIcons.Mic, "اتسمع", tint = SeenBlue, modifier = Modifier.size(13.dp))
            Icon(AppIcons.DoneAll, null, tint = SeenBlue, modifier = Modifier.size(16.dp))
        }
        t.seenByAll -> Icon(AppIcons.DoneAll, "اتشافت", tint = SeenBlue, modifier = Modifier.size(16.dp))
        // علامة واحدة: اتبعتت ولسه ما اتشافتش
        else -> Icon(Icons.Filled.Check, "اتبعتت", tint = Soft, modifier = Modifier.size(15.dp))
    }
}

// ---------------- الرسالة ----------------
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Bubble(
    vm: AppViewModel, me: Member, ev: FamilyEvent, showName: Boolean, sender: Member?,
    ticks: Ticks?, canDelete: Boolean, onDelete: () -> Unit,
) {
    val ctx = LocalContext.current
    val mine = ev.from == me.id
    val url = if (ev.voice == null && !ev.deleted) URL_RE.find(ev.text)?.value else null
    val isAddress = ev.voice == null && ev.text.startsWith("🏠 ")
    val shape = RoundedCornerShape(
        topStart = if (mine) 4.dp else 18.dp, topEnd = if (mine) 18.dp else 4.dp,
        bottomStart = 18.dp, bottomEnd = 18.dp,
    )

    Box(Modifier.fillMaxWidth(), contentAlignment = if (mine) Alignment.CenterStart else Alignment.CenterEnd) {
        Surface(
            shape = shape,
            color = if (mine) BubbleMine else Color.White,
            shadowElevation = 1.dp,
            modifier = Modifier.widthIn(min = 90.dp, max = 300.dp).clip(shape).combinedClickable(
                onClick = {},
                onLongClick = { if (canDelete) onDelete() },
                onLongClickLabel = "امسح الرسالة",
            ),
        ) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (!mine && showName) {
                    Text(
                        "${sender?.emoji ?: "🙂"} ${ev.fromName}",
                        color = sender?.composeColor() ?: Violet, fontWeight = FontWeight.Bold, fontSize = 13.sp,
                    )
                }
                if (ev.fileId.isNotEmpty() && !ev.deleted) {
                    FileBubble(ev, mine) { vm.downloadFile(ev) }
                } else if (ev.voice != null) {
                    VoiceBubble(ev.voice, ev.durationSec) { if (!mine) vm.markHeard(ev.id) }
                } else {
                    Text(ev.text, color = if (ev.deleted) Soft else Ink, fontSize = 16.sp)
                }
                if (ev.lat != null && ev.lng != null) {
                    LinkPill("🗺️ افتح الموقع") { openMapPoint(ctx, ev.lat, ev.lng, ev.fromName) }
                }
                if (url != null) LinkPill("🔗 افتح اللينك") { openUrl(ctx, url) }
                if (isAddress) LinkPill("🧭 افتح العنوان في الخرائط") { openAddress(ctx, ev.text.removePrefix("🏠 ")) }
                if (ev.hidden && !ev.deleted) {
                    // بتظهر للأهل بس
                    Text("🗑️ ${ev.fromName} مسحها", color = Red, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                Row(
                    Modifier.align(Alignment.End), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(timeText(ev.ts), color = Soft, fontSize = 11.sp)
                    if (ticks != null) TickMark(ticks, ev.voice != null)
                }
                if (ticks != null && ticks.who.isNotEmpty()) Text(ticks.who, color = Soft, fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun VoiceBubble(b64: String, durationSec: Int, onPlay: () -> Unit) {
    var playing by remember(b64) { mutableStateOf(false) }
    var progress by remember(b64) { mutableFloatStateOf(0f) }
    val ctx = LocalContext.current
    LaunchedEffect(playing) {
        progress = 0f
        val total = durationSec.coerceAtLeast(1) * 1000f
        val start = System.currentTimeMillis()
        while (playing) {
            progress = ((System.currentTimeMillis() - start) / total).coerceAtMost(1f)
            kotlinx.coroutines.delay(100)
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(
            Modifier.size(40.dp).clip(CircleShape).background(Violet)
                .clickable {
                    if (playing) { VoicePlayer.stop(); playing = false }
                    else {
                        playing = true
                        onPlay()
                        VoicePlayer.play(ctx, b64) { playing = false }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(if (playing) AppIcons.Pause else Icons.Filled.PlayArrow, "شغّل", tint = Color.White)
        }
        LinearProgressIndicator(
            progress = { progress }, modifier = Modifier.width(130.dp).height(5.dp),
            color = Violet, trackColor = Violet.copy(alpha = 0.2f),
        )
        Text(formatDur(durationSec), color = Soft, fontSize = 13.sp)
    }
}

@Composable
private fun CenterChip(text: String) {
    Box(Modifier.fillMaxWidth().padding(vertical = 6.dp), contentAlignment = Alignment.Center) {
        Text(
            text, color = Soft, fontSize = 12.sp, fontWeight = FontWeight.Medium,
            modifier = Modifier.background(Color.White.copy(alpha = 0.92f), RoundedCornerShape(10.dp))
                .padding(horizontal = 12.dp, vertical = 5.dp),
        )
    }
}

private fun timeText(ts: Long): String = SimpleDateFormat("h:mm a", Locale("ar", "EG")).format(Date(ts))

private fun dayKey(ts: Long): String = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date(ts))

private fun dayLabel(ts: Long): String {
    val now = System.currentTimeMillis()
    return when (dayKey(ts)) {
        dayKey(now) -> "النهارده"
        dayKey(now - 24L * 3600_000) -> "امبارح"
        else -> SimpleDateFormat("EEEE d MMMM", Locale("ar", "EG")).format(Date(ts))
    }
}

private fun formatDur(sec: Int): String = "%d:%02d".format(sec / 60, sec % 60)

@Composable
private fun LinkPill(text: String, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = RoundedCornerShape(12.dp), color = Violet.copy(alpha = 0.1f)) {
        Text(
            text, color = VioletDark, fontWeight = FontWeight.Bold, fontSize = 14.sp,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        )
    }
}
