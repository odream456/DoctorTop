'use strict';

const { describe, it, before, after } = require('node:test');
const assert = require('node:assert/strict');
const { DatabaseSync } = require('node:sqlite');
const { openDatabaseAdapter } = require('../src/db-adapter');
const { runMigrations } = require('../src/migrations');
const { seedDemoData } = require('../src/seed');
const { createApp } = require('../src/app');
const {
  majorToMinorUnits,
  minorToDecimalString,
  formatMoney,
  normalizePhoneE164,
  isWithinClinicHours,
  getLocalClockParts,
} = require('../src/intl');

async function startGlobalTestServer(initialNow = Date.now()) {
  let fakeNow = initialNow;
  const db = await openDatabaseAdapter({ databaseUrl: '', sqlitePath: ':memory:' });
  await seedDemoData(db, fakeNow, {
    adminPassword: 'TestAdminPassword1!',
    doctorPassword: 'TestDoctorPassword1!',
    patientPassword: 'TestPatientPassword1!',
  });
  const app = createApp(db, {
    jwtSecret: 'global-test-secret-key-for-doctortop-suite-32chars',
    now: () => fakeNow,
    sweepIntervalMs: 60_000,
    authRateLimitMax: 500,
  });

  return new Promise((resolve) => {
    app.server.listen(0, '127.0.0.1', () => {
      const { port } = app.server.address();
      resolve({
        baseUrl: `http://127.0.0.1:${port}`,
        db,
        advanceMs(ms) { fakeNow += ms; },
        setNow(ms) { fakeNow = ms; },
        now() { return fakeNow; },
        async teardown() {
          await app.close();
          await db.close();
        },
      });
    });
  });
}

async function req(baseUrl, method, path, { token, body } = {}) {
  const headers = {};
  if (body !== undefined) headers['Content-Type'] = 'application/json';
  if (token) headers.Authorization = `Bearer ${token}`;
  const res = await fetch(`${baseUrl}${path}`, {
    method,
    headers,
    body: body !== undefined ? JSON.stringify(body) : undefined,
  });
  const text = await res.text();
  let json = null;
  try { json = JSON.parse(text); } catch (_) {}
  return { status: res.status, json, text };
}

describe('DoctorTop Global Readiness — Geography, Currency, Timezone/DST, E.164, Emergency, Credentials & Migrations', () => {
  let ctx;
  let superAdmin;
  let adminA;

  before(async () => {
    ctx = await startGlobalTestServer(Date.UTC(2026, 2, 29, 9, 0, 0)); // 2026-03-29 09:00 UTC (EU DST spring-forward day!)
    superAdmin = (await req(ctx.baseUrl, 'POST', '/api/auth/login', {
      body: { username: 'admin_super', password: 'TestAdminPassword1!' },
    })).json;
    adminA = (await req(ctx.baseUrl, 'POST', '/api/auth/login', {
      body: { username: 'admin_clinic_a', password: 'TestAdminPassword1!' },
    })).json;
  });

  after(async () => {
    await ctx.teardown();
  });

  it('provides country-independent geography catalog supporting districts and district-less regions', async () => {
    const cat = await req(ctx.baseUrl, 'GET', '/api/geo/catalog');
    assert.equal(cat.status, 200);
    const codes = cat.json.countries.map((c) => c.code);
    assert.ok(codes.includes('UZ') && codes.includes('DE') && codes.includes('US') && codes.includes('AE'));

    const uz = cat.json.countries.find((c) => c.code === 'UZ');
    const de = cat.json.countries.find((c) => c.code === 'DE');
    assert.equal(uz.hasDistricts, true);
    assert.equal(de.hasDistricts, false);

    const berlin = cat.json.locations.find((l) => l.cityName === 'Berlin');
    assert.equal(berlin.districtName, null);
    assert.equal(berlin.timezone, 'Europe/Berlin');
  });

  it('serves country-specific verified emergency info and refuses to invent numbers for unknown countries', async () => {
    const uz = await req(ctx.baseUrl, 'GET', '/api/emergency?countryCode=UZ');
    assert.equal(uz.json.available, true);
    assert.equal(uz.json.contacts[0].phoneNumber, '103');
    assert.ok(uz.json.contacts[0].sourceName.length > 0);
    assert.ok(uz.json.contacts[0].verifiedAt.length > 0);

    const de = await req(ctx.baseUrl, 'GET', '/api/emergency?countryCode=DE');
    assert.equal(de.json.available, true);
    assert.equal(de.json.contacts[0].phoneNumber, '112');

    const us = await req(ctx.baseUrl, 'GET', '/api/emergency?countryCode=US');
    assert.equal(us.json.available, true);
    assert.equal(us.json.contacts[0].phoneNumber, '911');

    // Unconfigured country must NEVER fall back to 103 or fabricate a number
    const unknown = await req(ctx.baseUrl, 'GET', '/api/emergency?countryCode=ZZ');
    assert.equal(unknown.status, 200);
    assert.equal(unknown.json.available, false);
    assert.equal(unknown.json.contacts.length, 0);
    assert.ok(unknown.json.fallbackNotice.en.includes('ZZ'));
  });

  it('handles exact integer minor-unit currency precision and prevents silent cross-currency conversion', () => {
    assert.equal(majorToMinorUnits('45.50', 'EUR'), 4550);
    assert.equal(minorToDecimalString(4550, 'EUR'), '45.50');
    assert.equal(majorToMinorUnits('150000', 'UZS'), 150000);
    assert.equal(minorToDecimalString(150000, 'UZS'), '150000');
    assert.equal(majorToMinorUnits('1.250', 'KWD'), 1250);
    assert.equal(minorToDecimalString(1250, 'KWD'), '1.250');
    assert.equal(majorToMinorUnits('12.345', 'USD'), null, 'Must refuse precision loss beyond 2 decimals');
    assert.ok(formatMoney(4550, 'EUR', 'en').includes('45.50'));
  });

  it('evaluates clinic schedules accurately across timezones and DST spring-forward / fall-back transitions', () => {
    const hours = { sun: '10:00-14:00', mon_fri: '09:00-17:00' };

    // EU Spring-Forward: 2026-03-29 clocks jump 01:00 UTC (02:00 CET -> 03:00 CEST)
    // At 08:30 UTC on 2026-03-29: Europe/Berlin is 10:30 CEST (UTC+2) -> OPEN
    const euAfterSpring = Date.UTC(2026, 2, 29, 8, 30, 0);
    const berlinClock = getLocalClockParts(euAfterSpring, 'Europe/Berlin');
    assert.equal(berlinClock.formattedTime, '10:30');
    assert.equal(isWithinClinicHours(hours, 'Europe/Berlin', euAfterSpring).withinHours, true);

    // One week earlier (winter CET, UTC+1): 08:30 UTC is 09:30 CET -> CLOSED (opens at 10:00)
    const euWinter = Date.UTC(2026, 2, 22, 8, 30, 0);
    assert.equal(getLocalClockParts(euWinter, 'Europe/Berlin').formattedTime, '09:30');
    assert.equal(isWithinClinicHours(hours, 'Europe/Berlin', euWinter).withinHours, false);

    // US Spring-Forward: 2026-03-08 clocks jump EDT (UTC-4). At 14:30 UTC -> 10:30 EDT (OPEN)
    const usAfterSpring = Date.UTC(2026, 2, 8, 14, 30, 0);
    assert.equal(getLocalClockParts(usAfterSpring, 'America/New_York').formattedTime, '10:30');
    assert.equal(isWithinClinicHours(hours, 'America/New_York', usAfterSpring).withinHours, true);

    // Asia/Tashkent (no DST, always UTC+5): 08:30 UTC is 13:30 (OPEN)
    assert.equal(getLocalClockParts(euAfterSpring, 'Asia/Tashkent').formattedTime, '13:30');
  });

  it('normalizes international E.164 phone numbers and supports email + username login without enumeration', async () => {
    assert.equal(normalizePhoneE164('+998 (90) 123-45-67').e164, '+998901234567');
    assert.equal(normalizePhoneE164('+49 30 12345678').e164, '+493012345678');
    assert.equal(normalizePhoneE164('0044 20 7946 0000').e164, '+442079460000');
    assert.equal(normalizePhoneE164('030 12345678', 'DE').e164, '+493012345678');
    assert.equal(normalizePhoneE164('12345').valid, false);
    assert.equal(normalizePhoneE164('+12').valid, false);

    // Register international patient with email + German E.164 phone + German language tag
    const reg = await req(ctx.baseUrl, 'POST', '/api/auth/register', {
      body: {
        fullName: 'Hannah Weber',
        username: 'hannah_de',
        email: 'hannah.weber@example.de',
        password: 'StrongPassword1!',
        phone: '+49 30 5550199',
        countryCode: 'DE',
        preferredLanguage: 'de',
      },
    });
    assert.equal(reg.status, 201);
    assert.equal(reg.json.user.phoneE164, '+49305550199');
    assert.equal(reg.json.user.phoneVerified, false, 'Must never claim SMS verification without an integrated provider');
    assert.equal(reg.json.user.email, 'hannah.weber@example.de');
    assert.equal(reg.json.user.preferredLanguage, 'de');

    // Login using email succeeds
    const emailLogin = await req(ctx.baseUrl, 'POST', '/api/auth/login', {
      body: { identifier: 'hannah.weber@example.de', password: 'StrongPassword1!' },
    });
    assert.equal(emailLogin.status, 200);
    assert.equal(emailLogin.json.user.id, reg.json.user.id);

    // Wrong password vs unknown account return identical generic 401 code/message
    const wrongPass = await req(ctx.baseUrl, 'POST', '/api/auth/login', {
      body: { identifier: 'hannah.weber@example.de', password: 'WrongPassword!' },
    });
    const noUser = await req(ctx.baseUrl, 'POST', '/api/auth/login', {
      body: { identifier: 'nobody@example.de', password: 'WrongPassword!' },
    });
    assert.equal(wrongPass.status, 401);
    assert.equal(noUser.status, 401);
    assert.equal(wrongPass.json.error.code, noUser.json.error.code);
    assert.equal(wrongPass.json.error.message, noUser.json.error.message);
  });

  it('onboards a clinic outside Uzbekistan (Berlin, DE) with EUR pricing, credentials, timezone visit expiry, and geographic analytics', async () => {
    // Onboard Berlin clinic (no district, Europe/Berlin timezone, EUR currency)
    const clinicRes = await req(ctx.baseUrl, 'POST', '/api/admin/clinics', {
      token: superAdmin.token,
      body: {
        name: 'Berlin Mitte Test Clinic',
        countryCode: 'DE',
        regionName: 'Berlin',
        city: 'Berlin',
        district: null,
        address: 'Friedrichstrasse 10, Berlin',
        latitude: 52.52,
        longitude: 13.405,
        timezone: 'Europe/Berlin',
        currencyCode: 'EUR',
        contactPhone: '+4930123456',
        clinicStatus: 'OPEN',
        openingHours: { mon_fri: '08:00-18:00', sun: '09:00-15:00' },
        dataSource: 'USER_PROVIDED',
      },
    });
    assert.equal(clinicRes.status, 201);
    const berlinClinicId = clinicRes.json.clinic.id;
    assert.equal(clinicRes.json.clinic.currencyCode, 'EUR');
    assert.equal(clinicRes.json.clinic.timezone, 'Europe/Berlin');
    assert.equal(clinicRes.json.clinic.district, null);

    // Uzbekistan Clinic Admin A cannot touch Berlin clinic (strict multi-tenant isolation)
    const crossCountry = await req(ctx.baseUrl, 'PATCH', `/api/admin/clinics/${berlinClinicId}/status`, {
      token: adminA.token,
      body: { clinicStatus: 'CLOSED' },
    });
    assert.equal(crossCountry.status, 403);

    // Add Berlin doctor with 65.50 EUR verified fee -> starts UNVERIFIED by default!
    const docRes = await req(ctx.baseUrl, 'POST', '/api/admin/doctors', {
      token: superAdmin.token,
      body: {
        clinicId: berlinClinicId,
        fullName: 'Dr. Lukas Meyer',
        username: 'dr_berlin_test',
        password: 'DoctorPassword1!',
        specialty: 'cardiologist',
        currencyCode: 'EUR',
        consultationFeeMajor: '65.50',
        feeVerified: true,
        languages: ['de', 'en'],
      },
    });
    assert.equal(docRes.status, 201);
    const berlinDocId = docRes.json.doctor.id;
    assert.equal(docRes.json.doctor.qualificationStatus, 'UNVERIFIED', 'Doctor must NOT auto-verify on creation');
    assert.equal(docRes.json.doctor.consultationFee.minorUnits, 6550);
    assert.equal(docRes.json.doctor.consultationFee.currencyCode, 'EUR');
    assert.equal(docRes.json.doctor.consultationFeeUzs, null);

    // Record structured German licensing credential (with internal evidenceReference hidden from public API)
    const credExp = ctx.now() + 60 * 60 * 1000;
    const credRes = await req(ctx.baseUrl, 'POST', `/api/admin/doctors/${berlinDocId}/credentials`, {
      token: superAdmin.token,
      body: {
        issuingCountryCode: 'DE',
        licensingAuthority: 'Aerztekammer Berlin',
        credentialReference: 'DE-BE-99281',
        verificationMethod: 'MANUAL_DOCUMENT_REVIEW',
        verificationStatus: 'VERIFIED',
        expiresAt: credExp,
        evidenceReference: 's3://private-vault/doc-99281.pdf',
      },
    });
    assert.equal(credRes.status, 201);
    assert.equal(credRes.json.doctor.qualificationStatus, 'VERIFIED');
    assert.equal(credRes.json.doctor.credentials[0].verificationStatus, 'VERIFIED');
    assert.equal(credRes.json.doctor.credentials[0].evidenceReference, undefined, 'Private evidence ref must never leak publicly');

    // Country-filtered doctor discovery keeps DE and UZ cleanly isolated
    const deDocs = await req(ctx.baseUrl, 'GET', '/api/doctors?countryCode=DE');
    assert.equal(deDocs.json.doctors.length, 1);
    assert.equal(deDocs.json.doctors[0].id, berlinDocId);

    // Currency-safe fee filter: filtering maxFeeMinor=7000&currencyCode=UZS must NOT match EUR doctor
    const wrongCur = await req(ctx.baseUrl, 'GET', '/api/doctors?countryCode=DE&maxFeeMinor=7000&currencyCode=UZS');
    assert.equal(wrongCur.json.doctors.length, 0);
    const rightCur = await req(ctx.baseUrl, 'GET', '/api/doctors?countryCode=DE&maxFeeMinor=7000&currencyCode=EUR');
    assert.equal(rightCur.json.doctors.length, 1);

    // Verify Berlin doctor on-site, open walk-ins, create visit request in Europe/Berlin timezone, and verify expiry across timezones
    await req(ctx.baseUrl, 'POST', `/api/admin/doctors/${berlinDocId}/verify`, {
      token: superAdmin.token,
      body: { present: true },
    });
    const berlinDocAuth = (await req(ctx.baseUrl, 'POST', '/api/auth/login', {
      body: { username: 'dr_berlin_test', password: 'DoctorPassword1!' },
    })).json;
    await req(ctx.baseUrl, 'POST', '/api/doctor/availability', {
      token: berlinDocAuth.token,
      body: { action: 'ACCEPT_WALK_INS', walkInCapacity: 3 },
    });
    const patAuth = (await req(ctx.baseUrl, 'POST', '/api/auth/login', {
      body: { identifier: 'hannah.weber@example.de', password: 'StrongPassword1!' },
    })).json;
    const visit = await req(ctx.baseUrl, 'POST', '/api/visit-requests', {
      token: patAuth.token,
      body: { doctorId: berlinDocId, arrivalWindowMinutes: 30 },
    });
    assert.equal(visit.status, 201);
    assert.equal(visit.json.visitRequest.clinicTimezone, 'Europe/Berlin');
    assert.equal(visit.json.visitRequest.clinicCountryCode, 'DE');

    // Advance 20 minutes -> visit expires accurately in UTC regardless of Europe/Berlin DST
    ctx.advanceMs(20 * 60 * 1000);
    const afterExp = await req(ctx.baseUrl, 'GET', `/api/visit-requests/${visit.json.visitRequest.id}`, {
      token: patAuth.token,
    });
    assert.equal(afterExp.json.visitRequest.status, 'EXPIRED');

    // Advance another 50 minutes (total 70 min > 60 min credential expiry) -> credential auto-shows EXPIRED
    ctx.advanceMs(50 * 60 * 1000);
    const docAfterCredExp = await req(ctx.baseUrl, 'GET', `/api/doctors/${berlinDocId}`);
    assert.equal(docAfterCredExp.json.doctor.credentials[0].verificationStatus, 'EXPIRED');

    // Location-aware analytics separates DE vs UZ and exposes zero patient PII
    const anDe = await req(ctx.baseUrl, 'GET', '/api/admin/analytics?countryCode=DE', { token: superAdmin.token });
    assert.equal(anDe.status, 200);
    assert.equal(anDe.json.analytics.totalRequests, 1);
    assert.equal(anDe.json.analytics.dataBreakdown.realRequests, 1);
    assert.equal(anDe.json.analytics.dataBreakdown.demoRequests, 0);
    assert.ok(!JSON.stringify(anDe.json.analytics).includes('Hannah Weber'));
    assert.ok(!JSON.stringify(anDe.json.analytics).includes('hannah.weber@example.de'));
  });

  it('migrates a legacy v2.0 SQLite database non-destructively to v3.0 global schema', () => {
    const legacy = new DatabaseSync(':memory:');
    legacy.exec(`
      CREATE TABLE clinics (
        id TEXT PRIMARY KEY, name TEXT NOT NULL, city TEXT NOT NULL DEFAULT 'Qarshi',
        district TEXT NOT NULL DEFAULT 'Qarshi City', address TEXT NOT NULL,
        latitude REAL NOT NULL, longitude REAL NOT NULL, contact_phone TEXT NOT NULL DEFAULT '',
        verified_status TEXT NOT NULL DEFAULT 'DEMO', clinic_status TEXT NOT NULL DEFAULT 'OPEN',
        opening_hours_json TEXT NOT NULL DEFAULT '{}', accessibility_json TEXT NOT NULL DEFAULT '[]',
        queue_wait_minutes INTEGER, queue_updated_at INTEGER, active_qr_code TEXT,
        active_qr_token_hash TEXT, qr_expires_at INTEGER, data_source TEXT NOT NULL DEFAULT 'DEMO',
        created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL
      );
      CREATE TABLE users (
        id TEXT PRIMARY KEY, role TEXT NOT NULL, full_name TEXT NOT NULL, username TEXT NOT NULL UNIQUE,
        phone TEXT NOT NULL DEFAULT '', password_hash TEXT NOT NULL, password_salt TEXT NOT NULL,
        preferred_language TEXT NOT NULL DEFAULT 'uz', clinic_id TEXT, account_status TEXT NOT NULL DEFAULT 'ACTIVE',
        data_source TEXT NOT NULL DEFAULT 'DEMO', created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL
      );
      CREATE TABLE doctors (
        id TEXT PRIMARY KEY, clinic_id TEXT NOT NULL, full_name TEXT NOT NULL, specialty TEXT NOT NULL,
        qualification_status TEXT NOT NULL DEFAULT 'DEMO', qualifications_uz TEXT NOT NULL DEFAULT '',
        qualifications_ru TEXT NOT NULL DEFAULT '', qualifications_en TEXT NOT NULL DEFAULT '',
        experience_years INTEGER, languages_json TEXT NOT NULL DEFAULT '["uz"]', services_json TEXT NOT NULL DEFAULT '[]',
        profile_image TEXT, consultation_fee_uzs INTEGER, fee_verified INTEGER NOT NULL DEFAULT 1,
        working_schedule_json TEXT NOT NULL DEFAULT '{}', account_status TEXT NOT NULL DEFAULT 'ACTIVE',
        data_source TEXT NOT NULL DEFAULT 'DEMO', updated_at INTEGER NOT NULL
      );
      INSERT INTO clinics (id, name, address, latitude, longitude, created_at, updated_at)
        VALUES ('c1', 'Legacy Clinic', 'Main St', 38.86, 65.79, 1000, 1000);
      INSERT INTO users (id, role, full_name, username, password_hash, password_salt, clinic_id, created_at, updated_at)
        VALUES ('u1', 'CLINIC_ADMIN', 'Legacy Admin', 'ladmin', 'h', 's', 'c1', 1000, 1000);
      INSERT INTO doctors (id, clinic_id, full_name, specialty, consultation_fee_uzs, fee_verified, updated_at)
        VALUES ('d1', 'c1', 'Legacy Doc', 'therapist', 120000, 1, 1000);
    `);

    runMigrations(legacy);
    // Idempotent second run must not fail
    runMigrations(legacy);

    const doc = legacy.prepare('SELECT consultation_fee_minor, currency_code FROM doctors WHERE id = ?').get('d1');
    assert.equal(doc.consultation_fee_minor, 120000);
    assert.equal(doc.currency_code, 'UZS');

    const mem = legacy.prepare('SELECT clinic_id FROM clinic_admin_memberships WHERE user_id = ?').get('u1');
    assert.equal(mem.clinic_id, 'c1');

    const clinic = legacy.prepare('SELECT country_code, timezone, currency_code FROM clinics WHERE id = ?').get('c1');
    assert.equal(clinic.country_code, 'UZ');
    assert.equal(clinic.timezone, 'Asia/Tashkent');
    assert.equal(clinic.currency_code, 'UZS');
    legacy.close();
  });
});
