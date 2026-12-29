'use strict';

/**
 * Verified Availability Trust Engine
 *
 * Strictly separates four distinct states:
 *   1. Clinic Open (OPEN / CLOSED / TEMPORARILY_CLOSED / UNCONFIRMED)
 *   2. Doctor Physically Present (OFF_DUTY / ON_SHIFT / ON_SITE_UNCONFIRMED / ON_SITE_VERIFIED / SHIFT_ENDED)
 *   3. Accepting Walk-ins (ACCEPTING_WALK_INS / BUSY / ON_BREAK / NOT_ACCEPTING)
 *   4. Visit Confirmed (handled per VisitRequest)
 *
 * Enforces freshness windows (FRESH -> STALE -> UNKNOWN / OFFLINE) so expired
 * verifications immediately lose their verified badge and walk-in availability.
 */

const DEFAULT_CONFIG = {
  freshWindowMs: 45 * 60 * 1000,        // <= 45 min since last confirmation -> FRESH
  verificationTtlMs: 120 * 60 * 1000,   // 2 hours until verification expires -> UNKNOWN
  qrTtlMs: 15 * 60 * 1000,              // Rotating clinic check-in QR/code expires in 15 min
  maxGeofenceMeters: 500,               // Optional auxiliary geofence radius (never sole proof)
  queueFreshnessMs: 60 * 60 * 1000,     // Clinic queue wait time expires after 60 min
};

function distanceMeters(lat1, lon1, lat2, lon2) {
  const R = 6371000;
  const dLat = ((lat2 - lat1) * Math.PI) / 180;
  const dLon = ((lon2 - lon1) * Math.PI) / 180;
  const a =
    Math.sin(dLat / 2) ** 2 +
    Math.cos((lat1 * Math.PI) / 180) *
      Math.cos((lat2 * Math.PI) / 180) *
      Math.sin(dLon / 2) ** 2;
  return R * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
}

function evaluateAvailability(avail, clinic, now = Date.now(), cfg = DEFAULT_CONFIG) {
  const clinicStatus = clinic ? clinic.clinic_status : 'UNCONFIRMED';
  const clinicOpen = clinicStatus === 'OPEN';

  if (!avail || avail.shift_status === 'OFF_DUTY' || avail.shift_status === 'SHIFT_ENDED') {
    const shiftStatus = avail ? avail.shift_status : 'OFF_DUTY';
    return {
      clinicStatus,
      clinicOpen,
      shiftStatus,
      onSiteStatus: 'UNCONFIRMED',
      walkInStatus: 'NOT_ACCEPTING',
      walkInCapacityRemaining: avail ? avail.walk_in_capacity_remaining : null,
      freshness: 'OFFLINE',
      doctorVerifiedOnSite: false,
      acceptingWalkInsNow: false,
      needsRefresh: false,
      lastUpdatedAt: avail ? avail.last_updated_at : 0,
      minutesSinceUpdate: avail && avail.last_updated_at ? Math.max(0, Math.floor((now - avail.last_updated_at) / 60000)) : null,
      verificationMethod: avail ? avail.verification_method : 'NONE',
      verifiedBy: avail ? avail.verified_by : null,
      verificationExpiry: avail ? avail.verification_expiry : 0,
      expiresAt: avail ? avail.expires_at : 0,
    };
  }

  const expiry = Math.min(
    avail.verification_expiry > 0 ? avail.verification_expiry : Infinity,
    avail.expires_at > 0 ? avail.expires_at : Infinity
  );
  const isExpired = expiry !== Infinity && now >= expiry;
  const ageMs = Math.max(0, now - (avail.last_updated_at || 0));

  let freshness;
  if (isExpired) {
    freshness = 'UNKNOWN';
  } else if (avail.on_site_status !== 'ON_SITE_VERIFIED') {
    freshness = ageMs <= cfg.freshWindowMs ? 'STALE' : 'UNKNOWN';
  } else if (ageMs <= cfg.freshWindowMs) {
    freshness = 'FRESH';
  } else {
    freshness = 'STALE';
  }

  // Immediately strip verified & walk-in flags when expired or clinic not open
  const effectiveOnSite = isExpired ? 'UNCONFIRMED' : avail.on_site_status;
  const doctorVerifiedOnSite =
    clinicOpen &&
    avail.shift_status === 'ON_SHIFT' &&
    effectiveOnSite === 'ON_SITE_VERIFIED' &&
    !isExpired;

  const effectiveWalkIn =
    !clinicOpen || isExpired || effectiveOnSite !== 'ON_SITE_VERIFIED'
      ? 'NOT_ACCEPTING'
      : avail.walk_in_status;

  const hasCapacity =
    avail.walk_in_capacity_remaining === null ||
    avail.walk_in_capacity_remaining === undefined ||
    avail.walk_in_capacity_remaining > 0;

  const acceptingWalkInsNow =
    doctorVerifiedOnSite && effectiveWalkIn === 'ACCEPTING_WALK_INS' && hasCapacity;

  return {
    clinicStatus,
    clinicOpen,
    shiftStatus: avail.shift_status,
    onSiteStatus: effectiveOnSite,
    walkInStatus: effectiveWalkIn,
    walkInCapacityRemaining: avail.walk_in_capacity_remaining ?? null,
    freshness,
    doctorVerifiedOnSite,
    acceptingWalkInsNow,
    needsRefresh: avail.shift_status === 'ON_SHIFT' && (freshness === 'STALE' || freshness === 'UNKNOWN'),
    lastUpdatedAt: avail.last_updated_at,
    minutesSinceUpdate: avail.last_updated_at ? Math.max(0, Math.floor(ageMs / 60000)) : null,
    verificationMethod: isExpired ? 'NONE' : avail.verification_method,
    verifiedBy: isExpired ? null : avail.verified_by,
    verificationExpiry: avail.verification_expiry,
    expiresAt: avail.expires_at,
  };
}

function evaluateQueueWait(clinic, now = Date.now(), cfg = DEFAULT_CONFIG) {
  if (
    !clinic ||
    clinic.queue_wait_minutes === null ||
    clinic.queue_wait_minutes === undefined ||
    !clinic.queue_updated_at
  ) {
    return { available: false, minutes: null, updatedAt: null };
  }
  if (now - clinic.queue_updated_at > cfg.queueFreshnessMs) {
    return { available: false, minutes: null, updatedAt: clinic.queue_updated_at };
  }
  return {
    available: true,
    minutes: clinic.queue_wait_minutes,
    updatedAt: clinic.queue_updated_at,
  };
}

module.exports = {
  DEFAULT_CONFIG,
  distanceMeters,
  evaluateAvailability,
  evaluateQueueWait,
};
