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
import com.doktortop.app.data.Clinic
import com.doktortop.app.util.Geo
import com.doktortop.app.util.NavHelper
import com.doktortop.app.util.UiHelper
import com.doktortop.app.util.UserLocation
import com.google.android.material.button.MaterialButton

/**
 * DoctorTop 4.0 — Saved Clinics (Server-Persisted, User-Owned).
 */
class SavedClinicsActivity : AppCompatActivity() {

    private lateinit var progress: ProgressBar
    private lateinit var tvEmpty: TextView
    private lateinit var container: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_saved_clinics)
        NavHelper.bind(this, NavHelper.Tab.SAVED)

        progress = findViewById(R.id.progressSaved)
        tvEmpty = findViewById(R.id.tvSavedEmpty)
        container = findViewById(R.id.savedListContainer)
    }

    override fun onResume() {
        super.onResume()
        NavHelper.bind(this, NavHelper.Tab.SAVED)
        loadSaved()
    }

    private fun loadSaved() {
        progress.visibility = View.VISIBLE
        ApiClient.listSavedClinics(this, UserLocation.lat, UserLocation.lng) { res ->
            if (isFinishing || isDestroyed) return@listSavedClinics
            progress.visibility = View.GONE
            when (res) {
                is ApiResult.Ok -> render(res.data)
                is ApiResult.Err -> {
                    if (res.httpStatus == 401) UiHelper.logout(this)
                    else render(emptyList())
                }
            }
        }
    }

    private fun render(clinics: List<Clinic>) {
        container.removeAllViews()
        tvEmpty.visibility = if (clinics.isEmpty()) View.VISIBLE else View.GONE

        for (c in clinics) {
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(R.drawable.bg_card)
                val pad = UiHelper.dp(this@SavedClinicsActivity, 14)
                setPadding(pad, pad, pad, pad)
                val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                lp.bottomMargin = UiHelper.dp(this@SavedClinicsActivity, 10)
                layoutParams = lp
            }
            val title = TextView(this).apply {
                val dist = c.distanceKm?.let { " · ${Geo.formatKm(it)}" } ?: ""
                text = "${c.name}$dist"
                setTextColor(getColor(R.color.text_primary))
                textSize = 16f
                setTypeface(null, android.graphics.Typeface.BOLD)
            }
            val addr = TextView(this).apply {
                text = c.address
                setTextColor(getColor(R.color.text_secondary))
                textSize = 13f
            }
            val pulse = TextView(this).apply {
                text = UiHelper.pulseSummaryLines(this@SavedClinicsActivity, c.effectivePulse())
                setTextColor(getColor(R.color.text_primary))
                textSize = 12.5f
                setPadding(0, UiHelper.dp(this@SavedClinicsActivity, 6), 0, 0)
            }
            val actions = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, UiHelper.dp(this@SavedClinicsActivity, 8), 0, 0)
            }
            val btnOpen = MaterialButton(this).apply {
                setText(R.string.btn_view_clinic)
                isAllCaps = false
                textSize = 12f
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = UiHelper.dp(this@SavedClinicsActivity, 6)
                }
                setOnClickListener {
                    startActivity(Intent(this@SavedClinicsActivity, ClinicDetailActivity::class.java).putExtra(ClinicDetailActivity.EXTRA_CLINIC_ID, c.id))
                }
            }
            val btnRemove = MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                setText(R.string.btn_saved_clinic)
                isAllCaps = false
                textSize = 12f
                setOnClickListener {
                    ApiClient.unsaveClinic(this@SavedClinicsActivity, c.id) { loadSaved() }
                }
            }
            actions.addView(btnOpen)
            actions.addView(btnRemove)

            card.addView(title)
            card.addView(addr)
            card.addView(pulse)
            card.addView(actions)
            container.addView(card)
        }
    }
}
