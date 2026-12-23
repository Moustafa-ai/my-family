package com.myfamily.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.myfamily.app.AppViewModel
import com.myfamily.app.data.FamilyEvent
import com.myfamily.app.data.Member
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** وصف المكالمة من ناحية الشخص اللي بيتفرج، ومعاه هل هي "فائتة". */
fun callSummary(e: FamilyEvent, meId: String): Pair<String, Boolean> {
    val outgoing = e.from == meId
    val dur = "%d:%02d".format(e.durationSec / 60, e.durationSec % 60)
    return when (e.text) {
        "answered" -> (if (outgoing) "صادرة · اترد عليها · $dur" else "واردة · رديت · $dur") to false
        "declined" -> (if (outgoing) "صادرة · اترفضت" else "واردة · رفضتها") to false
        "missed" -> (if (outgoing) "صادرة · محدش رد" else "مكالمة فائتة") to !outgoing
        "cancelled" -> (if (outgoing) "صادرة · لغيتها" else "مكالمة فائتة (اتلغت)") to !outgoing
        "busy" -> (if (outgoing) "صادرة · الخط مشغول" else "فائتة وإنت في مكالمة") to !outgoing
        else -> (if (outgoing) "صادرة · الاتصال فشل" else "واردة · الاتصال فشل") to false
    }
}

@Composable
fun CallsScreen(vm: AppViewModel, me: Member) {
    val members by vm.members.collectAsState()
    val events by vm.events.collectAsState()
    val startCall = rememberStartCall(me, members)
    val calls = remember(events, me.id) {
        events.filter { it.type == "calllog" && (it.from == me.id || it.to == me.id) }.reversed()
    }
    val fmt = remember { SimpleDateFormat("EEEE d/M · h:mm a", Locale("ar", "EG")) }

    LazyColumn(Modifier.fillMaxSize().background(Color.White).navigationBarsPadding()) {
        if (calls.isEmpty()) {
            item {
                Text("لسه مفيش مكالمات 📞", color = Soft, fontSize = 16.sp, modifier = Modifier.padding(32.dp))
            }
        }
        items(calls, key = { it.id }) { e ->
            val peerId = if (e.from == me.id) e.to else e.from
            val peer = members.firstOrNull { it.id == peerId }
            val (text, missed) = callSummary(e, me.id)
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Avatar(peer?.emoji ?: "🙂", peer?.composeColor() ?: Violet, 50.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(peer?.name ?: e.fromName, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = if (missed) Red else Ink)
                    Text(text, fontSize = 13.sp, color = if (missed) Red else Soft)
                    Text(fmt.format(Date(e.ts)), fontSize = 12.sp, color = Soft)
                }
                if (peer != null) IconAction(Icons.Filled.Call, "", Teal, { startCall(peer.id) })
            }
            HorizontalDivider(color = Lilac, modifier = Modifier.padding(start = 78.dp))
        }
    }
}
