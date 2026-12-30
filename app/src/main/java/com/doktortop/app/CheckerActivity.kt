package com.doktortop.app

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.doktortop.app.data.ApiClient
import com.doktortop.app.data.ApiResult
import com.doktortop.app.data.AppPrefs
import com.doktortop.app.data.DoctorFilter
import com.doktortop.app.data.NavigatorRecommendation
import com.doktortop.app.data.SearchState
import com.doktortop.app.data.SpecialtyGuide
import com.doktortop.app.util.Geo
import com.doktortop.app.util.UiHelper
import com.doktortop.app.util.UserLocation
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.Chip

/**
 * DoctorTop 5.0 — Smart Care Navigator & Clinic Comparison Selector.
 * Transparent, explainable clinic readiness ranking (zero medical diagnosis),
 * plus side-by-side comparison of up to 3 clinics.
 */
class CheckerActivity : AppCompatActivity() {

    private lateinit var chipOpenNow: Chip
    private lateinit var chipWalkins: Chip
    private lateinit var resultsContainer: LinearLayout
    private lateinit var btnCompare: MaterialButton
    private val selectedForCompare = LinkedHashSet<String>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_checker)

        findViewById<TextView>(R.id.tvBack).setOnClickListener { finish() }
        findViewById<View>(R.id.btnEmergencyTop).setOnClickListener {
            UiHelper.openEmergencyDialog(this)
        }
        chipOpenNow = findViewById(R.id.chipNavOpenNow)
        chipWalkins = findViewById(R.id.chipNavWalkins)
        resultsContainer = findViewById(R.id.navResultsContainer)
        btnCompare = findViewById(R.id.btnCompareSelected)

        btnCompare.setOnClickListener {
            if (selectedForCompare.isNotEmpty()) {
                val intent = Intent(this, CompareClinicsActivity::class.java)
                intent.putStringArrayListExtra(
                    CompareClinicsActivity.EXTRA_CLINIC_IDS,
                    ArrayList(selectedForCompare.take(3))
                )
                startActivity(intent)
            }
        }

        val container = findViewById<LinearLayout>(R.id.specialtyContainer)
        for (cat in SpecialtyGuide.categories()) {
            val row = layoutInflater.inflate(R.layout.item_info_row, container, false)
            row.findViewById<TextView>(R.id.tvLabel).setText(cat.titleRes)
            row.findViewById<TextView>(R.id.tvValue).setText(cat.subtitleRes)
            row.setBackgroundResource(R.drawable.bg_card_soft)
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            lp.bottomMargin = 14
            row.layoutParams = lp
            row.setPadding(28, 24, 28, 24)
            row.setOnClickListener { runNavigator(cat.specialtyKey) }
            container.addView(row)
        }
    }

    private fun runNavigator(specialtyKey: String) {
        ApiClient.recommendClinics(
            this,
            specialty = specialtyKey,
            language = AppPrefs.language(this),
            openNow = chipOpenNow.isChecked,
            walkInsOnly = chipWalkins.isChecked,
            countryCode = UserLocation.countryCode,
            lat = UserLocation.lat,
            lng = UserLocation.lng
        ) { res ->
            if (isFinishing || isDestroyed) return@recommendClinics
            when (res) {
                is ApiResult.Ok -> renderRecommendations(specialtyKey, res.data)
                is ApiResult.Err -> {
                    // Fallback to standard doctor filter if connected to 3.1.0 backend
                    if (res.httpStatus == 404) {
                        SearchState.filter = DoctorFilter(
                            specialty = specialtyKey,
                            countryCode = UserLocation.countryCode,
                            availableNow = chipOpenNow.isChecked,
                            acceptingWalkIns = chipWalkins.isChecked
                        )
                        startActivity(Intent(this, DoctorsActivity::class.java))
                    } else {
                        UiHelper.toastText(this, res.message)
                    }
                }
            }
        }
    }

    private fun renderRecommendations(specialtyKey: String, recs: List<NavigatorRecommendation>) {
        resultsContainer.removeAllViews()
        if (recs.isEmpty()) {
            val tv = TextView(this).apply {
                text = getString(R.string.empty_clinics_honest)
                setTextColor(getColor(R.color.text_muted))
                setPadding(12, 12, 12, 12)
            }
            resultsContainer.addView(tv)
            return
        }

        val pad = UiHelper.dp(this, 14)
        for (rec in recs) {
            val c = rec.clinic
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(R.drawable.bg_card_selected)
                setPadding(pad, pad, pad, pad)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = UiHelper.dp(this@CheckerActivity, 10) }
            }
            val title = TextView(this).apply {
                val dist = c.distanceKm?.let { " · ${Geo.formatKm(it)}" } ?: ""
                text = "${c.name}$dist"
                setTextColor(getColor(R.color.heading_text))
                textSize = 15f
                setTypeface(null, android.graphics.Typeface.BOLD)
            }
            val reasons = TextView(this).apply {
                text = rec.matchReasons.joinToString(" · ") { it.replace("_", " ") }
                setTextColor(getColor(R.color.status_green))
                textSize = 12f
                setPadding(0, UiHelper.dp(this@CheckerActivity, 4), 0, 0)
            }
            val pulse = TextView(this).apply {
                text = UiHelper.pulseSummaryLines(this@CheckerActivity, c.effectivePulse())
                setTextColor(getColor(R.color.text_secondary))
                textSize = 12.5f
                setPadding(0, UiHelper.dp(this@CheckerActivity, 4), 0, 0)
            }
            val rowBtns = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, UiHelper.dp(this@CheckerActivity, 6), 0, 0)
            }
            val cb = CheckBox(this).apply {
                setText(R.string.compare_title)
                isChecked = selectedForCompare.contains(c.id)
                setOnCheckedChangeListener { _, checked ->
                    if (checked) {
                        if (selectedForCompare.size < 3) selectedForCompare.add(c.id)
                        else isChecked = false
                    } else {
                        selectedForCompare.remove(c.id)
                    }
                    updateCompareButton()
                }
            }
            val btnOpen = MaterialButton(this).apply {
                setText(R.string.btn_view_clinic)
                isAllCaps = false
                textSize = 12f
                setOnClickListener {
                    startActivity(Intent(this@CheckerActivity, ClinicDetailActivity::class.java).putExtra(ClinicDetailActivity.EXTRA_CLINIC_ID, c.id))
                }
            }
            rowBtns.addView(cb)
            rowBtns.addView(btnOpen)

            card.addView(title)
            card.addView(reasons)
            card.addView(pulse)
            card.addView(rowBtns)
            resultsContainer.addView(card)
        }
        updateCompareButton()
    }

    private fun updateCompareButton() {
        val count = selectedForCompare.size
        btnCompare.visibility = if (count > 0) View.VISIBLE else View.GONE
        btnCompare.text = getString(R.string.btn_compare_selected, count)
    }
}
