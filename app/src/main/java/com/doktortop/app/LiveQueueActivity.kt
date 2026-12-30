package com.doktortop.app

import android.os.Bundle
import android.view.View
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.doktortop.app.data.ApiClient
import com.doktortop.app.data.ApiResult
import com.doktortop.app.data.QueueTicket
import com.doktortop.app.util.RealtimeStream
import com.doktortop.app.util.UiHelper
import com.google.android.material.button.MaterialButton

/**
 * DoctorTop 5.0 — Patient Live Clinic Queue Tracker.
 * Displays real-time ticket number, position, people ahead, currently called ticket,
 * honest waiting-time estimate (or explicit unavailable notice), and SSE auto-refresh.
 */
class LiveQueueActivity : AppCompatActivity() {

    private lateinit var progress: ProgressBar
    private lateinit var tvEmpty: TextView
    private lateinit var card: View
    private lateinit var tvTicket: TextView
    private lateinit var tvStatus: TextView
    private lateinit var tvPaused: TextView
    private lateinit var tvClinicDoctor: TextView
    private lateinit var tvPosition: TextView
    private lateinit var tvCalled: TextView
    private lateinit var tvWait: TextView
    private lateinit var tvUpdated: TextView
    private lateinit var tvLiveDot: TextView

    private var stream: RealtimeStream? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_live_queue)

        findViewById<TextView>(R.id.tvBack).setOnClickListener { finish() }
        progress = findViewById(R.id.progressQueue)
        tvEmpty = findViewById(R.id.tvQueueEmpty)
        card = findViewById(R.id.queueTicketCard)
        tvTicket = findViewById(R.id.tvTicketNumber)
        tvStatus = findViewById(R.id.tvQueueStatusBadge)
        tvPaused = findViewById(R.id.tvQueuePaused)
        tvClinicDoctor = findViewById(R.id.tvQueueClinicDoctor)
        tvPosition = findViewById(R.id.tvQueuePosition)
        tvCalled = findViewById(R.id.tvQueueCalled)
        tvWait = findViewById(R.id.tvQueueWait)
        tvUpdated = findViewById(R.id.tvQueueUpdated)
        tvLiveDot = findViewById(R.id.tvQueueLiveDot)

        findViewById<MaterialButton>(R.id.btnRefreshQueue).setOnClickListener { loadQueue() }

        stream = RealtimeStream(
            context = this,
            onEvent = { ev -> if (ev == "queue_updated" || ev == "visit_request_updated") loadQueue() },
            onConnectionChanged = { ok -> tvLiveDot.setText(if (ok) R.string.live_on else R.string.live_off) }
        )
    }

    override fun onResume() {
        super.onResume()
        loadQueue()
        stream?.start()
    }

    override fun onPause() {
        stream?.stop()
        super.onPause()
    }

    private fun loadQueue() {
        progress.visibility = View.VISIBLE
        ApiClient.getMyQueue(this) { res ->
            if (isFinishing || isDestroyed) return@getMyQueue
            progress.visibility = View.GONE
            when (res) {
                is ApiResult.Ok -> {
                    val t = res.data
                    if (t == null) {
                        card.visibility = View.GONE
                        tvEmpty.setText(R.string.queue_empty_patient)
                        tvEmpty.visibility = View.VISIBLE
                    } else {
                        tvEmpty.visibility = View.GONE
                        card.visibility = View.VISIBLE
                        bindTicket(t)
                    }
                }
                is ApiResult.Err -> {
                    card.visibility = View.GONE
                    tvEmpty.text = if (res.httpStatus == 404) getString(R.string.backend_upgrade_required) else res.message
                    tvEmpty.visibility = View.VISIBLE
                }
            }
        }
    }

    private fun bindTicket(t: QueueTicket) {
        tvTicket.text = t.ticketNumber
        tvStatus.text = t.status
        when (t.status) {
            "CALLED", "IN_SERVICE", "COMPLETED" -> {
                tvStatus.setBackgroundResource(R.drawable.bg_badge_on)
                tvStatus.setTextColor(getColor(R.color.status_green))
            }
            "YOUR_TURN_SOON", "WAITING" -> {
                tvStatus.setBackgroundResource(R.drawable.bg_badge_warn)
                tvStatus.setTextColor(getColor(R.color.status_amber))
            }
            else -> {
                tvStatus.setBackgroundResource(R.drawable.bg_badge_err)
                tvStatus.setTextColor(getColor(R.color.status_red))
            }
        }
        tvPaused.visibility = if (t.queuePaused) View.VISIBLE else View.GONE
        tvClinicDoctor.text = listOf(t.clinicName, t.doctorName).filter { it.isNotBlank() }.joinToString("\n")
        tvPosition.text = getString(R.string.queue_position_line, t.approximatePosition, t.peopleAhead)
        tvCalled.text = getString(R.string.queue_current_called, t.currentCalledTicket ?: "—")
        tvWait.text = if (t.estimatedWaitMinutes != null) {
            getString(R.string.queue_wait_estimate, t.estimatedWaitMinutes)
        } else {
            getString(R.string.queue_wait_unavailable)
        }
        tvUpdated.text = "${getString(R.string.pulse_updated_label)}: ${UiHelper.formatTime(t.updatedAt)}"
    }
}
