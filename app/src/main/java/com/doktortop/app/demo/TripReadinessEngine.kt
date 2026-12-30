package com.doktortop.app.demo

data class ReadinessCheckItem(
    val code: String,
    val label: String,
    val status: ReadinessOutcome,
    val detail: String
)

data class TripReadinessReport(
    val appointmentId: String,
    val outcome: ReadinessOutcome,
    val freshnessState: String, // FRESH, STALE, EXPIRED_UNKNOWN
    val checks: List<ReadinessCheckItem>,
    val reasons: List<String>,
    val recommendedNextStep: String,
    val evaluatedAtMs: Long
)

/**
 * Feature 2 — No-Wasted-Trip / Trip Readiness Check.
 * Deterministic organizational readiness engine evaluating 10 independent operational signals.
 * Never returns READY when essential information is UNKNOWN, stale, or disrupted.
 */
class TripReadinessEngine(
    private val repo: DemoSandboxRepository,
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    companion object {
        const val FRESH_THRESHOLD_MS = 30 * 60_000L
        const val STALE_THRESHOLD_MS = 120 * 60_000L
    }

    fun evaluate(appointmentId: String, nowMs: Long = clock()): TripReadinessReport? {
        val state = repo.read()
        val appt = state.appointments.find { it.id == appointmentId } ?: return null
        val clinic = state.clinics.find { it.id == appt.clinicId }
        val doctor = state.doctors.find { it.id == appt.doctorId }
        val svc = state.services.find { it.id == appt.serviceId }

        val checks = ArrayList<ReadinessCheckItem>()
        val blockingReasons = ArrayList<String>()
        val cautionReasons = ArrayList<String>()

        // 1. Clinic operational status
        when (clinic?.clinicStatus) {
            DemoClinicStatus.OPEN -> checks.add(
                ReadinessCheckItem("CLINIC_STATUS", "Clinic status", ReadinessOutcome.READY, "Clinic is OPEN (demo status).")
            )
            DemoClinicStatus.CLOSED, DemoClinicStatus.TEMPORARILY_CLOSED -> {
                checks.add(ReadinessCheckItem("CLINIC_STATUS", "Clinic status", ReadinessOutcome.NOT_READY, "Clinic is currently ${clinic.clinicStatus.name}."))
                blockingReasons.add("Clinic is closed.")
            }
            else -> {
                checks.add(ReadinessCheckItem("CLINIC_STATUS", "Clinic status", ReadinessOutcome.CHECK_BEFORE_LEAVING, "Clinic operational status is UNKNOWN."))
                cautionReasons.add("Clinic operational status is unknown.")
            }
        }

        // 2. Doctor availability
        when {
            doctor == null || !doctor.statusKnown -> {
                checks.add(ReadinessCheckItem("DOCTOR_STATUS", "Doctor availability", ReadinessOutcome.CHECK_BEFORE_LEAVING, "Doctor availability is currently UNKNOWN."))
                cautionReasons.add("Doctor availability is unconfirmed.")
            }
            doctor.available -> {
                checks.add(ReadinessCheckItem("DOCTOR_STATUS", "Doctor availability", ReadinessOutcome.READY, "${doctor.fullName} is available on shift (demo)."))
            }
            else -> {
                checks.add(ReadinessCheckItem("DOCTOR_STATUS", "Doctor availability", ReadinessOutcome.NOT_READY, "${doctor.fullName} is currently unavailable."))
                blockingReasons.add("Assigned doctor is unavailable.")
            }
        }

        // 3. Required service availability (Service Radar)
        if (svc == null) {
            checks.add(ReadinessCheckItem("SERVICE_STATUS", "Required service", ReadinessOutcome.CHECK_BEFORE_LEAVING, "Required service availability is UNKNOWN."))
            cautionReasons.add("Required service availability is unknown.")
        } else {
            when (svc.state) {
                ServiceAvailabilityState.AVAILABLE, ServiceAvailabilityState.APPOINTMENT_REQUIRED -> {
                    checks.add(ReadinessCheckItem("SERVICE_STATUS", "Required service", ReadinessOutcome.READY, "${svc.name}: ${svc.state.name.replace('_', ' ')}."))
                }
                ServiceAvailabilityState.LIMITED_HOURS -> {
                    checks.add(ReadinessCheckItem("SERVICE_STATUS", "Required service", ReadinessOutcome.CHECK_BEFORE_LEAVING, "${svc.name} operates on limited hours (${svc.operatingHours})."))
                    cautionReasons.add("${svc.name} has limited hours today.")
                }
                ServiceAvailabilityState.UNAVAILABLE -> {
                    checks.add(ReadinessCheckItem("SERVICE_STATUS", "Required service", ReadinessOutcome.NOT_READY, "${svc.name} is temporarily unavailable: ${svc.note}"))
                    blockingReasons.add("Required service (${svc.name}) is temporarily unavailable.")
                }
                ServiceAvailabilityState.UNKNOWN -> {
                    checks.add(ReadinessCheckItem("SERVICE_STATUS", "Required service", ReadinessOutcome.CHECK_BEFORE_LEAVING, "${svc.name} availability is UNKNOWN."))
                    cautionReasons.add("Required service availability is unknown.")
                }
            }
        }

        // 4. Appointment confirmation status
        when (appt.status) {
            DemoAppointmentStatus.CONFIRMED -> {
                checks.add(ReadinessCheckItem("APPOINTMENT_STATUS", "Booking confirmation", ReadinessOutcome.READY, "Visit slot is confirmed (${appt.scheduledWindowLabel})."))
            }
            DemoAppointmentStatus.PENDING -> {
                checks.add(ReadinessCheckItem("APPOINTMENT_STATUS", "Booking confirmation", ReadinessOutcome.CHECK_BEFORE_LEAVING, "Booking confirmation is still pending."))
                cautionReasons.add("Appointment is not yet confirmed.")
            }
            DemoAppointmentStatus.CANCELLED -> {
                checks.add(ReadinessCheckItem("APPOINTMENT_STATUS", "Booking confirmation", ReadinessOutcome.NOT_READY, "Appointment has been cancelled."))
                blockingReasons.add("Appointment is cancelled.")
            }
            DemoAppointmentStatus.EXPIRED -> {
                checks.add(ReadinessCheckItem("APPOINTMENT_STATUS", "Booking confirmation", ReadinessOutcome.NOT_READY, "Appointment confirmation has expired."))
                blockingReasons.add("Appointment confirmation has expired.")
            }
            DemoAppointmentStatus.COMPLETED -> {
                checks.add(ReadinessCheckItem("APPOINTMENT_STATUS", "Booking confirmation", ReadinessOutcome.READY, "Visit already completed."))
            }
        }

        // 5. Arrival window vs clinic operating hours (with illustrative travel buffer)
        if (clinic != null) {
            val arrivalTotalMins = appt.arrivalHourLocal * 60 + appt.arrivalMinuteLocal + appt.illustrativeTravelMinutes
            val openMins = clinic.openingHour * 60
            val closeMins = clinic.closingHour * 60
            if (arrivalTotalMins < openMins || arrivalTotalMins >= closeMins) {
                checks.add(
                    ReadinessCheckItem(
                        "OPERATING_HOURS",
                        "Arrival vs operating hours",
                        ReadinessOutcome.NOT_READY,
                        "Estimated arrival (${formatTime(arrivalTotalMins)}) falls outside clinic hours (${clinic.openingHour}:00–${clinic.closingHour}:00)."
                    )
                )
                blockingReasons.add("Estimated arrival falls outside clinic operating hours.")
            } else if (closeMins - arrivalTotalMins < 30) {
                checks.add(
                    ReadinessCheckItem(
                        "OPERATING_HOURS",
                        "Arrival vs operating hours",
                        ReadinessOutcome.CHECK_BEFORE_LEAVING,
                        "Tight arrival margin before closing (${clinic.closingHour}:00)."
                    )
                )
                cautionReasons.add("Arrival is within 30 minutes of clinic closing time.")
            } else {
                checks.add(
                    ReadinessCheckItem(
                        "OPERATING_HOURS",
                        "Arrival vs operating hours",
                        ReadinessOutcome.READY,
                        "Fits clinic hours (${clinic.openingHour}:00–${clinic.closingHour}:00) including ~${appt.illustrativeTravelMinutes}m illustrative travel."
                    )
                )
            }
        }

        // 6. Required documents checklist completion
        if (appt.requiredDocsComplete) {
            val pendingPrep = appt.prepChecklist.count { !it.done }
            val note = if (pendingPrep == 0) {
                "Required documents and preparation items are complete."
            } else {
                "Required documents confirmed ($pendingPrep optional reminder item open)."
            }
            checks.add(ReadinessCheckItem("DOCUMENTS_PREP", "Documents & preparation", ReadinessOutcome.READY, note))
        } else {
            checks.add(ReadinessCheckItem("DOCUMENTS_PREP", "Documents & preparation", ReadinessOutcome.CHECK_BEFORE_LEAVING, "Required documents are not yet marked ready."))
            cautionReasons.add("Complete required documents before leaving.")
        }

        // 7. Clinic accessibility match against selected needs
        if (appt.selectedAccessibilityNeeds.isNotEmpty() && clinic != null) {
            val unavailable = appt.selectedAccessibilityNeeds.filter { clinic.accessibility[it] == AccessibilityState.UNAVAILABLE }
            val unverified = appt.selectedAccessibilityNeeds.filter { (clinic.accessibility[it] ?: AccessibilityState.NOT_VERIFIED) == AccessibilityState.NOT_VERIFIED }
            when {
                unavailable.isNotEmpty() -> {
                    checks.add(ReadinessCheckItem("ACCESSIBILITY", "Accessibility match", ReadinessOutcome.NOT_READY, "Selected need(s) unavailable: ${unavailable.joinToString { AccessMapRepository.labelOf(it) }}."))
                    blockingReasons.add("Required accessibility feature is unavailable at this clinic.")
                }
                unverified.isNotEmpty() -> {
                    checks.add(ReadinessCheckItem("ACCESSIBILITY", "Accessibility match", ReadinessOutcome.CHECK_BEFORE_LEAVING, "Selected need(s) not verified: ${unverified.joinToString { AccessMapRepository.labelOf(it) }}."))
                    cautionReasons.add("One or more accessibility features are not verified.")
                }
                else -> {
                    checks.add(ReadinessCheckItem("ACCESSIBILITY", "Accessibility match", ReadinessOutcome.READY, "All selected accessibility needs are confirmed (demo)."))
                }
            }
        } else {
            checks.add(ReadinessCheckItem("ACCESSIBILITY", "Accessibility match", ReadinessOutcome.READY, "No blocking accessibility mismatches."))
        }

        // 8. Operational data freshness
        val oldestSignalMs = listOfNotNull(
            clinic?.pulseUpdatedAtMs,
            doctor?.statusUpdatedAtMs,
            svc?.lastUpdatedAtMs
        ).minOrNull() ?: 0L
        val ageMs = (nowMs - oldestSignalMs).coerceAtLeast(0L)
        val freshnessState = when {
            oldestSignalMs <= 0L || ageMs > STALE_THRESHOLD_MS -> "EXPIRED_UNKNOWN"
            ageMs > FRESH_THRESHOLD_MS -> "STALE"
            else -> "FRESH"
        }
        when (freshnessState) {
            "FRESH" -> checks.add(ReadinessCheckItem("FRESHNESS", "Operational freshness", ReadinessOutcome.READY, "Updated ${ageMs / 60_000L} min ago (FRESH)."))
            "STALE" -> {
                checks.add(ReadinessCheckItem("FRESHNESS", "Operational freshness", ReadinessOutcome.CHECK_BEFORE_LEAVING, "Last operational update was ${ageMs / 60_000L} min ago (STALE)."))
                cautionReasons.add("Clinic/service operational timestamps are stale.")
            }
            else -> {
                checks.add(ReadinessCheckItem("FRESHNESS", "Operational freshness", ReadinessOutcome.CHECK_BEFORE_LEAVING, "Operational status is expired or unverified (>2h old)."))
                cautionReasons.add("Operational data is expired; reconfirm before travelling.")
            }
        }

        // 9. Disruption / queue warning
        if (appt.disruptionScenario != null || appt.recoveryState == RecoveryState.DISRUPTION_DETECTED || appt.recoveryState == RecoveryState.ALTERNATIVES_AVAILABLE || appt.recoveryState == RecoveryState.PATIENT_ACTION_REQUIRED) {
            checks.add(ReadinessCheckItem("DISRUPTION", "Disruption check", ReadinessOutcome.NOT_READY, "Active disruption: ${appt.disruptionReason.ifBlank { appt.disruptionScenario?.name ?: "Operational alert" }}"))
            if (blockingReasons.none { it.contains("disrupt", ignoreCase = true) }) {
                blockingReasons.add("Active operational disruption detected.")
            }
        } else {
            checks.add(ReadinessCheckItem("DISRUPTION", "Disruption check", ReadinessOutcome.READY, "No active clinic disruptions."))
        }

        // 10. Illustrative travel time buffer
        checks.add(
            ReadinessCheckItem(
                "TRAVEL_BUFFER",
                "Illustrative travel time",
                ReadinessOutcome.READY,
                "~${appt.illustrativeTravelMinutes} min illustrative travel buffer (demo estimate, no live GPS)."
            )
        )

        val finalOutcome = when {
            blockingReasons.isNotEmpty() -> ReadinessOutcome.NOT_READY
            cautionReasons.isNotEmpty() -> ReadinessOutcome.CHECK_BEFORE_LEAVING
            else -> ReadinessOutcome.READY
        }

        val allReasons = blockingReasons + cautionReasons
        val nextStep = when (finalOutcome) {
            ReadinessOutcome.NOT_READY -> "Do not travel yet — open Service Recovery to switch to a compatible demo alternative."
            ReadinessOutcome.CHECK_BEFORE_LEAVING -> "Verify the highlighted item(s) or finish your document checklist before leaving."
            ReadinessOutcome.READY -> "All operational checks are ready — proceed with your Visit Pass and Language Bridge card."
        }

        return TripReadinessReport(
            appointmentId = appointmentId,
            outcome = finalOutcome,
            freshnessState = freshnessState,
            checks = checks,
            reasons = if (allReasons.isEmpty()) listOf("All 10 operational readiness checks passed (demo).") else allReasons,
            recommendedNextStep = nextStep,
            evaluatedAtMs = nowMs
        )
    }

    fun toggleChecklistItem(appointmentId: String, itemId: String): DemoAppointment? {
        val updated = repo.mutate { st ->
            st.copy(appointments = st.appointments.map { a ->
                if (a.id != appointmentId) a else {
                    val newList = a.prepChecklist.map { i -> if (i.id == itemId) i.copy(done = !i.done) else i }
                    val docsReady = newList.all { it.done }
                    a.copy(prepChecklist = newList, requiredDocsComplete = docsReady)
                }
            })
        }
        return updated.appointments.find { it.id == appointmentId }
    }

    fun setRequiredDocsComplete(appointmentId: String, complete: Boolean): DemoAppointment? {
        val updated = repo.mutate { st ->
            st.copy(appointments = st.appointments.map { a ->
                if (a.id != appointmentId) a else a.copy(requiredDocsComplete = complete)
            })
        }
        return updated.appointments.find { it.id == appointmentId }
    }

    private fun formatTime(totalMins: Int): String {
        val h = (totalMins / 60) % 24
        val m = totalMins % 60
        return String.format("%02d:%02d", h, m)
    }
}
