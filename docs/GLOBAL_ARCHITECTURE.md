# DoctorTop — Global Expansion, Privacy & Regulatory Readiness Architecture

## 1. Country-Independent Architecture Overview

DoctorTop (`v3.0-global`) separates **platform architecture** from **local market configuration**:

- **Geography Hierarchy:** `Country (ISO 3166-1 alpha-2) → Region/State/Province (nullable) → City → District (nullable) → Clinic`.
  - Served dynamically from `GET /api/geo/catalog` (cached locally in Android `GeoCatalogStore`).
  - Supports countries with districts (e.g., Uzbekistan, Türkiye) AND countries without district subdivisions (e.g., Germany, US, UK, UAE).
  - Adding a new country or city requires inserting catalog rows on the backend — **zero Android screen modifications**.
- **ISO 4217 Multi-Currency Precision:**
  - Fees stored as exact integer minor units (`consultation_fee_minor`) + explicit `currency_code` (`UZS`, `USD`, `EUR`, `GBP`, `TRY`, `KZT`, `AED`, etc.).
  - Zero floating-point arithmetic (`BigDecimal` on Android, exact integer string math on Node.js).
  - Currencies are **never silently converted**; fee filters require explicit `currencyCode`.
- **IANA Timezone & DST Awareness:**
  - All database timestamps are stored in UTC epoch milliseconds.
  - Every clinic stores an explicit IANA timezone (e.g., `Asia/Tashkent`, `Europe/Berlin`, `America/New_York`).
  - Clinic opening hours (`isWithinClinicHours`) and Go-Ready Confirmation windows evaluate in the clinic's IANA timezone, handling DST spring-forward and fall-back transitions cleanly.
  - Android displays clinic local time alongside user local time whenever device timezone differs from clinic timezone.
- **Country-Configurable Emergency Services:**
  - `emergency_contacts` stores verified public national/regional numbers with `category`, localized instructions, `source_name`, and `verified_at`.
  - Accessible directly from Login, Home, Confirm Visit, and Specialty Navigator **without requiring registration, login, location permission, or waiting on any visit request**.
  - Unconfigured countries receive an honest fallback notice — DoctorTop **never assumes `103` works globally** and **never invents emergency numbers**.
- **Extensible International Credential Verification:**
  - `doctor_credentials` records `issuing_country_code`, `licensing_authority`, `credential_reference`, `verification_method`, `verification_status` (`PENDING` / `VERIFIED` / `EXPIRED` / `REVOKED` / `DEMO`), `verified_at`, `expires_at`, `verified_by`, and internal-only `evidence_reference` (never leaked in public APIs).
  - Doctors start `UNVERIFIED` upon creation and never auto-verify.

---

## 2. Progressive Database Scaling & SQLite → PostgreSQL Migration Strategy

1. **Current Stage (Local Dev & Controlled Pilot):** SQLite (`node:sqlite`, WAL mode, foreign keys, `BEGIN IMMEDIATE` atomic transactions) with non-destructive, idempotent versioned migrations in `server/src/migrations.js` (`schema_migrations` table).
2. **Multi-Clinic Regional / International Production:** Migrate to **PostgreSQL 15+** using the pre-authored schema at [server/migrations/postgres_schema.sql](../server/migrations/postgres_schema.sql) (optional **PostGIS** extension when radius queries exceed tens of thousands of clinics):
   - Export SQLite tables cleanly in FK order (`countries` → `locations` → `emergency_contacts` → `clinics` → `users` → `clinic_admin_memberships` → `doctors` → `doctor_credentials` → `doctor_availability` → `visit_requests` → `visit_events` → `clinic_verification_events` → `reviews`).
   - Map Unix epoch ms integers to `TIMESTAMPTZ` (`to_timestamp(ms / 1000.0)`).
   - Replace in-process SSE fan-out with PostgreSQL `LISTEN/NOTIFY` or Redis Pub/Sub only when horizontally scaling beyond a single Node.js instance.
3. **Multi-Tenant Isolation:**
   - `clinic_admin_memberships` allows coordinators to manage one or multiple authorized clinics while enforcing strict tenant isolation (`assertClinicScope`) across REST endpoints and SSE event fan-out.

---

## 3. Privacy, Data Minimization & Regulatory Specialist Review Checklist

### Implemented Technical Controls
- **Data Minimization:** No passport/national ID numbers, no home addresses required, no symptom/diagnostic histories stored, no continuous GPS location history stored.
- **Non-PII Visit Pass QR:** Encodes strictly `DOCTORTOP:VISIT:<confirmationRef>`.
- **Anti-Enumeration & Auth Security:** `scrypt` + random salt + `timingSafeEqual`, HS256 JWT, auth rate limiting, unified invalid-credential errors, international E.164 phone normalization (explicitly marked `phoneVerified: false` until an SMS verification provider is integrated).
- **Privacy-Safe Analytics:** Aggregate analytics (`GET /api/admin/analytics`) support `countryCode`, `region`, `city`, `clinicId`, and `dataSource` filtering while stripping all patient identifiers.
- **Configurable Retention & Residency Design:** `countries.data_residency_region` prepares regional database routing; recommended default retention schedule: Visit Requests/Events retained 90–180 days (or local statutory minimum), rotating clinic QR codes purged immediately upon rotation.

### ⚠️ Specialist Legal & Regulatory Review Required Before International Production Launch
DoctorTop does **NOT** claim legal compliance or regulatory certification in any jurisdiction. Before onboarding real clinics in any country, qualified local healthcare privacy counsel and security auditors must review and approve:

1. **Uzbekistan:** Law on Personal Data (No. ZRU-547) — local data localization requirements for Uzbek citizens' personal data and Ministry of Health clinic onboarding agreements.
2. **European Union / UK (e.g., Germany, UK):** GDPR / UK GDPR — Lawful basis for processing, Data Processing Agreements (DPAs) with clinics, EU data residency hosting, DPIA for health-adjacent visit timestamps, right-to-erasure workflows vs. audit log retention, and medical-device (MDR) non-SaMD boundary confirmation.
3. **United States:** HIPAA applicability assessment (whether walk-in scheduling metadata transmitted to a covered entity creates Business Associate Agreement / BAA obligations), state breach notification laws, and TCPA consent rules if SMS notifications are added.
4. **UAE / GCC / Türkiye / Kazakhstan:** Local health data localization mandates (e.g., UAE Federal Law No. 2 of 2019 on ICT in Health Fields, Türkiye KVKK, Kazakhstan Personal Data Law).
5. **Medical Content Localization:** Any future clinical or emergency copy in new languages (Spanish, French, Arabic, German, Turkish, etc.) must undergo native medical/legal review prior to publication — never machine-translated without review.
6. **External Infrastructure Providers:** Production SMS/Email OTP verification provider (e.g., Twilio/Vonage/local SMS gateway), production HTTPS reverse proxy / managed TLS, encrypted automated off-site database backups, and production map tile/geocoding provider SLA respecting OSM usage policy.
