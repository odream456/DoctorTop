package com.doktortop.app.demo

/**
 * DoctorTop 5.1 — Isolated Synthetic Demo Sandbox Data Models.
 * Every entity carries an explicit DEMO_DATA source marker and never shares IDs
 * or storage tables with live production records.
 */

enum class ServiceAvailabilityState {
    AVAILABLE,
    UNAVAILABLE,
    LIMITED_HOURS,
    APPOINTMENT_REQUIRED,
    UNKNOWN
}

enum class ReadinessOutcome {
    READY,
    CHECK_BEFORE_LEAVING,
    NOT_READY
}

enum class CarePermission {
    VIEW_APPOINTMENT_TIME,
    VIEW_CLINIC_LOCATION,
    VIEW_VISIT_STATUS,
    VIEW_ARRIVAL_INFORMATION
}

enum class AccessibilityFeature {
    WHEELCHAIR_ENTRANCE,
    STEP_FREE_ACCESS,
    ELEVATOR,
    ACCESSIBLE_RESTROOM,
    PARKING,
    QUIET_WAITING_AREA,
    SIGN_LANGUAGE_SUPPORT
}

enum class AccessibilityState {
    AVAILABLE,
    UNAVAILABLE,
    NOT_VERIFIED
}

enum class FollowUpItemState {
    PENDING,
    COMPLETED,
    UNAVAILABLE,
    CANCELLED
}

enum class DisruptionScenario {
    DOCTOR_UNAVAILABLE,
    SLOT_CANCELLED,
    SERVICE_UNAVAILABLE,
    CLINIC_CLOSED
}

enum class RecoveryState {
    NONE,
    DISRUPTION_DETECTED,
    ALTERNATIVES_AVAILABLE,
    PATIENT_ACTION_REQUIRED,
    ALTERNATIVE_SELECTED,
    DEMO_RESCHEDULED,
    UNRESOLVED
}

enum class DemoClinicStatus {
    OPEN,
    CLOSED,
    TEMPORARILY_CLOSED,
    UNKNOWN
}

enum class DemoAppointmentStatus {
    CONFIRMED,
    PENDING,
    CANCELLED,
    EXPIRED,
    COMPLETED
}

data class DemoClinic(
    val id: String,
    val name: String,
    val address: String,
    val illustrativeDistrict: String,
    val schematicX: Float, // 0f..1f local offline schematic coordinate (ILLUSTRATIVE LOCATION)
    val schematicY: Float,
    val clinicStatus: DemoClinicStatus,
    val openingHour: Int,  // 24h local hour e.g. 8
    val closingHour: Int,  // 24h local hour e.g. 18
    val pulseUpdatedAtMs: Long,
    val accessibility: Map<AccessibilityFeature, AccessibilityState>,
    val accessibilityNotes: String,
    val languages: List<String>,
    val contactPhone: String,
    val requiredDocuments: List<String>,
    val arrivalInstructions: String,
    val feedbackSummary: String,
    val dataSource: String = "DEMO_DATA"
)

data class DemoDoctor(
    val id: String,
    val clinicId: String,
    val fullName: String,
    val specialty: String,
    val languages: List<String>,
    val available: Boolean,
    val statusKnown: Boolean = true,
    val statusUpdatedAtMs: Long,
    val demoWindows: List<String>,
    val dataSource: String = "DEMO_DATA"
)

data class DemoService(
    val id: String,
    val clinicId: String,
    val name: String,
    val description: String,
    val specialty: String,
    val state: ServiceAvailabilityState,
    val operatingHours: String,
    val demoPriceUzs: Long,
    val appointmentRequired: Boolean,
    val estimatedWindow: String,
    val lastUpdatedAtMs: Long,
    val note: String = "",
    val dataSource: String = "DEMO_DATA"
)

data class DemoChecklistItem(
    val id: String,
    val label: String,
    val done: Boolean
)

data class DemoTimelineEvent(
    val id: String,
    val title: String,
    val detail: String,
    val timestampMs: Long
)

data class DemoAppointment(
    val id: String,
    val confirmationRef: String,
    val clinicId: String,
    val doctorId: String,
    val serviceId: String,
    val status: DemoAppointmentStatus,
    val scheduledDateLabel: String,
    val scheduledWindowLabel: String,
    val arrivalHourLocal: Int,        // 24h illustrative arrival hour
    val arrivalMinuteLocal: Int,      // 0..59
    val illustrativeTravelMinutes: Int,
    val requiredDocsComplete: Boolean,
    val selectedAccessibilityNeeds: Set<AccessibilityFeature> = emptySet(),
    val patientNotes: String = "",
    val prepChecklist: List<DemoChecklistItem> = emptyList(),
    val recoveryState: RecoveryState = RecoveryState.NONE,
    val disruptionScenario: DisruptionScenario? = null,
    val disruptionReason: String = "",
    val originalClinicName: String = "",
    val timeline: List<DemoTimelineEvent> = emptyList(),
    val dataSource: String = "DEMO_DATA"
)

data class DemoCompanion(
    val id: String,
    val name: String,
    val relationship: String,
    val invited: Boolean,
    val active: Boolean,
    val permissions: Set<CarePermission>,
    val addedAtMs: Long,
    val dataSource: String = "DEMO_DATA"
)

data class DemoShareEvent(
    val id: String,
    val companionId: String,
    val companionName: String,
    val action: String,
    val details: String,
    val timestampMs: Long
)

data class DemoFollowUpItem(
    val id: String,
    val label: String,
    val state: FollowUpItemState
)

data class DemoFollowUpPlan(
    val id: String,
    val appointmentId: String,
    val clinicId: String,
    val clinicName: String,
    val doctorName: String,
    val suggestedFollowUpDate: String,
    val adminInstructions: String,
    val pendingDocumentStatus: String,
    val pendingLabStatus: String, // Status only — NEVER fabricated lab result values!
    val documentCollectionStatus: String,
    val checklist: List<DemoFollowUpItem>,
    val questionsForNextVisit: String,
    val privateNotes: String,
    val localReminderEnabled: Boolean,
    val localReminderLabel: String,
    val timeline: List<DemoTimelineEvent>,
    val dataSource: String = "DEMO_DATA"
)

data class DemoGuidedState(
    val started: Boolean = false,
    val currentStepIndex: Int = 0,
    val completedStepIds: Set<String> = emptySet()
)

data class DemoSandboxState(
    val baseTimestampMs: Long,
    val clinics: List<DemoClinic>,
    val doctors: List<DemoDoctor>,
    val services: List<DemoService>,
    val appointments: List<DemoAppointment>,
    val companions: List<DemoCompanion>,
    val shareHistory: List<DemoShareEvent>,
    val followUpPlans: List<DemoFollowUpPlan>,
    val guidedState: DemoGuidedState
)
