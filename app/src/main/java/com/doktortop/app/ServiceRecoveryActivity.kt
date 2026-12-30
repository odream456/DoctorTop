package com.doktortop.app

import android.content.Intent
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.doktortop.app.demo.DemoFixtureProvider
import com.doktortop.app.demo.DemoLocalizer
import com.doktortop.app.demo.DemoModeManager
import com.doktortop.app.demo.DemoSandboxRepository
import com.doktortop.app.demo.DisruptionScenario
import com.doktortop.app.demo.RecoveryOption
import com.doktortop.app.demo.RecoveryState
import com.doktortop.app.demo.ServiceRecoveryEngine
import com.doktortop.app.demo.TripReadinessEngine
import com.google.android.material.button.MaterialButton

/**
 * Feature 7 — DoctorTop Service Recovery Activity.
 * Allows triggering repeatable disruption scenarios, comparing compatible demo alternatives,
 * confirming a switch while preserving patient notes & preparation checklist,
 * and recalculating Trip Readiness immediately.
 */
class ServiceRecoveryActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_APPOINTMENT_ID = "appointment_id"
    }

    private lateinit var demoRepo: DemoSandboxRepository
    private lateinit var readinessEngine: TripReadinessEngine
    private lateinit var recoveryEngine: ServiceRecoveryEngine
    private lateinit var tvStateBadge: TextView
    private lateinit var tvCurrentSummary: TextView
    private lateinit var tvNotesPreserved: TextView
    private lateinit var altContainer: LinearLayout
    private lateinit var timelineContainer: LinearLayout

    private var appointmentId: String = DemoFixtureProvider.APPT_PRIMARY_GUIDED

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!DemoModeManager.isDemoMode(this)) DemoModeManager.enterDemoMode(this)
        setContentView(R.layout.activity_service_recovery)

        demoRepo = DemoSandboxRepository.get(this)
        readinessEngine = TripReadinessEngine(demoRepo)
        recoveryEngine = ServiceRecoveryEngine(demoRepo, readinessEngine)

        appointmentId = intent.getStringExtra(EXTRA_APPOINTMENT_ID) ?: DemoFixtureProvider.APPT_PRIMARY_GUIDED

        tvStateBadge = findViewById(R.id.tvRecoveryStateBadge)
        tvCurrentSummary = findViewById(R.id.tvRecoveryCurrentSummary)
        tvNotesPreserved = findViewById(R.id.tvRecoveryNotesPreserved)
        altContainer = findViewById(R.id.recoveryAlternativesContainer)
        timelineContainer = findViewById(R.id.recoveryTimelineContainer)

        findViewById<TextView>(R.id.tvBack).setOnClickListener { finish() }

        findViewById<MaterialButton>(R.id.btnSimDoctorUnavailable).setOnClickListener {
            triggerScenario(DisruptionScenario.DOCTOR_UNAVAILABLE)
        }
        findViewById<MaterialButton>(R.id.btnSimSlotCancelled).setOnClickListener {
            triggerScenario(DisruptionScenario.SLOT_CANCELLED)
        }
        findViewById<MaterialButton>(R.id.btnSimServiceUnavailable).setOnClickListener {
            triggerScenario(DisruptionScenario.SERVICE_UNAVAILABLE)
        }
        findViewById<MaterialButton>(R.id.btnSimClinicClosed).setOnClickListener {
            triggerScenario(DisruptionScenario.CLINIC_CLOSED)
        }
    }

    override fun onResume() {
        super.onResume()
        renderRecovery()
    }

    private fun triggerScenario(scenario: DisruptionScenario) {
        recoveryEngine.triggerDisruption(appointmentId, scenario)
        renderRecovery()
        Toast.makeText(
            this,
            getString(R.string.recovery_disruption_triggered_fmt, getString(DemoLocalizer.disruptionReasonRes(scenario))),
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun renderRecovery() {
        val st = demoRepo.read()
        val appt = st.appointments.find { it.id == appointmentId } ?: return
        val clinic = st.clinics.find { it.id == appt.clinicId }
        val doctor = st.doctors.find { it.id == appt.doctorId }
        val service = st.services.find { it.id == appt.serviceId }
        val readiness = readinessEngine.evaluate(appointmentId)

        val (badgeColor, badgeBg) = when (appt.recoveryState) {
            RecoveryState.DEMO_RESCHEDULED -> R.color.status_green to R.drawable.bg_badge_on
            RecoveryState.DISRUPTION_DETECTED, RecoveryState.ALTERNATIVES_AVAILABLE -> R.color.status_red to R.drawable.bg_badge_err
            else -> R.color.primary to R.drawable.bg_badge_off
        }

        val recStateStr = getString(DemoLocalizer.recoveryStateRes(appt.recoveryState))
        val readinessStr = readiness?.let { getString(DemoLocalizer.readinessOutcomeRes(it.outcome)) }
            ?: getString(R.string.clinic_status_unknown)
        tvStateBadge.text = getString(R.string.recovery_badge_fmt, recStateStr, readinessStr)
        tvStateBadge.setTextColor(ContextCompat.getColor(this, badgeColor))
        tvStateBadge.background = ContextCompat.getDrawable(this, badgeBg)

        val svcName = service?.let { DemoLocalizer.serviceName(this, it) } ?: appt.serviceId
        val clinicName = clinic?.let { DemoLocalizer.clinicName(this, it) } ?: appt.clinicId
        val dateStr = DemoLocalizer.dateLabel(this, appt.scheduledDateLabel)
        val disruptionText = appt.disruptionScenario?.let { getString(DemoLocalizer.disruptionReasonRes(it)) } ?: appt.disruptionReason
        tvCurrentSummary.text = buildString {
            append("${appt.confirmationRef} • $svcName\n")
            append("$clinicName — ${doctor?.fullName ?: appt.doctorId}\n")
            append("$dateStr ${appt.scheduledWindowLabel}")
            if (disruptionText.isNotBlank()) {
                append("\n⚠ $disruptionText")
            }
        }
        val prepDone = appt.prepChecklist.count { it.done }
        tvNotesPreserved.text = getString(
            R.string.recovery_preserved_summary_fmt,
            appt.patientNotes,
            prepDone,
            appt.prepChecklist.size
        )

        // Compatible alternatives
        val alternatives = recoveryEngine.findAlternatives(appointmentId)
        altContainer.removeAllViews()
        val currentServiceName = service?.name
        if (alternatives.isEmpty()) {
            altContainer.addView(TextView(this).apply {
                text = getString(R.string.recovery_no_alternatives)
                textSize = 13f
                setTextColor(ContextCompat.getColor(this@ServiceRecoveryActivity, R.color.text_secondary))
                setPadding(16, 16, 16, 16)
            })
        } else {
            alternatives.forEach { opt -> altContainer.addView(buildAlternativeCard(opt, currentServiceName)) }
        }

        // Recovery timeline
        timelineContainer.removeAllViews()
        appt.timeline.reversed().forEach { ev ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = ContextCompat.getDrawable(this@ServiceRecoveryActivity, R.drawable.bg_card)
                setPadding(28, 20, 28, 20)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = 12 }
            }
            card.addView(TextView(this).apply {
                text = ev.title
                textSize = 13f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setTextColor(ContextCompat.getColor(this@ServiceRecoveryActivity, R.color.heading_text))
            })
            card.addView(TextView(this).apply {
                text = ev.detail
                textSize = 12f
                setTextColor(ContextCompat.getColor(this@ServiceRecoveryActivity, R.color.text_secondary))
                setPadding(0, 4, 0, 0)
            })
            timelineContainer.addView(card)
        }
    }

    private fun buildAlternativeCard(opt: RecoveryOption, currentServiceName: String?): LinearLayout {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = ContextCompat.getDrawable(this@ServiceRecoveryActivity, R.drawable.bg_card_selected)
            setPadding(32, 26, 32, 26)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 18 }
        }

        val altClinicName = DemoLocalizer.clinicName(this, opt.clinic)
        val altSvcName = DemoLocalizer.serviceName(this, opt.service)
        val altSpec = DemoLocalizer.specialtyLabel(this, opt.doctor.specialty)

        card.addView(TextView(this).apply {
            text = "$altClinicName  •  ${opt.suggestedWindow}"
            textSize = 15f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(ContextCompat.getColor(this@ServiceRecoveryActivity, R.color.heading_text))
        })
        card.addView(TextView(this).apply {
            text = "${opt.doctor.fullName} ($altSpec) • $altSvcName"
            textSize = 13f
            setTextColor(ContextCompat.getColor(this@ServiceRecoveryActivity, R.color.text_primary))
            setPadding(0, 6, 0, 4)
        })
        card.addView(TextView(this).apply {
            text = DemoLocalizer.recoveryCompatibilityText(this@ServiceRecoveryActivity, opt, currentServiceName)
            textSize = 12f
            setTextColor(ContextCompat.getColor(this@ServiceRecoveryActivity, R.color.status_green))
        })

        val btnSelect = MaterialButton(this).apply {
            text = getString(R.string.recovery_confirm_switch_btn)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 14 }
            setOnClickListener {
                AlertDialog.Builder(this@ServiceRecoveryActivity)
                    .setTitle(R.string.recovery_confirm_title)
                    .setMessage(getString(R.string.recovery_confirm_msg_fmt, altClinicName, opt.doctor.fullName, opt.suggestedWindow))
                    .setPositiveButton(R.string.recovery_confirm_switch_btn) { _, _ ->
                        val res = recoveryEngine.applyRecoverySelection(appointmentId, opt)
                        if (res != null) {
                            renderRecovery()
                            val newReadiness = getString(DemoLocalizer.readinessOutcomeRes(res.recalculatedReadiness.outcome))
                            Toast.makeText(
                                this@ServiceRecoveryActivity,
                                getString(R.string.recovery_switched_toast_fmt, newReadiness),
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                    .setNegativeButton(android.R.string.cancel, null)
                    .show()
            }
        }
        card.addView(btnSelect)
        return card
    }
}
