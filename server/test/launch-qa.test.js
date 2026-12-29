'use strict';

const { describe, it } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const { openDatabaseAdapter, toPostgresPlaceholders } = require('../src/db-adapter');
const { seedGlobalCatalog, seedDemoData } = require('../src/seed');
const { createApp } = require('../src/app');
const { createJwt } = require('../src/auth');

async function req(baseUrl, method, urlPath, { token, body } = {}) {
  const headers = {};
  if (body !== undefined) headers['Content-Type'] = 'application/json';
  if (token) headers.Authorization = `Bearer ${token}`;
  const res = await fetch(`${baseUrl}${urlPath}`, {
    method,
    headers,
    body: body !== undefined ? JSON.stringify(body) : undefined,
  });
  const text = await res.text();
  let json = null;
  try { json = JSON.parse(text); } catch (_) {}
  return { status: res.status, json, text };
}

async function bootServer(db, opts = {}) {
  const app = createApp(db, {
    jwtSecret: opts.jwtSecret || 'launch-qa-secret-key-at-least-32-characters-long',
    now: opts.now || (() => Date.now()),
    jwtTtlSec: opts.jwtTtlSec || 3600,
    sweepIntervalMs: 60_000,
    authRateLimitMax: 500,
  });
  return new Promise((resolve) => {
    app.server.listen(0, '127.0.0.1', () => {
      const { port } = app.server.address();
      resolve({ baseUrl: `http://127.0.0.1:${port}`, app });
    });
  });
}

describe('DoctorTop Launch QA — Registration, Security Hardening, Go-Ready Regressions & Restart Persistence', () => {
  it('separates global catalog from opt-in demo seeding and never seeds default admin credentials', async () => {
    const db = await openDatabaseAdapter({ databaseUrl: '', sqlitePath: ':memory:' });
    await seedGlobalCatalog(db);

    const countries = await db.queryAll('SELECT code FROM countries');
    const clinics = await db.queryAll('SELECT id FROM clinics');
    const users = await db.queryAll('SELECT id FROM users');
    assert.ok(countries.length >= 7, 'Global country catalog must initialize without demo data');
    assert.equal(clinics.length, 0, 'Demo clinics must NOT exist unless SEED_DEMO=true');
    assert.equal(users.length, 0, 'No default admin or user accounts when demo seeding is off');

    // Now opt-in demo seeding WITHOUT DEMO_ADMIN_PASSWORD -> clinics seeded, ZERO admin accounts created
    await seedDemoData(db, Date.now(), {});
    const demoAdmins = await db.queryAll("SELECT id FROM users WHERE role IN ('CLINIC_ADMIN', 'SUPER_ADMIN')");
    assert.equal(demoAdmins.length, 0, 'No admin accounts should be seeded without an explicit DEMO_ADMIN_PASSWORD');
    await db.close();
  });

  it('tests full patient registration, validation, token expiration, and persistence across backend restart', async () => {
    const tmpDir = fs.mkdtempSync(path.join(os.tmpdir(), 'doctortop-persist-'));
    const sqlitePath = path.join(tmpDir, 'persist.sqlite');
    const secret = 'restart-persistence-jwt-secret-32-chars-minimum';

    try {
      // Instance 1: Register brand-new patient account (not a seeded demo account)
      const db1 = await openDatabaseAdapter({ databaseUrl: '', sqlitePath });
      await seedGlobalCatalog(db1);
      const { baseUrl: url1, app: app1 } = await bootServer(db1, { jwtSecret: secret });

      // Missing fields, weak password, invalid email, invalid phone
      assert.equal((await req(url1, 'POST', '/api/auth/register', { body: { username: 'only_u' } })).status, 400);
      assert.equal((await req(url1, 'POST', '/api/auth/register', { body: { fullName: 'A', username: 'newpat', password: '123' } })).status, 400);
      assert.equal((await req(url1, 'POST', '/api/auth/register', { body: { fullName: 'A', username: 'newpat', email: 'bad-email', password: 'StrongPassword1!' } })).status, 400);
      assert.equal((await req(url1, 'POST', '/api/auth/register', { body: { fullName: 'A', username: 'newpat', phone: 'abc', password: 'StrongPassword1!' } })).status, 400);

      // Valid new patient registration
      const reg = await req(url1, 'POST', '/api/auth/register', {
        body: {
          fullName: 'Judge Test Patient',
          username: 'judge_patient_01',
          email: 'judge01@example.org',
          password: 'JudgePassword123!',
          phone: '+998901234567',
          countryCode: 'UZ',
          preferredLanguage: 'en',
        },
      });
      assert.equal(reg.status, 201);
      assert.equal(reg.json.user.role, 'PATIENT', 'Public registration must strictly assign PATIENT role');
      assert.equal(reg.json.user.phoneVerified, false);

      // Duplicate username & duplicate email rejected
      assert.equal((await req(url1, 'POST', '/api/auth/register', {
        body: { fullName: 'Dup', username: 'judge_patient_01', password: 'AnotherPassword1!' },
      })).status, 409);
      assert.equal((await req(url1, 'POST', '/api/auth/register', {
        body: { fullName: 'Dup2', username: 'judge_patient_02', email: 'judge01@example.org', password: 'AnotherPassword1!' },
      })).status, 409);

      // Expired JWT rejected
      const expiredToken = createJwt({ sub: reg.json.user.id, role: 'PATIENT' }, secret, -10);
      assert.equal((await req(url1, 'GET', '/api/auth/me', { token: expiredToken })).status, 401);

      // Session check succeeds with valid token
      const me1 = await req(url1, 'GET', '/api/auth/me', { token: reg.json.token });
      assert.equal(me1.status, 200);
      assert.equal(me1.json.user.username, 'judge_patient_01');

      // Completely shut down backend instance 1
      await app1.close();
      await db1.close();

      // Instance 2: Restart backend against the same persistent DB
      const db2 = await openDatabaseAdapter({ databaseUrl: '', sqlitePath });
      await seedGlobalCatalog(db2);
      const { baseUrl: url2, app: app2 } = await bootServer(db2, { jwtSecret: secret });

      // Existing token still restores session & fresh login succeeds after restart
      const me2 = await req(url2, 'GET', '/api/auth/me', { token: reg.json.token });
      assert.equal(me2.status, 200);
      assert.equal(me2.json.user.email, 'judge01@example.org');

      const loginAgain = await req(url2, 'POST', '/api/auth/login', {
        body: { identifier: 'judge_patient_01', password: 'JudgePassword123!' },
      });
      assert.equal(loginAgain.status, 200);
      assert.equal(loginAgain.json.user.role, 'PATIENT');

      await app2.close();
      await db2.close();
    } finally {
      fs.rmSync(tmpDir, { recursive: true, force: true });
    }
  });

  it('prevents fee auto-verification and blocks spoofed REGISTRY_API credentials', async () => {
    const db = await openDatabaseAdapter({ databaseUrl: '', sqlitePath: ':memory:' });
    await seedDemoData(db, Date.now(), {
      adminPassword: 'TestAdminPassword1!',
      doctorPassword: 'TestDoctorPassword1!',
    });
    const { baseUrl, app } = await bootServer(db);
    try {
      const admin = (await req(baseUrl, 'POST', '/api/auth/login', {
        body: { username: 'admin_clinic_a', password: 'TestAdminPassword1!' },
      })).json;

      // Entering a consultation fee without feeVerified: true must NOT mark fee verified
      const created = await req(baseUrl, 'POST', '/api/admin/doctors', {
        token: admin.token,
        body: {
          fullName: 'Dr. Unverified Fee Test',
          username: 'doc_unver_fee',
          password: 'DoctorPassword1!',
          specialty: 'therapist',
          consultationFeeMajor: '120000',
        },
      });
      assert.equal(created.status, 201);
      assert.equal(created.json.doctor.feeVerified, false);
      assert.equal(created.json.doctor.consultationFee, null);

      // Spoofing REGISTRY_API when no real registry exists must return 501
      const fakeReg = await req(baseUrl, 'POST', `/api/admin/doctors/${created.json.doctor.id}/credentials`, {
        token: admin.token,
        body: {
          issuingCountryCode: 'UZ',
          licensingAuthority: 'Ministry of Health',
          credentialReference: 'LIC-001',
          verificationMethod: 'REGISTRY_API',
          verificationStatus: 'VERIFIED',
        },
      });
      assert.equal(fakeReg.status, 501);
      assert.equal(fakeReg.json.error.code, 'REGISTRY_INTEGRATION_NOT_CONFIGURED');
    } finally {
      await app.close();
      await db.close();
    }
  });

  it('fixes all Go-Ready lifecycle regressions: ACCEPT checks walk-ins, ACCEPT_ALTERNATIVE rechecks availability, and shift-end/closure cancel ACCEPTED visits', async () => {
    let fakeNow = Date.now();
    const db = await openDatabaseAdapter({ databaseUrl: '', sqlitePath: ':memory:' });
    await seedDemoData(db, fakeNow, {
      adminPassword: 'TestAdminPassword1!',
      doctorPassword: 'TestDoctorPassword1!',
    });
    const { baseUrl, app } = await bootServer(db, { now: () => fakeNow });

    try {
      const pat = (await req(baseUrl, 'POST', '/api/auth/register', {
        body: { fullName: 'Live Patient', username: 'live_pat_1', password: 'StrongPassword1!' },
      })).json;
      const doc = (await req(baseUrl, 'POST', '/api/auth/login', {
        body: { username: 'doctor_demo', password: 'TestDoctorPassword1!' },
      })).json;
      const admin = (await req(baseUrl, 'POST', '/api/auth/login', {
        body: { username: 'admin_clinic_a', password: 'TestAdminPassword1!' },
      })).json;

      // Regression 1: Doctor pauses walk-ins (MARK_BUSY) -> ACCEPT must be rejected with 409 NOT_ACCEPTING_WALK_INS
      const r1 = await req(baseUrl, 'POST', '/api/visit-requests', {
        token: pat.token,
        body: { doctorId: 'doc-cardio-demo', arrivalWindowMinutes: 30 },
      });
      assert.equal(r1.status, 201);

      await req(baseUrl, 'POST', '/api/doctor/availability', {
        token: doc.token,
        body: { action: 'MARK_BUSY' },
      });
      const badAccept = await req(baseUrl, 'POST', `/api/visit-requests/${r1.json.visitRequest.id}/respond`, {
        token: doc.token,
        body: { action: 'ACCEPT' },
      });
      assert.equal(badAccept.status, 409);
      assert.equal(badAccept.json.error.code, 'NOT_ACCEPTING_WALK_INS');

      // Regression 2: Clinic offers ALTERNATIVE_TIME while doctor is BUSY -> patient accepting alternative must be rejected until doctor accepts walk-ins
      const altOffer = await req(baseUrl, 'POST', `/api/visit-requests/${r1.json.visitRequest.id}/respond`, {
        token: admin.token,
        body: {
          action: 'ALTERNATIVE_TIME',
          alternativeStart: fakeNow + 45 * 60_000,
          alternativeEnd: fakeNow + 75 * 60_000,
        },
      });
      assert.equal(altOffer.status, 200);

      const badAltAccept = await req(baseUrl, 'POST', `/api/visit-requests/${r1.json.visitRequest.id}/patient-action`, {
        token: pat.token,
        body: { action: 'ACCEPT_ALTERNATIVE' },
      });
      assert.equal(badAltAccept.status, 409);
      assert.equal(badAltAccept.json.error.code, 'NOT_ACCEPTING_WALK_INS');

      // Doctor re-opens walk-ins -> patient can now accept alternative cleanly
      await req(baseUrl, 'POST', '/api/doctor/availability', {
        token: doc.token,
        body: { action: 'ACCEPT_WALK_INS', walkInCapacity: 3 },
      });
      const goodAltAccept = await req(baseUrl, 'POST', `/api/visit-requests/${r1.json.visitRequest.id}/patient-action`, {
        token: pat.token,
        body: { action: 'ACCEPT_ALTERNATIVE' },
      });
      assert.equal(goodAltAccept.status, 200);
      assert.equal(goodAltAccept.json.visitRequest.status, 'ACCEPTED');

      // Regression 3A: Doctor ends shift -> ACCEPTED visit must be CANCELLED immediately (not left active!)
      await req(baseUrl, 'POST', '/api/doctor/availability', {
        token: doc.token,
        body: { action: 'END_SHIFT' },
      });
      const afterShiftEnd = await req(baseUrl, 'GET', `/api/visit-requests/${r1.json.visitRequest.id}`, {
        token: pat.token,
      });
      assert.equal(afterShiftEnd.json.visitRequest.status, 'CANCELLED');

      // Regression 3B: Clinic closes unexpectedly -> ACCEPTED visit for another doctor in clinic must be CANCELLED!
      const r2 = await req(baseUrl, 'POST', '/api/visit-requests', {
        token: pat.token,
        body: { doctorId: 'doc-peds-demo', arrivalWindowMinutes: 30 },
      });
      assert.equal(r2.status, 201);
      const acc2 = await req(baseUrl, 'POST', `/api/visit-requests/${r2.json.visitRequest.id}/respond`, {
        token: admin.token,
        body: { action: 'ACCEPT' },
      });
      assert.equal(acc2.status, 200);
      assert.equal(acc2.json.visitRequest.status, 'ACCEPTED');

      await req(baseUrl, 'PATCH', '/api/admin/clinics/clinic-qarshi-central-demo/status', {
        token: admin.token,
        body: { clinicStatus: 'TEMPORARILY_CLOSED' },
      });
      const afterClinicClose = await req(baseUrl, 'GET', `/api/visit-requests/${r2.json.visitRequest.id}`, {
        token: pat.token,
      });
      assert.equal(afterClinicClose.json.visitRequest.status, 'CANCELLED');
    } finally {
      await app.close();
      await db.close();
    }
  });

  it('translates SQL placeholders cleanly for PostgreSQL without touching quoted strings', () => {
    const sql = "SELECT * FROM users WHERE username = ? AND note != 'why?' AND role = ?";
    assert.equal(
      toPostgresPlaceholders(sql),
      "SELECT * FROM users WHERE username = $1 AND note != 'why?' AND role = $2"
    );
  });
});
