package com.myfamily.app.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import com.myfamily.app.data.Member

/** بيرسم أيقونة الشخص على الخريطة: اسمه + دايرة فيها الإيموجي + سهم صغير. */
object MarkerIcons {
    private val cache = HashMap<String, Bitmap>()

    fun get(ctx: Context, m: Member): Bitmap =
        cache.getOrPut("${m.emoji}|${m.name}|${m.color}") { make(ctx, m) }

    private fun make(ctx: Context, m: Member): Bitmap {
        val d = ctx.resources.displayMetrics.density
        val color = m.color.toInt()

        val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 13 * d
            typeface = Typeface.DEFAULT_BOLD
            this.color = color
            textAlign = Paint.Align.CENTER
        }
        val tw = label.measureText(m.name)
        val pillW = tw + 20 * d
        val pillH = 24 * d
        val circle = 52 * d
        val tip = 9 * d
        val pad = 5 * d
        val gap = 4 * d

        val w = maxOf(pillW, circle) + 2 * pad
        val h = pillH + gap + circle + tip + 2 * pad
        val bmp = Bitmap.createBitmap(w.toInt() + 1, h.toInt() + 1, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val cx = w / 2

        val white = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = Color.WHITE
            setShadowLayer(3 * d, 0f, 1 * d, 0x55000000)
        }
        // الاسم
        c.drawRoundRect(RectF(cx - pillW / 2, pad, cx + pillW / 2, pad + pillH), pillH / 2, pillH / 2, white)
        c.drawText(m.name, cx, pad + pillH / 2 - (label.descent() + label.ascent()) / 2, label)

        // الدايرة
        val cy = pad + pillH + gap + circle / 2
        c.drawCircle(cx, cy, circle / 2 - 2 * d, white)
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3.5f * d
            this.color = color
        }
        c.drawCircle(cx, cy, circle / 2 - 2 * d, stroke)

        val emoji = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 26 * d
            textAlign = Paint.Align.CENTER
        }
        c.drawText(m.emoji, cx, cy - (emoji.descent() + emoji.ascent()) / 2, emoji)

        // السهم
        val tri = Path().apply {
            moveTo(cx - 8 * d, cy + circle / 2 - 5 * d)
            lineTo(cx, cy + circle / 2 + tip)
            lineTo(cx + 8 * d, cy + circle / 2 - 5 * d)
            close()
        }
        c.drawPath(tri, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color })
        return bmp
    }
}
