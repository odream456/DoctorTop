package com.doktortop.app.demo

/**
 * Exact projection of what a Care Circle companion is allowed to see.
 * Private personal notes and clinical details are NEVER included in this model.
 */
data class CompanionSharedPreview(
    val companionId: String,
    val companionName: String,
    val active: Boolean,
    val appointmentTime: String?,
    val clinicLocation: String?,
    val visitStatus: String?,
    val arrivalInformation: String?,
    val privateNotesHiddenNotice: String = "Private patient notes are NEVER shared with Care Circle companions."
)

/**
 * Feature 3 — DoctorTop Care Circle.
 * Privacy-first trusted companion coordination inside the Demo Sandbox.
 * Supports adding fictional companions, granular permission updates, instant revocation,
 * sharing history log, and strict private-note isolation.
 */
class CareCircleRepository(
    private val repo: DemoSandboxRepository,
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    fun listCompanions(): List<DemoCompanion> = repo.read().companions

    fun listShareHistory(): List<DemoShareEvent> = repo.read().shareHistory.sortedByDescending { it.timestampMs }

    fun addCompanion(
        name: String,
        relationship: String,
        permissions: Set<CarePermission>
    ): DemoCompanion {
        val cleanName = name.trim()
        require(cleanName.isNotEmpty()) { "Companion name is required" }
        val cleanRel = relationship.trim().ifEmpty { "Family Member" }
        val now = clock()
        val id = "demo_comp_$now"
        val companion = DemoCompanion(
            id = id,
            name = cleanName,
            relationship = cleanRel,
            invited = true,
            active = true,
            permissions = permissions,
            addedAtMs = now
        )
        repo.mutate { st ->
            st.copy(
                companions = st.companions + companion,
                shareHistory = listOf(
                    DemoShareEvent(
                        id = "sh_add_$now",
                        companionId = id,
                        companionName = cleanName,
                        action = "INVITED_DEMO",
                        details = "Simulated demo invitation with ${permissions.size} permission(s): ${permissions.joinToString { it.name }}",
                        timestampMs = now
                    )
                ) + st.shareHistory
            )
        }
        return companion
    }

    fun updatePermissions(companionId: String, permissions: Set<CarePermission>): DemoCompanion? {
        val now = clock()
        val updated = repo.mutate { st ->
            val target = st.companions.find { it.id == companionId } ?: return@mutate st
            val nextComp = target.copy(permissions = permissions)
            st.copy(
                companions = st.companions.map { if (it.id == companionId) nextComp else it },
                shareHistory = listOf(
                    DemoShareEvent(
                        id = "sh_perm_$now",
                        companionId = companionId,
                        companionName = target.name,
                        action = "PERMISSIONS_UPDATED",
                        details = "Updated permissions (${permissions.size}): ${permissions.joinToString { it.name }}",
                        timestampMs = now
                    )
                ) + st.shareHistory
            )
        }
        return updated.companions.find { it.id == companionId }
    }

    fun revokeAccess(companionId: String): DemoCompanion? {
        val now = clock()
        val updated = repo.mutate { st ->
            val target = st.companions.find { it.id == companionId } ?: return@mutate st
            val nextComp = target.copy(active = false)
            st.copy(
                companions = st.companions.map { if (it.id == companionId) nextComp else it },
                shareHistory = listOf(
                    DemoShareEvent(
                        id = "sh_rev_$now",
                        companionId = companionId,
                        companionName = target.name,
                        action = "ACCESS_REVOKED",
                        details = "Access revoked immediately (demo). Companion can no longer view any shared visit fields.",
                        timestampMs = now
                    )
                ) + st.shareHistory
            )
        }
        return updated.companions.find { it.id == companionId }
    }

    fun restoreAccess(companionId: String): DemoCompanion? {
        val now = clock()
        val updated = repo.mutate { st ->
            val target = st.companions.find { it.id == companionId } ?: return@mutate st
            val nextComp = target.copy(active = true)
            st.copy(
                companions = st.companions.map { if (it.id == companionId) nextComp else it },
                shareHistory = listOf(
                    DemoShareEvent(
                        id = "sh_res_$now",
                        companionId = companionId,
                        companionName = target.name,
                        action = "ACCESS_RESTORED",
                        details = "Simulated demo access re-enabled with existing permission scope.",
                        timestampMs = now
                    )
                ) + st.shareHistory
            )
        }
        return updated.companions.find { it.id == companionId }
    }

    /**
     * Strictly projects ONLY the fields permitted by the companion's active status & permissions.
     * Private notes (appointment.patientNotes / followUp.privateNotes) are NEVER exposed.
     */
    fun projectSharedPreview(companionId: String, appointmentId: String = DemoFixtureProvider.APPT_PRIMARY_GUIDED): CompanionSharedPreview? {
        val st = repo.read()
        val comp = st.companions.find { it.id == companionId } ?: return null
        val appt = st.appointments.find { it.id == appointmentId } ?: st.appointments.firstOrNull()
        val clinic = appt?.let { a -> st.clinics.find { it.id == a.clinicId } }

        if (!comp.active) {
            return CompanionSharedPreview(
                companionId = comp.id,
                companionName = comp.name,
                active = false,
                appointmentTime = null,
                clinicLocation = null,
                visitStatus = null,
                arrivalInformation = null
            )
        }

        val perms = comp.permissions
        return CompanionSharedPreview(
            companionId = comp.id,
            companionName = comp.name,
            active = true,
            appointmentTime = if (CarePermission.VIEW_APPOINTMENT_TIME in perms && appt != null) {
                "${appt.scheduledDateLabel} ${appt.scheduledWindowLabel} (DEMO)"
            } else null,
            clinicLocation = if (CarePermission.VIEW_CLINIC_LOCATION in perms && clinic != null) {
                "${clinic.name} — ${clinic.address}"
            } else null,
            visitStatus = if (CarePermission.VIEW_VISIT_STATUS in perms && appt != null) {
                "Status: ${appt.status.name} (Recovery: ${appt.recoveryState.name})"
            } else null,
            arrivalInformation = if (CarePermission.VIEW_ARRIVAL_INFORMATION in perms && appt != null && clinic != null) {
                "Ref ${appt.confirmationRef} • Planned arrival ~${String.format("%02d:%02d", appt.arrivalHourLocal, appt.arrivalMinuteLocal)} (${clinic.arrivalInstructions})"
            } else null
        )
    }
}
