package com.doktortop.app.data

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure Kotlin Verified Availability Trust Engine rules (unit-tested on JVM).
 *
 * Strictly separates:
 *  - Clinic Open
 *  - Doctor Verified On-site
 *  - Accepting Walk-ins
 *  - Visit Confirmed
 */
object Rules {
    const val FRESH_WINDOW_MS = 45L * 60 * 1000
    const val VERIFICATION_TTL_MS = 120L * 60 * 1000
    const val REMIND_AFTER_MS = 95L * 60 * 1000
    const val MAX_CLINIC_DISTANCE_M = 500.0

    fun evaluateFreshness(
        shiftStatus: ShiftStatus,
        onSiteStatus: OnSiteStatus,
        lastUpdatedAt: Long,
        verificationExpiry: Long,
        now: Long = System.currentTimeMillis()
    ): Freshness {
        if (shiftStatus != ShiftStatus.ON_SHIFT) return Freshness.OFFLINE
        if (verificationExpiry > 0 && now >= verificationExpiry) return Freshness.UNKNOWN
        if (onSiteStatus != OnSiteStatus.ON_SITE_VERIFIED) {
            return if (now - lastUpdatedAt <= FRESH_WINDOW_MS) Freshness.STALE else Freshness.UNKNOWN
        }
        return if (now - lastUpdatedAt <= FRESH_WINDOW_MS) Freshness.FRESH else Freshness.STALE
    }

    fun isVerifiedOnSite(
        clinicStatus: ClinicStatus,
        shiftStatus: ShiftStatus,
        onSiteStatus: OnSiteStatus,
        verificationExpiry: Long,
        now: Long = System.currentTimeMillis()
    ): Boolean {
        if (clinicStatus != ClinicStatus.OPEN) return false
        if (shiftStatus != ShiftStatus.ON_SHIFT) return false
        if (onSiteStatus != OnSiteStatus.ON_SITE_VERIFIED) return false
        return verificationExpiry <= 0L || now < verificationExpiry
    }

    fun isAcceptingWalkIns(
        clinicStatus: ClinicStatus,
        shiftStatus: ShiftStatus,
        onSiteStatus: OnSiteStatus,
        walkInStatus: WalkInStatus,
        capacityRemaining: Int?,
        verificationExpiry: Long,
        now: Long = System.currentTimeMillis()
    ): Boolean {
        if (!isVerifiedOnSite(clinicStatus, shiftStatus, onSiteStatus, verificationExpiry, now)) return false
        if (walkInStatus != WalkInStatus.ACCEPTING_WALK_INS) return false
        return capacityRemaining == null || capacityRemaining > 0
    }

    fun distanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2) * sin(dLat / 2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
            sin(dLon / 2) * sin(dLon / 2)
        return r * 2 * atan2(sqrt(a), sqrt(1 - a))
    }

    /** Conservative urban car travel time estimate in minutes (~28 km/h average in Qarshi). */
    fun estimatedDriveMinutes(distanceKm: Double): Int {
        if (distanceKm <= 0.2) return 2
        return ((distanceKm / 28.0) * 60.0).roundToInt().coerceAtLeast(3)
    }

    fun isVisitPassActive(status: VisitStatus, expiresAt: Long, now: Long = System.currentTimeMillis()): Boolean =
        (status == VisitStatus.ACCEPTED || status == VisitStatus.ARRIVED) && now < expiresAt

    /** Ensures Visit Pass QR payloads never embed private patient information. */
    fun isSafeNonPiiQrPayload(payload: String, confirmationRef: String): Boolean =
        payload == "DOCTORTOP:VISIT:$confirmationRef"
}
