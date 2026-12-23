package com.myfamily.app

import android.content.Context
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * بيسجّل أي كراش في ملف محلي، وبيوريه للمستخدم أول ما يفتح التطبيق تاني،
 * مع زرار نسخ، عشان نقدر نشخّص المشكلة من غير ما نحتاج نوصل للموبايل نفسه.
 */
object CrashReporter {
    private const val FILE_NAME = "last_crash.txt"

    fun install(ctx: Context) {
        val appCtx = ctx.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, ex ->
            try {
                val sw = StringWriter()
                ex.printStackTrace(PrintWriter(sw))
                val version = try {
                    appCtx.packageManager.getPackageInfo(appCtx.packageName, 0).versionName ?: "?"
                } catch (_: Exception) { "?" }
                val text = buildString {
                    appendLine(SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date()))
                    appendLine("الجهاز: ${Build.MANUFACTURER} ${Build.MODEL} — أندرويد ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
                    appendLine("نسخة My Family: $version")
                    appendLine()
                    append(sw.toString())
                }
                File(appCtx.filesDir, FILE_NAME).writeText(text)
            } catch (_: Throwable) {
            }
            previous?.uncaughtException(thread, ex)
        }
    }

    fun lastCrash(ctx: Context): String? {
        val f = File(ctx.applicationContext.filesDir, FILE_NAME)
        return if (f.exists()) f.readText() else null
    }

    fun clear(ctx: Context) {
        File(ctx.applicationContext.filesDir, FILE_NAME).delete()
    }
}
