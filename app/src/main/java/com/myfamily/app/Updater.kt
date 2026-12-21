package com.myfamily.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** تحديث من جوه التطبيق: بيقرا آخر Release من GitHub، وينزّل الـ APK، ويفتح شاشة التثبيت. */
object Updater {
    private const val REPO = "Moustafa-ai/my-family"

    data class Info(val version: Int, val name: String, val url: String)

    @Suppress("DEPRECATION")
    fun currentVersion(c: Context): Int = try {
        val pi = c.packageManager.getPackageInfo(c.packageName, 0)
        if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode.toInt() else pi.versionCode
    } catch (e: Exception) {
        0
    }

    /** null = أنت على آخر نسخة. بيرمي Exception لو فشل الاتصال. */
    suspend fun check(c: Context): Info? = withContext(Dispatchers.IO) {
        val con = URL("https://api.github.com/repos/$REPO/releases/latest").openConnection() as HttpURLConnection
        con.connectTimeout = 15_000
        con.readTimeout = 15_000
        con.setRequestProperty("Accept", "application/vnd.github+json")
        try {
            when (con.responseCode) {
                200 -> {}
                404 -> throw IllegalStateException("مش لاقي إصدارات. اتأكد إن الريبو public وفيه Release.")
                else -> throw IllegalStateException("GitHub رد بـ ${con.responseCode}")
            }
            val j = JSONObject(con.inputStream.bufferedReader().readText())
            val v = j.getString("tag_name").trim().removePrefix("v").toIntOrNull()
            val assets = j.getJSONArray("assets")
            var url: String? = null
            for (i in 0 until assets.length()) {
                val a = assets.getJSONObject(i)
                if (a.getString("name").endsWith(".apk")) {
                    url = a.getString("browser_download_url")
                    break
                }
            }
            if (v == null || url == null || v <= currentVersion(c)) null
            else Info(v, j.optString("name"), url)
        } finally {
            con.disconnect()
        }
    }

    suspend fun download(c: Context, info: Info, onProgress: (Int) -> Unit): File = withContext(Dispatchers.IO) {
        val dir = File(c.cacheDir, "updates")
        dir.mkdirs()
        dir.listFiles()?.forEach { it.delete() }
        val f = File(dir, "MyFamily-v${info.version}.apk")
        val con = URL(info.url).openConnection() as HttpURLConnection
        con.connectTimeout = 20_000
        con.readTimeout = 30_000
        con.instanceFollowRedirects = true
        try {
            if (con.responseCode != 200) throw IllegalStateException("فشل التنزيل (${con.responseCode})")
            val total = con.contentLengthLong
            con.inputStream.use { ins ->
                f.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    var last = -1
                    while (true) {
                        val n = ins.read(buf)
                        if (n <= 0) break
                        out.write(buf, 0, n)
                        done += n
                        if (total > 0) {
                            val p = (done * 100 / total).toInt()
                            if (p != last) {
                                last = p
                                withContext(Dispatchers.Main) { onProgress(p) }
                            }
                        }
                    }
                }
            }
        } finally {
            con.disconnect()
        }
        f
    }

    /** true = فتحنا شاشة التثبيت. false = لازم المستخدم يسمح للتطبيق الأول. */
    fun install(c: Context, f: File): Boolean {
        if (!c.packageManager.canRequestPackageInstalls()) {
            c.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${c.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            return false
        }
        val uri = FileProvider.getUriForFile(c, "${c.packageName}.fileprovider", f)
        c.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        return true
    }
}
