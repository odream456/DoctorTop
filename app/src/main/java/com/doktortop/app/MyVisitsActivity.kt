package com.doktortop.app

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.doktortop.app.data.ApiClient
import com.doktortop.app.data.ApiResult
import com.doktortop.app.data.LocalCache
import com.doktortop.app.data.VisitRequest
import com.doktortop.app.data.VisitStatus
import com.doktortop.app.util.NavHelper
import com.doktortop.app.util.RealtimeStream
import com.doktortop.app.util.UiHelper
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup

/**
 * DoctorTop 4.0 — My Visits & Persisted Visit History.
 * Organizes patient requests into Pending, Upcoming, Completed, and Cancelled with offline fallback.
 */
class MyVisitsActivity : AppCompatActivity() {

    private var activeTab = 1 // 0=Pending, 1=Upcoming, 2=Completed, 3=Cancelled
    private var allVisits: List<VisitRequest> = emptyList()
    private var stream: RealtimeStream? = null

    private lateinit var progress: ProgressBar
    private lateinit var tvOffline: TextView
    private lateinit var tvEmpty: TextView
    private lateinit var container: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_my_visits)
        NavHelper.bind(this, NavHelper.Tab.VISITS)

        progress = findViewById(R.id.progressVisits)
        tvOffline = findViewById(R.id.tvVisitsOffline)
        tvEmpty = findViewById(R.id.tvVisitsEmpty)
        container = findViewById(R.id.visitsListContainer)

        findViewById<MaterialButtonToggleGroup>(R.id.toggleVisitsTab)
            .addOnButtonCheckedListener { _, checkedId, isChecked ->
                if (!isChecked) return@addOnButtonCheckedListener
                activeTab = when (checkedId) {
                    R.id.btnVisitsPending -> 0
                    R.id.btnVisitsCompleted -> 2
                    R.id.btnVisitsCancelled -> 3
                    else -> 1
                }
                render()
            }

        stream = RealtimeStream(this, onEvent = { ev ->
            if (ev == "visit_request_updated") loadVisits()
        })
    }

    override fun onResume() {
        super.onResume()
        NavHelper.bind(this, NavHelper.Tab.VISITS)
        loadVisits()
        stream?.start()
    }

    override fun onPause() {
        stream?.stop()
        super.onPause()
    }

    private fun loadVisits() {
        progress.visibility = View.VISIBLE
        ApiClient.listVisitRequests(this) { res ->
            if (isFinishing || isDestroyed) return@listVisitRequests
            progress.visibility = View.GONE
            when (res) {
                is ApiResult.Ok -> {
                    tvOffline.visibility = View.GONE
                    allVisits = res.data
                    render()
                }
                is ApiResult.Err -> {
                    if (res.httpStatus == 401) {
                        UiHelper.logout(this)
                        return@listVisitRequests
                    }
                    val cached = LocalCache.loadCachedVisits(this)
                    if (cached != null) {
                        tvOffline.text = getString(R.string.offline_cached_banner, UiHelper.formatTime(cached.syncedAt))
                        tvOffline.visibility = View.VISIBLE
                        allVisits = cached.data
                    } else {
                        tvOffline.text = getString(R.string.network_error_banner, res.message)
                        tvOffline.visibility = View.VISIBLE
                        allVisits = emptyList()
                    }
                    render()
                }
            }
        }
    }

    private fun render() {
        val filtered = when (activeTab) {
            0 -> allVisits.filter { it.status == VisitStatus.PENDING || it.status == VisitStatus.ALTERNATIVE_TIME }
            1 -> allVisits.filter { it.status == VisitStatus.ACCEPTED || it.status == VisitStatus.ARRIVED }
            2 -> allVisits.filter { it.status == VisitStatus.COMPLETED }
            else -> allVisits.filter { it.status in setOf(VisitStatus.CANCELLED, VisitStatus.UNAVAILABLE, VisitStatus.EXPIRED) }
        }
        container.removeAllViews()
        tvEmpty.visibility = if (filtered.isEmpty()) View.VISIBLE else View.GONE

        for (v in filtered) {
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(R.drawable.bg_card)
                val pad = UiHelper.dp(this@MyVisitsActivity, 14)
                setPadding(pad, pad, pad, pad)
                val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                lp.bottomMargin = UiHelper.dp(this@MyVisitsActivity, 10)
                layoutParams = lp
            }

            val badge = TextView(this).apply {
                text = "${v.confirmationRef} · ${UiHelper.visitStatusLabel(this@MyVisitsActivity, v.status)}"
                setTextColor(
                    when (v.status) {
                        VisitStatus.ACCEPTED, VisitStatus.ARRIVED, VisitStatus.COMPLETED -> getColor(R.color.status_green)
                        VisitStatus.PENDING, VisitStatus.ALTERNATIVE_TIME -> getColor(R.color.status_amber)
                        else -> getColor(R.color.status_red)
                    }
                )
                textSize = 12f
                setTypeface(null, android.graphics.Typeface.BOLD)
            }
            val title = TextView(this).apply {
                text = "${v.doctorName}\n${v.clinicName}"
                setTextColor(getColor(R.color.text_primary))
                textSize = 15f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setPadding(0, UiHelper.dp(this@MyVisitsActivity, 4), 0, 0)
            }
            val win = UiHelper.formatWindow(
                v.acceptedArrivalStart ?: v.requestedArrivalStart,
                v.acceptedArrivalEnd ?: v.requestedArrivalEnd,
                v.clinicTimezone
            )
            val meta = TextView(this).apply {
                val note = if (v.patientNote.isNotBlank()) "\n${getString(R.string.visit_note_label)}: ${v.patientNote}" else ""
                text = "$win$note"
                setTextColor(getColor(R.color.text_secondary))
                textSize = 13f
                setPadding(0, UiHelper.dp(this@MyVisitsActivity, 4), 0, 0)
            }
            card.addView(badge)
            card.addView(title)
            card.addView(meta)

            val btn = MaterialButton(this).apply {
                isAllCaps = false
                textSize = 13f
                val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                lp.topMargin = UiHelper.dp(this@MyVisitsActivity, 8)
                layoutParams = lp
                if (v.status == VisitStatus.ACCEPTED || v.status == VisitStatus.ARRIVED) {
                    setText(R.string.btn_open_visit_pass)
                    setOnClickListener {
                        startActivity(Intent(this@MyVisitsActivity, VisitPassActivity::class.java).putExtra(VisitPassActivity.EXTRA_VISIT_ID, v.id))
                    }
                } else {
                    setText(R.string.goready_title)
                    setOnClickListener {
                        startActivity(Intent(this@MyVisitsActivity, ConfirmVisitActivity::class.java).putExtra(ConfirmVisitActivity.EXTRA_VISIT_ID, v.id))
                    }
                }
            }
            card.addView(btn)

            if (v.status in setOf(VisitStatus.PENDING, VisitStatus.ACCEPTED, VisitStatus.ALTERNATIVE_TIME)) {
                val btnPrep = MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                    setText(R.string.btn_prepare_visit)
                    isAllCaps = false
                    textSize = 12f
                    setOnClickListener {
                        startActivity(Intent(this@MyVisitsActivity, VisitPrepActivity::class.java).putExtra(VisitPrepActivity.EXTRA_VISIT_ID, v.id))
                    }
                }
                card.addView(btnPrep)
            }
            if (v.status == VisitStatus.ARRIVED) {
                val btnQ = MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                    setText(R.string.btn_open_live_queue)
                    isAllCaps = false
                    textSize = 12f
                    setOnClickListener {
                        startActivity(Intent(this@MyVisitsActivity, LiveQueueActivity::class.java))
                    }
                }
                card.addView(btnQ)
            }
            if (v.status == VisitStatus.COMPLETED) {
                val btnRev = MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                    setText(R.string.btn_leave_review)
                    isAllCaps = false
                    textSize = 12f
                    setOnClickListener { showVerifiedReviewDialog(v) }
                }
                card.addView(btnRev)
            }

            container.addView(card)
        }
    }

    private fun showVerifiedReviewDialog(v: VisitRequest) {
        val pad = UiHelper.dp(this, 18)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, UiHelper.dp(this@MyVisitsActivity, 8), pad, 0)
        }
        val ratingBar = android.widget.RatingBar(this).apply {
            numStars = 5
            stepSize = 1f
            rating = 5f
        }
        val etComment = android.widget.EditText(this).apply {
            hint = getString(R.string.review_comment_hint)
        }
        val cbAnon = android.widget.CheckBox(this).apply {
            setText(R.string.review_anonymous)
        }
        box.addView(ratingBar)
        box.addView(etComment)
        box.addView(cbAnon)

        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("${getString(R.string.review_dialog_title)} · ${v.doctorName}")
            .setView(box)
            .setPositiveButton(R.string.save) { _, _ ->
                val stars = ratingBar.rating.toInt().coerceIn(1, 5)
                ApiClient.submitVerifiedReview(this, v.doctorId, stars, etComment.text.toString().trim(), cbAnon.isChecked) { res ->
                    when (res) {
                        is ApiResult.Ok -> UiHelper.toast(this, R.string.review_submitted_toast)
                        is ApiResult.Err -> UiHelper.toastText(this, res.message)
                    }
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }
}
