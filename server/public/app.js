'use strict';

const I18N = {
  en: {
    demo_banner: 'DEMO ENVIRONMENT — Simulated clinic and doctor data. Not real clinical availability.',
    portal_subtitle: 'Clinic Admin Command Center',
    admin_portal: 'Clinic Command Center',
    username: 'Username',
    password: 'Password',
    sign_in: 'Sign In',
    demo_accounts_title: 'Demo Accounts (Simulated Environment)',
    logout: 'Log Out',
    clinic_operations: 'Clinic Status & Queue',
    clinic_status_label: 'Clinic Opening Status',
    clinic_tz_label: 'Clinic IANA Timezone',
    clinic_currency_label: 'Currency (ISO 4217)',
    queue_wait_label: 'Queue Wait (min, blank = unavailable)',
    save_clinic_status: 'Update Clinic Settings',
    qr_title: 'Doctor On-Site Verification Code',
    qr_help: 'Short-lived clinic code required for doctors to verify physical on-site presence. GPS alone is never accepted.',
    active_code: 'Active Check-in Code',
    rotate_qr: 'Rotate Verification Code',
    tab_requests: 'Go-Ready Visit Requests',
    tab_doctors: 'Live Doctor Availability',
    tab_analytics: 'Analytics & Audit Trail',
    visit_queue_title: 'Go-Ready Confirmation Queue',
    verify_pass: 'Verify Pass',
    live_avail_title: 'Live Doctor Availability',
    add_doctor: '+ Add Doctor',
    col_doctor: 'Doctor',
    col_shift: 'Shift',
    col_onsite: 'On-Site',
    col_walkin: 'Walk-ins',
    col_verified: 'Last Verified',
    col_actions: 'Actions',
    analytics_title: 'Operational Analytics',
    analytics_note: 'Observed platform events only — no unverified avoided-trip claims.',
    audit_title: 'Verification Audit Log',
    full_name: 'Full Name',
    specialty: 'Specialty',
    qual_status: 'Credential Status',
    fee_label: 'Verified Fee (clinic currency, optional)',
    languages_csv: 'Languages (e.g. en, uz, ru, de)',
    cancel: 'Cancel',
    save: 'Save',
    offer_alt_title: 'Propose Alternative Arrival Window',
    alt_offset_label: 'Suggested Start (minutes from now)',
    note_optional: 'Note for patient (optional)',
    send_alternative: 'Send Alternative Time',
    kpi_total: 'Total Doctors',
    kpi_verified: 'Verified On-Site',
    kpi_walkins: 'Accepting Walk-ins',
    kpi_break: 'On Break',
    kpi_refresh: 'Needs Refresh',
    kpi_pending: 'Pending Requests',
    kpi_accepted: 'Accepted Visits',
    kpi_cancelled: 'Cancelled',
    empty_requests: 'No Go-Ready visit requests yet.',
    accept: 'Accept',
    alt_time: 'Alternative Time',
    decline: 'Decline',
    mark_arrived: 'Mark Arrived',
    complete: 'Complete',
    revoke: 'Revoke',
    confirm_onsite: 'Confirm On-Site',
    mark_absent: 'Mark Absent',
    suspend: 'Suspend',
    activate: 'Activate',
    live_connected: '● Live sync active',
    live_reconnecting: '○ Reconnecting…',
    no_queue: 'Waiting time unavailable — contact the clinic',
  },
  uz: {
    demo_banner: 'DEMO MUHIT — Namuna klinika va shifokor ma\'lumotlari. Haqiqiy klinik qabul emas.',
    portal_subtitle: 'Klinika boshqaruv markazi',
    admin_portal: 'Klinika boshqaruv markazi',
    username: 'Foydalanuvchi nomi',
    password: 'Parol',
    sign_in: 'Kirish',
    demo_accounts_title: 'Demo hisoblar (sinov muhiti)',
    logout: 'Chiqish',
    clinic_operations: 'Klinika holati va navbat',
    clinic_status_label: 'Klinika ochiqlik holati',
    clinic_tz_label: 'Klinika vaqt mintaqasi (IANA)',
    clinic_currency_label: 'Valyuta (ISO 4217)',
    queue_wait_label: 'Kutish vaqti (daq, bo\'sh = ma\'lumot yo\'q)',
    save_clinic_status: 'Klinika sozlamalarini saqlash',
    qr_title: 'Shifokor joyida ekanini tasdiqlash kodi',
    qr_help: 'Shifokor klinikada ekanini tasdiqlash uchun qisqa muddatli kod. Faqat GPS yetarli emas.',
    active_code: 'Faol tasdiqlash kodi',
    rotate_qr: 'Kodni yangilash',
    tab_requests: 'Go-Ready tashrif so\'rovlari',
    tab_doctors: 'Jonli shifokorlar holati',
    tab_analytics: 'Tahlil va audit jurnali',
    visit_queue_title: 'Go-Ready tasdiqlash navbati',
    verify_pass: 'Ruxsatnomani tekshirish',
    live_avail_title: 'Shifokorlarning jonli holati',
    add_doctor: '+ Shifokor qo\'shish',
    col_doctor: 'Shifokor',
    col_shift: 'Smena',
    col_onsite: 'Klinikada',
    col_walkin: 'Jonli qabul',
    col_verified: 'So\'nggi tasdiq',
    col_actions: 'Amallar',
    analytics_title: 'Operatsion tahlil',
    analytics_note: 'Faqat qayd etilgan tizim hodisalari — taxminiy da\'volarsiz.',
    audit_title: 'Tasdiqlash audit jurnali',
    full_name: 'To\'liq ism',
    specialty: 'Mutaxassislik',
    qual_status: 'Malaka tasdig\'i',
    fee_label: 'Tasdiqlangan narx (klinika valyutasi)',
    languages_csv: 'Tillar (masalan: uz, ru, en)',
    cancel: 'Bekor qilish',
    save: 'Saqlash',
    offer_alt_title: 'Muqobil kelish vaqtini taklif qilish',
    alt_offset_label: 'Taklif qilinadigan vaqt',
    note_optional: 'Bemor uchun izoh (ixtiyoriy)',
    send_alternative: 'Muqobil vaqt yuborish',
    kpi_total: 'Jami shifokorlar',
    kpi_verified: 'Joyida tasdiqlangan',
    kpi_walkins: 'Qabul qilmoqda',
    kpi_break: 'Tanaffusda',
    kpi_refresh: 'Yangilash kerak',
    kpi_pending: 'Kutilayotgan so\'rovlar',
    kpi_accepted: 'Tasdiqlangan tashriflar',
    kpi_cancelled: 'Bekor qilingan',
    empty_requests: 'Hozircha Go-Ready so\'rovlar yo\'q.',
    accept: 'Tasdiqlash',
    alt_time: 'Boshqa vaqt',
    decline: 'Rad etish',
    mark_arrived: 'Keldi',
    complete: 'Yakunlash',
    revoke: 'Bekor qilish',
    confirm_onsite: 'Joyida tasdiqlash',
    mark_absent: 'Yo\'q deb belgilash',
    suspend: 'To\'xtatish',
    activate: 'Faollashtirish',
    live_connected: '● Jonli sinxronlash faol',
    live_reconnecting: '○ Qayta ulanmoqda…',
    no_queue: 'Kutish vaqti mavjud emas — klinika bilan bog\'laning',
  },
  ru: {
    demo_banner: 'ДЕМО-СРЕДА — Смоделированные данные клиник и врачей. Не реальная клиническая доступность.',
    portal_subtitle: 'Центр управления клиникой',
    admin_portal: 'Центр управления клиникой',
    username: 'Имя пользователя',
    password: 'Пароль',
    sign_in: 'Войти',
    demo_accounts_title: 'Демо-аккаунты (тестовая среда)',
    logout: 'Выйти',
    clinic_operations: 'Статус клиники и очередь',
    clinic_status_label: 'Статус работы клиники',
    clinic_tz_label: 'Часовой пояс клиники (IANA)',
    clinic_currency_label: 'Валюта (ISO 4217)',
    queue_wait_label: 'Ожидание (мин, пусто = нет данных)',
    save_clinic_status: 'Обновить настройки клиники',
    qr_title: 'Код подтверждения присутствия врача',
    qr_help: 'Краткосрочный код клиники для подтверждения присутствия врача на месте. Одного GPS недостаточно.',
    active_code: 'Активный код входа',
    rotate_qr: 'Обновить код',
    tab_requests: 'Запросы Go-Ready',
    tab_doctors: 'Статус врачей онлайн',
    tab_analytics: 'Аналитика и журнал аудита',
    visit_queue_title: 'Очередь подтверждений Go-Ready',
    verify_pass: 'Проверить пропуск',
    live_avail_title: 'Онлайн-доступность врачей',
    add_doctor: '+ Добавить врача',
    col_doctor: 'Врач',
    col_shift: 'Смена',
    col_onsite: 'На месте',
    col_walkin: 'Приём без записи',
    col_verified: 'Проверено',
    col_actions: 'Действия',
    analytics_title: 'Операционная аналитика',
    analytics_note: 'Только фактические события платформы — без выдуманных оценок.',
    audit_title: 'Журнал подтверждений',
    full_name: 'ФИО',
    specialty: 'Специальность',
    qual_status: 'Статус квалификации',
    fee_label: 'Подтверждённая цена (валюта клиники)',
    languages_csv: 'Языки (например: ru, uz, en)',
    cancel: 'Отмена',
    save: 'Сохранить',
    offer_alt_title: 'Предложить другое время прибытия',
    alt_offset_label: 'Предлагаемое время',
    note_optional: 'Комментарий для пациента (необязательно)',
    send_alternative: 'Отправить альтернативу',
    kpi_total: 'Всего врачей',
    kpi_verified: 'Подтверждены на месте',
    kpi_walkins: 'Ведут приём',
    kpi_break: 'На перерыве',
    kpi_refresh: 'Нужно обновить',
    kpi_pending: 'Ожидают ответа',
    kpi_accepted: 'Подтверждено',
    kpi_cancelled: 'Отменено',
    empty_requests: 'Пока нет запросов Go-Ready.',
    accept: 'Подтвердить',
    alt_time: 'Другое время',
    decline: 'Отклонить',
    mark_arrived: 'Прибыл',
    complete: 'Завершить',
    revoke: 'Отозвать',
    confirm_onsite: 'Подтвердить на месте',
    mark_absent: 'Отсутствует',
    suspend: 'Заблокировать',
    activate: 'Активировать',
    live_connected: '● Синхронизация активна',
    live_reconnecting: '○ Переподключение…',
    no_queue: 'Время ожидания недоступно — свяжитесь с клиникой',
  },
};

let state = {
  lang: localStorage.getItem('dt_lang') || 'en',
  token: localStorage.getItem('dt_token') || '',
  user: null,
  dashboard: null,
  selectedClinicId: '',
  activeTab: 'requests',
  sse: null,
  qrCountdownTimer: null,
};

function t(key) {
  return (I18N[state.lang] && I18N[state.lang][key]) || I18N.en[key] || key;
}

function applyI18n() {
  document.documentElement.lang = state.lang;
  document.documentElement.dir = ['ar', 'he', 'fa', 'ur'].includes(state.lang) ? 'rtl' : 'ltr';
  document.querySelectorAll('[data-i18n]').forEach((el) => {
    el.textContent = t(el.getAttribute('data-i18n'));
  });
  document.querySelectorAll('.lang-btn').forEach((btn) => {
    btn.classList.toggle('active', btn.dataset.lang === state.lang);
  });
  if (state.dashboard) renderDashboard();
}

function toast(msg) {
  const el = document.getElementById('toast');
  el.textContent = msg;
  el.classList.remove('hidden');
  clearTimeout(el._timer);
  el._timer = setTimeout(() => el.classList.add('hidden'), 3200);
}

async function api(path, opts = {}) {
  const headers = { 'Content-Type': 'application/json', ...(opts.headers || {}) };
  if (state.token) headers.Authorization = `Bearer ${state.token}`;
  const res = await fetch(path, { ...opts, headers });
  const data = await res.json().catch(() => ({}));
  if (!res.ok) {
    if (res.status === 401) {
      logout();
    }
    throw new Error((data.error && data.error.message) || `Request failed (${res.status})`);
  }
  return data;
}

function fmtTimeInTz(ms, tz) {
  if (!ms) return '—';
  try {
    return new Intl.DateTimeFormat(state.lang, {
      timeZone: tz || 'UTC',
      hour: '2-digit',
      minute: '2-digit',
      timeZoneName: 'short',
    }).format(new Date(ms));
  } catch (_) {
    return new Date(ms).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' });
  }
}

function fmtTime(ms) {
  const c = activeClinic();
  return fmtTimeInTz(ms, c ? c.timezone : 'UTC');
}

function fmtWindow(start, end, tz) {
  if (!start || !end) return '—';
  return `${fmtTimeInTz(start, tz)} – ${fmtTimeInTz(end, tz)}`;
}

function statusPill(text, tone) {
  const icons = { green: '✓', amber: '◷', red: '✕', gray: '○' };
  return `<span class="status-pill pill-${tone}">${icons[tone] || '•'} ${escapeHtml(text)}</span>`;
}

function escapeHtml(s) {
  return String(s ?? '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;');
}

/** Deterministic visual 2D matrix representation of the clinic check-in payload. */
function drawCodeMatrix(canvas, payload) {
  const ctx = canvas.getContext('2d');
  ctx.fillStyle = '#FFFFFF';
  ctx.fillRect(0, 0, canvas.width, canvas.height);
  if (!payload) return;

  const size = 21;
  const pad = 10;
  const cell = Math.floor((canvas.width - pad * 2) / size);
  ctx.fillStyle = '#0F2942';

  const drawFinder = (gx, gy) => {
    for (let y = 0; y < 7; y++) {
      for (let x = 0; x < 7; x++) {
        const border = x === 0 || y === 0 || x === 6 || y === 6;
        const inner = x >= 2 && x <= 4 && y >= 2 && y <= 4;
        if (border || inner) {
          ctx.fillRect(pad + (gx + x) * cell, pad + (gy + y) * cell, cell, cell);
        }
      }
    }
  };
  drawFinder(0, 0);
  drawFinder(size - 7, 0);
  drawFinder(0, size - 7);

  let hash = 2166136261;
  for (let i = 0; i < payload.length; i++) {
    hash ^= payload.charCodeAt(i);
    hash = Math.imul(hash, 16777619);
  }
  for (let y = 0; y < size; y++) {
    for (let x = 0; x < size; x++) {
      const inFinder =
        (x < 8 && y < 8) || (x >= size - 8 && y < 8) || (x < 8 && y >= size - 8);
      if (inFinder) continue;
      hash ^= (x * 31 + y * 17 + payload.charCodeAt((x + y) % payload.length));
      hash = Math.imul(hash, 16777619);
      if ((hash >>> 0) % 2 === 0) {
        ctx.fillRect(pad + x * cell, pad + y * cell, cell, cell);
      }
    }
  }
}

async function init() {
  document.querySelectorAll('.lang-btn').forEach((btn) => {
    btn.addEventListener('click', () => {
      state.lang = btn.dataset.lang;
      localStorage.setItem('dt_lang', state.lang);
      applyI18n();
    });
  });

  document.getElementById('loginForm').addEventListener('submit', async (e) => {
    e.preventDefault();
    const errEl = document.getElementById('loginError');
    errEl.classList.add('hidden');
    try {
      const data = await api('/api/auth/login', {
        method: 'POST',
        body: JSON.stringify({
          username: document.getElementById('loginUsername').value.trim(),
          password: document.getElementById('loginPassword').value,
        }),
      });
      if (!['CLINIC_ADMIN', 'SUPER_ADMIN'].includes(data.user.role)) {
        throw new Error('This portal requires a Clinic Admin or Regional Admin account.');
      }
      state.token = data.token;
      state.user = data.user;
      localStorage.setItem('dt_token', data.token);
      await enterPortal();
    } catch (err) {
      errEl.textContent = err.message;
      errEl.classList.remove('hidden');
    }
  });

  document.getElementById('btnLogout').addEventListener('click', logout);
  document.getElementById('clinicScopeSelect').addEventListener('change', async (e) => {
    state.selectedClinicId = e.target.value;
    await loadDashboard();
  });

  document.querySelectorAll('.tab').forEach((tab) => {
    tab.addEventListener('click', () => {
      state.activeTab = tab.dataset.tab;
      document.querySelectorAll('.tab').forEach((b) => b.classList.toggle('active', b === tab));
      ['requests', 'doctors', 'analytics'].forEach((name) => {
        document.getElementById(`panel-${name}`).classList.toggle('hidden', name !== state.activeTab);
      });
    });
  });

  document.getElementById('btnSaveClinic').addEventListener('click', saveClinicStatus);
  document.getElementById('btnRotateQr').addEventListener('click', rotateQr);
  document.getElementById('btnLookupRef').addEventListener('click', lookupPass);

  const addModal = document.getElementById('addDoctorModal');
  document.getElementById('btnOpenAddDoctor').addEventListener('click', () => addModal.showModal());
  document.getElementById('closeAddDoctor').addEventListener('click', () => addModal.close());
  document.getElementById('cancelAddDoctor').addEventListener('click', () => addModal.close());
  document.getElementById('addDoctorForm').addEventListener('submit', submitAddDoctor);

  const altModal = document.getElementById('altTimeModal');
  document.getElementById('closeAltModal').addEventListener('click', () => altModal.close());
  document.getElementById('cancelAltModal').addEventListener('click', () => altModal.close());
  document.getElementById('altTimeForm').addEventListener('submit', submitAltTime);

  applyI18n();

  // Check health for demo banner immediately
  try {
    const h = await fetch('/api/health').then((r) => r.json());
    document.getElementById('demoBanner').classList.toggle('hidden', !h.demoMode);
  } catch (_) {}

  if (state.token) {
    try {
      const me = await api('/api/auth/me');
      if (['CLINIC_ADMIN', 'SUPER_ADMIN'].includes(me.user.role)) {
        state.user = me.user;
        await enterPortal();
        return;
      }
    } catch (_) {
      logout();
    }
  }
}

async function enterPortal() {
  document.getElementById('loginView').classList.add('hidden');
  document.getElementById('appView').classList.remove('hidden');
  document.getElementById('userMeta').textContent = `${state.user.fullName} · ${state.user.role}`;
  await loadDashboard();
  connectSse();
}

function logout() {
  if (state.sse) {
    state.sse.close();
    state.sse = null;
  }
  clearInterval(state.qrCountdownTimer);
  state.token = '';
  state.user = null;
  state.dashboard = null;
  localStorage.removeItem('dt_token');
  document.getElementById('appView').classList.add('hidden');
  document.getElementById('loginView').classList.remove('hidden');
}

function connectSse() {
  if (state.sse) state.sse.close();
  const pill = document.getElementById('sseStatus');
  const es = new EventSource(`/api/events?token=${encodeURIComponent(state.token)}`);
  state.sse = es;

  es.addEventListener('connected', () => {
    pill.textContent = t('live_connected');
    pill.className = 'conn-pill conn-on';
  });
  const refresh = () => loadDashboard().catch(() => {});
  es.addEventListener('availability_updated', refresh);
  es.addEventListener('clinic_updated', refresh);
  es.addEventListener('visit_request_updated', refresh);
  es.addEventListener('qr_rotated', refresh);
  es.onerror = () => {
    pill.textContent = t('live_reconnecting');
    pill.className = 'conn-pill conn-off';
  };
}

async function loadDashboard() {
  const errBanner = document.getElementById('netError');
  try {
    const q = state.selectedClinicId ? `?clinicId=${encodeURIComponent(state.selectedClinicId)}` : '';
    const data = await api(`/api/admin/dashboard${q}`);
    state.dashboard = data;
    errBanner.classList.add('hidden');
    document.getElementById('demoBanner').classList.toggle('hidden', !data.demoMode);
    renderDashboard();
  } catch (err) {
    errBanner.textContent = err.message;
    errBanner.classList.remove('hidden');
  }
}

function activeClinic() {
  if (!state.dashboard || !state.dashboard.clinics.length) return null;
  if (state.selectedClinicId) {
    return state.dashboard.clinics.find((c) => c.id === state.selectedClinicId) || state.dashboard.clinics[0];
  }
  return state.dashboard.clinics[0];
}

function renderDashboard() {
  const d = state.dashboard;
  if (!d) return;

  // Clinic scope switcher for SUPER_ADMIN
  const scopeSel = document.getElementById('clinicScopeSelect');
  if (state.user.role === 'SUPER_ADMIN' && d.clinics.length > 0) {
    scopeSel.classList.remove('hidden');
    if (scopeSel.options.length === 0) {
      scopeSel.innerHTML =
        `<option value="">All Clinics</option>` +
        d.clinics.map((c) => `<option value="${escapeHtml(c.id)}">${escapeHtml(c.name)}</option>`).join('');
      scopeSel.value = state.selectedClinicId;
    }
  } else {
    scopeSel.classList.add('hidden');
  }

  // KPIs
  const k = d.kpis;
  const kpis = [
    [t('kpi_total'), k.totalDoctors, ''],
    [t('kpi_verified'), k.verifiedOnSite, 'green'],
    [t('kpi_walkins'), k.acceptingWalkIns, 'green'],
    [t('kpi_break'), k.onBreak, ''],
    [t('kpi_refresh'), k.needsRefresh, k.needsRefresh > 0 ? 'amber' : ''],
    [t('kpi_pending'), k.pendingRequests, k.pendingRequests > 0 ? 'amber' : ''],
    [t('kpi_accepted'), k.acceptedRequests, 'green'],
    [t('kpi_cancelled'), k.cancelledRequests, ''],
  ];
  document.getElementById('kpiGrid').innerHTML = kpis
    .map(([label, val, cls]) => `<div class="kpi-card"><div class="kpi-label">${escapeHtml(label)}</div><div class="kpi-value ${cls}">${val}</div></div>`)
    .join('');

  // Clinic & QR Card
  const c = activeClinic();
  if (c) {
    const tone = c.clinicStatus === 'OPEN' ? 'green' : c.clinicStatus === 'CLOSED' ? 'red' : 'amber';
    document.getElementById('clinicStatusBadge').outerHTML = `<span id="clinicStatusBadge" class="status-pill pill-${tone}">${escapeHtml(c.clinicStatus)}</span>`;
    const locLine = [c.district, c.city, c.regionName, c.countryCode].filter(Boolean).join(', ');
    const clockLine = c.localClock ? `${c.localClock.formattedTime} ${c.localClock.tzName} (${c.timezone})` : c.timezone;
    document.getElementById('clinicMeta').textContent = `${c.name} · ${locLine} · ${clockLine} · ${c.currencyCode} · ${c.contactPhone}`;
    document.getElementById('clinicStatusSelect').value = c.clinicStatus;
    document.getElementById('clinicTzSelect').value = c.timezone || 'UTC';
    document.getElementById('clinicCurrencySelect').value = c.currencyCode || 'USD';
    document.getElementById('queueWaitInput').value = c.queueWaitAvailable ? c.queueWaitMinutes : '';

    const qr = c.qrVerification || {};
    document.getElementById('qrCodeText').textContent = qr.active ? qr.code : 'EXPIRED';
    document.getElementById('qrPayloadText').textContent = qr.active ? qr.qrPayload : 'Click Rotate to generate a new 15-minute code';
    drawCodeMatrix(document.getElementById('qrCanvas'), qr.active ? qr.qrPayload : null);

    clearInterval(state.qrCountdownTimer);
    const updateTimer = () => {
      const el = document.getElementById('qrTimer');
      if (!qr.active || !qr.expiresAt) {
        el.textContent = 'Expired';
        el.className = 'status-pill pill-red';
        return;
      }
      const rem = Math.max(0, Math.floor((qr.expiresAt - Date.now()) / 1000));
      const m = Math.floor(rem / 60);
      const s = String(rem % 60).padStart(2, '0');
      el.textContent = rem > 0 ? `◷ ${m}:${s}` : 'Expired';
      el.className = `status-pill ${rem > 120 ? 'pill-green' : rem > 0 ? 'pill-amber' : 'pill-red'}`;
    };
    updateTimer();
    state.qrCountdownTimer = setInterval(updateTimer, 1000);
  }

  renderRequests(d.visitRequests);
  renderDoctorsTable(d.doctors);
  renderAnalytics(d.analytics, d.verificationEvents);
}

function renderRequests(requests) {
  const container = document.getElementById('requestsList');
  if (!requests.length) {
    container.innerHTML = `<div class="muted">${escapeHtml(t('empty_requests'))}</div>`;
    return;
  }
  container.innerHTML = requests
    .map((r) => {
      const tone =
        r.status === 'ACCEPTED' || r.status === 'ARRIVED' || r.status === 'COMPLETED'
          ? 'green'
          : r.status === 'PENDING' || r.status === 'ALTERNATIVE_TIME'
            ? 'amber'
            : r.status === 'UNAVAILABLE' || r.status === 'EXPIRED'
              ? 'red'
              : 'gray';
      const win = r.clinicLocalWindow || (r.acceptedArrivalStart
        ? fmtWindow(r.acceptedArrivalStart, r.acceptedArrivalEnd, r.clinicTimezone)
        : fmtWindow(r.requestedArrivalStart, r.requestedArrivalEnd, r.clinicTimezone));
      const expStr = r.clinicLocalExpiry || fmtTimeInTz(r.expiresAt, r.clinicTimezone);
      const waitLine = r.queueWaitAvailable ? `Queue: ~${r.queueWaitMinutes} min` : t('no_queue');

      let actions = '';
      if (r.status === 'PENDING') {
        actions = `
          <button class="btn btn-success btn-sm" onclick="respondVisit('${r.id}','ACCEPT')">${escapeHtml(t('accept'))}</button>
          <button class="btn btn-outline btn-sm" onclick="openAltModal('${r.id}')">${escapeHtml(t('alt_time'))}</button>
          <button class="btn btn-danger btn-sm" onclick="declineVisit('${r.id}')">${escapeHtml(t('decline'))}</button>
        `;
      } else if (r.status === 'ACCEPTED') {
        actions = `
          <button class="btn btn-primary btn-sm" onclick="respondVisit('${r.id}','MARK_ARRIVED')">${escapeHtml(t('mark_arrived'))}</button>
          <button class="btn btn-outline btn-sm" onclick="respondVisit('${r.id}','COMPLETE')">${escapeHtml(t('complete'))}</button>
          <button class="btn btn-danger btn-sm" onclick="revokeVisit('${r.id}')">${escapeHtml(t('revoke'))}</button>
        `;
      } else if (r.status === 'ARRIVED') {
        actions = `<button class="btn btn-primary btn-sm" onclick="respondVisit('${r.id}','COMPLETE')">${escapeHtml(t('complete'))}</button>`;
      }

      return `
        <div class="req-card">
          <div class="req-top">
            <div>
              <span class="req-ref">${escapeHtml(r.confirmationRef)}</span>
              <strong>${escapeHtml(r.patientName)}</strong> → <span>${escapeHtml(r.doctorName)}</span>
              <div class="muted">${escapeHtml(r.clinicName)} (${escapeHtml(r.clinicCountryCode || '')}) · Window: ${escapeHtml(win)} · Expires: ${escapeHtml(expStr)}</div>
              <div class="muted">${escapeHtml(waitLine)}</div>
              ${r.responseMessage ? `<div class="muted">Note: ${escapeHtml(r.responseMessage)}</div>` : ''}
            </div>
            ${statusPill(r.status, tone)}
          </div>
          ${actions ? `<div class="req-actions">${actions}</div>` : ''}
        </div>
      `;
    })
    .join('');
}

function renderDoctorsTable(doctors) {
  const tbody = document.getElementById('doctorsTableBody');
  tbody.innerHTML = doctors
    .map((doc) => {
      const av = doc.availability;
      const shiftTone = av.shiftStatus === 'ON_SHIFT' ? 'green' : 'gray';
      const onsiteTone = av.doctorVerifiedOnSite ? 'green' : av.onSiteStatus === 'ON_SITE_UNCONFIRMED' ? 'amber' : 'gray';
      const walkinTone = av.acceptingWalkInsNow ? 'green' : av.walkInStatus === 'ON_BREAK' || av.walkInStatus === 'BUSY' ? 'amber' : 'gray';
      const freshTone = av.freshness === 'FRESH' ? 'green' : av.freshness === 'STALE' ? 'amber' : 'red';
      const updatedLabel = av.minutesSinceUpdate !== null ? `${av.minutesSinceUpdate}m ago (${av.freshness})` : av.freshness;
      const nextStatus = doc.accountStatus === 'ACTIVE' ? 'SUSPENDED' : 'ACTIVE';

      return `
        <tr>
          <td>
            <strong>${escapeHtml(doc.fullName)}</strong>
            <div class="muted">${escapeHtml(doc.specialty)} · ${escapeHtml(doc.qualificationStatus)} · ${escapeHtml(doc.accountStatus)}</div>
          </td>
          <td>${statusPill(av.shiftStatus, shiftTone)}</td>
          <td>${statusPill(av.doctorVerifiedOnSite ? 'VERIFIED ON-SITE' : av.onSiteStatus, onsiteTone)}</td>
          <td>${statusPill(av.walkInStatus + (av.walkInCapacityRemaining !== null ? ` (${av.walkInCapacityRemaining})` : ''), walkinTone)}</td>
          <td>${statusPill(updatedLabel, freshTone)}<div class="muted">${escapeHtml(av.verificationMethod)}</div></td>
          <td>
            <div class="actions-cell">
              <button class="btn btn-success btn-sm" onclick="verifyDoctor('${doc.id}', true)">${escapeHtml(t('confirm_onsite'))}</button>
              <button class="btn btn-outline btn-sm" onclick="verifyDoctor('${doc.id}', false)">${escapeHtml(t('mark_absent'))}</button>
              <button class="btn btn-danger btn-sm" onclick="toggleDoctorAccount('${doc.id}','${nextStatus}')">${escapeHtml(doc.accountStatus === 'ACTIVE' ? t('suspend') : t('activate'))}</button>
            </div>
          </td>
        </tr>
      `;
    })
    .join('');
}

function renderAnalytics(a, events) {
  const metrics = [
    ['Total Requests', a.totalRequests],
    ['Confirmed', a.confirmedCount],
    ['Alternative Offered', a.alternativeOfferedCount],
    ['Declined', a.declinedCount],
    ['Expired', a.expiredCount],
    ['Cancelled', a.cancelledCount],
    ['Confirmed Arrivals', a.confirmedArrivals],
    ['Avg Response', a.avgResponseSeconds !== null ? `${a.avgResponseSeconds}s` : '—'],
    ['Fresh Statuses', a.freshnessDistribution.FRESH],
    ['Stale Statuses', a.freshnessDistribution.STALE],
    ['Open Walk-in Capacity', a.currentOpenWalkInCapacity],
    ['Countries Covered', a.geographicCoverage ? a.geographicCoverage.countriesCount : 1],
    ['Demo vs Real Requests', a.dataBreakdown ? `${a.dataBreakdown.demoRequests} demo / ${a.dataBreakdown.realRequests} real` : '—'],
    ['Spot-Check Accuracy', a.manualVerificationAccuracyPct !== null ? `${a.manualVerificationAccuracyPct}% (n=${a.spotCheckSampleSize})` : 'No checks yet'],
  ];
  document.getElementById('analyticsGrid').innerHTML = metrics
    .map(([k, v]) => `<div class="metric-box"><div class="k">${escapeHtml(k)}</div><div class="v">${escapeHtml(v)}</div></div>`)
    .join('');

  document.getElementById('auditLogList').innerHTML = events.length
    ? events
        .map(
          (e) => `<div class="audit-item"><strong>${escapeHtml(e.doctorName)}</strong> · ${escapeHtml(e.verificationType)} (${escapeHtml(e.result)})<div class="muted">${escapeHtml(e.notes)} · ${escapeHtml(fmtTime(e.timestamp))}</div></div>`
        )
        .join('')
    : '<div class="muted">No audit events recorded yet.</div>';
}

async function saveClinicStatus() {
  const c = activeClinic();
  if (!c) return;
  try {
    const clinicStatus = document.getElementById('clinicStatusSelect').value;
    const timezone = document.getElementById('clinicTzSelect').value;
    const currencyCode = document.getElementById('clinicCurrencySelect').value;
    const rawWait = document.getElementById('queueWaitInput').value.trim();
    const queueWaitMinutes = rawWait === '' ? null : Number(rawWait);
    await api(`/api/admin/clinics/${encodeURIComponent(c.id)}/status`, {
      method: 'PATCH',
      body: JSON.stringify({ clinicStatus, timezone, currencyCode, queueWaitMinutes }),
    });
    toast('Clinic settings updated');
    await loadDashboard();
  } catch (err) {
    toast(err.message);
  }
}

async function rotateQr() {
  const c = activeClinic();
  if (!c) return;
  try {
    await api(`/api/admin/clinics/${encodeURIComponent(c.id)}/qr/rotate`, { method: 'POST' });
    toast('Verification code rotated');
    await loadDashboard();
  } catch (err) {
    toast(err.message);
  }
}

async function lookupPass() {
  const ref = document.getElementById('refLookupInput').value.trim();
  const box = document.getElementById('lookupResult');
  if (!ref) return;
  try {
    const data = await api(`/api/visit-requests/ref/${encodeURIComponent(ref)}`);
    const r = data.visitRequest;
    box.classList.remove('hidden');
    box.innerHTML = `
      <strong>${escapeHtml(r.confirmationRef)}</strong> · ${escapeHtml(r.status)} —
      ${escapeHtml(r.patientName)} for <strong>${escapeHtml(r.doctorName)}</strong>
      (Window: ${escapeHtml(fmtWindow(r.acceptedArrivalStart || r.requestedArrivalStart, r.acceptedArrivalEnd || r.requestedArrivalEnd))})
      ${r.status === 'ACCEPTED' ? `<button class="btn btn-primary btn-sm" style="margin-left:10px" onclick="respondVisit('${r.id}','MARK_ARRIVED')">${escapeHtml(t('mark_arrived'))}</button>` : ''}
    `;
  } catch (err) {
    box.classList.remove('hidden');
    box.textContent = err.message;
  }
}

window.respondVisit = async (id, action, extra = {}) => {
  try {
    await api(`/api/visit-requests/${encodeURIComponent(id)}/respond`, {
      method: 'POST',
      body: JSON.stringify({ action, ...extra }),
    });
    toast(`Visit updated: ${action}`);
    await loadDashboard();
  } catch (err) {
    toast(err.message);
  }
};

window.declineVisit = (id) => {
  const reason = prompt('Optional reason for patient (leave blank for default):') ?? '';
  window.respondVisit(id, 'DECLINE', { message: reason });
};

window.revokeVisit = (id) => {
  if (!confirm('Revoke this confirmed Visit Pass? The patient will be notified immediately.')) return;
  const reason = prompt('Reason for revocation (e.g., urgent clinical case):') || 'Urgent clinical priority';
  window.respondVisit(id, 'REVOKE', { message: reason });
};

window.openAltModal = (id) => {
  document.getElementById('altVisitId').value = id;
  document.getElementById('altNote').value = '';
  document.getElementById('altTimeModal').showModal();
};

async function submitAltTime(e) {
  e.preventDefault();
  const id = document.getElementById('altVisitId').value;
  const offsetMin = Number(document.getElementById('altOffsetMins').value);
  const start = Date.now() + offsetMin * 60 * 1000;
  const end = start + (offsetMin >= 120 ? 45 : 30) * 60 * 1000;
  const message = document.getElementById('altNote').value.trim();
  document.getElementById('altTimeModal').close();
  await window.respondVisit(id, 'ALTERNATIVE_TIME', {
    alternativeStart: start,
    alternativeEnd: end,
    message,
  });
}

window.verifyDoctor = async (doctorId, present) => {
  try {
    await api(`/api/admin/doctors/${encodeURIComponent(doctorId)}/verify`, {
      method: 'POST',
      body: JSON.stringify({ present }),
    });
    toast(present ? 'Doctor confirmed on-site' : 'Doctor verification removed');
    await loadDashboard();
  } catch (err) {
    toast(err.message);
  }
};

window.toggleDoctorAccount = async (doctorId, accountStatus) => {
  if (!confirm(`Change doctor account status to ${accountStatus}?`)) return;
  try {
    await api(`/api/admin/doctors/${encodeURIComponent(doctorId)}`, {
      method: 'PATCH',
      body: JSON.stringify({ accountStatus }),
    });
    toast(`Doctor account: ${accountStatus}`);
    await loadDashboard();
  } catch (err) {
    toast(err.message);
  }
};

async function submitAddDoctor(e) {
  e.preventDefault();
  const errEl = document.getElementById('addDoctorError');
  errEl.classList.add('hidden');
  const c = activeClinic();
  try {
    const rawFee = document.getElementById('docFee').value.trim();
    const langs = document.getElementById('docLanguages').value
      .split(',')
      .map((s) => s.trim())
      .filter(Boolean);
    await api('/api/admin/doctors', {
      method: 'POST',
      body: JSON.stringify({
        clinicId: c ? c.id : undefined,
        fullName: document.getElementById('docFullName').value.trim(),
        username: document.getElementById('docUsername').value.trim(),
        password: document.getElementById('docPassword').value,
        specialty: document.getElementById('docSpecialty').value,
        currencyCode: c ? c.currencyCode : 'USD',
        consultationFeeMajor: rawFee || null,
        feeVerified: Boolean(rawFee) && document.getElementById('docFeeVerified').checked,
        languages: langs,
      }),
    });
    document.getElementById('addDoctorModal').close();
    e.target.reset();
    toast('Doctor added');
    await loadDashboard();
  } catch (err) {
    errEl.textContent = err.message;
    errEl.classList.remove('hidden');
  }
}

init();
