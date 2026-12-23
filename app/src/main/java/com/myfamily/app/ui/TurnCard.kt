package com.myfamily.app.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.sp
import com.myfamily.app.CallManager
import com.myfamily.app.TurnConfig
import kotlinx.coroutines.launch

/** للأدمن بس: بيانات سيرفر المكالمات وزرار اختباره. */
@Composable
fun TurnCard() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var host by remember { mutableStateOf("myfamilyapp.metered.live") }
    var key by remember { mutableStateOf("") }
    var saved by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var testing by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { saved = TurnConfig.isSet() }

    SettingCard("📞 سيرفر المكالمات") {
        Text(
            if (saved) "✅ متسجل وبيوصل لكل الأجهزة" else "لازم عشان المكالمات تشتغل بين شبكة المحمول والـWi-Fi",
            color = Soft, fontSize = 13.sp,
        )
        OutlinedTextField(
            value = host, onValueChange = { host = it }, singleLine = true,
            label = { Text("اسم التطبيق في Metered") }, modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = key, onValueChange = { key = it }, singleLine = true,
            label = { Text(if (saved) "API Key جديد (لو عايز تغيّره)" else "API Key") },
            visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth(),
        )
        BigButton(
            "💾 احفظ",
            {
                val h = TurnConfig.cleanHost(host)
                if (h == null) status = "⚠️ الاسم لازم يكون بالشكل name.metered.live"
                else TurnConfig.save(h, key) { ok ->
                    status = if (ok) "✅ اتحفظ. دلوقتي اضغط \"اختبر السيرفر\"" else "⚠️ معرفتش أحفظ"
                    if (ok) { saved = true; key = "" }
                }
            },
            Modifier.fillMaxWidth(), height = androidx.compose.ui.unit.Dp(46f), fontSize = 15, enabled = key.isNotBlank(),
        )
        BigButton(
            if (testing) "⏳ بختبر…" else "🔎 اختبر السيرفر",
            {
                testing = true
                status = ""
                scope.launch {
                    status = CallManager.testRelay(ctx)
                    testing = false
                }
            },
            Modifier.fillMaxWidth(), brush = TealBrush, height = androidx.compose.ui.unit.Dp(46f), fontSize = 15,
            enabled = saved && !testing,
        )
        if (status.isNotEmpty()) Text(status, color = Ink, fontSize = 14.sp)
    }
}
