'use strict';

/**
 * Server-Sent Events (SSE) hub with strict multi-clinic tenant isolation.
 * Visit request updates are ONLY delivered to the owning patient,
 * the assigned doctor, or a CLINIC_ADMIN authorized for that specific clinicId.
 */
class EventHub {
  constructor() {
    this.clients = new Set();
    this.heartbeatTimer = setInterval(() => {
      for (const c of this.clients) {
        try {
          c.res.write(`event: heartbeat\ndata: ${JSON.stringify({ ts: Date.now() })}\n\n`);
        } catch (_) {
          this.clients.delete(c);
        }
      }
    }, 20_000);
    if (this.heartbeatTimer.unref) this.heartbeatTimer.unref();
  }

  add(res, user) {
    const client = { res, user };
    this.clients.add(client);
    res.write(`event: connected\ndata: ${JSON.stringify({ ts: Date.now(), role: user.role })}\n\n`);
    res.on('close', () => {
      this.clients.delete(client);
    });
    return client;
  }

  broadcastPublic(eventName, payload) {
    const frame = `event: ${eventName}\ndata: ${JSON.stringify(payload)}\n\n`;
    for (const c of this.clients) {
      try {
        c.res.write(frame);
      } catch (_) {
        this.clients.delete(c);
      }
    }
  }

  hasClinicMembership(user, clinicId) {
    if (user.role === 'SUPER_ADMIN') return true;
    if (user.role !== 'CLINIC_ADMIN') return false;
    if (Array.isArray(user.clinicIds) && user.clinicIds.includes(clinicId)) return true;
    return user.clinicId === clinicId;
  }

  broadcastVisit(visit) {
    const frame = `event: visit_request_updated\ndata: ${JSON.stringify(visit)}\n\n`;
    for (const c of this.clients) {
      const u = c.user;
      const allowed =
        u.role === 'SUPER_ADMIN' ||
        (u.role === 'PATIENT' && u.id === visit.patientId) ||
        (u.role === 'DOCTOR' && u.id === visit.doctorId) ||
        this.hasClinicMembership(u, visit.clinicId);
      if (!allowed) continue;
      try {
        c.res.write(frame);
      } catch (_) {
        this.clients.delete(c);
      }
    }
  }

  broadcastClinicAdmin(clinicId, eventName, payload) {
    const frame = `event: ${eventName}\ndata: ${JSON.stringify(payload)}\n\n`;
    for (const c of this.clients) {
      if (this.hasClinicMembership(c.user, clinicId)) {
        try {
          c.res.write(frame);
        } catch (_) {
          this.clients.delete(c);
        }
      }
    }
  }

  close() {
    clearInterval(this.heartbeatTimer);
    for (const c of this.clients) {
      try { c.res.end(); } catch (_) { /* ignore */ }
    }
    this.clients.clear();
  }
}

module.exports = { EventHub };
