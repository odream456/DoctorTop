package com.doktortop.app.demo

import android.content.Context
import androidx.annotation.StringRes
import com.doktortop.app.R
import com.doktortop.app.data.Specialties

/**
 * Centralized trilingual localization mapper (UZ / RU / EN) for DoctorTop 5.1 Innovation Layer.
 * Keeps all persisted JSON IDs, enum values, and database keys 100% language-independent
 * while ensuring ZERO hardcoded English user-facing strings across all 5.1 UI screens.
 */
object DemoLocalizer {

    // --------------------------------------------------------- Care Circle Permissions & Actions

    @StringRes
    fun carePermissionRes(p: CarePermission): Int = when (p) {
        CarePermission.VIEW_APPOINTMENT_TIME -> R.string.care_perm_clinic_time
        CarePermission.VIEW_CLINIC_LOCATION -> R.string.care_perm_clinic_location
        CarePermission.VIEW_VISIT_STATUS -> R.string.care_perm_status
        CarePermission.VIEW_ARRIVAL_INFORMATION -> R.string.care_perm_arrival
    }

    fun careActionLabel(ctx: Context, action: String): String = when (action) {
        "INVITED_DEMO" -> ctx.getString(R.string.care_act_invited)
        "PERMISSIONS_UPDATED" -> ctx.getString(R.string.care_act_perms_updated)
        "PERMISSIONS_SET" -> ctx.getString(R.string.care_act_perms_set)
        "ACCESS_REVOKED" -> ctx.getString(R.string.care_act_revoked)
        "ACCESS_RESTORED" -> ctx.getString(R.string.care_act_restored)
        else -> action
    }

    // --------------------------------------------------------- AccessMap

    @StringRes
    fun accessibilityFeatureRes(f: AccessibilityFeature): Int = when (f) {
        AccessibilityFeature.WHEELCHAIR_ENTRANCE -> R.string.acc_feat_wheelchair
        AccessibilityFeature.STEP_FREE_ACCESS -> R.string.acc_feat_step_free
        AccessibilityFeature.ELEVATOR -> R.string.acc_feat_elevator
        AccessibilityFeature.ACCESSIBLE_RESTROOM -> R.string.acc_feat_restroom
        AccessibilityFeature.PARKING -> R.string.acc_feat_parking
        AccessibilityFeature.QUIET_WAITING_AREA -> R.string.acc_feat_quiet
        AccessibilityFeature.SIGN_LANGUAGE_SUPPORT -> R.string.acc_feat_sign
    }

    @StringRes
    fun accessibilityStateRes(s: AccessibilityState): Int = when (s) {
        AccessibilityState.AVAILABLE -> R.string.acc_state_available
        AccessibilityState.UNAVAILABLE -> R.string.acc_state_unavailable
        AccessibilityState.NOT_VERIFIED -> R.string.acc_state_not_verified
    }

    fun accessMapExplanation(ctx: Context, match: AccessMapClinicMatch, selectedFilterCount: Int): String {
        if (selectedFilterCount == 0) {
            return ctx.getString(
                R.string.accessmap_explain_default_fmt,
                match.matchedFeatures.size,
                AccessibilityFeature.entries.size,
                match.unverifiedFeatures.size
            )
        }
        if (match.fullyMatchesSelected) {
            return ctx.getString(R.string.accessmap_explain_full_fmt, selectedFilterCount)
        }
        val unvPart = if (match.unverifiedFeatures.isNotEmpty()) {
            ctx.getString(
                R.string.accessmap_explain_unverified_part,
                match.unverifiedFeatures.joinToString { ctx.getString(accessibilityFeatureRes(it)) }
            )
        } else ""
        val unaPart = if (match.unavailableFeatures.isNotEmpty()) {
            ctx.getString(
                R.string.accessmap_explain_unavailable_part,
                match.unavailableFeatures.joinToString { ctx.getString(accessibilityFeatureRes(it)) }
            )
        } else ""
        return ctx.getString(
            R.string.accessmap_explain_partial_fmt,
            match.matchedFeatures.size,
            selectedFilterCount,
            unvPart,
            unaPart
        )
    }

    // --------------------------------------------------------- Status Labels

    @StringRes
    fun clinicStatusRes(s: DemoClinicStatus): Int = when (s) {
        DemoClinicStatus.OPEN -> R.string.clinic_status_open
        DemoClinicStatus.CLOSED -> R.string.clinic_status_closed
        DemoClinicStatus.TEMPORARILY_CLOSED -> R.string.clinic_status_temp_closed
        DemoClinicStatus.UNKNOWN -> R.string.clinic_status_unknown
    }

    @StringRes
    fun serviceStateRes(s: ServiceAvailabilityState): Int = when (s) {
        ServiceAvailabilityState.AVAILABLE -> R.string.radar_state_available
        ServiceAvailabilityState.LIMITED_HOURS -> R.string.radar_state_limited
        ServiceAvailabilityState.UNAVAILABLE -> R.string.radar_state_unavailable
        ServiceAvailabilityState.APPOINTMENT_REQUIRED -> R.string.radar_state_by_appt
        ServiceAvailabilityState.UNKNOWN -> R.string.radar_state_unknown
    }

    @StringRes
    fun readinessOutcomeRes(o: ReadinessOutcome): Int = when (o) {
        ReadinessOutcome.READY -> R.string.readiness_ready
        ReadinessOutcome.CHECK_BEFORE_LEAVING -> R.string.readiness_check
        ReadinessOutcome.NOT_READY -> R.string.readiness_not_ready
    }

    @StringRes
    fun freshnessRes(code: String): Int = when (code) {
        "FRESH" -> R.string.tr_fresh
        "STALE" -> R.string.tr_stale
        else -> R.string.tr_expired_unknown
    }

    @StringRes
    fun readinessCheckTitleRes(code: String): Int = when (code) {
        "CLINIC_STATUS" -> R.string.tr_chk_clinic
        "DOCTOR_STATUS" -> R.string.tr_chk_doctor
        "SERVICE_STATUS" -> R.string.tr_chk_service
        "APPOINTMENT_STATUS" -> R.string.tr_chk_booking
        "OPERATING_HOURS" -> R.string.tr_chk_hours
        "DOCUMENTS_PREP" -> R.string.tr_chk_docs
        "ACCESSIBILITY" -> R.string.tr_chk_access
        "FRESHNESS" -> R.string.tr_chk_freshness
        "DISRUPTION" -> R.string.tr_chk_disruption
        else -> R.string.tr_chk_travel
    }

    @StringRes
    fun readinessNextStepRes(o: ReadinessOutcome): Int = when (o) {
        ReadinessOutcome.NOT_READY -> R.string.tr_next_not_ready
        ReadinessOutcome.CHECK_BEFORE_LEAVING -> R.string.tr_next_check
        ReadinessOutcome.READY -> R.string.tr_next_ready
    }

    @StringRes
    fun recoveryStateRes(s: RecoveryState): Int = when (s) {
        RecoveryState.NONE -> R.string.rec_state_none
        RecoveryState.DISRUPTION_DETECTED -> R.string.rec_state_detected
        RecoveryState.ALTERNATIVES_AVAILABLE -> R.string.rec_state_alts
        RecoveryState.PATIENT_ACTION_REQUIRED -> R.string.rec_state_action
        RecoveryState.ALTERNATIVE_SELECTED -> R.string.rec_state_selected
        RecoveryState.DEMO_RESCHEDULED -> R.string.rec_state_rescheduled
        RecoveryState.UNRESOLVED -> R.string.rec_state_unresolved
    }

    @StringRes
    fun disruptionReasonRes(s: DisruptionScenario): Int = when (s) {
        DisruptionScenario.DOCTOR_UNAVAILABLE -> R.string.disrupt_doc_unavail
        DisruptionScenario.SLOT_CANCELLED -> R.string.disrupt_slot_cancelled
        DisruptionScenario.SERVICE_UNAVAILABLE -> R.string.disrupt_svc_unavail
        DisruptionScenario.CLINIC_CLOSED -> R.string.disrupt_clinic_closed
    }

    @StringRes
    fun appointmentStatusRes(s: DemoAppointmentStatus): Int = when (s) {
        DemoAppointmentStatus.CONFIRMED -> R.string.appt_status_confirmed
        DemoAppointmentStatus.PENDING -> R.string.appt_status_pending
        DemoAppointmentStatus.CANCELLED -> R.string.appt_status_cancelled
        DemoAppointmentStatus.EXPIRED -> R.string.appt_status_expired
        DemoAppointmentStatus.COMPLETED -> R.string.appt_status_completed
    }

    @StringRes
    fun followUpStateRes(s: FollowUpItemState): Int = when (s) {
        FollowUpItemState.PENDING -> R.string.fu_state_pending
        FollowUpItemState.COMPLETED -> R.string.fu_state_completed
        FollowUpItemState.UNAVAILABLE -> R.string.fu_state_unavailable
        FollowUpItemState.CANCELLED -> R.string.fu_state_cancelled
    }

    // --------------------------------------------------------- Localized Trip Readiness Check Details

    fun readinessCheckDetail(
        ctx: Context,
        chk: ReadinessCheckItem,
        clinic: DemoClinic?,
        doctor: DemoDoctor?,
        svc: DemoService?,
        appt: DemoAppointment,
        report: TripReadinessReport
    ): String = when (chk.code) {
        "CLINIC_STATUS" -> when (clinic?.clinicStatus) {
            DemoClinicStatus.OPEN -> ctx.getString(R.string.tr_clinic_open)
            DemoClinicStatus.CLOSED, DemoClinicStatus.TEMPORARILY_CLOSED ->
                ctx.getString(R.string.tr_clinic_closed, ctx.getString(clinicStatusRes(clinic.clinicStatus)))
            else -> ctx.getString(R.string.tr_clinic_unknown)
        }
        "DOCTOR_STATUS" -> when {
            doctor == null || !doctor.statusKnown -> ctx.getString(R.string.tr_doc_unknown)
            doctor.available -> ctx.getString(R.string.tr_doc_avail_fmt, doctor.fullName)
            else -> ctx.getString(R.string.tr_doc_unavail_fmt, doctor.fullName)
        }
        "SERVICE_STATUS" -> if (svc == null) {
            ctx.getString(R.string.tr_svc_unknown_fmt, appt.serviceId)
        } else {
            val sName = serviceName(ctx, svc)
            when (svc.state) {
                ServiceAvailabilityState.AVAILABLE, ServiceAvailabilityState.APPOINTMENT_REQUIRED ->
                    ctx.getString(R.string.tr_svc_ready_fmt, sName, ctx.getString(serviceStateRes(svc.state)))
                ServiceAvailabilityState.LIMITED_HOURS ->
                    ctx.getString(R.string.tr_svc_limited_fmt, sName, svc.operatingHours)
                ServiceAvailabilityState.UNAVAILABLE ->
                    ctx.getString(R.string.tr_svc_unavail_fmt, sName, svc.note.ifBlank { ctx.getString(R.string.disrupt_svc_unavail) })
                ServiceAvailabilityState.UNKNOWN ->
                    ctx.getString(R.string.tr_svc_unknown_fmt, sName)
            }
        }
        "APPOINTMENT_STATUS" -> when (appt.status) {
            DemoAppointmentStatus.CONFIRMED -> ctx.getString(R.string.tr_appt_confirmed_fmt, appt.scheduledWindowLabel)
            DemoAppointmentStatus.PENDING -> ctx.getString(R.string.tr_appt_pending)
            DemoAppointmentStatus.CANCELLED -> ctx.getString(R.string.tr_appt_cancelled)
            DemoAppointmentStatus.EXPIRED -> ctx.getString(R.string.tr_appt_expired)
            DemoAppointmentStatus.COMPLETED -> ctx.getString(R.string.tr_appt_completed)
        }
        "OPERATING_HOURS" -> {
            val openH = clinic?.openingHour ?: 8
            val closeH = clinic?.closingHour ?: 18
            val arrivalMins = appt.arrivalHourLocal * 60 + appt.arrivalMinuteLocal + appt.illustrativeTravelMinutes
            val arrivalStr = String.format("%02d:%02d", (arrivalMins / 60) % 24, arrivalMins % 60)
            when (chk.status) {
                ReadinessOutcome.NOT_READY -> ctx.getString(R.string.tr_hours_outside_fmt, arrivalStr, openH, closeH)
                ReadinessOutcome.CHECK_BEFORE_LEAVING -> ctx.getString(R.string.tr_hours_tight_fmt, closeH)
                ReadinessOutcome.READY -> ctx.getString(R.string.tr_hours_ok_fmt, openH, closeH, appt.illustrativeTravelMinutes)
            }
        }
        "DOCUMENTS_PREP" -> if (!appt.requiredDocsComplete) {
            ctx.getString(R.string.tr_docs_incomplete)
        } else {
            val pending = appt.prepChecklist.count { !it.done }
            if (pending == 0) ctx.getString(R.string.tr_docs_ready_all)
            else ctx.getString(R.string.tr_docs_ready_opt_fmt, pending)
        }
        "ACCESSIBILITY" -> if (appt.selectedAccessibilityNeeds.isEmpty() || clinic == null) {
            ctx.getString(R.string.tr_acc_no_mismatch)
        } else {
            val unavail = appt.selectedAccessibilityNeeds.filter { clinic.accessibility[it] == AccessibilityState.UNAVAILABLE }
            val unv = appt.selectedAccessibilityNeeds.filter { (clinic.accessibility[it] ?: AccessibilityState.NOT_VERIFIED) == AccessibilityState.NOT_VERIFIED }
            when {
                unavail.isNotEmpty() -> ctx.getString(R.string.tr_acc_unavail_fmt, unavail.joinToString { ctx.getString(accessibilityFeatureRes(it)) })
                unv.isNotEmpty() -> ctx.getString(R.string.tr_acc_unverified_fmt, unv.joinToString { ctx.getString(accessibilityFeatureRes(it)) })
                else -> ctx.getString(R.string.tr_acc_ok)
            }
        }
        "FRESHNESS" -> {
            val oldest = listOfNotNull(clinic?.pulseUpdatedAtMs, doctor?.statusUpdatedAtMs, svc?.lastUpdatedAtMs).minOrNull() ?: 0L
            val mins = ((report.evaluatedAtMs - oldest).coerceAtLeast(0L)) / 60_000L
            when (report.freshnessState) {
                "FRESH" -> ctx.getString(R.string.tr_fresh_detail_fmt, mins)
                "STALE" -> ctx.getString(R.string.tr_stale_detail_fmt, mins)
                else -> ctx.getString(R.string.tr_expired_detail)
            }
        }
        "DISRUPTION" -> if (chk.status == ReadinessOutcome.NOT_READY) {
            val r = appt.disruptionScenario?.let { ctx.getString(disruptionReasonRes(it)) } ?: appt.disruptionReason
            ctx.getString(R.string.tr_disrupt_active_fmt, r)
        } else {
            ctx.getString(R.string.tr_disrupt_none)
        }
        else -> ctx.getString(R.string.tr_travel_detail_fmt, appt.illustrativeTravelMinutes)
    }

    fun recoveryCompatibilityText(ctx: Context, opt: RecoveryOption, currentServiceName: String?): String {
        val accPart = if (opt.totalAccessibilityNeeds > 0) {
            ctx.getString(R.string.rec_compat_acc_fmt, opt.matchedAccessibilityCount, opt.totalAccessibilityNeeds)
        } else ""
        val exact = currentServiceName != null && opt.service.name.equals(currentServiceName, ignoreCase = true)
        return if (exact) {
            ctx.getString(R.string.rec_compat_exact_fmt, serviceName(ctx, opt.service), accPart)
        } else {
            ctx.getString(R.string.rec_compat_spec_fmt, specialtyLabel(ctx, opt.service.specialty), accPart)
        }
    }

    // --------------------------------------------------------- Guided Demo Steps

    fun guidedStepTitle(ctx: Context, stepId: String): String = ctx.getString(
        when (stepId) {
            "step_1_radar" -> R.string.guided_s1_title
            "step_2_readiness_blocked" -> R.string.guided_s2_title
            "step_3_recovery" -> R.string.guided_s3_title
            "step_4_readiness_recheck" -> R.string.guided_s4_title
            "step_5_access_map" -> R.string.guided_s5_title
            "step_6_language_bridge" -> R.string.guided_s6_title
            "step_7_care_circle" -> R.string.guided_s7_title
            "step_8_followup" -> R.string.guided_s8_title
            else -> R.string.guided_s9_title
        }
    )

    fun guidedStepDesc(ctx: Context, stepId: String): String = ctx.getString(
        when (stepId) {
            "step_1_radar" -> R.string.guided_s1_desc
            "step_2_readiness_blocked" -> R.string.guided_s2_desc
            "step_3_recovery" -> R.string.guided_s3_desc
            "step_4_readiness_recheck" -> R.string.guided_s4_desc
            "step_5_access_map" -> R.string.guided_s5_desc
            "step_6_language_bridge" -> R.string.guided_s6_desc
            "step_7_care_circle" -> R.string.guided_s7_desc
            "step_8_followup" -> R.string.guided_s8_desc
            else -> R.string.guided_s9_desc
        }
    )

    fun guidedStepAction(ctx: Context, stepId: String): String = ctx.getString(
        when (stepId) {
            "step_1_radar" -> R.string.guided_s1_action
            "step_2_readiness_blocked" -> R.string.guided_s2_action
            "step_3_recovery" -> R.string.guided_s3_action
            "step_4_readiness_recheck" -> R.string.guided_s4_action
            "step_5_access_map" -> R.string.guided_s5_action
            "step_6_language_bridge" -> R.string.guided_s6_action
            "step_7_care_circle" -> R.string.guided_s7_action
            "step_8_followup" -> R.string.guided_s8_action
            else -> R.string.guided_s9_action
        }
    )

    // --------------------------------------------------------- Demo Fixture Display Strings

    fun clinicName(ctx: Context, clinic: DemoClinic): String = when (clinic.id) {
        DemoFixtureProvider.CLINIC_ALPHA -> ctx.getString(R.string.demo_clinic_alpha_name)
        DemoFixtureProvider.CLINIC_BETA -> ctx.getString(R.string.demo_clinic_beta_name)
        DemoFixtureProvider.CLINIC_GAMMA -> ctx.getString(R.string.demo_clinic_gamma_name)
        DemoFixtureProvider.CLINIC_DELTA -> ctx.getString(R.string.demo_clinic_delta_name)
        DemoFixtureProvider.CLINIC_EPSILON -> ctx.getString(R.string.demo_clinic_epsilon_name)
        else -> clinic.name
    }

    fun clinicAddress(ctx: Context, clinic: DemoClinic): String = when (clinic.id) {
        DemoFixtureProvider.CLINIC_ALPHA -> ctx.getString(R.string.demo_clinic_alpha_addr)
        DemoFixtureProvider.CLINIC_BETA -> ctx.getString(R.string.demo_clinic_beta_addr)
        DemoFixtureProvider.CLINIC_GAMMA -> ctx.getString(R.string.demo_clinic_gamma_addr)
        DemoFixtureProvider.CLINIC_DELTA -> ctx.getString(R.string.demo_clinic_delta_addr)
        DemoFixtureProvider.CLINIC_EPSILON -> ctx.getString(R.string.demo_clinic_epsilon_addr)
        else -> clinic.address
    }

    fun clinicAccessNote(ctx: Context, clinic: DemoClinic): String = when (clinic.id) {
        DemoFixtureProvider.CLINIC_ALPHA -> ctx.getString(R.string.demo_clinic_alpha_acc)
        DemoFixtureProvider.CLINIC_BETA -> ctx.getString(R.string.demo_clinic_beta_acc)
        DemoFixtureProvider.CLINIC_GAMMA -> ctx.getString(R.string.demo_clinic_gamma_acc)
        DemoFixtureProvider.CLINIC_DELTA -> ctx.getString(R.string.demo_clinic_delta_acc)
        DemoFixtureProvider.CLINIC_EPSILON -> ctx.getString(R.string.demo_clinic_epsilon_acc)
        else -> clinic.accessibilityNotes
    }

    fun serviceName(ctx: Context, svc: DemoService): String = when {
        svc.id.contains("xray") -> ctx.getString(R.string.demo_svc_xray)
        svc.id.contains("ecg") -> ctx.getString(R.string.demo_svc_ecg)
        svc.id.contains("gen") -> ctx.getString(R.string.demo_svc_gen)
        svc.id.contains("cardio") -> ctx.getString(R.string.demo_svc_cardio)
        svc.id.contains("lab") -> ctx.getString(R.string.demo_svc_lab)
        svc.id.contains("peds") -> ctx.getString(R.string.demo_svc_peds)
        svc.id.contains("derm") -> ctx.getString(R.string.demo_svc_derm)
        svc.id.contains("pharm") -> ctx.getString(R.string.demo_svc_pharm)
        svc.id.contains("us-") -> ctx.getString(R.string.demo_svc_us)
        svc.id.contains("sample") -> ctx.getString(R.string.demo_svc_sample)
        svc.id.contains("physio") -> ctx.getString(R.string.demo_svc_physio)
        svc.id.contains("dental") -> ctx.getString(R.string.demo_svc_dental)
        else -> svc.name
    }

    fun serviceDesc(ctx: Context, svc: DemoService): String = when {
        svc.id.contains("xray") -> ctx.getString(R.string.demo_svc_xray_desc)
        svc.id.contains("ecg") -> ctx.getString(R.string.demo_svc_ecg_desc)
        svc.id.contains("gen") -> ctx.getString(R.string.demo_svc_gen_desc)
        svc.id.contains("cardio") -> ctx.getString(R.string.demo_svc_cardio_desc)
        svc.id.contains("lab") -> ctx.getString(R.string.demo_svc_lab_desc)
        svc.id.contains("peds") -> ctx.getString(R.string.demo_svc_peds_desc)
        svc.id.contains("derm") -> ctx.getString(R.string.demo_svc_derm_desc)
        svc.id.contains("pharm") -> ctx.getString(R.string.demo_svc_pharm_desc)
        svc.id.contains("us-") -> ctx.getString(R.string.demo_svc_us_desc)
        svc.id.contains("sample") -> ctx.getString(R.string.demo_svc_sample_desc)
        svc.id.contains("physio") -> ctx.getString(R.string.demo_svc_physio_desc)
        svc.id.contains("dental") -> ctx.getString(R.string.demo_svc_dental_desc)
        else -> svc.description
    }

    fun specialtyLabel(ctx: Context, key: String): String =
        ctx.getString(Specialties.label(key))

    fun dateLabel(ctx: Context, raw: String): String = when {
        raw.startsWith("Today", ignoreCase = true) -> ctx.getString(R.string.demo_date_today)
        raw.startsWith("Yesterday", ignoreCase = true) -> ctx.getString(R.string.demo_date_yesterday)
        else -> raw
    }

    fun checklistItemLabel(ctx: Context, item: DemoChecklistItem): String = when (item.id) {
        "chk-1", "chk-b1" -> ctx.getString(R.string.demo_chk_1)
        "chk-2" -> ctx.getString(R.string.demo_chk_2)
        else -> item.label
    }

    fun followUpItemLabel(ctx: Context, item: DemoFollowUpItem): String = when (item.id) {
        "fu-i1" -> ctx.getString(R.string.demo_fu_item_1)
        "fu-i2" -> ctx.getString(R.string.demo_fu_item_2)
        "fu-i3" -> ctx.getString(R.string.demo_fu_item_3)
        else -> item.label
    }

    fun followUpClinicName(ctx: Context, plan: DemoFollowUpPlan): String = when (plan.clinicId) {
        DemoFixtureProvider.CLINIC_GAMMA -> ctx.getString(R.string.demo_clinic_gamma_name)
        else -> plan.clinicName
    }
}
