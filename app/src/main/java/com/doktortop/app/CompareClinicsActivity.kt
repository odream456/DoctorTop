package com.doktortop.app

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.doktortop.app.data.ApiClient
import com.doktortop.app.data.ApiResult
import com.doktortop.app.data.ClinicComparisonItem
import com.doktortop.app.util.Geo
import com.doktortop.app.util.UiHelper
import com.doktortop.app.util.UserLocation
import com.google.android.material.button.MaterialButton

/**
 * DoctorTop 5.0 — Side-by-Side Clinic Comparison (up to 3 clinics).
 * Displays only real persisted data and marks unavailable fields honestly.
 */
class CompareClinicsActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_CLINIC_IDS = "clinic_ids"
    }

    private lateinit var progress: ProgressBar
    private lateinit var tvEmpty: TextView
    private lateinit var container: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_compare_clinics)

        findViewById<TextView>(R.id.tvBack).setOnClickListener { finish() }
        progress = findViewById(R.id.progressCompare)
        tvEmpty = findViewById(R.id.tvCompareEmpty)
        container = findViewById(R.id.compareColumnsContainer)

        val ids = intent.getStringArrayListExtra(EXTRA_CLINIC_IDS)?.take(3) ?: emptyList()
        if (ids.isEmpty()) {
            tvEmpty.visibility = View.VISIBLE
            return
        }
        loadComparison(ids)
    }

    private fun loadComparison(ids: List<String>) {
        progress.visibility = View.VISIBLE
        ApiClient.compareClinics(this, ids, UserLocation.lat, UserLocation.lng) { res ->
            if (isFinishing || isDestroyed) return@compareClinics
            progress.visibility = View.GONE
            when (res) {
                is ApiResult.Ok -> render(res.data)
                is ApiResult.Err -> {
                    tvEmpty.text = if (res.httpStatus == 404) getString(R.string.backend_upgrade_required) else res.message
                    tvEmpty.visibility = View.VISIBLE
                }
            }
        }
    }

    private fun render(items: List<ClinicComparisonItem>) {
        container.removeAllViews()
        if (items.isEmpty()) {
            tvEmpty.visibility = View.VISIBLE
            return
        }
        tvEmpty.visibility = View.GONE
        val colWidth = UiHelper.dp(this, 270)
        val margin = UiHelper.dp(this, 10)
        val pad = UiHelper.dp(this, 14)

        for (item in items) {
            val c = item.clinic
            val col = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(R.drawable.bg_big_card)
                setPadding(pad, pad, pad, pad)
                layoutParams = LinearLayout.LayoutParams(colWidth, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    marginEnd = margin
                }
            }

            fun addLine(label: String, value: String) {
                val tv = TextView(this).apply {
                    text = "$label:\n$value"
                    setTextColor(getColor(R.color.text_primary))
                    textSize = 13f
                    setPadding(0, UiHelper.dp(this@CompareClinicsActivity, 6), 0, 0)
                }
                col.addView(tv)
            }

            val title = TextView(this).apply {
                text = c.name
                setTextColor(getColor(R.color.heading_text))
                textSize = 16f
                setTypeface(null, android.graphics.Typeface.BOLD)
            }
            col.addView(title)

            addLine(getString(R.string.work_address), c.address)
            addLine(getString(R.string.clinic_pulse_title), UiHelper.pulseSummaryLines(this, c.effectivePulse()))
            addLine(getString(R.string.specialty), item.specialties.joinToString(", ").ifBlank { "—" })
            addLine(getString(R.string.tab_doctors), "${item.doctorsCount} (${item.verifiedOnSiteDoctorsCount} on-site)")
            addLine(getString(R.string.language), item.languages.joinToString(", ").ifBlank { "—" })
            addLine(getString(R.string.distance_label), c.distanceKm?.let { Geo.formatKm(it) } ?: "—")
            addLine(getString(R.string.fee_label), item.verifiedFeeRangeLabel ?: getString(R.string.pulse_unknown))
            addLine(getString(R.string.phone_label), item.contactPhone?.ifBlank { "—" } ?: "—")
            val fb = if (item.feedbackCount > 0 && item.feedbackAverage != null) {
                "★ ${item.feedbackAverage} (${item.feedbackCount})"
            } else "—"
            addLine(getString(R.string.reviews_title), fb)

            val btnOpen = MaterialButton(this).apply {
                setText(R.string.btn_view_clinic)
                isAllCaps = false
                textSize = 12f
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = UiHelper.dp(this@CompareClinicsActivity, 10)
                }
                setOnClickListener {
                    startActivity(Intent(this@CompareClinicsActivity, ClinicDetailActivity::class.java).putExtra(ClinicDetailActivity.EXTRA_CLINIC_ID, c.id))
                }
            }
            val btnDir = MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                setText(R.string.btn_directions)
                isAllCaps = false
                textSize = 12f
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = UiHelper.dp(this@CompareClinicsActivity, 6)
                }
                setOnClickListener { Geo.openRoute(this@CompareClinicsActivity, c.latitude, c.longitude) }
            }
            col.addView(btnOpen)
            col.addView(btnDir)
            container.addView(col)
        }
    }
}
