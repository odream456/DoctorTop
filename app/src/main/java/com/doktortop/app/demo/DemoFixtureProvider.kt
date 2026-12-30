package com.doktortop.app.demo

/**
 * Deterministic fictional healthcare fixtures for the DoctorTop Demo Sandbox.
 * - 5 fictional clinics (Alpha, Beta, Gamma, Delta, Epsilon)
 * - 12 fictional doctors
 * - 14 synthetic clinic services
 * - 4 interconnected synthetic appointments (including disruption & completed follow-up cases)
 * - 3 fictional Care Circle companions & sharing history
 * - 2 administrative Follow-up Plans (zero fabricated lab values or medical advice)
 * All coordinates are illustrative local schematic positions (0..1) — NEVER real facilities.
 */
object DemoFixtureProvider {

    const val CLINIC_ALPHA = "demo-clinic-alpha"
    const val CLINIC_BETA = "demo-clinic-beta"
    const val CLINIC_GAMMA = "demo-clinic-gamma"
    const val CLINIC_DELTA = "demo-clinic-delta"
    const val CLINIC_EPSILON = "demo-clinic-epsilon"

    const val APPT_PRIMARY_GUIDED = "demo-appt-1"
    const val APPT_READY_SAMPLE = "demo-appt-2"
    const val APPT_COMPLETED_FOLLOWUP = "demo-appt-3"
    const val APPT_STALE_CHECK = "demo-appt-4"

    const val SVC_XRAY_ALPHA = "demo-svc-xray-alpha"
    const val SVC_XRAY_BETA = "demo-svc-xray-beta"
    const val SVC_XRAY_DELTA = "demo-svc-xray-delta"

    fun createInitialState(baseNowMs: Long = 1_767_090_000_000L): DemoSandboxState {
        val freshTs = baseNowMs - 5 * 60_000L      // 5 min ago (FRESH)
        val staleTs = baseNowMs - 45 * 60_000L     // 45 min ago (STALE)

        val clinics = listOf(
            DemoClinic(
                id = CLINIC_ALPHA,
                name = "Demo Medical Center Alpha",
                address = "101 Demo Central Blvd (Illustrative Location)",
                illustrativeDistrict = "Sector A · Illustrative",
                schematicX = 0.24f,
                schematicY = 0.30f,
                clinicStatus = DemoClinicStatus.OPEN,
                openingHour = 8,
                closingHour = 18,
                pulseUpdatedAtMs = freshTs,
                accessibility = mapOf(
                    AccessibilityFeature.WHEELCHAIR_ENTRANCE to AccessibilityState.AVAILABLE,
                    AccessibilityFeature.STEP_FREE_ACCESS to AccessibilityState.AVAILABLE,
                    AccessibilityFeature.ELEVATOR to AccessibilityState.AVAILABLE,
                    AccessibilityFeature.ACCESSIBLE_RESTROOM to AccessibilityState.AVAILABLE,
                    AccessibilityFeature.PARKING to AccessibilityState.AVAILABLE,
                    AccessibilityFeature.QUIET_WAITING_AREA to AccessibilityState.NOT_VERIFIED,
                    AccessibilityFeature.SIGN_LANGUAGE_SUPPORT to AccessibilityState.UNAVAILABLE
                ),
                accessibilityNotes = "Demo note: South entrance has step-free ramp; quiet waiting area not yet verified.",
                languages = listOf("uz", "ru", "en"),
                contactPhone = "+000-00-000-0101 (Demo)",
                requiredDocuments = listOf("Photo ID (Demo)", "Prior imaging referral note (Demo)"),
                arrivalInstructions = "Demo instruction: Arrive 15 minutes early at Reception Desk A.",
                feedbackSummary = "Demo illustrative feedback only (not live reviews)"
            ),
            DemoClinic(
                id = CLINIC_BETA,
                name = "Demo Health Point Beta",
                address = "205 Demo Park Ave (Illustrative Location)",
                illustrativeDistrict = "Sector B · Illustrative",
                schematicX = 0.72f,
                schematicY = 0.26f,
                clinicStatus = DemoClinicStatus.OPEN,
                openingHour = 8,
                closingHour = 19,
                pulseUpdatedAtMs = freshTs,
                accessibility = mapOf(
                    AccessibilityFeature.WHEELCHAIR_ENTRANCE to AccessibilityState.AVAILABLE,
                    AccessibilityFeature.STEP_FREE_ACCESS to AccessibilityState.AVAILABLE,
                    AccessibilityFeature.ELEVATOR to AccessibilityState.AVAILABLE,
                    AccessibilityFeature.ACCESSIBLE_RESTROOM to AccessibilityState.AVAILABLE,
                    AccessibilityFeature.PARKING to AccessibilityState.AVAILABLE,
                    AccessibilityFeature.QUIET_WAITING_AREA to AccessibilityState.AVAILABLE,
                    AccessibilityFeature.SIGN_LANGUAGE_SUPPORT to AccessibilityState.AVAILABLE
                ),
                accessibilityNotes = "Demo note: Full step-free access, wide elevator, quiet waiting room, and sign-language desk available.",
                languages = listOf("uz", "ru", "en"),
                contactPhone = "+000-00-000-0205 (Demo)",
                requiredDocuments = listOf("Photo ID (Demo)"),
                arrivalInstructions = "Demo instruction: Present Digital Visit Pass at Ground Floor Check-In.",
                feedbackSummary = "Demo illustrative feedback only (not live reviews)"
            ),
            DemoClinic(
                id = CLINIC_GAMMA,
                name = "Demo Family Clinic Gamma",
                address = "44 Demo Garden St (Illustrative Location)",
                illustrativeDistrict = "Sector C · Illustrative",
                schematicX = 0.48f,
                schematicY = 0.56f,
                clinicStatus = DemoClinicStatus.OPEN,
                openingHour = 8,
                closingHour = 17,
                pulseUpdatedAtMs = freshTs,
                accessibility = mapOf(
                    AccessibilityFeature.WHEELCHAIR_ENTRANCE to AccessibilityState.AVAILABLE,
                    AccessibilityFeature.STEP_FREE_ACCESS to AccessibilityState.AVAILABLE,
                    AccessibilityFeature.ELEVATOR to AccessibilityState.NOT_VERIFIED,
                    AccessibilityFeature.ACCESSIBLE_RESTROOM to AccessibilityState.AVAILABLE,
                    AccessibilityFeature.PARKING to AccessibilityState.AVAILABLE,
                    AccessibilityFeature.QUIET_WAITING_AREA to AccessibilityState.AVAILABLE,
                    AccessibilityFeature.SIGN_LANGUAGE_SUPPORT to AccessibilityState.UNAVAILABLE
                ),
                accessibilityNotes = "Demo note: Ground-floor pediatric & family rooms; upper floor elevator not verified.",
                languages = listOf("uz", "ru"),
                contactPhone = "+000-00-000-0044 (Demo)",
                requiredDocuments = listOf("Photo ID (Demo)", "Vaccination booklet if applicable (Demo)"),
                arrivalInstructions = "Demo instruction: Check in at Family Desk 2.",
                feedbackSummary = "Demo illustrative feedback only (not live reviews)"
            ),
            DemoClinic(
                id = CLINIC_DELTA,
                name = "Demo Diagnostics Center Delta",
                address = "88 Demo Science Way (Illustrative Location)",
                illustrativeDistrict = "Sector D · Illustrative",
                schematicX = 0.22f,
                schematicY = 0.78f,
                clinicStatus = DemoClinicStatus.OPEN,
                openingHour = 7,
                closingHour = 18,
                pulseUpdatedAtMs = staleTs,
                accessibility = mapOf(
                    AccessibilityFeature.WHEELCHAIR_ENTRANCE to AccessibilityState.AVAILABLE,
                    AccessibilityFeature.STEP_FREE_ACCESS to AccessibilityState.AVAILABLE,
                    AccessibilityFeature.ELEVATOR to AccessibilityState.AVAILABLE,
                    AccessibilityFeature.ACCESSIBLE_RESTROOM to AccessibilityState.AVAILABLE,
                    AccessibilityFeature.PARKING to AccessibilityState.AVAILABLE,
                    AccessibilityFeature.QUIET_WAITING_AREA to AccessibilityState.UNAVAILABLE,
                    AccessibilityFeature.SIGN_LANGUAGE_SUPPORT to AccessibilityState.NOT_VERIFIED
                ),
                accessibilityNotes = "Demo note: Lab & imaging on ground floor; sign-language support not verified.",
                languages = listOf("uz", "ru", "en"),
                contactPhone = "+000-00-000-0088 (Demo)",
                requiredDocuments = listOf("Photo ID (Demo)", "Diagnostic order form (Demo)"),
                arrivalInstructions = "Demo instruction: Scan pass at Diagnostics Kiosk.",
                feedbackSummary = "Demo illustrative feedback only (not live reviews)"
            ),
            DemoClinic(
                id = CLINIC_EPSILON,
                name = "Demo Care Center Epsilon",
                address = "19 Demo Riverside Rd (Illustrative Location)",
                illustrativeDistrict = "Sector E · Illustrative",
                schematicX = 0.78f,
                schematicY = 0.76f,
                clinicStatus = DemoClinicStatus.TEMPORARILY_CLOSED,
                openingHour = 9,
                closingHour = 17,
                pulseUpdatedAtMs = freshTs,
                accessibility = mapOf(
                    AccessibilityFeature.WHEELCHAIR_ENTRANCE to AccessibilityState.UNAVAILABLE,
                    AccessibilityFeature.STEP_FREE_ACCESS to AccessibilityState.UNAVAILABLE,
                    AccessibilityFeature.ELEVATOR to AccessibilityState.UNAVAILABLE,
                    AccessibilityFeature.ACCESSIBLE_RESTROOM to AccessibilityState.UNAVAILABLE,
                    AccessibilityFeature.PARKING to AccessibilityState.AVAILABLE,
                    AccessibilityFeature.QUIET_WAITING_AREA to AccessibilityState.NOT_VERIFIED,
                    AccessibilityFeature.SIGN_LANGUAGE_SUPPORT to AccessibilityState.NOT_VERIFIED
                ),
                accessibilityNotes = "Demo note: Steps at main entry; currently closed for simulated maintenance.",
                languages = listOf("uz"),
                contactPhone = "+000-00-000-0019 (Demo)",
                requiredDocuments = listOf("Photo ID (Demo)"),
                arrivalInstructions = "Demo instruction: Temporarily closed in demo scenario.",
                feedbackSummary = "Demo illustrative feedback only (not live reviews)"
            )
        )

        val doctors = listOf(
            DemoDoctor("demo-doc-1", CLINIC_ALPHA, "Dr. Timur Karimov (Demo)", "radiologist", listOf("uz", "ru", "en"), true, true, freshTs, listOf("10:00-10:30", "11:00-11:30")),
            DemoDoctor("demo-doc-2", CLINIC_ALPHA, "Dr. Malika Saidova (Demo)", "cardiologist", listOf("uz", "ru"), true, true, freshTs, listOf("10:30-11:00", "14:00-14:30")),
            DemoDoctor("demo-doc-3", CLINIC_ALPHA, "Dr. Jamshid Rakhimov (Demo)", "therapist", listOf("uz", "en"), true, true, freshTs, listOf("09:30-10:00", "15:00-15:30")),
            DemoDoctor("demo-doc-4", CLINIC_BETA, "Dr. Nodira Usmanova (Demo)", "radiologist", listOf("uz", "ru", "en"), true, true, freshTs, listOf("10:30-11:00", "12:00-12:30", "15:00-15:30")),
            DemoDoctor("demo-doc-5", CLINIC_BETA, "Dr. Sardorbek Alimov (Demo)", "cardiologist", listOf("uz", "ru", "en"), true, true, freshTs, listOf("11:00-11:30", "13:30-14:00")),
            DemoDoctor("demo-doc-6", CLINIC_BETA, "Dr. Elena Petrova (Demo)", "therapist", listOf("ru", "en"), true, true, freshTs, listOf("10:00-10:30", "16:00-16:30")),
            DemoDoctor("demo-doc-7", CLINIC_GAMMA, "Dr. Dilnoza Tursunova (Demo)", "pediatrician", listOf("uz", "ru"), true, true, freshTs, listOf("09:00-09:30", "11:30-12:00")),
            DemoDoctor("demo-doc-8", CLINIC_GAMMA, "Dr. Azizbek Yuldashev (Demo)", "dermatologist", listOf("uz", "ru"), true, true, freshTs, listOf("13:00-13:30", "15:30-16:00")),
            DemoDoctor("demo-doc-9", CLINIC_DELTA, "Dr. Farrukh Nazarov (Demo)", "radiologist", listOf("uz", "ru", "en"), true, true, freshTs, listOf("10:45-11:15", "14:00-14:30")),
            DemoDoctor("demo-doc-10", CLINIC_DELTA, "Dr. Guzal Mirzayeva (Demo)", "diagnostics", listOf("uz", "ru"), true, true, staleTs, listOf("09:00-09:30", "11:00-11:30")),
            DemoDoctor("demo-doc-11", CLINIC_EPSILON, "Dr. Otabek Shukurov (Demo)", "orthopedist", listOf("uz"), false, true, freshTs, emptyList()),
            DemoDoctor("demo-doc-12", CLINIC_EPSILON, "Dr. Shahnoza Kadirova (Demo)", "dentist", listOf("uz", "ru"), false, true, freshTs, emptyList())
        )

        val services = listOf(
            DemoService(SVC_XRAY_ALPHA, CLINIC_ALPHA, "X-ray", "Digital chest & skeletal X-ray room (Demo).", "radiologist", ServiceAvailabilityState.UNAVAILABLE, "08:00-17:00", 120_000, true, "Temporarily offline for demo calibration", freshTs, "Demo disruption: calibration in progress."),
            DemoService("demo-svc-ecg-alpha", CLINIC_ALPHA, "ECG", "12-lead resting ECG recording (Demo).", "cardiologist", ServiceAvailabilityState.AVAILABLE, "08:00-18:00", 85_000, false, "Next 20 min", freshTs),
            DemoService("demo-svc-gen-alpha", CLINIC_ALPHA, "General Consultation", "Primary outpatient general consultation (Demo).", "therapist", ServiceAvailabilityState.AVAILABLE, "08:00-18:00", 110_000, false, "Next 30 min", freshTs),
            DemoService(SVC_XRAY_BETA, CLINIC_BETA, "X-ray", "Digital X-ray imaging suite with step-free access (Demo).", "radiologist", ServiceAvailabilityState.AVAILABLE, "08:00-19:00", 125_000, true, "10:30-11:00", freshTs),
            DemoService("demo-svc-cardio-beta", CLINIC_BETA, "Cardiology Consultation", "Specialist outpatient cardiology visit (Demo).", "cardiologist", ServiceAvailabilityState.AVAILABLE, "08:30-18:30", 160_000, true, "11:00-11:30", freshTs),
            DemoService("demo-svc-lab-beta", CLINIC_BETA, "Blood Laboratory", "Routine venous & capillary sample lab (Demo).", "diagnostics", ServiceAvailabilityState.LIMITED_HOURS, "08:00-13:00", 95_000, false, "Morning window 08:00-13:00", freshTs),
            DemoService("demo-svc-peds-gamma", CLINIC_GAMMA, "Pediatrics", "Child outpatient check-up & growth tracking (Demo).", "pediatrician", ServiceAvailabilityState.AVAILABLE, "08:00-17:00", 100_000, false, "Next 25 min", freshTs),
            DemoService("demo-svc-derm-gamma", CLINIC_GAMMA, "Dermatology Consultation", "Outpatient skin consultation (Demo).", "dermatologist", ServiceAvailabilityState.APPOINTMENT_REQUIRED, "09:00-16:00", 140_000, true, "13:00-13:30", freshTs),
            DemoService("demo-svc-pharm-gamma", CLINIC_GAMMA, "Pharmacy Service", "On-site pharmacy pickup counter (Demo).", "therapist", ServiceAvailabilityState.AVAILABLE, "08:00-17:00", 0, false, "Walk-in counter", freshTs),
            DemoService(SVC_XRAY_DELTA, CLINIC_DELTA, "X-ray", "High-throughput X-ray diagnostic bay (Demo).", "radiologist", ServiceAvailabilityState.AVAILABLE, "07:00-18:00", 115_000, true, "10:45-11:15", freshTs),
            DemoService("demo-svc-us-delta", CLINIC_DELTA, "Ultrasound", "General abdominal & vascular ultrasound (Demo).", "diagnostics", ServiceAvailabilityState.AVAILABLE, "07:30-17:30", 150_000, true, "11:00-11:30", freshTs),
            DemoService("demo-svc-sample-delta", CLINIC_DELTA, "Sample Collection", "Rapid diagnostic specimen drop-off (Demo).", "diagnostics", ServiceAvailabilityState.LIMITED_HOURS, "07:00-12:00", 45_000, false, "07:00-12:00", freshTs),
            DemoService("demo-svc-physio-eps", CLINIC_EPSILON, "Physiotherapy", "Outpatient rehabilitation therapy room (Demo).", "orthopedist", ServiceAvailabilityState.UNAVAILABLE, "09:00-17:00", 130_000, true, "Clinic temporarily closed", freshTs),
            DemoService("demo-svc-dental-eps", CLINIC_EPSILON, "Dental Consultation", "Routine dental examination chair (Demo).", "dentist", ServiceAvailabilityState.UNKNOWN, "09:00-17:00", 145_000, true, "Status unconfirmed", staleTs)
        )

        val appointments = listOf(
            DemoAppointment(
                id = APPT_PRIMARY_GUIDED,
                confirmationRef = "DEMO-XR101",
                clinicId = CLINIC_ALPHA,
                doctorId = "demo-doc-1",
                serviceId = SVC_XRAY_ALPHA,
                status = DemoAppointmentStatus.CONFIRMED,
                scheduledDateLabel = "Today (Demo)",
                scheduledWindowLabel = "10:00 – 10:30",
                arrivalHourLocal = 10,
                arrivalMinuteLocal = 0,
                illustrativeTravelMinutes = 15,
                requiredDocsComplete = true,
                selectedAccessibilityNeeds = setOf(AccessibilityFeature.WHEELCHAIR_ENTRANCE),
                patientNotes = "Bring prior shoulder X-ray CD (private demo note).",
                prepChecklist = listOf(
                    DemoChecklistItem("chk-1", "Photo ID ready (Demo)", true),
                    DemoChecklistItem("chk-2", "Remove metal jewelry before imaging (Demo)", false)
                ),
                recoveryState = RecoveryState.DISRUPTION_DETECTED,
                disruptionScenario = DisruptionScenario.SERVICE_UNAVAILABLE,
                disruptionReason = "X-ray service at Demo Medical Center Alpha is temporarily unavailable.",
                originalClinicName = "Demo Medical Center Alpha",
                timeline = listOf(
                    DemoTimelineEvent("ev-1", "Demo Appointment Confirmed", "DEMO-XR101 booked at Demo Medical Center Alpha.", baseNowMs - 60 * 60_000L),
                    DemoTimelineEvent("ev-2", "Service Disruption Detected", "X-ray marked UNAVAILABLE at Demo Medical Center Alpha.", freshTs)
                )
            ),
            DemoAppointment(
                id = APPT_READY_SAMPLE,
                confirmationRef = "DEMO-CD202",
                clinicId = CLINIC_BETA,
                doctorId = "demo-doc-5",
                serviceId = "demo-svc-cardio-beta",
                status = DemoAppointmentStatus.CONFIRMED,
                scheduledDateLabel = "Today (Demo)",
                scheduledWindowLabel = "11:00 – 11:30",
                arrivalHourLocal = 11,
                arrivalMinuteLocal = 0,
                illustrativeTravelMinutes = 12,
                requiredDocsComplete = true,
                selectedAccessibilityNeeds = setOf(AccessibilityFeature.WHEELCHAIR_ENTRANCE, AccessibilityFeature.ELEVATOR),
                patientNotes = "Ask about follow-up ECG window (private demo note).",
                prepChecklist = listOf(
                    DemoChecklistItem("chk-b1", "Photo ID ready (Demo)", true)
                ),
                timeline = listOf(
                    DemoTimelineEvent("ev-b1", "Demo Appointment Confirmed", "DEMO-CD202 confirmed at Demo Health Point Beta.", baseNowMs - 30 * 60_000L)
                )
            ),
            DemoAppointment(
                id = APPT_COMPLETED_FOLLOWUP,
                confirmationRef = "DEMO-PD303",
                clinicId = CLINIC_GAMMA,
                doctorId = "demo-doc-7",
                serviceId = "demo-svc-peds-gamma",
                status = DemoAppointmentStatus.COMPLETED,
                scheduledDateLabel = "Yesterday (Demo)",
                scheduledWindowLabel = "09:00 – 09:30",
                arrivalHourLocal = 9,
                arrivalMinuteLocal = 0,
                illustrativeTravelMinutes = 10,
                requiredDocsComplete = true,
                patientNotes = "Completed family visit (private demo note).",
                timeline = listOf(
                    DemoTimelineEvent("ev-g1", "Demo Visit Confirmed", "DEMO-PD303 confirmed at Demo Family Clinic Gamma.", baseNowMs - 26 * 3600_000L),
                    DemoTimelineEvent("ev-g2", "Demo Visit Completed", "Visit completed; Follow-up Loop unlocked.", baseNowMs - 24 * 3600_000L)
                )
            ),
            DemoAppointment(
                id = APPT_STALE_CHECK,
                confirmationRef = "DEMO-US404",
                clinicId = CLINIC_DELTA,
                doctorId = "demo-doc-10",
                serviceId = "demo-svc-us-delta",
                status = DemoAppointmentStatus.CONFIRMED,
                scheduledDateLabel = "Today (Demo)",
                scheduledWindowLabel = "17:30 – 18:00",
                arrivalHourLocal = 17,
                arrivalMinuteLocal = 30,
                illustrativeTravelMinutes = 20,
                requiredDocsComplete = false,
                selectedAccessibilityNeeds = setOf(AccessibilityFeature.SIGN_LANGUAGE_SUPPORT),
                patientNotes = "Check lab referral paper (private demo note).",
                timeline = listOf(
                    DemoTimelineEvent("ev-d1", "Demo Appointment Confirmed", "DEMO-US404 booked at Demo Diagnostics Center Delta.", baseNowMs - 90 * 60_000L)
                )
            )
        )

        val companions = listOf(
            DemoCompanion(
                id = "demo-comp-1",
                name = "Madina (Fictional Sister)",
                relationship = "Sister",
                invited = true,
                active = true,
                permissions = setOf(CarePermission.VIEW_APPOINTMENT_TIME, CarePermission.VIEW_VISIT_STATUS),
                addedAtMs = baseNowMs - 120 * 60_000L
            ),
            DemoCompanion(
                id = "demo-comp-2",
                name = "Rustam (Fictional Father)",
                relationship = "Parent",
                invited = true,
                active = true,
                permissions = setOf(CarePermission.VIEW_CLINIC_LOCATION, CarePermission.VIEW_ARRIVAL_INFORMATION),
                addedAtMs = baseNowMs - 90 * 60_000L
            )
        )

        val shareHistory = listOf(
            DemoShareEvent("sh-1", "demo-comp-1", "Madina (Fictional Sister)", "PERMISSIONS_SET", "VIEW_APPOINTMENT_TIME, VIEW_VISIT_STATUS", baseNowMs - 120 * 60_000L),
            DemoShareEvent("sh-2", "demo-comp-2", "Rustam (Fictional Father)", "PERMISSIONS_SET", "VIEW_CLINIC_LOCATION, VIEW_ARRIVAL_INFORMATION", baseNowMs - 90 * 60_000L)
        )

        val followUpPlans = listOf(
            DemoFollowUpPlan(
                id = "demo-fu-1",
                appointmentId = APPT_COMPLETED_FOLLOWUP,
                clinicId = CLINIC_GAMMA,
                clinicName = "Demo Family Clinic Gamma",
                doctorName = "Dr. Dilnoza Tursunova (Demo)",
                suggestedFollowUpDate = "In 14 days (Demo)",
                adminInstructions = "Demo administrative instruction: Collect stamped visit summary at Reception Desk 2 before your next visit.",
                pendingDocumentStatus = "Visit summary ready for administrative pickup (Demo)",
                pendingLabStatus = "Sample processing in progress — status only (no fabricated lab values)",
                documentCollectionStatus = "PENDING",
                checklist = listOf(
                    DemoFollowUpItem("fu-i1", "Pick up printed administrative summary (Demo)", FollowUpItemState.PENDING),
                    DemoFollowUpItem("fu-i2", "Check whether diagnostic lab report is ready at desk (Demo)", FollowUpItemState.PENDING),
                    DemoFollowUpItem("fu-i3", "Schedule return check-in slot if requested (Demo)", FollowUpItemState.PENDING)
                ),
                questionsForNextVisit = "Ask about next routine check-in window.",
                privateNotes = "Private demo reminder: keep receipt in folder.",
                localReminderEnabled = false,
                localReminderLabel = "Local demo reminder off",
                timeline = listOf(
                    DemoTimelineEvent("fu-ev-1", "Follow-up Plan Created", "Administrative follow-up plan opened after completed visit DEMO-PD303.", baseNowMs - 24 * 3600_000L)
                )
            )
        )

        return DemoSandboxState(
            baseTimestampMs = baseNowMs,
            clinics = clinics,
            doctors = doctors,
            services = services,
            appointments = appointments,
            companions = companions,
            shareHistory = shareHistory,
            followUpPlans = followUpPlans,
            guidedState = DemoGuidedState()
        )
    }
}
