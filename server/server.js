'use strict';

const os = require('node:os');
const path = require('node:path');
const fs = require('node:fs');
const crypto = require('node:crypto');
const { openDatabaseAdapter } = require('./src/db-adapter');
const { seedGlobalCatalog, seedDemoData } = require('./src/seed');
const { createApp } = require('./src/app');

const IS_PROD = process.env.NODE_ENV === 'production';
const PORT = Number(process.env.PORT) || 3000;
const HOST = process.env.HOST || '0.0.0.0';
const DB_PATH = process.env.DB_PATH || path.join(__dirname, 'data', 'doctortop.sqlite');
// Security: Demo seeding is DISABLED by default. Must explicitly set SEED_DEMO=true.
const ENABLE_DEMO_SEED = process.env.SEED_DEMO === 'true';

function resolveJwtSecret() {
  if (process.env.JWT_SECRET && process.env.JWT_SECRET.length >= 32) {
    return process.env.JWT_SECRET;
  }
  if (IS_PROD) {
    console.error('[FATAL] JWT_SECRET environment variable (min 32 chars) is required in production.');
    process.exit(1);
  }
  const secretFile = path.join(__dirname, 'data', '.jwt_secret');
  fs.mkdirSync(path.dirname(secretFile), { recursive: true });
  if (fs.existsSync(secretFile)) {
    return fs.readFileSync(secretFile, 'utf8').trim();
  }
  const generated = crypto.randomBytes(48).toString('hex');
  fs.writeFileSync(secretFile, generated, { mode: 0o600 });
  console.warn('[WARN] Dev mode: generated local secret in server/data/.jwt_secret. Set JWT_SECRET in production.');
  return generated;
}

async function boot() {
  const jwtSecret = resolveJwtSecret();

  if (IS_PROD && !process.env.DATABASE_URL) {
    console.warn('[WARN] Production running without DATABASE_URL (using local SQLite). Configure Neon/Supabase PostgreSQL DATABASE_URL for persistence across restarts.');
  }

  const db = await openDatabaseAdapter({
    databaseUrl: process.env.DATABASE_URL,
    sqlitePath: DB_PATH,
  });

  // Global geography + verified public emergency catalog ALWAYS initializes safely
  await seedGlobalCatalog(db);

  if (ENABLE_DEMO_SEED) {
    const seeded = await seedDemoData(db);
    if (seeded) console.log('[INFO] Seeded opt-in DEMO clinic dataset (data_source=DEMO).');
  } else {
    console.log('[INFO] Demo seeding disabled (set SEED_DEMO=true to seed demo clinics).');
  }

  const { server, close } = createApp(db, { jwtSecret });

  server.listen(PORT, HOST, () => {
    console.log(`\nDoctorTop Backend & Clinic Admin Command Center running on ${HOST}:${PORT}`);
    console.log(`Database dialect: ${db.dialect}${db.dialect === 'sqlite' ? ` (${DB_PATH})` : ' (managed PostgreSQL)'}`);
    console.log(`Health endpoint:  http://localhost:${PORT}/api/health`);
    console.log(`Admin portal:     http://localhost:${PORT}/admin`);
    if (!IS_PROD) {
      const nets = os.networkInterfaces();
      for (const iface of Object.values(nets)) {
        for (const n of iface || []) {
          if (n.family === 'IPv4' && !n.internal) {
            console.log(`LAN URL:          http://${n.address}:${PORT}`);
          }
        }
      }
    }
    console.log('');
  });

  const shutdown = async (sig) => {
    console.log(`[INFO] Received ${sig}, shutting down gracefully...`);
    await close();
    await db.close();
    process.exit(0);
  };

  process.on('SIGINT', () => shutdown('SIGINT'));
  process.on('SIGTERM', () => shutdown('SIGTERM'));
}

boot().catch((err) => {
  console.error('[FATAL] Failed to start DoctorTop server:', err);
  process.exit(1);
});
