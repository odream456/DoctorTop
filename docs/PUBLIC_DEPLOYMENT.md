# DoctorTop — Free Public Deployment Guide ($0 Infrastructure)

This guide explains how to deploy DoctorTop publicly at **$0/month with no credit card required** using:

1. **Neon Free PostgreSQL** — permanent persistent relational database ($0, no credit card, 1 GB storage, scales to zero when idle and wakes automatically in <500ms without manual resume).
2. **Render Free Web Service** — public HTTPS Node.js backend + Clinic Admin Web Command Center ($0, no credit card, 750 hours/month, automatic TLS/HTTPS).
3. **GitHub Releases** — public APK download without requiring a GitHub login ($0).

---

## Why This Stack Was Chosen

| Service | Free Tier | Credit Card? | Persistence & Limitations | Decision |
|---|---|---|---|---|
| **Render Free Web Service** | $0, 750 hrs/mo, 512 MB RAM, auto HTTPS | No | Ephemeral filesystem (no free disk); sleeps after 15 min idle (~30–60s cold start). Android client timeouts are tuned (`20s` connect / `65s` read) to handle cold starts cleanly. | **Selected** for backend |
| **Neon Free PostgreSQL** | $0 permanent, 1 GB storage, 100 CU-hrs/mo | No | Fully persistent across backend restarts & redeploys; auto-wakes from idle without manual dashboard clicks. | **Selected** for database |
| **Render Free Postgres** | $0 | No | Expires and is deleted after 30 days. | Rejected |
| **Supabase Free Postgres** | $0, 500 MB | No | Pauses project after 7 days of inactivity and requires manual dashboard resume. | Secondary fallback |
| **Koyeb Free** | Restricted | Yes ($29 pre-auth hold) | Requires credit card verification. | Rejected |
| **GitHub Releases** | $0 unlimited public downloads | No | Public direct HTTPS download URL without GitHub login. | **Selected** for APK distribution |

---

## Step 1 — Create a Free Persistent PostgreSQL Database on Neon

1. Go to [https://console.neon.tech](https://console.neon.tech) and sign up (free, no credit card).
2. Click **Create Project**:
   - **Project name:** `doctortop-prod`
   - **PostgreSQL version:** 16 or 17
   - **Region:** Pick the closest region to your Render region (e.g., `AWS Europe (Frankfurt)` or `AWS US East (Virginia)`).
3. Open **Connection Details** and copy the **Pooled connection string**:
   ```
   postgresql://<user>:<password>@<host>-pooler.<region>.aws.neon.tech/neondb?sslmode=require
   ```
   Keep this string private. Never commit it to GitHub.

---

## Step 2 — Push Source Code to a Public GitHub Repository

Ensure `.gitignore` excludes all local secrets, keystores (`*.jks`, `signing.properties`), SQLite files (`server/data/`), and build artifacts (`app/build/`, `*.apk`).

```bash
cd c:\cs\DoctorTop
git status
git remote add origin https://github.com/<your-username>/DoctorTop.git
git branch -M main
git push -u origin main
```

---

## Step 3 — Deploy Backend on Render Free ($0)

The repository includes a ready-to-use Blueprint at [server/render.yaml](../server/render.yaml).

1. Go to [https://dashboard.render.com](https://dashboard.render.com) and sign in with GitHub (free, no credit card).
2. Click **New + → Web Service** (or **New + → Blueprint** and select your `DoctorTop` repo).
3. If creating manually:
   - **Root Directory:** `server`
   - **Runtime:** `Node`
   - **Build Command:** `npm ci --omit=dev`
   - **Start Command:** `node server.js`
   - **Instance Type:** `Free` ($0/month)
   - **Health Check Path:** `/api/health`
4. Add **Environment Variables** in the Render Dashboard:
   - `NODE_ENV` = `production`
   - `DATABASE_URL` = *(paste your Neon PostgreSQL connection string)*
   - `JWT_SECRET` = *(generate a random 64-character hex string — never reuse dev secrets)*
   - `CORS_ORIGIN` = `*` (or your exact admin web origin)
   - `SEED_DEMO` = `false` for clean production, OR `true` **only** if launching a clearly labelled public judge demo environment with simulated clinics/doctors.
   - `DEMO_ADMIN_PASSWORD` = *(optional; only if `SEED_DEMO=true` and you want seeded demo admin/doctor accounts — set a strong private password and never commit it to code).*
5. Click **Create Web Service** and wait for the build to go live.
6. Verify your live backend URL:
   ```bash
   curl https://<your-service>.onrender.com/api/health
   ```
   Expected JSON:
   ```json
   {
     "ok": true,
     "service": "DoctorTop",
     "database": "postgres",
     "demoMode": false
   }
   ```

---

## Step 4 — Rebuild & Sign the Android Release APK Pointing to Your Live HTTPS URL

The Gradle release configuration enforces HTTPS for `DOCTORTOP_API_URL` and reads signing credentials from environment variables or a local gitignored `signing.properties` file kept outside the repository.

```powershell
$env:JAVA_HOME = "$env:USERPROFILE\.jdks\jbr-21.0.11"
$env:DOCTORTOP_SIGNING_FILE = "$env:USERPROFILE\.doctortop-keys\signing.properties"
$gradle = "$env:USERPROFILE\.gradle\wrapper\dists\gradle-8.7-bin\bhs2wmbdwecv87pi65oeuq5iu\gradle-8.7\bin\gradle.bat"

& $gradle :app:assembleRelease `
  -PDOCTORTOP_API_URL=https://<your-service>.onrender.com `
  --no-daemon
```

Verify the signature and generate the SHA-256 checksum:

```powershell
$apk = "c:\cs\DoctorTop\app\build\outputs\apk\release\app-release.apk"
& "$env:LOCALAPPDATA\Android\Sdk\build-tools\34.0.0\apksigner.bat" verify --verbose --print-certs $apk
(Get-FileHash -Path $apk -Algorithm SHA256).Hash
```

---

## Step 5 — Publish Public APK via GitHub Releases ($0)

1. Open your GitHub repository → **Releases → Draft a new release**.
2. Create tag `v3.1.0` and title `DoctorTop v3.1.0 (Signed Android Release)`.
3. Attach `app/build/outputs/apk/release/app-release.apk` (rename to `DoctorTop-v3.1.0-release.apk` if desired).
4. Paste the verified **SHA-256 checksum**, installation instructions, and live backend URL in the release notes.
5. Click **Publish release**.
6. Copy the direct asset link:
   ```
   https://github.com/<your-username>/DoctorTop/releases/download/v3.1.0/DoctorTop-v3.1.0-release.apk
   ```
   Verify in an incognito browser window that the APK downloads directly without signing in to GitHub.

---

## Operational Notes & Free-Tier Limitations

- **Cold starts:** Render Free spins down after 15 minutes of inactivity. The first request after idle takes ~30–60 seconds; subsequent requests are immediate.
- **Database persistence:** All registered patient accounts, clinic data, availability records, and Go-Ready Confirmation visits are persisted in Neon PostgreSQL and survive Render restarts and redeploys.
- **No paid upgrades required:** Neither Neon Free nor Render Free requires a credit card or auto-charges.
- **SMS/Email OTP:** Account registration validates input format, email/username uniqueness, and password strength, but does not integrate a paid SMS or SMTP verification provider in the $0 launch.
