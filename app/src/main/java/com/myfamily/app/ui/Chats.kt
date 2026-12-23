package com.myfamily.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.myfamily.app.AppViewModel
import com.myfamily.app.Screen
import com.myfamily.app.data.FamilyEvent
import com.myfamily.app.data.Member
import com.myfamily.app.data.Receipt
import com.myfamily.app.data.thread
import com.myfamily.app.data.threadId
import com.myfamily.app.timeAgo

private data class Conversation(
    val to: String, val title: String, val emoji: String, val color: Color,
    val last: FamilyEvent?, val unread: Int,
)

/** قايمة المحادثات: العيلة كلها + كل فرد لوحده. */
@Composable
fun ChatsScreen(vm: AppViewModel, me: Member) {
    val members by vm.members.collectAsState()
    val events by vm.events.collectAsState()
    val receipts by vm.receipts.collectAsState()
    val activities by vm.activities.collectAsState()
    val now = rememberNow()
    val seen = receipts[me.id]?.seen ?: emptyMap()
    val byThread = events.filter { it.type == "msg" || it.type == "call" || it.type == "calllog" }
        .groupBy { it.thread() }

    fun conv(to: String, title: String, emoji: String, color: Color): Conversation {
        val key = if (to == "all") "all" else threadId(me.id, to)
        val list = byThread[key].orEmpty()
        val since = seen[key] ?: 0L
        val unread = list.count { it.type == "msg" && it.from != me.id && !it.deleted && it.ts > since }
        return Conversation(to, title, emoji, color, list.lastOrNull(), unread)
    }

    val family = conv("all", "العيلة كلها", "👨‍👩‍👧‍👦", Violet)
    val rest = members.filter { it.id != me.id }
        .map { conv(it.id, it.name, it.emoji, it.composeColor()) }
        .sortedByDescending { it.last?.ts ?: 0L }

    LazyColumn(Modifier.fillMaxSize().background(Color.White).navigationBarsPadding()) {
        items(listOf(family) + rest, key = { it.to }) { c ->
            Row(
                Modifier.fillMaxWidth().clickable { vm.screen.value = Screen.Chat(c.to) }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Avatar(c.emoji, c.color, 54.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(c.title, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Ink, maxLines = 1)
                    val live = liveText(activities, members, me.id, c.to)
                    Text(
                        live ?: preview(c.last, me), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        color = if (live != null) Teal else if (c.unread > 0) Ink else Soft,
                        fontWeight = if (c.unread > 0) FontWeight.Bold else FontWeight.Normal,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Column(horizontalAlignment = Alignment.End) {
                    c.last?.let { Text(timeAgo(it.ts, now), fontSize = 11.sp, color = if (c.unread > 0) Violet else Soft) }
                    if (c.unread > 0) {
                        Spacer(Modifier.height(4.dp))
                        Box(
                            Modifier.defaultMinSize(minWidth = 22.dp, minHeight = 22.dp).background(Violet, CircleShape)
                                .padding(horizontal = 6.dp),
                            contentAlignment = Alignment.Center,
                        ) { Text("${c.unread}", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                    }
                }
            }
            HorizontalDivider(color = Lilac, modifier = Modifier.padding(start = 82.dp))
        }
    }
}

/** عدد الرسايل اللي لسه ما اتشافتش في كل المحادثات. */
fun unreadCount(events: List<FamilyEvent>, mine: Receipt?, meId: String): Int = events.count {
    if (it.type != "msg" || it.from == meId || it.deleted || !(it.to == "all" || it.to == meId)) false
    else it.ts > (mine?.seen?.get(it.thread() ?: "") ?: 0L)
}

private fun preview(e: FamilyEvent?, me: Member): String {
    if (e == null) return "ابدأ الكلام 👋"
    val who = if (e.from == me.id) "إنت: " else ""
    return when {
        e.type == "calllog" -> "📞 مكالمة صوتية"
        e.type == "call" -> "📣 نداء"
        else -> who + e.text
    }
}
