package com.myfamily.app

import android.content.Context
import android.util.Base64
import com.myfamily.app.data.Prefs
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * تشفير الرسائل والمواقع قبل ما تروح Firebase (AES-256-GCM).
 * المفتاح بيتولّد على الجهاز من كود العيلة (PBKDF2)، ومبيتبعتش لأي سيرفر.
 */
object Crypto {
    private lateinit var app: Context
    private var key: SecretKeySpec? = null
    private var keyFor: String = ""

    fun init(c: Context) { app = c.applicationContext }

    @Synchronized
    private fun key(): SecretKeySpec? {
        val code = Prefs.code(app)
        if (code.isEmpty()) return null
        if (key == null || keyFor != code) {
            val spec = PBEKeySpec(code.toCharArray(), "my-family-e2e-v1".toByteArray(), 60_000, 256)
            val raw = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            key = SecretKeySpec(raw, "AES")
            keyFor = code
        }
        return key
    }

    /** بيحسب المفتاح مقدماً عشان أول رسالة ما تتأخرش. */
    fun warm() { try { key() } catch (_: Exception) {} }

    fun encrypt(plain: String): String? = try {
        val k = key() ?: return null
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, k, GCMParameterSpec(128, iv))
        Base64.encodeToString(iv + c.doFinal(plain.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
    } catch (e: Exception) {
        null
    }

    fun decrypt(b64: String): String? = try {
        val k = key() ?: return null
        val all = Base64.decode(b64, Base64.NO_WRAP)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, k, GCMParameterSpec(128, all.copyOfRange(0, 12)))
        String(c.doFinal(all, 12, all.size - 12), Charsets.UTF_8)
    } catch (e: Exception) {
        null
    }
}
