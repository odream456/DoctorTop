# DoctorTop — Public Judge & Demo User Guide

> **Tagline:** *Know your doctor is ready before you leave home.*
>
> **Important Notice:** Demonstration clinics and doctor profiles shown when the backend runs with `SEED_DEMO=true` are clearly marked **DEMO ENVIRONMENT** and represent simulated sample data—not real clinical availability. DoctorTop is a healthcare-access platform, not a diagnostic tool or emergency dispatch service.

---

## 1. Download & Install the Android App

1. Open the **GitHub Releases** APK download link provided in the submission.
2. Download `DoctorTop-v3.1.0-release.apk` (no GitHub login required).
3. On your Android phone (Android 7.0 / API 24 or newer):
   - Tap the downloaded `.apk` file.
   - If prompted, enable **Install unknown apps** for your browser or file manager.
   - Tap **Install** and then **Open**.
4. *(Optional)* Verify file integrity by comparing the downloaded file's SHA-256 hash against the checksum published in the GitHub Release notes.

---

## 2. Register a Brand-New Patient Account

1. On the **DoctorTop** sign-in screen, tap **Register**.
2. Fill in your details:
   - **Full Name** (e.g., `Alex Rivera`)
   - **Email** (optional or required for email login, e.g., `alex.rivera@example.com`)
   - **Phone** (international E.164 format supported, e.g., `+14155550199` or `+998901234567`)
   - **Username** (unique, e.g., `alex_judge`)
   - **Password** (minimum 8 characters)
3. Tap **Register**.
   - *First request note:* If the free Render backend has been idle for 15+ minutes, the initial request may take **30–60 seconds** while the server wakes up. Subsequent requests are fast.
4. You will be signed in immediately and taken to the **Patient Home Dashboard**.

> Ordinary self-registration always creates a `PATIENT` account and never grants doctor or administrator privileges.

---

## 3. Explore Patient Features

1. **Country & Location Selector:**
   - Tap the location chip at the top of the Home screen to switch countries or cities without requiring GPS permission (Qarshi, Uzbekistan is available as the default demo location).
   - Notice how **Emergency Information** adapts automatically to the selected country without assuming `103` works everywhere.
2. **Browse & Filter Doctors:**
   - Tap **Find Available Doctors**, **Available Now**, or **Map**.
   - Inspect the four separate availability indicators on every doctor card:
     - **Clinic Status** (`Clinic Open` / `Closed`)
     - **On-Site Verification** (`Doctor Verified On-site` + timestamp, e.g. *"Verified on-site 2 min ago"*)
     - **Walk-In Status** (`Accepting Walk-ins` + remaining slots, or `Busy` / `On Break`)
     - **Visit Confirmed** (only after clinic confirmation)
3. **Request a Go-Ready Confirmation™:**
   - Open a doctor who is **Verified On-site** and **Accepting Walk-ins**.
   - Tap **Confirm Before I Travel**.
   - Choose an arrival window (e.g., *Within 30 minutes*) and submit.
   - Track the real-time status screen (`PENDING → ACCEPTED / ALTERNATIVE TIME / UNAVAILABLE / EXPIRED / CANCELLED`).
   - When accepted, tap **Open Visit Pass** to inspect the confirmation reference (`DT-XXXXX`), non-PII QR code, confirmed arrival window in clinic local time, expiration time, and directions.
4. **Session Persistence & Logout:**
   - Open **Account** (top-right) → **Logout**.
   - Sign back in with your newly registered username or email + password.
   - Close and reopen the app — your session stays active until logout or JWT expiration, and your account remains persisted in PostgreSQL even after backend restarts.

---

## 4. Custom Backend URL (Optional)

If you are testing against a different deployment URL:
- Tap **Backend Server URL** on the Login screen or inside **Account**, enter the full `https://...` URL, and tap **Save**.

---

## 5. Clinic Admin Web Command Center

Authorized clinic administrators can manage clinics, rotate 15-minute attendance QR codes, verify doctors on-site, configure clinic timezones/currencies, and respond to incoming Go-Ready requests at:

```
https://<your-backend-host>/admin
```

*(Admin credentials are never published in client source code; administrators sign in with credentials provisioned securely on the server.)*
