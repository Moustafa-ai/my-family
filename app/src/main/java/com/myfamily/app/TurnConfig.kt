package com.myfamily.app

import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import org.webrtc.PeerConnection
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * إعدادات سيرفر التحويل (Metered). الأدمن بيكتبها مرة واحدة، وبتتحفظ مشفّرة في Firestore
 * عشان توصل لكل الأجهزة، ومش مكتوبة في الكود ولا في الـAPK.
 */
object TurnConfig {
    private val doc get() = FirebaseFirestore.getInstance().collection("config").document("turn")
    private var cache: List<PeerConnection.IceServer>? = null
    private var cachedAt = 0L

    /** بيقبل "name" أو "name.metered.live" أو الرابط كامل. null لو مش عنوان Metered. */
    fun cleanHost(input: String): String? {
        var h = input.trim().lowercase().removePrefix("https://").removePrefix("http://").substringBefore('/')
        if (h.isNotEmpty() && !h.contains('.')) h = "$h.metered.live"
        return if (Regex("[a-z0-9-]+\\.metered\\.live").matches(h)) h else null
    }

    fun save(host: String, key: String, done: (Boolean) -> Unit) {
        val enc = Crypto.encrypt(JSONObject().put("host", host).put("key", key.trim()).toString())
        if (enc == null) { done(false); return }
        cache = null
        doc.set(mapOf("enc" to enc))
            .addOnSuccessListener { done(true) }
            .addOnFailureListener { done(false) }
    }

    private suspend fun load(): Pair<String, String>? = try {
        doc.get().await().getString("enc")?.let { Crypto.decrypt(it) }?.let {
            val j = JSONObject(it)
            j.getString("host") to j.getString("key")
        }
    } catch (e: Exception) {
        null
    }

    suspend fun isSet(): Boolean = withTimeoutOrNull(8_000) { load() } != null

    /** بيجيب عناوين السيرفر من Metered. بيرمي خطأ برسالة مفهومة لو فشل. */
    suspend fun fetch(): List<PeerConnection.IceServer> {
        cache?.let { if (System.currentTimeMillis() - cachedAt < 30 * 60_000L) return it }
        val (host, key) = withTimeoutOrNull(8_000) { load() } ?: error("لسه مفيش سيرفر تحويل متسجل")
        val body = withContext(Dispatchers.IO) {
            val url = URL("https://$host/api/v1/turn/credentials?apiKey=" + URLEncoder.encode(key, "UTF-8"))
            val c = try {
                url.openConnection() as HttpURLConnection
            } catch (e: Exception) {
                error("مقدرتش أوصل لـ Metered")
            }
            c.connectTimeout = 8_000
            c.readTimeout = 8_000
            // رسايل الأخطاء ما فيهاش الرابط عشان المفتاح ما يظهرش على الشاشة
            val code = try { c.responseCode } catch (e: Exception) { error("مفيش اتصال بـ Metered") }
            if (code != 200) error("Metered رفض الطلب ($code) — اتأكد من الاسم والمفتاح")
            try { c.inputStream.bufferedReader().use { it.readText() } } catch (e: Exception) { error("الرد ما وصلش كامل") }
        }
        val list = try {
            val a = JSONArray(body)
            (0 until a.length()).map { i ->
                val o = a.getJSONObject(i)
                PeerConnection.IceServer.builder(o.getString("urls"))
                    .setUsername(o.optString("username"))
                    .setPassword(o.optString("credential"))
                    .createIceServer()
            }
        } catch (e: Exception) {
            error("رد Metered مش مفهوم")
        }
        cache = list
        cachedAt = System.currentTimeMillis()
        return list
    }
}
