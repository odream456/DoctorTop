package com.doktortop.app

import android.content.Intent
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.doktortop.app.data.AppPrefs
import com.doktortop.app.demo.AccessMapRepository
import com.doktortop.app.demo.CareCircleRepository
import com.doktortop.app.demo.DemoBackAction
import com.doktortop.app.demo.DemoEntryOrigin
import com.doktortop.app.demo.DemoFixtureProvider
import com.doktortop.app.demo.DemoLocalizer
import com.doktortop.app.demo.DemoModeManager
import com.doktortop.app.demo.DemoSandboxRepository
import com.doktortop.app.demo.DemoScenarioController
import com.doktortop.app.demo.FollowUpRepository
import com.doktortop.app.demo.LanguageBridgeRepository
import com.doktortop.app.demo.ReadinessOutcome
import com.doktortop.app.demo.ServiceAvailabilityState
import com.doktortop.app.demo.ServiceRadarRepository
import com.doktortop.app.demo.TripReadinessEngine
import com.google.android.material.button.MaterialButton

/**
 * DoctorTop 5.1 — Innovation Center.
 * Central hub for the 7 connected innovations running inside the isolated, offline Demo Sandbox.
 * Automatically activates Demo Mode on entry so ZERO remote network requests can occur.
 */
class InnovationCenterActivity : AppCompatActivity() {

    private lateinit var demoRepo: DemoSandboxRepository
    private lateinit var scenarioController: DemoScenarioController
    private lateinit var cardsContainer: LinearLayout
    private lateinit var tvGuidedProgress: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Enter isolated Demo Mode cleanly (preserving entry origin if already set by caller)
        if (!DemoModeManager.isDemoMode(this)) {
            DemoModeManager.enterDemoMode(this, DemoEntryOrigin.LOGIN)
        }
        setContentView(R.layout.activity_innovation_center)

        demoRepo = DemoSandboxRepository.get(this)
        scenarioController = DemoScenarioController(demoRepo)

        cardsContainer = findViewById(R.id.innovationCardsContainer)
        tvGuidedProgress = findViewById(R.id.tvGuidedProgress)

        findViewById<TextView>(R.id.tvBack).setOnClickListener { handleBackExit() }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                handleBackExit()
            }
        })
        findViewById<MaterialButton>(R.id.btnOpenGuidedDemo).setOnClickListener {
            startActivity(Intent(this, GuidedDemoActivity::class.java))
        }
        findViewById<MaterialButton>(R.id.btnResetDemoData).setOnClickListener {
            confirmResetDemoData()
        }
        findViewById<MaterialButton>(R.id.btnSwitchProduction).setOnClickListener {
            confirmExitDemoMode()
        }
    }

    override fun onResume() {
        super.onResume()
        renderHub()
    }

    private fun renderHub() {
        val state = demoRepo.read()
        val guided = scenarioController.state()
        val completedCount = guided.completedStepIds.size
        val totalSteps = scenarioController.steps.size
        tvGuidedProgress.text = getString(
            R.string.guided_demo_progress_fmt,
            completedCount,
            totalSteps,
            DemoLocalizer.guidedStepTitle(this, scenarioController.currentStep().id)
        )

        val radarRepo = ServiceRadarRepository(demoRepo)
        val readinessEngine = TripReadinessEngine(demoRepo)
        val accessRepo = AccessMapRepository(demoRepo)
        val careRepo = CareCircleRepository(demoRepo)
        val followRepo = FollowUpRepository(demoRepo)

        val allServices = radarRepo.searchServices()
        val unavailableServices = allServices.count { it.service.state == ServiceAvailabilityState.UNAVAILABLE }
        val primaryReadiness = readinessEngine.evaluate(DemoFixtureProvider.APPT_PRIMARY_GUIDED)
        val readinessLabel = when (primaryReadiness?.outcome) {
            ReadinessOutcome.READY -> getString(R.string.readiness_ready)
            ReadinessOutcome.CHECK_BEFORE_LEAVING -> getString(R.string.readiness_check)
            else -> getString(R.string.readiness_not_ready)
        }
        val activeCompanions = careRepo.listCompanions().count { it.active }
        val demoClinicsCount = accessRepo.searchClinics().size
        val phraseCount = LanguageBridgeRepository.phrases.size
        val eligibleFollowUps = followRepo.listEligiblePlans().size
        val disruptedCount = state.appointments.count { it.disruptionScenario != null }

        cardsContainer.removeAllViews()

        addInnovationCard(
            title = getString(R.string.feat_service_radar_title),
            desc = getString(R.string.feat_service_radar_desc),
            liveState = getString(R.string.feat_service_radar_state_fmt, allServices.size, unavailableServices),
            badgeColor = if (unavailableServices > 0) R.color.status_amber else R.color.status_green,
            badgeBg = if (unavailableServices > 0) R.drawable.bg_badge_warn else R.drawable.bg_badge_on
        ) {
            startActivity(Intent(this, ServiceRadarActivity::class.java))
        }

        addInnovationCard(
            title = getString(R.string.feat_readiness_title),
            desc = getString(R.string.feat_readiness_desc),
            liveState = getString(R.string.feat_readiness_state_fmt, readinessLabel),
            badgeColor = when (primaryReadiness?.outcome) {
                ReadinessOutcome.READY -> R.color.status_green
                ReadinessOutcome.CHECK_BEFORE_LEAVING -> R.color.status_amber
                else -> R.color.status_red
            },
            badgeBg = when (primaryReadiness?.outcome) {
                ReadinessOutcome.READY -> R.drawable.bg_badge_on
                ReadinessOutcome.CHECK_BEFORE_LEAVING -> R.drawable.bg_badge_warn
                else -> R.drawable.bg_badge_err
            }
        ) {
            startActivity(Intent(this, TripReadinessActivity::class.java))
        }

        addInnovationCard(
            title = getString(R.string.feat_care_circle_title),
            desc = getString(R.string.feat_care_circle_desc),
            liveState = getString(R.string.feat_care_circle_state_fmt, activeCompanions),
            badgeColor = R.color.primary,
            badgeBg = R.drawable.bg_badge_on
        ) {
            startActivity(Intent(this, CareCircleActivity::class.java))
        }

        addInnovationCard(
            title = getString(R.string.feat_access_map_title),
            desc = getString(R.string.feat_access_map_desc),
            liveState = getString(R.string.feat_access_map_state_fmt, demoClinicsCount),
            badgeColor = R.color.primary,
            badgeBg = R.drawable.bg_badge_on
        ) {
            startActivity(Intent(this, AccessMapActivity::class.java))
        }

        addInnovationCard(
            title = getString(R.string.feat_language_bridge_title),
            desc = getString(R.string.feat_language_bridge_desc),
            liveState = getString(R.string.feat_language_bridge_state_fmt, phraseCount),
            badgeColor = R.color.status_green,
            badgeBg = R.drawable.bg_badge_on
        ) {
            startActivity(Intent(this, LanguageBridgeActivity::class.java))
        }

        addInnovationCard(
            title = getString(R.string.feat_followup_title),
            desc = getString(R.string.feat_followup_desc),
            liveState = getString(R.string.feat_followup_state_fmt, eligibleFollowUps),
            badgeColor = R.color.primary,
            badgeBg = R.drawable.bg_badge_on
        ) {
            startActivity(Intent(this, FollowUpLoopActivity::class.java))
        }

        addInnovationCard(
            title = getString(R.string.feat_recovery_title),
            desc = getString(R.string.feat_recovery_desc),
            liveState = if (disruptedCount > 0) {
                getString(R.string.feat_recovery_state_disrupted_fmt, disruptedCount)
            } else {
                getString(R.string.feat_recovery_state_clear)
            },
            badgeColor = if (disruptedCount > 0) R.color.status_red else R.color.status_green,
            badgeBg = if (disruptedCount > 0) R.drawable.bg_badge_err else R.drawable.bg_badge_on
        ) {
            startActivity(Intent(this, ServiceRecoveryActivity::class.java))
        }
    }

    private fun addInnovationCard(
        title: String,
        desc: String,
        liveState: String,
        badgeColor: Int,
        badgeBg: Int,
        onClick: () -> Unit
    ) {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = ContextCompat.getDrawable(this@InnovationCenterActivity, R.drawable.bg_card)
            setPadding(36, 32, 36, 32)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 24 }
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
        }

        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val tvTitle = TextView(this).apply {
            text = title
            textSize = 16f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(ContextCompat.getColor(this@InnovationCenterActivity, R.color.heading_text))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val tvDemoTag = TextView(this).apply {
            text = getString(R.string.demo_data_chip)
            textSize = 10f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(ContextCompat.getColor(this@InnovationCenterActivity, R.color.demo_text))
            background = ContextCompat.getDrawable(this@InnovationCenterActivity, R.drawable.bg_badge_warn)
            setPadding(18, 6, 18, 6)
        }
        topRow.addView(tvTitle)
        topRow.addView(tvDemoTag)

        val tvDesc = TextView(this).apply {
            text = desc
            textSize = 13f
            setTextColor(ContextCompat.getColor(this@InnovationCenterActivity, R.color.text_secondary))
            setPadding(0, 10, 0, 14)
        }

        val tvState = TextView(this).apply {
            text = liveState
            textSize = 12f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(ContextCompat.getColor(this@InnovationCenterActivity, badgeColor))
            background = ContextCompat.getDrawable(this@InnovationCenterActivity, badgeBg)
            setPadding(20, 8, 20, 8)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        card.addView(topRow)
        card.addView(tvDesc)
        card.addView(tvState)
        cardsContainer.addView(card)
    }

    private fun confirmResetDemoData() {
        AlertDialog.Builder(this)
            .setTitle(R.string.demo_reset_confirm_title)
            .setMessage(R.string.demo_reset_confirm_msg)
            .setPositiveButton(R.string.demo_reset_btn) { _, _ ->
                demoRepo.resetDemoData()
                renderHub()
                Toast.makeText(this, R.string.demo_reset_done, Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun handleBackExit() {
        val origin = DemoModeManager.entryOrigin(this)
        val hasSession = AppPrefs.currentUser(this) != null
        val action = DemoModeManager.resolveBackNavigation(origin, hasSession)
        DemoModeManager.exitDemoMode(this)
        when (action) {
            DemoBackAction.EXIT_TO_LOGIN -> {
                startActivity(Intent(this, LoginActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                })
                finish()
            }
            DemoBackAction.EXIT_TO_PREVIOUS_PRODUCTION -> {
                if (origin == DemoEntryOrigin.COLD_RESUME) {
                    startActivity(Intent(this, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                    })
                }
                finish()
            }
        }
    }

    private fun confirmExitDemoMode() {
        AlertDialog.Builder(this)
            .setTitle(R.string.demo_exit_confirm_title)
            .setMessage(R.string.demo_exit_confirm_msg)
            .setPositiveButton(R.string.demo_exit_btn) { _, _ ->
                DemoModeManager.exitDemoMode(this)
                val target = if (AppPrefs.currentUser(this) != null) MainActivity::class.java else LoginActivity::class.java
                startActivity(Intent(this, target).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                })
                finish()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }
}
