# DoctorTop — Security & Privacy Checklist

This checklist documents every security, privacy, and medical-safety control verified in the DoctorTop codebase (`v3.1.0`).

---

## 1. Secrets & Credentials Hygiene

- [x] **No exposed admin credentials in client code:** Removed all hardcoded demo admin/doctor/patient quick-login buttons and default passwords from `LoginActivity.kt`, `activity_login.xml`, `server/public/index.html`, and `server/public/app.js`.
- [x] **Demo seeding disabled by default:** `SEED_DEMO` defaults to `false` in `server/server.js` and `server/render.yaml`. Global geographic & emergency reference catalogs (`seedGlobalCatalog`) initialize independently of demo clinics/accounts.
- [x] **No hardcoded default admin passwords in `seed.js`:** Demo admin/super-admin accounts are only created when `SEED_DEMO=true` AND an explicit `DEMO_ADMIN_PASSWORD` environment variable is supplied.
- [x] **Production `JWT_SECRET` enforcement:** `server/server.js` refuses to start in `NODE_ENV=production` if `JWT_SECRET` is missing or shorter than 32 characters.
- [x] **Signing keystore isolated outside Git:** Release keystore (`doctortop-release.jks`) and `signing.properties` are stored outside the repository and ignored by `.gitignore` (`*.jks`, `*.keystore`, `signing.properties`, `*.p12`, `*.pem`, `*.key`, `*.apk`, `*.aab`, `.env`, `server/data/`).
- [x] **No service-role keys or database URLs in Android APK:** Android communicates strictly over HTTPS REST + SSE with bearer JWT tokens.

## 2. Authentication & Session Security

- [x] **Password hashing:** Per-user 16-byte random salt + Node `crypto.scryptSync` (64-byte derived key) with constant-time `crypto.timingSafeEqual` verification.
- [x] **Password policy:** Minimum 8 characters enforced server-side and client-side.
- [x] **Role escalation prevention:** Public `POST /api/auth/register` always assigns `role = 'PATIENT'`; ordinary users can never self-assign `DOCTOR`, `CLINIC_ADMIN`, or `SUPER_ADMIN`.
- [x] **No account enumeration on login:** Invalid username/email and invalid password both return identical `401 INVALID_CREDENTIALS`.
- [x] **JWT expiration:** Signed HS256 JWTs carry `iat` and `exp` claims and are rejected immediately once expired. Android automatically clears local session and returns to login upon `401`.
- [x] **Rate limiting:** Authentication endpoints (`/api/auth/login`, `/api/auth/register`) enforce per-IP sliding-window rate limits (respecting `X-Forwarded-For` behind Render's TLS proxy).

## 3. Authorization & Multi-Tenant Isolation

- [x] **Strict RBAC:**
  - Patients cannot edit doctor availability, clinic status, QR codes, or other patients' visit requests.
  - Doctors can only update their own shift/availability and respond to visit requests assigned to them.
  - Clinic Administrators can only manage clinics linked in `clinic_admin_memberships` (`SUPER_ADMIN` required for cross-clinic operations).
- [x] **Patient PII isolation:**
  - Public doctor listings (`/api/doctors`) never return patient names, phones, emails, or visit data.
  - Server-Sent Events (`/api/events`) filter `visit_request_updated` broadcasts strictly to the owning patient, assigned doctor, or authorized clinic admin — never leaking patient visit events to other patients or unrelated clinics.
  - Visit Pass QR codes encode only `DOCTORTOP:VISIT:<confirmationRef>` with zero patient PII.

## 4. Transport & API Hardening

- [x] **HTTPS enforced on Android release builds:** `app/build.gradle.kts` fails release compilation if `DOCTORTOP_API_URL` does not start with `https://`, and `network_security_config.xml` sets `cleartextTrafficPermitted="false"` globally (allowing cleartext only for local loopback/emulator hosts).
- [x] **Security headers:** Backend sets `X-Content-Type-Options: nosniff`, `X-Frame-Options: DENY`, `Referrer-Policy: no-referrer`, and `Strict-Transport-Security: max-age=31536000; includeSubDomains`.
- [x] **Safe error handling:** Unhandled errors return generic `500 INTERNAL_ERROR` without leaking stack traces, SQL queries, or environment variables.
- [x] **Parameterized SQL queries:** All SQLite and PostgreSQL queries use bound parameters (`?` / `$1..$N`), preventing SQL injection.

## 5. Trust Engine, Verification Integrity & Medical Safety

- [x] **No fee auto-verification:** Entering a consultation fee no longer automatically sets `fee_verified = 1`; explicit clinic admin attestation (`feeVerified: true`) is required.
- [x] **No false official registry verification:** Attempting `verificationMethod = 'REGISTRY_API'` returns `501 REGISTRY_INTEGRATION_NOT_CONFIGURED`. Every credential response explicitly returns `officialRegistryVerified: false` until an external national licensing registry API is integrated.
- [x] **Multi-signal physical presence:** GPS alone cannot mark a doctor `ON_SITE_VERIFIED`. Requires authenticated doctor account + short-lived rotating clinic QR code OR authorized Clinic Administrator confirmation. No continuous background GPS tracking.
- [x] **Go-Ready lifecycle integrity:**
  - Accepting a visit verifies clinic is `OPEN`, doctor is `ON_SITE_VERIFIED`, `walk_in_status === 'ACCEPTING_WALK_INS'`, request has not expired, and atomic walk-in capacity > 0.
  - Accepting a proposed alternative time re-validates all availability and capacity conditions.
  - Clinic closure (`CLOSED` / `TEMPORARILY_CLOSED`) or doctor shift end / absence / suspension immediately cancels active `ACCEPTED` visits (restoring capacity), marks pending requests `UNAVAILABLE`, logs audit events, and notifies participants over SSE.
- [x] **Medical safety:** No AI diagnosis, disease prediction, medication/treatment advice, or fabricated wait times. Country-configurable emergency information is always accessible without login or location permissions.

## 6. Known Limitations Requiring Production / Legal Action Before Clinical Deployment

- **Phone & Email Verification:** No paid SMS OTP (e.g., Twilio/Eskiz) or transactional email verification provider is integrated in this $0 launch. Accounts store `phone_verified = 0` honestly.
- **Official Medical Licensing Registry Integration:** Not connected to national Ministry of Health / medical board registries; credentials are self- or clinic-admin-recorded only.
- **Legal & Regulatory Compliance:** DoctorTop is **not** claiming HIPAA, GDPR, or Uzbekistan personal-data-law certification. Formal legal review, DPA agreements, encryption-at-rest verification, and data-residency configuration are required before onboarding real clinics or processing real patient data.
