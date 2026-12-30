package com.doktortop.app

import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.StringRes
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.doktortop.app.data.ApiClient
import com.doktortop.app.data.ApiResult
import com.doktortop.app.data.Specialties
import com.doktortop.app.data.VisitRequest
import com.doktortop.app.data.VisitStatus
import com.doktortop.app.util.Geo
import com.doktortop.app.util.QrRenderer
import com.doktortop.app.util.RealtimeStream
import com.doktortop.app.util.UiHelper
import com.google.android.material.button.MaterialButton

/**
 * Screen E — Visit Pass.
 * Displays confirmation reference, non-PII scannable QR code, doctor, clinic,
 * confirmed arrival window, confirmation & expiration timestamps, queue wait info, and directions.
 */
class VisitPassActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_VISIT_ID = "visit_id"
    }

    private var visitId: String = ""
    private var visit: VisitRequest? = null
    private var stream: RealtimeStream? = null

    private lateinit var tvStatus: TextView
    private lateinit var tvRef: TextView
    private lateinit var ivQr: ImageView
    private lateinit var details: LinearLayout
    private lateinit var btnCancel: MaterialButton
    private lateinit var btnLiveQueue: MaterialButton

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        visitId = intent.getStringExtra(EXTRA_VISIT_ID) ?: ""
        if (visitId.isBlank()) {
            finish()
            return
        }
        setContentView(R.layout.activity_visit_pass)

        findViewById<TextView>(R.id.tvBack).setOnClickListener { finish() }
        tvStatus = findViewById(R.id.tvPassStatus)
        tvRef = findViewById(R.id.tvPassRef)
        ivQr = findViewById(R.id.ivPassQr)
        details = findViewById(R.id.passDetailsContainer)
        btnCancel = findViewById(R.id.btnPassCancel)
        btnLiveQueue = findViewById(R.id.btnPassLiveQueue)

        findViewById<MaterialButton>(R.id.btnPassDirections).setOnClickListener {
            val v = visit ?: return@setOnClickListener
            Geo.openRoute(this, v.clinicLatitude, v.clinicLongitude)
        }
        findViewById<MaterialButton>(R.id.btnPassPrepare).setOnClickListener {
            startActivity(android.content.Intent(this, VisitPrepActivity::class.java).putExtra(VisitPrepActivity.EXTRA_VISIT_ID, visitId))
        }
        findViewById<MaterialButton>(R.id.btnPassLanguageBridge).setOnClickListener {
            startActivity(android.content.Intent(this, LanguageBridgeActivity::class.java))
        }
        btnLiveQueue.setOnClickListener {
            startActivity(android.content.Intent(this, LiveQueueActivity::class.java))
        }
        btnCancel.setOnClickListener { confirmCancel() }

        stream = RealtimeStream(this, onEvent = { ev ->
            if (ev == "visit_request_updated") loadVisit()
        })
    }

    override fun onResume() {
        super.onResume()
        loadVisit()
        stream?.start()
    }

    override fun onPause() {
        stream?.stop()
        super.onPause()
    }

    private fun loadVisit() {
        ApiClient.getVisitRequest(this, visitId) { res ->
            if (isFinishing || isDestroyed) return@getVisitRequest
            if (res is ApiResult.Ok) bind(res.data)
            else if (res is ApiResult.Err) UiHelper.toastText(this, res.message)
        }
    }

    private fun bind(v: VisitRequest) {
        visit = v
        tvStatus.text = "✓ ${UiHelper.visitStatusLabel(this, v.status)}"
        if (v.status == VisitStatus.ACCEPTED || v.status == VisitStatus.ARRIVED || v.status == VisitStatus.COMPLETED) {
            tvStatus.setBackgroundResource(R.drawable.bg_badge_on)
            tvStatus.setTextColor(getColor(R.color.status_green))
        } else {
            tvStatus.setBackgroundResource(R.drawable.bg_badge_err)
            tvStatus.setTextColor(getColor(R.color.status_red))
        }

        tvRef.text = v.confirmationRef
        val qrPayload = v.visitPassQrPayload ?: "DOCTORTOP:VISIT:${v.confirmationRef}"
        QrRenderer.render(qrPayload, 520)?.let { ivQr.setImageBitmap(it) }

        details.removeAllViews()
        addRow(R.string.role_doctor, "${v.doctorName} (${getString(Specialties.label(v.doctorSpecialty))})")
        addRow(R.string.workplace, v.clinicName)
        addRow(R.string.work_address, v.clinicAddress)
        addRow(R.string.clinic_timezone_label, v.clinicTimezone)
        addRow(
            R.string.arrival_window_label,
            UiHelper.formatWindow(v.acceptedArrivalStart ?: v.requestedArrivalStart, v.acceptedArrivalEnd ?: v.requestedArrivalEnd, v.clinicTimezone)
        )
        addRow(R.string.confirmed_at_label, UiHelper.formatTime(v.respondedAt ?: v.updatedAt, v.clinicTimezone))
        addRow(R.string.expiration_label, UiHelper.formatTime(v.expiresAt, v.clinicTimezone))
        val waitStr = if (v.queueWaitAvailable && v.queueWaitMinutes != null) {
            getString(R.string.wait_time_minutes, v.queueWaitMinutes)
        } else {
            getString(R.string.wait_time_unavailable)
        }
        addRow(R.string.queue_wait_title, waitStr)
        if (v.patientNote.isNotBlank()) addRow(R.string.visit_note_label, v.patientNote)
        if (v.responseMessage.isNotBlank()) addRow(R.string.clinic_note_label, v.responseMessage)

        btnCancel.visibility = if (v.status == VisitStatus.ACCEPTED) View.VISIBLE else View.GONE
        btnLiveQueue.visibility = if (v.status == VisitStatus.ARRIVED) View.VISIBLE else View.GONE
    }

    private fun addRow(@StringRes label: Int, value: String) {
        val v = layoutInflater.inflate(R.layout.item_info_row, details, false)
        v.findViewById<TextView>(R.id.tvLabel).setText(label)
        v.findViewById<TextView>(R.id.tvValue).text = value
        details.addView(v)
    }

    private fun confirmCancel() {
        AlertDialog.Builder(this)
            .setTitle(R.string.btn_cancel_request)
            .setMessage(R.string.confirm_cancel_visit_msg)
            .setPositiveButton(R.string.yes) { _, _ ->
                ApiClient.patientActOnVisit(this, visitId, "CANCEL") { res ->
                    when (res) {
                        is ApiResult.Ok -> bind(res.data)
                        is ApiResult.Err -> UiHelper.toastText(this, res.message)
                    }
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }
}
