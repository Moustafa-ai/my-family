package com.myfamily.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.myfamily.app.AppViewModel
import com.myfamily.app.Updater
import com.myfamily.app.Screen
import com.myfamily.app.data.Member
import com.myfamily.app.data.visibleTo
import com.myfamily.app.timeAgo
import com.myfamily.app.toast
import com.myfamily.app.data.Prefs
import com.myfamily.app.ui.ringerEmoji

// ====================== شاشة الأهل ======================
@Composable
fun ParentHome(vm: AppViewModel, me: Member) {
    val members by vm.members.collectAsState()
    val events by vm.events.collectAsState()
    val now = rememberNow()
    val ctx = LocalContext.current
    val upd by vm.update.collectAsState()
    val others = members.filter { it.id != me.id }
    var infoFor by remember { mutableStateOf<Member?>(null) }
    var clearedAt by remember { mutableLongStateOf(Prefs.inboxClearedAt(ctx)) }
    val inbox = events
        .filter {
            it.to == "parents" && it.from != me.id && !it.deleted &&
                it.ts > clearedAt && now - it.ts < 3 * 3600_000L
        }
        .takeLast(8).reversed()
    val sos = inbox.firstOrNull { it.type == "sos" && now - it.ts < 60 * 60_000L }

    Column(Modifier.fillMaxSize()) {
        GradientHeader {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(me.emoji, Color.White, 52.dp)
                Spacer(Modifier.width(14.dp))
                Column {
                    Text("أهلاً ${me.name} 👋", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
                    Text("العيلة كلها في إيدك 💜", color = Color.White.copy(alpha = 0.92f), fontSize = 14.sp)
                }
            }
        }
        LazyColumn(
            Modifier.weight(1f),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (upd != null) {
                item {
                    Card(
                        onClick = { vm.screen.value = Screen.Settings },
                        shape = RoundedCornerShape(24.dp),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFFE6E0FF)),
                    ) {
                        Text(
                            "🆕 في نسخة جديدة من التطبيق (v${upd?.version}) — اضغط هنا للتحديث",
                            color = VioletDark, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                }
            }
            item {
                BigButton(
                    "📍 ابعت موقعي للعيلة",
                    { vm.sendMsg("📍 ده مكاني", "all", withLoc = true); toast(ctx, "اتبعت موقعك 📍") },
                    Modifier.fillMaxWidth(), brush = TealBrush, height = 52.dp, fontSize = 16,
                )
            }
            if (sos != null) {
                item {
                    Card(
                        shape = RoundedCornerShape(24.dp),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFFFFE3E6)),
                    ) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("🆘 ${sos.fromName} بعت استغاثة ${timeAgo(sos.ts, now)}", color = Red, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                PillAction("🗺️ فين هو؟", Red, { vm.screen.value = Screen.Places(sos.from) }, Modifier.weight(1f))
                                PillAction("📣 نادي عليه", Red, { vm.callMember(sos.from); toast(ctx, "اتنادى عليه 📣") }, Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
            val news = inbox.filter { it.type == "msg" }
            if (news.isNotEmpty()) {
                item {
                    Card(
                        shape = RoundedCornerShape(24.dp),
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        elevation = CardDefaults.cardElevation(2.dp),
                    ) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("📬 من الأولاد", fontWeight = FontWeight.ExtraBold, color = Ink, fontSize = 16.sp, modifier = Modifier.weight(1f))
                                Text(
                                    "✕ امسح القايمة", color = Soft, fontSize = 13.sp,
                                    modifier = Modifier.clickable {
                                        clearedAt = System.currentTimeMillis()
                                        Prefs.setInboxClearedAt(ctx, clearedAt)
                                    },
                                )
                            }
                            news.forEach { e ->
                                Text("• ${e.fromName}: ${e.text}  ·  ${timeAgo(e.ts, now)}", color = Ink, fontSize = 14.sp)
                            }
                        }
                    }
                }
            }
            if (others.isEmpty()) {
                item {
                    Text(
                        "لسه مفيش أفراد تانيين. روح الإعدادات ⚙️ وضيف الأولاد.",
                        color = Soft, modifier = Modifier.fillMaxWidth().padding(24.dp),
                    )
                }
            }
            items(others, key = { it.id }) { m ->
                MemberRow(
                    m, now,
                    onChat = { vm.screen.value = Screen.Chat(m.id) },
                    onCall = { vm.callMember(m.id); toast(ctx, "ناديت على ${m.name} 📣") },
                    onMap = {
                        if (m.hasLoc) vm.screen.value = Screen.Places(m.id)
                        else toast(ctx, "مفيش موقع لـ ${m.name} لحد دلوقتي")
                    },
                    onInfo = { infoFor = m },
                    onFixRinger = { vm.setRingerNormal(m.id); toast(ctx, "اتبعت أمر تشغيل الصوت 🔊") },
                )
            }
        }
    }
    infoFor?.let { DeviceInfoDialog(it, now) { infoFor = null } }
}

@Composable
private fun MemberRow(
    m: Member, now: Long, onChat: () -> Unit, onCall: () -> Unit, onMap: () -> Unit,
    onInfo: () -> Unit, onFixRinger: () -> Unit,
) {
    val c = m.composeColor()
    Card(
        shape = RoundedCornerShape(26.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(3.dp),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.clickable(onClick = onInfo)) { Avatar(m.emoji, c, 64.dp) }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(m.name, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
                        val re = ringerEmoji(m)
                        if (re.isNotEmpty()) {
                            Spacer(Modifier.width(6.dp))
                            Text(re, fontSize = 16.sp)
                        }
                    }
                    Text(statusText(m, now), fontSize = 13.sp, color = Soft)
                    Text(
                        if (m.hasLoc) "📍 الموقع ${timeAgo(m.locTime, now)}" else "📍 مفيش موقع لسه",
                        fontSize = 13.sp, color = Soft,
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillAction("💬 كلّمه", Violet, onChat, Modifier.weight(1f))
                PillAction("📣 نادي", Pink, onCall, Modifier.weight(1f))
                PillAction("🗺️ فين", Teal, onMap, Modifier.weight(1f))
            }
            if (m.ringerMode == 0 || m.ringerMode == 1) {
                PillAction("🔊 رجّع صوته لوضعه الطبيعي", Orange, onFixRinger, Modifier.fillMaxWidth())
            }
        }
    }
}

// ====================== شاشة الأطفال ======================
@Composable
fun ChildHome(vm: AppViewModel, me: Member) {
    val members by vm.members.collectAsState()
    val now = rememberNow()
    val ctx = LocalContext.current
    val events by vm.events.collectAsState()
    val others = members.visibleTo(me, events).filter { it.id != me.id }
    var showSos by remember { mutableStateOf(false) }
    var showPin by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    val upd by vm.update.collectAsState()
    val updProgress by vm.updateProgress.collectAsState()

    Column(Modifier.fillMaxSize()) {
        GradientHeader {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(me.emoji, Color.White, 64.dp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text("أهلاً يا ${me.name}! 👋", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
                    Text("عيلتك بتحبك 💜", color = Color.White.copy(alpha = 0.95f), fontSize = 15.sp)
                }
                Box(
                    Modifier.height(40.dp).background(Color.White.copy(alpha = 0.25f), RoundedCornerShape(14.dp))
                        .clickable { showPin = true }.padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center,
                ) { Text("🔒 للأهل", fontSize = 14.sp, color = Color.White, fontWeight = FontWeight.ExtraBold) }
            }
        }

        val quick = listOf(
            "🏠 وصلت البيت" to "🏠 أنا وصلت البيت",
            "📍 أنا هنا" to "📍 أنا هنا",
            "🍔 جعان" to "🍔 أنا جعان",
            "🚗 تعالى خدني" to "🚗 تعالى خدني لو سمحت",
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(quick) { (label, text) ->
                Surface(
                    onClick = { vm.toParents(text); toast(ctx, "اتبعت لماما وبابا ✅") },
                    shape = RoundedCornerShape(22.dp),
                    color = Color.White,
                    shadowElevation = 3.dp,
                ) {
                    Text(
                        label, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp, color = Violet,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                    )
                }
            }
        }

        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(span = { GridItemSpan(2) }) {
                BigButton(
                    "👨‍👩‍👧‍👦 شات العيلة", { vm.screen.value = Screen.Chat("all") },
                    Modifier.fillMaxWidth(), brush = TealBrush, height = 64.dp, fontSize = 20,
                )
            }
            item(span = { GridItemSpan(2) }) {
                ChildUpdateRow(upd, updProgress, onCheck = { vm.checkUpdate(true) }, onInstall = { vm.downloadAndInstall() })
            }
            items(others, key = { it.id }) { m ->
                ChildMemberCard(
                    m, now,
                    onChat = { vm.screen.value = Screen.Chat(m.id) },
                    onCall = { vm.callMember(m.id); toast(ctx, "ناديت على ${m.name} 📣") },
                    onMap = {
                        if (m.hasLoc) vm.screen.value = Screen.Places(m.id)
                        else toast(ctx, "مفيش موقع لـ ${m.name} لسه")
                    },
                )
            }
        }

        BigButton(
            "🆘 محتاج مساعدة", { showSos = true },
            Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp),
            brush = SosBrush, height = 68.dp, fontSize = 22,
        )
    }

    if (showSos) {
        AlertDialog(
            onDismissRequest = { showSos = false },
            title = { Text("🆘 تبعت استغاثة؟", fontWeight = FontWeight.ExtraBold) },
            text = { Text("هنبعت لماما وبابا إنك محتاج مساعدة ومكانك فين.") },
            confirmButton = {
                TextButton(onClick = { showSos = false; vm.sos(); toast(ctx, "اتبعت الاستغاثة 🆘") }) {
                    Text("أيوه ابعت", color = Red, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
                }
            },
            dismissButton = { TextButton(onClick = { showSos = false }) { Text("لا", fontSize = 18.sp) } },
        )
    }
    if (showPin) {
        PinDialog(
            title = "إعدادات الأهل",
            check = vm::checkPin,
            onDismiss = { showPin = false },
            onOk = { showPin = false; showMenu = true },
        )
    }
    if (showMenu) {
        AlertDialog(
            onDismissRequest = { showMenu = false },
            title = { Text("🔒 للأهل", fontWeight = FontWeight.ExtraBold) },
            text = { Text("عايز تعمل إيه؟") },
            confirmButton = {
                TextButton(onClick = { showMenu = false; vm.screen.value = Screen.Settings }) {
                    Text("⚙️ الإعدادات", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showMenu = false; vm.switchMember() }) {
                    Text("🔄 غيّر الشخص", fontWeight = FontWeight.Bold)
                }
            },
        )
    }
}

@Composable
private fun ChildUpdateRow(upd: Updater.Info?, progress: Int?, onCheck: () -> Unit, onInstall: () -> Unit) {
    if (upd == null && progress == null) {
        Surface(
            onClick = onCheck,
            shape = RoundedCornerShape(18.dp),
            color = Color.White,
            shadowElevation = 2.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                "🔄 دوّر على تحديث", color = Soft, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            )
        }
        return
    }
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFFE6E0FF)),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (progress != null) {
                Text("⬇️ جاري تنزيل التحديث… $progress%", color = VioletDark, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                LinearProgressIndicator(progress = { progress / 100f }, modifier = Modifier.fillMaxWidth(), color = Violet)
            } else if (upd != null) {
                Text("🆕 في تحديث جديد v${upd.version}", color = VioletDark, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                BigButton("⬇️ نزّل وثبّت", onInstall, Modifier.fillMaxWidth(), brush = TealBrush, height = 44.dp, fontSize = 14)
            }
        }
    }
}

@Composable
private fun ChildMemberCard(m: Member, now: Long, onChat: () -> Unit, onCall: () -> Unit, onMap: () -> Unit) {
    val c = m.composeColor()
    Card(
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(4.dp),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(vertical = 16.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Avatar(m.emoji, c, 76.dp)
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(m.name, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold, color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val re = ringerEmoji(m)
                if (re.isNotEmpty()) { Spacer(Modifier.width(4.dp)); Text(re, fontSize = 15.sp) }
            }
            Text(if (m.online(now)) "🟢 متصل" else "⚪ بعيد", fontSize = 12.sp, color = Soft)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RoundAction("💬", Violet.copy(alpha = 0.2f), onChat)
                RoundAction("📣", Pink.copy(alpha = 0.25f), onCall)
                RoundAction("🗺️", Teal.copy(alpha = 0.3f), onMap)
            }
        }
    }
}
