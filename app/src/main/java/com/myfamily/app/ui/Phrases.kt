package com.myfamily.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.myfamily.app.AppViewModel
import com.myfamily.app.data.PhraseSettings
import com.myfamily.app.toast
import java.util.TimeZone

val DefaultPhrases = listOf(
    "يومك جميل زيك 🌸", "إحنا مع بعض دايماً 💜", "كلمة حلوة بتفرق، قولها النهارده 😊",
    "ربنا يحفظ العيلة 🤲", "ابتسم، إنت محبوب 😄", "خلي بالك من نفسك 🌿",
    "مين قال إنك مش وحشتنا؟ 🥰", "النهارده فرصة جديدة ✨", "شكراً إنك في حياتنا 💛",
    "ساعد حد النهارده 🤝", "البيت منور بيك 🏡", "صباح ومسا الفل عليك 🌼",
)

/** نفس الجملة عند كل العيلة في نفس اليوم. */
fun phraseFor(s: PhraseSettings, now: Long): String {
    val list = s.lines.ifEmpty { DefaultPhrases }
    val day = (now + TimeZone.getDefault().getOffset(now)) / 86_400_000L
    return list[((day / s.days.coerceAtLeast(1)) % list.size).toInt()]
}

@Composable
fun dailyPhrase(vm: AppViewModel, now: Long): String {
    val s by vm.phrases.collectAsState()
    return phraseFor(s, now)
}

/** للأدمن: الجمل اللي بتظهر تحت الأسامي وبتتغير كل قد إيه. */
@Composable
fun PhrasesCard(vm: AppViewModel) {
    val ctx = LocalContext.current
    val s by vm.phrases.collectAsState()
    var text by remember(s.lines) { mutableStateOf(s.lines.ifEmpty { DefaultPhrases }.joinToString("\n")) }
    var days by remember(s.days) { mutableIntStateOf(s.days) }

    SettingCard("💬 الجملة اللي تحت الاسم") {
        Text("كل سطر جملة. بتظهر لكل العيلة بالترتيب.", color = Soft, fontSize = 13.sp)
        OutlinedTextField(value = text, onValueChange = { text = it }, modifier = Modifier.fillMaxWidth(), minLines = 4, maxLines = 10)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(1 to "كل يوم", 3 to "كل 3 أيام", 7 to "كل أسبوع").forEach { (n, label) ->
                SelChip(label, days == n) { days = n }
            }
        }
        BigButton(
            "💾 احفظ",
            {
                val lines = text.lines().map { it.trim().take(80) }.filter { it.isNotEmpty() }.take(100)
                vm.savePhrases(lines, days)
                toast(ctx, "اتحفظ ✅")
            },
            Modifier.fillMaxWidth(), height = 46.dp, fontSize = 15,
        )
    }
}
