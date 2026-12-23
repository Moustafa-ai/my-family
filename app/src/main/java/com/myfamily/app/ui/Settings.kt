package com.myfamily.app.ui

import android.Manifest
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.myfamily.app.AlertPlayer
import com.myfamily.app.AppViewModel
import com.myfamily.app.Notifier
import com.myfamily.app.Perms
import com.myfamily.app.Screen
import com.myfamily.app.data.FamilyEvent
import com.myfamily.app.data.Member
import com.myfamily.app.toast

// ============================ الإعدادات ============================
@Composable
fun SettingsScreen(vm: AppViewModel, me: Member) {
    val ctx = LocalContext.current
    val members by vm.members.collectAsState()
    var addDialog by remember { mutableStateOf(false) }
    var deleteFor by remember { mutableStateOf<Member?>(null) }
    var logoutAsk by remember { mutableStateOf(false) }
    val permsOk = remember { Perms.allGood(ctx) }
    val version = remember {
        try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "" } catch (e: Exception) { "" }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        SettingCard("👤 أنا") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(me.emoji, me.composeColor(), 48.dp)
                Spacer(Modifier.width(12.dp))
                Text(me.name, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold, color = Ink, modifier = Modifier.weight(1f))
                TextButton(onClick = { vm.switchMember() }) { Text("غيّر الشخص") }
            }
        }

        if (me.isParent) AdminCard(vm, me, members)

        SettingCard("🔐 الصلاحيات") {
            Text(
                if (permsOk) "✅ كله تمام" else "⚠️ في صلاحيات ناقصة — دي بتخلي النداء والموقع يشتغلوا والتطبيق مقفول.",
                color = if (permsOk) Soft else Red, fontSize = 14.sp,
            )
            BigButton("افتح قائمة الصلاحيات", { vm.screen.value = Screen.Permissions }, Modifier.fillMaxWidth(), height = 50.dp, fontSize = 16)
        }

        AppLockCard()

        AppearanceCards()

        SettingCard("👨‍👩‍👧 أفراد العيلة") {
            members.forEach { m ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
                    Avatar(m.emoji, m.composeColor(), 40.dp)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        m.name + if (m.isParent) "  (أهل)" else "",
                        fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Ink, modifier = Modifier.weight(1f),
                    )
                    if (m.id != me.id && me.admin) TextButton(onClick = { deleteFor = m }) { Text("🗑️ حذف", color = Red) }
                }
            }
            BigButton("➕ إضافة فرد", { addDialog = true }, Modifier.fillMaxWidth(), brush = TealBrush, height = 50.dp, fontSize = 16)
        }

        SettingCard("🔔 جرّب النداء") {
            Text("هيشغل صوت عالي على الجهاز ده عشان تتأكد إنه بيشتغل (وإن الصوت مش مكتوم).", color = Soft, fontSize = 13.sp)
            BigButton(
                "📣 جرّب دلوقتي",
                {
                    AlertPlayer.start(ctx)
                    ctx.startActivity(
                        Notifier.alertIntent(ctx, FamilyEvent(type = "call", fromName = "تجربة النداء"))
                    )
                },
                Modifier.fillMaxWidth(), brush = OrangeBrush, height = 50.dp, fontSize = 16,
            )
        }

        UpdateCard(vm, version, me)

        SettingCard("🚪 الحساب") {
            BigButton("خروج من العيلة", { logoutAsk = true }, Modifier.fillMaxWidth(), brush = SosBrush, height = 50.dp, fontSize = 16)
        }

        Text("My Family  v$version  💜", color = Soft, fontSize = 12.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
    }

    if (addDialog) {
        AddMemberDialog(
            onDismiss = { addDialog = false },
            onAdd = { n, r, e -> addDialog = false; vm.addMember(n, r, e, select = false) },
        )
    }
    deleteFor?.let { m ->
        AlertDialog(
            onDismissRequest = { deleteFor = null },
            title = { Text("حذف ${m.name}؟") },
            text = { Text("هيتشال من العيلة والموقع بتاعه كمان.") },
            confirmButton = { TextButton(onClick = { vm.deleteMember(m.id); deleteFor = null }) { Text("احذف", color = Red) } },
            dismissButton = { TextButton(onClick = { deleteFor = null }) { Text("إلغاء") } },
        )
    }
    if (logoutAsk) {
        AlertDialog(
            onDismissRequest = { logoutAsk = false },
            title = { Text("تخرج من العيلة؟") },
            text = { Text("الجهاز ده هيبطل يبعت موقعه ويستقبل نداءات لحد ما تدخل تاني بالكود.") },
            confirmButton = { TextButton(onClick = { logoutAsk = false; vm.logout() }) { Text("اخرج", color = Red) } },
            dismissButton = { TextButton(onClick = { logoutAsk = false }) { Text("إلغاء") } },
        )
    }
}

@Composable
internal fun SettingCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(2.dp),
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
            content()
        }
    }
}

// ============================ إعدادات الأولاد (من غير كود) ============================
@Composable
fun KidSettingsScreen(vm: AppViewModel, me: Member) {
    val ctx = LocalContext.current
    val permsOk = remember { Perms.allGood(ctx) }
    val version = remember {
        try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "" } catch (e: Exception) { "" }
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        SettingCard("🔐 الأذونات") {
            Text(
                if (permsOk) "✅ كله تمام" else "⚠️ في أذونات ناقصة",
                color = if (permsOk) Soft else Red, fontSize = 14.sp,
            )
            BigButton("افتح قائمة الأذونات", { vm.screen.value = Screen.Permissions }, Modifier.fillMaxWidth(), height = 50.dp, fontSize = 16)
        }
        UpdateCard(vm, version, me)
        AppearanceCards()
    }
}

// ============================ الصلاحيات ============================
@Composable
fun PermissionsScreen(vm: AppViewModel) {
    val ctx = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }

    val lifecycle = (ctx as ComponentActivity).lifecycle
    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) tick++ }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }

    val locLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { tick++ }
    val bgLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { tick++ }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { tick++ }
    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { tick++ }
    val micOk = remember(tick) {
        androidx.core.content.ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
    }

    val locOk = remember(tick) { Perms.hasLocation(ctx) }
    val bgOk = remember(tick) { Perms.hasBackground(ctx) }
    val notifOk = remember(tick) { Perms.hasNotif(ctx) }
    val batOk = remember(tick) { Perms.ignoringBattery(ctx) }
    val fsOk = remember(tick) { Perms.canFullScreen(ctx) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            "عشان التطبيق يشتغل صح (يبعت الموقع وييجيلك النداء حتى والشاشة مقفولة) لازم نظبّط كام حاجة. اضغط على كل زرار بالترتيب 👇",
            color = Soft, fontSize = 14.sp,
        )

        PermRow(
            "1️⃣ 📍", "الموقع", "اختار \"أثناء استخدام التطبيق\" ثم كمّل.", locOk, "السماح",
        ) {
            locLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        }
        PermRow(
            "2️⃣ 🌙", "الموقع في الخلفية", "اختار \"السماح طول الوقت\" — ده اللي بيخلي الموقع يتبعت والتطبيق مقفول.",
            bgOk, "السماح", enabled = locOk,
        ) {
            if (Build.VERSION.SDK_INT >= 29) bgLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
        }
        PermRow("3️⃣ 🔔", "الإشعارات", "عشان توصلك الرسائل.", notifOk, "السماح") {
            if (Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        PermRow("🎤", "الميكروفون", "للرسايل الصوتية والمكالمات.", micOk, "السماح") {
            micLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
        PermRow(
            "4️⃣ 🔋", "عدم تقييد البطارية", "اختار \"السماح\" عشان النظام ما يقفلش التطبيق في الخلفية.", batOk, "ضبط",
        ) {
            try { ctx.startActivity(Perms.batteryIntent(ctx)) } catch (e: Exception) { ctx.startActivity(Perms.appDetailsIntent(ctx)) }
        }
        PermRow(
            "5️⃣ 📣", "النداء على الشاشة كاملة", "عشان شاشة النداء تظهر فوق قفل الشاشة.", fsOk, "ضبط",
        ) {
            try { ctx.startActivity(Perms.fullScreenIntent(ctx)) } catch (e: Exception) { ctx.startActivity(Perms.appDetailsIntent(ctx)) }
        }
        val ringerOk = remember(tick) { Perms.hasRingerAccess(ctx) }
        PermRow(
            "6️⃣ 🔊", "التحكم في صوت الموبايل عن بعد",
            "اختياري: يسمح لباقي الأهل يرجّعوا صوت موبايلك لوضعه الطبيعي من بعيد لو كان صامت أو هزاز.",
            ringerOk, "ضبط",
        ) { ctx.startActivity(Perms.ringerAccessIntent()) }
        PermRow(
            "7️⃣ 🚀", "التشغيل التلقائي (شاومي / هواوي / سامسونج)",
            "فعّل \"التشغيل التلقائي\"/\"Autostart\"، وشيل التطبيق من \"التطبيقات النايمة\" أو \"Sleeping apps\" لو موجود.",
            null, "افتح الإعدادات",
        ) { Perms.openAutostart(ctx) }

        Spacer(Modifier.height(4.dp))
        BigButton(
            "✅ خلصت", { vm.finishPerms(); toast(ctx, "تمام 💜") }, Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun PermRow(
    num: String, title: String, desc: String, ok: Boolean?, button: String,
    enabled: Boolean = true, onClick: () -> Unit,
) {
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(2.dp),
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(num, fontSize = 20.sp)
                Spacer(Modifier.width(8.dp))
                Text(title, fontWeight = FontWeight.ExtraBold, color = Ink, fontSize = 16.sp, modifier = Modifier.weight(1f))
                Text(
                    when (ok) { true -> "✅"; false -> "⚠️"; null -> "ℹ️" },
                    fontSize = 20.sp,
                )
            }
            Text(desc, color = Soft, fontSize = 13.sp)
            if (ok != true) {
                BigButton(button, onClick, Modifier.fillMaxWidth(), height = 46.dp, fontSize = 15, enabled = enabled)
            }
        }
    }
}

@Composable
private fun UpdateCard(vm: AppViewModel, version: String, me: Member) {
    val update by vm.update.collectAsState()
    val status by vm.updateStatus.collectAsState()
    val progress by vm.updateProgress.collectAsState()
    SettingCard("🔄 التحديثات") {
        Text("النسخة الحالية: v$version", color = Soft, fontSize = 14.sp)
        val u = update
        if (u != null) {
            Text("🆕 في نسخة جديدة: v${u.version}", color = Violet, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
            val p = progress
            if (p != null) {
                LinearProgressIndicator(progress = { p / 100f }, modifier = Modifier.fillMaxWidth(), color = Violet)
                Text("جاري التنزيل… $p%", color = Soft, fontSize = 13.sp)
            } else {
                BigButton("⬇️ نزّل وثبّت", { vm.downloadAndInstall() }, Modifier.fillMaxWidth(), brush = TealBrush, height = 50.dp, fontSize = 16)
            }
        } else {
            BigButton("🔎 دوّر على تحديث", { vm.checkUpdate(true) }, Modifier.fillMaxWidth(), height = 50.dp, fontSize = 16)
        }
        status?.let { Text(it, color = Ink, fontSize = 13.sp) }
        if (me.isParent) Text(
            "تحديث أجهزة العيلة التانية من غير ما تمسكها: بتنزّل النسخة الجديدة لوحدها، وعلى أندرويد 12+ بتتثبت من غير ضغطة بعد أول تحديث (شاومي وهواوي ممكن يطلبوا ضغطة \"تحديث\").",
            color = Soft, fontSize = 12.sp,
        )
        val ctx = LocalContext.current
        if (me.admin) {
            BigButton(
                "📲 حدّث أجهزة العيلة", { vm.sendUpdateCommand(); toast(ctx, "اتبعت أمر التحديث 📲") },
                Modifier.fillMaxWidth(), brush = OrangeBrush, height = 50.dp, fontSize = 16,
            )
        } else if (me.isParent) {
            Text("تحديث أجهزة العيلة عن بعد متاح للأدمن بس.", color = Soft, fontSize = 12.sp)
        }
    }
}

@Composable
private fun AppLockCard() {
    val ctx = LocalContext.current
    var on by remember { mutableStateOf(com.myfamily.app.data.Prefs.lockEnabled(ctx)) }
    SettingCard("🔐 قفل التطبيق") {
        Text(
            "لما تفعّله، التطبيق بيتقفل لما تسيبه أكتر من 30 ثانية، وبيتفتح ببصمتك أو بـ PIN الموبايل. (بيخص الجهاز ده بس).",
            color = Soft, fontSize = 13.sp,
        )
        if (on) {
            Text("✅ القفل شغال", color = Ink, fontWeight = FontWeight.Bold)
            BigButton(
                "إلغاء القفل", { com.myfamily.app.data.Prefs.setLockEnabled(ctx, false); on = false },
                Modifier.fillMaxWidth(), brush = SosBrush, height = 46.dp, fontSize = 15,
            )
        } else {
            BigButton(
                "🔒 فعّل القفل",
                {
                    if (com.myfamily.app.AppLock.available(ctx)) {
                        com.myfamily.app.data.Prefs.setLockEnabled(ctx, true); on = true
                    } else toast(ctx, "فعّل بصمة أو PIN للموبايل من إعدادات الجهاز الأول")
                },
                Modifier.fillMaxWidth(), height = 46.dp, fontSize = 15,
            )
        }
    }
}

@Composable
private fun AdminCard(vm: AppViewModel, me: Member, members: List<Member>) {
    val ctx = LocalContext.current
    val admin = members.firstOrNull { it.admin }
    var askPin by remember { mutableStateOf(false) }
    var transferTo by remember { mutableStateOf<Member?>(null) }

    SettingCard("👑 أدمن العيلة") {
        Text(
            "الأدمن بس هو اللي يقدر يحدّث أجهزة العيلة ويحذف أفراد.",
            color = Soft, fontSize = 13.sp,
        )
        when {
            admin == null -> {
                Text("⚠️ لسه مفيش أدمن", color = Red, fontWeight = FontWeight.Bold)
                BigButton("👑 خليني أنا الأدمن", { askPin = true }, Modifier.fillMaxWidth(), height = 48.dp, fontSize = 15)
            }
            admin.id == me.id -> {
                Text("✅ إنت الأدمن", color = Ink, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                members.filter { it.isParent && it.id != me.id }.forEach { p ->
                    TextButton(onClick = { transferTo = p }) { Text("انقل الأدمن لـ ${p.name}") }
                }
            }
            else -> Text("الأدمن: ${admin.emoji} ${admin.name}", color = Ink, fontWeight = FontWeight.Bold)
        }
    }

    if (askPin) {
        PinDialog(
            title = "كود العيلة عشان تبقى الأدمن",
            check = vm::checkPin,
            onDismiss = { askPin = false },
            onOk = { askPin = false; vm.claimAdmin(); toast(ctx, "بقيت أدمن العيلة 👑") },
        )
    }
    transferTo?.let { p ->
        AlertDialog(
            onDismissRequest = { transferTo = null },
            title = { Text("تنقل الأدمن لـ ${p.name}؟") },
            text = { Text("مش هتبقى أدمن بعدها، إلا لو ${p.name} رجّعه لك.") },
            confirmButton = { TextButton(onClick = { vm.transferAdmin(p.id); transferTo = null }) { Text("انقل", color = Red) } },
            dismissButton = { TextButton(onClick = { transferTo = null }) { Text("إلغاء") } },
        )
    }
}
