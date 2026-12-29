'use strict';

const { describe, it, before, after } = require('node:test');
const assert = require('node:assert/strict');
const http = require('node:http');
const { openDatabaseAdapter } = require('../src/db-adapter');
const { seedDemoData } = require('../src/seed');
const { createApp } = require('../src/app');

async function startTestServer() {
  let fakeNow = Date.now();
  const db = await openDatabaseAdapter({ databaseUrl: '', sqlitePath: ':memory:' });
  await seedDemoData(db, fakeNow, {
    adminPassword: 'TestAdminPassword1!',
    doctorPassword: 'TestDoctorPassword1!',
    patientPassword: 'TestPatientPassword1!',
  });
  const app = createApp(db, {
    jwtSecret: 'test-secret-key-for-doctortop-automated-suite-32chars',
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
        app,
        advanceMs(ms) {
          fakeNow += ms;
        },
        now() {
          return fakeNow;
        },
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
  try { json = JSON.parse(text); } catch (_) { /* html/text */ }
  return { status: res.status, json, text };
}

async function loginAs(baseUrl, username, password) {
  const r = await req(baseUrl, 'POST', '/api/auth/login', { body: { username, password } });
  assert.equal(r.status, 200, `Login failed for ${username}: ${r.text}`);
  return r.json;
}

describe('DoctorTop Backend — Trust Engine, Go-Ready Confirmation, RBAC & Edge Cases', () => {
  let ctx;
  let patientAuth;
  let patient2Auth;
  let doctorAuth;
  let doctorNeuroAuth;
  let adminAAuth;
  let adminBAuth;

  before(async () => {
    ctx = await startTestServer();
    patientAuth = await loginAs(ctx.baseUrl, 'patient_demo', 'TestPatientPassword1!');
    const reg2 = await req(ctx.baseUrl, 'POST', '/api/auth/register', {
      body: { fullName: 'Second Patient', username: 'patient_two', password: 'Password123!', preferredLanguage: 'uz' },
    });
    assert.equal(reg2.status, 201);
    patient2Auth = reg2.json;
    doctorAuth = await loginAs(ctx.baseUrl, 'doctor_demo', 'TestDoctorPassword1!');
    doctorNeuroAuth = await loginAs(ctx.baseUrl, 'doctor_neuro', 'TestDoctorPassword1!');
    adminAAuth = await loginAs(ctx.baseUrl, 'admin_clinic_a', 'TestAdminPassword1!');
    adminBAuth = await loginAs(ctx.baseUrl, 'admin_clinic_b', 'TestAdminPassword1!');
  });

  after(async () => {
    await ctx.teardown();
  });

  it('serves health check with demoMode flag, web portal HTML, and zero fabricated reviews/wait times', async () => {
    const h = await req(ctx.baseUrl, 'GET', '/api/health');
    assert.equal(h.status, 200);
    assert.equal(h.json.product, 'DoctorTop');
    assert.equal(h.json.demoMode, true);

    const web = await req(ctx.baseUrl, 'GET', '/admin');
    assert.equal(web.status, 200);
    assert.match(web.text, /DoctorTop — Clinic Admin Command Center/);

    const docs = await req(ctx.baseUrl, 'GET', '/api/doctors');
    assert.equal(docs.status, 200);
    assert.ok(docs.json.doctors.length >= 5);
    for (const d of docs.json.doctors) {
      assert.equal(d.dataSource, 'DEMO');
      assert.equal(d.reviewSummary.count, 0, 'No fabricated reviews should exist');
      assert.equal(d.queueWaitAvailable, false, 'No fabricated wait times should exist');
      assert.equal(d.passwordHash, undefined);
    }
  });

  it('enforces strong passwords and strict RBAC across patients, doctors, and clinic admins', async () => {
    const weak = await req(ctx.baseUrl, 'POST', '/api/auth/register', {
      body: { fullName: 'Weak', username: 'weakuser', password: '123' },
    });
    assert.equal(weak.status, 400);

    // Unauthenticated protected route
    const noAuth = await req(ctx.baseUrl, 'GET', '/api/visit-requests');
    assert.equal(noAuth.status, 401);

    // Patient cannot edit doctor availability or view admin dashboard
    const pAvail = await req(ctx.baseUrl, 'POST', '/api/doctor/availability', {
      token: patientAuth.token,
      body: { action: 'ACCEPT_WALK_INS' },
    });
    assert.equal(pAvail.status, 403);

    const pAdmin = await req(ctx.baseUrl, 'GET', '/api/admin/dashboard', { token: patientAuth.token });
    assert.equal(pAdmin.status, 403);

    // Doctor cannot rotate clinic QR or update clinic opening status
    const dQr = await req(ctx.baseUrl, 'POST', '/api/admin/clinics/clinic-qarshi-central-demo/qr/rotate', {
      token: doctorAuth.token,
    });
    assert.equal(dQr.status, 403);

    // Clinic Admin A cannot manage Clinic B or Clinic B's doctors
    const crossClinic = await req(ctx.baseUrl, 'PATCH', '/api/admin/clinics/clinic-nasaf-family-demo/status', {
      token: adminAAuth.token,
      body: { clinicStatus: 'CLOSED' },
    });
    assert.equal(crossClinic.status, 403);

    const crossDoc = await req(ctx.baseUrl, 'POST', '/api/admin/doctors/doc-therapist-demo/verify', {
      token: adminAAuth.token,
      body: { present: false },
    });
    assert.equal(crossDoc.status, 403);
  });

  it('enforces multi-signal Verified Availability Trust Engine (no GPS-only bypass) and freshness expiry', async () => {
    // Rotate Clinic B QR as Admin B
    const qrRes = await req(ctx.baseUrl, 'POST', '/api/admin/clinics/clinic-nasaf-family-demo/qr/rotate', {
      token: adminBAuth.token,
    });
    assert.equal(qrRes.status, 200);
    const activeCode = qrRes.json.qrVerification.code;
    assert.match(activeCode, /^\d{6}$/);

    // Neurologist starts shift -> ON_SITE_UNCONFIRMED (cannot accept walk-ins yet)
    const start = await req(ctx.baseUrl, 'POST', '/api/doctor/availability', {
      token: doctorNeuroAuth.token,
      body: { action: 'START_SHIFT', walkInCapacity: 2 },
    });
    assert.equal(start.status, 200);
    assert.equal(start.json.doctor.availability.onSiteStatus, 'ON_SITE_UNCONFIRMED');
    assert.equal(start.json.doctor.availability.doctorVerifiedOnSite, false);

    const premWalkIn = await req(ctx.baseUrl, 'POST', '/api/doctor/availability', {
      token: doctorNeuroAuth.token,
      body: { action: 'ACCEPT_WALK_INS' },
    });
    assert.equal(premWalkIn.status, 409);

    // GPS alone without clinic code MUST fail
    const gpsOnly = await req(ctx.baseUrl, 'POST', '/api/doctor/availability', {
      token: doctorNeuroAuth.token,
      body: { action: 'VERIFY_ONSITE', latitude: 38.8556, longitude: 65.7975 },
    });
    assert.equal(gpsOnly.status, 400);
    assert.equal(gpsOnly.json.error.code, 'CLINIC_CODE_REQUIRED');

    // Wrong code MUST fail
    const badCode = await req(ctx.baseUrl, 'POST', '/api/doctor/availability', {
      token: doctorNeuroAuth.token,
      body: { action: 'VERIFY_ONSITE', clinicCode: '000000' },
    });
    assert.equal(badCode.status, 403);

    // Valid clinic code + optional geofence succeeds
    const verified = await req(ctx.baseUrl, 'POST', '/api/doctor/availability', {
      token: doctorNeuroAuth.token,
      body: { action: 'VERIFY_ONSITE', clinicCode: activeCode, latitude: 38.8556, longitude: 65.7975 },
    });
    assert.equal(verified.status, 200);
    assert.equal(verified.json.doctor.availability.doctorVerifiedOnSite, true);
    assert.equal(verified.json.doctor.availability.verificationMethod, 'QR_AND_GEOFENCE');
    assert.equal(verified.json.doctor.availability.freshness, 'FRESH');

    // Now accepting walk-ins succeeds
    const walkIn = await req(ctx.baseUrl, 'POST', '/api/doctor/availability', {
      token: doctorNeuroAuth.token,
      body: { action: 'ACCEPT_WALK_INS', walkInCapacity: 2 },
    });
    assert.equal(walkIn.status, 200);
    assert.equal(walkIn.json.doctor.availability.acceptingWalkInsNow, true);

    // Advance 60 minutes -> STALE (still within 2h TTL, flagged needsRefresh)
    ctx.advanceMs(60 * 60 * 1000);
    const staleDetail = await req(ctx.baseUrl, 'GET', '/api/doctors/doc-neuro-demo');
    assert.equal(staleDetail.json.doctor.availability.freshness, 'STALE');
    assert.equal(staleDetail.json.doctor.availability.needsRefresh, true);

    // Advance another 70 minutes (130m total > 120m TTL) -> UNKNOWN, verified indicator removed immediately!
    ctx.advanceMs(70 * 60 * 1000);
    const expDetail = await req(ctx.baseUrl, 'GET', '/api/doctors/doc-neuro-demo');
    assert.equal(expDetail.json.doctor.availability.freshness, 'UNKNOWN');
    assert.equal(expDetail.json.doctor.availability.doctorVerifiedOnSite, false);
    assert.equal(expDetail.json.doctor.availability.acceptingWalkInsNow, false);

    // Re-verify doctor_demo via Admin A so subsequent tests have a fresh verified doctor
    await req(ctx.baseUrl, 'POST', '/api/admin/doctors/doc-cardio-demo/verify', {
      token: adminAAuth.token,
      body: { present: true },
    });
    await req(ctx.baseUrl, 'POST', '/api/doctor/availability', {
      token: doctorAuth.token,
      body: { action: 'ACCEPT_WALK_INS', walkInCapacity: 1 },
    });
  });

  it('handles Go-Ready Confirmation lifecycle, duplicate prevention, atomic capacity race, and non-PII Visit Pass', async () => {
    // Patient 1 submits request
    const r1 = await req(ctx.baseUrl, 'POST', '/api/visit-requests', {
      token: patientAuth.token,
      body: { doctorId: 'doc-cardio-demo', arrivalWindowMinutes: 30 },
    });
    assert.equal(r1.status, 201);
    const v1 = r1.json.visitRequest;
    assert.equal(v1.status, 'PENDING');
    assert.match(v1.confirmationRef, /^DT-/);

    // Edge case: duplicate request from same patient rejected
    const dup = await req(ctx.baseUrl, 'POST', '/api/visit-requests', {
      token: patientAuth.token,
      body: { doctorId: 'doc-cardio-demo', arrivalWindowMinutes: 30 },
    });
    assert.equal(dup.status, 409);
    assert.equal(dup.json.error.code, 'DUPLICATE_REQUEST');

    // Edge case: Patient 2 cannot read Patient 1's private visit request
    const snoop = await req(ctx.baseUrl, 'GET', `/api/visit-requests/${v1.id}`, { token: patient2Auth.token });
    assert.equal(snoop.status, 403);

    // Edge case: Patient 2 also requests the same doctor (capacity is 1)
    const r2 = await req(ctx.baseUrl, 'POST', '/api/visit-requests', {
      token: patient2Auth.token,
      body: { doctorId: 'doc-cardio-demo', arrivalWindowMinutes: 30 },
    });
    assert.equal(r2.status, 201);
    const v2 = r2.json.visitRequest;

    // Doctor accepts Patient 1 -> capacity drops 1 -> 0, Visit Pass generated with non-PII QR
    const acc1 = await req(ctx.baseUrl, 'POST', `/api/visit-requests/${v1.id}/respond`, {
      token: doctorAuth.token,
      body: { action: 'ACCEPT', message: 'Ready to receive you.' },
    });
    assert.equal(acc1.status, 200);
    assert.equal(acc1.json.visitRequest.status, 'ACCEPTED');
    assert.equal(acc1.json.visitRequest.visitPassQrPayload, `DOCTORTOP:VISIT:${v1.confirmationRef}`);
    assert.ok(!acc1.json.visitRequest.visitPassQrPayload.includes('Demo Patient'));

    // Edge case: Trying to accept Patient 2 fails with CAPACITY_FULL
    const acc2 = await req(ctx.baseUrl, 'POST', `/api/visit-requests/${v2.id}/respond`, {
      token: doctorAuth.token,
      body: { action: 'ACCEPT' },
    });
    assert.equal(acc2.status, 409);
    assert.equal(acc2.json.error.code, 'CAPACITY_FULL');

    // Review before arrival is rejected
    const earlyRev = await req(ctx.baseUrl, 'POST', '/api/doctors/doc-cardio-demo/reviews', {
      token: patientAuth.token,
      body: { stars: 5, comment: 'Great' },
    });
    assert.equal(earlyRev.status, 403);

    // Admin A looks up pass by reference, marks arrived and completed
    const lookup = await req(ctx.baseUrl, 'GET', `/api/visit-requests/ref/${v1.confirmationRef}`, {
      token: adminAAuth.token,
    });
    assert.equal(lookup.status, 200);
    assert.equal(lookup.json.visitRequest.id, v1.id);

    await req(ctx.baseUrl, 'POST', `/api/visit-requests/${v1.id}/respond`, {
      token: adminAAuth.token,
      body: { action: 'MARK_ARRIVED' },
    });
    await req(ctx.baseUrl, 'POST', `/api/visit-requests/${v1.id}/respond`, {
      token: adminAAuth.token,
      body: { action: 'COMPLETE' },
    });

    // Verified review now succeeds!
    const rev = await req(ctx.baseUrl, 'POST', '/api/doctors/doc-cardio-demo/reviews', {
      token: patientAuth.token,
      body: { stars: 5, comment: 'Confirmed and seen promptly.' },
    });
    assert.equal(rev.status, 201);
    assert.equal(rev.json.doctor.reviewSummary.count, 1);

    // Decline Patient 2 cleanly
    const dec2 = await req(ctx.baseUrl, 'POST', `/api/visit-requests/${v2.id}/respond`, {
      token: doctorAuth.token,
      body: { action: 'DECLINE', message: 'Walk-in slots full for this hour.' },
    });
    assert.equal(dec2.status, 200);
    assert.equal(dec2.json.visitRequest.status, 'UNAVAILABLE');
  });

  it('handles alternative time, patient cancel after acceptance, admin revocation, expiry, doctor offline, and clinic closure', async () => {
    // Restore doctor capacity to 3
    await req(ctx.baseUrl, 'POST', '/api/doctor/availability', {
      token: doctorAuth.token,
      body: { action: 'ACCEPT_WALK_INS', walkInCapacity: 3 },
    });

    // 1. Alternative time -> Patient accepts alternative -> Patient cancels after acceptance (restores capacity)
    const rAlt = await req(ctx.baseUrl, 'POST', '/api/visit-requests', {
      token: patientAuth.token,
      body: { doctorId: 'doc-cardio-demo', arrivalWindowMinutes: 30 },
    });
    const vidAlt = rAlt.json.visitRequest.id;
    const altStart = ctx.now() + 60 * 60 * 1000;
    const altEnd = altStart + 30 * 60 * 1000;
    const offered = await req(ctx.baseUrl, 'POST', `/api/visit-requests/${vidAlt}/respond`, {
      token: adminAAuth.token,
      body: { action: 'ALTERNATIVE_TIME', alternativeStart: altStart, alternativeEnd: altEnd, message: 'Come in 1 hour' },
    });
    assert.equal(offered.status, 200);
    assert.equal(offered.json.visitRequest.status, 'ALTERNATIVE_TIME');

    const acceptedAlt = await req(ctx.baseUrl, 'POST', `/api/visit-requests/${vidAlt}/patient-action`, {
      token: patientAuth.token,
      body: { action: 'ACCEPT_ALTERNATIVE' },
    });
    assert.equal(acceptedAlt.status, 200);
    assert.equal(acceptedAlt.json.visitRequest.status, 'ACCEPTED');

    const cancelled = await req(ctx.baseUrl, 'POST', `/api/visit-requests/${vidAlt}/patient-action`, {
      token: patientAuth.token,
      body: { action: 'CANCEL' },
    });
    assert.equal(cancelled.status, 200);
    assert.equal(cancelled.json.visitRequest.status, 'CANCELLED');
    const docAfterCancel = await req(ctx.baseUrl, 'GET', '/api/doctors/doc-cardio-demo');
    assert.equal(docAfterCancel.json.doctor.availability.walkInCapacityRemaining, 3);

    // 2. Admin revokes an accepted confirmation
    const rRev = await req(ctx.baseUrl, 'POST', '/api/visit-requests', {
      token: patientAuth.token,
      body: { doctorId: 'doc-cardio-demo', arrivalWindowMinutes: 30 },
    });
    const vidRev = rRev.json.visitRequest.id;
    await req(ctx.baseUrl, 'POST', `/api/visit-requests/${vidRev}/respond`, {
      token: adminAAuth.token,
      body: { action: 'ACCEPT' },
    });
    const revoked = await req(ctx.baseUrl, 'POST', `/api/visit-requests/${vidRev}/respond`, {
      token: adminAAuth.token,
      body: { action: 'REVOKE', message: 'Emergency surgery prioritized' },
    });
    assert.equal(revoked.status, 200);
    assert.equal(revoked.json.visitRequest.status, 'CANCELLED');

    // 3. Request expires automatically if unanswered
    const rExp = await req(ctx.baseUrl, 'POST', '/api/visit-requests', {
      token: patientAuth.token,
      body: { doctorId: 'doc-cardio-demo', arrivalWindowMinutes: 30 },
    });
    ctx.advanceMs(20 * 60 * 1000); // > 15 min TTL
    const checkExp = await req(ctx.baseUrl, 'GET', `/api/visit-requests/${rExp.json.visitRequest.id}`, {
      token: patientAuth.token,
    });
    assert.equal(checkExp.json.visitRequest.status, 'EXPIRED');

    // 4. Doctor goes offline -> pending request becomes UNAVAILABLE
    const rOff = await req(ctx.baseUrl, 'POST', '/api/visit-requests', {
      token: patientAuth.token,
      body: { doctorId: 'doc-cardio-demo', arrivalWindowMinutes: 30 },
    });
    await req(ctx.baseUrl, 'POST', '/api/doctor/availability', {
      token: doctorAuth.token,
      body: { action: 'END_SHIFT' },
    });
    const checkOff = await req(ctx.baseUrl, 'GET', `/api/visit-requests/${rOff.json.visitRequest.id}`, {
      token: patientAuth.token,
    });
    assert.equal(checkOff.json.visitRequest.status, 'UNAVAILABLE');

    // 5. Clinic closes unexpectedly -> pending request for another doctor in same clinic becomes UNAVAILABLE
    await req(ctx.baseUrl, 'POST', '/api/admin/doctors/doc-peds-demo/verify', {
      token: adminAAuth.token,
      body: { present: true },
    });
    const pedsAuth = await loginAs(ctx.baseUrl, 'doctor_peds', 'TestDoctorPassword1!');
    await req(ctx.baseUrl, 'POST', '/api/doctor/availability', {
      token: pedsAuth.token,
      body: { action: 'ACCEPT_WALK_INS', walkInCapacity: 3 },
    });
    const rClose = await req(ctx.baseUrl, 'POST', '/api/visit-requests', {
      token: patientAuth.token,
      body: { doctorId: 'doc-peds-demo', arrivalWindowMinutes: 30 },
    });
    await req(ctx.baseUrl, 'PATCH', '/api/admin/clinics/clinic-qarshi-central-demo/status', {
      token: adminAAuth.token,
      body: { clinicStatus: 'TEMPORARILY_CLOSED' },
    });
    const checkClose = await req(ctx.baseUrl, 'GET', `/api/visit-requests/${rClose.json.visitRequest.id}`, {
      token: patientAuth.token,
    });
    assert.equal(checkClose.json.visitRequest.status, 'UNAVAILABLE');

    // 6. Analytics reflects real observed events
    const analytics = await req(ctx.baseUrl, 'GET', '/api/admin/analytics', { token: adminAAuth.token });
    assert.equal(analytics.status, 200);
    assert.ok(analytics.json.analytics.totalRequests >= 6);
    assert.ok(analytics.json.analytics.expiredCount >= 1);
    assert.ok(analytics.json.analytics.cancelledCount >= 2);
    assert.ok(analytics.json.analytics.confirmedArrivals >= 1);
  });

  it('delivers real-time SSE visit events only to authorized participants', async () => {
    // Re-open clinic A and verify doctor
    await req(ctx.baseUrl, 'PATCH', '/api/admin/clinics/clinic-qarshi-central-demo/status', {
      token: adminAAuth.token,
      body: { clinicStatus: 'OPEN' },
    });
    await req(ctx.baseUrl, 'POST', '/api/admin/doctors/doc-cardio-demo/verify', {
      token: adminAAuth.token,
      body: { present: true },
    });
    await req(ctx.baseUrl, 'POST', '/api/doctor/availability', {
      token: doctorAuth.token,
      body: { action: 'ACCEPT_WALK_INS', walkInCapacity: 4 },
    });

    const receivedP1 = [];
    const receivedP2 = [];

    const openSse = (token, sink) =>
      new Promise((resolve) => {
        const request = http.get(`${ctx.baseUrl}/api/events?token=${encodeURIComponent(token)}`, (res) => {
          res.setEncoding('utf8');
          res.on('data', (chunk) => {
            sink.push(chunk);
            if (chunk.includes('event: connected')) resolve({ request, res });
          });
        });
      });

    const s1 = await openSse(patientAuth.token, receivedP1);
    const s2 = await openSse(patient2Auth.token, receivedP2);

    try {
      const created = await req(ctx.baseUrl, 'POST', '/api/visit-requests', {
        token: patientAuth.token,
        body: { doctorId: 'doc-cardio-demo', arrivalWindowMinutes: 30 },
      });
      assert.equal(created.status, 201);

      await new Promise((r) => setTimeout(r, 150));

      const joinedP1 = receivedP1.join('');
      const joinedP2 = receivedP2.join('');
      assert.ok(joinedP1.includes('event: visit_request_updated'), 'Owning patient must receive SSE visit event');
      assert.ok(!joinedP2.includes('event: visit_request_updated'), 'Unrelated patient must NOT receive another patient visit event');
    } finally {
      s1.request.destroy();
      s2.request.destroy();
    }
  });
});
