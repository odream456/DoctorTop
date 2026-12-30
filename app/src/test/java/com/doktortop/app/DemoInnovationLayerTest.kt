package com.doktortop.app

import com.doktortop.app.data.ApiClient
import com.doktortop.app.data.ApiResult
import com.doktortop.app.data.HttpTransportResponse
import com.doktortop.app.data.HttpUrlConnectionTransport
import com.doktortop.app.data.NetworkTransport
import com.doktortop.app.demo.AccessMapRepository
import com.doktortop.app.demo.AccessibilityFeature
import com.doktortop.app.demo.AccessibilityState
import com.doktortop.app.demo.BridgeCategory
import com.doktortop.app.demo.CareCircleRepository
import com.doktortop.app.demo.CarePermission
import com.doktortop.app.demo.DemoAppointmentStatus
import com.doktortop.app.demo.DemoBackAction
import com.doktortop.app.demo.DemoClinicStatus
import com.doktortop.app.demo.DemoEntryOrigin
import com.doktortop.app.demo.DemoFixtureProvider
import com.doktortop.app.demo.DemoLocalizer
import com.doktortop.app.demo.DemoModeManager
import com.doktortop.app.demo.DemoNetworkPolicy
import com.doktortop.app.demo.DemoSandboxRepository
import com.doktortop.app.demo.DemoScenarioController
import com.doktortop.app.demo.DemoStateCodec
import com.doktortop.app.demo.DisruptionScenario
import com.doktortop.app.demo.FollowUpItemState
import com.doktortop.app.demo.FollowUpRepository
import com.doktortop.app.demo.InMemoryDemoKeyValueStore
import com.doktortop.app.demo.LanguageBridgeRepository
import com.doktortop.app.demo.ReadinessOutcome
import com.doktortop.app.demo.RecoveryState
import com.doktortop.app.demo.ServiceAvailabilityState
import com.doktortop.app.demo.ServiceRadarRepository
import com.doktortop.app.demo.ServiceRecoveryEngine
import com.doktortop.app.demo.TripReadinessEngine
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Comprehensive automated verification suite for DoctorTop 5.1 — The Innovation Layer
 * and the isolated offline Demo Sandbox.
 */
class DemoInnovationLayerTest {

    private val baseNowMs = 1_767_090_000_000L
    private lateinit var store: InMemoryDemoKeyValueStore
    private lateinit var repo: DemoSandboxRepository

    private class SpyTransport : NetworkTransport {
        val invokedUrls = ArrayList<String>()
        override fun execute(url: String, method: String, body: String?, token: String?): HttpTransportResponse {
            invokedUrls.add("$method $url")
            return HttpTransportResponse(200, """{"status":"ok"}""")
        }
    }

    @Before
    fun setUp() {
        store = InMemoryDemoKeyValueStore()
        repo = DemoSandboxRepository(store, clock = { baseNowMs })
        DemoModeManager.initForTest(demoActive = true)
    }

    @After
    fun tearDown() {
        ApiClient.transport = HttpUrlConnectionTransport
        DemoModeManager.initForTest(demoActive = false)
    }

    // --------------------------------------------------------- 1. ZERO-NETWORK ISOLATION (SPY TRANSPORT)

    @Test
    fun zeroNetworkIsolation_blocksAllRemoteCallsInDemoModeAndFailsClosedBeforeInit() {
        val spy = SpyTransport()
        ApiClient.transport = spy

        // A. Uninitialized state MUST fail closed (0 remote invocations)
        DemoModeManager.resetInitializationForTest()
        assertFalse(DemoNetworkPolicy.isRemoteAllowed())
        val uninitRes = ApiClient.executeSync(
            "https://doctortop.onrender.com", "GET", "/api/health", null, null
        ) { j, _ -> j.optString("status") }
        assertTrue(uninitRes is ApiResult.Err)
        assertEquals("DEMO_NETWORK_BLOCKED", (uninitRes as ApiResult.Err).code)
        assertEquals(0, spy.invokedUrls.size)

        // B. Active Demo Mode MUST block every remote endpoint with ZERO transport invocations
        DemoModeManager.initForTest(demoActive = true)
        assertFalse(DemoNetworkPolicy.isRemoteAllowed())
        val endpoints = listOf("/api/health", "/api/clinics", "/api/doctors", "/api/visit-requests", "/api/auth/login")
        for (ep in endpoints) {
            val res = ApiClient.executeSync(
                "https://doctortop.onrender.com", "GET", ep, null, "demo-tok"
            ) { j, _ -> j.optString("status") }
            assertTrue("Expected blocked error for $ep", res is ApiResult.Err)
            assertEquals("DEMO_NETWORK_BLOCKED", (res as ApiResult.Err).code)
        }
        assertEquals("Demo Mode must execute ZERO remote transport invocations", 0, spy.invokedUrls.size)

        // C. Switching back to Production Mode restores normal transport execution
        DemoModeManager.initForTest(demoActive = false)
        assertTrue(DemoNetworkPolicy.isRemoteAllowed())
        val prodRes = ApiClient.executeSync(
            "https://doctortop.onrender.com", "GET", "/api/health", null, null
        ) { j, _ -> j.optString("status") }
        assertTrue(prodRes is ApiResult.Ok)
        assertEquals("ok", (prodRes as ApiResult.Ok).data)
        assertEquals(1, spy.invokedUrls.size)
        assertEquals("GET https://doctortop.onrender.com/api/health", spy.invokedUrls[0])
    }

    // --------------------------------------------------------- 2. PERSISTENCE, FIXTURES & DETERMINISTIC RESET

    @Test
    fun demoSandboxFixtures_roundTripPersistenceAndIdempotentReset() {
        val initial = repo.read()
        assertEquals(5, initial.clinics.size)
        assertTrue(initial.doctors.size in 10..15)
        assertTrue(initial.services.size >= 12)
        assertEquals(4, initial.appointments.size)
        assertTrue(initial.clinics.all { it.dataSource == "DEMO_DATA" })

        // Verify JSON codec round-trip fidelity
        val encoded = DemoStateCodec.encode(initial)
        val decoded = DemoStateCodec.decode(encoded)
        assertEquals(initial.clinics.size, decoded.clinics.size)
        assertEquals(initial.doctors.size, decoded.doctors.size)
        assertEquals(initial.services.size, decoded.services.size)
        assertEquals(initial.appointments.size, decoded.appointments.size)
        assertEquals(initial.companions.size, decoded.companions.size)
        assertEquals(initial.followUpPlans.size, decoded.followUpPlans.size)

        // Mutate state across modules, then reset twice to verify idempotency
        ServiceRadarRepository(repo) { baseNowMs }.simulateServiceStateChange(
            DemoFixtureProvider.SVC_XRAY_ALPHA,
            ServiceAvailabilityState.AVAILABLE,
            "Temp fix"
        )
        CareCircleRepository(repo) { baseNowMs }.addCompanion(
            "Extra Person",
            "Friend",
            setOf(CarePermission.VIEW_VISIT_STATUS)
        )
        assertEquals(3, repo.read().companions.size)

        val reset1 = repo.resetDemoData(baseNowMs)
        val reset2 = repo.resetDemoData(baseNowMs)
        assertEquals(2, reset1.companions.size)
        assertEquals(
            ServiceAvailabilityState.UNAVAILABLE,
            reset1.services.find { it.id == DemoFixtureProvider.SVC_XRAY_ALPHA }?.state
        )
        assertEquals(DemoStateCodec.encode(reset1), DemoStateCodec.encode(reset2))
        assertEquals("https://doctortop.onrender.com", BuildConfig.DEFAULT_API_URL)
    }

    // --------------------------------------------------------- 3. FEATURE 1: SERVICE RADAR

    @Test
    fun serviceRadar_distinguishesClinicOpenFromUnavailableServiceAndPersistsSimulation() {
        val radar = ServiceRadarRepository(repo, clock = { baseNowMs })
        val alphaXray = radar.getService(DemoFixtureProvider.SVC_XRAY_ALPHA)
        assertNotNull(alphaXray)
        assertTrue("Clinic Alpha is OPEN while X-ray is UNAVAILABLE", alphaXray!!.clinicOpenButServiceUnavailable)

        val unavailableList = radar.searchServices(availabilityState = ServiceAvailabilityState.UNAVAILABLE)
        assertTrue(unavailableList.any { it.service.id == DemoFixtureProvider.SVC_XRAY_ALPHA })

        val cardio = radar.searchServices(specialty = "cardiologist")
        assertTrue(cardio.isNotEmpty())
        assertTrue(cardio.all { it.service.specialty == "cardiologist" })

        // Simulate local state change and verify persistence via fresh repository over same store
        radar.simulateServiceStateChange(
            DemoFixtureProvider.SVC_XRAY_ALPHA,
            ServiceAvailabilityState.LIMITED_HOURS,
            "Backup portable unit active"
        )
        val reloaded = ServiceRadarRepository(DemoSandboxRepository(store) { baseNowMs })
            .getService(DemoFixtureProvider.SVC_XRAY_ALPHA)
        assertEquals(ServiceAvailabilityState.LIMITED_HOURS, reloaded?.service?.state)
        assertFalse(reloaded!!.clinicOpenButServiceUnavailable)
    }

    // --------------------------------------------------------- 4. FEATURE 2: TRIP READINESS (NO-WASTED-TRIP)

    @Test
    fun tripReadiness_evaluatesAllOutcomesFreshnessClockAndNeverReturnsReadyOnUnknown() {
        var now = baseNowMs
        val engine = TripReadinessEngine(repo, clock = { now })

        // 1. Primary guided appointment has unavailable X-ray -> NOT_READY
        val disrupted = engine.evaluate(DemoFixtureProvider.APPT_PRIMARY_GUIDED)!!
        assertEquals(ReadinessOutcome.NOT_READY, disrupted.outcome)
        assertEquals(10, disrupted.checks.size)

        // 2. Ready sample appointment with fresh timestamps -> READY
        val ready = engine.evaluate(DemoFixtureProvider.APPT_READY_SAMPLE)!!
        assertEquals(ReadinessOutcome.READY, ready.outcome)
        assertEquals("FRESH", ready.freshnessState)

        // 3. Stale clock (+45 min) -> CHECK_BEFORE_LEAVING (STALE)
        now = baseNowMs + 45 * 60_000L
        val stale = engine.evaluate(DemoFixtureProvider.APPT_READY_SAMPLE)!!
        assertEquals(ReadinessOutcome.CHECK_BEFORE_LEAVING, stale.outcome)
        assertEquals("STALE", stale.freshnessState)

        // 4. Expired clock (+150 min) -> CHECK_BEFORE_LEAVING (EXPIRED_UNKNOWN)
        now = baseNowMs + 150 * 60_000L
        val expired = engine.evaluate(DemoFixtureProvider.APPT_READY_SAMPLE)!!
        assertEquals(ReadinessOutcome.CHECK_BEFORE_LEAVING, expired.outcome)
        assertEquals("EXPIRED_UNKNOWN", expired.freshnessState)

        // 5. Stale/unverified accessibility & incomplete docs appointment -> NEVER READY
        now = baseNowMs
        val staleCheck = engine.evaluate(DemoFixtureProvider.APPT_STALE_CHECK)!!
        assertFalse("Unverified/stale essential fields must never produce READY", staleCheck.outcome == ReadinessOutcome.READY)
        assertEquals(ReadinessOutcome.CHECK_BEFORE_LEAVING, staleCheck.outcome)

        // 6. Explicitly test UNKNOWN service status -> NEVER READY
        ServiceRadarRepository(repo) { baseNowMs }.simulateServiceStateChange(
            "demo-svc-cardio-beta", ServiceAvailabilityState.UNKNOWN, "Unconfirmed"
        )
        val unknownServiceEval = engine.evaluate(DemoFixtureProvider.APPT_READY_SAMPLE)!!
        assertEquals(ReadinessOutcome.CHECK_BEFORE_LEAVING, unknownServiceEval.outcome)

        // 7. Toggling checklist item persists cleanly
        val toggled = engine.toggleChecklistItem(DemoFixtureProvider.APPT_PRIMARY_GUIDED, "chk-2")!!
        assertTrue(toggled.prepChecklist.first { it.id == "chk-2" }.done)
        assertTrue(toggled.requiredDocsComplete)
    }

    // --------------------------------------------------------- 5. FEATURE 3: CARE CIRCLE

    @Test
    fun careCircle_granularPermissionsRevocationAndPrivateNotesNeverShared() {
        val care = CareCircleRepository(repo, clock = { baseNowMs })
        val added = care.addCompanion(
            name = "Demo Brother Alisher",
            relationship = "Brother",
            permissions = setOf(CarePermission.VIEW_APPOINTMENT_TIME)
        )
        assertTrue(added.active)

        val preview1 = care.projectSharedPreview(added.id, DemoFixtureProvider.APPT_PRIMARY_GUIDED)!!
        assertNotNull(preview1.appointmentTime)
        assertNull(preview1.clinicLocation)
        assertNull(preview1.arrivalInformation)
        // Verify private notes are strictly excluded from shared projection
        val serializedPreview = preview1.toString()
        val privatePatientNote = repo.read().appointments.first { it.id == DemoFixtureProvider.APPT_PRIMARY_GUIDED }.patientNotes
        assertFalse("Private patient notes must NEVER leak into companion preview", serializedPreview.contains(privatePatientNote))

        // Update permissions to include clinic location
        care.updatePermissions(added.id, setOf(CarePermission.VIEW_APPOINTMENT_TIME, CarePermission.VIEW_CLINIC_LOCATION))
        val preview2 = care.projectSharedPreview(added.id, DemoFixtureProvider.APPT_PRIMARY_GUIDED)!!
        assertNotNull(preview2.clinicLocation)

        // Revoke access immediately -> ALL shared fields become null
        care.revokeAccess(added.id)
        val previewRevoked = care.projectSharedPreview(added.id, DemoFixtureProvider.APPT_PRIMARY_GUIDED)!!
        assertFalse(previewRevoked.active)
        assertNull(previewRevoked.appointmentTime)
        assertNull(previewRevoked.clinicLocation)
        assertNull(previewRevoked.visitStatus)
        assertNull(previewRevoked.arrivalInformation)
        assertTrue(care.listShareHistory().any { it.action == "ACCESS_REVOKED" && it.companionId == added.id })
    }

    // --------------------------------------------------------- 6. FEATURE 4: ACCESSMAP

    @Test
    fun accessMap_unverifiedAttributeIsNeverCountedAsConfirmedMatch() {
        val accessMap = AccessMapRepository(repo)
        val required = setOf(AccessibilityFeature.WHEELCHAIR_ENTRANCE, AccessibilityFeature.ELEVATOR)

        // Demo Family Clinic Gamma has WHEELCHAIR_ENTRANCE=AVAILABLE, ELEVATOR=NOT_VERIFIED
        val gamma = repo.read().clinics.first { it.id == DemoFixtureProvider.CLINIC_GAMMA }
        assertEquals(AccessibilityState.NOT_VERIFIED, gamma.accessibility[AccessibilityFeature.ELEVATOR])

        val evalGamma = accessMap.evaluateClinic(gamma, required)
        assertFalse("NOT_VERIFIED must NEVER count as a confirmed match", evalGamma.fullyMatchesSelected)
        assertTrue(AccessibilityFeature.ELEVATOR in evalGamma.unverifiedFeatures)

        // Strict search MUST exclude Gamma and include Alpha & Beta (both AVAILABLE)
        val strictResults = accessMap.searchClinics(requiredFeatures = required, strictMatchOnly = true)
        assertFalse(strictResults.any { it.clinic.id == DemoFixtureProvider.CLINIC_GAMMA })
        assertTrue(strictResults.any { it.clinic.id == DemoFixtureProvider.CLINIC_ALPHA })
        assertTrue(strictResults.any { it.clinic.id == DemoFixtureProvider.CLINIC_BETA })
    }

    // --------------------------------------------------------- 7. FEATURE 5: LANGUAGE BRIDGE

    @Test
    fun languageBridge_coversAll7CategoriesTrilinguallyWithNonMedicalDisclaimer() {
        assertEquals(7, LanguageBridgeRepository.listCategories().size)
        for (cat in BridgeCategory.entries) {
            val phrases = LanguageBridgeRepository.search(cat)
            assertTrue("Category $cat must have curated phrases", phrases.size >= 3)
            phrases.forEach { p ->
                assertTrue(p.uz.isNotBlank())
                assertTrue(p.ru.isNotBlank())
                assertTrue(p.en.isNotBlank())
            }
        }
        val card = LanguageBridgeRepository.buildPresentationCard(LanguageBridgeRepository.phrases.first(), "en", "uz")
        assertTrue(card.patientText.isNotBlank())
        assertTrue(card.clinicText.isNotBlank())
        assertTrue(card.disclaimer.contains("Not medical translation", ignoreCase = true))
    }

    // --------------------------------------------------------- 8. FEATURE 6: FOLLOW-UP LOOP

    @Test
    fun followUpLoop_onlyEligibleForCompletedVisitsAndPersistsChecklistNotesReminder() {
        val followUp = FollowUpRepository(repo, clock = { baseNowMs })

        // Non-completed visits MUST NOT be eligible
        assertNull(followUp.getPlanForAppointment(DemoFixtureProvider.APPT_PRIMARY_GUIDED))
        assertNull(followUp.getPlanForAppointment(DemoFixtureProvider.APPT_READY_SAMPLE))

        // Completed visit IS eligible
        val plan = followUp.getPlanForAppointment(DemoFixtureProvider.APPT_COMPLETED_FOLLOWUP)
        assertNotNull(plan)
        val planId = plan!!.id

        // Update checklist item state
        val afterCheck = followUp.updateChecklistState(planId, "fu-i1", FollowUpItemState.COMPLETED)!!
        assertEquals(FollowUpItemState.COMPLETED, afterCheck.checklist.first { it.id == "fu-i1" }.state)

        // Update & delete private notes
        val afterNote = followUp.updatePrivateNotes(planId, "Bring printed receipt on Friday")!!
        assertEquals("Bring printed receipt on Friday", afterNote.privateNotes)
        val afterDelete = followUp.deletePrivateNotes(planId)!!
        assertEquals("", afterDelete.privateNotes)

        // Toggle local demo reminder
        val afterReminder = followUp.toggleLocalReminder(planId, true, "Friday 09:00 local demo reminder")!!
        assertTrue(afterReminder.localReminderEnabled)
        assertTrue(afterReminder.timeline.any { it.title.contains("Reminder Enabled") })
    }

    // --------------------------------------------------------- 9. FEATURE 7: SERVICE RECOVERY

    @Test
    fun serviceRecovery_handlesAll4DisruptionsPreservesNotesAndRecalculatesReadinessToReady() {
        val readiness = TripReadinessEngine(repo, clock = { baseNowMs })
        val recovery = ServiceRecoveryEngine(repo, readiness, clock = { baseNowMs })

        // Verify all 4 repeatable disruption triggers
        for (scenario in DisruptionScenario.entries) {
            repo.resetDemoData(baseNowMs)
            val disrupted = recovery.triggerDisruption(DemoFixtureProvider.APPT_READY_SAMPLE, scenario)!!
            assertEquals(RecoveryState.DISRUPTION_DETECTED, disrupted.recoveryState)
            assertEquals(scenario, disrupted.disruptionScenario)
            assertEquals(ReadinessOutcome.NOT_READY, readiness.evaluate(DemoFixtureProvider.APPT_READY_SAMPLE)!!.outcome)
        }

        // Full recovery flow on primary guided X-ray appointment
        repo.resetDemoData(baseNowMs)
        val before = repo.read().appointments.first { it.id == DemoFixtureProvider.APPT_PRIMARY_GUIDED }
        val originalNotes = before.patientNotes
        val originalPrep = before.prepChecklist

        assertEquals(ReadinessOutcome.NOT_READY, readiness.evaluate(DemoFixtureProvider.APPT_PRIMARY_GUIDED)!!.outcome)

        val alternatives = recovery.findAlternatives(DemoFixtureProvider.APPT_PRIMARY_GUIDED)
        assertTrue("Compatible X-ray alternatives must be found (Beta / Delta)", alternatives.isNotEmpty())
        val chosen = alternatives.first()
        assertTrue(chosen.clinic.id != before.clinicId)

        val result = recovery.applyRecoverySelection(DemoFixtureProvider.APPT_PRIMARY_GUIDED, chosen)!!
        assertEquals(DemoAppointmentStatus.CONFIRMED, result.appointment.status)
        assertEquals(RecoveryState.DEMO_RESCHEDULED, result.appointment.recoveryState)
        assertEquals(originalNotes, result.appointment.patientNotes)
        assertEquals(originalPrep, result.appointment.prepChecklist)
        assertTrue(result.appointment.timeline.any { it.title.contains("Service Recovery Completed") })
        assertEquals(ReadinessOutcome.READY, result.recalculatedReadiness.outcome)
    }

    // --------------------------------------------------------- 10. GUIDED DEMO CONTROLLER

    @Test
    fun guidedDemoController_tracksProgressRestartsAndResetsCleanly() {
        val controller = DemoScenarioController(repo)
        assertEquals(9, controller.steps.size)

        controller.start()
        assertTrue(controller.state().started)
        controller.markCompleted("step_1_radar")
        controller.markCompleted("step_2_readiness_blocked")
        assertEquals(2, controller.state().completedStepIds.size)
        assertEquals(2, controller.state().currentStepIndex)

        controller.restartStoryline()
        assertEquals(0, controller.state().completedStepIds.size)
        assertEquals(0, controller.state().currentStepIndex)
    }

    // --------------------------------------------------------- 11. 5.1.1 ENTRY/EXIT, BACK NAV & CACHE ISOLATION

    @Test
    fun demoEntryAndBackNavigation_handlesLoginHomeAccountAndColdResumeConsistently() {
        // 1. Entry from Login -> Back always exits cleanly to Login
        DemoModeManager.initForTest(demoActive = true, entryOrigin = DemoEntryOrigin.LOGIN)
        assertEquals(DemoEntryOrigin.LOGIN, DemoModeManager.entryOrigin())
        assertEquals(
            DemoBackAction.EXIT_TO_LOGIN,
            DemoModeManager.resolveBackNavigation(DemoEntryOrigin.LOGIN, hasProductionSession = false)
        )
        assertEquals(
            DemoBackAction.EXIT_TO_LOGIN,
            DemoModeManager.resolveBackNavigation(DemoEntryOrigin.LOGIN, hasProductionSession = true)
        )

        // 2. Entry from MainActivity (HOME) -> Back restores previous production screen when session exists
        DemoModeManager.initForTest(demoActive = true, entryOrigin = DemoEntryOrigin.HOME)
        assertEquals(DemoEntryOrigin.HOME, DemoModeManager.entryOrigin())
        assertEquals(
            DemoBackAction.EXIT_TO_PREVIOUS_PRODUCTION,
            DemoModeManager.resolveBackNavigation(DemoEntryOrigin.HOME, hasProductionSession = true)
        )
        assertEquals(
            DemoBackAction.EXIT_TO_LOGIN,
            DemoModeManager.resolveBackNavigation(DemoEntryOrigin.HOME, hasProductionSession = false)
        )

        // 3. Entry from AccountActivity (ACCOUNT) -> Back restores previous production screen when session exists
        DemoModeManager.initForTest(demoActive = true, entryOrigin = DemoEntryOrigin.ACCOUNT)
        assertEquals(DemoEntryOrigin.ACCOUNT, DemoModeManager.entryOrigin())
        assertEquals(
            DemoBackAction.EXIT_TO_PREVIOUS_PRODUCTION,
            DemoModeManager.resolveBackNavigation(DemoEntryOrigin.ACCOUNT, hasProductionSession = true)
        )

        // 4. Cold-resume in Demo Mode -> respects session availability
        assertEquals(
            DemoBackAction.EXIT_TO_PREVIOUS_PRODUCTION,
            DemoModeManager.resolveBackNavigation(DemoEntryOrigin.COLD_RESUME, hasProductionSession = true)
        )
        assertEquals(
            DemoBackAction.EXIT_TO_LOGIN,
            DemoModeManager.resolveBackNavigation(DemoEntryOrigin.COLD_RESUME, hasProductionSession = false)
        )
    }

    @Test
    fun productionLocalCache_isStrictlyBlockedWhileDemoModeIsActiveAndRestoredOnExit() {
        DemoModeManager.initForTest(demoActive = true, entryOrigin = DemoEntryOrigin.HOME)
        assertFalse("Production LocalCache must NEVER be exposed in Demo Mode", DemoModeManager.shouldAllowProductionCache())

        DemoModeManager.initForTest(demoActive = false, entryOrigin = DemoEntryOrigin.NONE)
        assertTrue("Production LocalCache is restored once Demo Mode exits", DemoModeManager.shouldAllowProductionCache())
    }

    // --------------------------------------------------------- 12. 5.1.1 CARE CIRCLE LABEL & LANGUAGE BRIDGE BANNER

    @Test
    fun careCirclePermissionLabels_mapAllFourPermissionsAccuratelyWithoutVisitPassBug() {
        val mapped = CarePermission.entries.associateWith { CareCircleActivity.permissionStringRes(it) }
        assertEquals(4, mapped.size)
        assertEquals(4, mapped.values.toSet().size)
        assertEquals(R.string.care_perm_clinic_time, mapped[CarePermission.VIEW_APPOINTMENT_TIME])
        assertEquals(R.string.care_perm_clinic_location, mapped[CarePermission.VIEW_CLINIC_LOCATION])
        assertEquals(R.string.care_perm_status, mapped[CarePermission.VIEW_VISIT_STATUS])
        assertEquals(R.string.care_perm_arrival, mapped[CarePermission.VIEW_ARRIVAL_INFORMATION])
        assertFalse(
            "VIEW_CLINIC_LOCATION must NOT map to R.string.care_perm_pass",
            mapped[CarePermission.VIEW_CLINIC_LOCATION] == R.string.care_perm_pass
        )
    }

    @Test
    fun languageBridgeBanner_visibleOnlyInDemoModeAndHiddenInProductionMode() {
        assertTrue(LanguageBridgeActivity.shouldShowDemoBanner(isDemoMode = true))
        assertFalse(LanguageBridgeActivity.shouldShowDemoBanner(isDemoMode = false))
    }

    // --------------------------------------------------------- 13. 5.1.1 LOCALIZATION COMPLETENESS

    @Test
    fun demoLocalizer_mapsEvery51EnumAndReadinessCodeToDistinctValidStringResources() {
        assertEquals(AccessibilityFeature.entries.size, AccessibilityFeature.entries.map { DemoLocalizer.accessibilityFeatureRes(it) }.toSet().size)
        assertEquals(AccessibilityState.entries.size, AccessibilityState.entries.map { DemoLocalizer.accessibilityStateRes(it) }.toSet().size)
        assertEquals(DemoClinicStatus.entries.size, DemoClinicStatus.entries.map { DemoLocalizer.clinicStatusRes(it) }.toSet().size)
        assertEquals(ServiceAvailabilityState.entries.size, ServiceAvailabilityState.entries.map { DemoLocalizer.serviceStateRes(it) }.toSet().size)
        assertEquals(ReadinessOutcome.entries.size, ReadinessOutcome.entries.map { DemoLocalizer.readinessOutcomeRes(it) }.toSet().size)
        assertEquals(RecoveryState.entries.size, RecoveryState.entries.map { DemoLocalizer.recoveryStateRes(it) }.toSet().size)
        assertEquals(DisruptionScenario.entries.size, DisruptionScenario.entries.map { DemoLocalizer.disruptionReasonRes(it) }.toSet().size)
        assertEquals(DemoAppointmentStatus.entries.size, DemoAppointmentStatus.entries.map { DemoLocalizer.appointmentStatusRes(it) }.toSet().size)
        assertEquals(FollowUpItemState.entries.size, FollowUpItemState.entries.map { DemoLocalizer.followUpStateRes(it) }.toSet().size)

        val checkCodes = listOf(
            "CLINIC_STATUS", "DOCTOR_STATUS", "SERVICE_STATUS", "APPOINTMENT_STATUS",
            "OPERATING_HOURS", "DOCUMENTS_PREP", "ACCESSIBILITY", "FRESHNESS",
            "DISRUPTION", "TRAVEL_BUFFER"
        )
        assertEquals(10, checkCodes.map { DemoLocalizer.readinessCheckTitleRes(it) }.toSet().size)
    }
}
