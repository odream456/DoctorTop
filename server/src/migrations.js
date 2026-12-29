'use strict';

/**
 * Non-destructive, idempotent SQLite schema migration runner.
 * Preserves existing v2.0 Qarshi data while upgrading to the v3.0 Global schema
 * (country-independent geography, IANA timezones, ISO 4217 currencies, E.164/email auth,
 * configurable emergency directory, multi-clinic admin memberships, and extensible credentials).
 */

function hasColumn(db, table, column) {
  const cols = db.prepare(`PRAGMA table_info(${table})`).all();
  return cols.some((c) => c.name === column);
}

const MIGRATIONS = [
  {
    version: 1,
    name: 'v3_global_geography_currency_tz_emergency_credentials',
    up(db) {
      db.exec(`
        CREATE TABLE IF NOT EXISTS countries (
          code TEXT PRIMARY KEY,
          name_i18n_json TEXT NOT NULL,
          calling_code TEXT NOT NULL,
          default_currency TEXT NOT NULL,
          default_timezone TEXT NOT NULL,
          default_language TEXT NOT NULL DEFAULT 'en',
          admin_division_label TEXT,
          has_districts INTEGER NOT NULL DEFAULT 1 CHECK (has_districts IN (0, 1)),
          data_residency_region TEXT NOT NULL DEFAULT 'global',
          active INTEGER NOT NULL DEFAULT 1 CHECK (active IN (0, 1))
        );

        CREATE TABLE IF NOT EXISTS locations (
          id TEXT PRIMARY KEY,
          country_code TEXT NOT NULL REFERENCES countries(code) ON DELETE CASCADE,
          region_name TEXT,
          city_name TEXT NOT NULL,
          district_name TEXT,
          latitude REAL NOT NULL,
          longitude REAL NOT NULL,
          timezone TEXT NOT NULL,
          is_default_demo INTEGER NOT NULL DEFAULT 0 CHECK (is_default_demo IN (0, 1))
        );

        CREATE TABLE IF NOT EXISTS emergency_contacts (
          id TEXT PRIMARY KEY,
          country_code TEXT NOT NULL REFERENCES countries(code) ON DELETE CASCADE,
          region_name TEXT,
          category TEXT NOT NULL CHECK (category IN ('AMBULANCE', 'GENERAL_EMERGENCY', 'POISON_CONTROL')),
          phone_number TEXT NOT NULL,
          instructions_i18n_json TEXT NOT NULL,
          source_name TEXT NOT NULL,
          verified_at TEXT NOT NULL,
          verification_status TEXT NOT NULL DEFAULT 'VERIFIED_PUBLIC_SOURCE'
            CHECK (verification_status IN ('VERIFIED_PUBLIC_SOURCE', 'UNVERIFIED'))
        );

        CREATE TABLE IF NOT EXISTS clinic_admin_memberships (
          user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
          clinic_id TEXT NOT NULL REFERENCES clinics(id) ON DELETE CASCADE,
          granted_by TEXT REFERENCES users(id) ON DELETE SET NULL,
          created_at INTEGER NOT NULL,
          PRIMARY KEY (user_id, clinic_id)
        );

        CREATE TABLE IF NOT EXISTS doctor_credentials (
          id TEXT PRIMARY KEY,
          doctor_id TEXT NOT NULL REFERENCES doctors(id) ON DELETE CASCADE,
          issuing_country_code TEXT NOT NULL REFERENCES countries(code),
          licensing_authority TEXT NOT NULL,
          credential_reference TEXT NOT NULL,
          verification_method TEXT NOT NULL
            CHECK (verification_method IN ('REGISTRY_API', 'MANUAL_DOCUMENT_REVIEW', 'CLINIC_ATTESTATION', 'DEMO_SIMULATION')),
          verification_status TEXT NOT NULL DEFAULT 'PENDING'
            CHECK (verification_status IN ('PENDING', 'VERIFIED', 'EXPIRED', 'REVOKED', 'DEMO')),
          verified_at INTEGER,
          expires_at INTEGER,
          verified_by TEXT REFERENCES users(id) ON DELETE SET NULL,
          evidence_reference TEXT NOT NULL DEFAULT '',
          notes TEXT NOT NULL DEFAULT '',
          created_at INTEGER NOT NULL,
          updated_at INTEGER NOT NULL
        );

        CREATE INDEX IF NOT EXISTS idx_locations_country ON locations(country_code, city_name);
        CREATE INDEX IF NOT EXISTS idx_emergency_country ON emergency_contacts(country_code, region_name);
        CREATE INDEX IF NOT EXISTS idx_cred_doctor ON doctor_credentials(doctor_id, verification_status);
        CREATE INDEX IF NOT EXISTS idx_admin_memberships_clinic ON clinic_admin_memberships(clinic_id);
      `);

      // Non-destructive column additions on clinics
      const clinicCols = [
        ['country_code', "TEXT NOT NULL DEFAULT 'UZ'"],
        ['region_name', 'TEXT'],
        ['location_id', 'TEXT'],
        ['timezone', "TEXT NOT NULL DEFAULT 'Asia/Tashkent'"],
        ['currency_code', "TEXT NOT NULL DEFAULT 'UZS'"],
      ];
      for (const [col, def] of clinicCols) {
        if (!hasColumn(db, 'clinics', col)) {
          db.exec(`ALTER TABLE clinics ADD COLUMN ${col} ${def}`);
        }
      }

      // Non-destructive column additions on users (email + E.164 phone + country)
      const userCols = [
        ['email', 'TEXT'],
        ['phone_e164', 'TEXT'],
        ['phone_country_code', 'TEXT'],
        ['phone_verified', 'INTEGER NOT NULL DEFAULT 0'],
        ['country_code', 'TEXT'],
      ];
      for (const [col, def] of userCols) {
        if (!hasColumn(db, 'users', col)) {
          db.exec(`ALTER TABLE users ADD COLUMN ${col} ${def}`);
        }
      }
      db.exec('CREATE UNIQUE INDEX IF NOT EXISTS idx_users_email_unique ON users(email COLLATE NOCASE) WHERE email IS NOT NULL');

      // Non-destructive column additions on doctors (currency-agnostic minor units + extensible i18n JSON)
      const docCols = [
        ['consultation_fee_minor', 'INTEGER'],
        ['currency_code', "TEXT NOT NULL DEFAULT 'UZS'"],
        ['qualifications_i18n_json', "TEXT NOT NULL DEFAULT '{}'"],
      ];
      for (const [col, def] of docCols) {
        if (!hasColumn(db, 'doctors', col)) {
          db.exec(`ALTER TABLE doctors ADD COLUMN ${col} ${def}`);
        }
      }

      // Backfill existing consultation_fee_uzs -> consultation_fee_minor non-destructively
      if (hasColumn(db, 'doctors', 'consultation_fee_uzs')) {
        db.exec(`
          UPDATE doctors
          SET consultation_fee_minor = consultation_fee_uzs, currency_code = 'UZS'
          WHERE consultation_fee_minor IS NULL AND consultation_fee_uzs IS NOT NULL
        `);
      }

      // Backfill existing CLINIC_ADMIN users.clinic_id into clinic_admin_memberships
      db.exec(`
        INSERT OR IGNORE INTO clinic_admin_memberships (user_id, clinic_id, granted_by, created_at)
        SELECT id, clinic_id, NULL, created_at FROM users
        WHERE role = 'CLINIC_ADMIN' AND clinic_id IS NOT NULL
      `);

      db.exec('CREATE INDEX IF NOT EXISTS idx_clinics_country_city ON clinics(country_code, city)');
    },
  },
];

function runMigrations(db) {
  db.exec(`
    CREATE TABLE IF NOT EXISTS schema_migrations (
      version INTEGER PRIMARY KEY,
      name TEXT NOT NULL,
      applied_at INTEGER NOT NULL
    );
  `);

  const applied = new Set(
    db.prepare('SELECT version FROM schema_migrations').all().map((r) => r.version)
  );

  for (const m of MIGRATIONS) {
    if (applied.has(m.version)) continue;
    db.exec('BEGIN IMMEDIATE');
    try {
      m.up(db);
      db.prepare('INSERT INTO schema_migrations (version, name, applied_at) VALUES (?, ?, ?)').run(
        m.version,
        m.name,
        Date.now()
      );
      db.exec('COMMIT');
    } catch (err) {
      try { db.exec('ROLLBACK'); } catch (_) {}
      throw err;
    }
  }
}

module.exports = { runMigrations };
