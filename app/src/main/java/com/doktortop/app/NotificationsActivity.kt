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
import com.doktortop.app.data.AppNotification
import com.doktortop.app.util.RealtimeStream
import com.doktortop.app.util.UiHelper
import com.google.android.material.button.MaterialButton

/**
 * DoctorTop 4.0 — User-Scoped Persistent Notifications Center.
 */
class NotificationsActivity : AppCompatActivity() {

    private lateinit var progress: ProgressBar
    private lateinit var tvEmpty: TextView
    private lateinit var container: LinearLayout
    private var stream: RealtimeStream? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_notifications)

        findViewById<TextView>(R.id.tvBack).setOnClickListener { finish() }
        progress = findViewById(R.id.progressNotifs)
        tvEmpty = findViewById(R.id.tvNotifsEmpty)
        container = findViewById(R.id.notifsContainer)

        findViewById<MaterialButton>(R.id.btnMarkAllRead).setOnClickListener {
            ApiClient.markAllNotificationsRead(this) { loadNotifications() }
        }

        stream = RealtimeStream(this, onEvent = { ev ->
            if (ev == "notification_created" || ev == "visit_request_updated") loadNotifications()
        })
    }

    override fun onResume() {
        super.onResume()
        loadNotifications()
        stream?.start()
    }

    override fun onPause() {
        stream?.stop()
        super.onPause()
    }

    private fun loadNotifications() {
        progress.visibility = View.VISIBLE
        ApiClient.listNotifications(this) { res ->
            if (isFinishing || isDestroyed) return@listNotifications
            progress.visibility = View.GONE
            when (res) {
                is ApiResult.Ok -> render(res.data.notifications)
                is ApiResult.Err -> {
                    if (res.httpStatus == 401) UiHelper.logout(this)
                    else render(emptyList())
                }
            }
        }
    }

    private fun render(list: List<AppNotification>) {
        container.removeAllViews()
        tvEmpty.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE

        for (n in list) {
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(if (n.read) R.drawable.bg_card else R.drawable.bg_card_selected)
                val pad = UiHelper.dp(this@NotificationsActivity, 14)
                setPadding(pad, pad, pad, pad)
                val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                lp.bottomMargin = UiHelper.dp(this@NotificationsActivity, 10)
                layoutParams = lp
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    if (!n.read) {
                        ApiClient.markNotificationRead(this@NotificationsActivity, n.id) { loadNotifications() }
                    }
                    if (n.entityType == "VISIT_REQUEST" && !n.entityId.isNullOrBlank()) {
                        startActivity(
                            Intent(this@NotificationsActivity, ConfirmVisitActivity::class.java)
                                .putExtra(ConfirmVisitActivity.EXTRA_VISIT_ID, n.entityId)
                        )
                    }
                }
            }
            val title = TextView(this).apply {
                val dot = if (n.read) "" else "● "
                text = "$dot${n.title}"
                setTextColor(getColor(R.color.text_primary))
                textSize = 15f
                setTypeface(null, android.graphics.Typeface.BOLD)
            }
            val body = TextView(this).apply {
                text = n.body
                setTextColor(getColor(R.color.text_secondary))
                textSize = 13f
                setPadding(0, UiHelper.dp(this@NotificationsActivity, 3), 0, 0)
            }
            val ts = TextView(this).apply {
                text = UiHelper.formatTime(n.createdAt)
                setTextColor(getColor(R.color.text_muted))
                textSize = 11f
                setPadding(0, UiHelper.dp(this@NotificationsActivity, 4), 0, 0)
            }
            card.addView(title)
            card.addView(body)
            card.addView(ts)
            container.addView(card)
        }
    }
}
