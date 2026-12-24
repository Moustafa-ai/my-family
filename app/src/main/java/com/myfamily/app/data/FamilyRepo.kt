package com.myfamily.app.data

import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentChange
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.SetOptions
import com.myfamily.app.Crypto
import org.json.JSONObject
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

object FamilyRepo {
    const val EMAIL = "family@my-family.app"
    private const val TAG = "FamilyRepo"

    private val db: FirebaseFirestore get() = FirebaseFirestore.getInstance()
    private val auth: FirebaseAuth get() = FirebaseAuth.getInstance()

    val signedIn: Boolean get() = auth.currentUser != null

    suspend fun createFamily(code: String) {
        auth.createUserWithEmailAndPassword(EMAIL, code).await()
    }

    suspend fun joinFamily(code: String) {
        auth.signInWithEmailAndPassword(EMAIL, code).await()
    }

    fun signOut() = auth.signOut()

    // ---------- Members ----------
    private fun DocumentSnapshot.toMember(): Member? {
        val n = getString("name") ?: return null
        var lat = getDouble("lat")
        var lng = getDouble("lng")
        var acc = getDouble("acc")?.toFloat()
        var locTime = getLong("locTime") ?: 0L
        val enc = getString("enc")
        if (enc != null) {
            val p = Crypto.decrypt(enc)
            if (p != null) {
                try {
                    val j = JSONObject(p)
                    lat = j.getDouble("lat")
                    lng = j.getDouble("lng")
                    acc = j.optDouble("acc").let { if (it.isNaN()) null else it.toFloat() }
                    locTime = j.optLong("t", 0L)
                } catch (_: Exception) {
                }
            } else {
                lat = null; lng = null; acc = null
            }
        }
        return Member(
            id = id,
            name = n,
            role = getString("role") ?: "child",
            emoji = getString("emoji") ?: "🙂",
            color = getLong("color") ?: 0xFF6C4DFF,
            lat = lat,
            lng = lng,
            acc = acc,
            locTime = locTime,
            battery = (getLong("battery") ?: -1L).toInt(),
            lastSeen = getLong("lastSeen") ?: 0L,
            admin = getBoolean("admin") ?: false,
            ringerMode = (getLong("ringerMode") ?: -1L).toInt(),
            charging = getBoolean("charging") ?: false,
            model = getString("model") ?: "",
            androidVer = getString("androidVer") ?: "",
            screenOnAt = getLong("screenOnAt") ?: 0L,
            screenOn = getBoolean("screenOn") ?: true,
        )
    }

    fun membersFlow(): Flow<List<Member>> = callbackFlow {
        val reg = db.collection("members").addSnapshotListener { s, e ->
            if (e != null) { Log.w(TAG, "members listener", e); return@addSnapshotListener }
            if (s == null) return@addSnapshotListener
            if (s.metadata.isFromCache && s.isEmpty) return@addSnapshotListener
            val list = s.documents.mapNotNull { it.toMember() }
                .sortedWith(compareBy<Member>({ !it.isParent }, { it.name }))
            trySend(list)
        }
        awaitClose { reg.remove() }
    }

    fun addMember(m: Member) {
        val data = hashMapOf<String, Any>(
            "name" to m.name, "role" to m.role, "emoji" to m.emoji, "color" to m.color,
            "lastSeen" to 0L, "battery" to -1L, "admin" to m.admin,
        )
        db.collection("members").document(m.id).set(data)
    }

    fun newMemberId(): String = db.collection("members").document().id

    /** بيخلّي toId هو الأدمن، ويشيل الصلاحية من fromId لو موجود (في عملية واحدة). */
    fun setAdmin(toId: String, fromId: String? = null) {
        val batch = db.batch()
        batch.update(db.collection("members").document(toId), "admin", true)
        if (fromId != null) batch.update(db.collection("members").document(fromId), "admin", false)
        batch.commit().addOnFailureListener { Log.w(TAG, "setAdmin failed", it) }
    }

    fun deleteMember(id: String) {
        db.collection("members").document(id).delete()
    }

    fun updateLocation(id: String, lat: Double, lng: Double, acc: Float, locTime: Long, battery: Int) {
        val payload = JSONObject().put("lat", lat).put("lng", lng).put("acc", acc.toDouble()).put("t", locTime).toString()
        val enc = Crypto.encrypt(payload)
        val data = hashMapOf<String, Any>("battery" to battery.toLong(), "lastSeen" to System.currentTimeMillis())
        if (enc != null) {
            data["enc"] = enc
            // امسح أي موقع قديم مكتوب بدون تشفير
            data["lat"] = FieldValue.delete()
            data["lng"] = FieldValue.delete()
            data["acc"] = FieldValue.delete()
            data["locTime"] = FieldValue.delete()
        } else {
            data["lat"] = lat; data["lng"] = lng; data["acc"] = acc.toDouble(); data["locTime"] = locTime
        }
        db.collection("members").document(id).update(data)
            .addOnFailureListener { Log.w(TAG, "updateLocation failed", it) }
    }

    fun heartbeat(id: String, battery: Int) {
        db.collection("members").document(id).update(
            mapOf("battery" to battery.toLong(), "lastSeen" to System.currentTimeMillis())
        ).addOnFailureListener { Log.w(TAG, "heartbeat failed", it) }
    }

    /** بيانات الجهاز: الصوت، الشحن، نوع الجهاز، وقت فتح الشاشة. بتتبعت كل كام دقيقة وعند تغيير الشاشة. */
    fun updateDeviceStatus(
        id: String, ringerMode: Int, charging: Boolean, model: String, androidVer: String,
        screenOnAt: Long, screenOn: Boolean,
    ) {
        db.collection("members").document(id).update(
            mapOf(
                "ringerMode" to ringerMode.toLong(), "charging" to charging, "model" to model,
                "androidVer" to androidVer, "screenOnAt" to screenOnAt, "screenOn" to screenOn,
            )
        ).addOnFailureListener { Log.w(TAG, "updateDeviceStatus failed", it) }
    }

    // ---------- Events ----------
    private fun DocumentSnapshot.toEvent(): FamilyEvent? {
        val ts = getLong("ts") ?: return null
        val del = getBoolean("del") ?: false
        if (del) {
            return FamilyEvent(
                id = id, type = getString("type") ?: "msg", from = getString("from") ?: "",
                fromName = getString("fromName") ?: "", to = getString("to") ?: "all",
                text = "🗑️ الرسالة اتمسحت", ts = ts, deleted = true, fileId = getString("fid") ?: "",
            )
        }
        var text = getString("text") ?: ""
        var lat = getDouble("lat")
        var lng = getDouble("lng")
        var voice: String? = null
        var dur = 0
        var callId = ""
        var sdp: String? = null
        var sdpType: String? = null
        var ice: String? = null
        var fileId = ""
        var fileName = ""
        var fileSize = 0L
        var fileMime = ""
        val enc = getString("enc")
        if (enc != null) {
            val p = Crypto.decrypt(enc)
            if (p != null) {
                try {
                    val j = JSONObject(p)
                    text = j.optString("t", "")
                    lat = if (j.has("la")) j.getDouble("la") else null
                    lng = if (j.has("ln")) j.getDouble("ln") else null
                    if (j.has("v")) voice = j.getString("v")
                    dur = j.optInt("d", 0)
                    callId = j.optString("cid", "")
                    if (j.has("sdp")) sdp = j.getString("sdp")
                    if (j.has("sdpt")) sdpType = j.getString("sdpt")
                    if (j.has("ice")) ice = j.getString("ice")
                    fileId = j.optString("fid", "")
                    fileName = j.optString("fn", "")
                    fileSize = j.optLong("fs", 0L)
                    fileMime = j.optString("fm", "")
                } catch (_: Exception) {
                }
            } else {
                text = "🔒 رسالة مشفرة"
            }
        }
        return FamilyEvent(
            id = id,
            type = getString("type") ?: "msg",
            from = getString("from") ?: "",
            fromName = getString("fromName") ?: "",
            to = getString("to") ?: "all",
            text = text,
            lat = lat,
            lng = lng,
            ts = ts,
            voice = voice,
            durationSec = dur,
            callId = callId,
            sdp = sdp,
            sdpType = sdpType,
            ice = ice,
            fileId = fileId, fileName = fileName, fileSize = fileSize, fileMime = fileMime,
            pending = metadata.hasPendingWrites(),
            hidden = getBoolean("hid") ?: false,
        )
    }

    /** كل الأحداث من وقت معيّن (للشاشة). */
    fun eventsFlow(since: Long): Flow<List<FamilyEvent>> = callbackFlow {
        val reg = db.collection("events").whereGreaterThan("ts", since).orderBy("ts")
            .addSnapshotListener(MetadataChanges.INCLUDE) { s, e ->
                if (e != null) { Log.w(TAG, "events listener", e); return@addSnapshotListener }
                if (s == null) return@addSnapshotListener
                trySend(s.documents.mapNotNull { it.toEvent() })
            }
        awaitClose { reg.remove() }
    }

    /** الأحداث الجديدة بس (للخدمة اللي بتعمل إشعارات). */
    fun newEvents(since: Long): Flow<FamilyEvent> = callbackFlow {
        val reg = db.collection("events").whereGreaterThan("ts", since).orderBy("ts")
            .addSnapshotListener { s, e ->
                if (e != null) { Log.w(TAG, "newEvents listener", e); return@addSnapshotListener }
                if (s == null) return@addSnapshotListener
                for (c in s.documentChanges) {
                    if (c.type == DocumentChange.Type.ADDED) c.document.toEvent()?.let { trySend(it) }
                }
            }
        awaitClose { reg.remove() }
    }

    fun send(ev: FamilyEvent) {
        val data = hashMapOf<String, Any>(
            "type" to ev.type, "from" to ev.from, "fromName" to ev.fromName, "to" to ev.to, "ts" to ev.ts,
        )
        val payload = JSONObject().put("t", ev.text)
        ev.lat?.let { payload.put("la", it) }
        ev.lng?.let { payload.put("ln", it) }
        ev.voice?.let { payload.put("v", it) }
        if (ev.durationSec > 0) payload.put("d", ev.durationSec)
        if (ev.callId.isNotEmpty()) payload.put("cid", ev.callId)
        ev.sdp?.let { payload.put("sdp", it) }
        ev.sdpType?.let { payload.put("sdpt", it) }
        ev.ice?.let { payload.put("ice", it) }
        if (ev.fileId.isNotEmpty()) {
            payload.put("fid", ev.fileId).put("fn", ev.fileName).put("fs", ev.fileSize).put("fm", ev.fileMime)
            data["fid"] = ev.fileId // معرّف عشوائي بس، عشان لو الرسالة اتمسحت الملف يتمسح
        }
        val enc = Crypto.encrypt(payload.toString())
        if (enc != null) {
            data["enc"] = enc
        } else if (ev.voice == null && ev.fileId.isEmpty()) {
            data["text"] = ev.text
            ev.lat?.let { data["lat"] = it }
            ev.lng?.let { data["lng"] = it }
        } else {
            return // مفيش مفتاح تشفير دلوقتي؛ أمان الصوت أهم من إرساله بالغلط من غير تشفير
        }
        db.collection("events").add(data).addOnFailureListener { Log.w(TAG, "send failed", it) }
    }

    // ---------- اتشافت / اتسمع ----------
    fun receiptsFlow(): Flow<Map<String, Receipt>> = callbackFlow {
        val reg = db.collection("receipts").addSnapshotListener { s, e ->
            if (e != null) { Log.w(TAG, "receipts listener", e); return@addSnapshotListener }
            if (s == null) return@addSnapshotListener
            trySend(s.documents.associate { d ->
                val seen = (d.get("seen") as? Map<*, *>).orEmpty().entries
                    .associate { (k, v) -> k.toString() to ((v as? Number)?.toLong() ?: 0L) }
                val heard = (d.get("heard") as? Map<*, *>).orEmpty().keys.map { it.toString() }.toSet()
                val act = (d.get("act") as? Map<*, *>).orEmpty()
                d.id to Receipt(
                    seen, heard,
                    actThread = act["t"]?.toString() ?: "",
                    actKind = act["k"]?.toString() ?: "",
                    actAt = (act["at"] as? Number)?.toLong() ?: 0L,
                )
            })
        }
        awaitClose { reg.remove() }
    }

    fun markSeen(me: String, thread: String, ts: Long) {
        db.collection("receipts").document(me)
            .set(mapOf("seen" to mapOf(thread to ts)), SetOptions.merge())
            .addOnFailureListener { Log.w(TAG, "markSeen failed", it) }
    }

    fun markHeard(me: String, eventId: String) {
        db.collection("receipts").document(me)
            .set(mapOf("heard" to mapOf(eventId to true)), SetOptions.merge())
            .addOnFailureListener { Log.w(TAG, "markHeard failed", it) }
    }

    // ---------- الجملة اللي تحت الاسم ----------
    fun phrasesFlow(): Flow<PhraseSettings> = callbackFlow {
        val reg = db.collection("config").document("phrases").addSnapshotListener { d, e ->
            if (e != null) { Log.w(TAG, "phrases listener", e); return@addSnapshotListener }
            val lines = (d?.get("lines") as? List<*>).orEmpty().map { it.toString() }
            trySend(PhraseSettings(lines, (d?.getLong("days") ?: 1L).toInt()))
        }
        awaitClose { reg.remove() }
    }

    fun savePhrases(s: PhraseSettings) {
        db.collection("config").document("phrases").set(mapOf("lines" to s.lines, "days" to s.days.toLong()))
            .addOnFailureListener { Log.w(TAG, "savePhrases failed", it) }
    }

    fun setActivity(me: String, thread: String, kind: String) {
        db.collection("receipts").document(me)
            .set(mapOf("act" to mapOf("t" to thread, "k" to kind, "at" to System.currentTimeMillis())), SetOptions.merge())
            .addOnFailureListener { Log.w(TAG, "setActivity failed", it) }
    }

    /** ابن بيمسح رسالته: بتختفي عند الأولاد وتفضل ظاهرة للأهل. */
    fun hideEvent(id: String) {
        db.collection("events").document(id).update("hid", true)
            .addOnFailureListener { Log.w(TAG, "hideEvent failed", it) }
    }

    /** مسح شفاف: بيشيل المحتوى فعلياً ويسيب علامة "اتمسحت" يشوفها الكل، زي واتساب بالظبط. */
    fun deleteEvent(id: String) {
        db.collection("events").document(id).update(
            mapOf(
                "del" to true,
                "enc" to FieldValue.delete(),
                "text" to FieldValue.delete(),
                "lat" to FieldValue.delete(),
                "lng" to FieldValue.delete(),
            )
        ).addOnFailureListener { Log.w(TAG, "deleteEvent failed", it) }
    }
}
