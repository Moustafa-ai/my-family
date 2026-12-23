package com.myfamily.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.getSystemService
import com.myfamily.app.CrashReporter

/**
 * بيظهر لما نفتح التطبيق ويلاقي إن فيه كراش محفوظ من آخر مرة،
 * عشان نقدر ننسخ نص الكراش بالظبط ونبعته للتشخيص.
 */
@Composable
fun CrashDialog(ctx: Context, text: String, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("⚠️ التطبيق قفل المرة اللي فاتت") },
        text = {
            Box(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                Text(text, modifier = Modifier.padding(4.dp))
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val cm = ctx.getSystemService<ClipboardManager>()
                cm?.setPrimaryClip(ClipData.newPlainText("crash", text))
            }) { Text("📋 نسخ") }
        },
        dismissButton = {
            TextButton(onClick = {
                CrashReporter.clear(ctx)
                onDismiss()
            }) { Text("تمام") }
        }
    )
}
