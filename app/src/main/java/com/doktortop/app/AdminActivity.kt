package com.doktortop.app

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.doktortop.app.data.AdminDashboardData
import com.doktortop.app.data.ApiClient
import com.doktortop.app.data.ApiResult
import com.doktortop.app.data.AppPrefs
import com.doktortop.app.data.Clinic
import com.doktortop.app.data.Role
import com.doktortop.app.data.Specialties
import com.doktortop.app.data.VisitStatus
import com.doktortop.app.ui.AdminAction
import com.doktortop.app.ui.AdminAdapter
import com.doktortop.app.ui.AdminRow
import com.doktortop.app.util.QrRenderer
import com.doktortop.app.util.RealtimeStream
import com.doktortop.app.util.UiHelper
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup

/**
 * Section 8 — Clinic Admin Command Center (Android).
 * Shares the same live backend & real-time SSE events as the Clinic Admin Web Command Center.
 */
class AdminActivity : AppCompatActivity() {

    private var activeTab = 0 // 0=requests, 1=doctors, 2=analytics
    private var dashboard: AdminDashboardData? = null
    private lateinit var adapter: AdminAdapter
    private lateinit var tvEmpty: TextView
    private lateinit var tvKpiLine: TextView
    private lateinit var tvClinicName: TextView
    private lateinit var tvQrCode: TextView
    private lateinit var ivQr: ImageView
    private var stream: RealtimeStream? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val me = AppPrefs.currentUser(this)
        if (me == null || (me.role != Role.CLINIC_ADMIN && me.role != Role.SUPER_ADMIN)) {
            startActivity(Intent(this, LoginActivity::class.java))
            finish()
            return
        }

        setContentView(R.layout.activity_admin)
        findViewById<TextView>(R.id.tvDemoBanner).visibility =
            if (AppPrefs.isDemoMode(this)) View.VISIBLE else View.GONE

        tvEmpty = findViewById(R.id.tvEmpty)
        tvKpiLine = findViewById(R.id.tvAdminKpiLine)
        tvClinicName = findViewById(R.id.tvAdminClinicName)
        tvQrCode = findViewById(R.id.tvAdminQrCode)
        ivQr = findViewById(R.id.ivAdminQr)

        findViewById<TextView>(R.id.tvMenu).setOnClickListener { UiHelper.showMenu(this, it) }

        adapter = AdminAdapter(emptyList())
        val recycler = findViewById<RecyclerView>(R.id.recyclerAdmin)
        recycler.layoutManager = LinearLayoutManager(this)
        recycler.adapter = adapter

        findViewById<MaterialButtonToggleGroup>(R.id.toggleAdminTab)
            .addOnButtonCheckedListener { _, checkedId, isChecked ->
                if (isChecked) {
                    activeTab = when (checkedId) {
                        R.id.btnTabDoctors -> 1
                        R.id.btnTabAnalytics -> 2
                        else -> 0
                    }
                    renderCurrentTab()
                }
            }

        findViewById<MaterialButton>(R.id.btnRotateQr).setOnClickListener {
            val clinic = dashboard?.clinics?.firstOrNull() ?: return@setOnClickListener
            ApiClient.adminRotateQr(this, clinic.id) { res ->
                when (res) {
                    is ApiResult.Ok -> {
                        UiHelper.toast(this, R.string.qr_rotated_toast)
                        loadDashboard()
                    }
                    is ApiResult.Err -> UiHelper.toastText(this, res.message)
                }
            }
        }

        findViewById<MaterialButton>(R.id.btnToggleClinicStatus).setOnClickListener {
            val clinic = dashboard?.clinics?.firstOrNull() ?: return@setOnClickListener
            showClinicPulseDialog(clinic)
        }

        findViewById<MaterialButton>(R.id.btnScanPassQr).setOnClickListener {
            startActivity(Intent(this, QrScannerActivity::class.java))
        }

        findViewById<MaterialButton>(R.id.btnVerifyPass).setOnClickListener {
            showVerifyPassDialog()
        }

        findViewById<MaterialButton>(R.id.btnManageLiveQueue).setOnClickListener {
            val clinic = dashboard?.clinics?.firstOrNull() ?: return@setOnClickListener
            showClinicQueueDialog(clinic)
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
        ApiClient.getAdminDashboard(this) { res ->
            if (isFinishing || isDestroyed) return@getAdminDashboard
            when (res) {
                is ApiResult.Ok -> {
                    dashboard = res.data
                    bindHeader(res.data)
                    renderCurrentTab()
                }
                is ApiResult.Err -> UiHelper.toastText(this, res.message)
            }
        }
    }

    private fun bindHeader(d: AdminDashboardData) {
        val k = d.kpis
        tvKpiLine.text = getString(
            R.string.admin_kpi_summary,
            k.verifiedOnSite, k.totalDoctors, k.acceptingWalkIns, k.pendingRequests, k.needsRefresh
        )
        val c = d.clinics.firstOrNull() ?: return
        tvClinicName.text = "${c.name} (${c.countryCode} · ${c.timezone} · ${c.currencyCode} · ${c.clinicStatus.name})"
        val qr = c.qrVerification
        if (qr != null && qr.active && qr.code != null) {
            tvQrCode.text = "CODE: ${qr.code}"
            QrRenderer.render(qr.qrPayload ?: qr.code, 220)?.let { ivQr.setImageBitmap(it) }
        } else {
            tvQrCode.text = getString(R.string.qr_expired_short)
            ivQr.setImageBitmap(null)
        }
    }

    private fun renderCurrentTab() {
        val d = dashboard ?: return
        val rows = when (activeTab) {
            0 -> buildRequestRows(d)
            1 -> buildDoctorRows(d)
            else -> buildAnalyticsRows(d)
        }
        adapter.submit(rows)
        tvEmpty.visibility = if (rows.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun buildRequestRows(d: AdminDashboardData): List<AdminRow> =
        d.visitRequests.map { r ->
            val win = UiHelper.formatWindow(
                r.acceptedArrivalStart ?: r.requestedArrivalStart,
                r.acceptedArrivalEnd ?: r.requestedArrivalEnd,
                r.clinicTimezone
            )
            val sub = "${r.doctorName} · ${UiHelper.visitStatusLabel(this, r.status)}\n$win · Exp: ${UiHelper.formatTime(r.expiresAt, r.clinicTimezone)}"
            val actions = ArrayList<AdminAction>()
            when (r.status) {
                VisitStatus.PENDING -> {
                    actions.add(AdminAction(getString(R.string.action_accept), false) { respond(r.id, "ACCEPT") })
                    actions.add(AdminAction(getString(R.string.action_alt_time), false) { showAltDialog(r.id) })
                    actions.add(AdminAction(getString(R.string.action_decline), true) { respond(r.id, "DECLINE") })
                }
                VisitStatus.ACCEPTED -> {
                    actions.add(AdminAction(getString(R.string.action_mark_arrived), false) { respond(r.id, "MARK_ARRIVED") })
                    actions.add(AdminAction(getString(R.string.action_revoke), true) { respond(r.id, "REVOKE") })
                }
                VisitStatus.ARRIVED -> {
                    actions.add(AdminAction(getString(R.string.action_complete), false) { respond(r.id, "COMPLETE") })
                }
                else -> {}
            }
            AdminRow("${r.confirmationRef} · ${r.patientName}", sub, actions)
        }

    private fun buildDoctorRows(d: AdminDashboardData): List<AdminRow> =
        d.doctors.map { doc ->
            val av = doc.availability
            val sub = "${getString(Specialties.label(doc.specialty))} · ${av.shiftStatus.name}\n" +
                "${UiHelper.onSiteLabel(this, av)} · ${UiHelper.walkInLabel(this, av)}\n" +
                UiHelper.freshnessLabel(this, av)
            val actions = listOf(
                AdminAction(getString(R.string.confirm_onsite_btn), false) { verifyDoctor(doc.id, true) },
                AdminAction(getString(R.string.mark_absent_btn), true) { verifyDoctor(doc.id, false) }
            )
            AdminRow(doc.fullName, sub, actions)
        }

    private fun buildAnalyticsRows(d: AdminDashboardData): List<AdminRow> {
        val a = d.analytics
        val avgResp = a.avgResponseSeconds?.let { "${it}s" } ?: "—"
        return listOf(
            AdminRow(
                getString(R.string.tab_analytics),
                "Requests: ${a.totalRequests} (${a.demoRequests} demo / ${a.realRequests} real) · Confirmed: ${a.confirmedCount} · Declined: ${a.declinedCount}\n" +
                    "Expired: ${a.expiredCount} · Cancelled: ${a.cancelledCount} · Arrivals: ${a.confirmedArrivals}\n" +
                    "Avg Response: $avgResp · Countries: ${a.countriesCount} · Walk-in Capacity: ${a.openWalkInCapacity}",
                emptyList()
            )
        ) + d.verificationEvents.take(15).map { e ->
            AdminRow(
                "${e.doctorName} · ${e.verificationType}",
                "${e.result} · ${UiHelper.formatTime(e.timestamp)} · ${e.notes}",
                emptyList()
            )
        }
    }

    private fun showClinicPulseDialog(clinic: Clinic) {
        val statuses = arrayOf("OPEN", "TEMPORARILY_CLOSED", "CLOSED", "UNCONFIRMED")
        var selectedIdx = statuses.indexOf(clinic.clinicStatus.name).coerceAtLeast(0)

        val pad = UiHelper.dp(this, 18)
        val box = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding(pad, UiHelper.dp(this@AdminActivity, 8), pad, 0)
        }
        val waitInput = android.widget.EditText(this).apply {
            hint = getString(R.string.pulse_wait_input_hint)
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            clinic.queueWaitMinutes?.let { setText(it.toString()) }
        }
        box.addView(waitInput)

        AlertDialog.Builder(this)
            .setTitle(R.string.btn_update_pulse)
            .setSingleChoiceItems(statuses, selectedIdx) { _, which -> selectedIdx = which }
            .setView(box)
            .setPositiveButton(R.string.save) { _, _ ->
                val waitMins = waitInput.text.toString().trim().toIntOrNull()
                ApiClient.adminUpdateClinicPulse(this, clinic.id, statuses[selectedIdx], waitMins) { res ->
                    when (res) {
                        is ApiResult.Ok -> loadDashboard()
                        is ApiResult.Err -> UiHelper.toastText(this, res.message)
                    }
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun showVerifyPassDialog() {
        val pad = UiHelper.dp(this, 18)
        val box = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding(pad, UiHelper.dp(this@AdminActivity, 8), pad, 0)
        }
        val input = android.widget.EditText(this).apply {
            hint = getString(R.string.verify_pass_hint)
            inputType = android.text.InputType.TYPE_CLASS_TEXT
        }
        box.addView(input)

        AlertDialog.Builder(this)
            .setTitle(R.string.verify_pass_title)
            .setView(box)
            .setPositiveButton(R.string.btn_check_in_now) { _, _ ->
                val token = input.text.toString().trim()
                if (token.isNotBlank()) {
                    ApiClient.checkInVisitPass(this, token) { res ->
                        when (res) {
                            is ApiResult.Ok -> {
                                UiHelper.toastText(this, "${res.data.verificationStatus}: ${res.data.message}")
                                loadDashboard()
                            }
                            is ApiResult.Err -> UiHelper.toastText(this, "${res.code}: ${res.message}")
                        }
                    }
                }
            }
            .setNeutralButton(R.string.btn_verify_only) { _, _ ->
                val token = input.text.toString().trim()
                if (token.isNotBlank()) {
                    ApiClient.verifyVisitPass(this, token) { res ->
                        when (res) {
                            is ApiResult.Ok -> {
                                val v = res.data.visit
                                val extra = if (v != null) "\n${v.confirmationRef} · ${v.patientName} · ${v.doctorName}" else ""
                                AlertDialog.Builder(this)
                                    .setTitle(res.data.verificationStatus)
                                    .setMessage("${res.data.message}$extra")
                                    .setPositiveButton(R.string.save, null)
                                    .show()
                            }
                            is ApiResult.Err -> UiHelper.toastText(this, "${res.code}: ${res.message}")
                        }
                    }
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun showAltDialog(visitId: String) {
        val options = arrayOf("+30 min", "+60 min", "+90 min")
        val offsets = intArrayOf(30, 60, 90)
        AlertDialog.Builder(this)
            .setTitle(R.string.action_alt_time)
            .setItems(options) { _, which ->
                val start = System.currentTimeMillis() + offsets[which] * 60_000L
                val end = start + 30 * 60_000L
                ApiClient.respondToVisit(this, visitId, "ALTERNATIVE_TIME", "Alternative window offered by clinic", start, end) { res ->
                    when (res) {
                        is ApiResult.Ok -> loadDashboard()
                        is ApiResult.Err -> UiHelper.toastText(this, res.message)
                    }
                }
            }
            .show()
    }

    private fun respond(visitId: String, action: String) {
        ApiClient.respondToVisit(this, visitId, action) { res ->
            when (res) {
                is ApiResult.Ok -> loadDashboard()
                is ApiResult.Err -> UiHelper.toastText(this, res.message)
            }
        }
    }

    private fun showClinicQueueDialog(clinic: Clinic) {
        ApiClient.getClinicQueue(this, clinic.id) { res ->
            if (isFinishing || isDestroyed) return@getClinicQueue
            when (res) {
                is ApiResult.Ok -> {
                    val q = res.data
                    val summary = buildString {
                        append("${q.clinicName} (${q.queueDate})\n")
                        append("Waiting: ${q.waitingCount} · Called: ${q.calledCount} · In Service: ${q.inServiceCount} · Completed: ${q.completedCount}\n")
                        if (q.queuePaused) append("${getString(R.string.queue_paused_notice)}\n")
                        append("\n")
                        if (q.entries.isEmpty()) {
                            append(getString(R.string.list_empty))
                        } else {
                            for (e in q.entries.take(10)) {
                                append("• ${e.ticketNumber} [${e.status}] ${e.patientName}\n")
                            }
                        }
                    }
                    AlertDialog.Builder(this)
                        .setTitle(R.string.live_queue_title)
                        .setMessage(summary)
                        .setPositiveButton(R.string.btn_call_next) { _, _ ->
                            ApiClient.callNextInQueue(this, clinic.id) { cRes ->
                                when (cRes) {
                                    is ApiResult.Ok -> {
                                        UiHelper.toastText(this, "Called ${cRes.data.ticketNumber}")
                                        showClinicQueueDialog(clinic)
                                    }
                                    is ApiResult.Err -> UiHelper.toastText(this, cRes.message)
                                }
                            }
                        }
                        .setNeutralButton(if (q.queuePaused) R.string.btn_resume_queue else R.string.btn_pause_queue) { _, _ ->
                            ApiClient.setClinicQueuePaused(this, clinic.id, !q.queuePaused) {
                                showClinicQueueDialog(clinic)
                            }
                        }
                        .setNegativeButton(R.string.cancel, null)
                        .show()
                }
                is ApiResult.Err -> {
                    val msg = if (res.httpStatus == 404) getString(R.string.backend_upgrade_required) else res.message
                    UiHelper.toastText(this, msg)
                }
            }
        }
    }

    private fun verifyDoctor(doctorId: String, present: Boolean) {
        ApiClient.adminVerifyDoctor(this, doctorId, present) { res ->
            when (res) {
                is ApiResult.Ok -> loadDashboard()
                is ApiResult.Err -> UiHelper.toastText(this, res.message)
            }
        }
    }
}
