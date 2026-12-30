package com.doktortop.app.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import com.doktortop.app.R
import com.doktortop.app.demo.AccessMapClinicMatch
import com.doktortop.app.demo.DemoLocalizer
import kotlin.math.hypot

/**
 * 100% Offline Illustrative Schematic Map for DoctorTop AccessMap (Demo Sandbox).
 * Uses local Android Canvas drawing only — ZERO external map tiles, ZERO network requests, ZERO GPS.
 */
class OfflineSchematicMapView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var items: List<AccessMapClinicMatch> = emptyList()
    private var selectedClinicId: String? = null
    var onClinicSelected: ((AccessMapClinicMatch) -> Unit)? = null

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#EAF2F6") }
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#D4E2EA")
        strokeWidth = 2f
    }
    private val roadPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FFFFFF")
        strokeWidth = 10f
    }
    private val pinGreen = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#157F3D") }
    private val pinAmber = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#B45309") }
    private val pinRed = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#B91C1C") }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#0F2942")
        style = Paint.Style.STROKE
        strokeWidth = 5f
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#102437")
        textSize = 28f
        isFakeBoldText = true
    }
    private val labelBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#E6FFFFFF") }
    private val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#92400E")
        textSize = 24f
        isFakeBoldText = true
    }
    private val pinNumPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 26f
        isFakeBoldText = true
        textAlign = Paint.Align.CENTER
    }

    fun setClinics(matches: List<AccessMapClinicMatch>, selectedId: String?) {
        items = matches
        selectedClinicId = selectedId
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        canvas.drawRoundRect(RectF(0f, 0f, w, h), 28f, 28f, bgPaint)

        // Schematic offline grid
        val cols = 6
        val rows = 4
        for (i in 1 until cols) {
            val x = w * i / cols
            canvas.drawLine(x, 0f, x, h, gridPaint)
        }
        for (j in 1 until rows) {
            val y = h * j / rows
            canvas.drawLine(0f, y, w, y, gridPaint)
        }

        // Schematic illustrative avenues
        canvas.drawLine(0f, h * 0.48f, w, h * 0.48f, roadPaint)
        canvas.drawLine(w * 0.46f, 0f, w * 0.46f, h, roadPaint)

        // Watermark (localized)
        canvas.drawText(context.getString(R.string.accessmap_schematic_watermark), 24f, 38f, badgePaint)

        // Draw clinic nodes
        items.forEachIndexed { idx, match ->
            val cx = (0.10f + match.clinic.schematicX.coerceIn(0f, 1f) * 0.80f) * w
            val cy = (0.18f + match.clinic.schematicY.coerceIn(0f, 1f) * 0.68f) * h
            val radius = if (match.clinic.id == selectedClinicId) 28f else 22f
            val fill = when {
                match.fullyMatchesSelected -> pinGreen
                match.unavailableFeatures.isNotEmpty() -> pinRed
                else -> pinAmber
            }
            canvas.drawCircle(cx, cy, radius, fill)
            if (match.clinic.id == selectedClinicId) {
                canvas.drawCircle(cx, cy, radius + 5f, ringPaint)
            }
            canvas.drawText("${idx + 1}", cx, cy + 9f, pinNumPaint)

            val localizedName = DemoLocalizer.clinicName(context, match.clinic)
            val shortName = localizedName.removePrefix("Demo ").removePrefix("Демо ").take(18)
            val tw = textPaint.measureText(shortName)
            val lx = (cx - tw / 2f).coerceIn(12f, (w - tw - 16f).coerceAtLeast(12f))
            val ly = (cy + radius + 30f).coerceAtMost(h - 14f)
            canvas.drawRoundRect(RectF(lx - 8f, ly - 26f, lx + tw + 8f, ly + 8f), 10f, 10f, labelBgPaint)
            canvas.drawText(shortName, lx, ly, textPaint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.action == MotionEvent.ACTION_UP) {
            val w = width.toFloat()
            val h = height.toFloat()
            var best: AccessMapClinicMatch? = null
            var bestDist = Float.MAX_VALUE
            items.forEach { match ->
                val cx = (0.10f + match.clinic.schematicX.coerceIn(0f, 1f) * 0.80f) * w
                val cy = (0.18f + match.clinic.schematicY.coerceIn(0f, 1f) * 0.68f) * h
                val dist = hypot(event.x - cx, event.y - cy)
                if (dist < 76f && dist < bestDist) {
                    bestDist = dist
                    best = match
                }
            }
            best?.let {
                selectedClinicId = it.clinic.id
                invalidate()
                onClinicSelected?.invoke(it)
                performClick()
                return true
            }
        }
        return true
    }

    override fun performClick(): Boolean = super.performClick()
}
