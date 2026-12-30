package com.doktortop.app.demo

data class RecoveryOption(
    val clinic: DemoClinic,
    val doctor: DemoDoctor,
    val service: DemoService,
    val suggestedWindow: String,
    val matchedAccessibilityCount: Int,
    val totalAccessibilityNeeds: Int,
    val compatibilityReason: String
)

data class RecoveryApplicationResult(
    val appointment: DemoAppointment,
    val recalculatedReadiness: TripReadinessReport
)

/**
 * Feature 7 — Service Recovery.
 * Handles repeatable disruption scenarios, computes compatible demo alternatives,
 * applies patient selection while preserving patient notes, prep checklist, and visit history,
 * and immediately recalculates Trip Readiness.
 */
class ServiceRecoveryEngine(
    private val repo: DemoSandboxRepository,
    private val readinessEngine: TripReadinessEngine,
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    fun triggerDisruption(appointmentId: String, scenario: DisruptionScenario): DemoAppointment? {
        val now = clock()
        val reason = when (scenario) {
            DisruptionScenario.DOCTOR_UNAVAILABLE -> "Assigned demo doctor became unavailable unexpectedly."
            DisruptionScenario.SLOT_CANCELLED -> "Confirmed demo appointment slot was cancelled by clinic schedule change."
            DisruptionScenario.SERVICE_UNAVAILABLE -> "Required demo diagnostic service went temporarily unavailable."
            DisruptionScenario.CLINIC_CLOSED -> "Demo clinic closed temporarily due to facility disruption."
        }
        val state = repo.mutate { st ->
            val target = st.appointments.find { it.id == appointmentId } ?: return@mutate st
            val clinics = if (scenario == DisruptionScenario.CLINIC_CLOSED) {
                st.clinics.map { c -> if (c.id == target.clinicId) c.copy(clinicStatus = DemoClinicStatus.CLOSED, pulseUpdatedAtMs = now) else c }
            } else st.clinics
            val doctors = if (scenario == DisruptionScenario.DOCTOR_UNAVAILABLE) {
                st.doctors.map { d -> if (d.id == target.doctorId) d.copy(available = false, statusKnown = true, statusUpdatedAtMs = now) else d }
            } else st.doctors
            val services = if (scenario == DisruptionScenario.SERVICE_UNAVAILABLE) {
                st.services.map { s ->
                    if (s.id == target.serviceId) s.copy(state = ServiceAvailabilityState.UNAVAILABLE, note = reason, lastUpdatedAtMs = now) else s
                }
            } else st.services

            val appts = st.appointments.map { a ->
                if (a.id != appointmentId) a else {
                    a.copy(
                        status = if (scenario == DisruptionScenario.SLOT_CANCELLED) DemoAppointmentStatus.CANCELLED else a.status,
                        recoveryState = RecoveryState.DISRUPTION_DETECTED,
                        disruptionScenario = scenario,
                        disruptionReason = reason,
                        timeline = a.timeline + DemoTimelineEvent(
                            id = "evt_disrupt_$now",
                            title = "Disruption Detected (${scenario.name})",
                            detail = reason,
                            timestampMs = now
                        )
                    )
                }
            }
            st.copy(clinics = clinics, doctors = doctors, services = services, appointments = appts)
        }
        return state.appointments.find { it.id == appointmentId }
    }

    fun findAlternatives(appointmentId: String): List<RecoveryOption> {
        val state = repo.read()
        val appt = state.appointments.find { it.id == appointmentId } ?: return emptyList()
        val currentService = state.services.find { it.id == appt.serviceId }
        val targetServiceName = currentService?.name?.lowercase() ?: ""
        val targetSpecialty = currentService?.specialty?.lowercase() ?: ""

        val candidates = ArrayList<RecoveryOption>()
        for (clinic in state.clinics) {
            if (clinic.clinicStatus != DemoClinicStatus.OPEN) continue
            val matchingServices = state.services.filter { svc ->
                svc.clinicId == clinic.id &&
                    (svc.state == ServiceAvailabilityState.AVAILABLE || svc.state == ServiceAvailabilityState.APPOINTMENT_REQUIRED) &&
                    (svc.name.lowercase() == targetServiceName || svc.specialty.lowercase() == targetSpecialty)
            }
            for (svc in matchingServices) {
                if (clinic.id == appt.clinicId && svc.id == appt.serviceId &&
                    (appt.disruptionScenario == DisruptionScenario.SERVICE_UNAVAILABLE || appt.disruptionScenario == DisruptionScenario.CLINIC_CLOSED)
                ) continue

                val availDoc = state.doctors.find { d ->
                    d.clinicId == clinic.id &&
                        d.available &&
                        d.statusKnown &&
                        !(d.id == appt.doctorId && appt.disruptionScenario == DisruptionScenario.DOCTOR_UNAVAILABLE) &&
                        (d.specialty.equals(svc.specialty, ignoreCase = true) || d.specialty.equals(targetSpecialty, ignoreCase = true))
                } ?: state.doctors.find { d ->
                    d.clinicId == clinic.id && d.available && d.statusKnown && d.id != appt.doctorId
                } ?: continue

                val matchedAcc = appt.selectedAccessibilityNeeds.count { clinic.accessibility[it] == AccessibilityState.AVAILABLE }
                val window = availDoc.demoWindows.firstOrNull() ?: svc.estimatedWindow
                val exactSvc = svc.name.equals(currentService?.name, ignoreCase = true)
                val reason = buildString {
                    append(if (exactSvc) "Matching service (${svc.name}) available now" else "Compatible ${svc.specialty} service available")
                    append(" • Doctor available")
                    if (appt.selectedAccessibilityNeeds.isNotEmpty()) {
                        append(" • Accessibility $matchedAcc/${appt.selectedAccessibilityNeeds.size} confirmed")
                    }
                }
                candidates.add(
                    RecoveryOption(
                        clinic = clinic,
                        doctor = availDoc,
                        service = svc,
                        suggestedWindow = window,
                        matchedAccessibilityCount = matchedAcc,
                        totalAccessibilityNeeds = appt.selectedAccessibilityNeeds.size,
                        compatibilityReason = reason
                    )
                )
            }
        }

        val sorted = candidates.sortedWith(
            compareByDescending<RecoveryOption> { it.service.name.equals(currentService?.name, ignoreCase = true) }
                .thenByDescending { it.matchedAccessibilityCount }
                .thenByDescending { it.service.state == ServiceAvailabilityState.AVAILABLE }
        )

        if (sorted.isNotEmpty() && appt.recoveryState == RecoveryState.DISRUPTION_DETECTED) {
            repo.mutate { st ->
                st.copy(appointments = st.appointments.map { a ->
                    if (a.id == appointmentId) a.copy(recoveryState = RecoveryState.ALTERNATIVES_AVAILABLE) else a
                })
            }
        }
        return sorted
    }

    /**
     * Applies patient's chosen demo alternative:
     * - Switches clinic, doctor, service, and arrival window.
     * - Preserves patientNotes, prepChecklist, selectedAccessibilityNeeds, and originalClinicName.
     * - Refreshes operational timestamps on the chosen demo slot so Trip Readiness recalculates cleanly.
     */
    fun applyRecoverySelection(appointmentId: String, option: RecoveryOption): RecoveryApplicationResult? {
        val now = clock()
        val parsedHour = option.suggestedWindow.substringBefore(":").toIntOrNull() ?: 11
        val parsedMin = option.suggestedWindow.substringAfter(":", "00").take(2).toIntOrNull() ?: 0

        val state = repo.mutate { st ->
            val clinics = st.clinics.map { c -> if (c.id == option.clinic.id) c.copy(pulseUpdatedAtMs = now) else c }
            val doctors = st.doctors.map { d -> if (d.id == option.doctor.id) d.copy(statusUpdatedAtMs = now) else d }
            val services = st.services.map { s -> if (s.id == option.service.id) s.copy(lastUpdatedAtMs = now) else s }

            val appts = st.appointments.map { a ->
                if (a.id != appointmentId) a else {
                    a.copy(
                        clinicId = option.clinic.id,
                        doctorId = option.doctor.id,
                        serviceId = option.service.id,
                        status = DemoAppointmentStatus.CONFIRMED,
                        scheduledWindowLabel = option.suggestedWindow,
                        arrivalHourLocal = parsedHour,
                        arrivalMinuteLocal = parsedMin,
                        patientNotes = a.patientNotes,
                        prepChecklist = a.prepChecklist,
                        selectedAccessibilityNeeds = a.selectedAccessibilityNeeds,
                        originalClinicName = a.originalClinicName,
                        recoveryState = RecoveryState.DEMO_RESCHEDULED,
                        disruptionScenario = null,
                        disruptionReason = "",
                        timeline = a.timeline + DemoTimelineEvent(
                            id = "evt_recovered_$now",
                            title = "Service Recovery Completed (DEMO)",
                            detail = "Switched to ${option.clinic.name} — ${option.doctor.fullName} (${option.service.name}) at ${option.suggestedWindow}. Patient notes & preparation preserved.",
                            timestampMs = now
                        )
                    )
                }
            }
            st.copy(clinics = clinics, doctors = doctors, services = services, appointments = appts)
        }
        val updated = state.appointments.find { it.id == appointmentId } ?: return null
        val recalculated = readinessEngine.evaluate(appointmentId, now) ?: return null
        return RecoveryApplicationResult(updated, recalculated)
    }
}
