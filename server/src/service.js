'use strict';

const crypto = require('node:crypto');
const { hashPassword, verifyPassword, hashToken } = require('./auth');
const { DEFAULT_CONFIG, distanceMeters, evaluateAvailability, evaluateQueueWait } = require('./trust');
const {
  isValidLanguageTag,
  isRtlLanguage,
  isValidCurrency,
  getCurrencyExponent,
  minorToDecimalString,
  majorToMinorUnits,
  normalizePhoneE164,
  isValidEmail,
  isValidTimezone,
  getLocalClockParts,
  isWithinClinicHours,
} = require('./intl');

class ApiError extends Error {
  constructor(status, code, message) {
    super(message);
    this.status = status;
    this.code = code;
  }
}

const VALID_SPECIALTIES = new Set([
  'therapist',
  'neurologist',
  'cardiologist',
  'pediatrician',
  'orthopedist',
  'gynecologist',
  'gastroenterologist',
  'dermatologist',
  'dentist',
  'ophthalmologist',
]);

const REQUEST_RESPONSE_TTL_MS = 15 * 60 * 1000;
const PASS_GRACE_AFTER_WINDOW_MS = 30 * 60 * 1000;

function safeJsonParse(raw, fallback) {
  try {
    return JSON.parse(raw);
  } catch (_) {
    return fallback;
  }
}

function generateConfirmationRef() {
  const chars = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';
  let out = 'DT-';
  const bytes = crypto.randomBytes(5);
  for (let i = 0; i < 5; i++) out += chars[bytes[i] % chars.length];
  return out;
}

function generateClinicCode() {
  return String(crypto.randomInt(100000, 1000000));
}

function createService(db, eventHub, options = {}) {
  const config = { ...DEFAULT_CONFIG, ...(options.trustConfig || {}) };
  const getNow = options.now || (() => Date.now());
  const requestTtlMs = options.requestTtlMs || REQUEST_RESPONSE_TTL_MS;

  // ------------------------------------------------------------------ helpers

  async function isDemoEnvironment() {
    const row = await db.queryOne("SELECT COUNT(*) AS c FROM clinics WHERE data_source = 'DEMO'");
    return row ? Number(row.c) > 0 : false;
  }

  async function getAuthorizedClinicIds(userRow, runner = db) {
    if (!userRow || userRow.role !== 'CLINIC_ADMIN') return [];
    const rows = await runner.queryAll(
      'SELECT clinic_id FROM clinic_admin_memberships WHERE user_id = ?',
      [userRow.id]
    );
    const set = new Set(rows.map((r) => r.clinic_id));
    if (userRow.clinic_id) set.add(userRow.clinic_id);
    return Array.from(set);
  }

  async function sanitizeUser(u, runner = db) {
    if (!u) return null;
    const clinicIds = u.role === 'CLINIC_ADMIN' ? await getAuthorizedClinicIds(u, runner) : [];
    return {
      id: u.id,
      role: u.role,
      fullName: u.full_name,
      username: u.username,
      email: u.email || null,
      phone: u.phone_e164 || u.phone || '',
      phoneE164: u.phone_e164 || null,
      phoneCountryCode: u.phone_country_code || null,
      phoneVerified: Boolean(u.phone_verified),
      countryCode: u.country_code || null,
      preferredLanguage: u.preferred_language,
      isRtl: isRtlLanguage(u.preferred_language),
      clinicId: u.clinic_id || clinicIds[0] || null,
      clinicIds,
      accountStatus: u.account_status,
      dataSource: u.data_source,
    };
  }

  function formatClinic(c, includeQr = false, now = getNow()) {
    const queue = evaluateQueueWait(c, now, config);
    const hours = safeJsonParse(c.opening_hours_json, {});
    const tz = isValidTimezone(c.timezone) ? c.timezone : 'UTC';
    const sched = isWithinClinicHours(hours, tz, now);

    const out = {
      id: c.id,
      name: c.name,
      countryCode: c.country_code || 'UZ',
      regionName: c.region_name || null,
      city: c.city,
      district: c.district || null,
      locationId: c.location_id || null,
      address: c.address,
      latitude: Number(c.latitude),
      longitude: Number(c.longitude),
      timezone: tz,
      currencyCode: c.currency_code || 'USD',
      contactPhone: c.contact_phone,
      verifiedStatus: c.verified_status,
      clinicStatus: c.clinic_status,
      openingHours: hours,
      localClock: sched.localClock,
      withinScheduledHours: sched.withinHours,
      accessibility: safeJsonParse(c.accessibility_json, []),
      queueWaitAvailable: queue.available,
      queueWaitMinutes: queue.minutes,
      queueUpdatedAt: queue.updatedAt,
      dataSource: c.data_source,
      updatedAt: Number(c.updated_at),
    };
    if (includeQr) {
      const qrActive = Boolean(c.active_qr_code && c.qr_expires_at && Number(c.qr_expires_at) > now);
      out.qrVerification = {
        active: qrActive,
        code: qrActive ? c.active_qr_code : null,
        qrPayload: qrActive ? `DOCTORTOP:CHECKIN:${c.id}:${c.active_qr_code}` : null,
        expiresAt: qrActive ? Number(c.qr_expires_at) : null,
        remainingSeconds: qrActive ? Math.max(0, Math.floor((Number(c.qr_expires_at) - now) / 1000)) : 0,
      };
    }
    return out;
  }

  async function getDoctorCredentialsPublic(doctorId, now = getNow()) {
    const rows = await db.queryAll(
      `SELECT id, issuing_country_code, licensing_authority, credential_reference,
              verification_method, verification_status, verified_at, expires_at
       FROM doctor_credentials
       WHERE doctor_id = ?
       ORDER BY updated_at DESC`,
      [doctorId]
    );
    return rows.map((r) => {
      const exp = r.expires_at ? Number(r.expires_at) : null;
      const expired = exp && now >= exp && r.verification_status === 'VERIFIED';
      return {
        id: r.id,
        issuingCountryCode: r.issuing_country_code,
        licensingAuthority: r.licensing_authority,
        credentialReference: r.credential_reference,
        verificationMethod: r.verification_method,
        verificationStatus: expired ? 'EXPIRED' : r.verification_status,
        officialRegistryVerified: false, // Honest disclosure: no live government registry API integrated
        verifiedAt: r.verified_at ? Number(r.verified_at) : null,
        expiresAt: exp,
      };
    });
  }

  function formatDoctorRow(row, now = getNow(), userLat = null, userLng = null) {
    const clinic = {
      id: row.clinic_id,
      name: row.clinic_name,
      country_code: row.clinic_country_code,
      region_name: row.clinic_region_name,
      city: row.clinic_city,
      district: row.clinic_district,
      location_id: row.clinic_location_id,
      address: row.clinic_address,
      latitude: Number(row.clinic_lat),
      longitude: Number(row.clinic_lng),
      timezone: row.clinic_timezone,
      currency_code: row.clinic_currency_code,
      contact_phone: row.clinic_phone,
      verified_status: row.clinic_verified_status,
      clinic_status: row.clinic_status,
      opening_hours_json: row.clinic_opening_hours,
      accessibility_json: row.clinic_accessibility,
      queue_wait_minutes: row.clinic_queue_wait,
      queue_updated_at: row.clinic_queue_updated ? Number(row.clinic_queue_updated) : null,
      data_source: row.clinic_data_source,
      updated_at: Number(row.clinic_updated_at),
    };
    const avail = {
      shift_status: row.shift_status,
      on_site_status: row.on_site_status,
      walk_in_status: row.walk_in_status,
      walk_in_capacity_remaining: row.walk_in_capacity_remaining,
      last_updated_at: Number(row.avail_last_updated_at || 0),
      verification_method: row.verification_method,
      verified_by: row.verified_by,
      verification_expiry: Number(row.verification_expiry || 0),
      expires_at: Number(row.avail_expires_at || 0),
    };
    const trust = evaluateAvailability(avail, clinic, now, config);
    const queue = evaluateQueueWait(clinic, now, config);
    const distKm =
      userLat !== null && userLng !== null
        ? Number((distanceMeters(userLat, userLng, clinic.latitude, clinic.longitude) / 1000).toFixed(2))
        : null;

    const currencyCode = row.currency_code || clinic.currency_code || 'USD';
    const rawFee = row.consultation_fee_minor ?? row.consultation_fee_uzs ?? null;
    const feeMinor = rawFee !== null && rawFee !== undefined ? Number(rawFee) : null;
    const feeVerified = Boolean(row.fee_verified) && feeMinor !== null;
    const qualMap = safeJsonParse(row.qualifications_i18n_json, {});
    if (row.qualifications_uz && !qualMap.uz) qualMap.uz = row.qualifications_uz;
    if (row.qualifications_ru && !qualMap.ru) qualMap.ru = row.qualifications_ru;
    if (row.qualifications_en && !qualMap.en) qualMap.en = row.qualifications_en;

    const revCount = Number(row.review_count || 0);
    return {
      id: row.id,
      clinicId: row.clinic_id,
      fullName: row.full_name,
      specialty: row.specialty,
      qualificationStatus: row.qualification_status,
      officialRegistryVerified: false,
      qualifications: qualMap,
      experienceYears: row.experience_years,
      languages: safeJsonParse(row.languages_json, ['en']),
      services: safeJsonParse(row.services_json, []),
      profileImage: row.profile_image,
      consultationFee: feeVerified
        ? {
            minorUnits: feeMinor,
            decimalString: minorToDecimalString(feeMinor, currencyCode),
            currencyCode,
            exponent: getCurrencyExponent(currencyCode),
            verified: true,
          }
        : null,
      consultationFeeUzs: feeVerified && currencyCode === 'UZS' ? feeMinor : null,
      feeVerified,
      workingSchedule: safeJsonParse(row.working_schedule_json, {}),
      accountStatus: row.account_status,
      dataSource: row.data_source,
      distanceKm: distKm,
      clinic: formatClinic(clinic, false, now),
      availability: trust,
      queueWaitAvailable: queue.available,
      queueWaitMinutes: queue.minutes,
      reviewSummary: {
        averageStars: revCount > 0 ? Number(Number(row.avg_stars).toFixed(1)) : null,
        count: revCount,
      },
    };
  }

  function baseDoctorQuery(whereClause = '1=1') {
    return `
      SELECT
        d.*,
        c.name AS clinic_name, c.country_code AS clinic_country_code,
        c.region_name AS clinic_region_name, c.city AS clinic_city, c.district AS clinic_district,
        c.location_id AS clinic_location_id, c.address AS clinic_address,
        c.latitude AS clinic_lat, c.longitude AS clinic_lng,
        c.timezone AS clinic_timezone, c.currency_code AS clinic_currency_code,
        c.contact_phone AS clinic_phone, c.verified_status AS clinic_verified_status,
        c.clinic_status AS clinic_status, c.opening_hours_json AS clinic_opening_hours,
        c.accessibility_json AS clinic_accessibility, c.queue_wait_minutes AS clinic_queue_wait,
        c.queue_updated_at AS clinic_queue_updated, c.data_source AS clinic_data_source,
        c.updated_at AS clinic_updated_at,
        a.shift_status, a.on_site_status, a.walk_in_status, a.walk_in_capacity_remaining,
        a.last_updated_at AS avail_last_updated_at, a.verification_method, a.verified_by,
        a.verification_expiry, a.expires_at AS avail_expires_at,
        (SELECT COUNT(*) FROM reviews r WHERE r.doctor_id = d.id) AS review_count,
        (SELECT AVG(r.stars) FROM reviews r WHERE r.doctor_id = d.id) AS avg_stars
      FROM doctors d
      JOIN clinics c ON c.id = d.clinic_id
      LEFT JOIN doctor_availability a ON a.doctor_id = d.id
      WHERE ${whereClause}
    `;
  }

  function formatVisitRow(row, now = getNow()) {
    const queue = evaluateQueueWait(
      {
        queue_wait_minutes: row.clinic_queue_wait,
        queue_updated_at: row.clinic_queue_updated ? Number(row.clinic_queue_updated) : null,
      },
      now,
      config
    );
    const hasPass = row.status === 'ACCEPTED' || row.status === 'ARRIVED';
    const tz = isValidTimezone(row.clinic_timezone) ? row.clinic_timezone : 'UTC';
    const reqStart = Number(row.requested_arrival_start);
    const reqEnd = Number(row.requested_arrival_end);
    const accStart = row.accepted_arrival_start ? Number(row.accepted_arrival_start) : null;
    const accEnd = row.accepted_arrival_end ? Number(row.accepted_arrival_end) : null;
    const expAt = Number(row.expires_at);

    const winStart = accStart || reqStart;
    const winEnd = accEnd || reqEnd;
    const startClock = getLocalClockParts(winStart, tz);
    const endClock = getLocalClockParts(winEnd, tz);
    const expClock = getLocalClockParts(expAt, tz);

    return {
      id: row.id,
      confirmationRef: row.confirmation_ref,
      patientId: row.patient_id,
      patientName: row.patient_name,
      doctorId: row.doctor_id,
      doctorName: row.doctor_name,
      doctorSpecialty: row.doctor_specialty,
      clinicId: row.clinic_id,
      clinicName: row.clinic_name,
      clinicAddress: row.clinic_address,
      clinicPhone: row.clinic_phone,
      clinicLatitude: Number(row.clinic_lat),
      clinicLongitude: Number(row.clinic_lng),
      clinicTimezone: tz,
      clinicCountryCode: row.clinic_country_code || 'UZ',
      requestedArrivalStart: reqStart,
      requestedArrivalEnd: reqEnd,
      status: row.status,
      responseMessage: row.response_message,
      acceptedArrivalStart: accStart,
      acceptedArrivalEnd: accEnd,
      clinicLocalWindow: `${startClock.formattedTime} – ${endClock.formattedTime} (${startClock.tzName})`,
      clinicLocalExpiry: `${expClock.formattedTime} (${expClock.tzName})`,
      respondedBy: row.responded_by,
      respondedAt: row.responded_at ? Number(row.responded_at) : null,
      expiresAt: expAt,
      createdAt: Number(row.created_at),
      updatedAt: Number(row.updated_at),
      queueWaitAvailable: queue.available,
      queueWaitMinutes: queue.minutes,
      visitPassQrPayload: hasPass ? `DOCTORTOP:VISIT:${row.confirmation_ref}` : null,
      disclaimerCode: 'CONFIRMATION_NOT_CLINICAL_GUARANTEE',
    };
  }

  async function getVisitByIdRaw(visitId, runner = db) {
    return runner.queryOne(
      `SELECT
        v.*,
        p.full_name AS patient_name,
        d.full_name AS doctor_name, d.specialty AS doctor_specialty,
        c.name AS clinic_name, c.address AS clinic_address, c.contact_phone AS clinic_phone,
        c.latitude AS clinic_lat, c.longitude AS clinic_lng,
        c.timezone AS clinic_timezone, c.country_code AS clinic_country_code,
        c.queue_wait_minutes AS clinic_queue_wait, c.queue_updated_at AS clinic_queue_updated
      FROM visit_requests v
      JOIN users p ON p.id = v.patient_id
      JOIN doctors d ON d.id = v.doctor_id
      JOIN clinics c ON c.id = v.clinic_id
      WHERE v.id = ?`,
      [visitId]
    );
  }

  async function logVisitEvent(runner, visitRequestId, actorId, eventType, metadata = {}, now = getNow()) {
    await runner.execute(
      `INSERT INTO visit_events (id, visit_request_id, actor_id, event_type, metadata_json, timestamp)
       VALUES (?, ?, ?, ?, ?, ?)`,
      [crypto.randomUUID(), visitRequestId, actorId || null, eventType, JSON.stringify(metadata), now]
    );
  }

  async function logVerificationEvent(runner, clinicId, doctorId, type, verifiedBy, result, notes = '', now = getNow()) {
    await runner.execute(
      `INSERT INTO clinic_verification_events (id, clinic_id, doctor_id, verification_type, verified_by, result, notes, timestamp)
       VALUES (?, ?, ?, ?, ?, ?, ?, ?)`,
      [crypto.randomUUID(), clinicId, doctorId, type, verifiedBy || null, result, notes, now]
    );
  }

  /**
   * Invalidates ALL active visit requests (PENDING, ALTERNATIVE_TIME, and ACCEPTED)
   * when a doctor goes offline / is marked absent / is suspended, or when a clinic closes.
   * Restores reserved walk-in capacity for cancelled ACCEPTED requests.
   */
  async function invalidateActiveVisits(tx, { doctorId = null, clinicId = null, actorId, eventType, pendingMessage, acceptedMessage, now }) {
    const where = doctorId ? 'doctor_id = ?' : 'clinic_id = ?';
    const param = doctorId || clinicId;
    const active = await tx.queryAll(
      `SELECT id, status, doctor_id FROM visit_requests
       WHERE ${where} AND status IN ('PENDING', 'ALTERNATIVE_TIME', 'ACCEPTED')`,
      [param]
    );

    const affectedIds = [];
    for (const v of active) {
      if (v.status === 'ACCEPTED') {
        await tx.execute(
          `UPDATE visit_requests
           SET status = 'CANCELLED', response_message = ?, responded_by = ?, updated_at = ?
           WHERE id = ?`,
          [acceptedMessage, actorId || null, now, v.id]
        );
        await tx.execute(
          `UPDATE doctor_availability
           SET walk_in_capacity_remaining = walk_in_capacity_remaining + 1
           WHERE doctor_id = ? AND walk_in_capacity_remaining IS NOT NULL`,
          [v.doctor_id]
        );
      } else {
        await tx.execute(
          `UPDATE visit_requests
           SET status = 'UNAVAILABLE', response_message = ?, responded_by = ?, responded_at = ?, updated_at = ?
           WHERE id = ?`,
          [pendingMessage, actorId || null, now, now, v.id]
        );
      }
      await logVisitEvent(tx, v.id, actorId, eventType, { previousStatus: v.status }, now);
      affectedIds.push(v.id);
    }
    return affectedIds;
  }

  function hasClinicScope(actor, clinicId) {
    if (actor.role === 'SUPER_ADMIN') return true;
    if (actor.role !== 'CLINIC_ADMIN') return false;
    if (Array.isArray(actor.clinicIds) && actor.clinicIds.includes(clinicId)) return true;
    return actor.clinicId === clinicId;
  }

  function assertClinicScope(actor, clinicId) {
    if (!hasClinicScope(actor, clinicId)) {
      throw new ApiError(403, 'FORBIDDEN_CLINIC_SCOPE', 'You are only authorized to manage your assigned clinic(s).');
    }
  }

  // ------------------------------------------------------------------ global geography & emergency

  async function getGeoCatalog() {
    const countries = (await db.queryAll('SELECT * FROM countries WHERE active = 1 ORDER BY code ASC')).map((c) => ({
      code: c.code,
      name: safeJsonParse(c.name_i18n_json, { en: c.code }),
      callingCode: c.calling_code,
      defaultCurrency: c.default_currency,
      defaultTimezone: c.default_timezone,
      defaultLanguage: c.default_language,
      adminDivisionLabel: c.admin_division_label || null,
      hasDistricts: Boolean(c.has_districts),
      dataResidencyRegion: c.data_residency_region,
    }));

    const locations = (await db.queryAll('SELECT * FROM locations ORDER BY is_default_demo DESC, country_code ASC, city_name ASC')).map((l) => ({
      id: l.id,
      countryCode: l.country_code,
      regionName: l.region_name || null,
      cityName: l.city_name,
      districtName: l.district_name || null,
      latitude: Number(l.latitude),
      longitude: Number(l.longitude),
      timezone: l.timezone,
      isDefaultDemo: Boolean(l.is_default_demo),
    }));

    const emergencyContacts = (await db.queryAll('SELECT * FROM emergency_contacts ORDER BY country_code ASC, category ASC')).map((e) => ({
      id: e.id,
      countryCode: e.country_code,
      regionName: e.region_name || null,
      category: e.category,
      phoneNumber: e.phone_number,
      instructions: safeJsonParse(e.instructions_i18n_json, {}),
      sourceName: e.source_name,
      verifiedAt: e.verified_at,
      verificationStatus: e.verification_status,
    }));

    const defLoc = locations.find((l) => l.isDefaultDemo) || locations[0] || null;
    return {
      demoMode: await isDemoEnvironment(),
      defaultDemoLocationId: defLoc ? defLoc.id : null,
      supportedLanguages: [
        { code: 'en', label: 'English', rtl: false },
        { code: 'uz', label: "O'zbekcha", rtl: false },
        { code: 'ru', label: 'Русский', rtl: false },
      ],
      countries,
      locations,
      emergencyContacts,
    };
  }

  async function getEmergencyInfo(countryCode, regionName = null) {
    const cc = String(countryCode || '').trim().toUpperCase();
    if (!cc || cc.length !== 2) {
      return {
        countryCode: cc || null,
        available: false,
        contacts: [],
        fallbackNotice: {
          en: 'Verified local emergency numbers are not configured for this location. Dial your local emergency service immediately.',
          uz: "Ushbu hudud uchun tasdiqlangan favqulodda raqam sozlanmagan. Mahalliy tez yordam xizmatiga darhol qo'ng'iroq qiling.",
          ru: 'Проверенные экстренные номера для этого региона не настроены. Немедленно позвоните в местную службу экстренной помощи.',
        },
      };
    }

    const rows = await db.queryAll(
      `SELECT * FROM emergency_contacts
       WHERE country_code = ? AND verification_status = 'VERIFIED_PUBLIC_SOURCE'
         AND (region_name IS NULL OR LOWER(region_name) = LOWER(?))
       ORDER BY CASE WHEN region_name IS NOT NULL THEN 0 ELSE 1 END,
                CASE WHEN category = 'AMBULANCE' THEN 0 ELSE 1 END`,
      [cc, regionName || '']
    );

    if (!rows.length) {
      return {
        countryCode: cc,
        available: false,
        contacts: [],
        fallbackNotice: {
          en: `No verified emergency number is stored for country code ${cc}. Contact your local emergency dispatch immediately.`,
          uz: `${cc} mamlakati uchun tasdiqlangan tez yordam raqami kiritilmagan. Mahalliy favqulodda xizmatga darhol murojaat qiling.`,
          ru: `Для страны ${cc} нет проверенного экстренного номера. Немедленно свяжитесь с местной экстренной службой.`,
        },
      };
    }

    return {
      countryCode: cc,
      available: true,
      contacts: rows.map((e) => ({
        id: e.id,
        countryCode: e.country_code,
        regionName: e.region_name || null,
        category: e.category,
        phoneNumber: e.phone_number,
        instructions: safeJsonParse(e.instructions_i18n_json, {}),
        sourceName: e.source_name,
        verifiedAt: e.verified_at,
        verificationStatus: e.verification_status,
      })),
      fallbackNotice: null,
    };
  }

  // ------------------------------------------------------------------ sweeps

  async function sweepExpirations(now = getNow()) {
    const expiredVisits = [];
    await db.transaction(async (tx) => {
      const overdue = await tx.queryAll(
        `SELECT id, status, doctor_id FROM visit_requests
         WHERE status IN ('PENDING', 'ALTERNATIVE_TIME', 'ACCEPTED') AND expires_at <= ?`,
        [now]
      );

      for (const v of overdue) {
        await tx.execute(`UPDATE visit_requests SET status = 'EXPIRED', updated_at = ? WHERE id = ?`, [now, v.id]);
        await logVisitEvent(tx, v.id, null, 'EXPIRED', { previousStatus: v.status }, now);
        if (v.status === 'ACCEPTED') {
          await tx.execute(
            `UPDATE doctor_availability
             SET walk_in_capacity_remaining = walk_in_capacity_remaining + 1
             WHERE doctor_id = ? AND walk_in_capacity_remaining IS NOT NULL`,
            [v.doctor_id]
          );
        }
        expiredVisits.push(v.id);
      }
    });

    for (const id of expiredVisits) {
      const row = await getVisitByIdRaw(id);
      if (row) eventHub.broadcastVisit(formatVisitRow(row, now));
    }
    return expiredVisits.length;
  }

  // ------------------------------------------------------------------ auth

  async function registerPatient({ fullName, username, email = null, password, phone = '', countryCode = null, preferredLanguage = 'en' }) {
    const cleanName = String(fullName || '').trim();
    const cleanUser = String(username || '').trim();
    const cleanEmail = email ? String(email).trim().toLowerCase() : null;
    const cleanPass = String(password || '');
    const cleanCountry = countryCode ? String(countryCode).trim().toUpperCase() : null;
    const lang = isValidLanguageTag(preferredLanguage) ? preferredLanguage.trim() : 'en';

    if (!cleanName || !cleanUser || !cleanPass) {
      throw new ApiError(400, 'VALIDATION_ERROR', 'Full name, username, and password are required.');
    }
    if (cleanUser.length < 3 || cleanUser.length > 64 || !/^[a-zA-Z0-9._-]+$/.test(cleanUser)) {
      throw new ApiError(400, 'VALIDATION_ERROR', 'Username must be 3–64 characters using letters, numbers, dots, hyphens, or underscores.');
    }
    if (cleanEmail && !isValidEmail(cleanEmail)) {
      throw new ApiError(400, 'INVALID_EMAIL', 'Please provide a valid email address.');
    }
    if (cleanPass.length < 8) {
      throw new ApiError(400, 'WEAK_PASSWORD', 'Password must be at least 8 characters long.');
    }

    let phoneE164 = null;
    let phoneCountry = cleanCountry;
    const rawPhone = String(phone || '').trim();
    if (rawPhone) {
      const parsed = normalizePhoneE164(rawPhone, cleanCountry);
      if (!parsed.valid) {
        throw new ApiError(400, 'INVALID_PHONE', 'Phone number must be valid E.164 international format (e.g. +998901234567 or +4930123456).');
      }
      phoneE164 = parsed.e164;
      phoneCountry = parsed.countryCode || cleanCountry;
    }

    const existsUser = await db.queryOne('SELECT id FROM users WHERE LOWER(username) = LOWER(?)', [cleanUser]);
    const existsEmail = cleanEmail
      ? await db.queryOne('SELECT id FROM users WHERE LOWER(email) = LOWER(?)', [cleanEmail])
      : null;
    if (existsUser || existsEmail) {
      throw new ApiError(409, 'ACCOUNT_ALREADY_EXISTS', 'An account with those credentials already exists.');
    }

    const now = getNow();
    const id = crypto.randomUUID();
    const { hash, salt } = hashPassword(cleanPass);

    // Ordinary public registration ALWAYS creates role = 'PATIENT' — never doctor or admin
    await db.execute(
      `INSERT INTO users (
        id, role, full_name, username, email, phone, phone_e164, phone_country_code, phone_verified,
        country_code, password_hash, password_salt, preferred_language, clinic_id, account_status,
        data_source, created_at, updated_at
      ) VALUES (?, 'PATIENT', ?, ?, ?, ?, ?, ?, 0, ?, ?, ?, ?, NULL, 'ACTIVE', 'USER_PROVIDED', ?, ?)`,
      [id, cleanName, cleanUser, cleanEmail, phoneE164 || '', phoneE164, phoneCountry, cleanCountry, hash, salt, lang, now, now]
    );

    return sanitizeUser(await db.queryOne('SELECT * FROM users WHERE id = ?', [id]));
  }

  async function login({ username, identifier, password }) {
    const loginId = String(identifier || username || '').trim();
    const cleanPass = String(password || '');
    if (!loginId || !cleanPass) {
      throw new ApiError(400, 'VALIDATION_ERROR', 'Username/email and password are required.');
    }
    const user = await db.queryOne(
      'SELECT * FROM users WHERE LOWER(username) = LOWER(?) OR LOWER(email) = LOWER(?) LIMIT 1',
      [loginId, loginId]
    );
    if (!user || !verifyPassword(cleanPass, user.password_salt, user.password_hash)) {
      throw new ApiError(401, 'INVALID_CREDENTIALS', 'Invalid credentials.');
    }
    if (user.account_status !== 'ACTIVE') {
      throw new ApiError(403, 'ACCOUNT_SUSPENDED', 'This account is suspended. Contact your clinic administrator.');
    }
    return sanitizeUser(user);
  }

  async function getUserById(userId) {
    return sanitizeUser(await db.queryOne('SELECT * FROM users WHERE id = ?', [userId]));
  }

  async function updateOwnProfile(actor, { fullName, email, phone, countryCode, preferredLanguage }) {
    const now = getNow();
    const current = await db.queryOne('SELECT * FROM users WHERE id = ?', [actor.id]);
    if (!current) throw new ApiError(404, 'USER_NOT_FOUND', 'User not found.');
    const nextName = fullName !== undefined ? String(fullName).trim() : current.full_name;
    if (!nextName) throw new ApiError(400, 'VALIDATION_ERROR', 'Full name cannot be empty.');

    const nextCountry = countryCode !== undefined ? (countryCode ? String(countryCode).trim().toUpperCase() : null) : current.country_code;
    const nextLang = preferredLanguage && isValidLanguageTag(preferredLanguage) ? preferredLanguage.trim() : current.preferred_language;

    let nextEmail = current.email;
    if (email !== undefined) {
      const ce = email ? String(email).trim().toLowerCase() : null;
      if (ce && !isValidEmail(ce)) throw new ApiError(400, 'INVALID_EMAIL', 'Invalid email address.');
      nextEmail = ce;
    }

    let nextPhoneE164 = current.phone_e164;
    let nextPhoneCountry = current.phone_country_code;
    if (phone !== undefined) {
      const rp = String(phone || '').trim();
      if (!rp) {
        nextPhoneE164 = null;
        nextPhoneCountry = null;
      } else {
        const parsed = normalizePhoneE164(rp, nextCountry);
        if (!parsed.valid) {
          throw new ApiError(400, 'INVALID_PHONE', 'Phone number must be valid international E.164 format.');
        }
        nextPhoneE164 = parsed.e164;
        nextPhoneCountry = parsed.countryCode || nextCountry;
      }
    }

    await db.execute(
      `UPDATE users
       SET full_name = ?, email = ?, phone = ?, phone_e164 = ?, phone_country_code = ?,
           country_code = ?, preferred_language = ?, updated_at = ?
       WHERE id = ?`,
      [nextName, nextEmail, nextPhoneE164 || '', nextPhoneE164, nextPhoneCountry, nextCountry, nextLang, now, actor.id]
    );
    return getUserById(actor.id);
  }

  // ------------------------------------------------------------------ clinics & doctors

  async function listClinics(filters = {}, actor = null) {
    const now = getNow();
    await sweepExpirations(now);
    const rows = await db.queryAll('SELECT * FROM clinics ORDER BY country_code ASC, city ASC, name ASC');
    const userLat = filters.lat !== undefined && filters.lat !== '' ? Number(filters.lat) : null;
    const userLng = filters.lng !== undefined && filters.lng !== '' ? Number(filters.lng) : null;
    const validGeo = userLat !== null && userLng !== null && !Number.isNaN(userLat) && !Number.isNaN(userLng);

    const allDoctors = await db.queryAll(baseDoctorQuery("d.account_status = 'ACTIVE'"));
    const doctorsByClinic = new Map();
    for (const r of allDoctors) {
      const dto = formatDoctorRow(r, now, validGeo ? userLat : null, validGeo ? userLng : null);
      if (!doctorsByClinic.has(r.clinic_id)) doctorsByClinic.set(r.clinic_id, []);
      doctorsByClinic.get(r.clinic_id).push(dto);
    }

    return rows
      .filter((c) => {
        if (filters.countryCode && (c.country_code || '').toUpperCase() !== String(filters.countryCode).toUpperCase()) return false;
        if (filters.region && !(c.region_name || '').toLowerCase().includes(String(filters.region).toLowerCase())) return false;
        if (filters.city && !(c.city || '').toLowerCase().includes(String(filters.city).toLowerCase())) return false;
        if (filters.district && !(c.district || '').toLowerCase().includes(String(filters.district).toLowerCase())) return false;
        return true;
      })
      .map((c) => {
        const includeQr = actor ? hasClinicScope(actor, c.id) : false;
        const base = formatClinic(c, includeQr, now);
        const docs = doctorsByClinic.get(c.id) || [];
        base.totalDoctors = docs.length;
        base.verifiedOnSiteCount = docs.filter((d) => d.availability.doctorVerifiedOnSite).length;
        base.acceptingWalkInsCount = docs.filter((d) => d.availability.acceptingWalkInsNow).length;
        if (validGeo) {
          base.distanceKm = Number((distanceMeters(userLat, userLng, Number(c.latitude), Number(c.longitude)) / 1000).toFixed(2));
        }
        return base;
      })
      .sort((a, b) => (a.distanceKm ?? 99999) - (b.distanceKm ?? 99999));
  }

  async function listDoctors(filters = {}) {
    const now = getNow();
    await sweepExpirations(now);
    const userLat = filters.lat !== undefined && filters.lat !== '' ? Number(filters.lat) : null;
    const userLng = filters.lng !== undefined && filters.lng !== '' ? Number(filters.lng) : null;
    const validGeo = userLat !== null && userLng !== null && !Number.isNaN(userLat) && !Number.isNaN(userLng);

    const rows = await db.queryAll(baseDoctorQuery("d.account_status = 'ACTIVE'"));
    let list = rows.map((r) => formatDoctorRow(r, now, validGeo ? userLat : null, validGeo ? userLng : null));

    const q = String(filters.q || '').trim().toLowerCase();
    if (q) {
      list = list.filter(
        (d) =>
          d.fullName.toLowerCase().includes(q) ||
          d.specialty.toLowerCase().includes(q) ||
          d.clinic.name.toLowerCase().includes(q) ||
          d.clinic.city.toLowerCase().includes(q) ||
          (d.clinic.regionName || '').toLowerCase().includes(q) ||
          (d.clinic.district || '').toLowerCase().includes(q) ||
          d.clinic.address.toLowerCase().includes(q)
      );
    }
    if (filters.countryCode) {
      const cc = String(filters.countryCode).trim().toUpperCase();
      list = list.filter((d) => d.clinic.countryCode.toUpperCase() === cc);
    }
    if (filters.region) {
      const reg = String(filters.region).trim().toLowerCase();
      list = list.filter((d) => (d.clinic.regionName || '').toLowerCase().includes(reg));
    }
    if (filters.city) {
      const city = String(filters.city).trim().toLowerCase();
      list = list.filter((d) => d.clinic.city.toLowerCase().includes(city));
    }
    if (filters.district) {
      const dist = String(filters.district).trim().toLowerCase();
      list = list.filter((d) => (d.clinic.district || '').toLowerCase().includes(dist) || d.clinic.city.toLowerCase().includes(dist));
    }
    if (filters.specialty) {
      const specs = String(filters.specialty).split(',').map((s) => s.trim().toLowerCase()).filter(Boolean);
      if (specs.length) list = list.filter((d) => specs.includes(d.specialty.toLowerCase()));
    }
    if (filters.clinicId) list = list.filter((d) => d.clinicId === filters.clinicId);
    if (filters.language) {
      const lang = String(filters.language).trim().toLowerCase();
      list = list.filter((d) => d.languages.map((l) => l.toLowerCase()).includes(lang));
    }
    if (filters.accessibility) {
      const acc = String(filters.accessibility).trim().toLowerCase();
      list = list.filter((d) => d.clinic.accessibility.map((a) => a.toLowerCase()).includes(acc));
    }
    if (filters.maxDistanceKm !== undefined && filters.maxDistanceKm !== '') {
      const maxKm = Number(filters.maxDistanceKm);
      if (!Number.isNaN(maxKm)) list = list.filter((d) => d.distanceKm !== null && d.distanceKm <= maxKm);
    }
    if (filters.maxFeeMinor !== undefined && filters.maxFeeMinor !== '' && filters.currencyCode) {
      const maxMinor = Number(filters.maxFeeMinor);
      const cur = String(filters.currencyCode).toUpperCase();
      if (!Number.isNaN(maxMinor)) {
        list = list.filter((d) => d.consultationFee && d.consultationFee.currencyCode === cur && d.consultationFee.minorUnits <= maxMinor);
      }
    } else if (filters.maxFeeUzs !== undefined && filters.maxFeeUzs !== '') {
      const maxFee = Number(filters.maxFeeUzs);
      if (!Number.isNaN(maxFee)) {
        list = list.filter((d) => d.consultationFee && d.consultationFee.currencyCode === 'UZS' && d.consultationFee.minorUnits <= maxFee);
      }
    }
    if (filters.availableNow === 'true' || filters.availableNow === true) {
      list = list.filter((d) => d.availability.doctorVerifiedOnSite);
    }
    if (filters.acceptingWalkIns === 'true' || filters.acceptingWalkIns === true) {
      list = list.filter((d) => d.availability.acceptingWalkInsNow);
    }

    list.sort((a, b) => {
      const readyA = (a.availability.acceptingWalkInsNow ? 2 : 0) + (a.availability.doctorVerifiedOnSite ? 1 : 0);
      const readyB = (b.availability.acceptingWalkInsNow ? 2 : 0) + (b.availability.doctorVerifiedOnSite ? 1 : 0);
      if (readyB !== readyA) return readyB - readyA;
      const distA = a.distanceKm ?? 99999;
      const distB = b.distanceKm ?? 99999;
      if (distA !== distB) return distA - distB;
      return a.fullName.localeCompare(b.fullName);
    });

    return list;
  }

  async function getDoctorDetail(doctorId, lat = null, lng = null) {
    const now = getNow();
    await sweepExpirations(now);
    const row = await db.queryOne(baseDoctorQuery('d.id = ?'), [doctorId]);
    if (!row) throw new ApiError(404, 'DOCTOR_NOT_FOUND', 'Doctor not found.');
    const validGeo = lat !== null && lng !== null && !Number.isNaN(Number(lat)) && !Number.isNaN(Number(lng));
    const dto = formatDoctorRow(row, now, validGeo ? Number(lat) : null, validGeo ? Number(lng) : null);
    dto.credentials = await getDoctorCredentialsPublic(doctorId, now);
    dto.reviews = (
      await db.queryAll('SELECT id, author_name, stars, comment, created_at FROM reviews WHERE doctor_id = ? ORDER BY created_at DESC', [doctorId])
    ).map((r) => ({
      id: r.id,
      authorName: r.author_name,
      stars: r.stars,
      comment: r.comment,
      createdAt: Number(r.created_at),
      verifiedVisit: true,
    }));
    return dto;
  }

  // ------------------------------------------------------------------ doctor workflow

  async function getDoctorDashboard(actor) {
    if (actor.role !== 'DOCTOR') throw new ApiError(403, 'FORBIDDEN', 'Only doctors can access the doctor dashboard.');
    const now = getNow();
    await sweepExpirations(now);
    const doctor = await getDoctorDetail(actor.id);
    const requests = (
      await db.queryAll(
        `SELECT
          v.*, p.full_name AS patient_name,
          d.full_name AS doctor_name, d.specialty AS doctor_specialty,
          c.name AS clinic_name, c.address AS clinic_address, c.contact_phone AS clinic_phone,
          c.latitude AS clinic_lat, c.longitude AS clinic_lng,
          c.timezone AS clinic_timezone, c.country_code AS clinic_country_code,
          c.queue_wait_minutes AS clinic_queue_wait, c.queue_updated_at AS clinic_queue_updated
        FROM visit_requests v
        JOIN users p ON p.id = v.patient_id
        JOIN doctors d ON d.id = v.doctor_id
        JOIN clinics c ON c.id = v.clinic_id
        WHERE v.doctor_id = ?
        ORDER BY v.created_at DESC
        LIMIT 50`,
        [actor.id]
      )
    ).map((r) => formatVisitRow(r, now));

    const history = (
      await db.queryAll(
        `SELECT id, verification_type, verified_by, result, notes, timestamp
         FROM clinic_verification_events WHERE doctor_id = ? ORDER BY timestamp DESC LIMIT 20`,
        [actor.id]
      )
    ).map((e) => ({
      id: e.id,
      type: e.verification_type,
      verifiedBy: e.verified_by,
      result: e.result,
      notes: e.notes,
      timestamp: Number(e.timestamp),
    }));

    return {
      doctor,
      pendingRequests: requests.filter((r) => r.status === 'PENDING'),
      activeVisits: requests.filter((r) => r.status === 'ACCEPTED' || r.status === 'ALTERNATIVE_TIME' || r.status === 'ARRIVED'),
      recentRequests: requests,
      statusHistory: history,
    };
  }

  async function updateDoctorAvailability(actor, body) {
    if (actor.role !== 'DOCTOR') throw new ApiError(403, 'FORBIDDEN', 'Only doctors can update their own shift status.');
    const now = getNow();
    await sweepExpirations(now);

    const action = String(body.action || '').toUpperCase();
    const doc = await db.queryOne('SELECT * FROM doctors WHERE id = ?', [actor.id]);
    if (!doc) throw new ApiError(404, 'DOCTOR_NOT_FOUND', 'Doctor profile not found.');
    if (doc.account_status !== 'ACTIVE') throw new ApiError(403, 'ACCOUNT_SUSPENDED', 'Doctor account is suspended.');
    const clinic = await db.queryOne('SELECT * FROM clinics WHERE id = ?', [doc.clinic_id]);
    const current = await db.queryOne('SELECT * FROM doctor_availability WHERE doctor_id = ?', [actor.id]);
    const evalNow = evaluateAvailability(current, clinic, now, config);
    let affectedIds = [];

    await db.transaction(async (tx) => {
      const cap =
        body.walkInCapacity !== undefined && body.walkInCapacity !== null && body.walkInCapacity !== ''
          ? Math.max(0, Math.min(200, Number(body.walkInCapacity)))
          : current.walk_in_capacity_remaining;

      if (action === 'START_SHIFT') {
        await tx.execute(
          `UPDATE doctor_availability
           SET shift_status = 'ON_SHIFT', on_site_status = 'ON_SITE_UNCONFIRMED',
               walk_in_status = 'NOT_ACCEPTING', walk_in_capacity_remaining = ?,
               last_updated_at = ?, verification_method = 'SELF_REPORTED', verified_by = ?,
               verification_expiry = ?, expires_at = ?
           WHERE doctor_id = ?`,
          [cap, now, actor.id, now + config.verificationTtlMs, now + config.verificationTtlMs, actor.id]
        );
        await logVerificationEvent(tx, doc.clinic_id, actor.id, 'START_SHIFT', actor.id, 'INFO', 'Doctor started shift (awaiting on-site verification)', now);
      } else if (action === 'VERIFY_ONSITE') {
        if (current.shift_status !== 'ON_SHIFT') {
          throw new ApiError(409, 'SHIFT_NOT_STARTED', 'Start your shift before verifying on-site presence.');
        }
        let rawCode = String(body.clinicCode || '').trim();
        if (rawCode.startsWith('DOCTORTOP:CHECKIN:')) {
          const parts = rawCode.split(':');
          if (parts.length === 4) {
            if (parts[2] !== doc.clinic_id) {
              await logVerificationEvent(tx, doc.clinic_id, actor.id, 'QR_CHECKIN', actor.id, 'FAILED', 'Wrong clinic QR scanned', now);
              throw new ApiError(403, 'WRONG_CLINIC_QR', 'This QR code belongs to a different clinic.');
            }
            rawCode = parts[3];
          }
        }
        if (!rawCode) {
          throw new ApiError(400, 'CLINIC_CODE_REQUIRED', 'A clinic check-in code or QR scan is required. GPS alone cannot verify on-site attendance.');
        }
        if (!clinic.active_qr_token_hash || !clinic.qr_expires_at || Number(clinic.qr_expires_at) <= now) {
          await logVerificationEvent(tx, doc.clinic_id, actor.id, 'QR_CHECKIN', actor.id, 'FAILED', 'Clinic verification code expired', now);
          throw new ApiError(409, 'QR_EXPIRED', 'The clinic check-in code has expired. Ask your clinic administrator to refresh it.');
        }
        if (hashToken(`${doc.clinic_id}:${rawCode}`) !== clinic.active_qr_token_hash) {
          await logVerificationEvent(tx, doc.clinic_id, actor.id, 'QR_CHECKIN', actor.id, 'FAILED', 'Invalid clinic check-in code', now);
          throw new ApiError(403, 'INVALID_CLINIC_CODE', 'Invalid clinic check-in code.');
        }

        let method = 'QR_CHECKIN';
        let geoNote = 'Verified with clinic check-in code';
        if (body.latitude !== undefined && body.longitude !== undefined && body.latitude !== null && body.longitude !== null) {
          const lat = Number(body.latitude);
          const lng = Number(body.longitude);
          if (!Number.isNaN(lat) && !Number.isNaN(lng)) {
            const dist = distanceMeters(lat, lng, Number(clinic.latitude), Number(clinic.longitude));
            if (dist <= config.maxGeofenceMeters) {
              method = 'QR_AND_GEOFENCE';
              geoNote = `Verified with clinic code + geofence (${Math.round(dist)}m)`;
            } else {
              geoNote = `Verified with clinic code (geofence advisory: ${Math.round(dist)}m from clinic)`;
            }
          }
        }

        const expiry = now + config.verificationTtlMs;
        await tx.execute(
          `UPDATE doctor_availability
           SET on_site_status = 'ON_SITE_VERIFIED', last_updated_at = ?,
               verification_method = ?, verified_by = ?, verification_expiry = ?, expires_at = ?
           WHERE doctor_id = ?`,
          [now, method, actor.id, expiry, expiry, actor.id]
        );
        await logVerificationEvent(tx, doc.clinic_id, actor.id, method, actor.id, 'PASSED', geoNote, now);
      } else if (action === 'ACCEPT_WALK_INS') {
        if (clinic.clinic_status !== 'OPEN') {
          throw new ApiError(409, 'CLINIC_NOT_OPEN', 'Cannot accept walk-ins while the clinic status is not OPEN.');
        }
        if (!evalNow.doctorVerifiedOnSite) {
          throw new ApiError(409, 'ONSITE_VERIFICATION_REQUIRED', 'Complete on-site verification before accepting walk-in patients.');
        }
        await tx.execute(
          `UPDATE doctor_availability
           SET walk_in_status = 'ACCEPTING_WALK_INS', walk_in_capacity_remaining = ?, last_updated_at = ?
           WHERE doctor_id = ?`,
          [cap, now, actor.id]
        );
        await logVerificationEvent(tx, doc.clinic_id, actor.id, 'STATUS_CHANGE', actor.id, 'INFO', 'Accepting walk-in patients', now);
      } else if (action === 'PAUSE_WALK_INS' || action === 'MARK_BUSY' || action === 'TAKE_BREAK') {
        if (current.shift_status !== 'ON_SHIFT') {
          throw new ApiError(409, 'SHIFT_NOT_STARTED', 'Doctor is not currently on shift.');
        }
        const nextWalkIn = action === 'PAUSE_WALK_INS' ? 'NOT_ACCEPTING' : action === 'MARK_BUSY' ? 'BUSY' : 'ON_BREAK';
        await tx.execute(
          `UPDATE doctor_availability SET walk_in_status = ?, walk_in_capacity_remaining = ?, last_updated_at = ? WHERE doctor_id = ?`,
          [nextWalkIn, cap, now, actor.id]
        );
        await logVerificationEvent(tx, doc.clinic_id, actor.id, 'STATUS_CHANGE', actor.id, 'INFO', `Walk-in status set to ${nextWalkIn}`, now);
      } else if (action === 'END_SHIFT') {
        await tx.execute(
          `UPDATE doctor_availability
           SET shift_status = 'SHIFT_ENDED', on_site_status = 'UNCONFIRMED', walk_in_status = 'NOT_ACCEPTING',
               last_updated_at = ?, verification_method = 'NONE', verification_expiry = 0, expires_at = 0
           WHERE doctor_id = ?`,
          [now, actor.id]
        );
        await logVerificationEvent(tx, doc.clinic_id, actor.id, 'END_SHIFT', actor.id, 'INFO', 'Doctor ended shift', now);

        // Fix C: Update ALL active requests (PENDING, ALTERNATIVE_TIME, and ACCEPTED)
        affectedIds = await invalidateActiveVisits(tx, {
          doctorId: actor.id,
          actorId: actor.id,
          eventType: 'DOCTOR_OFFLINE',
          pendingMessage: 'Doctor ended their shift before confirming.',
          acceptedMessage: 'Visit pass cancelled because the doctor ended their shift. Please contact the clinic.',
          now,
        });
      } else {
        throw new ApiError(400, 'INVALID_ACTION', `Unsupported availability action: ${action}`);
      }
    });

    const updated = await getDoctorDetail(actor.id);
    eventHub.broadcastPublic('availability_updated', {
      doctorId: updated.id,
      clinicId: updated.clinicId,
      availability: updated.availability,
      ts: now,
    });
    for (const vid of affectedIds) {
      const vr = await getVisitByIdRaw(vid);
      if (vr) eventHub.broadcastVisit(formatVisitRow(vr, now));
    }
    return updated;
  }

  // ------------------------------------------------------------------ Go-Ready Confirmation

  async function createVisitRequest(actor, { doctorId, arrivalWindowMinutes = 30, requestedArrivalStart, requestedArrivalEnd }) {
    if (actor.role !== 'PATIENT') throw new ApiError(403, 'FORBIDDEN', 'Only patients can submit Go-Ready Confirmation requests.');
    const now = getNow();
    await sweepExpirations(now);

    if (!doctorId) throw new ApiError(400, 'VALIDATION_ERROR', 'doctorId is required.');
    const doc = await db.queryOne('SELECT * FROM doctors WHERE id = ?', [doctorId]);
    if (!doc || doc.account_status !== 'ACTIVE') throw new ApiError(404, 'DOCTOR_NOT_FOUND', 'Doctor not found or inactive.');
    const clinic = await db.queryOne('SELECT * FROM clinics WHERE id = ?', [doc.clinic_id]);
    const avail = await db.queryOne('SELECT * FROM doctor_availability WHERE doctor_id = ?', [doctorId]);
    const trust = evaluateAvailability(avail, clinic, now, config);

    if (!trust.clinicOpen) throw new ApiError(409, 'CLINIC_CLOSED', 'This clinic is not currently open.');
    if (!trust.doctorVerifiedOnSite) throw new ApiError(409, 'DOCTOR_NOT_VERIFIED_ONSITE', 'This doctor is not currently verified on-site.');
    if (!trust.acceptingWalkInsNow) throw new ApiError(409, 'NOT_ACCEPTING_WALK_INS', 'This doctor is not currently accepting walk-in requests.');

    const winMins = Math.max(15, Math.min(240, Number(arrivalWindowMinutes) || 30));
    const startMs = requestedArrivalStart ? Number(requestedArrivalStart) : now + 10 * 60 * 1000;
    const endMs = requestedArrivalEnd ? Number(requestedArrivalEnd) : startMs + winMins * 60 * 1000;
    if (Number.isNaN(startMs) || Number.isNaN(endMs) || endMs <= startMs) {
      throw new ApiError(400, 'INVALID_WINDOW', 'Invalid arrival time window.');
    }

    let createdId = null;
    await db.transaction(async (tx) => {
      const dup = await tx.queryOne(
        `SELECT id FROM visit_requests
         WHERE patient_id = ? AND doctor_id = ? AND status IN ('PENDING', 'ACCEPTED', 'ALTERNATIVE_TIME')`,
        [actor.id, doctorId]
      );
      if (dup) throw new ApiError(409, 'DUPLICATE_REQUEST', 'You already have an active confirmation request with this doctor.');

      createdId = crypto.randomUUID();
      const ref = generateConfirmationRef();
      const expiresAt = now + requestTtlMs;

      await tx.execute(
        `INSERT INTO visit_requests (
          id, confirmation_ref, patient_id, doctor_id, clinic_id,
          requested_arrival_start, requested_arrival_end,
          status, response_message, expires_at, created_at, updated_at
        ) VALUES (?, ?, ?, ?, ?, ?, ?, 'PENDING', '', ?, ?, ?)`,
        [createdId, ref, actor.id, doctorId, doc.clinic_id, startMs, endMs, expiresAt, now, now]
      );
      await logVisitEvent(tx, createdId, actor.id, 'CREATED', { startMs, endMs, confirmationRef: ref, clinicTimezone: clinic.timezone }, now);
    });

    const dto = formatVisitRow(await getVisitByIdRaw(createdId), now);
    eventHub.broadcastVisit(dto);
    return dto;
  }

  async function listVisitRequests(actor, filters = {}) {
    const now = getNow();
    await sweepExpirations(now);

    let where = '1=1';
    const params = [];

    if (actor.role === 'PATIENT') {
      where = 'v.patient_id = ?';
      params.push(actor.id);
    } else if (actor.role === 'DOCTOR') {
      where = 'v.doctor_id = ?';
      params.push(actor.id);
    } else if (actor.role === 'CLINIC_ADMIN') {
      const allowedIds = actor.clinicIds && actor.clinicIds.length ? actor.clinicIds : actor.clinicId ? [actor.clinicId] : [];
      if (!allowedIds.length) return [];
      if (filters.clinicId) {
        assertClinicScope(actor, filters.clinicId);
        where = 'v.clinic_id = ?';
        params.push(filters.clinicId);
      } else {
        where = `v.clinic_id IN (${allowedIds.map(() => '?').join(',')})`;
        params.push(...allowedIds);
      }
    } else if (actor.role === 'SUPER_ADMIN' && filters.clinicId) {
      where = 'v.clinic_id = ?';
      params.push(filters.clinicId);
    }

    if (filters.status) {
      where += ' AND v.status = ?';
      params.push(String(filters.status).toUpperCase());
    }

    const rows = await db.queryAll(
      `SELECT
        v.*, p.full_name AS patient_name,
        d.full_name AS doctor_name, d.specialty AS doctor_specialty,
        c.name AS clinic_name, c.address AS clinic_address, c.contact_phone AS clinic_phone,
        c.latitude AS clinic_lat, c.longitude AS clinic_lng,
        c.timezone AS clinic_timezone, c.country_code AS clinic_country_code,
        c.queue_wait_minutes AS clinic_queue_wait, c.queue_updated_at AS clinic_queue_updated
      FROM visit_requests v
      JOIN users p ON p.id = v.patient_id
      JOIN doctors d ON d.id = v.doctor_id
      JOIN clinics c ON c.id = v.clinic_id
      WHERE ${where}
      ORDER BY v.created_at DESC
      LIMIT 100`,
      params
    );

    return rows.map((r) => formatVisitRow(r, now));
  }

  async function getVisitRequest(actor, visitId) {
    const now = getNow();
    await sweepExpirations(now);
    const row = await getVisitByIdRaw(visitId);
    if (!row) throw new ApiError(404, 'VISIT_NOT_FOUND', 'Visit confirmation request not found.');

    const allowed =
      actor.role === 'SUPER_ADMIN' ||
      (actor.role === 'PATIENT' && row.patient_id === actor.id) ||
      (actor.role === 'DOCTOR' && row.doctor_id === actor.id) ||
      hasClinicScope(actor, row.clinic_id);
    if (!allowed) throw new ApiError(403, 'FORBIDDEN', 'You do not have permission to view this visit request.');

    const events = (
      await db.queryAll(
        'SELECT id, actor_id, event_type, metadata_json, timestamp FROM visit_events WHERE visit_request_id = ? ORDER BY timestamp ASC',
        [visitId]
      )
    ).map((e) => ({
      id: e.id,
      actorId: e.actor_id,
      eventType: e.event_type,
      metadata: safeJsonParse(e.metadata_json, {}),
      timestamp: Number(e.timestamp),
    }));

    return { ...formatVisitRow(row, now), events };
  }

  async function respondToVisitRequest(actor, visitId, body) {
    if (!['DOCTOR', 'CLINIC_ADMIN', 'SUPER_ADMIN'].includes(actor.role)) {
      throw new ApiError(403, 'FORBIDDEN', 'Only doctors or authorized clinic staff can respond to visit requests.');
    }
    const now = getNow();
    await sweepExpirations(now);

    const action = String(body.action || '').toUpperCase();
    const message = String(body.message || '').trim().slice(0, 300);

    let updatedRow = null;
    let availabilityChanged = false;
    let targetDoctorId = null;
    let targetClinicId = null;

    await db.transaction(async (tx) => {
      const v = await tx.queryOne('SELECT * FROM visit_requests WHERE id = ?', [visitId]);
      if (!v) throw new ApiError(404, 'VISIT_NOT_FOUND', 'Visit request not found.');
      if (actor.role === 'DOCTOR' && v.doctor_id !== actor.id) {
        throw new ApiError(403, 'FORBIDDEN', 'You can only respond to requests assigned to you.');
      }
      if (actor.role === 'CLINIC_ADMIN') assertClinicScope(actor, v.clinic_id);
      targetDoctorId = v.doctor_id;
      targetClinicId = v.clinic_id;

      if (action === 'ACCEPT') {
        if (v.status !== 'PENDING') throw new ApiError(409, 'INVALID_TRANSITION', `Cannot accept request in status ${v.status}.`);
        if (Number(v.expires_at) <= now) throw new ApiError(409, 'REQUEST_EXPIRED', 'Cannot accept an expired visit request.');

        const avail = await tx.queryOne('SELECT * FROM doctor_availability WHERE doctor_id = ?', [v.doctor_id]);
        const clinic = await tx.queryOne('SELECT * FROM clinics WHERE id = ?', [v.clinic_id]);
        const trust = evaluateAvailability(avail, clinic, now, config);

        // Fix A: Verify clinicOpen, doctorVerifiedOnSite, AND acceptingWalkInsNow + atomic capacity!
        if (!trust.clinicOpen) throw new ApiError(409, 'CLINIC_CLOSED', 'Clinic must be OPEN to accept visit requests.');
        if (!trust.doctorVerifiedOnSite) throw new ApiError(409, 'DOCTOR_NOT_READY', 'Doctor must be verified on-site to accept.');
        if (avail.walk_in_status !== 'ACCEPTING_WALK_INS') {
          throw new ApiError(409, 'NOT_ACCEPTING_WALK_INS', `Doctor is currently ${avail.walk_in_status} and not accepting walk-ins.`);
        }
        if (avail.walk_in_capacity_remaining !== null && avail.walk_in_capacity_remaining !== undefined) {
          if (avail.walk_in_capacity_remaining <= 0) {
            throw new ApiError(409, 'CAPACITY_FULL', 'Walk-in capacity is full. Offer an alternative time or decline.');
          }
          await tx.execute(
            `UPDATE doctor_availability SET walk_in_capacity_remaining = walk_in_capacity_remaining - 1, last_updated_at = ? WHERE doctor_id = ?`,
            [now, v.doctor_id]
          );
          availabilityChanged = true;
        }

        const winStart = body.acceptedArrivalStart ? Number(body.acceptedArrivalStart) : Number(v.requested_arrival_start);
        const winEnd = body.acceptedArrivalEnd ? Number(body.acceptedArrivalEnd) : Number(v.requested_arrival_end);
        const passExpiry = winEnd + PASS_GRACE_AFTER_WINDOW_MS;

        await tx.execute(
          `UPDATE visit_requests
           SET status = 'ACCEPTED', response_message = ?, accepted_arrival_start = ?, accepted_arrival_end = ?,
               responded_by = ?, responded_at = ?, expires_at = ?, updated_at = ?
           WHERE id = ?`,
          [message, winStart, winEnd, actor.id, now, passExpiry, now, visitId]
        );
        await logVisitEvent(tx, visitId, actor.id, 'ACCEPTED', { winStart, winEnd, message }, now);
      } else if (action === 'ALTERNATIVE_TIME') {
        if (v.status !== 'PENDING') throw new ApiError(409, 'INVALID_TRANSITION', `Cannot propose alternative time for status ${v.status}.`);
        if (Number(v.expires_at) <= now) throw new ApiError(409, 'REQUEST_EXPIRED', 'Cannot offer alternative time on an expired request.');
        const altStart = Number(body.alternativeStart);
        const altEnd = Number(body.alternativeEnd);
        if (Number.isNaN(altStart) || Number.isNaN(altEnd) || altEnd <= altStart) {
          throw new ApiError(400, 'INVALID_WINDOW', 'Valid alternativeStart and alternativeEnd timestamps are required.');
        }
        await tx.execute(
          `UPDATE visit_requests
           SET status = 'ALTERNATIVE_TIME', response_message = ?, accepted_arrival_start = ?, accepted_arrival_end = ?,
               responded_by = ?, responded_at = ?, expires_at = ?, updated_at = ?
           WHERE id = ?`,
          [message, altStart, altEnd, actor.id, now, now + requestTtlMs, now, visitId]
        );
        await logVisitEvent(tx, visitId, actor.id, 'ALTERNATIVE_OFFERED', { altStart, altEnd, message }, now);
      } else if (action === 'DECLINE' || action === 'UNAVAILABLE') {
        if (!['PENDING', 'ALTERNATIVE_TIME'].includes(v.status)) {
          throw new ApiError(409, 'INVALID_TRANSITION', `Cannot decline request in status ${v.status}.`);
        }
        await tx.execute(
          `UPDATE visit_requests
           SET status = 'UNAVAILABLE', response_message = ?, responded_by = ?, responded_at = ?, updated_at = ?
           WHERE id = ?`,
          [message || 'Clinic cannot receive walk-ins for the requested time.', actor.id, now, now, visitId]
        );
        await logVisitEvent(tx, visitId, actor.id, 'DECLINED', { message }, now);
      } else if (action === 'REVOKE') {
        if (v.status !== 'ACCEPTED') throw new ApiError(409, 'INVALID_TRANSITION', 'Only an ACCEPTED confirmation can be revoked.');
        await tx.execute(
          `UPDATE visit_requests SET status = 'CANCELLED', response_message = ?, responded_by = ?, updated_at = ? WHERE id = ?`,
          [message || 'Confirmation revoked by clinic due to urgent clinical schedule change.', actor.id, now, visitId]
        );
        await tx.execute(
          `UPDATE doctor_availability SET walk_in_capacity_remaining = walk_in_capacity_remaining + 1
           WHERE doctor_id = ? AND walk_in_capacity_remaining IS NOT NULL`,
          [v.doctor_id]
        );
        availabilityChanged = true;
        await logVisitEvent(tx, visitId, actor.id, 'REVOKED', { message }, now);
      } else if (action === 'MARK_ARRIVED') {
        if (v.status !== 'ACCEPTED') throw new ApiError(409, 'INVALID_TRANSITION', 'Only an ACCEPTED visit can be marked as arrived.');
        await tx.execute(`UPDATE visit_requests SET status = 'ARRIVED', updated_at = ? WHERE id = ?`, [now, visitId]);
        await logVisitEvent(tx, visitId, actor.id, 'ARRIVED', {}, now);
      } else if (action === 'COMPLETE') {
        if (!['ACCEPTED', 'ARRIVED'].includes(v.status)) throw new ApiError(409, 'INVALID_TRANSITION', 'Only an ACCEPTED or ARRIVED visit can be completed.');
        await tx.execute(`UPDATE visit_requests SET status = 'COMPLETED', updated_at = ? WHERE id = ?`, [now, visitId]);
        await logVisitEvent(tx, visitId, actor.id, 'COMPLETED', {}, now);
      } else {
        throw new ApiError(400, 'INVALID_ACTION', `Unsupported visit response action: ${action}`);
      }

      updatedRow = await getVisitByIdRaw(visitId, tx);
    });

    const dto = formatVisitRow(updatedRow, now);
    eventHub.broadcastVisit(dto);
    if (availabilityChanged && targetDoctorId) {
      const docDetail = await getDoctorDetail(targetDoctorId);
      eventHub.broadcastPublic('availability_updated', {
        doctorId: targetDoctorId,
        clinicId: targetClinicId,
        availability: docDetail.availability,
        ts: now,
      });
    }
    return dto;
  }

  async function patientActOnVisit(actor, visitId, action) {
    if (actor.role !== 'PATIENT') throw new ApiError(403, 'FORBIDDEN', 'Only the owning patient can perform this action.');
    const now = getNow();
    await sweepExpirations(now);

    const act = String(action || '').toUpperCase();
    let updatedRow = null;
    let availabilityChanged = false;
    let doctorId = null;
    let clinicId = null;

    await db.transaction(async (tx) => {
      const v = await tx.queryOne('SELECT * FROM visit_requests WHERE id = ?', [visitId]);
      if (!v) throw new ApiError(404, 'VISIT_NOT_FOUND', 'Visit request not found.');
      if (v.patient_id !== actor.id) throw new ApiError(403, 'FORBIDDEN', 'You can only manage your own visit requests.');
      doctorId = v.doctor_id;
      clinicId = v.clinic_id;

      if (act === 'CANCEL') {
        if (!['PENDING', 'ALTERNATIVE_TIME', 'ACCEPTED'].includes(v.status)) {
          throw new ApiError(409, 'INVALID_TRANSITION', `Cannot cancel visit in status ${v.status}.`);
        }
        const wasAccepted = v.status === 'ACCEPTED';
        await tx.execute(`UPDATE visit_requests SET status = 'CANCELLED', updated_at = ? WHERE id = ?`, [now, visitId]);
        if (wasAccepted) {
          await tx.execute(
            `UPDATE doctor_availability SET walk_in_capacity_remaining = walk_in_capacity_remaining + 1
             WHERE doctor_id = ? AND walk_in_capacity_remaining IS NOT NULL`,
            [v.doctor_id]
          );
          availabilityChanged = true;
        }
        await logVisitEvent(tx, visitId, actor.id, 'CANCELLED', { wasAccepted }, now);
      } else if (act === 'ACCEPT_ALTERNATIVE') {
        if (v.status !== 'ALTERNATIVE_TIME') throw new ApiError(409, 'INVALID_TRANSITION', 'There is no alternative time offer to accept.');
        if (Number(v.expires_at) <= now) throw new ApiError(409, 'REQUEST_EXPIRED', 'This alternative time offer has expired.');

        // Fix B: Recheck FULL live clinic & doctor availability before confirming!
        const clinic = await tx.queryOne('SELECT * FROM clinics WHERE id = ?', [v.clinic_id]);
        const avail = await tx.queryOne('SELECT * FROM doctor_availability WHERE doctor_id = ?', [v.doctor_id]);
        const trust = evaluateAvailability(avail, clinic, now, config);
        if (!trust.clinicOpen) throw new ApiError(409, 'CLINIC_CLOSED', 'The clinic is no longer open.');
        if (!trust.doctorVerifiedOnSite) throw new ApiError(409, 'DOCTOR_NOT_READY', 'The doctor is no longer verified on-site.');
        if (avail.walk_in_status !== 'ACCEPTING_WALK_INS') {
          throw new ApiError(409, 'NOT_ACCEPTING_WALK_INS', 'The doctor is no longer accepting walk-in visits.');
        }

        if (avail.walk_in_capacity_remaining !== null && avail.walk_in_capacity_remaining !== undefined) {
          if (avail.walk_in_capacity_remaining <= 0) throw new ApiError(409, 'CAPACITY_FULL', 'That slot is no longer available.');
          await tx.execute(
            `UPDATE doctor_availability SET walk_in_capacity_remaining = walk_in_capacity_remaining - 1, last_updated_at = ? WHERE doctor_id = ?`,
            [now, v.doctor_id]
          );
          availabilityChanged = true;
        }
        const passExpiry = (Number(v.accepted_arrival_end) || now + 60 * 60 * 1000) + PASS_GRACE_AFTER_WINDOW_MS;
        await tx.execute(`UPDATE visit_requests SET status = 'ACCEPTED', expires_at = ?, updated_at = ? WHERE id = ?`, [passExpiry, now, visitId]);
        await logVisitEvent(tx, visitId, actor.id, 'ALTERNATIVE_ACCEPTED', {}, now);
      } else {
        throw new ApiError(400, 'INVALID_ACTION', `Unsupported patient visit action: ${act}`);
      }

      updatedRow = await getVisitByIdRaw(visitId, tx);
    });

    const dto = formatVisitRow(updatedRow, now);
    eventHub.broadcastVisit(dto);
    if (availabilityChanged && doctorId) {
      const docDetail = await getDoctorDetail(doctorId);
      eventHub.broadcastPublic('availability_updated', { doctorId, clinicId, availability: docDetail.availability, ts: now });
    }
    return dto;
  }

  // ------------------------------------------------------------------ verified reviews

  async function addVerifiedReview(actor, doctorId, { stars, comment = '' }) {
    if (actor.role !== 'PATIENT') throw new ApiError(403, 'FORBIDDEN', 'Only patients can leave visit reviews.');
    const s = Number(stars);
    if (!Number.isInteger(s) || s < 1 || s > 5) throw new ApiError(400, 'VALIDATION_ERROR', 'Stars must be an integer between 1 and 5.');
    const visit = await db.queryOne(
      `SELECT id FROM visit_requests
       WHERE patient_id = ? AND doctor_id = ? AND status IN ('ARRIVED', 'COMPLETED')
       ORDER BY updated_at DESC LIMIT 1`,
      [actor.id, doctorId]
    );
    if (!visit) {
      throw new ApiError(403, 'NO_COMPLETED_VISIT', 'Only patients with a confirmed arrived or completed visit can review this doctor.');
    }
    const now = getNow();
    const existing = await db.queryOne('SELECT id FROM reviews WHERE doctor_id = ? AND author_id = ?', [doctorId, actor.id]);
    if (existing) {
      await db.execute('UPDATE reviews SET stars = ?, comment = ?, created_at = ? WHERE id = ?', [s, String(comment).trim().slice(0, 500), now, existing.id]);
    } else {
      await db.execute(
        `INSERT INTO reviews (id, doctor_id, author_id, author_name, visit_request_id, stars, comment, created_at)
         VALUES (?, ?, ?, ?, ?, ?, ?, ?)`,
        [crypto.randomUUID(), doctorId, actor.id, actor.fullName, visit.id, s, String(comment).trim().slice(0, 500), now]
      );
    }
    return getDoctorDetail(doctorId);
  }

  // ------------------------------------------------------------------ Clinic Admin & Global Onboarding

  async function adminCreateClinic(actor, body) {
    if (actor.role !== 'SUPER_ADMIN') throw new ApiError(403, 'FORBIDDEN', 'Only regional/global administrators can onboard new clinics.');
    const name = String(body.name || '').trim();
    const countryCode = String(body.countryCode || '').trim().toUpperCase();
    const city = String(body.city || '').trim();
    const regionName = body.regionName ? String(body.regionName).trim() : null;
    const district = body.district ? String(body.district).trim() : null;
    const address = String(body.address || '').trim();
    const lat = Number(body.latitude);
    const lng = Number(body.longitude);
    const timezone = String(body.timezone || '').trim();
    const currencyCode = String(body.currencyCode || '').trim().toUpperCase();

    if (!name || !countryCode || !city || !address || Number.isNaN(lat) || Number.isNaN(lng)) {
      throw new ApiError(400, 'VALIDATION_ERROR', 'name, countryCode, city, address, latitude, and longitude are required.');
    }
    if (!(await db.queryOne('SELECT code FROM countries WHERE code = ?', [countryCode]))) {
      throw new ApiError(400, 'UNKNOWN_COUNTRY', `Country ${countryCode} is not configured in countries catalog.`);
    }
    if (!isValidTimezone(timezone)) throw new ApiError(400, 'INVALID_TIMEZONE', `Invalid IANA timezone: ${timezone}`);
    if (!isValidCurrency(currencyCode)) throw new ApiError(400, 'INVALID_CURRENCY', `Invalid ISO 4217 currency: ${currencyCode}`);

    const now = getNow();
    const id = body.id || `clinic-${crypto.randomUUID().slice(0, 8)}`;
    const qrCode = generateClinicCode();
    const dataSource = ['REAL', 'DEMO', 'USER_PROVIDED', 'UNVERIFIED'].includes(body.dataSource) ? body.dataSource : 'USER_PROVIDED';

    await db.execute(
      `INSERT INTO clinics (
        id, name, country_code, region_name, city, district, location_id, address,
        latitude, longitude, timezone, currency_code, contact_phone,
        verified_status, clinic_status, opening_hours_json, accessibility_json,
        queue_wait_minutes, queue_updated_at, active_qr_code, active_qr_token_hash,
        qr_expires_at, data_source, created_at, updated_at
      ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, NULL, NULL, ?, ?, ?, ?, ?, ?)`,
      [
        id, name, countryCode, regionName, city, district, body.locationId || null, address,
        lat, lng, timezone, currencyCode, String(body.contactPhone || ''),
        body.verifiedStatus === 'VERIFIED' ? 'VERIFIED' : dataSource === 'DEMO' ? 'DEMO' : 'UNVERIFIED',
        ['OPEN', 'CLOSED', 'TEMPORARILY_CLOSED', 'UNCONFIRMED'].includes(body.clinicStatus) ? body.clinicStatus : 'UNCONFIRMED',
        JSON.stringify(body.openingHours || {}),
        JSON.stringify(Array.isArray(body.accessibility) ? body.accessibility : []),
        qrCode, hashToken(`${id}:${qrCode}`), now + config.qrTtlMs, dataSource, now, now,
      ]
    );

    const created = formatClinic(await db.queryOne('SELECT * FROM clinics WHERE id = ?', [id]), true, now);
    eventHub.broadcastPublic('clinic_updated', { clinicId: id, clinicStatus: created.clinicStatus, ts: now });
    return created;
  }

  async function getAdminDashboard(actor, requestedClinicId = null) {
    if (!['CLINIC_ADMIN', 'SUPER_ADMIN'].includes(actor.role)) throw new ApiError(403, 'FORBIDDEN', 'Admin privileges required.');
    const now = getNow();
    await sweepExpirations(now);

    let clinicIds = null;
    if (actor.role === 'CLINIC_ADMIN') {
      const allowed = actor.clinicIds && actor.clinicIds.length ? actor.clinicIds : actor.clinicId ? [actor.clinicId] : [];
      if (!allowed.length) throw new ApiError(403, 'NO_CLINIC_ASSIGNED', 'Admin account is not assigned to a clinic.');
      if (requestedClinicId) {
        assertClinicScope(actor, requestedClinicId);
        clinicIds = [requestedClinicId];
      } else {
        clinicIds = allowed;
      }
    } else if (requestedClinicId) {
      clinicIds = [requestedClinicId];
    }

    const clinics = clinicIds
      ? await db.queryAll(`SELECT * FROM clinics WHERE id IN (${clinicIds.map(() => '?').join(',')}) ORDER BY name ASC`, clinicIds)
      : await db.queryAll('SELECT * FROM clinics ORDER BY country_code ASC, city ASC, name ASC');
    const formattedClinics = clinics.map((c) => formatClinic(c, true, now));

    const docRows = clinicIds
      ? await db.queryAll(baseDoctorQuery(`d.clinic_id IN (${clinicIds.map(() => '?').join(',')})`), clinicIds)
      : await db.queryAll(baseDoctorQuery('1=1'));
    const doctors = docRows.map((r) => formatDoctorRow(r, now));

    const requests = await listVisitRequests(actor, clinicIds && clinicIds.length === 1 ? { clinicId: clinicIds[0] } : {});
    const dayStart = now - 24 * 60 * 60 * 1000;
    const todayRequests = requests.filter((r) => r.createdAt >= dayStart);

    const verificationEvents = (
      clinicIds
        ? await db.queryAll(
            `SELECT e.*, d.full_name AS doctor_name
             FROM clinic_verification_events e JOIN doctors d ON d.id = e.doctor_id
             WHERE e.clinic_id IN (${clinicIds.map(() => '?').join(',')})
             ORDER BY e.timestamp DESC LIMIT 30`,
            clinicIds
          )
        : await db.queryAll(
            `SELECT e.*, d.full_name AS doctor_name
             FROM clinic_verification_events e JOIN doctors d ON d.id = e.doctor_id
             ORDER BY e.timestamp DESC LIMIT 30`
          )
    ).map((e) => ({
      id: e.id,
      clinicId: e.clinic_id,
      doctorId: e.doctor_id,
      doctorName: e.doctor_name,
      verificationType: e.verification_type,
      verifiedBy: e.verified_by,
      result: e.result,
      notes: e.notes,
      timestamp: Number(e.timestamp),
    }));

    const analytics = await computeAnalytics({ clinicIds }, now);

    return {
      demoMode: await isDemoEnvironment(),
      scopeClinicId: clinicIds && clinicIds.length === 1 ? clinicIds[0] : null,
      clinics: formattedClinics,
      kpis: {
        totalDoctors: doctors.length,
        verifiedOnSite: doctors.filter((d) => d.availability.doctorVerifiedOnSite).length,
        acceptingWalkIns: doctors.filter((d) => d.availability.acceptingWalkInsNow).length,
        onBreak: doctors.filter((d) => d.availability.walkInStatus === 'ON_BREAK').length,
        needsRefresh: doctors.filter((d) => d.availability.needsRefresh).length,
        pendingRequests: requests.filter((r) => r.status === 'PENDING').length,
        acceptedRequests: requests.filter((r) => r.status === 'ACCEPTED' || r.status === 'ARRIVED').length,
        cancelledRequests: requests.filter((r) => r.status === 'CANCELLED').length,
        todayActivityCount: todayRequests.length,
      },
      doctors,
      visitRequests: requests,
      verificationEvents,
      analytics,
    };
  }

  async function updateClinicStatus(actor, clinicId, body) {
    assertClinicScope(actor, clinicId);
    const now = getNow();
    const clinic = await db.queryOne('SELECT * FROM clinics WHERE id = ?', [clinicId]);
    if (!clinic) throw new ApiError(404, 'CLINIC_NOT_FOUND', 'Clinic not found.');

    const nextStatus = body.clinicStatus ? String(body.clinicStatus).toUpperCase() : clinic.clinic_status;
    if (!['OPEN', 'CLOSED', 'TEMPORARILY_CLOSED', 'UNCONFIRMED'].includes(nextStatus)) {
      throw new ApiError(400, 'INVALID_CLINIC_STATUS', 'Invalid clinic status.');
    }

    const nextTz = body.timezone ? String(body.timezone).trim() : clinic.timezone;
    if (!isValidTimezone(nextTz)) throw new ApiError(400, 'INVALID_TIMEZONE', `Invalid IANA timezone: ${nextTz}`);

    const nextCur = body.currencyCode ? String(body.currencyCode).trim().toUpperCase() : clinic.currency_code;
    if (!isValidCurrency(nextCur)) throw new ApiError(400, 'INVALID_CURRENCY', `Invalid ISO 4217 currency: ${nextCur}`);

    const nextHours = body.openingHours && typeof body.openingHours === 'object' ? JSON.stringify(body.openingHours) : clinic.opening_hours_json;
    const nextPhone = body.contactPhone !== undefined ? String(body.contactPhone).trim() : clinic.contact_phone;

    let nextQueue = clinic.queue_wait_minutes;
    let nextQueueAt = clinic.queue_updated_at;
    if (body.queueWaitMinutes !== undefined) {
      if (body.queueWaitMinutes === null || body.queueWaitMinutes === '') {
        nextQueue = null;
        nextQueueAt = null;
      } else {
        const mins = Number(body.queueWaitMinutes);
        if (Number.isNaN(mins) || mins < 0 || mins > 360) {
          throw new ApiError(400, 'INVALID_QUEUE_WAIT', 'Queue wait time must be 0-360 minutes or null.');
        }
        nextQueue = Math.round(mins);
        nextQueueAt = now;
      }
    }

    let affectedIds = [];
    await db.transaction(async (tx) => {
      await tx.execute(
        `UPDATE clinics
         SET clinic_status = ?, timezone = ?, currency_code = ?, opening_hours_json = ?,
             contact_phone = ?, queue_wait_minutes = ?, queue_updated_at = ?, updated_at = ?
         WHERE id = ?`,
        [nextStatus, nextTz, nextCur, nextHours, nextPhone, nextQueue, nextQueueAt, now, clinicId]
      );

      if (nextStatus === 'CLOSED' || nextStatus === 'TEMPORARILY_CLOSED') {
        await tx.execute(
          `UPDATE doctor_availability SET walk_in_status = 'NOT_ACCEPTING', last_updated_at = ?
           WHERE clinic_id = ? AND walk_in_status = 'ACCEPTING_WALK_INS'`,
          [now, clinicId]
        );
        // Fix C: Update ALL active requests (PENDING, ALTERNATIVE_TIME, and ACCEPTED)
        affectedIds = await invalidateActiveVisits(tx, {
          clinicId,
          actorId: actor.id,
          eventType: 'CLINIC_CLOSED',
          pendingMessage: 'Clinic closed unexpectedly before confirming.',
          acceptedMessage: 'Visit pass cancelled because the clinic closed unexpectedly. Please contact the clinic.',
          now,
        });
      }
    });

    const updated = formatClinic(await db.queryOne('SELECT * FROM clinics WHERE id = ?', [clinicId]), true, now);
    eventHub.broadcastPublic('clinic_updated', { clinicId, clinicStatus: updated.clinicStatus, ts: now });
    for (const vid of affectedIds) {
      const vr = await getVisitByIdRaw(vid);
      if (vr) eventHub.broadcastVisit(formatVisitRow(vr, now));
    }
    return updated;
  }

  async function rotateClinicQr(actor, clinicId) {
    assertClinicScope(actor, clinicId);
    const now = getNow();
    const clinic = await db.queryOne('SELECT * FROM clinics WHERE id = ?', [clinicId]);
    if (!clinic) throw new ApiError(404, 'CLINIC_NOT_FOUND', 'Clinic not found.');

    const code = generateClinicCode();
    const hash = hashToken(`${clinicId}:${code}`);
    const expiresAt = now + config.qrTtlMs;

    await db.execute(
      `UPDATE clinics SET active_qr_code = ?, active_qr_token_hash = ?, qr_expires_at = ?, updated_at = ? WHERE id = ?`,
      [code, hash, expiresAt, now, clinicId]
    );

    const formatted = formatClinic(await db.queryOne('SELECT * FROM clinics WHERE id = ?', [clinicId]), true, now);
    eventHub.broadcastClinicAdmin(clinicId, 'qr_rotated', { clinicId, qrVerification: formatted.qrVerification });
    return formatted.qrVerification;
  }

  async function adminVerifyDoctor(actor, doctorId, { present, notes = '' }) {
    const doc = await db.queryOne('SELECT * FROM doctors WHERE id = ?', [doctorId]);
    if (!doc) throw new ApiError(404, 'DOCTOR_NOT_FOUND', 'Doctor not found.');
    assertClinicScope(actor, doc.clinic_id);

    const now = getNow();
    const isPresent = Boolean(present);
    let affectedIds = [];

    await db.transaction(async (tx) => {
      if (isPresent) {
        const expiry = now + config.verificationTtlMs;
        await tx.execute(
          `UPDATE doctor_availability
           SET shift_status = 'ON_SHIFT', on_site_status = 'ON_SITE_VERIFIED',
               last_updated_at = ?, verification_method = 'ADMIN_CONFIRM', verified_by = ?,
               verification_expiry = ?, expires_at = ?
           WHERE doctor_id = ?`,
          [now, actor.id, expiry, expiry, doctorId]
        );
        await logVerificationEvent(tx, doc.clinic_id, doctorId, 'ADMIN_CONFIRM', actor.id, 'PASSED', notes || 'Confirmed on-site by clinic admin', now);
      } else {
        await tx.execute(
          `UPDATE doctor_availability
           SET on_site_status = 'UNCONFIRMED', walk_in_status = 'NOT_ACCEPTING',
               last_updated_at = ?, verification_method = 'NONE', verified_by = NULL,
               verification_expiry = 0, expires_at = 0
           WHERE doctor_id = ?`,
          [now, doctorId]
        );
        await logVerificationEvent(tx, doc.clinic_id, doctorId, 'SPOT_CHECK', actor.id, 'FAILED', notes || 'Doctor not present on-site — verification removed', now);
        affectedIds = await invalidateActiveVisits(tx, {
          doctorId,
          actorId: actor.id,
          eventType: 'DOCTOR_OFFLINE',
          pendingMessage: 'Doctor on-site verification was removed by the clinic.',
          acceptedMessage: 'Visit pass cancelled because the doctor is no longer confirmed on-site.',
          now,
        });
      }
    });

    const updated = await getDoctorDetail(doctorId);
    eventHub.broadcastPublic('availability_updated', { doctorId, clinicId: doc.clinic_id, availability: updated.availability, ts: now });
    for (const vid of affectedIds) {
      const vr = await getVisitByIdRaw(vid);
      if (vr) eventHub.broadcastVisit(formatVisitRow(vr, now));
    }
    return updated;
  }

  async function adminUpsertDoctorCredential(actor, doctorId, body) {
    const doc = await db.queryOne('SELECT * FROM doctors WHERE id = ?', [doctorId]);
    if (!doc) throw new ApiError(404, 'DOCTOR_NOT_FOUND', 'Doctor not found.');
    assertClinicScope(actor, doc.clinic_id);

    const issuingCountry = String(body.issuingCountryCode || '').trim().toUpperCase();
    const authority = String(body.licensingAuthority || '').trim();
    const ref = String(body.credentialReference || '').trim();
    const method = String(body.verificationMethod || 'MANUAL_DOCUMENT_REVIEW').toUpperCase();
    const status = String(body.verificationStatus || 'PENDING').toUpperCase();

    if (!issuingCountry || !authority || !ref) {
      throw new ApiError(400, 'VALIDATION_ERROR', 'issuingCountryCode, licensingAuthority, and credentialReference are required.');
    }
    if (!(await db.queryOne('SELECT code FROM countries WHERE code = ?', [issuingCountry]))) {
      throw new ApiError(400, 'UNKNOWN_COUNTRY', `Unknown issuing country: ${issuingCountry}`);
    }
    // Security Fix 5: Never pretend an official government registry API verified credentials when none is integrated
    if (method === 'REGISTRY_API') {
      throw new ApiError(501, 'REGISTRY_INTEGRATION_NOT_CONFIGURED', 'Official government registry API verification is not integrated. Use MANUAL_DOCUMENT_REVIEW or CLINIC_ATTESTATION.');
    }
    if (!['MANUAL_DOCUMENT_REVIEW', 'CLINIC_ATTESTATION', 'DEMO_SIMULATION'].includes(method)) {
      throw new ApiError(400, 'INVALID_METHOD', 'Invalid verificationMethod.');
    }
    if (!['PENDING', 'VERIFIED', 'EXPIRED', 'REVOKED', 'DEMO'].includes(status)) {
      throw new ApiError(400, 'INVALID_STATUS', 'Invalid verificationStatus.');
    }

    const now = getNow();
    const id = crypto.randomUUID();
    const verifiedAt = status === 'VERIFIED' ? now : null;
    const expiresAt = body.expiresAt ? Number(body.expiresAt) : null;

    await db.transaction(async (tx) => {
      await tx.execute(
        `INSERT INTO doctor_credentials (
          id, doctor_id, issuing_country_code, licensing_authority, credential_reference,
          verification_method, verification_status, verified_at, expires_at, verified_by,
          evidence_reference, notes, created_at, updated_at
        ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`,
        [id, doctorId, issuingCountry, authority, ref, method, status, verifiedAt, expiresAt, actor.id, String(body.evidenceReference || ''), String(body.notes || ''), now, now]
      );

      const nextDocQual = status === 'VERIFIED' ? 'VERIFIED' : status === 'DEMO' ? 'DEMO' : 'UNVERIFIED';
      await tx.execute('UPDATE doctors SET qualification_status = ?, updated_at = ? WHERE id = ?', [nextDocQual, now, doctorId]);
      await logVerificationEvent(tx, doc.clinic_id, doctorId, 'CREDENTIAL_REVIEW', actor.id, status === 'VERIFIED' ? 'PASSED' : 'INFO', `${authority} (${issuingCountry}): ${status} via ${method}`, now);
    });

    return getDoctorDetail(doctorId);
  }

  async function adminCreateDoctor(actor, body) {
    const clinicId = body.clinicId || (actor.role === 'CLINIC_ADMIN' ? actor.clinicId : null);
    if (!clinicId) throw new ApiError(400, 'VALIDATION_ERROR', 'clinicId is required.');
    assertClinicScope(actor, clinicId);

    const clinic = await db.queryOne('SELECT * FROM clinics WHERE id = ?', [clinicId]);
    if (!clinic) throw new ApiError(404, 'CLINIC_NOT_FOUND', 'Clinic not found.');

    const fullName = String(body.fullName || '').trim();
    const username = String(body.username || '').trim();
    const password = String(body.password || '');
    const specialty = String(body.specialty || '').trim().toLowerCase();
    if (!fullName || !username || !VALID_SPECIALTIES.has(specialty)) {
      throw new ApiError(400, 'VALIDATION_ERROR', 'Valid fullName, username, and specialty are required.');
    }
    if (password.length < 8) throw new ApiError(400, 'WEAK_PASSWORD', 'Explicit password of at least 8 characters is required.');
    if (await db.queryOne('SELECT id FROM users WHERE LOWER(username) = LOWER(?)', [username])) {
      throw new ApiError(409, 'USERNAME_TAKEN', 'Username already exists.');
    }

    const currencyCode = body.currencyCode ? String(body.currencyCode).toUpperCase() : clinic.currency_code;
    if (!isValidCurrency(currencyCode)) throw new ApiError(400, 'INVALID_CURRENCY', 'Invalid ISO 4217 currency code.');

    let feeMinor = null;
    if (body.consultationFeeMinor !== undefined && body.consultationFeeMinor !== null && body.consultationFeeMinor !== '') {
      feeMinor = Number(body.consultationFeeMinor);
    } else if (body.consultationFeeMajor !== undefined && body.consultationFeeMajor !== null && body.consultationFeeMajor !== '') {
      feeMinor = majorToMinorUnits(body.consultationFeeMajor, currencyCode);
    } else if (body.consultationFeeUzs !== undefined && body.consultationFeeUzs !== null && body.consultationFeeUzs !== '') {
      feeMinor = Number(body.consultationFeeUzs);
    }
    if (feeMinor !== null && (!Number.isInteger(feeMinor) || feeMinor < 0)) {
      throw new ApiError(400, 'INVALID_FEE', 'Consultation fee must be a non-negative integer minor-unit amount.');
    }

    // Security Fix 4: Fees NEVER auto-verify merely by being entered; require explicit feeVerified === true
    const feeVerified = feeMinor !== null && body.feeVerified === true ? 1 : 0;

    const now = getNow();
    const id = crypto.randomUUID();
    const { hash, salt } = hashPassword(password);
    const langs = Array.isArray(body.languages) && body.languages.length ? body.languages : ['en'];
    const qualI18n = body.qualificationsI18n && typeof body.qualificationsI18n === 'object'
      ? body.qualificationsI18n
      : { en: String(body.qualificationsEn || body.qualifications || ''), uz: String(body.qualificationsUz || ''), ru: String(body.qualificationsRu || '') };

    await db.transaction(async (tx) => {
      await tx.execute(
        `INSERT INTO users (
          id, role, full_name, username, email, phone, phone_e164, phone_country_code, phone_verified,
          country_code, password_hash, password_salt, preferred_language, clinic_id, account_status,
          data_source, created_at, updated_at
        ) VALUES (?, 'DOCTOR', ?, ?, ?, ?, NULL, ?, 0, ?, ?, ?, ?, ?, 'ACTIVE', 'USER_PROVIDED', ?, ?)`,
        [id, fullName, username, body.email ? String(body.email).trim().toLowerCase() : null, String(body.phone || ''), clinic.country_code, clinic.country_code, hash, salt, langs[0] || 'en', clinicId, now, now]
      );

      await tx.execute(
        `INSERT INTO doctors (
          id, clinic_id, full_name, specialty, qualification_status,
          qualifications_uz, qualifications_ru, qualifications_en, qualifications_i18n_json,
          experience_years, languages_json, services_json, profile_image,
          consultation_fee_uzs, consultation_fee_minor, currency_code, fee_verified,
          working_schedule_json, account_status, data_source, updated_at
        ) VALUES (?, ?, ?, ?, 'UNVERIFIED', ?, ?, ?, ?, ?, ?, '[]', NULL, ?, ?, ?, ?, ?, 'ACTIVE', 'USER_PROVIDED', ?)`,
        [
          id, clinicId, fullName, specialty,
          String(qualI18n.uz || ''), String(qualI18n.ru || ''), String(qualI18n.en || ''), JSON.stringify(qualI18n),
          body.experienceYears ? Number(body.experienceYears) : null,
          JSON.stringify(langs),
          currencyCode === 'UZS' ? feeMinor : null,
          feeMinor, currencyCode, feeVerified,
          JSON.stringify(body.workingSchedule || { mon_fri: '09:00-17:00' }), now,
        ]
      );

      await tx.execute(
        `INSERT INTO doctor_availability (
          id, doctor_id, clinic_id, shift_status, on_site_status, walk_in_status,
          walk_in_capacity_remaining, last_updated_at, verification_method,
          verified_by, verification_expiry, expires_at
        ) VALUES (?, ?, ?, 'OFF_DUTY', 'UNCONFIRMED', 'NOT_ACCEPTING', 5, ?, 'NONE', NULL, 0, 0)`,
        [`avail-${id}`, id, clinicId, now]
      );
    });

    const created = await getDoctorDetail(id);
    eventHub.broadcastPublic('availability_updated', { doctorId: id, clinicId, availability: created.availability, ts: now });
    return created;
  }

  async function adminUpdateDoctor(actor, doctorId, body) {
    const doc = await db.queryOne('SELECT * FROM doctors WHERE id = ?', [doctorId]);
    if (!doc) throw new ApiError(404, 'DOCTOR_NOT_FOUND', 'Doctor not found.');
    assertClinicScope(actor, doc.clinic_id);

    const now = getNow();
    const nextName = body.fullName !== undefined ? String(body.fullName).trim() : doc.full_name;
    const nextSpec = body.specialty !== undefined ? String(body.specialty).trim().toLowerCase() : doc.specialty;
    if (!nextName || !VALID_SPECIALTIES.has(nextSpec)) throw new ApiError(400, 'VALIDATION_ERROR', 'Valid name and specialty required.');
    const nextStatus = body.accountStatus && ['ACTIVE', 'SUSPENDED'].includes(body.accountStatus) ? body.accountStatus : doc.account_status;
    const nextQualStatus = body.qualificationStatus && ['VERIFIED', 'UNVERIFIED', 'DEMO'].includes(body.qualificationStatus)
      ? body.qualificationStatus
      : doc.qualification_status;
    const nextCur = body.currencyCode ? String(body.currencyCode).toUpperCase() : doc.currency_code;
    if (!isValidCurrency(nextCur)) throw new ApiError(400, 'INVALID_CURRENCY', 'Invalid ISO 4217 currency.');

    let nextFeeMinor = doc.consultation_fee_minor;
    let feeChanged = false;
    if (body.consultationFeeMinor !== undefined) {
      nextFeeMinor = body.consultationFeeMinor === null || body.consultationFeeMinor === '' ? null : Number(body.consultationFeeMinor);
      feeChanged = true;
    } else if (body.consultationFeeMajor !== undefined) {
      nextFeeMinor = body.consultationFeeMajor === null || body.consultationFeeMajor === '' ? null : majorToMinorUnits(body.consultationFeeMajor, nextCur);
      feeChanged = true;
    } else if (body.consultationFeeUzs !== undefined) {
      nextFeeMinor = body.consultationFeeUzs === null || body.consultationFeeUzs === '' ? null : Number(body.consultationFeeUzs);
      feeChanged = true;
    }
    const nextFeeVerified =
      body.feeVerified !== undefined
        ? body.feeVerified === true && nextFeeMinor !== null ? 1 : 0
        : feeChanged ? 0 : doc.fee_verified;

    let affectedIds = [];
    await db.transaction(async (tx) => {
      await tx.execute(
        `UPDATE doctors
         SET full_name = ?, specialty = ?, qualification_status = ?,
             consultation_fee_uzs = ?, consultation_fee_minor = ?, currency_code = ?,
             fee_verified = ?, account_status = ?, updated_at = ?
         WHERE id = ?`,
        [nextName, nextSpec, nextQualStatus, nextCur === 'UZS' ? nextFeeMinor : null, nextFeeMinor, nextCur, nextFeeVerified, nextStatus, now, doctorId]
      );
      await tx.execute('UPDATE users SET full_name = ?, account_status = ?, updated_at = ? WHERE id = ?', [nextName, nextStatus, now, doctorId]);

      if (nextStatus === 'SUSPENDED') {
        await tx.execute(
          `UPDATE doctor_availability
           SET shift_status = 'OFF_DUTY', on_site_status = 'UNCONFIRMED', walk_in_status = 'NOT_ACCEPTING', last_updated_at = ?
           WHERE doctor_id = ?`,
          [now, doctorId]
        );
        affectedIds = await invalidateActiveVisits(tx, {
          doctorId,
          actorId: actor.id,
          eventType: 'DOCTOR_OFFLINE',
          pendingMessage: 'Doctor account suspended by clinic administration.',
          acceptedMessage: 'Visit pass cancelled due to clinic schedule change.',
          now,
        });
      }
    });

    const updated = await getDoctorDetail(doctorId);
    eventHub.broadcastPublic('availability_updated', { doctorId, clinicId: doc.clinic_id, availability: updated.availability, ts: now });
    for (const vid of affectedIds) {
      const vr = await getVisitByIdRaw(vid);
      if (vr) eventHub.broadcastVisit(formatVisitRow(vr, now));
    }
    return updated;
  }

  async function lookupVisitByRef(actor, ref) {
    if (!['DOCTOR', 'CLINIC_ADMIN', 'SUPER_ADMIN'].includes(actor.role)) {
      throw new ApiError(403, 'FORBIDDEN', 'Staff privileges required to look up visit passes.');
    }
    const now = getNow();
    await sweepExpirations(now);
    const cleanRef = String(ref || '').trim().replace(/^DOCTORTOP:VISIT:/i, '').toUpperCase();
    const row = await db.queryOne(
      `SELECT
        v.*, p.full_name AS patient_name,
        d.full_name AS doctor_name, d.specialty AS doctor_specialty,
        c.name AS clinic_name, c.address AS clinic_address, c.contact_phone AS clinic_phone,
        c.latitude AS clinic_lat, c.longitude AS clinic_lng,
        c.timezone AS clinic_timezone, c.country_code AS clinic_country_code,
        c.queue_wait_minutes AS clinic_queue_wait, c.queue_updated_at AS clinic_queue_updated
      FROM visit_requests v
      JOIN users p ON p.id = v.patient_id
      JOIN doctors d ON d.id = v.doctor_id
      JOIN clinics c ON c.id = v.clinic_id
      WHERE v.confirmation_ref = ?`,
      [cleanRef]
    );
    if (!row) throw new ApiError(404, 'VISIT_NOT_FOUND', 'Confirmation reference not found.');
    if (actor.role === 'CLINIC_ADMIN') assertClinicScope(actor, row.clinic_id);
    if (actor.role === 'DOCTOR' && row.doctor_id !== actor.id) {
      throw new ApiError(403, 'FORBIDDEN', 'This visit pass is for another doctor.');
    }
    return formatVisitRow(row, now);
  }

  // ------------------------------------------------------------------ Location-Aware Global Analytics

  async function computeAnalytics(filters = {}, now = getNow()) {
    const conds = ['1=1'];
    const params = [];

    if (filters.clinicIds && filters.clinicIds.length) {
      conds.push(`c.id IN (${filters.clinicIds.map(() => '?').join(',')})`);
      params.push(...filters.clinicIds);
    } else if (filters.clinicId) {
      conds.push('c.id = ?');
      params.push(filters.clinicId);
    }
    if (filters.countryCode) {
      conds.push('UPPER(c.country_code) = UPPER(?)');
      params.push(filters.countryCode);
    }
    if (filters.region) {
      conds.push("LOWER(COALESCE(c.region_name, '')) = LOWER(?)");
      params.push(filters.region);
    }
    if (filters.city) {
      conds.push('LOWER(c.city) = LOWER(?)');
      params.push(filters.city);
    }
    if (filters.dataSource && ['REAL', 'DEMO', 'USER_PROVIDED'].includes(String(filters.dataSource).toUpperCase())) {
      conds.push('c.data_source = ?');
      params.push(String(filters.dataSource).toUpperCase());
    }

    const where = conds.join(' AND ');

    const reqs = await db.queryAll(
      `SELECT v.status, v.created_at, v.responded_at, c.country_code, c.city, c.data_source
       FROM visit_requests v JOIN clinics c ON c.id = v.clinic_id WHERE ${where}`,
      params
    );

    const byStatus = { PENDING: 0, ACCEPTED: 0, ALTERNATIVE_TIME: 0, UNAVAILABLE: 0, EXPIRED: 0, CANCELLED: 0, ARRIVED: 0, COMPLETED: 0 };
    let responseTimeTotalMs = 0;
    let responseTimeCount = 0;
    let demoRequests = 0;
    let realRequests = 0;

    for (const r of reqs) {
      if (byStatus[r.status] !== undefined) byStatus[r.status] += 1;
      const created = Number(r.created_at);
      const responded = r.responded_at ? Number(r.responded_at) : null;
      if (responded && responded >= created) {
        responseTimeTotalMs += responded - created;
        responseTimeCount += 1;
      }
      if (r.data_source === 'DEMO') demoRequests += 1; else realRequests += 1;
    }

    const spotChecks = await db.queryAll(
      `SELECT e.result FROM clinic_verification_events e JOIN clinics c ON c.id = e.clinic_id
       WHERE ${where} AND e.verification_type = 'SPOT_CHECK'`,
      params
    );
    const spotPassed = spotChecks.filter((s) => s.result === 'PASSED').length;

    const avails = await db.queryAll(
      `SELECT a.*, c.clinic_status, c.country_code, c.city, c.data_source
       FROM doctor_availability a JOIN clinics c ON c.id = a.clinic_id WHERE ${where}`,
      params
    );

    const freshnessCounts = { FRESH: 0, STALE: 0, UNKNOWN: 0, OFFLINE: 0 };
    let totalWalkInCapacity = 0;
    const byCountry = {};
    const byCity = {};

    for (const a of avails) {
      const ev = evaluateAvailability(
        { ...a, last_updated_at: Number(a.last_updated_at || 0), verification_expiry: Number(a.verification_expiry || 0), expires_at: Number(a.expires_at || 0) },
        { clinic_status: a.clinic_status },
        now,
        config
      );
      freshnessCounts[ev.freshness] = (freshnessCounts[ev.freshness] || 0) + 1;
      if (ev.acceptingWalkInsNow && a.walk_in_capacity_remaining) totalWalkInCapacity += a.walk_in_capacity_remaining;

      const cc = a.country_code || 'UNKNOWN';
      if (!byCountry[cc]) byCountry[cc] = { doctors: 0, verifiedOnSite: 0, acceptingWalkIns: 0 };
      byCountry[cc].doctors += 1;
      if (ev.doctorVerifiedOnSite) byCountry[cc].verifiedOnSite += 1;
      if (ev.acceptingWalkInsNow) byCountry[cc].acceptingWalkIns += 1;

      const cityKey = `${cc}:${a.city}`;
      if (!byCity[cityKey]) byCity[cityKey] = { countryCode: cc, city: a.city, doctors: 0, verifiedOnSite: 0 };
      byCity[cityKey].doctors += 1;
      if (ev.doctorVerifiedOnSite) byCity[cityKey].verifiedOnSite += 1;
    }

    return {
      scope: {
        countryCode: filters.countryCode || null,
        region: filters.region || null,
        city: filters.city || null,
        dataSource: filters.dataSource || 'ALL',
      },
      dataBreakdown: { demoRequests, realRequests },
      totalRequests: reqs.length,
      confirmedCount: byStatus.ACCEPTED + byStatus.ARRIVED + byStatus.COMPLETED,
      alternativeOfferedCount: byStatus.ALTERNATIVE_TIME,
      declinedCount: byStatus.UNAVAILABLE,
      expiredCount: byStatus.EXPIRED,
      cancelledCount: byStatus.CANCELLED,
      confirmedArrivals: byStatus.ARRIVED + byStatus.COMPLETED,
      avgResponseSeconds: responseTimeCount > 0 ? Math.round(responseTimeTotalMs / responseTimeCount / 1000) : null,
      freshnessDistribution: freshnessCounts,
      manualVerificationAccuracyPct: spotChecks.length > 0 ? Math.round((spotPassed / spotChecks.length) * 100) : null,
      spotCheckSampleSize: spotChecks.length,
      currentOpenWalkInCapacity: totalWalkInCapacity,
      geographicCoverage: {
        countriesCount: Object.keys(byCountry).length,
        byCountry,
        byCity: Object.values(byCity),
      },
      note: 'Aggregate metrics contain zero patient identifiers and reflect observed platform events only; demo and real data are tracked separately.',
    };
  }

  return {
    config,
    isDemoEnvironment,
    getGeoCatalog,
    getEmergencyInfo,
    sweepExpirations,
    registerPatient,
    login,
    getUserById,
    updateOwnProfile,
    listClinics,
    listDoctors,
    getDoctorDetail,
    getDoctorDashboard,
    updateDoctorAvailability,
    createVisitRequest,
    listVisitRequests,
    getVisitRequest,
    respondToVisitRequest,
    patientActOnVisit,
    addVerifiedReview,
    adminCreateClinic,
    getAdminDashboard,
    updateClinicStatus,
    rotateClinicQr,
    adminVerifyDoctor,
    adminUpsertDoctorCredential,
    adminCreateDoctor,
    adminUpdateDoctor,
    lookupVisitByRef,
    computeAnalytics,
  };
}

module.exports = { createService, ApiError, VALID_SPECIALTIES };
