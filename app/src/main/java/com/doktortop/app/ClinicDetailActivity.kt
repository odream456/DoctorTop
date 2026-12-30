package com.doktortop.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.doktortop.app.data.ApiClient
import com.doktortop.app.data.ApiResult
import com.doktortop.app.data.Clinic
import com.doktortop.app.data.ClinicDetailData
import com.doktortop.app.data.Freshness
import com.doktortop.app.ui.DoctorAdapter
import com.doktortop.app.util.Geo
import com.doktortop.app.util.RealtimeStream
import com.doktortop.app.util.UiHelper
import com.doktortop.app.util.UserLocation
import com.google.android.material.button.MaterialButton

/**
 * DoctorTop 4.0 — Clinic Details & Clinic Pulse Profile.
 * Shows verified clinic metadata, Clinic Pulse operational readiness with honest freshness,
 * opening hours in clinic local timezone, Save/Unsave clinic, directions, and associated doctors.
 */
class ClinicDetailActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_CLINIC_ID = "clinic_id"
    }

    private var clinicId: String = ""
    private var currentClinic: Clinic? = null
    private var saved = false
    private var stream: RealtimeStream? = null

    private lateinit var progress: ProgressBar
    private lateinit var tvVerifyBadge: TextView
    private lateinit var tvName: TextView
    private lateinit var tvAddress: TextView
    private lateinit var tvDesc: TextView
    private lateinit var tvPulseFreshness: TextView
    private lateinit var tvPulseBody: TextView
    private lateinit var hoursContainer: LinearLayout
    private lateinit var doctorsContainer: LinearLayout
    private lateinit var btnSave: MaterialButton
    private lateinit var btnCall: MaterialButton

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        clinicId = intent.getStringExtra(EXTRA_CLINIC_ID) ?: ""
        if (clinicId.isBlank()) {
            finish()
            return
        }
        setContentView(R.layout.activity_clinic_detail)

        findViewById<TextView>(R.id.tvBack).setOnClickListener { finish() }
        progress = findViewById(R.id.progressClinicDetail)
        tvVerifyBadge = findViewById(R.id.tvClinicVerifyBadge)
        tvName = findViewById(R.id.tvClinicDetailName)
        tvAddress = findViewById(R.id.tvClinicDetailAddress)
        tvDesc = findViewById(R.id.tvClinicDetailDesc)
        tvPulseFreshness = findViewById(R.id.tvPulseFreshnessBadge)
        tvPulseBody = findViewById(R.id.tvPulseDetailBody)
        hoursContainer = findViewById(R.id.clinicHoursContainer)
        doctorsContainer = findViewById(R.id.clinicDoctorsContainer)
        btnSave = findViewById(R.id.btnSaveClinic)
        btnCall = findViewById(R.id.btnClinicCall)

        findViewById<MaterialButton>(R.id.btnClinicDirections).setOnClickListener {
            val c = currentClinic ?: return@setOnClickListener
            Geo.openRoute(this, c.latitude, c.longitude)
        }
        btnCall.setOnClickListener {
            val phone = currentClinic?.contactPhone?.trim() ?: ""
            if (phone.isNotBlank()) {
                startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$phone")))
            }
        }
        btnSave.setOnClickListener { toggleSave() }

        stream = RealtimeStream(this, onEvent = { loadDetail() })
    }

    override fun onResume() {
        super.onResume()
        loadDetail()
        stream?.start()
    }

    override fun onPause() {
        stream?.stop()
        super.onPause()
    }

    private fun loadDetail() {
        progress.visibility = View.VISIBLE
        ApiClient.getClinicDetail(this, clinicId, UserLocation.lat, UserLocation.lng) { res ->
            if (isFinishing || isDestroyed) return@getClinicDetail
            progress.visibility = View.GONE
            when (res) {
                is ApiResult.Ok -> bind(res.data)
                is ApiResult.Err -> UiHelper.toastText(this, res.message)
            }
        }
    }

    private fun bind(data: ClinicDetailData) {
        val c = data.clinic
        currentClinic = c
        saved = c.isSaved
        updateSaveButton()

        when (c.verifiedStatus) {
            "VERIFIED" -> {
                tvVerifyBadge.setText(R.string.clinic_verified_badge)
                tvVerifyBadge.setBackgroundResource(R.drawable.bg_badge_on)
                tvVerifyBadge.setTextColor(getColor(R.color.status_green))
            }
            "DEMO" -> {
                tvVerifyBadge.setText(R.string.clinic_demo_badge)
                tvVerifyBadge.setBackgroundResource(R.drawable.bg_badge_warn)
                tvVerifyBadge.setTextColor(getColor(R.color.status_amber))
            }
            else -> {
                tvVerifyBadge.setText(R.string.clinic_unverified_badge)
                tvVerifyBadge.setBackgroundResource(R.drawable.bg_badge_off)
                tvVerifyBadge.setTextColor(getColor(R.color.status_neutral))
            }
        }

        tvName.text = c.name
        val dist = c.distanceKm?.let { " · ${Geo.formatKm(it)}" } ?: ""
        tvAddress.text = "${c.address}\n${c.locationSummary()}$dist · ${c.timezone}"
        if (c.description.isNotBlank()) {
            tvDesc.text = c.description
            tvDesc.visibility = View.VISIBLE
        } else {
            tvDesc.visibility = View.GONE
        }
        btnCall.visibility = if (c.contactPhone.isNotBlank()) View.VISIBLE else View.GONE

        // Clinic Pulse Card
        val pulse = c.effectivePulse()
        tvPulseFreshness.text = UiHelper.pulseFreshnessLabel(this, pulse)
        when (pulse.freshness) {
            Freshness.FRESH -> {
                tvPulseFreshness.setBackgroundResource(R.drawable.bg_badge_on)
                tvPulseFreshness.setTextColor(getColor(R.color.status_green))
            }
            Freshness.STALE, Freshness.OFFLINE -> {
                tvPulseFreshness.setBackgroundResource(R.drawable.bg_badge_warn)
                tvPulseFreshness.setTextColor(getColor(R.color.status_amber))
            }
            Freshness.UNKNOWN -> {
                tvPulseFreshness.setBackgroundResource(R.drawable.bg_badge_off)
                tvPulseFreshness.setTextColor(getColor(R.color.status_neutral))
            }
        }

        val pulseText = StringBuilder(UiHelper.pulseSummaryLines(this, pulse))
        if (pulse.nextAvailableWindowStart != null && pulse.nextAvailableWindowEnd != null) {
            pulseText.append("\n").append(getString(R.string.pulse_next_window)).append(": ")
                .append(UiHelper.formatWindow(pulse.nextAvailableWindowStart, pulse.nextAvailableWindowEnd, c.timezone))
        }
        tvPulseBody.text = pulseText.toString()

        // Opening Hours
        hoursContainer.removeAllViews()
        if (c.openingHours.isEmpty()) {
            val tv = TextView(this).apply {
                text = getString(R.string.pulse_unknown)
                setTextColor(getColor(R.color.text_muted))
            }
            hoursContainer.addView(tv)
        } else {
            for ((k, v) in c.openingHours) {
                val row = layoutInflater.inflate(R.layout.item_info_row, hoursContainer, false)
                row.findViewById<TextView>(R.id.tvLabel).text = k.replace("_", " ").uppercase()
                row.findViewById<TextView>(R.id.tvValue).text = v
                hoursContainer.addView(row)
            }
        }

        // Associated Doctors
        doctorsContainer.removeAllViews()
        if (data.doctors.isEmpty()) {
            val empty = TextView(this).apply {
                text = getString(R.string.list_empty)
                setTextColor(getColor(R.color.text_muted))
            }
            doctorsContainer.addView(empty)
        } else {
            for (doc in data.doctors) {
                val v = LayoutInflater.from(this).inflate(R.layout.item_doctor, doctorsContainer, false)
                DoctorAdapter.VH(v).bind(
                    doc,
                    onClick = {
                        startActivity(Intent(this, DoctorDetailActivity::class.java).putExtra(DoctorDetailActivity.EXTRA_ID, it.id))
                    },
                    onDirections = { Geo.openRoute(this, it.clinic.latitude, it.clinic.longitude) },
                    onConfirm = {
                        startActivity(Intent(this, ConfirmVisitActivity::class.java).putExtra(ConfirmVisitActivity.EXTRA_DOCTOR_ID, it.id))
                    }
                )
                doctorsContainer.addView(v)
            }
        }
    }

    private fun updateSaveButton() {
        btnSave.setText(if (saved) R.string.btn_saved_clinic else R.string.btn_save_clinic)
    }

    private fun toggleSave() {
        btnSave.isEnabled = false
        val onResult: (ApiResult<Boolean>) -> Unit = { res ->
            if (!isFinishing && !isDestroyed) {
                btnSave.isEnabled = true
                when (res) {
                    is ApiResult.Ok -> {
                        saved = res.data
                        updateSaveButton()
                    }
                    is ApiResult.Err -> UiHelper.toastText(this, res.message)
                }
            }
        }
        if (saved) ApiClient.unsaveClinic(this, clinicId, onResult)
        else ApiClient.saveClinic(this, clinicId, onResult)
    }
}
