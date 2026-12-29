package com.doktortop.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatActivity
import com.doktortop.app.data.ApiClient
import com.doktortop.app.data.ApiResult
import com.doktortop.app.data.AppPrefs
import com.doktortop.app.data.ClinicStatus
import com.doktortop.app.data.DoctorProfile
import com.doktortop.app.data.Rules
import com.doktortop.app.data.Specialties
import com.doktortop.app.util.Geo
import com.doktortop.app.util.IntlFormat
import com.doktortop.app.util.RealtimeStream
import com.doktortop.app.util.UiHelper
import com.doktortop.app.util.UserLocation
import com.google.android.material.button.MaterialButton

/**
 * Screen C — Doctor Profile.
 * Live SSE-synced verified availability, sourced qualifications, queue wait transparency,
 * Go-Ready Confirmation CTA, and authentic verified-visit reviews only.
 */
class DoctorDetailActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_ID = "doctor_id"
    }

    private var doctorId: String = ""
    private var doctor: DoctorProfile? = null
    private var stream: RealtimeStream? = null

    private lateinit var progress: ProgressBar
    private lateinit var content: View
    private lateinit var infoContainer: LinearLayout
    private lateinit var reviewsContainer: LinearLayout
    private lateinit var tvNoReviews: TextView
    private lateinit var btnConfirm: MaterialButton
    private lateinit var tvConfirmHint: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        doctorId = intent.getStringExtra(EXTRA_ID) ?: ""
        if (doctorId.isBlank()) {
            UiHelper.toast(this, R.string.doctor_not_found)
            finish()
            return
        }
        setContentView(R.layout.activity_doctor_detail)

        findViewById<TextView>(R.id.tvBack).setOnClickListener { finish() }
        findViewById<TextView>(R.id.tvDemoBanner).visibility =
            if (AppPrefs.isDemoMode(this)) View.VISIBLE else View.GONE

        progress = findViewById(R.id.progressDetail)
        content = findViewById(R.id.detailContent)
        infoContainer = findViewById(R.id.infoContainer)
        reviewsContainer = findViewById(R.id.reviewsContainer)
        tvNoReviews = findViewById(R.id.tvNoReviews)
        btnConfirm = findViewById(R.id.btnConfirmBeforeTravel)
        tvConfirmHint = findViewById(R.id.tvConfirmHint)

        btnConfirm.setOnClickListener {
            val d = doctor ?: return@setOnClickListener
            startActivity(
                Intent(this, ConfirmVisitActivity::class.java)
                    .putExtra(ConfirmVisitActivity.EXTRA_DOCTOR_ID, d.id)
            )
        }

        findViewById<MaterialButton>(R.id.btnRoute).setOnClickListener {
            val d = doctor ?: return@setOnClickListener
            Geo.openRoute(this, d.clinic.latitude, d.clinic.longitude)
        }

        findViewById<MaterialButton>(R.id.btnCallClinic).setOnClickListener {
            val phone = doctor?.clinic?.contactPhone ?: return@setOnClickListener
            if (phone.isNotBlank()) {
                startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$phone")))
            }
        }

        stream = RealtimeStream(this, onEvent = { loadDoctor() })
    }

    override fun onResume() {
        super.onResume()
        loadDoctor()
        stream?.start()
    }

    override fun onPause() {
        stream?.stop()
        super.onPause()
    }

    private fun loadDoctor() {
        progress.visibility = View.VISIBLE
        ApiClient.getDoctorDetail(this, doctorId, UserLocation.lat, UserLocation.lng) { res ->
            if (isFinishing || isDestroyed) return@getDoctorDetail
            progress.visibility = View.GONE
            when (res) {
                is ApiResult.Ok -> {
                    doctor = res.data
                    bind(res.data)
                }
                is ApiResult.Err -> UiHelper.toastText(this, res.message)
            }
        }
    }

    private fun bind(doc: DoctorProfile) {
        val av = doc.availability
        findViewById<TextView>(R.id.tvAvatarLarge).text = doc.initials
        findViewById<TextView>(R.id.tvDetailName).text = doc.fullName
        findViewById<TextView>(R.id.tvDetailSpecialty).text = getString(Specialties.label(doc.specialty))

        val tvClinic = findViewById<TextView>(R.id.tvBadgeClinic)
        tvClinic.text = UiHelper.clinicStatusLabel(this, av.clinicStatus)
        tvClinic.setBackgroundResource(
            when (av.clinicStatus) {
                ClinicStatus.OPEN -> R.drawable.bg_badge_on
                ClinicStatus.UNCONFIRMED -> R.drawable.bg_badge_warn
                else -> R.drawable.bg_badge_err
            }
        )
        tvClinic.setTextColor(
            getColor(
                when (av.clinicStatus) {
                    ClinicStatus.OPEN -> R.color.status_green
                    ClinicStatus.UNCONFIRMED -> R.color.status_amber
                    else -> R.color.status_red
                }
            )
        )

        val tvOnSite = findViewById<TextView>(R.id.tvBadgeOnSite)
        tvOnSite.text = UiHelper.onSiteLabel(this, av)
        tvOnSite.setBackgroundResource(if (av.doctorVerifiedOnSite) R.drawable.bg_badge_on else R.drawable.bg_badge_off)
        tvOnSite.setTextColor(getColor(if (av.doctorVerifiedOnSite) R.color.status_green else R.color.status_neutral))

        val tvWalkIn = findViewById<TextView>(R.id.tvBadgeWalkIn)
        tvWalkIn.text = UiHelper.walkInLabel(this, av)
        tvWalkIn.setBackgroundResource(if (av.acceptingWalkInsNow) R.drawable.bg_badge_on else R.drawable.bg_badge_warn)
        tvWalkIn.setTextColor(getColor(if (av.acceptingWalkInsNow) R.color.status_green else R.color.status_amber))

        findViewById<TextView>(R.id.tvDetailFreshness).text = UiHelper.freshnessLabel(this, av)

        btnConfirm.isEnabled = av.acceptingWalkInsNow
        btnConfirm.alpha = if (av.acceptingWalkInsNow) 1f else 0.5f
        tvConfirmHint.setText(
            if (av.acceptingWalkInsNow) R.string.confirm_disclaimer_short
            else R.string.confirm_disabled_reason
        )

        infoContainer.removeAllViews()
        val lang = AppPrefs.language(this)
        addInfo(R.string.workplace, doc.clinic.name)
        addInfo(R.string.work_address, "${doc.clinic.address} (${doc.clinic.locationSummary()})")
        val tzLine = listOfNotNull(doc.clinic.localClockLabel, doc.clinic.timezone).joinToString(" · ")
        addInfo(R.string.clinic_timezone_label, tzLine)
        doc.distanceKm?.let { km ->
            val mins = Rules.estimatedDriveMinutes(km)
            addInfo(R.string.distance, "${getString(R.string.distance_km, Geo.format1(km))} (~$mins min)")
        }
        val waitText = if (doc.queueWaitAvailable && doc.queueWaitMinutes != null) {
            getString(R.string.wait_time_minutes, doc.queueWaitMinutes)
        } else {
            getString(R.string.wait_time_unavailable)
        }
        addInfo(R.string.queue_wait_title, waitText)
        addInfo(R.string.qualifications_label, doc.localizedQualifications(lang))
        if (doc.credentials.isNotEmpty()) {
            val credSummary = doc.credentials.joinToString("\n") { c ->
                "${c.licensingAuthority} (${c.issuingCountryCode}) — ${c.verificationStatus} [${c.credentialReference}]"
            }
            addInfo(R.string.credentials_label, credSummary)
        }
        doc.experienceYears?.let { addInfo(R.string.experience, getString(R.string.experience_years, it)) }
        addInfo(R.string.languages_label, doc.languages.joinToString(", ").uppercase())
        val feeVal = doc.consultationFee?.takeIf { it.verified }?.let {
            "${IntlFormat.formatMoney(it.minorUnits, it.currencyCode)} (${it.currencyCode})"
        } ?: getString(R.string.fee_unverified_full)
        addInfo(R.string.consultation_fee_label, feeVal)
        if (doc.workingSchedule.isNotEmpty()) {
            addInfo(
                R.string.schedule_label,
                doc.workingSchedule.entries.joinToString(" · ") { "${it.key}: ${it.value}" } + " (${doc.clinic.timezone})"
            )
        }
        addInfo(R.string.contact_label, doc.clinic.contactPhone)

        reviewsContainer.removeAllViews()
        tvNoReviews.visibility = if (doc.reviews.isEmpty()) View.VISIBLE else View.GONE
        for (r in doc.reviews) {
            val v = layoutInflater.inflate(R.layout.item_review, reviewsContainer, false)
            v.findViewById<TextView>(R.id.tvReviewName).text = "${r.authorName} ✓"
            v.findViewById<TextView>(R.id.tvReviewStars).text = "★".repeat(r.stars)
            val tvComment = v.findViewById<TextView>(R.id.tvReviewComment)
            if (r.comment.isBlank()) tvComment.visibility = View.GONE else tvComment.text = r.comment
            reviewsContainer.addView(v)
        }
    }

    private fun addInfo(@StringRes label: Int, value: String) {
        if (value.isBlank()) return
        val v = layoutInflater.inflate(R.layout.item_info_row, infoContainer, false)
        v.findViewById<TextView>(R.id.tvLabel).setText(label)
        v.findViewById<TextView>(R.id.tvValue).text = value
        infoContainer.addView(v)
    }
}
