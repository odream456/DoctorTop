package com.doktortop.app

import android.os.Bundle
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.ContextCompat
import com.doktortop.app.demo.DemoFollowUpItem
import com.doktortop.app.demo.DemoFollowUpPlan
import com.doktortop.app.demo.DemoLocalizer
import com.doktortop.app.demo.DemoModeManager
import com.doktortop.app.demo.DemoSandboxRepository
import com.doktortop.app.demo.FollowUpItemState
import com.doktortop.app.demo.FollowUpRepository
import com.google.android.material.button.MaterialButton

/**
 * Feature 6 — DoctorTop Follow-up Loop Activity.
 * Strictly for COMPLETED demo visits — separate from pre-visit preparation.
 * Organizational checklist, administrative instructions, private notes, local demo reminder,
 * and post-visit timeline. Never fabricates laboratory results or medical diagnoses.
 */
class FollowUpLoopActivity : AppCompatActivity() {

    private lateinit var followRepo: FollowUpRepository
    private lateinit var tvVisitSummary: TextView
    private lateinit var tvAdminDetails: TextView
    private lateinit var checklistContainer: LinearLayout
    private lateinit var tvReminderLabel: TextView
    private lateinit var switchReminder: SwitchCompat
    private lateinit var etPrivateNotes: EditText
    private lateinit var etQuestions: EditText
    private lateinit var timelineContainer: LinearLayout

    private var currentPlanId: String? = null
    private var suppressReminderListener = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!DemoModeManager.isDemoMode(this)) DemoModeManager.enterDemoMode(this)
        setContentView(R.layout.activity_follow_up_loop)

        followRepo = FollowUpRepository(DemoSandboxRepository.get(this))

        tvVisitSummary = findViewById(R.id.tvFollowUpVisitSummary)
        tvAdminDetails = findViewById(R.id.tvFollowUpAdminDetails)
        checklistContainer = findViewById(R.id.followUpChecklistContainer)
        tvReminderLabel = findViewById(R.id.tvFollowUpReminderLabel)
        switchReminder = findViewById(R.id.switchLocalReminder)
        etPrivateNotes = findViewById(R.id.etFollowUpPrivateNotes)
        etQuestions = findViewById(R.id.etFollowUpQuestions)
        timelineContainer = findViewById(R.id.followUpTimelineContainer)

        findViewById<TextView>(R.id.tvBack).setOnClickListener { finish() }

        switchReminder.setOnCheckedChangeListener { _, isChecked ->
            if (suppressReminderListener) return@setOnCheckedChangeListener
            val pid = currentPlanId ?: return@setOnCheckedChangeListener
            followRepo.toggleLocalReminder(pid, isChecked)
            render()
            Toast.makeText(
                this,
                if (isChecked) R.string.followup_reminder_on_toast else R.string.followup_reminder_off_toast,
                Toast.LENGTH_SHORT
            ).show()
        }

        findViewById<MaterialButton>(R.id.btnSaveFollowUpNotes).setOnClickListener {
            val pid = currentPlanId ?: return@setOnClickListener
            followRepo.updatePrivateNotes(pid, etPrivateNotes.text?.toString().orEmpty())
            followRepo.updateQuestionsForNextVisit(pid, etQuestions.text?.toString().orEmpty())
            render()
            Toast.makeText(this, R.string.followup_notes_saved_toast, Toast.LENGTH_SHORT).show()
        }

        findViewById<MaterialButton>(R.id.btnDeleteFollowUpNotes).setOnClickListener {
            val pid = currentPlanId ?: return@setOnClickListener
            followRepo.deletePrivateNotes(pid)
            etPrivateNotes.setText("")
            render()
            Toast.makeText(this, R.string.followup_notes_deleted_toast, Toast.LENGTH_SHORT).show()
        }

        render()
    }

    private fun render() {
        val eligible = followRepo.listEligiblePlans()
        val plan = eligible.firstOrNull()
        if (plan == null) {
            tvVisitSummary.text = getString(R.string.followup_empty)
            return
        }
        currentPlanId = plan.id
        renderPlan(plan)
    }

    private fun renderPlan(plan: DemoFollowUpPlan) {
        val clinicDisplay = DemoLocalizer.followUpClinicName(this, plan)
        val dateDisplay = if (plan.id == "demo-fu-1") getString(R.string.demo_fu_date) else plan.suggestedFollowUpDate
        tvVisitSummary.text = "$clinicDisplay • ${plan.doctorName}\n${getString(R.string.followup_suggested_date_fmt, dateDisplay)}"

        val instr = if (plan.id == "demo-fu-1") getString(R.string.demo_fu_admin_instr) else plan.adminInstructions
        val docSt = if (plan.id == "demo-fu-1") getString(R.string.demo_fu_doc_status) else plan.pendingDocumentStatus
        val labSt = if (plan.id == "demo-fu-1") getString(R.string.demo_fu_lab_status) else plan.pendingLabStatus
        val collSt = if (plan.documentCollectionStatus == "PENDING") getString(R.string.fu_state_pending) else plan.documentCollectionStatus
        tvAdminDetails.text = getString(R.string.followup_admin_block_fmt, instr, docSt, labSt, collSt)

        tvReminderLabel.text = if (plan.localReminderEnabled) getString(R.string.demo_fu_reminder_on) else getString(R.string.demo_fu_reminder_off)
        suppressReminderListener = true
        switchReminder.isChecked = plan.localReminderEnabled
        suppressReminderListener = false

        if (etPrivateNotes.text.isNullOrEmpty() && plan.privateNotes.isNotEmpty()) {
            etPrivateNotes.setText(plan.privateNotes)
        }
        if (etQuestions.text.isNullOrEmpty() && plan.questionsForNextVisit.isNotEmpty()) {
            etQuestions.setText(plan.questionsForNextVisit)
        }

        checklistContainer.removeAllViews()
        plan.checklist.forEach { item ->
            checklistContainer.addView(buildChecklistRow(plan.id, item))
        }

        timelineContainer.removeAllViews()
        plan.timeline.reversed().forEach { ev ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = ContextCompat.getDrawable(this@FollowUpLoopActivity, R.drawable.bg_card)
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
                setTextColor(ContextCompat.getColor(this@FollowUpLoopActivity, R.color.heading_text))
            })
            card.addView(TextView(this).apply {
                text = ev.detail
                textSize = 12f
                setTextColor(ContextCompat.getColor(this@FollowUpLoopActivity, R.color.text_secondary))
                setPadding(0, 4, 0, 0)
            })
            timelineContainer.addView(card)
        }
    }

    private fun buildChecklistRow(planId: String, item: DemoFollowUpItem): LinearLayout {
        val (colorRes, bgRes) = when (item.state) {
            FollowUpItemState.COMPLETED -> R.color.status_green to R.drawable.bg_badge_on
            FollowUpItemState.PENDING -> R.color.status_amber to R.drawable.bg_badge_warn
            FollowUpItemState.UNAVAILABLE, FollowUpItemState.CANCELLED -> R.color.status_red to R.drawable.bg_badge_err
        }

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = ContextCompat.getDrawable(this@FollowUpLoopActivity, R.drawable.bg_card_soft)
            setPadding(24, 20, 24, 20)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 12 }
            isClickable = true
            isFocusable = true
            setOnClickListener { pickItemState(planId, item) }
        }
        row.addView(TextView(this).apply {
            text = DemoLocalizer.followUpItemLabel(this@FollowUpLoopActivity, item)
            textSize = 13f
            setTextColor(ContextCompat.getColor(this@FollowUpLoopActivity, R.color.text_primary))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        row.addView(TextView(this).apply {
            text = getString(DemoLocalizer.followUpStateRes(item.state))
            textSize = 11f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(ContextCompat.getColor(this@FollowUpLoopActivity, colorRes))
            background = ContextCompat.getDrawable(this@FollowUpLoopActivity, bgRes)
            setPadding(16, 6, 16, 6)
        })
        return row
    }

    private fun pickItemState(planId: String, item: DemoFollowUpItem) {
        val states = FollowUpItemState.entries.toTypedArray()
        val labels = states.map { getString(DemoLocalizer.followUpStateRes(it)) }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(DemoLocalizer.followUpItemLabel(this, item))
            .setItems(labels) { _, which ->
                followRepo.updateChecklistState(planId, item.id, states[which])
                render()
            }
            .show()
    }
}
