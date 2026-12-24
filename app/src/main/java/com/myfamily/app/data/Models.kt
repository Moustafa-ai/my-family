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
    val admin: Boolean = false,
    val ringerMode: Int = -1, // -1 غير معروف، 0 صامت، 1 هزاز، 2 عادي
    val charging: Boolean = false,
    val model: String = "",
    val androidVer: String = "",
    val screenOnAt: Long = 0L,
    val screenOn: Boolean = true,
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
    val voice: String? = null,   // صوت الرسالة (base64) بعد فك التشفير
    val durationSec: Int = 0,
    val deleted: Boolean = false,
    // إشارات مكالمة صوتية (WebRTC)
    val callId: String = "",
    val sdp: String? = null,
    val sdpType: String? = null, // "offer" | "answer"
    val ice: String? = null,     // JSON: sdpMid/sdpMLineIndex/candidate
    val fileId: String = "",      // صورة/ملف بيتنقل مباشرة بين الموبايلين
    val fileName: String = "",
    val fileSize: Long = 0L,
    val fileMime: String = "",
    val pending: Boolean = false, // لسه ما وصلتش للسيرفر
    val hidden: Boolean = false,  // ابن مسح رسالته: مخفية عن الأولاد وظاهرة للأهل
)

/** مؤشرات "اتشافت" و"اتسمع" لفرد واحد. seen: معرّف المحادثة ← وقت آخر رسالة شافها. */
data class Receipt(
    val seen: Map<String, Long> = emptyMap(),
    val heard: Set<String> = emptySet(),
    val actThread: String = "", // بيكتب/بيسجّل في أنهي محادثة
    val actKind: String = "",   // "typing" | "recording" | ""
    val actAt: Long = 0L,
)

data class PhraseSettings(val lines: List<String> = emptyList(), val days: Int = 1)

data class LiveActivity(val thread: String, val kind: String)

fun threadId(a: String, b: String): String =
    if (a == "all" || b == "all") "all" else listOf(a, b).sorted().joinToString("_")

/** معرّف المحادثة اللي الرسالة تخصها (null = مش جزء من أي شات، زي رسائل "للأهل"). */
fun FamilyEvent.thread(): String? = when (to) {
    "all" -> "all"
    "parents" -> null
    else -> threadId(from, to)
}

/**
 * الأهل بيشوفوا موقع الكل. الأطفال ما بيشوفوش موقع الأهل إلا لو الأب/الأم بعت موقعه
 * في رسالة (آخر 24 ساعة). ملحوظة: ده فلتر جوه التطبيق.
 */
fun List<Member>.visibleTo(me: Member, events: List<FamilyEvent>, now: Long = System.currentTimeMillis()): List<Member> {
    if (me.isParent) return this
    return map { m ->
        if (!m.isParent || m.id == me.id) m
        else {
            val shared = events.lastOrNull {
                it.from == m.id && it.lat != null && it.lng != null &&
                    (it.to == "all" || it.to == me.id) && now - it.ts < 24 * 3600_000L
            }
            if (shared != null) m.copy(lat = shared.lat, lng = shared.lng, acc = null, locTime = shared.ts)
            else m.copy(lat = null, lng = null, acc = null, locTime = 0L)
        }
    }
}
