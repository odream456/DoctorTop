'use strict';

/**
 * Internationalization utilities:
 *  - ISO 4217 currencies & exact integer minor-unit formatting (zero floating-point rounding)
 *  - ITU-T E.164 international phone number parsing & normalization
 *  - IANA timezone validation, local formatting, and DST-safe clinic schedule evaluation
 *  - BCP-47 language & RTL metadata
 */

const CURRENCY_META = {
  UZS: { code: 'UZS', exponent: 0, symbol: 'UZS' },
  USD: { code: 'USD', exponent: 2, symbol: '$' },
  EUR: { code: 'EUR', exponent: 2, symbol: '€' },
  GBP: { code: 'GBP', exponent: 2, symbol: '£' },
  TRY: { code: 'TRY', exponent: 2, symbol: '₺' },
  KZT: { code: 'KZT', exponent: 2, symbol: '₸' },
  AED: { code: 'AED', exponent: 2, symbol: 'AED' },
  RUB: { code: 'RUB', exponent: 2, symbol: '₽' },
  JPY: { code: 'JPY', exponent: 0, symbol: '¥' },
  KRW: { code: 'KRW', exponent: 0, symbol: '₩' },
  INR: { code: 'INR', exponent: 2, symbol: '₹' },
  CAD: { code: 'CAD', exponent: 2, symbol: 'CA$' },
  AUD: { code: 'AUD', exponent: 2, symbol: 'A$' },
  BHD: { code: 'BHD', exponent: 3, symbol: 'BHD' },
  KWD: { code: 'KWD', exponent: 3, symbol: 'KWD' },
};

const CALLING_CODES = {
  UZ: '998',
  KZ: '7',
  RU: '7',
  US: '1',
  CA: '1',
  GB: '44',
  DE: '49',
  FR: '33',
  ES: '34',
  TR: '90',
  AE: '971',
  SA: '966',
  IN: '91',
  JP: '81',
  AU: '61',
};

const RTL_LANGS = new Set(['ar', 'he', 'fa', 'ur', 'ps', 'sd']);

function isValidLanguageTag(tag) {
  return typeof tag === 'string' && /^[a-z]{2,3}(-[A-Z]{2})?$/.test(tag.trim());
}

function isRtlLanguage(tag) {
  const base = String(tag || 'en').split('-')[0].toLowerCase();
  return RTL_LANGS.has(base);
}

function isValidCurrency(code) {
  return typeof code === 'string' && /^[A-Z]{3}$/.test(code.trim().toUpperCase());
}

function getCurrencyExponent(code) {
  const c = String(code || 'USD').toUpperCase();
  if (CURRENCY_META[c]) return CURRENCY_META[c].exponent;
  try {
    const parts = new Intl.NumberFormat('en', { style: 'currency', currency: c }).resolvedOptions();
    return parts.maximumFractionDigits ?? 2;
  } catch (_) {
    return 2;
  }
}

/**
 * Exact integer minor-unit to decimal string conversion without IEEE-754 float math.
 * Example: (4550, 'USD') -> '45.50'; (150000, 'UZS') -> '150000'; (1250, 'KWD') -> '1.250'
 */
function minorToDecimalString(minorUnits, currencyCode) {
  if (minorUnits === null || minorUnits === undefined || !Number.isInteger(minorUnits)) return null;
  const exp = getCurrencyExponent(currencyCode);
  const neg = minorUnits < 0 ? '-' : '';
  const abs = String(Math.abs(minorUnits));
  if (exp === 0) return `${neg}${abs}`;
  const padded = abs.padStart(exp + 1, '0');
  const whole = padded.slice(0, -exp);
  const frac = padded.slice(-exp);
  return `${neg}${whole}.${frac}`;
}

/**
 * Parses a numeric/string major amount into exact integer minor units without float drift.
 * Example: ('45.50', 'USD') -> 4550; ('150000', 'UZS') -> 150000
 */
function majorToMinorUnits(majorInput, currencyCode) {
  if (majorInput === null || majorInput === undefined || majorInput === '') return null;
  const exp = getCurrencyExponent(currencyCode);
  const str = String(majorInput).trim().replace(/,/g, '');
  if (!/^\d+(\.\d+)?$/.test(str)) return null;
  const [whole, frac = ''] = str.split('.');
  if (frac.length > exp) return null; // refuse precision loss
  const minorStr = whole + frac.padEnd(exp, '0');
  const n = Number(minorStr);
  return Number.isSafeInteger(n) ? n : null;
}

function formatMoney(minorUnits, currencyCode, locale = 'en') {
  if (minorUnits === null || minorUnits === undefined || !Number.isInteger(minorUnits)) return null;
  const code = String(currencyCode || 'USD').toUpperCase();
  const exp = getCurrencyExponent(code);
  const value = minorUnits / 10 ** exp;
  try {
    return new Intl.NumberFormat(locale, {
      style: 'currency',
      currency: code,
      minimumFractionDigits: exp,
      maximumFractionDigits: exp,
    }).format(value);
  } catch (_) {
    return `${minorToDecimalString(minorUnits, code)} ${code}`;
  }
}

/**
 * ITU-T E.164 international phone normalizer & validator.
 * Accepts '+49 30 123456', '+998 (90) 123-45-67', '0044 20 7946 0000',
 * or national number when defaultCountryCode is supplied.
 * Never claims the phone number is SMS-verified (verified is always false until a provider confirms).
 */
function normalizePhoneE164(raw, defaultCountryCode = null) {
  if (!raw || typeof raw !== 'string') return { valid: false, e164: null, error: 'EMPTY' };
  const trimmed = raw.trim();
  if (!trimmed) return { valid: false, e164: null, error: 'EMPTY' };

  // Strip allowed punctuation: spaces, dashes, dots, parentheses
  if (!/^[+\d\s\-().]+$/.test(trimmed)) {
    return { valid: false, e164: null, error: 'INVALID_CHARACTERS' };
  }

  let normalized = trimmed.replace(/[\s\-().]/g, '');
  if (normalized.startsWith('00')) {
    normalized = '+' + normalized.slice(2);
  }

  if (normalized.startsWith('+')) {
    const digits = normalized.slice(1);
    if (!/^[1-9]\d{6,14}$/.test(digits)) {
      return { valid: false, e164: null, error: 'INVALID_E164_LENGTH' };
    }
    return { valid: true, e164: `+${digits}`, countryCode: inferCountryFromE164(`+${digits}`) };
  }

  // National format requires an explicit country calling code
  const cc = defaultCountryCode ? CALLING_CODES[String(defaultCountryCode).toUpperCase()] : null;
  if (!cc) {
    return { valid: false, e164: null, error: 'MISSING_COUNTRY_CALLING_CODE' };
  }
  const nationalDigits = normalized.replace(/^0+/, '');
  const fullDigits = `${cc}${nationalDigits}`;
  if (!/^[1-9]\d{6,14}$/.test(fullDigits)) {
    return { valid: false, e164: null, error: 'INVALID_NATIONAL_LENGTH' };
  }
  return {
    valid: true,
    e164: `+${fullDigits}`,
    countryCode: String(defaultCountryCode).toUpperCase(),
  };
}

function inferCountryFromE164(e164) {
  if (!e164 || !e164.startsWith('+')) return null;
  const digits = e164.slice(1);
  // Longest calling code match first
  const entries = Object.entries(CALLING_CODES).sort((a, b) => b[1].length - a[1].length);
  for (const [iso, code] of entries) {
    if (digits.startsWith(code)) return iso;
  }
  return null;
}

function isValidEmail(raw) {
  if (!raw || typeof raw !== 'string') return false;
  const s = raw.trim();
  return s.length <= 254 && /^[^\s@]+@[^\s@]+\.[^\s@]{2,}$/.test(s);
}

/** Validates an IANA timezone identifier (e.g. 'Asia/Tashkent', 'Europe/Berlin', 'America/New_York'). */
function isValidTimezone(tz) {
  if (!tz || typeof tz !== 'string') return false;
  try {
    new Intl.DateTimeFormat('en-US', { timeZone: tz }).format(new Date());
    return true;
  } catch (_) {
    return false;
  }
}

/**
 * Extracts local wall-clock parts in an IANA timezone (DST-aware via ICU).
 * Returns { weekday: 'mon'..'sun', hour, minute, minutesSinceMidnight, tzName, isoDate }.
 */
function getLocalClockParts(utcMs, timezone) {
  const tz = isValidTimezone(timezone) ? timezone : 'UTC';
  const date = new Date(utcMs);
  const fmt = new Intl.DateTimeFormat('en-US', {
    timeZone: tz,
    weekday: 'short',
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
    hourCycle: 'h23',
    timeZoneName: 'short',
  });
  const map = {};
  for (const p of fmt.formatToParts(date)) map[p.type] = p.value;
  const hour = Number(map.hour) % 24;
  const minute = Number(map.minute);
  return {
    timezone: tz,
    weekday: String(map.weekday || 'Mon').toLowerCase().slice(0, 3),
    hour,
    minute,
    minutesSinceMidnight: hour * 60 + minute,
    tzName: map.timeZoneName || tz,
    isoDate: `${map.year}-${map.month}-${map.day}`,
    formattedTime: `${String(hour).padStart(2, '0')}:${String(minute).padStart(2, '0')}`,
  };
}

/**
 * Evaluates whether a UTC instant falls inside a clinic's opening hours in the clinic's local IANA timezone.
 * Supports day keys: mon, tue, wed, thu, fri, sat, sun, or grouped keys mon_fri.
 * Values: 'HH:MM-HH:MM' or 'Closed'. Handles overnight ranges and DST transitions seamlessly.
 */
function isWithinClinicHours(openingHours, timezone, utcMs = Date.now()) {
  if (!openingHours || typeof openingHours !== 'object' || Object.keys(openingHours).length === 0) {
    return { scheduled: false, withinHours: null, localClock: getLocalClockParts(utcMs, timezone) };
  }
  const clock = getLocalClockParts(utcMs, timezone);
  const wd = clock.weekday;
  let range = openingHours[wd];
  if (!range && ['mon', 'tue', 'wed', 'thu', 'fri'].includes(wd)) {
    range = openingHours.mon_fri;
  }
  if (!range) {
    return { scheduled: false, withinHours: null, localClock: clock };
  }
  if (String(range).toLowerCase() === 'closed') {
    return { scheduled: true, withinHours: false, localClock: clock, dayRange: 'Closed' };
  }
  const m = String(range).match(/^(\d{1,2}):(\d{2})\s*-\s*(\d{1,2}):(\d{2})$/);
  if (!m) {
    return { scheduled: false, withinHours: null, localClock: clock };
  }
  const startMin = Number(m[1]) * 60 + Number(m[2]);
  const endMin = Number(m[3]) * 60 + Number(m[4]);
  const cur = clock.minutesSinceMidnight;
  const within = endMin >= startMin ? cur >= startMin && cur < endMin : cur >= startMin || cur < endMin;
  return { scheduled: true, withinHours: within, localClock: clock, dayRange: range };
}

module.exports = {
  CURRENCY_META,
  CALLING_CODES,
  isValidLanguageTag,
  isRtlLanguage,
  isValidCurrency,
  getCurrencyExponent,
  minorToDecimalString,
  majorToMinorUnits,
  formatMoney,
  normalizePhoneE164,
  isValidEmail,
  isValidTimezone,
  getLocalClockParts,
  isWithinClinicHours,
};
