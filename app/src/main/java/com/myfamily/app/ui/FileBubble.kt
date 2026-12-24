package com.myfamily.app.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.myfamily.app.FileTransfer
import com.myfamily.app.SharedFiles
import com.myfamily.app.data.FamilyEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private fun sizeText(b: Long): String =
    if (b >= 1024 * 1024) "%.1f ميجا".format(b / 1048576.0) else "${(b / 1024).coerceAtLeast(1)} ك.ب"

/** صورة أو ملف جوه رسالة: معاينة لو موجود على الموبايل، أو زرار تنزيل. */
@Composable
fun FileBubble(ev: FamilyEvent, mine: Boolean, onDownload: () -> Unit) {
    val ctx = LocalContext.current
    val progress by FileTransfer.progress.collectAsState()
    val pct = progress[ev.fileId]
    val file = remember(ev.fileId) { SharedFiles.file(ctx, ev.fileId, ev.fileName) }
    val exists = remember(ev.fileId, pct) { file.exists() }
    val image = ev.fileMime.startsWith("image/")

    val bitmap by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, ev.fileId, exists) {
        value = if (image && exists) withContext(Dispatchers.IO) { SharedFiles.thumbnail(file)?.asImageBitmap() } else null
    }
    val bmp = bitmap

    if (bmp != null) {
        Image(
            bmp, contentDescription = "صورة", contentScale = ContentScale.Crop,
            modifier = Modifier.width(250.dp).height(220.dp).clip(RoundedCornerShape(14.dp))
                .clickable { SharedFiles.open(ctx, file, ev.fileMime) },
        )
        return
    }

    Column(
        Modifier.width(230.dp).clip(RoundedCornerShape(14.dp)).background(Violet.copy(alpha = 0.1f))
            .clickable {
                if (exists) SharedFiles.open(ctx, file, ev.fileMime) else if (!mine && pct == null) onDownload()
            }
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (image) "📷" else "📄", fontSize = 26.sp)
            Spacer(Modifier.width(8.dp))
            Column {
                Text(if (image) "صورة" else ev.fileName, color = Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 2)
                Text(sizeText(ev.fileSize), color = Soft, fontSize = 12.sp)
            }
        }
        when {
            pct != null -> {
                LinearProgressIndicator(progress = { pct / 100f }, modifier = Modifier.fillMaxWidth(), color = Violet)
                Text(if (pct == 0) "بيتوصل بالموبايل التاني…" else "بينزل $pct%", color = Soft, fontSize = 12.sp)
            }
            exists -> Text("اضغط للفتح", color = VioletDark, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            mine -> Text("الملف مش موجود على الموبايل ده", color = Soft, fontSize = 12.sp)
            else -> Text("⬇️ اضغط للتنزيل (لازم موبايل الراسل يكون متصل)", color = VioletDark, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
    }
}
