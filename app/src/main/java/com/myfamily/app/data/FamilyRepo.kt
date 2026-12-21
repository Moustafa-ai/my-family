package com.myfamily.app.data

import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentChange
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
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
        return Member(
            id = id,
            name = n,
            role = getString("role") ?: "child",
            emoji = getString("emoji") ?: "🙂",
            color = getLong("color") ?: 0xFF6C4DFF,
            lat = getDouble("lat"),
            lng = getDouble("lng"),
            acc = getDouble("acc")?.toFloat(),
            locTime = getLong("locTime") ?: 0L,
            battery = (getLong("battery") ?: -1L).toInt(),
            lastSeen = getLong("lastSeen") ?: 0L,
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
            "lastSeen" to 0L, "battery" to -1L,
        )
        db.collection("members").document(m.id).set(data)
    }

    fun newMemberId(): String = db.collection("members").document().id

    fun deleteMember(id: String) {
        db.collection("members").document(id).delete()
    }

    fun updateLocation(id: String, lat: Double, lng: Double, acc: Float, locTime: Long, battery: Int) {
        db.collection("members").document(id).update(
            mapOf(
                "lat" to lat, "lng" to lng, "acc" to acc.toDouble(), "locTime" to locTime,
                "battery" to battery.toLong(), "lastSeen" to System.currentTimeMillis(),
            )
        ).addOnFailureListener { Log.w(TAG, "updateLocation failed", it) }
    }

    fun heartbeat(id: String, battery: Int) {
        db.collection("members").document(id).update(
            mapOf("battery" to battery.toLong(), "lastSeen" to System.currentTimeMillis())
        ).addOnFailureListener { Log.w(TAG, "heartbeat failed", it) }
    }

    // ---------- Events ----------
    private fun DocumentSnapshot.toEvent(): FamilyEvent? {
        val ts = getLong("ts") ?: return null
        return FamilyEvent(
            id = id,
            type = getString("type") ?: "msg",
            from = getString("from") ?: "",
            fromName = getString("fromName") ?: "",
            to = getString("to") ?: "all",
            text = getString("text") ?: "",
            lat = getDouble("lat"),
            lng = getDouble("lng"),
            ts = ts,
        )
    }

    /** كل الأحداث من وقت معيّن (للشاشة). */
    fun eventsFlow(since: Long): Flow<List<FamilyEvent>> = callbackFlow {
        val reg = db.collection("events").whereGreaterThan("ts", since).orderBy("ts")
            .addSnapshotListener { s, e ->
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
            "type" to ev.type, "from" to ev.from, "fromName" to ev.fromName,
            "to" to ev.to, "text" to ev.text, "ts" to ev.ts,
        )
        ev.lat?.let { data["lat"] = it }
        ev.lng?.let { data["lng"] = it }
        db.collection("events").add(data).addOnFailureListener { Log.w(TAG, "send failed", it) }
    }
}
