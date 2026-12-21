package com.myfamily.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.myfamily.app.AppViewModel
import com.myfamily.app.data.Member

@Composable
fun SetupScreen(vm: AppViewModel) {
    var code by remember { mutableStateOf("") }
    var show by remember { mutableStateOf(false) }
    val busy by vm.busy.collectAsState()
    val error by vm.error.collectAsState()

    Column(
        Modifier
            .fillMaxSize()
            .background(HeaderBrush)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(20.dp))
        Text("💜", fontSize = 76.sp)
        Text("My Family", color = Color.White, fontSize = 36.sp, fontWeight = FontWeight.ExtraBold)
        Text("تطبيق عيلتنا — لينا إحنا بس 🏠", color = Color.White.copy(alpha = 0.92f), fontSize = 16.sp)
        Spacer(Modifier.height(28.dp))

        Card(
            shape = RoundedCornerShape(28.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            elevation = CardDefaults.cardElevation(6.dp),
        ) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("كود العيلة 🔑", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
                Text(
                    "كلمة سر واحدة بتفتح التطبيق لكل أفراد العيلة (6 حروف أو أرقام على الأقل). نفس الكود هو اللي بيقفل إعدادات الأطفال.",
                    color = Soft, fontSize = 13.sp,
                )
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(18.dp),
                    placeholder = { Text("اكتب الكود هنا") },
                    visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        TextButton(onClick = { show = !show }) { Text(if (show) "🙈" else "👁️", fontSize = 20.sp) }
                    },
                )
                error?.let { Text(it, color = Red, fontSize = 14.sp, fontWeight = FontWeight.Bold) }
                BigButton("🏠 انضم لعيلتنا", { vm.login(code, false) }, Modifier.fillMaxWidth(), enabled = !busy)
                BigButton(
                    "✨ أول مرة؟ اعمل عيلة جديدة", { vm.login(code, true) }, Modifier.fillMaxWidth(),
                    brush = TealBrush, enabled = !busy, height = 52.dp, fontSize = 16,
                )
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth(), color = Violet)
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(
            "أول جهاز: اضغط \"اعمل عيلة جديدة\". باقي الأجهزة: \"انضم\" بنفس الكود.",
            color = Color.White, fontSize = 13.sp, textAlign = TextAlign.Center,
        )
    }
}

@Composable
fun PickMemberScreen(vm: AppViewModel) {
    val members by vm.members.collectAsState()
    var addDialog by remember { mutableStateOf(false) }
    var pinFor by remember { mutableStateOf<Member?>(null) }

    Column(Modifier.fillMaxSize()) {
        GradientHeader {
            Text("إنت مين؟ 🤔", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
            Text("اختار اسمك عشان التطبيق يعرفك", color = Color.White.copy(alpha = 0.92f), fontSize = 15.sp)
        }
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (members.isEmpty()) {
                item(span = { GridItemSpan(2) }) {
                    Text(
                        "لسه مفيش حد 😊\nاضغط \"إضافة فرد\" وضيف نفسك الأول.",
                        color = Soft, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(24.dp),
                    )
                }
            }
            items(members, key = { it.id }) { m ->
                val c = m.composeColor()
                Card(
                    onClick = { if (m.isParent) pinFor = m else vm.pickMember(m) },
                    shape = RoundedCornerShape(28.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    elevation = CardDefaults.cardElevation(3.dp),
                ) {
                    Column(
                        Modifier.fillMaxWidth().padding(vertical = 18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Avatar(m.emoji, c, 84.dp)
                        Spacer(Modifier.height(10.dp))
                        Text(m.name, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
                        Text(if (m.isParent) "🔒 من الأهل" else "⭐ من الأطفال", color = Soft, fontSize = 12.sp)
                    }
                }
            }
        }
        Column(
            Modifier.navigationBarsPadding().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            BigButton("➕ إضافة فرد", { addDialog = true }, Modifier.fillMaxWidth(), brush = TealBrush)
            TextButton(onClick = { vm.logout() }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Text("غيّر كود العيلة", color = Soft)
            }
        }
    }

    if (addDialog) {
        AddMemberDialog(
            onDismiss = { addDialog = false },
            onAdd = { n, r, e -> addDialog = false; vm.addMember(n, r, e, select = members.isEmpty()) },
        )
    }
    pinFor?.let { m ->
        PinDialog(
            title = "كود العيلة عشان تدخل كـ ${m.name}",
            check = vm::checkPin,
            onDismiss = { pinFor = null },
            onOk = { pinFor = null; vm.pickMember(m) },
        )
    }
}

@Composable
fun PinDialog(title: String, check: (String) -> Boolean, onDismiss: () -> Unit, onOk: () -> Unit) {
    var pin by remember { mutableStateOf("") }
    var bad by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("🔒 $title", fontSize = 17.sp) },
        text = {
            Column {
                OutlinedTextField(
                    value = pin, onValueChange = { pin = it; bad = false }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    shape = RoundedCornerShape(16.dp), isError = bad,
                )
                if (bad) Text("الكود غلط 🙅", color = Red, fontSize = 13.sp)
            }
        },
        confirmButton = {
            TextButton(onClick = { if (check(pin)) onOk() else bad = true }) { Text("تمام ✅", fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } },
    )
}

@Composable
fun AddMemberDialog(onDismiss: () -> Unit, onAdd: (String, String, String) -> Unit) {
    var name by remember { mutableStateOf("") }
    var role by remember { mutableStateOf("child") }
    val parentEmojis = listOf("👨", "👩", "🧔", "👱‍♀️", "👴", "👵", "🧑")
    val childEmojis = listOf("👦", "👧", "🧒", "👶", "🦸", "🧚", "🐱", "🦁", "🐼", "🦄", "🚀", "⚽")
    val emojis = if (role == "parent") parentEmojis else childEmojis
    var emoji by remember(role) { mutableStateOf(emojis.first()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("➕ فرد جديد") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                OutlinedTextField(
                    value = name, onValueChange = { name = it }, singleLine = true,
                    label = { Text("الاسم") }, shape = RoundedCornerShape(16.dp),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SelChip("👨‍👩 من الأهل", role == "parent") { role = "parent" }
                    SelChip("🧒 من الأطفال", role == "child") { role = "child" }
                }
                Text("اختار شكلك:", color = Soft, fontSize = 13.sp)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(emojis) { e ->
                        Box(
                            Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(if (e == emoji) Color(0xFFE6E0FF) else Lilac)
                                .border(if (e == emoji) 3.dp else 0.dp, Violet, CircleShape)
                                .clickable { emoji = e },
                            contentAlignment = Alignment.Center,
                        ) { Text(e, fontSize = 24.sp) }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = { onAdd(name.trim(), role, emoji) }) {
                Text("إضافة ✅", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } },
    )
}
