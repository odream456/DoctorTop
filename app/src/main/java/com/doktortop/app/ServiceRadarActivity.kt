package com.doktortop.app

import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.doktortop.app.demo.DemoLocalizer
import com.doktortop.app.demo.DemoModeManager
import com.doktortop.app.demo.DemoSandboxRepository
import com.doktortop.app.demo.ServiceAvailabilityState
import com.doktortop.app.demo.ServiceRadarItem
import com.doktortop.app.demo.ServiceRadarRepository
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup

/**
 * Feature 1 — DoctorTop Service Radar Activity.
 * Answers "Is the exact healthcare service I need available right now?" separately from Clinic Pulse.
 * Includes interactive local demo simulation of service status changes.
 */
class ServiceRadarActivity : AppCompatActivity() {

    private lateinit var radarRepo: ServiceRadarRepository
    private lateinit var etSearch: EditText
    private lateinit var stateChipGroup: ChipGroup
    private lateinit var specChipGroup: ChipGroup
    private lateinit var tvCount: TextView
    private lateinit var listContainer: LinearLayout

    private var selectedState: ServiceAvailabilityState? = null
    private var selectedSpecialty: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!DemoModeManager.isDemoMode(this)) DemoModeManager.enterDemoMode(this)
        setContentView(R.layout.activity_service_radar)

        radarRepo = ServiceRadarRepository(DemoSandboxRepository.get(this))
        etSearch = findViewById(R.id.etRadarSearch)
        stateChipGroup = findViewById(R.id.chipGroupRadarState)
        specChipGroup = findViewById(R.id.chipGroupRadarSpecialty)
        tvCount = findViewById(R.id.tvRadarCount)
        listContainer = findViewById(R.id.radarListContainer)

        findViewById<TextView>(R.id.tvBack).setOnClickListener { finish() }

        buildFilterChips()
        etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { renderList() }
            override fun afterTextChanged(s: Editable?) {}
        })
        renderList()
    }

    private fun buildFilterChips() {
        stateChipGroup.removeAllViews()
        val states: List<Pair<String, ServiceAvailabilityState?>> = listOf(
            getString(R.string.radar_filter_all) to null,
            getString(R.string.radar_state_available) to ServiceAvailabilityState.AVAILABLE,
            getString(R.string.radar_state_limited) to ServiceAvailabilityState.LIMITED_HOURS,
            getString(R.string.radar_state_unavailable) to ServiceAvailabilityState.UNAVAILABLE,
            getString(R.string.radar_state_by_appt) to ServiceAvailabilityState.APPOINTMENT_REQUIRED,
            getString(R.string.radar_state_unknown) to ServiceAvailabilityState.UNKNOWN
        )
        states.forEach { (label, st) ->
            val chip = Chip(this).apply {
                text = label
                isCheckable = true
                isChecked = st == selectedState
                setOnClickListener {
                    selectedState = st
                    buildFilterChips()
                    renderList()
                }
            }
            stateChipGroup.addView(chip)
        }

        specChipGroup.removeAllViews()
        val allSpecChip = Chip(this).apply {
            text = getString(R.string.radar_all_specialties)
            isCheckable = true
            isChecked = selectedSpecialty.isBlank()
            setOnClickListener {
                selectedSpecialty = ""
                buildFilterChips()
                renderList()
            }
        }
        specChipGroup.addView(allSpecChip)

        radarRepo.listSpecialties().forEach { sp ->
            val chip = Chip(this).apply {
                text = DemoLocalizer.specialtyLabel(this@ServiceRadarActivity, sp)
                isCheckable = true
                isChecked = selectedSpecialty.equals(sp, ignoreCase = true)
                setOnClickListener {
                    selectedSpecialty = sp
                    buildFilterChips()
                    renderList()
                }
            }
            specChipGroup.addView(chip)
        }
    }

    private fun renderList() {
        val items = radarRepo.searchServices(
            query = etSearch.text?.toString().orEmpty(),
            specialty = selectedSpecialty,
            availabilityState = selectedState
        )
        tvCount.text = getString(R.string.radar_results_fmt, items.size)
        listContainer.removeAllViews()

        if (items.isEmpty()) {
            listContainer.addView(TextView(this).apply {
                text = getString(R.string.radar_empty)
                textSize = 14f
                setTextColor(ContextCompat.getColor(this@ServiceRadarActivity, R.color.text_secondary))
                setPadding(16, 32, 16, 32)
            })
            return
        }

        items.forEach { item -> listContainer.addView(buildCard(item)) }
    }

    private fun buildCard(item: ServiceRadarItem): LinearLayout {
        val svc = item.service
        val clinic = item.clinic
        val (badgeText, badgeColor, badgeBg) = when (svc.state) {
            ServiceAvailabilityState.AVAILABLE -> Triple(getString(R.string.radar_state_available), R.color.status_green, R.drawable.bg_badge_on)
            ServiceAvailabilityState.LIMITED_HOURS -> Triple(getString(R.string.radar_state_limited), R.color.status_amber, R.drawable.bg_badge_warn)
            ServiceAvailabilityState.UNAVAILABLE -> Triple(getString(R.string.radar_state_unavailable), R.color.status_red, R.drawable.bg_badge_err)
            ServiceAvailabilityState.APPOINTMENT_REQUIRED -> Triple(getString(R.string.radar_state_by_appt), R.color.primary, R.drawable.bg_badge_on)
            ServiceAvailabilityState.UNKNOWN -> Triple(getString(R.string.radar_state_unknown), R.color.status_neutral, R.drawable.bg_badge_off)
        }

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = ContextCompat.getDrawable(this@ServiceRadarActivity, R.drawable.bg_card)
            setPadding(34, 28, 34, 28)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 22 }
            isClickable = true
            isFocusable = true
            setOnClickListener { showSimulateDialog(item) }
        }

        val title = TextView(this).apply {
            text = "${DemoLocalizer.serviceName(this@ServiceRadarActivity, svc)}  •  ${DemoLocalizer.specialtyLabel(this@ServiceRadarActivity, svc.specialty)}"
            textSize = 16f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(ContextCompat.getColor(this@ServiceRadarActivity, R.color.heading_text))
        }

        val clinicLine = TextView(this).apply {
            text = getString(
                R.string.radar_clinic_pulse_vs_service_fmt,
                DemoLocalizer.clinicName(this@ServiceRadarActivity, clinic),
                getString(DemoLocalizer.clinicStatusRes(clinic.clinicStatus)),
                svc.operatingHours
            )
            textSize = 12f
            setTextColor(ContextCompat.getColor(this@ServiceRadarActivity, R.color.text_secondary))
            setPadding(0, 6, 0, 10)
        }

        val badge = TextView(this).apply {
            text = "$badgeText  (${getString(R.string.demo_simulated_status)})"
            textSize = 12f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(ContextCompat.getColor(this@ServiceRadarActivity, badgeColor))
            background = ContextCompat.getDrawable(this@ServiceRadarActivity, badgeBg)
            setPadding(18, 8, 18, 8)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        card.addView(title)
        card.addView(clinicLine)
        card.addView(badge)

        if (item.clinicOpenButServiceUnavailable) {
            card.addView(TextView(this).apply {
                text = getString(R.string.radar_open_but_down_warn)
                textSize = 12f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setTextColor(ContextCompat.getColor(this@ServiceRadarActivity, R.color.status_red))
                setPadding(0, 10, 0, 0)
            })
        }

        card.addView(TextView(this).apply {
            val desc = DemoLocalizer.serviceDesc(this@ServiceRadarActivity, svc)
            val notePart = if (svc.note.isNotBlank()) "\n${svc.note}" else ""
            text = "$desc$notePart\n${getString(R.string.radar_price_window_fmt, svc.demoPriceUzs, svc.estimatedWindow)}"
            textSize = 12f
            setTextColor(ContextCompat.getColor(this@ServiceRadarActivity, R.color.text_muted))
            setPadding(0, 10, 0, 0)
        })

        card.addView(TextView(this).apply {
            text = getString(R.string.radar_tap_simulate_hint)
            textSize = 11f
            setTextColor(ContextCompat.getColor(this@ServiceRadarActivity, R.color.primary))
            setPadding(0, 8, 0, 0)
        })

        return card
    }

    private fun showSimulateDialog(item: ServiceRadarItem) {
        val options = arrayOf(
            ServiceAvailabilityState.AVAILABLE,
            ServiceAvailabilityState.LIMITED_HOURS,
            ServiceAvailabilityState.UNAVAILABLE,
            ServiceAvailabilityState.APPOINTMENT_REQUIRED,
            ServiceAvailabilityState.UNKNOWN
        )
        val labels = options.map { getString(DemoLocalizer.serviceStateRes(it)) }.toTypedArray()
        val svcDisplay = DemoLocalizer.serviceName(this, item.service)

        AlertDialog.Builder(this)
            .setTitle(getString(R.string.radar_simulate_dialog_title, svcDisplay))
            .setItems(labels) { _, which ->
                val chosen = options[which]
                val chosenLabel = getString(DemoLocalizer.serviceStateRes(chosen))
                radarRepo.simulateServiceStateChange(
                    item.service.id,
                    chosen,
                    getString(R.string.radar_sim_manual_note_fmt, chosenLabel)
                )
                renderList()
                Toast.makeText(this, getString(R.string.radar_simulated_toast, chosenLabel), Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }
}
