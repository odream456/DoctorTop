package com.doktortop.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.ProgressBar
import android.widget.RadioGroup
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.doktortop.app.data.ApiClient
import com.doktortop.app.data.ApiResult
import com.doktortop.app.data.Specialties
import com.doktortop.app.data.VisitRequest
import com.doktortop.app.data.VisitStatus
import com.doktortop.app.util.RealtimeStream
import com.doktortop.app.util.UiHelper
import com.doktortop.app.util.UserLocation
import com.google.android.material.button.MaterialButton

/**
 * Screen D — Go-Ready Confirmation™ workflow.
 * Real-time state progression: REQUEST SENT -> CLINIC RESPONDING -> ACCEPTED / ALTERNATIVE TIME / UNAVAILABLE / EXPIRED.
 */
class ConfirmVisitActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_DOCTOR_ID = "doctor_id"
        const val EXTRA_VISIT_ID = "visit_id"
    }

    private var doctorId: String? = null
    private var visitId: String? = null
    private var currentVisit: VisitRequest? = null
    private var stream: RealtimeStream? = null

    private lateinit var tvDoctorName: TextView
    private lateinit var tvClinic: TextView
    private lateinit var formBox: View
    private lateinit var trackerBox: View
    private lateinit var progress: ProgressBar
    private lateinit var tvRef: TextView
    private lateinit var tvState: TextView
    private lateinit var tvSteps: TextView
    private lateinit var tvMessage: TextView
    private lateinit var btnPass: MaterialButton
    private lateinit var btnAcceptAlt: MaterialButton
    private lateinit var btnCancel: MaterialButton
    private lateinit var btnSend: MaterialButton
    private lateinit var radioGroup: RadioGroup
    private lateinit var etVisitNote: com.google.android.material.textfield.TextInputEditText

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_confirm_visit)

        doctorId = intent.getStringExtra(EXTRA_DOCTOR_ID)
        visitId = intent.getStringExtra(EXTRA_VISIT_ID)

        findViewById<TextView>(R.id.tvBack).setOnClickListener { finish() }
        tvDoctorName = findViewById(R.id.tvConfirmDoctorName)
        tvClinic = findViewById(R.id.tvConfirmClinic)
        formBox = findViewById(R.id.requestFormBox)
        trackerBox = findViewById(R.id.liveTrackerBox)
        progress = findViewById(R.id.progressConfirm)
        tvRef = findViewById(R.id.tvTrackerRef)
        tvState = findViewById(R.id.tvTrackerState)
        tvSteps = findViewById(R.id.tvTrackerSteps)
        tvMessage = findViewById(R.id.tvTrackerMessage)
        btnPass = findViewById(R.id.btnOpenVisitPass)
        btnAcceptAlt = findViewById(R.id.btnAcceptAlternative)
        btnCancel = findViewById(R.id.btnCancelVisit)
        btnSend = findViewById(R.id.btnSendConfirm)
        radioGroup = findViewById(R.id.radioArrivalGroup)
        etVisitNote = findViewById(R.id.etVisitNote)

        btnSend.setOnClickListener { submitRequest() }
        btnPass.setOnClickListener {
            val v = currentVisit ?: return@setOnClickListener
            startActivity(Intent(this, VisitPassActivity::class.java).putExtra(VisitPassActivity.EXTRA_VISIT_ID, v.id))
        }
        btnAcceptAlt.setOnClickListener { acceptAlternative() }
        btnCancel.setOnClickListener { confirmCancel() }
        findViewById<MaterialButton>(R.id.btnEmergencyInline).setOnClickListener {
            UiHelper.openEmergencyDialog(this)
        }

        stream = RealtimeStream(this, onEvent = { ev ->
            if (ev == "visit_request_updated" && visitId != null) {
                refreshVisit()
            }
        })

        if (visitId != null) {
            formBox.visibility = View.GONE
            trackerBox.visibility = View.VISIBLE
            refreshVisit()
        } else if (doctorId != null) {
            loadDoctorHeader(doctorId!!)
        } else {
            finish()
        }
    }

    override fun onResume() {
        super.onResume()
        if (visitId != null) refreshVisit()
        stream?.start()
    }

    override fun onPause() {
        stream?.stop()
        super.onPause()
    }

    private fun loadDoctorHeader(id: String) {
        progress.visibility = View.VISIBLE
        ApiClient.getDoctorDetail(this, id, UserLocation.lat, UserLocation.lng) { res ->
            if (isFinishing || isDestroyed) return@getDoctorDetail
            progress.visibility = View.GONE
            if (res is ApiResult.Ok) {
                val d = res.data
                tvDoctorName.text = "${d.fullName} · ${getString(Specialties.label(d.specialty))}"
                tvClinic.text = "${d.clinic.name}\n${d.clinic.address}"
            } else if (res is ApiResult.Err) {
                UiHelper.toastText(this, res.message)
            }
        }
    }

    private fun submitRequest() {
        val docId = doctorId ?: return
        val now = System.currentTimeMillis()
        val (offsetMins, windowMins) = when (radioGroup.checkedRadioButtonId) {
            R.id.rbWindow60 -> 30 to 30
            R.id.rbWindow120 -> 60 to 60
            else -> 10 to 30
        }
        val startMs = now + offsetMins * 60_000L
        val endMs = startMs + windowMins * 60_000L

        val note = etVisitNote.text?.toString()?.trim() ?: ""
        btnSend.isEnabled = false
        progress.visibility = View.VISIBLE
        ApiClient.createVisitRequest(this, docId, windowMins, startMs, endMs, note) { res ->
            if (isFinishing || isDestroyed) return@createVisitRequest
            progress.visibility = View.GONE
            btnSend.isEnabled = true
            when (res) {
                is ApiResult.Ok -> {
                    visitId = res.data.id
                    formBox.visibility = View.GONE
                    trackerBox.visibility = View.VISIBLE
                    renderVisit(res.data)
                }
                is ApiResult.Err -> UiHelper.toastText(this, res.message)
            }
        }
    }

    private fun refreshVisit() {
        val id = visitId ?: return
        ApiClient.getVisitRequest(this, id) { res ->
            if (isFinishing || isDestroyed) return@getVisitRequest
            if (res is ApiResult.Ok) renderVisit(res.data)
        }
    }

    private fun renderVisit(v: VisitRequest) {
        currentVisit = v
        tvDoctorName.text = "${v.doctorName} · ${getString(Specialties.label(v.doctorSpecialty))}"
        tvClinic.text = "${v.clinicName}\n${v.clinicAddress}"
        tvRef.text = v.confirmationRef
        tvState.text = UiHelper.visitStatusLabel(this, v.status)

        val win = UiHelper.formatWindow(
            v.acceptedArrivalStart ?: v.requestedArrivalStart,
            v.acceptedArrivalEnd ?: v.requestedArrivalEnd,
            v.clinicTimezone
        )
        val step1 = "✓ ${getString(R.string.step_request_sent)} (${UiHelper.formatTime(v.createdAt, v.clinicTimezone)})"
        val step2 = when (v.status) {
            VisitStatus.PENDING -> "◷ ${getString(R.string.step_clinic_responding)} (${getString(R.string.expires_at_label, UiHelper.formatTime(v.expiresAt, v.clinicTimezone))})"
            else -> "✓ ${getString(R.string.step_clinic_responded)}"
        }
        val step3 = when (v.status) {
            VisitStatus.PENDING -> "○ ${getString(R.string.step_awaiting_decision)}"
            VisitStatus.ACCEPTED, VisitStatus.ARRIVED, VisitStatus.COMPLETED ->
                "✓ ${UiHelper.visitStatusLabel(this, v.status)} — $win"
            VisitStatus.ALTERNATIVE_TIME ->
                "◷ ${getString(R.string.step_alt_proposed, win)}"
            else -> "✕ ${UiHelper.visitStatusLabel(this, v.status)}"
        }
        tvSteps.text = "$step1\n$step2\n$step3"

        if (v.responseMessage.isNotBlank()) {
            tvMessage.text = v.responseMessage
            tvMessage.visibility = View.VISIBLE
        } else {
            tvMessage.visibility = View.GONE
        }

        btnPass.visibility = if (v.status == VisitStatus.ACCEPTED || v.status == VisitStatus.ARRIVED) View.VISIBLE else View.GONE
        btnAcceptAlt.visibility = if (v.status == VisitStatus.ALTERNATIVE_TIME) View.VISIBLE else View.GONE
        btnCancel.visibility = if (v.status in setOf(VisitStatus.PENDING, VisitStatus.ALTERNATIVE_TIME, VisitStatus.ACCEPTED)) View.VISIBLE else View.GONE
    }

    private fun acceptAlternative() {
        val id = visitId ?: return
        progress.visibility = View.VISIBLE
        ApiClient.patientActOnVisit(this, id, "ACCEPT_ALTERNATIVE") { res ->
            if (isFinishing || isDestroyed) return@patientActOnVisit
            progress.visibility = View.GONE
            when (res) {
                is ApiResult.Ok -> {
                    renderVisit(res.data)
                    startActivity(Intent(this, VisitPassActivity::class.java).putExtra(VisitPassActivity.EXTRA_VISIT_ID, res.data.id))
                }
                is ApiResult.Err -> UiHelper.toastText(this, res.message)
            }
        }
    }

    private fun confirmCancel() {
        val id = visitId ?: return
        AlertDialog.Builder(this)
            .setTitle(R.string.btn_cancel_request)
            .setMessage(R.string.confirm_cancel_visit_msg)
            .setPositiveButton(R.string.yes) { _, _ ->
                ApiClient.patientActOnVisit(this, id, "CANCEL") { res ->
                    when (res) {
                        is ApiResult.Ok -> renderVisit(res.data)
                        is ApiResult.Err -> UiHelper.toastText(this, res.message)
                    }
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }
}
