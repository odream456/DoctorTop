package com.doktortop.app

import com.doktortop.app.data.ClinicStatus
import com.doktortop.app.data.Freshness
import com.doktortop.app.data.OnSiteStatus
import com.doktortop.app.data.Rules
import com.doktortop.app.data.ShiftStatus
import com.doktortop.app.data.VisitStatus
import com.doktortop.app.data.WalkInStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrustEngineTest {

    private val baseNow = 1_700_000_000_000L

    @Test
    fun freshnessTransitionsFromFreshToStaleToUnknownToOffline() {
        val expiry = baseNow + Rules.VERIFICATION_TTL_MS

        assertEquals(
            Freshness.FRESH,
            Rules.evaluateFreshness(ShiftStatus.ON_SHIFT, OnSiteStatus.ON_SITE_VERIFIED, baseNow - 10 * 60_000L, expiry, baseNow)
        )
        assertEquals(
            Freshness.STALE,
            Rules.evaluateFreshness(ShiftStatus.ON_SHIFT, OnSiteStatus.ON_SITE_VERIFIED, baseNow - 60 * 60_000L, expiry, baseNow)
        )
        assertEquals(
            Freshness.UNKNOWN,
            Rules.evaluateFreshness(ShiftStatus.ON_SHIFT, OnSiteStatus.ON_SITE_VERIFIED, baseNow - 130 * 60_000L, baseNow - 1000L, baseNow)
        )
        assertEquals(
            Freshness.OFFLINE,
            Rules.evaluateFreshness(ShiftStatus.SHIFT_ENDED, OnSiteStatus.UNCONFIRMED, baseNow, expiry, baseNow)
        )
    }

    @Test
    fun separateStatesNeverMergeIntoFalseAvailability() {
        val expiry = baseNow + Rules.VERIFICATION_TTL_MS

        // Clinic closed -> doctor cannot be verified-open or accepting walk-ins
        assertFalse(Rules.isVerifiedOnSite(ClinicStatus.CLOSED, ShiftStatus.ON_SHIFT, OnSiteStatus.ON_SITE_VERIFIED, expiry, baseNow))
        assertFalse(
            Rules.isAcceptingWalkIns(
                ClinicStatus.CLOSED, ShiftStatus.ON_SHIFT, OnSiteStatus.ON_SITE_VERIFIED,
                WalkInStatus.ACCEPTING_WALK_INS, 5, expiry, baseNow
            )
        )

        // Doctor on shift but unconfirmed -> NOT verified on-site and NOT accepting walk-ins
        assertFalse(Rules.isVerifiedOnSite(ClinicStatus.OPEN, ShiftStatus.ON_SHIFT, OnSiteStatus.ON_SITE_UNCONFIRMED, expiry, baseNow))

        // Doctor verified on-site, clinic open, accepting walk-ins, capacity > 0 -> TRUE
        assertTrue(
            Rules.isAcceptingWalkIns(
                ClinicStatus.OPEN, ShiftStatus.ON_SHIFT, OnSiteStatus.ON_SITE_VERIFIED,
                WalkInStatus.ACCEPTING_WALK_INS, 3, expiry, baseNow
            )
        )

        // Capacity == 0 -> NOT accepting walk-ins
        assertFalse(
            Rules.isAcceptingWalkIns(
                ClinicStatus.OPEN, ShiftStatus.ON_SHIFT, OnSiteStatus.ON_SITE_VERIFIED,
                WalkInStatus.ACCEPTING_WALK_INS, 0, expiry, baseNow
            )
        )

        // Verification expired -> immediately stripped
        assertFalse(
            Rules.isVerifiedOnSite(ClinicStatus.OPEN, ShiftStatus.ON_SHIFT, OnSiteStatus.ON_SITE_VERIFIED, baseNow - 1L, baseNow)
        )
    }

    @Test
    fun visitPassAndNonPiiQrValidation() {
        assertTrue(Rules.isVisitPassActive(VisitStatus.ACCEPTED, baseNow + 60_000L, baseNow))
        assertFalse(Rules.isVisitPassActive(VisitStatus.ACCEPTED, baseNow - 1L, baseNow))
        assertFalse(Rules.isVisitPassActive(VisitStatus.CANCELLED, baseNow + 60_000L, baseNow))

        assertTrue(Rules.isSafeNonPiiQrPayload("DOCTORTOP:VISIT:DT-842K9", "DT-842K9"))
        assertFalse(Rules.isSafeNonPiiQrPayload("PATIENT:JohnDoe:DT-842K9", "DT-842K9"))
    }

    @Test
    fun distanceAndTravelTimeCalculations() {
        val meters = Rules.distanceMeters(38.8606, 65.7891, 38.8556, 65.7975)
        assertTrue("Expected ~900m in Qarshi, got $meters", meters in 700.0..1200.0)
        assertEquals(2, Rules.estimatedDriveMinutes(0.1))
        assertTrue(Rules.estimatedDriveMinutes(5.0) >= 8)
    }
}
