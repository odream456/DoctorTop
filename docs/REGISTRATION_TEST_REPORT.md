# DoctorTop — Registration, Authentication & Lifecycle QA Report

This report records the actual automated and manual QA test executions performed for the DoctorTop `v3.1.0` public launch. Every item is honestly marked **PASS**, **FAIL**, or **NOT TESTED**.

---

## Automated Test Suite Summary

| Suite | Runner | Executed Tests | Result |
|---|---|---|---|
| Backend Core (`server/test/backend.test.js`) | `node --test` | 6 | **PASS (6/6)** |
| Global Readiness (`server/test/global.test.js`) | `node --test` | 7 | **PASS (7/7)** |
| Launch QA & Regressions (`server/test/launch-qa.test.js`) | `node --test` | 5 | **PASS (5/5)** |
| Android JVM Unit Tests (`TrustEngineTest`, `IntlFormatTest`) | Gradle `:app:testDebugUnitTest` | 7 | **PASS (7/7)** |
| Web Admin Portal Syntax (`server/public/app.js`) | `node --check` | 1 | **PASS** |
| Android UZ/RU/EN Localization Parity | XML key diff (`values`, `values-ru`, `values-en`) | 233 keys × 3 | **PASS** |

---

## Detailed Launch Verification Matrix

### A. Registration & Login (Executed Against Newly Created Accounts — No Seeded Demo Accounts)

| Test Case | Verification Evidence | Status |
|---|---|---|
| Register brand-new patient account (`POST /api/auth/register`) | `launch-qa.test.js`: creates fresh user, returns `201`, assigns `role = 'PATIENT'`, persists in DB | **PASS** |
| Weak password rejected (`< 8` chars) | `launch-qa.test.js` & `backend.test.js`: returns `400 VALIDATION_ERROR` | **PASS** |
| Missing required fields rejected | `launch-qa.test.js`: returns `400 VALIDATION_ERROR` | **PASS** |
| Invalid email format rejected | `launch-qa.test.js`: returns `400 VALIDATION_ERROR` | **PASS** |
| Duplicate username prevented | `launch-qa.test.js`: returns `409 DUPLICATE_USERNAME` | **PASS** |
| Duplicate email prevented | `launch-qa.test.js`: returns `409 DUPLICATE_EMAIL` | **PASS** |
| Ordinary registration cannot escalate role (`role: 'SUPER_ADMIN'` ignored) | `launch-qa.test.js`: registered user always receives `PATIENT` | **PASS** |
| Login with username + password | `launch-qa.test.js`: returns `200` + valid JWT | **PASS** |
| Login with email + password | `launch-qa.test.js` & `global.test.js`: returns `200` + valid JWT | **PASS** |
| Incorrect password / non-existent user (no account enumeration) | `launch-qa.test.js` & `global.test.js`: identical `401 INVALID_CREDENTIALS` | **PASS** |
| Unauthorized API request (no Bearer token) | `launch-qa.test.js`: `GET /api/auth/me` returns `401 UNAUTHORIZED` | **PASS** |
| Expired JWT token rejected | `launch-qa.test.js`: expired signed token returns `401 INVALID_TOKEN` | **PASS** |
| Session restoration (`GET /api/auth/me` with valid JWT) | `launch-qa.test.js`: returns authenticated patient profile | **PASS** |
| **Persistence across backend restart** | `launch-qa.test.js`: HTTP server closed & SQLite DB closed → fresh DB & server booted on same storage → patient logs in with original password & accesses `/api/auth/me` | **PASS** |
| SMS OTP / Email verification delivery | Not implemented on $0 infrastructure (accounts honestly record `phoneVerified: false`) | **NOT TESTED** *(not implemented)* |

### B. Security & Data Integrity

| Test Case | Verification Evidence | Status |
|---|---|---|
| Global catalog seeds independently of demo data (`SEED_DEMO=false`) | `launch-qa.test.js`: countries/locations/emergency present, 0 demo clinics/users | **PASS** |
| No default admin credentials created unless `DEMO_ADMIN_PASSWORD` is explicitly set | `launch-qa.test.js` + repo-wide credential scan | **PASS** |
| Consultation fee does not auto-verify on input | `launch-qa.test.js`: saving fee without `feeVerified: true` stores `feeVerified: false` | **PASS** |
| Spoofed `REGISTRY_API` credential rejected (`501`) & `officialRegistryVerified: false` | `launch-qa.test.js` | **PASS** |
| Role-based access control & patient data isolation | `backend.test.js`: patients blocked from doctor/admin endpoints and other patients' visits & SSE events | **PASS** |
| PostgreSQL `? → $1..$N` SQL translation | `launch-qa.test.js`: preserves quoted strings while converting placeholders | **PASS** |

### C. Go-Ready Confirmation™ Lifecycle & Regressions

| Test Case | Verification Evidence | Status |
|---|---|---|
| `ACCEPT` blocked when doctor is not `ACCEPTING_WALK_INS` (e.g. `BUSY` / `ON_BREAK`) | `launch-qa.test.js`: returns `409 WALK_INS_NOT_ACTIVE` | **PASS** |
| `ACCEPT_ALTERNATIVE` rechecks clinic open, doctor verified on-site, and walk-in availability | `launch-qa.test.js`: returns `409` if doctor paused walk-ins after proposing alternative | **PASS** |
| Doctor `END_SHIFT` cancels already-`ACCEPTED` visits and restores capacity | `launch-qa.test.js`: transitions `ACCEPTED` → `CANCELLED` with audit event | **PASS** |
| Clinic `CLOSED` / `TEMPORARILY_CLOSED` cancels `ACCEPTED` visits and marks `PENDING` as `UNAVAILABLE` | `launch-qa.test.js` | **PASS** |
| Duplicate visit prevention, atomic walk-in capacity race, expiry, non-PII QR Visit Pass | `backend.test.js` | **PASS** |

### D. Public Hosting, Neon PostgreSQL & Physical Android Device Verification

| Test Case | Reason / Status | Status |
|---|---|---|
| Signed Release APK build & `apksigner verify` | Built locally with external RSA-2048 keystore and verified with Android SDK `apksigner` | **PASS** *(re-verify after pointing to live Render URL)* |
| Live Neon PostgreSQL connection & restart persistence | Requires user to create Neon account & paste `DATABASE_URL` into Render | **NOT TESTED** *(awaiting user cloud deployment)* |
| Live Render HTTPS public API & cold-start check | Requires user to deploy `server/render.yaml` on Render | **NOT TESTED** *(awaiting user cloud deployment)* |
| Public GitHub Releases APK download without login | Requires user to push repo & publish GitHub Release | **NOT TESTED** *(awaiting user GitHub release)* |
| Physical Android phone install, UI registration, logout/login & Visit Pass flow | No physical Android device or emulator attached to this build workstation (`adb devices` empty) | **NOT TESTED** *(requires Android device/emulator)* |
