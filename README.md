# DoctorTop — Verified Real-Time Healthcare Access, Anywhere

> **Know your doctor is ready before you leave home.**

DoctorTop is a country-independent healthcare-access platform piloting first in **Qarshi and the Qashqadaryo region of Uzbekistan**, architected to scale internationally across countries, timezones, currencies, languages, and licensing frameworks.

**Core question answered:** *Can this specific doctor actually receive me if I travel to this clinic right now?*

---

## ⚠️ Project History & HackTheCure Eligibility Notice

This repository upgrades an existing Android/Kotlin prototype (**DoktorTop**, originally created prior to HackTheCure). Because HackTheCure rules require submissions to be built from scratch during the event and prohibit pre-existing projects:

- This project history is disclosed openly and is **never** presented as newly written during the competition.
- DoctorTop continues to be improved as an independent HealthTech product, **and any HackTheCure competition submission must remain on hold unless the organizers explicitly confirm eligibility in writing**.

---

## Core Product Innovations

### 1. Go-Ready Confirmation™
Patients request live confirmation from a clinic before travelling:

1. Search and filter doctors by specialty, country/city/district, distance, language, accessibility, and verified walk-in readiness.
2. Select a verified on-site doctor and intended arrival window.
3. Press **Confirm Before I Travel**.
4. Track clinic responses in real time over Server-Sent Events (SSE):
   `PENDING → ACCEPTED / ALTERNATIVE_TIME / UNAVAILABLE / EXPIRED / CANCELLED`.
5. Accepted requests generate a **Visit Pass** with:
   - Unique confirmation reference (`DT-XXXXX`)
   - Scannable non-PII QR code (`DOCTORTOP:VISIT:DT-XXXXX`)
   - Confirmed arrival window in clinic local timezone + expiration timestamp
   - Clinic-reported queue wait time, or `"Waiting time unavailable — contact the clinic."` (wait times are never fabricated)
   - Turn-by-turn directions

> **Clinical disclaimer:** A Go-Ready Confirmation is not a guarantee of a medical consultation or clinical outcome. Clinics retain priority for urgent cases. Emergency access is country-configurable and never blocked by login, registration, or location permission.

### 2. Verified Availability Trust Engine
DoctorTop separates four distinct operational states and never merges them into a single misleading green badge:

| Layer | Explicit States |
|---|---|
| **Clinic** | `OPEN`, `CLOSED`, `TEMPORARILY_CLOSED`, `UNCONFIRMED` |
| **Doctor Shift** | `OFF_DUTY`, `ON_SHIFT`, `SHIFT_ENDED` |
| **Physical On-Site Presence** | `UNCONFIRMED`, `ON_SITE_UNCONFIRMED`, `ON_SITE_VERIFIED` |
| **Walk-In Acceptance** | `ACCEPTING_WALK_INS`, `BUSY`, `ON_BREAK`, `NOT_ACCEPTING` |

- **Multi-signal verification:** Requires authenticated doctor account + short-lived rotating clinic QR code (optionally paired with one-shot geofence validation) OR authorized Clinic Administrator confirmation. **GPS alone is never sufficient**, and continuous background location tracking is never performed.
- **Freshness & automatic expiry:** `FRESH` (≤ 45 min) → `STALE` (45–120 min) → `UNKNOWN` (> 120 min, automatically stripping verified status and walk-in acceptance) or `OFFLINE`.
- **Automatic visit invalidation:** If a clinic closes or a doctor ends their shift / is marked absent, active `ACCEPTED` visits are immediately cancelled (restoring capacity) and pending requests are marked `UNAVAILABLE` with audit logs and SSE notifications.

---

## Architecture & $0 Free Public Launch Stack

| Component | Technology | Path / Hosting |
|---|---|---|
| **Native Android App** (Patient, Doctor, Clinic Admin) | Kotlin, Material XML, OSMDroid, ZXing QR, JWT + SSE, HTTPS-only release | [app/](app/) → **GitHub Releases** ($0 public APK) |
| **Unified Live Backend** | Node.js `>=22.13`, async DB adapter (**PostgreSQL** via `pg` in cloud / `node:sqlite` for local dev & tests), `scrypt` + HS256 JWT, RBAC, SSE | [server/](server/) → **Render Free Web Service** ($0, no credit card, auto HTTPS) |
| **Persistent Cloud Database** | PostgreSQL 16/17 with automated idempotent schema bootstrap | **Neon Free PostgreSQL** ($0 permanent, no credit card, 1 GB storage) |
| **Clinic Admin Web Command Center** | Responsive HTML/CSS/JS served at `/admin` | [server/public/](server/public/) |

---

## Localization

Full trilingual interface (233 matched string resources on Android + matched Web portal dictionaries, zero mixed-language screens, RTL-ready Android manifest):
1. **Uzbek** (`uz`)
2. **Russian** (`ru`)
3. **English** (`en`)

---

## Quick Start (Local Development)

### 1. Run Backend & Web Admin Portal Locally (SQLite Mode)

Requires **Node.js 22.13+**:

```bash
cd server
npm install
# Optional local demo mode (disabled by default for security):
# SEED_DEMO=true DEMO_ADMIN_PASSWORD=ChangeMeStrong! npm start
npm start
```

Run the full automated backend test suite (18 tests across 3 suites):

```bash
cd server
npm test
```

### 2. Build & Test Android App

Requires JDK 17 or JDK 21 and Android SDK 34:

```bash
# Run Android unit tests + debug build (points to http://10.0.2.2:3000)
gradle :app:testDebugUnitTest :app:assembleDebug

# Build signed HTTPS release APK pointing to your deployed Render backend
gradle :app:assembleRelease \
  -PDOCTORTOP_API_URL=https://<your-service>.onrender.com \
  -PDOCTORTOP_SIGNING_FILE=/path/to/private/signing.properties
```

---

## Documentation

- [docs/PUBLIC_DEPLOYMENT.md](docs/PUBLIC_DEPLOYMENT.md) — Step-by-step $0 Neon PostgreSQL + Render Free + GitHub Releases launch guide
- [docs/DEMO_USER_GUIDE.md](docs/DEMO_USER_GUIDE.md) — Judge & user installation, registration, and Go-Ready testing guide
- [docs/REGISTRATION_TEST_REPORT.md](docs/REGISTRATION_TEST_REPORT.md) — Executed QA matrix (PASS / FAIL / NOT TESTED)
- [docs/SECURITY_CHECKLIST.md](docs/SECURITY_CHECKLIST.md) — Security audit, RBAC, secrets hygiene, and regulatory disclaimers
- [docs/GLOBAL_ARCHITECTURE.md](docs/GLOBAL_ARCHITECTURE.md) — Country-independent geography, ISO 4217 pricing, IANA timezones, and credential model
- [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) — Core system architecture and Trust Engine state machine

---

## Honest Limitations

- **Demo vs. Real Clinics:** Demo clinics/doctors are seeded only when `SEED_DEMO=true` is explicitly configured and are visibly marked **DEMO ENVIRONMENT**. DoctorTop does not claim real clinic partnerships or official Ministry of Health registry integration.
- **No Paid SMS/Email OTP:** Free launch validates input format, password strength, and account uniqueness, and honestly stores `phoneVerified: false`.
- **Render Free Cold Start:** After 15 minutes of inactivity, Render Free takes ~30–60 seconds to wake on the first request (Android timeouts are tuned accordingly).
- **Legal/Regulatory Review:** Formal HIPAA/GDPR/local privacy review is required before onboarding real clinics and patient health workflows.
