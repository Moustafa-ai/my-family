package com.myfamily.app.data

data class Member(
    val id: String = "",
    val name: String = "",
    val role: String = "child", // "parent" | "child"
    val emoji: String = "🙂",
    val color: Long = 0xFF6C4DFF,
    val lat: Double? = null,
    val lng: Double? = null,
    val acc: Float? = null,
    val locTime: Long = 0L,
    val battery: Int = -1,
    val lastSeen: Long = 0L,
) {
    val isParent: Boolean get() = role == "parent"
    val hasLoc: Boolean get() = lat != null && lng != null
    fun online(now: Long): Boolean = now - lastSeen < 9 * 60_000L
}

/** type: "msg" | "call" | "sos".  to: "all" | memberId | "parents" */
data class FamilyEvent(
    val id: String = "",
    val type: String = "msg",
    val from: String = "",
    val fromName: String = "",
    val to: String = "all",
    val text: String = "",
    val lat: Double? = null,
    val lng: Double? = null,
    val ts: Long = 0L,
)

fun threadId(a: String, b: String): String =
    if (a == "all" || b == "all") "all" else listOf(a, b).sorted().joinToString("_")

/** معرّف المحادثة اللي الرسالة تخصها (null = مش جزء من أي شات، زي رسائل "للأهل"). */
fun FamilyEvent.thread(): String? = when (to) {
    "all" -> "all"
    "parents" -> null
    else -> threadId(from, to)
}
