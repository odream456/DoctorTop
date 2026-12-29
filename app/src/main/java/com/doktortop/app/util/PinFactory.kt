package com.doktortop.app.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable

/** Draws a clean HealthTech map pin with verified walk-in doctor count. */
object PinFactory {
    fun create(context: Context, count: Int, acceptingWalkIns: Boolean, clinicOpen: Boolean): Drawable {
        val d = context.resources.displayMetrics.density
        val w = (46 * d).toInt()
        val h = (60 * d).toInt()
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)

        val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        fill.color = when {
            acceptingWalkIns -> Color.parseColor("#0E7C7B") // Medical Teal: ready for walk-ins
            clinicOpen -> Color.parseColor("#0F2942")       // Deep Navy: clinic open
            else -> Color.parseColor("#64748B")             // Neutral slate: closed/unconfirmed
        }

        val r = w / 2f - 3 * d
        val cx = w / 2f
        val cy = r + 3 * d

        val tip = Path()
        tip.moveTo(cx - r * 0.78f, cy + r * 0.6f)
        tip.lineTo(cx, h - 2 * d)
        tip.lineTo(cx + r * 0.78f, cy + r * 0.6f)
        tip.close()
        c.drawPath(tip, fill)
        c.drawCircle(cx, cy, r, fill)

        val ring = Paint(Paint.ANTI_ALIAS_FLAG)
        ring.style = Paint.Style.STROKE
        ring.strokeWidth = 3 * d
        ring.color = Color.WHITE
        c.drawCircle(cx, cy, r, ring)

        val text = Paint(Paint.ANTI_ALIAS_FLAG)
        text.color = Color.WHITE
        text.textSize = r * 1.15f
        text.typeface = Typeface.DEFAULT_BOLD
        text.textAlign = Paint.Align.CENTER
        val ty = cy - (text.descent() + text.ascent()) / 2f
        c.drawText(count.toString(), cx, ty, text)

        return BitmapDrawable(context.resources, bmp)
    }
}
