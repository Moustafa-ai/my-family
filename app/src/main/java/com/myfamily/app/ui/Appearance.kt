package com.myfamily.app.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.myfamily.app.Ringer
import com.myfamily.app.data.Prefs
import com.myfamily.app.toast
import java.io.File

private const val MAX_PICK_BYTES = 15L * 1024 * 1024

/** بينسخ الملف المختار جوه التطبيق عشان يفضل موجود حتى لو الأصلي اتمسح. */
private fun copyIn(ctx: Context, uri: Uri, name: String): Boolean {
    val tmp = File(ctx.filesDir, "$name.tmp")
    return try {
        ctx.contentResolver.openInputStream(uri)!!.use { input ->
            tmp.outputStream().use { out ->
                val buf = ByteArray(64 * 1024)
                var total = 0L
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    total += n
                    check(total <= MAX_PICK_BYTES) { "too big" }
                    out.write(buf, 0, n)
                }
            }
        }
        tmp.renameTo(File(ctx.filesDir, name))
    } catch (e: Exception) {
        tmp.delete()
        false
    }
}

private fun displayName(ctx: Context, uri: Uri): String = try {
    ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
        if (it.moveToFirst()) it.getString(0) else null
    } ?: "ملف صوت"
} catch (e: Exception) {
    "ملف صوت"
}

/** الألوان وخلفية الشات ورنة المكالمة — كل جهاز باختياره. */
@Composable
fun AppearanceCards() {
    val ctx = LocalContext.current
    var bg by remember { mutableIntStateOf(Prefs.chatBg(ctx)) }
    var ringName by remember { mutableStateOf(Prefs.ringtoneName(ctx)) }
    var testing by remember { mutableStateOf(false) }

    DisposableEffect(Unit) { onDispose { if (testing) Ringer.stop() } }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        if (copyIn(ctx, uri, CHAT_BG_FILE)) {
            Prefs.setChatBg(ctx, -1); bg = -1
            toast(ctx, "اتحطت الصورة خلفية للشات ✅")
        } else toast(ctx, "مقدرتش أفتح الصورة (أو حجمها كبير)")
    }
    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        if (copyIn(ctx, uri, Ringer.CUSTOM_FILE)) {
            val n = displayName(ctx, uri)
            Prefs.setRingtone(ctx, "file", n); ringName = n
        } else toast(ctx, "مقدرتش أفتح الملف (أو حجمه كبير)")
    }
    val tonePicker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
        val uri: Uri? = if (Build.VERSION.SDK_INT >= 33) {
            res.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            res.data?.getParcelableExtra<Uri>(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
        }
        if (uri != null) {
            val n = try { RingtoneManager.getRingtone(ctx, uri)?.getTitle(ctx) ?: "رنة" } catch (e: Exception) { "رنة" }
            Prefs.setRingtone(ctx, uri.toString(), n); ringName = n
        }
    }

    SettingCard("🎨 الألوان") {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Palettes.forEachIndexed { i, p ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        Modifier.size(42.dp).clip(CircleShape).background(p.primary)
                            .border(if (themeIndex == i) 3.dp else 0.dp, if (themeIndex == i) Ink else p.primary, CircleShape)
                            .clickable(onClickLabel = p.name) { themeIndex = i; Prefs.setTheme(ctx, i) },
                        contentAlignment = Alignment.Center,
                    ) { if (themeIndex == i) Text("✓", color = Color.White, fontWeight = FontWeight.Bold) }
                    Text(p.name, fontSize = 10.sp, color = Soft)
                }
            }
        }
    }

    SettingCard("🖼️ خلفية الشات") {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ChatBackgrounds.forEachIndexed { i, colors ->
                Box(
                    Modifier.size(width = 52.dp, height = 72.dp).clip(RoundedCornerShape(12.dp))
                        .background(Brush.verticalGradient(colors))
                        .border(if (bg == i) 3.dp else 1.dp, if (bg == i) Violet else Soft, RoundedCornerShape(12.dp))
                        .clickable { bg = i; Prefs.setChatBg(ctx, i) },
                )
            }
        }
        BigButton(
            if (bg == -1) "✅ صورة من الموبايل (غيّرها)" else "اختار صورة من الموبايل",
            { imagePicker.launch("image/*") }, Modifier.fillMaxWidth(), height = 46.dp, fontSize = 15,
        )
    }

    SettingCard("🎵 رنة المكالمة") {
        Text("الحالية: ${ringName.ifEmpty { "رنة الموبايل" }}", color = Soft, fontSize = 14.sp)
        BigButton(
            "اختار من رنات الموبايل",
            {
                val i = Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                    .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_RINGTONE)
                    .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                try { tonePicker.launch(i) } catch (e: Exception) { toast(ctx, "مفيش اختيار رنات على الموبايل ده") }
            },
            Modifier.fillMaxWidth(), height = 46.dp, fontSize = 15,
        )
        BigButton("اختار ملف صوت", { audioPicker.launch("audio/*") }, Modifier.fillMaxWidth(), height = 46.dp, fontSize = 15)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillAction(if (testing) "⏹️ وقّف" else "▶️ جرّب", Violet, {
                if (testing) Ringer.stop() else Ringer.start(ctx)
                testing = !testing
            }, Modifier.weight(1f))
            PillAction("رجّع رنة الموبايل", Soft, { Prefs.setRingtone(ctx, "", ""); ringName = "" }, Modifier.weight(1f))
        }
    }
}
