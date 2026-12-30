package com.doktortop.app.demo

enum class GuidedStepTarget {
    INNOVATION_CENTER,
    SERVICE_RADAR,
    TRIP_READINESS,
    SERVICE_RECOVERY,
    ACCESS_MAP,
    LANGUAGE_BRIDGE,
    CARE_CIRCLE,
    FOLLOW_UP_LOOP
}

data class GuidedDemoStep(
    val id: String,
    val stepNumber: Int,
    val title: String,
    val description: String,
    val actionLabel: String,
    val target: GuidedStepTarget
)

/**
 * Deterministic Guided Judge Demo storyline connecting all 7 DoctorTop 5.1 Innovations
 * inside the isolated offline Demo Sandbox.
 */
class DemoScenarioController(private val repo: DemoSandboxRepository) {

    val steps: List<GuidedDemoStep> = listOf(
        GuidedDemoStep(
            id = "step_1_radar",
            stepNumber = 1,
            title = "Inspect Service Radar",
            description = "Demo Medical Center Alpha is OPEN, but X-ray Diagnostics is TEMPORARILY UNAVAILABLE. See how Service Radar tracks service-level availability separately from Clinic Pulse.",
            actionLabel = "Open Service Radar",
            target = GuidedStepTarget.SERVICE_RADAR
        ),
        GuidedDemoStep(
            id = "step_2_readiness_blocked",
            stepNumber = 2,
            title = "Run Trip Readiness Check (NOT READY)",
            description = "Check your X-ray appointment before leaving home. Trip Readiness evaluates 10 signals and warns NOT READY so you avoid a wasted trip.",
            actionLabel = "Check Trip Readiness",
            target = GuidedStepTarget.TRIP_READINESS
        ),
        GuidedDemoStep(
            id = "step_3_recovery",
            stepNumber = 3,
            title = "Resolve with Service Recovery",
            description = "Review compatible demo alternatives with active X-ray service and switch your appointment while preserving your notes and preparation checklist.",
            actionLabel = "Open Service Recovery",
            target = GuidedStepTarget.SERVICE_RECOVERY
        ),
        GuidedDemoStep(
            id = "step_4_readiness_recheck",
            stepNumber = 4,
            title = "Verify Recalculated Trip Readiness",
            description = "Re-check Trip Readiness after switching to your recovered clinic slot and confirm readiness updates transparently.",
            actionLabel = "Re-check Readiness",
            target = GuidedStepTarget.TRIP_READINESS
        ),
        GuidedDemoStep(
            id = "step_5_access_map",
            stepNumber = 5,
            title = "Explore Offline AccessMap",
            description = "Filter demo clinics by wheelchair ramp, elevator, and step-free access on the offline schematic map. Unverified facilities are never counted as confirmed matches.",
            actionLabel = "Open AccessMap",
            target = GuidedStepTarget.ACCESS_MAP
        ),
        GuidedDemoStep(
            id = "step_6_language_bridge",
            stepNumber = 6,
            title = "Show Language Bridge Card",
            description = "Open curated offline UZ / RU / EN clinic-logistics phrases in full-screen Presentation Card mode for smooth reception check-in.",
            actionLabel = "Open Language Bridge",
            target = GuidedStepTarget.LANGUAGE_BRIDGE
        ),
        GuidedDemoStep(
            id = "step_7_care_circle",
            stepNumber = 7,
            title = "Coordinate via Care Circle",
            description = "Review granular companion permissions, verify private personal notes are never shared, and test instant access revocation.",
            actionLabel = "Open Care Circle",
            target = GuidedStepTarget.CARE_CIRCLE
        ),
        GuidedDemoStep(
            id = "step_8_followup",
            stepNumber = 8,
            title = "Complete Post-Visit Follow-up Loop",
            description = "Open your completed visit at Demo Family Clinic Gamma, update post-visit paperwork checklist, edit private notes, and toggle a local reminder.",
            actionLabel = "Open Follow-up Loop",
            target = GuidedStepTarget.FOLLOW_UP_LOOP
        ),
        GuidedDemoStep(
            id = "step_9_reset",
            stepNumber = 9,
            title = "Test Deterministic Demo Reset",
            description = "Return to Innovation Center and run Reset Demo Data to restore the deterministic starting fixtures with zero backend access.",
            actionLabel = "Open Innovation Center",
            target = GuidedStepTarget.INNOVATION_CENTER
        )
    )

    fun state(): DemoGuidedState = repo.read().guidedState

    fun currentStep(): GuidedDemoStep {
        val idx = state().currentStepIndex.coerceIn(0, steps.lastIndex)
        return steps[idx]
    }

    fun start(): DemoGuidedState = repo.mutate { st ->
        st.copy(guidedState = st.guidedState.copy(started = true))
    }.guidedState

    fun markCompleted(stepId: String): DemoGuidedState = repo.mutate { st ->
        val nextSet = st.guidedState.completedStepIds + stepId
        val nextIdx = steps.indexOfFirst { it.id !in nextSet }.let { if (it < 0) steps.lastIndex else it }
        st.copy(
            guidedState = st.guidedState.copy(
                started = true,
                completedStepIds = nextSet,
                currentStepIndex = nextIdx
            )
        )
    }.guidedState

    fun selectStep(index: Int): DemoGuidedState = repo.mutate { st ->
        st.copy(
            guidedState = st.guidedState.copy(
                started = true,
                currentStepIndex = index.coerceIn(0, steps.lastIndex)
            )
        )
    }.guidedState

    fun restartStoryline(): DemoGuidedState = repo.mutate { st ->
        st.copy(guidedState = DemoGuidedState(started = true, currentStepIndex = 0, completedStepIds = emptySet()))
    }.guidedState

    fun resetEntireDemo(): DemoSandboxState = repo.resetDemoData()
}
