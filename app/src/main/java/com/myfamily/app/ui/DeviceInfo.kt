package com.myfamily.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.myfamily.app.data.Member
import com.myfamily.app.timeAgo

/** بيانات الجهاز — للأهل بس، مش بتظهر للطفل عن حد تاني. */
@Composable
fun DeviceInfoDialog(m: Member, now: Long, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${m.emoji} جهاز ${m.name}", fontWeight = FontWeight.ExtraBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                InfoRow("🔋 البطارية", if (m.battery >= 0) "${m.battery}%" else "غير معروف")
                InfoRow("🔌 الشحن", if (m.charging) "بيشحن" else "مش بيشحن")
                InfoRow("🔊 وضع الصوت", when (m.ringerMode) { 0 -> "صامت"; 1 -> "هزاز"; 2 -> "عادي"; else -> "غير معروف" })
                InfoRow("📱 الجهاز", m.model.ifBlank { "غير معروف" })
                InfoRow("🤖 نسخة أندرويد", m.androidVer.ifBlank { "غير معروف" })
                InfoRow(
                    "🖥️ الشاشة",
                    if (m.screenOn && m.screenOnAt > 0) "مفتوحة من ${timeAgo(m.screenOnAt, now)}" else "مقفولة"
                )
                InfoRow("🟢 آخر ظهور", timeAgo(m.lastSeen, now))
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("تمام") } },
    )
}

@Composable
private fun InfoRow(label: String, value: String) {
    Text("$label:  $value", fontSize = 15.sp)
}
