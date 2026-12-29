package com.doktortop.app

import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.doktortop.app.data.ApiClient
import com.doktortop.app.data.ApiResult
import com.doktortop.app.data.AppPrefs
import com.doktortop.app.data.DoctorDashboardData
import com.doktortop.app.data.Role
import com.doktortop.app.data.VisitRequest
import com.doktortop.app.data.VisitStatus
import com.doktortop.app.util.LocationHelper
import com.doktortop.app.util.RealtimeStream
import com.doktortop.app.util.UiHelper
import com.google.android.material.button.MaterialButton

/**
 * Section 7 — Dedicated Doctor Application Dashboard.
 * 1-tap shift & walk-in controls, multi-signal clinic QR/code attendance verification,
 * real-time incoming Go-Ready Confirmation queue (Accept / Alternative Time / Decline — never auto-accepted),
 * accepted visits management, and status audit history.
 */
class DoctorDashboardActivity : AppCompatActivity() {

    private var stream: RealtimeStream? = null
    private lateinit var tvName: TextView
    private lateinit var tvClinic: TextView
    private lateinit var tvShiftSummary: TextView
    private lateinit var pendingContainer: LinearLayout
    private lateinit var activeContainer: LinearLayout
    private lateinit var historyContainer: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val me = AppPrefs.currentUser(this)
        if (me == null || me.role != Role.DOCTOR) {
            startActivity(Intent(this, LoginActivity::class.java))
            finish()
            return
        }

        setContentView(R.layout.activity_doctor_dashboard)
        findViewById<TextView>(R.id.tvDemoBanner).visibility =
            if (AppPrefs.isDemoMode(this)) View.VISIBLE else View.GONE

        tvName = findViewById(R.id.tvDoctorDashName)
        tvClinic = findViewById(R.id.tvDoctorDashClinic)
        tvShiftSummary = findViewById(R.id.tvShiftSummary)
        pendingContainer = findViewById(R.id.pendingRequestsContainer)
        activeContainer = findViewById(R.id.activeVisitsContainer)
        historyContainer = findViewById(R.id.historyContainer)

        findViewById<TextView>(R.id.tvMenu).setOnClickListener { UiHelper.showMenu(this, it) }

        findViewById<MaterialButton>(R.id.btnStartShift).setOnClickListener { sendAction("START_SHIFT") }
        findViewById<MaterialButton>(R.id.btnVerifyOnsite).setOnClickListener { showVerifyCodeDialog() }
        findViewById<MaterialButton>(R.id.btnAcceptWalkIns).setOnClickListener { showAcceptWalkInsDialog() }
        findViewById<MaterialButton>(R.id.btnPauseWalkIns).setOnClickListener { sendAction("PAUSE_WALK_INS") }
        findViewById<MaterialButton>(R.id.btnMarkBusy).setOnClickListener { sendAction("MARK_BUSY") }
        findViewById<MaterialButton>(R.id.btnTakeBreak).setOnClickListener { sendAction("TAKE_BREAK") }
        findViewById<MaterialButton>(R.id.btnEndShift).setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle(R.string.action_end_shift)
                .setMessage(R.string.confirm_end_shift_msg)
                .setPositiveButton(R.string.yes) { _, _ ->
                    Reminders.cancel(this)
                    sendAction("END_SHIFT")
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
        }

        stream = RealtimeStream(this, onEvent = { loadDashboard() })
    }

    override fun onResume() {
        super.onResume()
        loadDashboard()
        stream?.start()
    }

    override fun onPause() {
        stream?.stop()
        super.onPause()
    }

    private fun loadDashboard() {
        ApiClient.getDoctorDashboard(this) { res ->
            if (isFinishing || isDestroyed) return@getDoctorDashboard
            when (res) {
                is ApiResult.Ok -> bind(res.data)
                is ApiResult.Err -> UiHelper.toastText(this, res.message)
            }
        }
    }

    private fun bind(data: DoctorDashboardData) {
        val doc = data.doctor
        val av = doc.availability
        tvName.text = doc.fullName
        val tzInfo = doc.clinic.localClockLabel?.let { " · $it" } ?: " · ${doc.clinic.timezone}"
        tvClinic.text = "${doc.clinic.name} (${doc.clinic.countryCode})$tzInfo"

        val capText = av.walkInCapacityRemaining?.toString() ?: "—"
        tvShiftSummary.text = listOf(
            "${getString(R.string.col_shift)}: ${av.shiftStatus.name}",
            "${getString(R.string.col_onsite)}: ${UiHelper.onSiteLabel(this, av)} (${av.verificationMethod})",
            "${getString(R.string.col_walkin)}: ${UiHelper.walkInLabel(this, av)} · Cap: $capText",
            UiHelper.freshnessLabel(this, av)
        ).joinToString("\n")

        pendingContainer.removeAllViews()
        if (data.pendingRequests.isEmpty()) {
            pendingContainer.addView(emptyLabel(getString(R.string.no_pending_requests)))
        } else {
            for (v in data.pendingRequests) pendingContainer.addView(buildVisitCard(v, isPending = true))
        }

        activeContainer.removeAllViews()
        if (data.activeVisits.isEmpty()) {
            activeContainer.addView(emptyLabel(getString(R.string.no_active_visits)))
        } else {
            for (v in data.activeVisits) activeContainer.addView(buildVisitCard(v, isPending = false))
        }

        historyContainer.removeAllViews()
        for (h in data.statusHistory.take(8)) {
            val tv = TextView(this)
            tv.text = "${UiHelper.formatTime(h.timestamp)} · ${h.verificationType} (${h.result}) — ${h.notes}"
            tv.textSize = 13f
            tv.setTextColor(getColor(R.color.text_secondary))
            tv.setPadding(0, 6, 0, 6)
            historyContainer.addView(tv)
        }
    }

    private fun emptyLabel(text: String): TextView = TextView(this).apply {
        this.text = text
        textSize = 14f
        setTextColor(getColor(R.color.text_muted))
        setPadding(4, 8, 4, 8)
    }

    private fun buildVisitCard(v: VisitRequest, isPending: Boolean): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_card_soft)
            setPadding(32, 24, 32, 24)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 20 }
        }
        val title = TextView(this).apply {
            text = "${v.confirmationRef} · ${v.patientName}"
            textSize = 16f
            setTextColor(getColor(R.color.text_primary))
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        }
        val win = UiHelper.formatWindow(
            v.acceptedArrivalStart ?: v.requestedArrivalStart,
            v.acceptedArrivalEnd ?: v.requestedArrivalEnd,
            v.clinicTimezone
        )
        val sub = TextView(this).apply {
            text = "${UiHelper.visitStatusLabel(this@DoctorDashboardActivity, v.status)} · $win · Exp: ${UiHelper.formatTime(v.expiresAt, v.clinicTimezone)}"
            textSize = 13f
            setTextColor(getColor(R.color.text_secondary))
            setPadding(0, 6, 0, 12)
        }
        box.addView(title)
        box.addView(sub)

        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        if (isPending) {
            row.addView(actionBtn(getString(R.string.action_accept)) { respond(v.id, "ACCEPT") })
            row.addView(actionBtn(getString(R.string.action_alt_time)) { showAlternativeDialog(v.id) })
            row.addView(actionBtn(getString(R.string.action_decline), danger = true) { respond(v.id, "DECLINE") })
        } else if (v.status == VisitStatus.ACCEPTED) {
            row.addView(actionBtn(getString(R.string.action_mark_arrived)) { respond(v.id, "MARK_ARRIVED") })
            row.addView(actionBtn(getString(R.string.action_complete)) { respond(v.id, "COMPLETE") })
        } else if (v.status == VisitStatus.ARRIVED) {
            row.addView(actionBtn(getString(R.string.action_complete)) { respond(v.id, "COMPLETE") })
        }
        box.addView(row)
        return box
    }

    private fun actionBtn(label: String, danger: Boolean = false, onClick: () -> Unit): MaterialButton {
        val b = layoutInflater.inflate(R.layout.btn_action, null, false) as MaterialButton
        b.text = label
        if (danger) b.setTextColor(getColor(R.color.danger))
        b.setOnClickListener { onClick() }
        return b
    }

    private fun showVerifyCodeDialog() {
        val input = EditText(this).apply {
            hint = getString(R.string.clinic_code_hint)
            inputType = InputType.TYPE_CLASS_TEXT
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.action_verify_onsite)
            .setMessage(R.string.verify_onsite_dialog_msg)
            .setView(input)
            .setPositiveButton(R.string.verify_btn) { _, _ ->
                val code = input.text.toString().trim()
                val loc = LocationHelper.lastKnown(this)
                ApiClient.updateDoctorAvailability(
                    this,
                    action = "VERIFY_ONSITE",
                    clinicCode = code,
                    latitude = loc?.latitude,
                    longitude = loc?.longitude
                ) { res ->
                    when (res) {
                        is ApiResult.Ok -> {
                            Reminders.schedule(this)
                            UiHelper.toast(this, R.string.checkin_ok)
                            loadDashboard()
                        }
                        is ApiResult.Err -> UiHelper.toastText(this, res.message)
                    }
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun showAcceptWalkInsDialog() {
        val input = EditText(this).apply {
            hint = "5"
            setText("5")
            inputType = InputType.TYPE_CLASS_NUMBER
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.action_accept_walkins)
            .setMessage(R.string.walkin_capacity_prompt)
            .setView(input)
            .setPositiveButton(R.string.save) { _, _ ->
                val cap = input.text.toString().toIntOrNull()
                sendAction("ACCEPT_WALK_INS", cap)
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun showAlternativeDialog(visitId: String) {
        val options = arrayOf("+30 min", "+60 min", "+90 min", "+120 min")
        val offsets = intArrayOf(30, 60, 90, 120)
        AlertDialog.Builder(this)
            .setTitle(R.string.action_alt_time)
            .setItems(options) { _, which ->
                val start = System.currentTimeMillis() + offsets[which] * 60_000L
                val end = start + 30 * 60_000L
                ApiClient.respondToVisit(this, visitId, "ALTERNATIVE_TIME", "Alternative window proposed", start, end) { res ->
                    when (res) {
                        is ApiResult.Ok -> loadDashboard()
                        is ApiResult.Err -> UiHelper.toastText(this, res.message)
                    }
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun sendAction(action: String, cap: Int? = null) {
        ApiClient.updateDoctorAvailability(this, action = action, walkInCapacity = cap) { res ->
            when (res) {
                is ApiResult.Ok -> loadDashboard()
                is ApiResult.Err -> UiHelper.toastText(this, res.message)
            }
        }
    }

    private fun respond(visitId: String, action: String) {
        ApiClient.respondToVisit(this, visitId, action) { res ->
            when (res) {
                is ApiResult.Ok -> loadDashboard()
                is ApiResult.Err -> UiHelper.toastText(this, res.message)
            }
        }
    }
}
