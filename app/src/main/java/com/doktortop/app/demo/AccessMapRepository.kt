package com.doktortop.app.demo

data class AccessMapClinicMatch(
    val clinic: DemoClinic,
    val matchedFeatures: List<AccessibilityFeature>,
    val unverifiedFeatures: List<AccessibilityFeature>,
    val unavailableFeatures: List<AccessibilityFeature>,
    val fullyMatchesSelected: Boolean,
    val matchExplanation: String
)

/**
 * Feature 4 — DoctorTop AccessMap.
 * Offline accessibility discovery across demo clinics.
 * CRITICAL RULE: NOT_VERIFIED is NEVER counted as a confirmed match.
 */
class AccessMapRepository(private val repo: DemoSandboxRepository) {

    fun searchClinics(
        requiredFeatures: Set<AccessibilityFeature> = emptySet(),
        query: String = "",
        strictMatchOnly: Boolean = false
    ): List<AccessMapClinicMatch> {
        val q = query.trim().lowercase()
        val matches = repo.read().clinics.mapNotNull { clinic ->
            if (q.isNotBlank()) {
                val hay = "${clinic.name} ${clinic.illustrativeDistrict} ${clinic.accessibilityNotes}".lowercase()
                if (!hay.contains(q)) return@mapNotNull null
            }
            evaluateClinic(clinic, requiredFeatures)
        }
        val filtered = if (strictMatchOnly && requiredFeatures.isNotEmpty()) {
            matches.filter { it.fullyMatchesSelected }
        } else matches

        return filtered.sortedWith(
            compareByDescending<AccessMapClinicMatch> { it.fullyMatchesSelected }
                .thenByDescending { it.matchedFeatures.size }
                .thenBy { it.unavailableFeatures.size }
        )
    }

    fun evaluateClinic(clinic: DemoClinic, requiredFeatures: Set<AccessibilityFeature>): AccessMapClinicMatch {
        val featuresToCheck = if (requiredFeatures.isEmpty()) AccessibilityFeature.entries else requiredFeatures.toList()
        val matched = ArrayList<AccessibilityFeature>()
        val unverified = ArrayList<AccessibilityFeature>()
        val unavailable = ArrayList<AccessibilityFeature>()

        for (f in featuresToCheck) {
            when (clinic.accessibility[f] ?: AccessibilityState.NOT_VERIFIED) {
                AccessibilityState.AVAILABLE -> matched.add(f)
                AccessibilityState.NOT_VERIFIED -> unverified.add(f)
                AccessibilityState.UNAVAILABLE -> unavailable.add(f)
            }
        }
        // NOT_VERIFIED must NEVER count as a confirmed match
        val fullMatch = requiredFeatures.isEmpty() || matched.size == requiredFeatures.size
        val explanation = when {
            requiredFeatures.isEmpty() -> "${matched.size}/${AccessibilityFeature.entries.size} accessibility features confirmed (demo); ${unverified.size} not verified."
            fullMatch -> "Confirmed match for all ${requiredFeatures.size} selected accessibility filter(s) (demo)."
            else -> buildString {
                append("${matched.size}/${requiredFeatures.size} confirmed. ")
                if (unverified.isNotEmpty()) append("Not verified (not counted): ${unverified.joinToString { labelOf(it) }}. ")
                if (unavailable.isNotEmpty()) append("Unavailable: ${unavailable.joinToString { labelOf(it) }}.")
            }.trim()
        }
        return AccessMapClinicMatch(
            clinic = clinic,
            matchedFeatures = matched,
            unverifiedFeatures = unverified,
            unavailableFeatures = unavailable,
            fullyMatchesSelected = fullMatch,
            matchExplanation = explanation
        )
    }

    fun compareClinics(clinicIds: List<String>, requiredFeatures: Set<AccessibilityFeature>): List<AccessMapClinicMatch> {
        val map = repo.read().clinics.associateBy { it.id }
        return clinicIds.mapNotNull { id -> map[id]?.let { evaluateClinic(it, requiredFeatures) } }
    }

    companion object {
        fun labelOf(f: AccessibilityFeature): String = when (f) {
            AccessibilityFeature.WHEELCHAIR_ENTRANCE -> "Wheelchair Entrance"
            AccessibilityFeature.STEP_FREE_ACCESS -> "Step-Free Access"
            AccessibilityFeature.ELEVATOR -> "Elevator"
            AccessibilityFeature.ACCESSIBLE_RESTROOM -> "Accessible Restroom"
            AccessibilityFeature.PARKING -> "Accessible Parking"
            AccessibilityFeature.QUIET_WAITING_AREA -> "Quiet Waiting Area"
            AccessibilityFeature.SIGN_LANGUAGE_SUPPORT -> "Sign-Language Support"
        }
    }
}
