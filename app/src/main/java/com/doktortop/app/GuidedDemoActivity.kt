package com.doktortop.app

import android.content.Intent
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.doktortop.app.demo.DemoLocalizer
import com.doktortop.app.demo.DemoModeManager
import com.doktortop.app.demo.DemoSandboxRepository
import com.doktortop.app.demo.DemoScenarioController
import com.doktortop.app.demo.GuidedDemoStep
import com.doktortop.app.demo.GuidedStepTarget
import com.google.android.material.button.MaterialButton

/**
 * Interactive 9-step Guided Judge Demo walking cleanly through all 7 DoctorTop 5.1 Innovations
 * + Deterministic Demo Reset inside the offline Demo Sandbox.
 */
class GuidedDemoActivity : AppCompatActivity() {

    private lateinit var repo: DemoSandboxRepository
    private lateinit var controller: DemoScenarioController
    private lateinit var container: LinearLayout
    private lateinit var tvHeaderProgress: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!DemoModeManager.isDemoMode(this)) DemoModeManager.enterDemoMode(this)
        setContentView(R.layout.activity_guided_demo)

        repo = DemoSandboxRepository.get(this)
        controller = DemoScenarioController(repo)
        controller.start()

        container = findViewById(R.id.guidedStepsContainer)
        tvHeaderProgress = findViewById(R.id.tvGuidedHeaderProgress)

        findViewById<TextView>(R.id.tvBack).setOnClickListener { finish() }
        findViewById<MaterialButton>(R.id.btnRestartGuided).setOnClickListener {
            controller.restartStoryline()
            renderSteps()
            Toast.makeText(this, R.string.guided_demo_restarted, Toast.LENGTH_SHORT).show()
        }
        findViewById<MaterialButton>(R.id.btnResetAllDemo).setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle(R.string.demo_reset_confirm_title)
                .setMessage(R.string.demo_reset_confirm_msg)
                .setPositiveButton(R.string.demo_reset_btn) { _, _ ->
                    controller.resetEntireDemo()
                    controller.start()
                    renderSteps()
                    Toast.makeText(this, R.string.demo_reset_done, Toast.LENGTH_SHORT).show()
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }
    }

    override fun onResume() {
        super.onResume()
        renderSteps()
    }

    private fun renderSteps() {
        val st = controller.state()
        val done = st.completedStepIds.size
        val total = controller.steps.size
        tvHeaderProgress.text = getString(
            R.string.guided_demo_progress_fmt,
            done,
            total,
            DemoLocalizer.guidedStepTitle(this, controller.currentStep().id)
        )

        container.removeAllViews()
        controller.steps.forEachIndexed { idx, step ->
            val isDone = step.id in st.completedStepIds
            val isCurrent = idx == st.currentStepIndex

            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = ContextCompat.getDrawable(
                    this@GuidedDemoActivity,
                    if (isCurrent) R.drawable.bg_card_selected else R.drawable.bg_card
                )
                setPadding(36, 30, 36, 30)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = 22 }
            }

            val badge = TextView(this).apply {
                text = if (isDone) {
                    getString(R.string.guided_step_done_fmt, step.stepNumber)
                } else {
                    getString(R.string.guided_step_num_fmt, step.stepNumber)
                }
                textSize = 11f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setTextColor(
                    ContextCompat.getColor(
                        this@GuidedDemoActivity,
                        if (isDone) R.color.status_green else R.color.primary
                    )
                )
                background = ContextCompat.getDrawable(
                    this@GuidedDemoActivity,
                    if (isDone) R.drawable.bg_badge_on else R.drawable.bg_badge_off
                )
                setPadding(18, 6, 18, 6)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            }

            val title = TextView(this).apply {
                text = DemoLocalizer.guidedStepTitle(this@GuidedDemoActivity, step.id)
                textSize = 16f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setTextColor(ContextCompat.getColor(this@GuidedDemoActivity, R.color.heading_text))
                setPadding(0, 12, 0, 6)
            }

            val desc = TextView(this).apply {
                text = DemoLocalizer.guidedStepDesc(this@GuidedDemoActivity, step.id)
                textSize = 13f
                setTextColor(ContextCompat.getColor(this@GuidedDemoActivity, R.color.text_secondary))
            }

            val actionRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, 16, 0, 0)
            }

            val btnLaunch = MaterialButton(this).apply {
                text = DemoLocalizer.guidedStepAction(this@GuidedDemoActivity, step.id)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = 12
                }
                setOnClickListener {
                    controller.selectStep(idx)
                    controller.markCompleted(step.id)
                    launchTarget(step)
                }
            }

            val btnMark = MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                text = if (isDone) getString(R.string.guided_marked_done) else getString(R.string.guided_mark_done)
                setOnClickListener {
                    controller.markCompleted(step.id)
                    renderSteps()
                }
            }

            actionRow.addView(btnLaunch)
            actionRow.addView(btnMark)
            card.addView(badge)
            card.addView(title)
            card.addView(desc)
            card.addView(actionRow)
            container.addView(card)
        }
    }

    private fun launchTarget(step: GuidedDemoStep) {
        val cls = when (step.target) {
            GuidedStepTarget.INNOVATION_CENTER -> InnovationCenterActivity::class.java
            GuidedStepTarget.SERVICE_RADAR -> ServiceRadarActivity::class.java
            GuidedStepTarget.TRIP_READINESS -> TripReadinessActivity::class.java
            GuidedStepTarget.SERVICE_RECOVERY -> ServiceRecoveryActivity::class.java
            GuidedStepTarget.ACCESS_MAP -> AccessMapActivity::class.java
            GuidedStepTarget.LANGUAGE_BRIDGE -> LanguageBridgeActivity::class.java
            GuidedStepTarget.CARE_CIRCLE -> CareCircleActivity::class.java
            GuidedStepTarget.FOLLOW_UP_LOOP -> FollowUpLoopActivity::class.java
        }
        startActivity(Intent(this, cls))
    }
}
