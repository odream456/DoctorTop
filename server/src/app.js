'use strict';

const http = require('node:http');
const fs = require('node:fs');
const path = require('node:path');
const crypto = require('node:crypto');
const { URL } = require('node:url');
const { createJwt, verifyJwt, createRateLimiter } = require('./auth');
const { createService, ApiError } = require('./service');
const { EventHub } = require('./events');

const MAX_BODY_BYTES = 512 * 1024;
const PUBLIC_DIR = path.join(__dirname, '..', 'public');

const MIME_TYPES = {
  '.html': 'text/html; charset=utf-8',
  '.css': 'text/css; charset=utf-8',
  '.js': 'application/javascript; charset=utf-8',
  '.json': 'application/json; charset=utf-8',
  '.svg': 'image/svg+xml',
  '.png': 'image/png',
  '.ico': 'image/x-icon',
};

function createApp(db, options = {}) {
  const jwtSecret = options.jwtSecret || process.env.JWT_SECRET || crypto.randomBytes(32).toString('hex');
  const jwtTtlSec = options.jwtTtlSec || Number(process.env.JWT_TTL_SECONDS) || 24 * 60 * 60;
  const allowedOrigin = options.allowedOrigin || process.env.ALLOWED_ORIGIN || '*';
  const eventHub = new EventHub();
  const service = createService(db, eventHub, options);
  const authRateLimit = createRateLimiter({
    windowMs: 60_000,
    maxAttempts: options.authRateLimitMax || 60,
  });

  const sweepTimer = setInterval(() => {
    service.sweepExpirations().catch(() => {});
  }, options.sweepIntervalMs || 15_000);
  if (sweepTimer.unref) sweepTimer.unref();

  function setSecurityHeaders(res) {
    res.setHeader('X-Content-Type-Options', 'nosniff');
    res.setHeader('X-Frame-Options', 'DENY');
    res.setHeader('Referrer-Policy', 'strict-origin-when-cross-origin');
    res.setHeader('Strict-Transport-Security', 'max-age=31536000; includeSubDomains');
    res.setHeader('Access-Control-Allow-Origin', allowedOrigin);
    res.setHeader('Access-Control-Allow-Methods', 'GET, POST, PATCH, PUT, DELETE, OPTIONS');
    res.setHeader('Access-Control-Allow-Headers', 'Content-Type, Authorization');
  }

  function sendJson(res, status, data) {
    const body = JSON.stringify(data);
    res.writeHead(status, {
      'Content-Type': 'application/json; charset=utf-8',
      'Cache-Control': 'no-store',
    });
    res.end(body);
  }

  function readJsonBody(req) {
    return new Promise((resolve, reject) => {
      let raw = '';
      let bytes = 0;
      req.on('data', (chunk) => {
        bytes += chunk.length;
        if (bytes > MAX_BODY_BYTES) {
          req.destroy();
          reject(new ApiError(413, 'PAYLOAD_TOO_LARGE', 'Request body exceeds 512KB limit.'));
          return;
        }
        raw += chunk.toString('utf8');
      });
      req.on('end', () => {
        if (!raw.trim()) return resolve({});
        try { resolve(JSON.parse(raw)); } catch (_) {
          reject(new ApiError(400, 'INVALID_JSON', 'Request body must be valid JSON.'));
        }
      });
      req.on('error', reject);
    });
  }

  function extractToken(req, urlObj) {
    const auth = req.headers.authorization || '';
    if (auth.startsWith('Bearer ')) return auth.slice(7).trim();
    if (urlObj.searchParams.has('token')) return urlObj.searchParams.get('token').trim();
    return null;
  }

  async function authenticate(req, urlObj, required = true) {
    const token = extractToken(req, urlObj);
    if (!token) {
      if (required) throw new ApiError(401, 'UNAUTHORIZED', 'Authentication token required.');
      return null;
    }
    const payload = verifyJwt(token, jwtSecret);
    if (!payload || !payload.sub) {
      throw new ApiError(401, 'INVALID_TOKEN', 'Session expired or invalid token. Please log in again.');
    }
    const user = await service.getUserById(payload.sub);
    if (!user || user.accountStatus !== 'ACTIVE') {
      throw new ApiError(401, 'ACCOUNT_INACTIVE', 'Account not found or suspended.');
    }
    return user;
  }

  function serveStatic(req, res, pathname) {
    let rel = pathname === '/' || pathname === '/admin' ? '/index.html' : pathname;
    if (rel.startsWith('/admin/')) rel = rel.slice('/admin'.length);
    const safePath = path.normalize(path.join(PUBLIC_DIR, rel));
    if (!safePath.startsWith(PUBLIC_DIR)) {
      res.writeHead(403);
      res.end('Forbidden');
      return true;
    }
    if (!fs.existsSync(safePath) || fs.statSync(safePath).isDirectory()) return false;
    const ext = path.extname(safePath).toLowerCase();
    res.writeHead(200, {
      'Content-Type': MIME_TYPES[ext] || 'application/octet-stream',
      'Cache-Control': ext === '.html' ? 'no-cache' : 'public, max-age=300',
    });
    fs.createReadStream(safePath).pipe(res);
    return true;
  }

  async function handleRequest(req, res) {
    setSecurityHeaders(res);
    if (req.method === 'OPTIONS') {
      res.writeHead(204);
      res.end();
      return;
    }

    const urlObj = new URL(req.url, `http://${req.headers.host || 'localhost'}`);
    const pathname = urlObj.pathname.replace(/\/+$/, '') || '/';
    const method = req.method.toUpperCase();
    const clientIp = (req.headers['x-forwarded-for'] || '').split(',')[0].trim() || req.socket?.remoteAddress || 'unknown';

    try {
      // Health & Meta
      if (method === 'GET' && (pathname === '/ping' || pathname === '/api/health')) {
        const dbOk = await db.healthCheck();
        return sendJson(res, dbOk ? 200 : 503, {
          status: dbOk ? 'ok' : 'degraded',
          product: 'DoctorTop',
          version: '3.1.0-public',
          database: db.dialect,
          demoMode: await service.isDemoEnvironment(),
          timestamp: Date.now(),
        });
      }

      // Public Global Geography Catalog & Country-Configurable Emergency Info
      if (method === 'GET' && pathname === '/api/geo/catalog') {
        return sendJson(res, 200, await service.getGeoCatalog());
      }

      if (method === 'GET' && pathname === '/api/emergency') {
        return sendJson(
          res,
          200,
          await service.getEmergencyInfo(urlObj.searchParams.get('countryCode'), urlObj.searchParams.get('region'))
        );
      }

      // SSE Real-time Event Stream
      if (method === 'GET' && pathname === '/api/events') {
        const user = await authenticate(req, urlObj, true);
        res.writeHead(200, {
          'Content-Type': 'text/event-stream',
          'Cache-Control': 'no-cache, no-transform',
          Connection: 'keep-alive',
          'X-Accel-Buffering': 'no',
        });
        eventHub.add(res, user);
        return;
      }

      // Auth endpoints
      if (method === 'POST' && pathname === '/api/auth/register') {
        if (!authRateLimit(`reg:${clientIp}`)) {
          throw new ApiError(429, 'RATE_LIMITED', 'Too many registration attempts. Please try again later.');
        }
        const body = await readJsonBody(req);
        const user = await service.registerPatient(body);
        const token = createJwt({ sub: user.id, role: user.role, clinicId: user.clinicId }, jwtSecret, jwtTtlSec);
        return sendJson(res, 201, { token, user, demoMode: await service.isDemoEnvironment() });
      }

      if (method === 'POST' && pathname === '/api/auth/login') {
        if (!authRateLimit(`login:${clientIp}`)) {
          throw new ApiError(429, 'RATE_LIMITED', 'Too many login attempts. Please wait a minute.');
        }
        const body = await readJsonBody(req);
        const user = await service.login(body);
        const token = createJwt({ sub: user.id, role: user.role, clinicId: user.clinicId }, jwtSecret, jwtTtlSec);
        return sendJson(res, 200, { token, user, demoMode: await service.isDemoEnvironment() });
      }

      if (method === 'GET' && pathname === '/api/auth/me') {
        const user = await authenticate(req, urlObj, true);
        return sendJson(res, 200, { user, demoMode: await service.isDemoEnvironment() });
      }

      if (method === 'PATCH' && pathname === '/api/auth/me') {
        const user = await authenticate(req, urlObj, true);
        const body = await readJsonBody(req);
        const updated = await service.updateOwnProfile(user, body);
        return sendJson(res, 200, { user: updated });
      }

      // Discovery
      if (method === 'GET' && pathname === '/api/clinics') {
        const actor = await authenticate(req, urlObj, false);
        const clinics = await service.listClinics(Object.fromEntries(urlObj.searchParams), actor);
        return sendJson(res, 200, { demoMode: await service.isDemoEnvironment(), clinics });
      }

      if (method === 'GET' && pathname === '/api/doctors') {
        const doctors = await service.listDoctors(Object.fromEntries(urlObj.searchParams));
        return sendJson(res, 200, { demoMode: await service.isDemoEnvironment(), doctors });
      }

      const doctorMatch = pathname.match(/^\/api\/doctors\/([^/]+)$/);
      if (method === 'GET' && doctorMatch) {
        const doctor = await service.getDoctorDetail(
          decodeURIComponent(doctorMatch[1]),
          urlObj.searchParams.get('lat'),
          urlObj.searchParams.get('lng')
        );
        return sendJson(res, 200, { demoMode: await service.isDemoEnvironment(), doctor });
      }

      const reviewMatch = pathname.match(/^\/api\/doctors\/([^/]+)\/reviews$/);
      if (method === 'POST' && reviewMatch) {
        const user = await authenticate(req, urlObj, true);
        const body = await readJsonBody(req);
        const doctor = await service.addVerifiedReview(user, decodeURIComponent(reviewMatch[1]), body);
        return sendJson(res, 201, { doctor });
      }

      // Doctor Workflow
      if (method === 'GET' && pathname === '/api/doctor/dashboard') {
        const user = await authenticate(req, urlObj, true);
        return sendJson(res, 200, { demoMode: await service.isDemoEnvironment(), ...(await service.getDoctorDashboard(user)) });
      }

      if (method === 'POST' && pathname === '/api/doctor/availability') {
        const user = await authenticate(req, urlObj, true);
        const body = await readJsonBody(req);
        const doctor = await service.updateDoctorAvailability(user, body);
        return sendJson(res, 200, { doctor });
      }

      // Go-Ready Confirmation
      if (method === 'GET' && pathname === '/api/visit-requests') {
        const user = await authenticate(req, urlObj, true);
        const requests = await service.listVisitRequests(user, Object.fromEntries(urlObj.searchParams));
        return sendJson(res, 200, { visitRequests: requests });
      }

      if (method === 'POST' && pathname === '/api/visit-requests') {
        const user = await authenticate(req, urlObj, true);
        const body = await readJsonBody(req);
        const visitRequest = await service.createVisitRequest(user, body);
        return sendJson(res, 201, { visitRequest });
      }

      const refLookupMatch = pathname.match(/^\/api\/visit-requests\/ref\/([^/]+)$/);
      if (method === 'GET' && refLookupMatch) {
        const user = await authenticate(req, urlObj, true);
        const visitRequest = await service.lookupVisitByRef(user, decodeURIComponent(refLookupMatch[1]));
        return sendJson(res, 200, { visitRequest });
      }

      const visitDetailMatch = pathname.match(/^\/api\/visit-requests\/([^/]+)$/);
      if (method === 'GET' && visitDetailMatch) {
        const user = await authenticate(req, urlObj, true);
        const visitRequest = await service.getVisitRequest(user, decodeURIComponent(visitDetailMatch[1]));
        return sendJson(res, 200, { visitRequest });
      }

      const visitRespondMatch = pathname.match(/^\/api\/visit-requests\/([^/]+)\/respond$/);
      if (method === 'POST' && visitRespondMatch) {
        const user = await authenticate(req, urlObj, true);
        const body = await readJsonBody(req);
        const visitRequest = await service.respondToVisitRequest(user, decodeURIComponent(visitRespondMatch[1]), body);
        return sendJson(res, 200, { visitRequest });
      }

      const visitPatientActionMatch = pathname.match(/^\/api\/visit-requests\/([^/]+)\/patient-action$/);
      if (method === 'POST' && visitPatientActionMatch) {
        const user = await authenticate(req, urlObj, true);
        const body = await readJsonBody(req);
        const visitRequest = await service.patientActOnVisit(user, decodeURIComponent(visitPatientActionMatch[1]), body.action);
        return sendJson(res, 200, { visitRequest });
      }

      // Clinic Admin Command Center
      if (method === 'GET' && pathname === '/api/admin/dashboard') {
        const user = await authenticate(req, urlObj, true);
        const data = await service.getAdminDashboard(user, urlObj.searchParams.get('clinicId'));
        return sendJson(res, 200, data);
      }

      if (method === 'GET' && pathname === '/api/admin/analytics') {
        const user = await authenticate(req, urlObj, true);
        if (!['CLINIC_ADMIN', 'SUPER_ADMIN'].includes(user.role)) {
          throw new ApiError(403, 'FORBIDDEN', 'Admin privileges required.');
        }
        const filters = {
          countryCode: urlObj.searchParams.get('countryCode') || undefined,
          region: urlObj.searchParams.get('region') || undefined,
          city: urlObj.searchParams.get('city') || undefined,
          dataSource: urlObj.searchParams.get('dataSource') || undefined,
        };
        if (user.role === 'CLINIC_ADMIN') {
          filters.clinicIds = user.clinicIds && user.clinicIds.length ? user.clinicIds : [user.clinicId];
        } else if (urlObj.searchParams.get('clinicId')) {
          filters.clinicId = urlObj.searchParams.get('clinicId');
        }
        return sendJson(res, 200, { analytics: await service.computeAnalytics(filters) });
      }

      if (method === 'POST' && pathname === '/api/admin/clinics') {
        const user = await authenticate(req, urlObj, true);
        const body = await readJsonBody(req);
        const clinic = await service.adminCreateClinic(user, body);
        return sendJson(res, 201, { clinic });
      }

      const clinicStatusMatch = pathname.match(/^\/api\/admin\/clinics\/([^/]+)\/status$/);
      if (method === 'PATCH' && clinicStatusMatch) {
        const user = await authenticate(req, urlObj, true);
        const body = await readJsonBody(req);
        const clinic = await service.updateClinicStatus(user, decodeURIComponent(clinicStatusMatch[1]), body);
        return sendJson(res, 200, { clinic });
      }

      const clinicQrMatch = pathname.match(/^\/api\/admin\/clinics\/([^/]+)\/qr\/rotate$/);
      if (method === 'POST' && clinicQrMatch) {
        const user = await authenticate(req, urlObj, true);
        const qrVerification = await service.rotateClinicQr(user, decodeURIComponent(clinicQrMatch[1]));
        return sendJson(res, 200, { qrVerification });
      }

      if (method === 'POST' && pathname === '/api/admin/doctors') {
        const user = await authenticate(req, urlObj, true);
        const body = await readJsonBody(req);
        const doctor = await service.adminCreateDoctor(user, body);
        return sendJson(res, 201, { doctor });
      }

      const adminDoctorMatch = pathname.match(/^\/api\/admin\/doctors\/([^/]+)$/);
      if (method === 'PATCH' && adminDoctorMatch) {
        const user = await authenticate(req, urlObj, true);
        const body = await readJsonBody(req);
        const doctor = await service.adminUpdateDoctor(user, decodeURIComponent(adminDoctorMatch[1]), body);
        return sendJson(res, 200, { doctor });
      }

      const adminVerifyMatch = pathname.match(/^\/api\/admin\/doctors\/([^/]+)\/verify$/);
      if (method === 'POST' && adminVerifyMatch) {
        const user = await authenticate(req, urlObj, true);
        const body = await readJsonBody(req);
        const doctor = await service.adminVerifyDoctor(user, decodeURIComponent(adminVerifyMatch[1]), body);
        return sendJson(res, 200, { doctor });
      }

      const adminCredMatch = pathname.match(/^\/api\/admin\/doctors\/([^/]+)\/credentials$/);
      if (method === 'POST' && adminCredMatch) {
        const user = await authenticate(req, urlObj, true);
        const body = await readJsonBody(req);
        const doctor = await service.adminUpsertDoctorCredential(user, decodeURIComponent(adminCredMatch[1]), body);
        return sendJson(res, 201, { doctor });
      }

      if (method === 'GET' && !pathname.startsWith('/api/')) {
        if (serveStatic(req, res, pathname)) return;
      }

      throw new ApiError(404, 'NOT_FOUND', `Route ${method} ${pathname} not found.`);
    } catch (err) {
      if (err instanceof ApiError) {
        return sendJson(res, err.status, { error: { code: err.code, message: err.message } });
      }
      console.error('[DoctorTop Server Error]', err.message);
      return sendJson(res, 500, { error: { code: 'INTERNAL_ERROR', message: 'Unexpected server error.' } });
    }
  }

  const server = http.createServer((req, res) => {
    handleRequest(req, res).catch((err) => {
      console.error('[DoctorTop Unhandled Error]', err.message);
      if (!res.headersSent) sendJson(res, 500, { error: { code: 'INTERNAL_ERROR', message: 'Unexpected server error.' } });
    });
  });

  const close = () => {
    clearInterval(sweepTimer);
    eventHub.close();
    return new Promise((resolve) => server.close(() => resolve()));
  };

  return { server, service, eventHub, close };
}

module.exports = { createApp };
