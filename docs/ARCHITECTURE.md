# DoctorTop — System Architecture & Security Specification

## 1. High-Level Architecture

```
┌─────────────────────────────────┐      ┌────────────────────────────────────────┐
│   Native Android App (Kotlin)   │      │  Clinic Admin Web Command Center       │
│  • Patient (Home/Search/Detail/ │      │  • Responsive HTML/CSS/JS (/admin)     │
│    Go-Ready/Visit Pass/Map)     │      │  • Live KPIs, Clinic Status & Queue    │
│  • Doctor Dashboard (Shift/QR/  │      │  • Rotating 15-min Clinic Check-in QR  │
│    Incoming Go-Ready Queue)     │      │  • Live Doctor Availability Table      │
│  • Clinic Admin Panel           │      │  • Visit Queue, Pass Lookup, Analytics │
└───────────────┬─────────────────┘      └───────────────────┬────────────────────┘
                │ HTTPS REST (Bearer JWT) + SSE (/api/events) │
                └──────────────────────┬──────────────────────┘
                                       ▼
          ┌─────────────────────────────────────────────────────────┐
          │         DoctorTop Unified Node.js Backend               │
          │  • Auth: scrypt (16B random salt) + HS256 JWT + RateLim │
          │  • RBAC & Clinic-Scoped Authorization Middleware        │
          │  • Verified Availability Trust Engine (Freshness/Expiry)│
          │  • Go-Ready Confirmation™ Atomic State Machine          │
          │  • Role-Filtered SSE Hub (No cross-patient leakage)     │
          └────────────────────────────┬────────────────────────────┘
                                       ▼
          ┌─────────────────────────────────────────────────────────┐
          │        SQLite Relational Database (WAL + FK + ACID)     │
          │  clinics · users · doctors · doctor_availability ·      │
          │  visit_requests · visit_events ·                        │
          │  clinic_verification_events · reviews                   │
          └─────────────────────────────────────────────────────────┘
```

---

## 2. Relational Database Entities

Defined in `server/src/db.js` with `PRAGMA foreign_keys = ON`, `PRAGMA journal_mode = WAL`, CHECK constraints, and secondary indexes:

1. **`clinics`**: `id`, `name`, `city`, `district`, `address`, `latitude`, `longitude`, `contact_phone`, `verified_status`, `clinic_status`, `opening_hours_json`, `accessibility_json`, `queue_wait_minutes` (nullable), `queue_updated_at` (nullable), `active_qr_code`, `active_qr_token_hash`, `qr_expires_at`, `data_source`, `created_at`, `updated_at`.
2. **`users`**: `id`, `role` (`PATIENT`, `DOCTOR`, `CLINIC_ADMIN`, `SUPER_ADMIN`), `full_name`, `username` (UNIQUE NOCASE), `phone`, `password_hash`, `password_salt`, `preferred_language`, `clinic_id`, `account_status`, `data_source`, `created_at`, `updated_at`. *(No passport/ID numbers or sensitive symptom histories are collected.)*
3. **`doctors`**: `id` (FK → `users.id`), `clinic_id` (FK → `clinics.id`), `full_name`, `specialty`, `qualification_status`, localized qualifications (`uz`/`ru`/`en`), `experience_years` (nullable), `languages_json`, `services_json`, `profile_image`, `consultation_fee_uzs`, `fee_verified`, `working_schedule_json`, `account_status`, `data_source`, `updated_at`.
4. **`doctor_availability`**: `id`, `doctor_id` (UNIQUE FK), `clinic_id` (FK), `shift_status`, `on_site_status`, `walk_in_status`, `walk_in_capacity_remaining`, `last_updated_at`, `verification_method`, `verified_by`, `verification_expiry`, `expires_at`.
5. **`visit_requests`**: `id`, `confirmation_ref` (UNIQUE `DT-XXXXX`), `patient_id`, `doctor_id`, `clinic_id`, `requested_arrival_start`, `requested_arrival_end`, `status`, `response_message`, `accepted_arrival_start`, `accepted_arrival_end`, `responded_by`, `responded_at`, `expires_at`, `created_at`, `updated_at`.
6. **`visit_events`**: Immutable audit log of every Go-Ready Confirmation transition (`CREATED`, `ACCEPTED`, `ALTERNATIVE_OFFERED`, `ALTERNATIVE_ACCEPTED`, `DECLINED`, `EXPIRED`, `CANCELLED`, `ARRIVED`, `COMPLETED`, `REVOKED`, `DOCTOR_OFFLINE`, `CLINIC_CLOSED`).
7. **`clinic_verification_events`**: Immutable trust audit log (`START_SHIFT`, `QR_CHECKIN`, `QR_AND_GEOFENCE`, `ADMIN_CONFIRM`, `SPOT_CHECK`, `STATUS_CHANGE`, `END_SHIFT`).
8. **`reviews`**: Authentic-only reviews tied by foreign key to a completed/arrived `visit_request_id` (1 review per patient per doctor).

---

## 3. Verified Availability Trust Engine Rules

Implemented identically in `server/src/trust.js` (authoritative) and `app/.../data/Rules.kt` (client mirror, unit-tested):

- **Freshness Windows:**
  - `FRESH`: `ON_SHIFT` + `ON_SITE_VERIFIED` and `age <= 45 min`
  - `STALE`: `ON_SHIFT` and `45 min < age < 120 min` (or `ON_SITE_UNCONFIRMED`)
  - `UNKNOWN`: `now >= verification_expiry` — **immediately strips** `doctorVerifiedOnSite` and `acceptingWalkInsNow`
  - `OFFLINE`: `OFF_DUTY` or `SHIFT_ENDED`
- **Multi-Signal Verification:**
  - Starting shift sets `ON_SITE_UNCONFIRMED` (walk-ins blocked).
  - Becoming `ON_SITE_VERIFIED` requires either:
    1. Validating the clinic's rotating 15-minute check-in code/QR hash (optionally augmented with a one-shot geofence reading within 500m), OR
    2. Explicit confirmation by an authorized `CLINIC_ADMIN` for that clinic.
  - Submitting GPS coordinates without a clinic code is rejected (`400 CLINIC_CODE_REQUIRED`).

---

## 4. Go-Ready Confirmation™ State Machine & Edge Cases

- **No auto-acceptance:** Every `PENDING` request requires explicit human confirmation by the assigned doctor or authorized clinic coordinator.
- **Duplicate protection:** A patient cannot open a second active request (`PENDING`, `ACCEPTED`, `ALTERNATIVE_TIME`) with the same doctor (`409 DUPLICATE_REQUEST`).
- **Atomic walk-in capacity:** Inside `BEGIN IMMEDIATE` transactions, accepting a request decrements `walk_in_capacity_remaining`. If two patients request the last slot, the second acceptance fails cleanly with `409 CAPACITY_FULL`. Cancelling or revoking an accepted request restores capacity (+1).
- **Doctor offline / Clinic closed:** Ending a doctor's shift or setting a clinic to `CLOSED` / `TEMPORARILY_CLOSED` immediately marks all `PENDING` requests as `UNAVAILABLE`, logs audit events, and pushes SSE updates to affected patients.
- **Automatic expiration:** Background sweep + read-time evaluation transitions overdue `PENDING`, `ALTERNATIVE_TIME`, and unused `ACCEPTED` requests to `EXPIRED`.

---

## 5. Security & Medical Safety Controls

| Control | Implementation |
|---|---|
| Password storage | Server-side `crypto.scryptSync` (64-byte key, 16-byte random salt) + `timingSafeEqual` |
| Session auth | HS256 JWT (`Authorization: Bearer <token>`), secret from `JWT_SECRET` env var |
| Clinic admin scoping | `assertClinicScope` enforces `actor.clinicId === targetClinicId` on every mutation |
| SSE privacy | `EventHub.broadcastVisit` delivers visit updates only to owning patient, assigned doctor, or clinic's admin |
| Non-PII Visit Pass QR | Encodes only `DOCTORTOP:VISIT:<confirmationRef>` — zero patient personal or clinical info |
| Android network security | `network_security_config.xml` enforces HTTPS by default; cleartext scoped only to localhost/emulator |
| Medical safety | Legacy unvalidated symptom-severity scorer and `"mild — rest and drink fluids"` reassurance removed; replaced with non-diagnostic specialty navigation + persistent Emergency `103` access |
