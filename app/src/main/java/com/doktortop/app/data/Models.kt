package com.doktortop.app.data

enum class Role {
    PATIENT, DOCTOR, CLINIC_ADMIN, SUPER_ADMIN;

    companion object {
        fun parse(raw: String?): Role = when (raw?.uppercase()) {
            "DOCTOR" -> DOCTOR
            "CLINIC_ADMIN", "ADMIN" -> CLINIC_ADMIN
            "SUPER_ADMIN" -> SUPER_ADMIN
            else -> PATIENT
        }
    }
}

enum class ClinicStatus {
    OPEN, CLOSED, TEMPORARILY_CLOSED, UNCONFIRMED;

    companion object {
        fun parse(raw: String?): ClinicStatus = entries.find { it.name == raw?.uppercase() } ?: UNCONFIRMED
    }
}

enum class ShiftStatus {
    OFF_DUTY, ON_SHIFT, SHIFT_ENDED;

    companion object {
        fun parse(raw: String?): ShiftStatus = entries.find { it.name == raw?.uppercase() } ?: OFF_DUTY
    }
}

enum class OnSiteStatus {
    UNCONFIRMED, ON_SITE_UNCONFIRMED, ON_SITE_VERIFIED;

    companion object {
        fun parse(raw: String?): OnSiteStatus = entries.find { it.name == raw?.uppercase() } ?: UNCONFIRMED
    }
}

enum class WalkInStatus {
    NOT_ACCEPTING, ACCEPTING_WALK_INS, BUSY, ON_BREAK;

    companion object {
        fun parse(raw: String?): WalkInStatus = entries.find { it.name == raw?.uppercase() } ?: NOT_ACCEPTING
    }
}

enum class Freshness {
    FRESH, STALE, UNKNOWN, OFFLINE;

    companion object {
        fun parse(raw: String?): Freshness = entries.find { it.name == raw?.uppercase() } ?: OFFLINE
    }
}

enum class VisitStatus {
    PENDING, ACCEPTED, ALTERNATIVE_TIME, UNAVAILABLE, EXPIRED, CANCELLED, ARRIVED, COMPLETED;

    companion object {
        fun parse(raw: String?): VisitStatus = entries.find { it.name == raw?.uppercase() } ?: PENDING
    }
}

data class CountryInfo(
    val code: String,
    val names: Map<String, String>,
    val callingCode: String,
    val defaultCurrency: String,
    val defaultTimezone: String,
    val defaultLanguage: String,
    val adminDivisionLabel: String?,
    val hasDistricts: Boolean
) {
    fun localizedName(lang: String): String =
        names[lang] ?: names["en"] ?: names.values.firstOrNull() ?: code
}

data class GeoLocation(
    val id: String,
    val countryCode: String,
    val regionName: String?,
    val cityName: String,
    val districtName: String?,
    val latitude: Double,
    val longitude: Double,
    val timezone: String,
    val isDefaultDemo: Boolean = false
) {
    fun displayLabel(): String = listOfNotNull(
        districtName?.takeIf { it.isNotBlank() },
        cityName.takeIf { it.isNotBlank() },
        regionName?.takeIf { it.isNotBlank() && !it.equals(cityName, ignoreCase = true) },
        countryCode
    ).joinToString(", ")
}

data class EmergencyContact(
    val id: String,
    val countryCode: String,
    val regionName: String?,
    val category: String,
    val phoneNumber: String,
    val instructions: Map<String, String>,
    val sourceName: String,
    val verifiedAt: String,
    val verificationStatus: String
) {
    fun localizedInstructions(lang: String): String =
        instructions[lang] ?: instructions["en"] ?: instructions.values.firstOrNull() ?: ""
}

data class GeoCatalog(
    val demoMode: Boolean,
    val defaultDemoLocationId: String?,
    val countries: List<CountryInfo>,
    val locations: List<GeoLocation>,
    val emergencyContacts: List<EmergencyContact>
)

data class SessionUser(
    val id: String,
    val role: Role,
    val fullName: String,
    val username: String,
    val email: String? = null,
    val phone: String = "",
    val phoneVerified: Boolean = false,
    val countryCode: String? = null,
    val preferredLanguage: String = "uz",
    val clinicId: String? = null,
    val accountStatus: String = "ACTIVE",
    val dataSource: String = "USER_PROVIDED"
) {
    val initials: String
        get() = fullName.split(" ")
            .filter { it.isNotBlank() && !it.startsWith("Dr.") && !it.startsWith("(") }
            .take(2)
            .joinToString("") { it.first().uppercase() }
            .ifEmpty { fullName.take(2).uppercase() }
}

data class QrVerification(
    val active: Boolean,
    val code: String?,
    val qrPayload: String?,
    val expiresAt: Long?,
    val remainingSeconds: Int
)

data class ConsultationFee(
    val minorUnits: Long,
    val decimalString: String,
    val currencyCode: String,
    val exponent: Int,
    val verified: Boolean
)

data class DoctorCredential(
    val id: String,
    val issuingCountryCode: String,
    val licensingAuthority: String,
    val credentialReference: String,
    val verificationMethod: String,
    val verificationStatus: String,
    val verifiedAt: Long?,
    val expiresAt: Long?
)

data class ClinicPulse(
    val clinicStatus: String,
    val doctorStatus: String,
    val walkInStatus: String,
    val availableDoctorsCount: Int = 0,
    val acceptingWalkInsCount: Int = 0,
    val totalDoctorsCount: Int = 0,
    val waitEstimateMinutes: Int? = null,
    val nextAvailableWindowStart: Long? = null,
    val nextAvailableWindowEnd: Long? = null,
    val freshness: Freshness = Freshness.UNKNOWN,
    val freshWindowMinutes: Int = 15,
    val lastUpdatedAt: Long? = null,
    val minutesSinceUpdate: Int? = null,
    val source: String = "UNCONFIRMED",
    val verifiedClinic: Boolean = false
)

data class ClinicOperationalUpdate(
    val id: String,
    val entityType: String,
    val doctorId: String?,
    val updateSource: String,
    val summary: String,
    val timestamp: Long
)

data class Clinic(
    val id: String,
    val name: String,
    val countryCode: String,
    val regionName: String?,
    val city: String,
    val district: String?,
    val address: String,
    val latitude: Double,
    val longitude: Double,
    val timezone: String,
    val currencyCode: String,
    val contactPhone: String,
    val verifiedStatus: String,
    val clinicStatus: ClinicStatus,
    val openingHours: Map<String, String>,
    val localClockLabel: String?,
    val accessibility: List<String>,
    val queueWaitAvailable: Boolean,
    val queueWaitMinutes: Int?,
    val dataSource: String,
    val totalDoctors: Int = 0,
    val verifiedOnSiteCount: Int = 0,
    val acceptingWalkInsCount: Int = 0,
    val distanceKm: Double? = null,
    val qrVerification: QrVerification? = null,
    val description: String = "",
    val specialties: List<String> = emptyList(),
    val clinicPulse: ClinicPulse? = null,
    val isSaved: Boolean = false
) {
    fun locationSummary(): String = listOfNotNull(
        district?.takeIf { it.isNotBlank() },
        city.takeIf { it.isNotBlank() },
        regionName?.takeIf { it.isNotBlank() && !it.equals(city, ignoreCase = true) },
        countryCode
    ).joinToString(", ")

    fun effectivePulse(): ClinicPulse = clinicPulse ?: ClinicPulse(
        clinicStatus = when (clinicStatus) {
            ClinicStatus.OPEN -> "OPEN"
            ClinicStatus.CLOSED, ClinicStatus.TEMPORARILY_CLOSED -> "CLOSED"
            ClinicStatus.UNCONFIRMED -> "UNKNOWN"
        },
        doctorStatus = if (clinicStatus == ClinicStatus.OPEN && verifiedOnSiteCount > 0) "AVAILABLE" else if (totalDoctors > 0) "UNAVAILABLE" else "UNKNOWN",
        walkInStatus = if (clinicStatus == ClinicStatus.OPEN && acceptingWalkInsCount > 0) "ACCEPTING" else if (totalDoctors > 0) "NOT_ACCEPTING" else "UNKNOWN",
        availableDoctorsCount = verifiedOnSiteCount,
        acceptingWalkInsCount = acceptingWalkInsCount,
        totalDoctorsCount = totalDoctors,
        waitEstimateMinutes = if (queueWaitAvailable) queueWaitMinutes else null,
        freshness = Freshness.UNKNOWN,
        verifiedClinic = verifiedStatus == "VERIFIED"
    )
}

data class ClinicDetailData(
    val clinic: Clinic,
    val doctors: List<DoctorProfile>,
    val operationalUpdates: List<ClinicOperationalUpdate> = emptyList()
)

data class AppNotification(
    val id: String,
    val type: String,
    val title: String,
    val body: String,
    val entityType: String?,
    val entityId: String?,
    val read: Boolean,
    val readAt: Long?,
    val createdAt: Long
)

data class NotificationsResponse(
    val unreadCount: Int,
    val notifications: List<AppNotification>
)

data class PassVerificationResult(
    val verificationStatus: String,
    val valid: Boolean,
    val message: String,
    val visit: VisitRequest?
)

data class ClinicFilter(
    var query: String = "",
    var countryCode: String = "",
    var specialty: String = "",
    var openNow: Boolean = false,
    var availableDoctors: Boolean = false,
    var acceptingWalkIns: Boolean = false,
    var verifiedOnly: Boolean = false,
    var maxDistanceKm: Double? = null
)

data class AppointmentSlot(
    val id: String,
    val doctorId: String,
    val clinicId: String,
    val startTime: Long,
    val endTime: Long,
    val capacity: Int,
    val bookedCount: Int,
    val remainingCapacity: Int,
    val status: String
)

data class QueueTicket(
    val id: String,
    val clinicId: String,
    val clinicName: String,
    val doctorId: String?,
    val doctorName: String,
    val visitRequestId: String,
    val confirmationRef: String,
    val ticketNumber: String,
    val queueDate: String,
    val status: String,
    val positionOrder: Int,
    val peopleAhead: Int = 0,
    val approximatePosition: Int = 1,
    val currentCalledTicket: String? = null,
    val estimatedWaitMinutes: Int? = null,
    val queuePaused: Boolean = false,
    val patientName: String = "",
    val updatedAt: Long = 0L
)

data class ClinicQueueData(
    val clinicId: String,
    val clinicName: String,
    val queueDate: String,
    val queuePaused: Boolean,
    val avgObservedWaitMinutes: Int?,
    val waitingCount: Int,
    val calledCount: Int,
    val inServiceCount: Int,
    val completedCount: Int,
    val entries: List<QueueTicket>
)

data class PrepChecklistItem(
    val id: String,
    val label: String,
    var done: Boolean
)

data class TimelineEvent(
    val id: String,
    val eventType: String,
    val timestamp: Long
)

data class VisitPreparation(
    val visitRequestId: String,
    val requiredDocuments: List<String>,
    val checklist: List<PrepChecklistItem>,
    val questionsText: String,
    val personalNotes: String,
    val shareQuestionsWithClinic: Boolean,
    val updatedAt: Long?,
    val timeline: List<TimelineEvent>
)

data class NavigatorRecommendation(
    val clinic: Clinic,
    val matchingDoctorsCount: Int,
    val openSlotsCount: Int,
    val matchScore: Int,
    val matchReasons: List<String>
)

data class ClinicComparisonItem(
    val clinic: Clinic,
    val specialties: List<String>,
    val doctorsCount: Int,
    val verifiedOnSiteDoctorsCount: Int,
    val languages: List<String>,
    val openSlotsCount: Int,
    val verifiedFeeRangeLabel: String?,
    val accessibility: List<String>,
    val contactPhone: String?,
    val feedbackAverage: Double?,
    val feedbackCount: Int
)

data class Availability(
    val clinicStatus: ClinicStatus,
    val clinicOpen: Boolean,
    val shiftStatus: ShiftStatus,
    val onSiteStatus: OnSiteStatus,
    val walkInStatus: WalkInStatus,
    val walkInCapacityRemaining: Int?,
    val freshness: Freshness,
    val doctorVerifiedOnSite: Boolean,
    val acceptingWalkInsNow: Boolean,
    val needsRefresh: Boolean,
    val lastUpdatedAt: Long,
    val minutesSinceUpdate: Int?,
    val verificationMethod: String,
    val verifiedBy: String?,
    val verificationExpiry: Long,
    val expiresAt: Long
)

data class ReviewItem(
    val id: String,
    val authorName: String,
    val stars: Int,
    val comment: String,
    val createdAt: Long,
    val verifiedVisit: Boolean = true
)

data class DoctorProfile(
    val id: String,
    val clinicId: String,
    val fullName: String,
    val specialty: String,
    val qualificationStatus: String,
    val qualifications: Map<String, String>,
    val experienceYears: Int?,
    val languages: List<String>,
    val services: List<String>,
    val profileImage: String?,
    val consultationFee: ConsultationFee?,
    val feeVerified: Boolean,
    val workingSchedule: Map<String, String>,
    val accountStatus: String,
    val dataSource: String,
    val distanceKm: Double?,
    val clinic: Clinic,
    val availability: Availability,
    val queueWaitAvailable: Boolean,
    val queueWaitMinutes: Int?,
    val reviewAverage: Double?,
    val reviewCount: Int,
    val credentials: List<DoctorCredential> = emptyList(),
    val reviews: List<ReviewItem> = emptyList()
) {
    val initials: String
        get() = fullName.replace("Dr. ", "").split(" ")
            .filter { it.isNotBlank() && !it.startsWith("(") }
            .take(2)
            .joinToString("") { it.first().uppercase() }
            .ifEmpty { "DR" }

    fun localizedQualifications(lang: String): String =
        qualifications[lang]?.takeIf { it.isNotBlank() }
            ?: qualifications["en"]?.takeIf { it.isNotBlank() }
            ?: qualifications.values.firstOrNull { it.isNotBlank() }
            ?: ""
}

data class VisitRequest(
    val id: String,
    val confirmationRef: String,
    val patientId: String,
    val patientName: String,
    val doctorId: String,
    val doctorName: String,
    val doctorSpecialty: String,
    val clinicId: String,
    val clinicName: String,
    val clinicAddress: String,
    val clinicPhone: String,
    val clinicLatitude: Double,
    val clinicLongitude: Double,
    val clinicTimezone: String,
    val clinicCountryCode: String,
    val requestedArrivalStart: Long,
    val requestedArrivalEnd: Long,
    val status: VisitStatus,
    val responseMessage: String,
    val acceptedArrivalStart: Long?,
    val acceptedArrivalEnd: Long?,
    val respondedAt: Long?,
    val expiresAt: Long,
    val createdAt: Long,
    val updatedAt: Long,
    val queueWaitAvailable: Boolean,
    val queueWaitMinutes: Int?,
    val visitPassQrPayload: String?,
    val patientNote: String = "",
    val lifecycleStatus: String = ""
)

data class VerificationEventItem(
    val id: String,
    val doctorName: String,
    val verificationType: String,
    val result: String,
    val notes: String,
    val timestamp: Long
)

data class DoctorDashboardData(
    val demoMode: Boolean,
    val doctor: DoctorProfile,
    val pendingRequests: List<VisitRequest>,
    val activeVisits: List<VisitRequest>,
    val recentRequests: List<VisitRequest>,
    val statusHistory: List<VerificationEventItem>
)

data class AdminKpis(
    val totalDoctors: Int,
    val verifiedOnSite: Int,
    val acceptingWalkIns: Int,
    val onBreak: Int,
    val needsRefresh: Int,
    val pendingRequests: Int,
    val acceptedRequests: Int,
    val cancelledRequests: Int,
    val todayActivityCount: Int
)

data class AnalyticsSummary(
    val totalRequests: Int,
    val confirmedCount: Int,
    val alternativeOfferedCount: Int,
    val declinedCount: Int,
    val expiredCount: Int,
    val cancelledCount: Int,
    val confirmedArrivals: Int,
    val avgResponseSeconds: Int?,
    val openWalkInCapacity: Int,
    val countriesCount: Int = 1,
    val demoRequests: Int = 0,
    val realRequests: Int = 0
)

data class AdminDashboardData(
    val demoMode: Boolean,
    val clinics: List<Clinic>,
    val kpis: AdminKpis,
    val doctors: List<DoctorProfile>,
    val visitRequests: List<VisitRequest>,
    val verificationEvents: List<VerificationEventItem>,
    val analytics: AnalyticsSummary
)

data class DoctorFilter(
    var query: String = "",
    var countryCode: String = "",
    var region: String = "",
    var city: String = "",
    var district: String = "",
    var specialty: String = "",
    var clinicId: String = "",
    var language: String = "",
    var accessibility: String = "",
    var maxDistanceKm: Double? = null,
    var maxFeeMinor: Long? = null,
    var currencyCode: String = "",
    var availableNow: Boolean = false,
    var acceptingWalkIns: Boolean = false
)

object SearchState {
    var filter = DoctorFilter()
    fun reset(defaultCountryCode: String = "") {
        filter = DoctorFilter(countryCode = defaultCountryCode)
    }
}
