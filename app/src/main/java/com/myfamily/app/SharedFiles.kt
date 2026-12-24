package com.myfamily.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import java.io.File
import java.util.UUID

/**
 * الصور والملفات المتبادلة، محفوظة على الموبايل بس: shared/<fileId>/<name>.
 * ".to" = مين مسموح ياخد الملف مني. ".want" = ملف لسه محتاج أنزّله.
 */
object SharedFiles {
    const val MAX_BYTES = 15L * 1024 * 1024
    private val ID_RE = Regex("[0-9a-fA-F-]{36}")

    data class Info(val id: String, val name: String, val size: Long, val mime: String)

    fun validId(id: String) = ID_RE.matches(id)

    fun root(ctx: Context) = File(ctx.filesDir, "shared")
    fun dir(ctx: Context, id: String) = File(root(ctx), id)

    fun safeName(name: String): String {
        val n = name.replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001F]"), "_").trim().takeLast(80)
        return if (n.isEmpty() || n.startsWith(".")) "file$n" else n
    }

    fun file(ctx: Context, id: String, name: String) = File(dir(ctx, id), safeName(name))

    /** بينسخ اللي المستخدم اختاره (الصور بتتصغر)، وبيرجع بياناته. بيرمي خطأ برسالة مفهومة. */
    fun import(ctx: Context, uri: Uri, image: Boolean, to: String): Info {
        val id = UUID.randomUUID().toString()
        val d = dir(ctx, id).apply { mkdirs() }
        try {
            val out: File
            val mime: String
            if (image) {
                out = File(d, "photo_${System.currentTimeMillis()}.jpg")
                mime = "image/jpeg"
                val bmp = decode(ctx, uri) ?: error("مقدرتش أفتح الصورة")
                out.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 82, it) }
            } else {
                out = File(d, safeName(displayName(ctx, uri)))
                mime = ctx.contentResolver.getType(uri) ?: "application/octet-stream"
                (ctx.contentResolver.openInputStream(uri) ?: error("مقدرتش أفتح الملف")).use { input ->
                    out.outputStream().use { o ->
                        val buf = ByteArray(64 * 1024)
                        var total = 0L
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            total += n
                            if (total > MAX_BYTES) error("الملف أكبر من 15 ميجا")
                            o.write(buf, 0, n)
                        }
                    }
                }
            }
            if (out.length() == 0L) error("الملف فاضي")
            File(d, ".to").writeText(to)
            return Info(id, out.name, out.length(), mime)
        } catch (e: Throwable) {
            d.deleteRecursively()
            throw e
        }
    }

    private fun displayName(ctx: Context, uri: Uri): String = try {
        ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        } ?: "file.pdf"
    } catch (e: Exception) {
        "file.pdf"
    }

    private fun decode(ctx: Context, uri: Uri): Bitmap? = if (Build.VERSION.SDK_INT >= 28) {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(ctx.contentResolver, uri)) { dec, info, _ ->
            dec.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val big = maxOf(info.size.width, info.size.height)
            if (big > 1600) {
                dec.setTargetSize(info.size.width * 1600 / big, info.size.height * 1600 / big)
            }
        }
    } else {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
        o.inSampleSize = (maxOf(o.outWidth, o.outHeight) / 1600).coerceAtLeast(1)
        o.inJustDecodeBounds = false
        ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
    }

    fun thumbnail(f: File): Bitmap? = try {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.absolutePath, o)
        o.inSampleSize = (maxOf(o.outWidth, o.outHeight) / 700).coerceAtLeast(1)
        o.inJustDecodeBounds = false
        BitmapFactory.decodeFile(f.absolutePath, o)
    } catch (e: Exception) {
        null
    }

    fun open(ctx: Context, f: File, mime: String) {
        try {
            val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", f)
            ctx.startActivity(
                Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (e: Exception) {
            toast(ctx, "مفيش تطبيق على الموبايل بيفتح الملف ده")
        }
    }

    fun remove(ctx: Context, id: String) {
        if (validId(id)) dir(ctx, id).deleteRecursively()
    }
}
