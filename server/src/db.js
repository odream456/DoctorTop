'use strict';

const fs = require('node:fs');
const path = require('node:path');
const { DatabaseSync } = require('node:sqlite');
const { runMigrations } = require('./migrations');

function openDatabase(dbPath) {
  if (dbPath !== ':memory:') {
    fs.mkdirSync(path.dirname(dbPath), { recursive: true });
  }
  const db = new DatabaseSync(dbPath);
  db.exec(`
    PRAGMA foreign_keys = ON;
    PRAGMA journal_mode = WAL;
    PRAGMA busy_timeout = 5000;
  `);
  initSchema(db);
  runMigrations(db);
  return db;
}

function initSchema(db) {
  db.exec(`
    CREATE TABLE IF NOT EXISTS clinics (
      id TEXT PRIMARY KEY,
      name TEXT NOT NULL,
      country_code TEXT NOT NULL DEFAULT 'UZ',
      region_name TEXT,
      city TEXT NOT NULL,
      district TEXT,
      location_id TEXT,
      address TEXT NOT NULL,
      latitude REAL NOT NULL,
      longitude REAL NOT NULL,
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
      queue_updated_at INTEGER,
      active_qr_code TEXT,
      active_qr_token_hash TEXT,
      qr_expires_at INTEGER,
      data_source TEXT NOT NULL DEFAULT 'DEMO'
        CHECK (data_source IN ('REAL', 'USER_PROVIDED', 'UNVERIFIED', 'DEMO')),
      created_at INTEGER NOT NULL,
      updated_at INTEGER NOT NULL
    );

    CREATE TABLE IF NOT EXISTS users (
      id TEXT PRIMARY KEY,
      role TEXT NOT NULL
        CHECK (role IN ('PATIENT', 'DOCTOR', 'CLINIC_ADMIN', 'SUPER_ADMIN')),
      full_name TEXT NOT NULL,
      username TEXT NOT NULL UNIQUE COLLATE NOCASE,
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
      account_status TEXT NOT NULL DEFAULT 'ACTIVE'
        CHECK (account_status IN ('ACTIVE', 'SUSPENDED')),
      data_source TEXT NOT NULL DEFAULT 'USER_PROVIDED'
        CHECK (data_source IN ('REAL', 'USER_PROVIDED', 'UNVERIFIED', 'DEMO')),
      created_at INTEGER NOT NULL,
      updated_at INTEGER NOT NULL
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
      consultation_fee_minor INTEGER,
      currency_code TEXT NOT NULL DEFAULT 'USD',
      fee_verified INTEGER NOT NULL DEFAULT 0 CHECK (fee_verified IN (0, 1)),
      working_schedule_json TEXT NOT NULL DEFAULT '{}',
      account_status TEXT NOT NULL DEFAULT 'ACTIVE'
        CHECK (account_status IN ('ACTIVE', 'SUSPENDED')),
      data_source TEXT NOT NULL DEFAULT 'DEMO'
        CHECK (data_source IN ('REAL', 'USER_PROVIDED', 'UNVERIFIED', 'DEMO')),
      updated_at INTEGER NOT NULL
    );

    CREATE TABLE IF NOT EXISTS doctor_availability (
      id TEXT PRIMARY KEY,
      doctor_id TEXT NOT NULL UNIQUE REFERENCES doctors(id) ON DELETE CASCADE,
      clinic_id TEXT NOT NULL REFERENCES clinics(id) ON DELETE CASCADE,
      shift_status TEXT NOT NULL DEFAULT 'OFF_DUTY'
        CHECK (shift_status IN ('OFF_DUTY', 'ON_SHIFT', 'SHIFT_ENDED')),
      on_site_status TEXT NOT NULL DEFAULT 'UNCONFIRMED'
        CHECK (on_site_status IN ('UNCONFIRMED', 'ON_SITE_UNCONFIRMED', 'ON_SITE_VERIFIED')),
      walk_in_status TEXT NOT NULL DEFAULT 'NOT_ACCEPTING'
        CHECK (walk_in_status IN ('NOT_ACCEPTING', 'ACCEPTING_WALK_INS', 'BUSY', 'ON_BREAK')),
      walk_in_capacity_remaining INTEGER,
      last_updated_at INTEGER NOT NULL,
      verification_method TEXT NOT NULL DEFAULT 'NONE'
        CHECK (verification_method IN ('NONE', 'QR_CHECKIN', 'ADMIN_CONFIRM', 'QR_AND_GEOFENCE', 'SELF_REPORTED')),
      verified_by TEXT REFERENCES users(id) ON DELETE SET NULL,
      verification_expiry INTEGER NOT NULL DEFAULT 0,
      expires_at INTEGER NOT NULL DEFAULT 0
    );

    CREATE TABLE IF NOT EXISTS visit_requests (
      id TEXT PRIMARY KEY,
      confirmation_ref TEXT NOT NULL UNIQUE,
      patient_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
      doctor_id TEXT NOT NULL REFERENCES doctors(id) ON DELETE CASCADE,
      clinic_id TEXT NOT NULL REFERENCES clinics(id) ON DELETE CASCADE,
      requested_arrival_start INTEGER NOT NULL,
      requested_arrival_end INTEGER NOT NULL,
      status TEXT NOT NULL DEFAULT 'PENDING'
        CHECK (status IN ('PENDING', 'ACCEPTED', 'ALTERNATIVE_TIME', 'UNAVAILABLE', 'EXPIRED', 'CANCELLED', 'ARRIVED', 'COMPLETED')),
      response_message TEXT NOT NULL DEFAULT '',
      accepted_arrival_start INTEGER,
      accepted_arrival_end INTEGER,
      responded_by TEXT REFERENCES users(id) ON DELETE SET NULL,
      responded_at INTEGER,
      expires_at INTEGER NOT NULL,
      created_at INTEGER NOT NULL,
      updated_at INTEGER NOT NULL
    );

    CREATE TABLE IF NOT EXISTS visit_events (
      id TEXT PRIMARY KEY,
      visit_request_id TEXT NOT NULL REFERENCES visit_requests(id) ON DELETE CASCADE,
      actor_id TEXT REFERENCES users(id) ON DELETE SET NULL,
      event_type TEXT NOT NULL,
      metadata_json TEXT NOT NULL DEFAULT '{}',
      timestamp INTEGER NOT NULL
    );

    CREATE TABLE IF NOT EXISTS clinic_verification_events (
      id TEXT PRIMARY KEY,
      clinic_id TEXT NOT NULL REFERENCES clinics(id) ON DELETE CASCADE,
      doctor_id TEXT NOT NULL REFERENCES doctors(id) ON DELETE CASCADE,
      verification_type TEXT NOT NULL,
      verified_by TEXT REFERENCES users(id) ON DELETE SET NULL,
      result TEXT NOT NULL DEFAULT 'INFO'
        CHECK (result IN ('PASSED', 'FAILED', 'INFO')),
      notes TEXT NOT NULL DEFAULT '',
      timestamp INTEGER NOT NULL
    );

    CREATE TABLE IF NOT EXISTS reviews (
      id TEXT PRIMARY KEY,
      doctor_id TEXT NOT NULL REFERENCES doctors(id) ON DELETE CASCADE,
      author_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
      author_name TEXT NOT NULL,
      visit_request_id TEXT NOT NULL REFERENCES visit_requests(id) ON DELETE CASCADE,
      stars INTEGER NOT NULL CHECK (stars BETWEEN 1 AND 5),
      comment TEXT NOT NULL DEFAULT '',
      created_at INTEGER NOT NULL,
      UNIQUE (doctor_id, author_id)
    );

    CREATE INDEX IF NOT EXISTS idx_users_clinic ON users(clinic_id);
    CREATE INDEX IF NOT EXISTS idx_doctors_clinic ON doctors(clinic_id);
    CREATE INDEX IF NOT EXISTS idx_doctors_specialty ON doctors(specialty);
    CREATE INDEX IF NOT EXISTS idx_avail_clinic ON doctor_availability(clinic_id);
    CREATE INDEX IF NOT EXISTS idx_avail_expires ON doctor_availability(expires_at);
    CREATE INDEX IF NOT EXISTS idx_visits_patient ON visit_requests(patient_id, status);
    CREATE INDEX IF NOT EXISTS idx_visits_doctor ON visit_requests(doctor_id, status);
    CREATE INDEX IF NOT EXISTS idx_visits_clinic ON visit_requests(clinic_id, status);
    CREATE INDEX IF NOT EXISTS idx_visits_expires ON visit_requests(status, expires_at);
    CREATE INDEX IF NOT EXISTS idx_visit_events_req ON visit_events(visit_request_id, timestamp);
    CREATE INDEX IF NOT EXISTS idx_verif_events_clinic ON clinic_verification_events(clinic_id, timestamp);
    CREATE INDEX IF NOT EXISTS idx_verif_events_doc ON clinic_verification_events(doctor_id, timestamp);
  `);
}

function runInTransaction(db, fn) {
  db.exec('BEGIN IMMEDIATE');
  try {
    const result = fn();
    db.exec('COMMIT');
    return result;
  } catch (err) {
    try { db.exec('ROLLBACK'); } catch (_) { /* ignore */ }
    throw err;
  }
}

module.exports = { openDatabase, runInTransaction };
