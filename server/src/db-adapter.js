'use strict';

const fs = require('node:fs');
const path = require('node:path');
const { DatabaseSync } = require('node:sqlite');
const { runMigrations } = require('./migrations');

/**
 * Translates SQLite-style positional '?' placeholders to PostgreSQL '$1, $2, ...'
 * while preserving literal '?' characters inside single-quoted SQL strings.
 */
function toPostgresPlaceholders(sql) {
  let idx = 0;
  let inSingle = false;
  let out = '';
  for (let i = 0; i < sql.length; i++) {
    const ch = sql[i];
    if (ch === "'" && sql[i - 1] !== '\\') {
      inSingle = !inSingle;
      out += ch;
    } else if (ch === '?' && !inSingle) {
      idx += 1;
      out += `$${idx}`;
    } else {
      out += ch;
    }
  }
  return out;
}

const PG_SCHEMA_SQL = `
CREATE TABLE IF NOT EXISTS schema_migrations (
  version INTEGER PRIMARY KEY,
  name TEXT NOT NULL,
  applied_at BIGINT NOT NULL
);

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
  latitude DOUBLE PRECISION NOT NULL,
  longitude DOUBLE PRECISION NOT NULL,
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

CREATE TABLE IF NOT EXISTS clinics (
  id TEXT PRIMARY KEY,
  name TEXT NOT NULL,
  country_code TEXT NOT NULL DEFAULT 'UZ',
  region_name TEXT,
  city TEXT NOT NULL,
  district TEXT,
  location_id TEXT,
  address TEXT NOT NULL,
  latitude DOUBLE PRECISION NOT NULL,
  longitude DOUBLE PRECISION NOT NULL,
  timezone TEXT NOT NULL DEFAULT 'UTC',
  currency_code TEXT NOT NULL DEFAULT 'USD',
  contact_phone TEXT NOT NULL DEFAULT '',
  verified_status TEXT NOT NULL DEFAULT 'UNVERIFIED'
    CHECK (verified_status IN ('VERIFIED', 'UNVERIFIED', 'DEMO')),
  clinic_status TEXT NOT NULL DEFAULT 'UNCONFIRMED'
    CHECK (clinic_status IN ('OPEN', 'CLOSED', 'TEMPORARILY_CLOSED', 'UNCONFIRMED')),
  opening_hours_json TEXT NOT NULL DEFAULT '{}',
  accessibility_json TEXT NOT NULL DEFAULT '[]',
  queue_wait_minutes INTEGER,
  queue_updated_at BIGINT,
  active_qr_code TEXT,
  active_qr_token_hash TEXT,
  qr_expires_at BIGINT,
  data_source TEXT NOT NULL DEFAULT 'USER_PROVIDED'
    CHECK (data_source IN ('REAL', 'USER_PROVIDED', 'UNVERIFIED', 'DEMO')),
  created_at BIGINT NOT NULL,
  updated_at BIGINT NOT NULL
);

CREATE TABLE IF NOT EXISTS users (
  id TEXT PRIMARY KEY,
  role TEXT NOT NULL CHECK (role IN ('PATIENT', 'DOCTOR', 'CLINIC_ADMIN', 'SUPER_ADMIN')),
  full_name TEXT NOT NULL,
  username TEXT NOT NULL,
  email TEXT,
  phone TEXT NOT NULL DEFAULT '',
  phone_e164 TEXT,
  phone_country_code TEXT,
  phone_verified INTEGER NOT NULL DEFAULT 0 CHECK (phone_verified IN (0, 1)),
  country_code TEXT,
  password_hash TEXT NOT NULL,
  password_salt TEXT NOT NULL,
  preferred_language TEXT NOT NULL DEFAULT 'en',
  clinic_id TEXT REFERENCES clinics(id) ON DELETE SET NULL,
  account_status TEXT NOT NULL DEFAULT 'ACTIVE' CHECK (account_status IN ('ACTIVE', 'SUSPENDED')),
  data_source TEXT NOT NULL DEFAULT 'USER_PROVIDED'
    CHECK (data_source IN ('REAL', 'USER_PROVIDED', 'UNVERIFIED', 'DEMO')),
  created_at BIGINT NOT NULL,
  updated_at BIGINT NOT NULL
);

CREATE UNIQUE INDEX IF NOT EXISTS idx_pg_users_username_ci ON users (LOWER(username));
CREATE UNIQUE INDEX IF NOT EXISTS idx_pg_users_email_ci ON users (LOWER(email)) WHERE email IS NOT NULL;

CREATE TABLE IF NOT EXISTS clinic_admin_memberships (
  user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  clinic_id TEXT NOT NULL REFERENCES clinics(id) ON DELETE CASCADE,
  granted_by TEXT REFERENCES users(id) ON DELETE SET NULL,
  created_at BIGINT NOT NULL,
  PRIMARY KEY (user_id, clinic_id)
);

CREATE TABLE IF NOT EXISTS doctors (
  id TEXT PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
  clinic_id TEXT NOT NULL REFERENCES clinics(id) ON DELETE CASCADE,
  full_name TEXT NOT NULL,
  specialty TEXT NOT NULL,
  qualification_status TEXT NOT NULL DEFAULT 'UNVERIFIED'
    CHECK (qualification_status IN ('VERIFIED', 'UNVERIFIED', 'DEMO')),
  qualifications_uz TEXT NOT NULL DEFAULT '',
  qualifications_ru TEXT NOT NULL DEFAULT '',
  qualifications_en TEXT NOT NULL DEFAULT '',
  qualifications_i18n_json TEXT NOT NULL DEFAULT '{}',
  experience_years INTEGER,
  languages_json TEXT NOT NULL DEFAULT '["en"]',
  services_json TEXT NOT NULL DEFAULT '[]',
  profile_image TEXT,
  consultation_fee_uzs INTEGER,
  consultation_fee_minor BIGINT,
  currency_code TEXT NOT NULL DEFAULT 'USD',
  fee_verified INTEGER NOT NULL DEFAULT 0 CHECK (fee_verified IN (0, 1)),
  working_schedule_json TEXT NOT NULL DEFAULT '{}',
  account_status TEXT NOT NULL DEFAULT 'ACTIVE' CHECK (account_status IN ('ACTIVE', 'SUSPENDED')),
  data_source TEXT NOT NULL DEFAULT 'USER_PROVIDED'
    CHECK (data_source IN ('REAL', 'USER_PROVIDED', 'UNVERIFIED', 'DEMO')),
  updated_at BIGINT NOT NULL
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
  verified_at BIGINT,
  expires_at BIGINT,
  verified_by TEXT REFERENCES users(id) ON DELETE SET NULL,
  evidence_reference TEXT NOT NULL DEFAULT '',
  notes TEXT NOT NULL DEFAULT '',
  created_at BIGINT NOT NULL,
  updated_at BIGINT NOT NULL
);

CREATE TABLE IF NOT EXISTS doctor_availability (
  id TEXT PRIMARY KEY,
  doctor_id TEXT NOT NULL UNIQUE REFERENCES doctors(id) ON DELETE CASCADE,
  clinic_id TEXT NOT NULL REFERENCES clinics(id) ON DELETE CASCADE,
  shift_status TEXT NOT NULL DEFAULT 'OFF_DUTY' CHECK (shift_status IN ('OFF_DUTY', 'ON_SHIFT', 'SHIFT_ENDED')),
  on_site_status TEXT NOT NULL DEFAULT 'UNCONFIRMED' CHECK (on_site_status IN ('UNCONFIRMED', 'ON_SITE_UNCONFIRMED', 'ON_SITE_VERIFIED')),
  walk_in_status TEXT NOT NULL DEFAULT 'NOT_ACCEPTING' CHECK (walk_in_status IN ('NOT_ACCEPTING', 'ACCEPTING_WALK_INS', 'BUSY', 'ON_BREAK')),
  walk_in_capacity_remaining INTEGER,
  last_updated_at BIGINT NOT NULL,
  verification_method TEXT NOT NULL DEFAULT 'NONE'
    CHECK (verification_method IN ('NONE', 'QR_CHECKIN', 'ADMIN_CONFIRM', 'QR_AND_GEOFENCE', 'SELF_REPORTED')),
  verified_by TEXT REFERENCES users(id) ON DELETE SET NULL,
  verification_expiry BIGINT NOT NULL DEFAULT 0,
  expires_at BIGINT NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS visit_requests (
  id TEXT PRIMARY KEY,
  confirmation_ref TEXT NOT NULL UNIQUE,
  patient_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  doctor_id TEXT NOT NULL REFERENCES doctors(id) ON DELETE CASCADE,
  clinic_id TEXT NOT NULL REFERENCES clinics(id) ON DELETE CASCADE,
  requested_arrival_start BIGINT NOT NULL,
  requested_arrival_end BIGINT NOT NULL,
  status TEXT NOT NULL DEFAULT 'PENDING'
    CHECK (status IN ('PENDING', 'ACCEPTED', 'ALTERNATIVE_TIME', 'UNAVAILABLE', 'EXPIRED', 'CANCELLED', 'ARRIVED', 'COMPLETED')),
  response_message TEXT NOT NULL DEFAULT '',
  accepted_arrival_start BIGINT,
  accepted_arrival_end BIGINT,
  responded_by TEXT REFERENCES users(id) ON DELETE SET NULL,
  responded_at BIGINT,
  expires_at BIGINT NOT NULL,
  created_at BIGINT NOT NULL,
  updated_at BIGINT NOT NULL
);

CREATE TABLE IF NOT EXISTS visit_events (
  id TEXT PRIMARY KEY,
  visit_request_id TEXT NOT NULL REFERENCES visit_requests(id) ON DELETE CASCADE,
  actor_id TEXT REFERENCES users(id) ON DELETE SET NULL,
  event_type TEXT NOT NULL,
  metadata_json TEXT NOT NULL DEFAULT '{}',
  timestamp BIGINT NOT NULL
);

CREATE TABLE IF NOT EXISTS clinic_verification_events (
  id TEXT PRIMARY KEY,
  clinic_id TEXT NOT NULL REFERENCES clinics(id) ON DELETE CASCADE,
  doctor_id TEXT NOT NULL REFERENCES doctors(id) ON DELETE CASCADE,
  verification_type TEXT NOT NULL,
  verified_by TEXT REFERENCES users(id) ON DELETE SET NULL,
  result TEXT NOT NULL DEFAULT 'INFO' CHECK (result IN ('PASSED', 'FAILED', 'INFO')),
  notes TEXT NOT NULL DEFAULT '',
  timestamp BIGINT NOT NULL
);

CREATE TABLE IF NOT EXISTS reviews (
  id TEXT PRIMARY KEY,
  doctor_id TEXT NOT NULL REFERENCES doctors(id) ON DELETE CASCADE,
  author_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  author_name TEXT NOT NULL,
  visit_request_id TEXT NOT NULL REFERENCES visit_requests(id) ON DELETE CASCADE,
  stars INTEGER NOT NULL CHECK (stars BETWEEN 1 AND 5),
  comment TEXT NOT NULL DEFAULT '',
  created_at BIGINT NOT NULL,
  UNIQUE (doctor_id, author_id)
);

CREATE INDEX IF NOT EXISTS idx_clinics_country_city ON clinics(country_code, city);
CREATE INDEX IF NOT EXISTS idx_locations_country ON locations(country_code, city_name);
CREATE INDEX IF NOT EXISTS idx_emergency_country ON emergency_contacts(country_code, region_name);
CREATE INDEX IF NOT EXISTS idx_doctors_clinic ON doctors(clinic_id);
CREATE INDEX IF NOT EXISTS idx_avail_clinic ON doctor_availability(clinic_id);
CREATE INDEX IF NOT EXISTS idx_visits_patient ON visit_requests(patient_id, status);
CREATE INDEX IF NOT EXISTS idx_visits_doctor ON visit_requests(doctor_id, status);
CREATE INDEX IF NOT EXISTS idx_visits_clinic ON visit_requests(clinic_id, status);
CREATE INDEX IF NOT EXISTS idx_visits_expires ON visit_requests(status, expires_at);
CREATE INDEX IF NOT EXISTS idx_cred_doctor ON doctor_credentials(doctor_id, verification_status);
`;

function coercePgRow(row) {
  if (!row) return null;
  const out = {};
  for (const [k, v] of Object.entries(row)) {
    // node-postgres returns BIGINT as string; coerce safe integers to JS Number to match SQLite behavior
    if (
      typeof v === 'string' &&
      /^-?\d+$/.test(v) &&
      (k.endsWith('_at') ||
        k.endsWith('_start') ||
        k.endsWith('_end') ||
        k.endsWith('_expiry') ||
        k.endsWith('_minor') ||
        k === 'timestamp' ||
        k === 'c' ||
        k === 'review_count')
    ) {
      const n = Number(v);
      out[k] = Number.isSafeInteger(n) ? n : v;
    } else {
      out[k] = v;
    }
  }
  return out;
}

function wrapSqlite(rawDb) {
  const api = {
    dialect: 'sqlite',
    raw: rawDb,
    async queryOne(sql, params = []) {
      const row = rawDb.prepare(sql).get(...params);
      return row ? { ...row } : null;
    },
    async queryAll(sql, params = []) {
      return rawDb.prepare(sql).all(...params).map((r) => ({ ...r }));
    },
    async execute(sql, params = []) {
      return rawDb.prepare(sql).run(...params);
    },
    async execScript(sql) {
      rawDb.exec(sql);
    },
    async transaction(fn) {
      rawDb.exec('BEGIN IMMEDIATE');
      try {
        const res = await fn(api);
        rawDb.exec('COMMIT');
        return res;
      } catch (err) {
        try { rawDb.exec('ROLLBACK'); } catch (_) {}
        throw err;
      }
    },
    async healthCheck() {
      const row = rawDb.prepare('SELECT 1 AS ok').get();
      return row && row.ok === 1;
    },
    async close() {
      rawDb.close();
    },
  };
  return api;
}

async function openPostgresAdapter(databaseUrl) {
  const { Pool } = require('pg');
  const useSsl = !databaseUrl.includes('localhost') && !databaseUrl.includes('127.0.0.1');
  const pool = new Pool({
    connectionString: databaseUrl,
    ssl: useSsl ? { rejectUnauthorized: false } : false,
    max: 10,
    idleTimeoutMillis: 30_000,
    connectionTimeoutMillis: 15_000,
  });

  const makeRunner = (client) => ({
    dialect: 'postgres',
    async queryOne(sql, params = []) {
      const pgSql = toPostgresPlaceholders(sql);
      const res = await client.query(pgSql, params);
      return res.rows.length ? coercePgRow(res.rows[0]) : null;
    },
    async queryAll(sql, params = []) {
      const pgSql = toPostgresPlaceholders(sql);
      const res = await client.query(pgSql, params);
      return res.rows.map(coercePgRow);
    },
    async execute(sql, params = []) {
      const pgSql = toPostgresPlaceholders(sql);
      return client.query(pgSql, params);
    },
    async execScript(sql) {
      return client.query(sql);
    },
  });

  // Initialize PostgreSQL schema idempotently
  await pool.query(PG_SCHEMA_SQL);
  await pool.query(
    `INSERT INTO schema_migrations (version, name, applied_at) VALUES (1, 'v3_global_pg_init', $1) ON CONFLICT (version) DO NOTHING`,
    [Date.now()]
  );

  const root = makeRunner(pool);
  root.transaction = async (fn) => {
    const client = await pool.connect();
    try {
      await client.query('BEGIN');
      const tx = makeRunner(client);
      const res = await fn(tx);
      await client.query('COMMIT');
      return res;
    } catch (err) {
      try { await client.query('ROLLBACK'); } catch (_) {}
      throw err;
    } finally {
      client.release();
    }
  };
  root.healthCheck = async () => {
    const res = await pool.query('SELECT 1 AS ok');
    return res.rows[0] && Number(res.rows[0].ok) === 1;
  };
  root.close = async () => {
    await pool.end();
  };
  return root;
}

async function openDatabaseAdapter({ databaseUrl = process.env.DATABASE_URL, sqlitePath } = {}) {
  if (databaseUrl && String(databaseUrl).trim()) {
    return openPostgresAdapter(String(databaseUrl).trim());
  }
  const { openDatabase } = require('./db');
  const raw = openDatabase(sqlitePath || ':memory:');
  return wrapSqlite(raw);
}

module.exports = {
  openDatabaseAdapter,
  wrapSqlite,
  toPostgresPlaceholders,
  PG_SCHEMA_SQL,
};
