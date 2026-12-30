package com.doktortop.app

import android.os.Bundle
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.doktortop.app.demo.AccessMapClinicMatch
import com.doktortop.app.demo.AccessMapRepository
import com.doktortop.app.demo.AccessibilityFeature
import com.doktortop.app.demo.AccessibilityState
import com.doktortop.app.demo.DemoLocalizer
import com.doktortop.app.demo.DemoModeManager
import com.doktortop.app.demo.DemoSandboxRepository
import com.doktortop.app.ui.OfflineSchematicMapView
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup

/**
 * Feature 4 — DoctorTop AccessMap Activity.
 * Offline clinic accessibility discovery with schematic map + synchronized list.
 * Unverified attributes are NEVER counted as confirmed matches.
 */
class AccessMapActivity : AppCompatActivity() {

    private lateinit var accessRepo: AccessMapRepository
    private lateinit var chipGroup: ChipGroup
    private lateinit var cbStrict: CheckBox
    private lateinit var schematicMap: OfflineSchematicMapView
    private lateinit var tvSummary: TextView
    private lateinit var listContainer: LinearLayout

    private val selectedFeatures = LinkedHashSet<AccessibilityFeature>()
    private var selectedClinicId: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!DemoModeManager.isDemoMode(this)) DemoModeManager.enterDemoMode(this)
        setContentView(R.layout.activity_access_map)

        accessRepo = AccessMapRepository(DemoSandboxRepository.get(this))
        chipGroup = findViewById(R.id.chipGroupAccessFilters)
        cbStrict = findViewById(R.id.cbStrictAccessMatch)
        schematicMap = findViewById(R.id.offlineSchematicMap)
        tvSummary = findViewById(R.id.tvAccessSummary)
        listContainer = findViewById(R.id.accessListContainer)

        findViewById<TextView>(R.id.tvBack).setOnClickListener { finish() }
        findViewById<MaterialButton>(R.id.btnCompareAccessClinics).setOnClickListener { showComparisonDialog() }

        cbStrict.setOnCheckedChangeListener { _, _ -> render() }
        schematicMap.onClinicSelected = { match ->
            selectedClinicId = match.clinic.id
            render()
        }

        buildFilterChips()
        render()
    }

    private fun buildFilterChips() {
        chipGroup.removeAllViews()
        AccessibilityFeature.entries.forEach { feature ->
            val chip = Chip(this).apply {
                text = getString(DemoLocalizer.accessibilityFeatureRes(feature))
                isCheckable = true
                isChecked = feature in selectedFeatures
                setOnCheckedChangeListener { _, checked ->
                    if (checked) selectedFeatures.add(feature) else selectedFeatures.remove(feature)
                    render()
                }
            }
            chipGroup.addView(chip)
        }
    }

    private fun render() {
        val matches = accessRepo.searchClinics(
            requiredFeatures = selectedFeatures,
            strictMatchOnly = cbStrict.isChecked
        )
        schematicMap.setClinics(matches, selectedClinicId)
        tvSummary.text = getString(
            R.string.accessmap_results_fmt,
            matches.size,
            matches.count { it.fullyMatchesSelected }
        )

        listContainer.removeAllViews()
        if (matches.isEmpty()) {
            listContainer.addView(TextView(this).apply {
                text = getString(R.string.accessmap_empty)
                textSize = 14f
                setTextColor(ContextCompat.getColor(this@AccessMapActivity, R.color.text_secondary))
                setPadding(16, 28, 16, 28)
            })
            return
        }

        matches.forEachIndexed { idx, match -> listContainer.addView(buildClinicCard(idx + 1, match)) }
    }

    private fun buildClinicCard(index: Int, match: AccessMapClinicMatch): LinearLayout {
        val clinic = match.clinic
        val isSelected = clinic.id == selectedClinicId
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = ContextCompat.getDrawable(
                this@AccessMapActivity,
                if (isSelected) R.drawable.bg_card_selected else R.drawable.bg_card
            )
            setPadding(32, 26, 32, 26)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 18 }
            setOnClickListener {
                selectedClinicId = clinic.id
                render()
            }
        }

        card.addView(TextView(this).apply {
            text = "#$index  ${DemoLocalizer.clinicName(this@AccessMapActivity, clinic)}"
            textSize = 15f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(ContextCompat.getColor(this@AccessMapActivity, R.color.heading_text))
        })

        card.addView(TextView(this).apply {
            text = "${DemoLocalizer.clinicAddress(this@AccessMapActivity, clinic)} • ${getString(R.string.demo_illustrative_location)}"
            textSize = 12f
            setTextColor(ContextCompat.getColor(this@AccessMapActivity, R.color.text_muted))
            setPadding(0, 4, 0, 8)
        })

        val (badgeColor, badgeBg) = when {
            match.fullyMatchesSelected -> R.color.status_green to R.drawable.bg_badge_on
            match.unavailableFeatures.isNotEmpty() -> R.color.status_red to R.drawable.bg_badge_err
            else -> R.color.status_amber to R.drawable.bg_badge_warn
        }
        card.addView(TextView(this).apply {
            text = DemoLocalizer.accessMapExplanation(this@AccessMapActivity, match, selectedFeatures.size)
            textSize = 12f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(ContextCompat.getColor(this@AccessMapActivity, badgeColor))
            background = ContextCompat.getDrawable(this@AccessMapActivity, badgeBg)
            setPadding(18, 8, 18, 8)
        })

        val matrixText = AccessibilityFeature.entries.joinToString("\n") { f ->
            val st = clinic.accessibility[f] ?: AccessibilityState.NOT_VERIFIED
            val symbol = when (st) {
                AccessibilityState.AVAILABLE -> "✓"
                AccessibilityState.NOT_VERIFIED -> "?"
                AccessibilityState.UNAVAILABLE -> "✕"
            }
            "$symbol ${getString(DemoLocalizer.accessibilityFeatureRes(f))}: ${getString(DemoLocalizer.accessibilityStateRes(st))}"
        }
        card.addView(TextView(this).apply {
            text = "$matrixText\n\n${DemoLocalizer.clinicAccessNote(this@AccessMapActivity, clinic)}"
            textSize = 12f
            setTextColor(ContextCompat.getColor(this@AccessMapActivity, R.color.text_secondary))
            setPadding(0, 10, 0, 0)
        })

        return card
    }

    private fun showComparisonDialog() {
        val top = accessRepo.searchClinics(requiredFeatures = selectedFeatures).take(3)
        val none = getString(R.string.accessmap_none)
        val msg = top.joinToString("\n\n") { m ->
            val confirmed = m.matchedFeatures.joinToString { getString(DemoLocalizer.accessibilityFeatureRes(it)) }.ifBlank { none }
            val unverified = m.unverifiedFeatures.joinToString { getString(DemoLocalizer.accessibilityFeatureRes(it)) }.ifBlank { none }
            buildString {
                append(DemoLocalizer.clinicName(this@AccessMapActivity, m.clinic)).append("\n")
                append("• ").append(DemoLocalizer.accessMapExplanation(this@AccessMapActivity, m, selectedFeatures.size)).append("\n")
                append(getString(R.string.accessmap_confirmed_fmt, confirmed)).append("\n")
                append(getString(R.string.accessmap_not_verified_fmt, unverified))
            }
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.accessmap_compare_title)
            .setMessage(msg.ifBlank { getString(R.string.accessmap_empty) })
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }
}
