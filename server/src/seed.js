'use strict';

const crypto = require('node:crypto');
const { hashPassword, hashToken } = require('./auth');
const { DEFAULT_CONFIG } = require('./trust');

/**
 * 1. Global Reference Catalog (ALWAYS initialized safely — no demo accounts, no fake clinics):
 *    Countries, major locations, and verified public emergency contacts with sources & dates.
 */
async function seedGlobalCatalog(db) {
  const countries = [
    ['UZ', { en: 'Uzbekistan', uz: "O'zbekiston", ru: 'Узбекистан' }, '+998', 'UZS', 'Asia/Tashkent', 'uz', 'Region', 1, 'central-asia'],
    ['KZ', { en: 'Kazakhstan', uz: "Qozog'iston", ru: 'Казахстан' }, '+7', 'KZT', 'Asia/Almaty', 'ru', 'Region', 1, 'central-asia'],
    ['TR', { en: 'Türkiye', uz: 'Turkiya', ru: 'Турция' }, '+90', 'TRY', 'Europe/Istanbul', 'en', 'Province', 1, 'eu-tr'],
    ['DE', { en: 'Germany', uz: 'Germaniya', ru: 'Германия' }, '+49', 'EUR', 'Europe/Berlin', 'en', 'State', 0, 'eu-central'],
    ['GB', { en: 'United Kingdom', uz: 'Buyuk Britaniya', ru: 'Великобритания' }, '+44', 'GBP', 'Europe/London', 'en', 'Region', 0, 'uk'],
    ['US', { en: 'United States', uz: 'AQSh', ru: 'США' }, '+1', 'USD', 'America/New_York', 'en', 'State', 0, 'us'],
    ['AE', { en: 'United Arab Emirates', uz: 'BAA', ru: 'ОАЭ' }, '+971', 'AED', 'Asia/Dubai', 'en', 'Emirate', 0, 'me-central'],
  ];

  const insertCountrySql =
    db.dialect === 'postgres'
      ? `INSERT INTO countries (code, name_i18n_json, calling_code, default_currency, default_timezone, default_language, admin_division_label, has_districts, data_residency_region, active)
         VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 1) ON CONFLICT (code) DO NOTHING`
      : `INSERT OR IGNORE INTO countries (code, name_i18n_json, calling_code, default_currency, default_timezone, default_language, admin_division_label, has_districts, data_residency_region, active)
         VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 1)`;

  for (const [code, names, cc, cur, tz, lang, divLabel, hasDist, residency] of countries) {
    await db.execute(insertCountrySql, [code, JSON.stringify(names), cc, cur, tz, lang, divLabel, hasDist, residency]);
  }

  const locations = [
    ['loc-uz-qarshi-central', 'UZ', 'Qashqadaryo', 'Qarshi', 'Central Qarshi', 38.8606, 65.7891, 'Asia/Tashkent', 1],
    ['loc-uz-qarshi-nasaf', 'UZ', 'Qashqadaryo', 'Qarshi', 'Nasaf District', 38.8556, 65.7975, 'Asia/Tashkent', 0],
    ['loc-uz-qarshi-temur', 'UZ', 'Qashqadaryo', 'Qarshi', 'Amir Temur District', 38.8721, 65.7802, 'Asia/Tashkent', 0],
    ['loc-uz-shahrisabz', 'UZ', 'Qashqadaryo', 'Shahrisabz', null, 39.0578, 66.8342, 'Asia/Tashkent', 0],
    ['loc-uz-tashkent', 'UZ', 'Tashkent', 'Tashkent', 'Chilonzor', 41.2995, 69.2401, 'Asia/Tashkent', 0],
    ['loc-kz-almaty', 'KZ', 'Almaty', 'Almaty', null, 43.2389, 76.8897, 'Asia/Almaty', 0],
    ['loc-tr-istanbul', 'TR', 'Istanbul', 'Istanbul', 'Kadikoy', 40.9909, 29.0293, 'Europe/Istanbul', 0],
    ['loc-de-berlin', 'DE', 'Berlin', 'Berlin', null, 52.5200, 13.4050, 'Europe/Berlin', 0],
    ['loc-gb-london', 'GB', 'Greater London', 'London', null, 51.5074, -0.1278, 'Europe/London', 0],
    ['loc-us-newyork', 'US', 'New York', 'New York', null, 40.7128, -74.0060, 'America/New_York', 0],
    ['loc-ae-dubai', 'AE', 'Dubai', 'Dubai', null, 25.2048, 55.2708, 'Asia/Dubai', 0],
  ];

  const insertLocSql =
    db.dialect === 'postgres'
      ? `INSERT INTO locations (id, country_code, region_name, city_name, district_name, latitude, longitude, timezone, is_default_demo)
         VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?) ON CONFLICT (id) DO NOTHING`
      : `INSERT OR IGNORE INTO locations (id, country_code, region_name, city_name, district_name, latitude, longitude, timezone, is_default_demo)
         VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)`;

  for (const row of locations) await db.execute(insertLocSql, row);

  const emergencies = [
    [
      'emg-uz-amb', 'UZ', null, 'AMBULANCE', '103',
      {
        en: 'For medical emergencies in Uzbekistan, call 103 (Ambulance) immediately. Do not wait for clinic confirmation.',
        uz: "O'zbekistonda shoshilinch tibbiy holatda darhol 103 (Tez yordam) ga qo'ng'iroq qiling. Klinika tasdig'ini kutmang.",
        ru: 'При неотложном медицинском состоянии в Узбекистане немедленно звоните 103 (Скорая помощь). Не ждите подтверждения клиники.',
      },
      'Ministry of Health of the Republic of Uzbekistan', '2026-01-01',
    ],
    [
      'emg-uz-gen', 'UZ', null, 'GENERAL_EMERGENCY', '112',
      {
        en: 'Unified emergency dispatch service in Uzbekistan (112).',
        uz: "O'zbekiston yagona favqulodda xizmat raqami (112).",
        ru: 'Единый номер экстренных служб в Узбекистане (112).',
      },
      'Ministry of Emergency Situations of Uzbekistan', '2026-01-01',
    ],
    [
      'emg-kz-amb', 'KZ', null, 'AMBULANCE', '103',
      {
        en: 'For medical emergencies in Kazakhstan, call 103 (Ambulance) or 112 immediately.',
        uz: "Qozog'istonda shoshilinch tibbiy holatda 103 yoki 112 raqamiga qo'ng'iroq qiling.",
        ru: 'При неотложном состоянии в Казахстане немедленно звоните 103 (Скорая помощь) или 112.',
      },
      'Ministry of Healthcare of the Republic of Kazakhstan', '2026-01-01',
    ],
    [
      'emg-tr-gen', 'TR', null, 'AMBULANCE', '112',
      {
        en: 'For medical emergencies in Türkiye, call 112 immediately. Do not wait for clinic confirmation.',
        uz: "Turkiyada shoshilinch tibbiy holatda darhol 112 raqamiga qo'ng'iroq qiling.",
        ru: 'При экстренной ситуации в Турции немедленно звоните 112.',
      },
      'Ministry of Interior / 112 Emergency Call Center (Türkiye)', '2026-01-01',
    ],
    [
      'emg-de-gen', 'DE', null, 'AMBULANCE', '112',
      {
        en: 'For life-threatening medical emergencies in Germany, call 112 immediately. Do not wait for clinic confirmation.',
        uz: "Germaniyada shoshilinch tibbiy holatda darhol 112 raqamiga qo'ng'iroq qiling.",
        ru: 'При угрожающих жизни состояниях в Германии немедленно звоните 112.',
      },
      'EU 112 / German Federal Office of Civil Protection (BBK)', '2026-01-01',
    ],
    [
      'emg-gb-amb', 'GB', null, 'AMBULANCE', '999',
      {
        en: 'For life-threatening emergencies in the UK, call 999 (or 112) immediately. Do not wait for clinic confirmation.',
        uz: "Buyuk Britaniyada shoshilinch holatda darhol 999 (yoki 112) ga qo'ng'iroq qiling.",
        ru: 'При экстренной ситуации в Великобритании немедленно звоните 999 (или 112).',
      },
      'NHS England / UK Government Emergency Services', '2026-01-01',
    ],
    [
      'emg-us-gen', 'US', null, 'AMBULANCE', '911',
      {
        en: 'For medical emergencies in the United States, call 911 immediately. Do not wait for clinic confirmation.',
        uz: "AQShda shoshilinch tibbiy holatda darhol 911 raqamiga qo'ng'iroq qiling.",
        ru: 'При неотложной ситуации в США немедленно звоните 911.',
      },
      'U.S. Federal Communications Commission (FCC 911)', '2026-01-01',
    ],
    [
      'emg-ae-amb', 'AE', null, 'AMBULANCE', '998',
      {
        en: 'For medical emergencies in the UAE, call 998 (Ambulance) immediately. Do not wait for clinic confirmation.',
        uz: "BAAda shoshilinch tibbiy holatda darhol 998 (Tez yordam) ga qo'ng'iroq qiling.",
        ru: 'При неотложной ситуации в ОАЭ немедленно звоните 998 (Скорая помощь).',
      },
      'UAE National Ambulance / Official Government Portal', '2026-01-01',
    ],
  ];

  const insertEmgSql =
    db.dialect === 'postgres'
      ? `INSERT INTO emergency_contacts (id, country_code, region_name, category, phone_number, instructions_i18n_json, source_name, verified_at, verification_status)
         VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'VERIFIED_PUBLIC_SOURCE') ON CONFLICT (id) DO NOTHING`
      : `INSERT OR IGNORE INTO emergency_contacts (id, country_code, region_name, category, phone_number, instructions_i18n_json, source_name, verified_at, verification_status)
         VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'VERIFIED_PUBLIC_SOURCE')`;

  for (const [id, cc, reg, cat, num, instr, src, verAt] of emergencies) {
    await db.execute(insertEmgSql, [id, cc, reg, cat, num, JSON.stringify(instr), src, verAt]);
  }
}

/**
 * 2. Opt-in DEMO Data Seeding (DISABLED by default; only runs when SEED_DEMO=true).
 *    SECURITY POLICY:
 *    - Never uses hardcoded default admin/super-admin passwords in public production environments.
 *    - Admin / Super Admin demo accounts are ONLY created if `adminPassword` (from DEMO_ADMIN_PASSWORD env var)
 *      is explicitly supplied.
 *    - Doctor demo accounts use `doctorPassword` (from DEMO_DOCTOR_PASSWORD env var) or a secure random unguessable
 *      password so demo clinic listings remain browseable by newly registered patients without exposing staff logins.
 *    - ZERO fabricated reviews and ZERO fabricated waiting times.
 */
async function seedDemoData(db, now = Date.now(), options = {}) {
  await seedGlobalCatalog(db);

  const existing = await db.queryOne('SELECT COUNT(*) AS c FROM clinics');
  if (existing && Number(existing.c) > 0) return false;

  const adminPassword = options.adminPassword || process.env.DEMO_ADMIN_PASSWORD || null;
  const doctorPassword = options.doctorPassword || process.env.DEMO_DOCTOR_PASSWORD || crypto.randomBytes(24).toString('hex');
  const patientPassword = options.patientPassword || process.env.DEMO_PATIENT_PASSWORD || null;

  const qrExp = now + DEFAULT_CONFIG.qrTtlMs;
  const clinics = [
    {
      id: 'clinic-qarshi-central-demo',
      name: 'Qarshi Central Medical Center (Demo)',
      city: 'Qarshi', district: 'Central Qarshi', locationId: 'loc-uz-qarshi-central',
      address: '24 Mustaqillik Ave, Qarshi (Demo Location)',
      lat: 38.8606, lng: 65.7891, phone: '+998752200001', status: 'OPEN',
      hours: { mon_fri: '08:00-18:00', sat: '09:00-14:00', sun: 'Closed' },
      accessibility: ['wheelchair_ramp', 'ground_floor', 'elevator'],
      qrCode: String(crypto.randomInt(100000, 1000000)),
    },
    {
      id: 'clinic-nasaf-family-demo',
      name: 'Nasaf Family Polyclinic (Demo)',
      city: 'Qarshi', district: 'Nasaf District', locationId: 'loc-uz-qarshi-nasaf',
      address: '8 Nasaf St, Qarshi (Demo Location)',
      lat: 38.8556, lng: 65.7975, phone: '+998752200002', status: 'OPEN',
      hours: { mon_fri: '08:00-17:00', sat: '09:00-13:00', sun: 'Closed' },
      accessibility: ['wheelchair_ramp', 'parking'],
      qrCode: String(crypto.randomInt(100000, 1000000)),
    },
    {
      id: 'clinic-shahrisabz-road-demo',
      name: 'Qashqadaryo Specialized Clinic (Demo)',
      city: 'Qarshi', district: 'Amir Temur District', locationId: 'loc-uz-qarshi-temur',
      address: '100 Amir Temur Ave, Qarshi (Demo Location)',
      lat: 38.8721, lng: 65.7802, phone: '+998752200003', status: 'CLOSED',
      hours: { mon_fri: '08:30-16:30', sat: 'Closed', sun: 'Closed' },
      accessibility: ['ground_floor'],
      qrCode: String(crypto.randomInt(100000, 1000000)),
    },
  ];

  for (const c of clinics) {
    await db.execute(
      `INSERT INTO clinics (
        id, name, country_code, region_name, city, district, location_id, address,
        latitude, longitude, timezone, currency_code, contact_phone,
        verified_status, clinic_status, opening_hours_json, accessibility_json,
        queue_wait_minutes, queue_updated_at, active_qr_code, active_qr_token_hash,
        qr_expires_at, data_source, created_at, updated_at
      ) VALUES (?, ?, 'UZ', 'Qashqadaryo', ?, ?, ?, ?, ?, ?, 'Asia/Tashkent', 'UZS', ?, 'DEMO', ?, ?, ?, NULL, NULL, ?, ?, ?, 'DEMO', ?, ?)`,
      [
        c.id, c.name, c.city, c.district, c.locationId, c.address, c.lat, c.lng, c.phone,
        c.status, JSON.stringify(c.hours), JSON.stringify(c.accessibility),
        c.qrCode, hashToken(`${c.id}:${c.qrCode}`), qrExp, now, now,
      ]
    );
  }

  const insertMembershipSql =
    db.dialect === 'postgres'
      ? `INSERT INTO clinic_admin_memberships (user_id, clinic_id, granted_by, created_at) VALUES (?, ?, NULL, ?) ON CONFLICT DO NOTHING`
      : `INSERT OR IGNORE INTO clinic_admin_memberships (user_id, clinic_id, granted_by, created_at) VALUES (?, ?, NULL, ?)`;

  const addUser = async (id, role, fullName, username, email, password, phone, clinicId = null, lang = 'en') => {
    const { hash, salt } = hashPassword(password);
    await db.execute(
      `INSERT INTO users (
        id, role, full_name, username, email, phone, phone_e164, phone_country_code, phone_verified,
        country_code, password_hash, password_salt, preferred_language, clinic_id, account_status,
        data_source, created_at, updated_at
      ) VALUES (?, ?, ?, ?, ?, ?, ?, 'UZ', 0, 'UZ', ?, ?, ?, ?, 'ACTIVE', 'DEMO', ?, ?)`,
      [id, role, fullName, username, email, phone, phone, hash, salt, lang, clinicId, now, now]
    );
    if (role === 'CLINIC_ADMIN' && clinicId) {
      await db.execute(insertMembershipSql, [id, clinicId, now]);
    }
  };

  if (patientPassword) {
    await addUser('user-patient-demo', 'PATIENT', 'Demo Patient (Qarshi)', 'patient_demo', 'patient.demo@doctortop.example', patientPassword, '+998900000001', null, 'en');
  }

  // Only provision demo admin accounts when an explicit secret password is supplied via env/options
  let adminAId = null;
  let adminBId = null;
  if (adminPassword) {
    adminAId = 'user-admin-a-demo';
    adminBId = 'user-admin-b-demo';
    await addUser(adminAId, 'CLINIC_ADMIN', 'Clinic A Coordinator (Demo)', 'admin_clinic_a', 'admin.a@doctortop.example', adminPassword, '+998900000010', 'clinic-qarshi-central-demo', 'en');
    await addUser(adminBId, 'CLINIC_ADMIN', 'Clinic B Coordinator (Demo)', 'admin_clinic_b', 'admin.b@doctortop.example', adminPassword, '+998900000011', 'clinic-nasaf-family-demo', 'en');
    await addUser('user-super-admin-demo', 'SUPER_ADMIN', 'Global Operations Admin (Demo)', 'admin_super', 'admin.global@doctortop.example', adminPassword, '+998900000099', null, 'en');
  }

  const docs = [
    {
      id: 'doc-cardio-demo', username: 'doctor_demo', email: 'cardio.demo@doctortop.example',
      fullName: 'Dr. Bekzod Aliyev (Demo)', clinicId: 'clinic-qarshi-central-demo', specialty: 'cardiologist',
      qual: {
        uz: "Kardiolog — namuna profil (haqiqiy klinika ma'lumoti emas)",
        ru: 'Кардиолог — демонстрационный профиль (не реальные данные клиники)',
        en: 'Cardiologist — simulated demo profile (not real clinical data)',
      },
      langs: ['uz', 'ru', 'en'], services: ['blood_pressure_check', 'ecg_consultation'],
      schedule: { mon_fri: '08:30-16:30', sat: '09:00-13:00' },
      shift: 'ON_SHIFT', onSite: 'ON_SITE_VERIFIED', walkIn: 'ACCEPTING_WALK_INS', cap: 6,
      updatedAgoMs: 6 * 60 * 1000, method: 'QR_CHECKIN', verifiedBy: adminAId,
    },
    {
      id: 'doc-peds-demo', username: 'doctor_peds', email: 'peds.demo@doctortop.example',
      fullName: 'Dr. Dilnoza Karimova (Demo)', clinicId: 'clinic-qarshi-central-demo', specialty: 'pediatrician',
      qual: { uz: 'Pediatr — namuna profil', ru: 'Педиатр — демонстрационный профиль', en: 'Pediatrician — simulated demo profile' },
      langs: ['uz', 'ru'], services: ['child_checkup', 'vaccination_consult'],
      schedule: { mon_fri: '09:00-17:00' },
      shift: 'ON_SHIFT', onSite: 'ON_SITE_VERIFIED', walkIn: 'ACCEPTING_WALK_INS', cap: 4,
      updatedAgoMs: 14 * 60 * 1000, method: 'ADMIN_CONFIRM', verifiedBy: adminAId,
    },
    {
      id: 'doc-therapist-demo', username: 'doctor_therapist', email: 'therapist.demo@doctortop.example',
      fullName: 'Dr. Nilufar Yusupova (Demo)', clinicId: 'clinic-nasaf-family-demo', specialty: 'therapist',
      qual: { uz: 'Umumiy amaliyot shifokori — namuna profil', ru: 'Терапевт — демонстрационный профиль', en: 'General Practitioner — simulated demo profile' },
      langs: ['uz', 'ru'], services: ['general_checkup', 'preventive_consult'],
      schedule: { mon_fri: '08:00-16:00' },
      shift: 'ON_SHIFT', onSite: 'ON_SITE_VERIFIED', walkIn: 'ACCEPTING_WALK_INS', cap: 5,
      updatedAgoMs: 11 * 60 * 1000, method: 'QR_AND_GEOFENCE', verifiedBy: adminBId,
    },
    {
      id: 'doc-neuro-demo', username: 'doctor_neuro', email: 'neuro.demo@doctortop.example',
      fullName: 'Dr. Otabek Rashidov (Demo)', clinicId: 'clinic-nasaf-family-demo', specialty: 'neurologist',
      qual: { uz: 'Nevrolog — namuna profil', ru: 'Невролог — демонстрационный профиль', en: 'Neurologist — simulated demo profile' },
      langs: ['uz', 'ru', 'en'], services: ['neurology_consult'],
      schedule: { mon_fri: '09:00-17:00' },
      shift: 'ON_SHIFT', onSite: 'ON_SITE_VERIFIED', walkIn: 'ON_BREAK', cap: 2,
      updatedAgoMs: 55 * 60 * 1000, method: 'ADMIN_CONFIRM', verifiedBy: adminBId,
    },
    {
      id: 'doc-dentist-demo', username: 'doctor_dentist', email: 'dentist.demo@doctortop.example',
      fullName: 'Dr. Rustam Tursunov (Demo)', clinicId: 'clinic-shahrisabz-road-demo', specialty: 'dentist',
      qual: { uz: 'Stomatolog — namuna profil', ru: 'Стоматолог — демонстрационный профиль', en: 'Dentist — simulated demo profile' },
      langs: ['uz', 'ru'], services: ['dental_exam'],
      schedule: { mon_fri: '08:30-16:30' },
      shift: 'OFF_DUTY', onSite: 'UNCONFIRMED', walkIn: 'NOT_ACCEPTING', cap: 0,
      updatedAgoMs: 0, method: 'NONE', verifiedBy: null,
    },
  ];

  for (const d of docs) {
    await addUser(d.id, 'DOCTOR', d.fullName, d.username, d.email, doctorPassword, '+998900000100', d.clinicId, 'uz');
    await db.execute(
      `INSERT INTO doctors (
        id, clinic_id, full_name, specialty, qualification_status,
        qualifications_uz, qualifications_ru, qualifications_en, qualifications_i18n_json,
        experience_years, languages_json, services_json, profile_image,
        consultation_fee_uzs, consultation_fee_minor, currency_code, fee_verified,
        working_schedule_json, account_status, data_source, updated_at
      ) VALUES (?, ?, ?, ?, 'DEMO', ?, ?, ?, ?, NULL, ?, ?, NULL, NULL, NULL, 'UZS', 0, ?, 'ACTIVE', 'DEMO', ?)`,
      [
        d.id, d.clinicId, d.fullName, d.specialty,
        d.qual.uz, d.qual.ru, d.qual.en, JSON.stringify(d.qual),
        JSON.stringify(d.langs), JSON.stringify(d.services), JSON.stringify(d.schedule), now,
      ]
    );
    await db.execute(
      `INSERT INTO doctor_credentials (
        id, doctor_id, issuing_country_code, licensing_authority, credential_reference,
        verification_method, verification_status, verified_at, expires_at, verified_by,
        evidence_reference, notes, created_at, updated_at
      ) VALUES (?, ?, 'UZ', 'Demo Simulation Registry (Not Official)', ?, 'DEMO_SIMULATION', 'DEMO', ?, NULL, ?, 'demo-internal-ref', 'Simulated demo credential', ?, ?)`,
      [crypto.randomUUID(), d.id, `DEMO-${d.id.toUpperCase()}`, now, d.verifiedBy, now, now]
    );

    const lastUpdated = d.shift === 'ON_SHIFT' ? now - d.updatedAgoMs : now - 3 * 3600 * 1000;
    const expiry = d.shift === 'ON_SHIFT' ? lastUpdated + DEFAULT_CONFIG.verificationTtlMs : 0;
    await db.execute(
      `INSERT INTO doctor_availability (
        id, doctor_id, clinic_id, shift_status, on_site_status, walk_in_status,
        walk_in_capacity_remaining, last_updated_at, verification_method,
        verified_by, verification_expiry, expires_at
      ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`,
      [`avail-${d.id}`, d.id, d.clinicId, d.shift, d.onSite, d.walkIn, d.cap, lastUpdated, d.method, d.verifiedBy, expiry, expiry]
    );
    if (d.shift === 'ON_SHIFT') {
      await db.execute(
        `INSERT INTO clinic_verification_events (
          id, clinic_id, doctor_id, verification_type, verified_by, result, notes, timestamp
        ) VALUES (?, ?, ?, ?, ?, 'PASSED', 'Demo seed verification', ?)`,
        [crypto.randomUUID(), d.clinicId, d.id, d.method, d.verifiedBy, lastUpdated]
      );
    }
  }

  return true;
}

module.exports = { seedGlobalCatalog, seedDemoData };
