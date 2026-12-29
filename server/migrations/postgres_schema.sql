-- DoctorTop Production PostgreSQL (+ optional PostGIS) Reference Schema
-- Designed for safe progressive migration from SQLite without changing API contracts.
-- Requires PostgreSQL 15+ (optional: CREATE EXTENSION IF NOT EXISTS postgis;)

CREATE TABLE IF NOT EXISTS countries (
  code CHAR(2) PRIMARY KEY,
  name_i18n JSONB NOT NULL,
  calling_code VARCHAR(8) NOT NULL,
  default_currency CHAR(3) NOT NULL,
  default_timezone VARCHAR(64) NOT NULL,
  default_language VARCHAR(16) NOT NULL DEFAULT 'en',
  admin_division_label VARCHAR(40),
  has_districts BOOLEAN NOT NULL DEFAULT TRUE,
  data_residency_region VARCHAR(40) NOT NULL DEFAULT 'global',
  active BOOLEAN NOT NULL DEFAULT TRUE
);

CREATE TABLE IF NOT EXISTS locations (
  id VARCHAR(80) PRIMARY KEY,
  country_code CHAR(2) NOT NULL REFERENCES countries(code) ON DELETE CASCADE,
  region_name VARCHAR(120),
  city_name VARCHAR(120) NOT NULL,
  district_name VARCHAR(120),
  latitude DOUBLE PRECISION NOT NULL,
  longitude DOUBLE PRECISION NOT NULL,
  timezone VARCHAR(64) NOT NULL,
  is_default_demo BOOLEAN NOT NULL DEFAULT FALSE
);

CREATE TABLE IF NOT EXISTS emergency_contacts (
  id VARCHAR(80) PRIMARY KEY,
  country_code CHAR(2) NOT NULL REFERENCES countries(code) ON DELETE CASCADE,
  region_name VARCHAR(120),
  category VARCHAR(32) NOT NULL CHECK (category IN ('AMBULANCE', 'GENERAL_EMERGENCY', 'POISON_CONTROL')),
  phone_number VARCHAR(32) NOT NULL,
  instructions_i18n JSONB NOT NULL,
  source_name TEXT NOT NULL,
  verified_at DATE NOT NULL,
  verification_status VARCHAR(32) NOT NULL CHECK (verification_status IN ('VERIFIED_PUBLIC_SOURCE', 'UNVERIFIED'))
);

CREATE TABLE IF NOT EXISTS clinics (
  id UUID PRIMARY KEY,
  name TEXT NOT NULL,
  country_code CHAR(2) NOT NULL REFERENCES countries(code),
  region_name VARCHAR(120),
  city VARCHAR(120) NOT NULL,
  district VARCHAR(120),
  location_id VARCHAR(80) REFERENCES locations(id) ON DELETE SET NULL,
  address TEXT NOT NULL,
  latitude DOUBLE PRECISION NOT NULL,
  longitude DOUBLE PRECISION NOT NULL,
  timezone VARCHAR(64) NOT NULL,
  currency_code CHAR(3) NOT NULL,
  contact_phone VARCHAR(32) NOT NULL DEFAULT '',
  verified_status VARCHAR(20) NOT NULL CHECK (verified_status IN ('VERIFIED', 'UNVERIFIED', 'DEMO')),
  clinic_status VARCHAR(24) NOT NULL CHECK (clinic_status IN ('OPEN', 'CLOSED', 'TEMPORARILY_CLOSED', 'UNCONFIRMED')),
  opening_hours JSONB NOT NULL DEFAULT '{}'::jsonb,
  accessibility JSONB NOT NULL DEFAULT '[]'::jsonb,
  queue_wait_minutes INTEGER,
  queue_updated_at TIMESTAMPTZ,
  active_qr_code VARCHAR(16),
  active_qr_token_hash CHAR(64),
  qr_expires_at TIMESTAMPTZ,
  data_source VARCHAR(20) NOT NULL CHECK (data_source IN ('REAL', 'USER_PROVIDED', 'UNVERIFIED', 'DEMO')),
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS users (
  id UUID PRIMARY KEY,
  role VARCHAR(20) NOT NULL CHECK (role IN ('PATIENT', 'DOCTOR', 'CLINIC_ADMIN', 'SUPER_ADMIN')),
  full_name TEXT NOT NULL,
  username VARCHAR(64) NOT NULL,
  email VARCHAR(254),
  phone VARCHAR(32) NOT NULL DEFAULT '',
  phone_e164 VARCHAR(20),
  phone_country_code CHAR(2),
  phone_verified BOOLEAN NOT NULL DEFAULT FALSE,
  country_code CHAR(2) REFERENCES countries(code),
  password_hash TEXT NOT NULL,
  password_salt TEXT NOT NULL,
  preferred_language VARCHAR(16) NOT NULL DEFAULT 'en',
  clinic_id UUID REFERENCES clinics(id) ON DELETE SET NULL,
  account_status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE' CHECK (account_status IN ('ACTIVE', 'SUSPENDED')),
  data_source VARCHAR(20) NOT NULL CHECK (data_source IN ('REAL', 'USER_PROVIDED', 'UNVERIFIED', 'DEMO')),
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE UNIQUE INDEX IF NOT EXISTS idx_pg_users_username_lower ON users (LOWER(username));
CREATE UNIQUE INDEX IF NOT EXISTS idx_pg_users_email_lower ON users (LOWER(email)) WHERE email IS NOT NULL;

CREATE TABLE IF NOT EXISTS clinic_admin_memberships (
  user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  clinic_id UUID NOT NULL REFERENCES clinics(id) ON DELETE CASCADE,
  granted_by UUID REFERENCES users(id) ON DELETE SET NULL,
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  PRIMARY KEY (user_id, clinic_id)
);

CREATE TABLE IF NOT EXISTS doctors (
  id UUID PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
  clinic_id UUID NOT NULL REFERENCES clinics(id) ON DELETE CASCADE,
  full_name TEXT NOT NULL,
  specialty VARCHAR(40) NOT NULL,
  qualification_status VARCHAR(20) NOT NULL CHECK (qualification_status IN ('VERIFIED', 'UNVERIFIED', 'DEMO')),
  qualifications_i18n JSONB NOT NULL DEFAULT '{}'::jsonb,
  experience_years INTEGER,
  languages JSONB NOT NULL DEFAULT '["en"]'::jsonb,
  services JSONB NOT NULL DEFAULT '[]'::jsonb,
  profile_image TEXT,
  consultation_fee_minor BIGINT,
  currency_code CHAR(3) NOT NULL,
  fee_verified BOOLEAN NOT NULL DEFAULT FALSE,
  working_schedule JSONB NOT NULL DEFAULT '{}'::jsonb,
  account_status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE' CHECK (account_status IN ('ACTIVE', 'SUSPENDED')),
  data_source VARCHAR(20) NOT NULL CHECK (data_source IN ('REAL', 'USER_PROVIDED', 'UNVERIFIED', 'DEMO')),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS doctor_credentials (
  id UUID PRIMARY KEY,
  doctor_id UUID NOT NULL REFERENCES doctors(id) ON DELETE CASCADE,
  issuing_country_code CHAR(2) NOT NULL REFERENCES countries(code),
  licensing_authority TEXT NOT NULL,
  credential_reference TEXT NOT NULL,
  verification_method VARCHAR(32) NOT NULL,
  verification_status VARCHAR(20) NOT NULL CHECK (verification_status IN ('PENDING', 'VERIFIED', 'EXPIRED', 'REVOKED', 'DEMO')),
  verified_at TIMESTAMPTZ,
  expires_at TIMESTAMPTZ,
  verified_by UUID REFERENCES users(id) ON DELETE SET NULL,
  evidence_reference TEXT NOT NULL DEFAULT '',
  notes TEXT NOT NULL DEFAULT '',
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS doctor_availability (
  id UUID PRIMARY KEY,
  doctor_id UUID NOT NULL UNIQUE REFERENCES doctors(id) ON DELETE CASCADE,
  clinic_id UUID NOT NULL REFERENCES clinics(id) ON DELETE CASCADE,
  shift_status VARCHAR(20) NOT NULL,
  on_site_status VARCHAR(24) NOT NULL,
  walk_in_status VARCHAR(24) NOT NULL,
  walk_in_capacity_remaining INTEGER,
  last_updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  verification_method VARCHAR(24) NOT NULL,
  verified_by UUID REFERENCES users(id) ON DELETE SET NULL,
  verification_expiry TIMESTAMPTZ,
  expires_at TIMESTAMPTZ
);

CREATE TABLE IF NOT EXISTS visit_requests (
  id UUID PRIMARY KEY,
  confirmation_ref VARCHAR(16) NOT NULL UNIQUE,
  patient_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  doctor_id UUID NOT NULL REFERENCES doctors(id) ON DELETE CASCADE,
  clinic_id UUID NOT NULL REFERENCES clinics(id) ON DELETE CASCADE,
  requested_arrival_start TIMESTAMPTZ NOT NULL,
  requested_arrival_end TIMESTAMPTZ NOT NULL,
  status VARCHAR(24) NOT NULL,
  response_message TEXT NOT NULL DEFAULT '',
  accepted_arrival_start TIMESTAMPTZ,
  accepted_arrival_end TIMESTAMPTZ,
  responded_by UUID REFERENCES users(id) ON DELETE SET NULL,
  responded_at TIMESTAMPTZ,
  expires_at TIMESTAMPTZ NOT NULL,
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS visit_events (
  id UUID PRIMARY KEY,
  visit_request_id UUID NOT NULL REFERENCES visit_requests(id) ON DELETE CASCADE,
  actor_id UUID REFERENCES users(id) ON DELETE SET NULL,
  event_type VARCHAR(32) NOT NULL,
  metadata JSONB NOT NULL DEFAULT '{}'::jsonb,
  timestamp TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS clinic_verification_events (
  id UUID PRIMARY KEY,
  clinic_id UUID NOT NULL REFERENCES clinics(id) ON DELETE CASCADE,
  doctor_id UUID NOT NULL REFERENCES doctors(id) ON DELETE CASCADE,
  verification_type VARCHAR(32) NOT NULL,
  verified_by UUID REFERENCES users(id) ON DELETE SET NULL,
  result VARCHAR(16) NOT NULL,
  notes TEXT NOT NULL DEFAULT '',
  timestamp TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS reviews (
  id UUID PRIMARY KEY,
  doctor_id UUID NOT NULL REFERENCES doctors(id) ON DELETE CASCADE,
  author_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  author_name TEXT NOT NULL,
  visit_request_id UUID NOT NULL REFERENCES visit_requests(id) ON DELETE CASCADE,
  stars SMALLINT NOT NULL CHECK (stars BETWEEN 1 AND 5),
  comment TEXT NOT NULL DEFAULT '',
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  UNIQUE (doctor_id, author_id)
);

CREATE INDEX IF NOT EXISTS idx_pg_clinics_country_city ON clinics (country_code, city);
CREATE INDEX IF NOT EXISTS idx_pg_visits_clinic_status ON visit_requests (clinic_id, status, expires_at);
CREATE INDEX IF NOT EXISTS idx_pg_visits_patient ON visit_requests (patient_id, status);
CREATE INDEX IF NOT EXISTS idx_pg_avail_clinic ON doctor_availability (clinic_id, expires_at);
