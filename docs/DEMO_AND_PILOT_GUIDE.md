# DoctorTop — Demo Guide, Pilot Study Design & Presentation Script

## 1. End-to-End Live Demo Walkthrough (All 3 Roles Synced in Real Time)

1. Start the backend:
   ```bash
   cd server
   npm start
   ```
2. Open the **Clinic Admin Web Command Center** at `http://localhost:3000/admin` and sign in as `admin_clinic_a` / `Admin123!`.
   - Observe the persistent **DEMO ENVIRONMENT** banner, live SSE connection indicator (`● Live sync active`), KPI cards, clinic opening status (`OPEN`), and the active rotating **6-digit Check-in Code + QR**.
3. On an Android device or emulator running the **DoctorTop APK**, configure **Backend Server URL** (`http://10.0.2.2:3000` for Android Emulator, or your computer's LAN/HTTPS URL) and sign in as **Doctor** (`doctor_demo` / `Doctor123!`):
   - Tap **Start Shift** → status becomes `ON_SITE_UNCONFIRMED`.
   - Tap **Verify On-site** and enter the live 6-digit code shown on the Clinic Admin portal → status upgrades to **✓ Doctor Verified On-site (FRESH)**.
   - Tap **Accept Walk-ins** and set capacity (e.g., `4`).
4. Sign in on a second device (or switch account) as **Patient** (`patient_demo` / `Patient123!`):
   - Confirm the **DEMO ENVIRONMENT** banner, Qarshi location selector, and `"Find a doctor who's ready to see you."` home screen.
   - Tap **Find Available Doctors** → observe separate badges (`✓ Clinic Open`, `✓ Doctor Verified On-site`, `✓ Accepting Walk-ins (4 left)`, `Verified on-site 0 minutes ago`).
   - Open `Dr. Bekzod Aliyev (Demo)` → tap **Confirm Before I Travel** → select **Within the next 30 minutes** → submit.
5. Watch the request appear **immediately via SSE** in the Clinic Admin Web Command Center and the Doctor Dashboard.
   - Click **Accept** (or test **Alternative Time** → Patient accepts alternative!).
6. Watch the Patient app update live to **Visit Confirmed** and tap **Open Visit Pass**:
   - Inspect the confirmation reference (`DT-XXXXX`), non-PII scannable QR code, arrival window, expiration time, `"Waiting time unavailable — contact the clinic."` honesty policy, and Google Maps directions.
7. In the Clinic Admin Web Command Center, enter the confirmation ref (`DT-XXXXX`) into **Verify Pass**, mark **Arrived** and **Complete**, and inspect **Analytics & Audit Trail** to see observed metrics update live.

---

## 2. Measurable Pilot Study Protocol (Qarshi / Qashqadaryo)

DoctorTop never fabricates "wasted trips avoided" figures. To measure real-world healthcare access impact in a future Qarshi/Qashqadaryo clinic pilot (3–5 outpatient clinics over 4 weeks):

1. **Baseline Phase (Weeks 1–2, pre-DoctorTop):**
   - Log walk-in patients arriving at participating clinic reception desks without prior live verification (`N_baseline`).
   - Record the count and percentage unable to see their intended specialist due to doctor absence, shift change, or closed walk-in intake (`U_baseline`), plus self-reported one-way travel time and transport cost.
2. **Intervention Phase (Weeks 3–4, with DoctorTop Go-Ready Confirmation™):**
   - Introduce DoctorTop at participating clinics with staff-operated rotating QR check-ins and Go-Ready Confirmation responses.
   - Measure automatically from platform audit logs: total requests, confirmation rate, alternative-time acceptance rate, decline/expiry rate, median clinic response time, and confirmed arrival completion rate.
   - Record unsuccessful walk-in visits among DoctorTop-confirmed patients (`U_intervention`).
3. **Honest Reporting:**
   - Report exact sample sizes (`N_baseline`, `N_intervention`), confidence intervals, clinic drop-offs, peak-hour limitations, and cases where urgent clinical priorities required rescheduling a confirmed pass.

---

## 3. Three-Minute Demonstration Script

> **Eligibility Note:** Keep any HackTheCure presentation/submission strictly on hold until event organizers confirm in writing whether an upgraded pre-existing codebase is eligible.

- **0:00–0:35 — The Real Problem (Qarshi, Uzbekistan):**
  "In Qarshi and across Qashqadaryo, a patient travelling from a rural district to see a specialist often spends an hour and transport money only to hear at reception: *the doctor stepped out, their shift ended, or walk-ins are full.* Static directories show schedules and ratings — not whether a specific doctor can actually receive you right now."
- **0:35–1:15 — The Core Innovation (Go-Ready Confirmation™ + Trust Engine):**
  "DoctorTop solves this with two pillars. First, our Verified Availability Trust Engine separates four realities that other apps blur together: whether the clinic is open, whether the doctor is verified physically on-site using a rotating 15-minute clinic code rather than spoofable GPS alone, whether they are accepting walk-ins, and how fresh that confirmation is — automatically expiring stale statuses. Second, **Go-Ready Confirmation™** lets patients verify directly with the clinic *before leaving home*."
- **1:15–2:30 — Live 3-Role Sync Demo (Clearly Labeled Demo Environment):**
  - Show Clinic Admin Web Command Center generating a live rotating check-in code.
  - Show Doctor starting shift, verifying on-site with the clinic code, and opening walk-in slots.
  - Show Patient searching in Uzbek/Russian/English, seeing separated status chips, and pressing **Confirm Before I Travel**.
  - Show real-time SSE alert arriving on the Clinic Admin portal → Coordinator clicks **Accept** → Patient instantly receives a time-limited **Visit Pass** with a non-PII QR code and directions.
  - Briefly highlight medical safety: no AI diagnosis or symptom reassurance, unobstructed Ambulance `103` access, and honest `"Waiting time unavailable"` when no real queue data exists.
- **2:30–3:00 — Feasibility, Architecture & Next Step:**
  "Patient, Doctor, and Clinic Admin workflows run live on a unified Kotlin Android app, Node.js + SQLite + JWT + SSE backend, and responsive web portal — backed by automated RBAC and edge-case tests. Next, we will run a 4-week controlled pilot across 3 Qarshi clinics to measure real reductions in unsuccessful patient journeys with full statistical transparency."
