package com.doktortop.app

import android.content.Intent
import android.os.Bundle
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.doktortop.app.demo.DemoFixtureProvider
import com.doktortop.app.demo.DemoLocalizer
import com.doktortop.app.demo.DemoModeManager
import com.doktortop.app.demo.DemoSandboxRepository
import com.doktortop.app.demo.ReadinessOutcome
import com.doktortop.app.demo.TripReadinessEngine
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup

/**
 * Feature 2 — No-Wasted-Trip / Trip Readiness Check Activity.
 * Evaluates 10 operational signals deterministically before the patient leaves home.
 */
class TripReadinessActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_APPOINTMENT_ID = "appointment_id"
    }

    private lateinit var demoRepo: DemoSandboxRepository
    private lateinit var engine: TripReadinessEngine
    private lateinit var chipGroupAppts: ChipGroup
    private lateinit var tvVerdictBadge: TextView
    private lateinit var tvVerdictSummary: TextView
    private lateinit var tvVerdictNextStep: TextView
    private lateinit var tvVerdictFreshness: TextView
    private lateinit var checklistContainer: LinearLayout
    private lateinit var checksContainer: LinearLayout

    private var selectedApptId: String = DemoFixtureProvider.APPT_PRIMARY_GUIDED

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!DemoModeManager.isDemoMode(this)) DemoModeManager.enterDemoMode(this)
        setContentView(R.layout.activity_trip_readiness)

        demoRepo = DemoSandboxRepository.get(this)
        engine = TripReadinessEngine(demoRepo)

        selectedApptId = intent.getStringExtra(EXTRA_APPOINTMENT_ID) ?: DemoFixtureProvider.APPT_PRIMARY_GUIDED

        chipGroupAppts = findViewById(R.id.chipGroupAppointments)
        tvVerdictBadge = findViewById(R.id.tvVerdictBadge)
        tvVerdictSummary = findViewById(R.id.tvVerdictSummary)
        tvVerdictNextStep = findViewById(R.id.tvVerdictNextStep)
        tvVerdictFreshness = findViewById(R.id.tvVerdictFreshness)
        checklistContainer = findViewById(R.id.readinessChecklistContainer)
        checksContainer = findViewById(R.id.readinessChecksContainer)

        findViewById<TextView>(R.id.tvBack).setOnClickListener { finish() }
        findViewById<MaterialButton>(R.id.btnRecheckReadiness).setOnClickListener {
            renderReport()
            Toast.makeText(this, R.string.readiness_rechecked_toast, Toast.LENGTH_SHORT).show()
        }
        findViewById<MaterialButton>(R.id.btnOpenRecoveryFromReadiness).setOnClickListener {
            startActivity(Intent(this, ServiceRecoveryActivity::class.java).apply {
                putExtra(ServiceRecoveryActivity.EXTRA_APPOINTMENT_ID, selectedApptId)
            })
        }
        findViewById<MaterialButton>(R.id.btnReadinessAccessMap).setOnClickListener {
            startActivity(Intent(this, AccessMapActivity::class.java))
        }
        findViewById<MaterialButton>(R.id.btnReadinessLanguageBridge).setOnClickListener {
            startActivity(Intent(this, LanguageBridgeActivity::class.java))
        }
    }

    override fun onResume() {
        super.onResume()
        renderAppointmentChips()
        renderReport()
    }

    private fun renderAppointmentChips() {
        val st = demoRepo.read()
        val clinicMap = st.clinics.associateBy { it.id }
        chipGroupAppts.removeAllViews()

        st.appointments.forEach { appt ->
            val cDisplay = clinicMap[appt.clinicId]?.let { DemoLocalizer.clinicName(this, it) } ?: appt.clinicId
            val chip = Chip(this).apply {
                text = "${appt.confirmationRef} • ${cDisplay.removePrefix("Demo ").removePrefix("Демо ")}"
                isCheckable = true
                isChecked = appt.id == selectedApptId
                setOnClickListener {
                    selectedApptId = appt.id
                    renderAppointmentChips()
                    renderReport()
                }
            }
            chipGroupAppts.addView(chip)
        }
    }

    private fun renderReport() {
        val st = demoRepo.read()
        val appt = st.appointments.find { it.id == selectedApptId } ?: return
        val clinic = st.clinics.find { it.id == appt.clinicId }
        val doctor = st.doctors.find { it.id == appt.doctorId }
        val svc = st.services.find { it.id == appt.serviceId }
        val report = engine.evaluate(selectedApptId) ?: return

        val (badgeLabel, badgeColor, badgeBg) = when (report.outcome) {
            ReadinessOutcome.READY -> Triple(getString(R.string.readiness_ready), R.color.status_green, R.drawable.bg_badge_on)
            ReadinessOutcome.CHECK_BEFORE_LEAVING -> Triple(getString(R.string.readiness_check), R.color.status_amber, R.drawable.bg_badge_warn)
            ReadinessOutcome.NOT_READY -> Triple(getString(R.string.readiness_not_ready), R.color.status_red, R.drawable.bg_badge_err)
        }

        tvVerdictBadge.text = badgeLabel
        tvVerdictBadge.setTextColor(ContextCompat.getColor(this, badgeColor))
        tvVerdictBadge.background = ContextCompat.getDrawable(this, badgeBg)

        val localizedClinicName = clinic?.let { DemoLocalizer.clinicName(this, it) } ?: appt.clinicId
        val localizedDate = DemoLocalizer.dateLabel(this, appt.scheduledDateLabel)
        val nonReadyDetails = report.checks
            .filter { it.status != ReadinessOutcome.READY }
            .map { DemoLocalizer.readinessCheckDetail(this, it, clinic, doctor, svc, appt, report) }
        val summaryBullets = if (nonReadyDetails.isEmpty()) {
            listOf(getString(R.string.tr_all_passed))
        } else nonReadyDetails

        tvVerdictSummary.text = "$localizedClinicName • $localizedDate ${appt.scheduledWindowLabel}\n${summaryBullets.joinToString("\n• ", prefix = "• ")}"
        tvVerdictNextStep.text = getString(DemoLocalizer.readinessNextStepRes(report.outcome))
        tvVerdictFreshness.text = getString(R.string.readiness_freshness_fmt, getString(DemoLocalizer.freshnessRes(report.freshnessState)))

        // Interactive preparation checklist
        checklistContainer.removeAllViews()
        appt.prepChecklist.forEach { item ->
            val cb = CheckBox(this).apply {
                text = DemoLocalizer.checklistItemLabel(this@TripReadinessActivity, item)
                isChecked = item.done
                textSize = 13f
                setTextColor(ContextCompat.getColor(this@TripReadinessActivity, R.color.text_primary))
                setOnCheckedChangeListener { _, _ ->
                    engine.toggleChecklistItem(appt.id, item.id)
                    renderReport()
                }
            }
            checklistContainer.addView(cb)
        }

        // 10 Operational Checks
        checksContainer.removeAllViews()
        report.checks.forEach { chk ->
            val (cColor, cBg) = when (chk.status) {
                ReadinessOutcome.READY -> R.color.status_green to R.drawable.bg_badge_on
                ReadinessOutcome.CHECK_BEFORE_LEAVING -> R.color.status_amber to R.drawable.bg_badge_warn
                ReadinessOutcome.NOT_READY -> R.color.status_red to R.drawable.bg_badge_err
            }
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = ContextCompat.getDrawable(this@TripReadinessActivity, R.drawable.bg_card)
                setPadding(30, 22, 30, 22)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = 14 }
            }
            val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            header.addView(TextView(this).apply {
                text = getString(DemoLocalizer.readinessCheckTitleRes(chk.code))
                textSize = 14f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setTextColor(ContextCompat.getColor(this@TripReadinessActivity, R.color.heading_text))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            header.addView(TextView(this).apply {
                text = getString(DemoLocalizer.readinessOutcomeRes(chk.status))
                textSize = 10f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setTextColor(ContextCompat.getColor(this@TripReadinessActivity, cColor))
                background = ContextCompat.getDrawable(this@TripReadinessActivity, cBg)
                setPadding(16, 6, 16, 6)
            })
            row.addView(header)
            row.addView(TextView(this).apply {
                text = DemoLocalizer.readinessCheckDetail(this@TripReadinessActivity, chk, clinic, doctor, svc, appt, report)
                textSize = 12f
                setTextColor(ContextCompat.getColor(this@TripReadinessActivity, R.color.text_secondary))
                setPadding(0, 6, 0, 0)
            })
            checksContainer.addView(row)
        }
    }
}
