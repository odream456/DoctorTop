package com.doktortop.app.demo

/**
 * Feature 6 — DoctorTop Follow-up Loop.
 * Strictly post-visit organizational coordination for COMPLETED demo visits ONLY.
 * Separate from pre-visit preparation. Never fabricates lab values, diagnoses, or prescriptions.
 */
class FollowUpRepository(
    private val repo: DemoSandboxRepository,
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    /** Only COMPLETED demo appointments are eligible for Follow-up Loop. */
    fun listCompletedAppointments(): List<DemoAppointment> =
        repo.read().appointments.filter { it.status == DemoAppointmentStatus.COMPLETED }

    fun listEligiblePlans(): List<DemoFollowUpPlan> {
        val st = repo.read()
        val completedIds = st.appointments
            .filter { it.status == DemoAppointmentStatus.COMPLETED }
            .map { it.id }
            .toSet()
        return st.followUpPlans.filter { it.appointmentId in completedIds }
    }

    fun getPlanForAppointment(appointmentId: String): DemoFollowUpPlan? {
        val st = repo.read()
        val appt = st.appointments.find { it.id == appointmentId } ?: return null
        if (appt.status != DemoAppointmentStatus.COMPLETED) return null
        return st.followUpPlans.find { it.appointmentId == appointmentId }
    }

    fun updateChecklistState(planId: String, itemId: String, newState: FollowUpItemState): DemoFollowUpPlan? {
        val now = clock()
        val updated = repo.mutate { st ->
            st.copy(followUpPlans = st.followUpPlans.map { p ->
                if (p.id != planId) p else {
                    val target = p.checklist.find { it.id == itemId }
                    p.copy(
                        checklist = p.checklist.map { i -> if (i.id == itemId) i.copy(state = newState) else i },
                        timeline = p.timeline + DemoTimelineEvent(
                            id = "fu_evt_$now",
                            title = "Checklist Updated",
                            detail = "${target?.label ?: itemId} → ${newState.name}",
                            timestampMs = now
                        )
                    )
                }
            })
        }
        return updated.followUpPlans.find { it.id == planId }
    }

    fun updatePrivateNotes(planId: String, newNotes: String): DemoFollowUpPlan? {
        val now = clock()
        val updated = repo.mutate { st ->
            st.copy(followUpPlans = st.followUpPlans.map { p ->
                if (p.id != planId) p else {
                    p.copy(
                        privateNotes = newNotes.trim(),
                        timeline = p.timeline + DemoTimelineEvent(
                            id = "fu_note_$now",
                            title = if (newNotes.isBlank()) "Private Note Cleared" else "Private Note Saved",
                            detail = "Stored locally in Demo Sandbox only (never shared with Care Circle).",
                            timestampMs = now
                        )
                    )
                }
            })
        }
        return updated.followUpPlans.find { it.id == planId }
    }

    fun deletePrivateNotes(planId: String): DemoFollowUpPlan? = updatePrivateNotes(planId, "")

    fun updateQuestionsForNextVisit(planId: String, questions: String): DemoFollowUpPlan? {
        val updated = repo.mutate { st ->
            st.copy(followUpPlans = st.followUpPlans.map { p ->
                if (p.id != planId) p else p.copy(questionsForNextVisit = questions.trim())
            })
        }
        return updated.followUpPlans.find { it.id == planId }
    }

    fun toggleLocalReminder(planId: String, enabled: Boolean, label: String? = null): DemoFollowUpPlan? {
        val now = clock()
        val updated = repo.mutate { st ->
            st.copy(followUpPlans = st.followUpPlans.map { p ->
                if (p.id != planId) p else {
                    val nextLabel = label?.trim()?.takeIf { it.isNotEmpty() } ?: p.localReminderLabel
                    p.copy(
                        localReminderEnabled = enabled,
                        localReminderLabel = nextLabel,
                        timeline = p.timeline + DemoTimelineEvent(
                            id = "fu_rem_$now",
                            title = if (enabled) "Local Demo Reminder Enabled" else "Local Demo Reminder Disabled",
                            detail = "$nextLabel (offline local demo state only)",
                            timestampMs = now
                        )
                    )
                }
            })
        }
        return updated.followUpPlans.find { it.id == planId }
    }
}
