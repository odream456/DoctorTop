package com.doktortop.app.util

import java.math.BigDecimal
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Currency
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Pure Kotlin international formatting utilities (unit-tested on JVM).
 * - Exact integer minor-unit currency formatting (no floating-point drift, no silent conversion)
 * - IANA timezone + DST-aware date/time formatting with clinic-vs-user dual timezone display
 * - ITU-T E.164 international phone validation & normalization
 * - Locale-aware distance/number formatting
 */
object IntlFormat {

    private val ZERO_DECIMAL_CURRENCIES = setOf("UZS", "JPY", "KRW", "VND", "CLP", "ISK")
    private val THREE_DECIMAL_CURRENCIES = setOf("BHD", "KWD", "OMR", "JOD", "TND")

    fun currencyExponent(currencyCode: String): Int {
        val code = currencyCode.trim().uppercase(Locale.ROOT)
        return when {
            code in ZERO_DECIMAL_CURRENCIES -> 0
            code in THREE_DECIMAL_CURRENCIES -> 3
            else -> try {
                Currency.getInstance(code).defaultFractionDigits.coerceAtLeast(0)
            } catch (_: Exception) {
                2
            }
        }
    }

    /** Exact BigDecimal conversion from integer minor units (e.g. 4550 USD -> "45.50"). */
    fun minorToDecimalString(minorUnits: Long, currencyCode: String): String {
        val exp = currencyExponent(currencyCode)
        return BigDecimal.valueOf(minorUnits, exp).toPlainString()
    }

    /** Formats verified consultation fees in their explicit ISO 4217 currency without silent conversion. */
    fun formatMoney(minorUnits: Long, currencyCode: String, locale: Locale = Locale.getDefault()): String {
        val code = currencyCode.trim().uppercase(Locale.ROOT)
        val exp = currencyExponent(code)
        val amount = BigDecimal.valueOf(minorUnits, exp)
        return try {
            val nf = NumberFormat.getCurrencyInstance(locale)
            nf.currency = Currency.getInstance(code)
            nf.minimumFractionDigits = exp
            nf.maximumFractionDigits = exp
            nf.format(amount)
        } catch (_: Exception) {
            "${amount.toPlainString()} $code"
        }
    }

    fun formatDecimal(value: Double, fractionDigits: Int = 1, locale: Locale = Locale.getDefault()): String {
        val nf = NumberFormat.getNumberInstance(locale)
        nf.minimumFractionDigits = fractionDigits
        nf.maximumFractionDigits = fractionDigits
        return nf.format(value)
    }

    /** Formats a UTC timestamp in an explicit IANA timezone (DST-aware). */
    fun formatTimeInZone(utcMs: Long, ianaTimezone: String, locale: Locale = Locale.getDefault()): String {
        if (utcMs <= 0L) return "—"
        val tz = TimeZone.getTimeZone(ianaTimezone.ifBlank { "UTC" })
        val sdf = SimpleDateFormat("HH:mm z", locale)
        sdf.timeZone = tz
        return sdf.format(Date(utcMs))
    }

    fun formatWindowInZone(
        startMs: Long?,
        endMs: Long?,
        ianaTimezone: String,
        locale: Locale = Locale.getDefault()
    ): String {
        if (startMs == null || endMs == null || startMs <= 0L || endMs <= 0L) return "—"
        val tz = TimeZone.getTimeZone(ianaTimezone.ifBlank { "UTC" })
        val hm = SimpleDateFormat("HH:mm", locale).apply { timeZone = tz }
        val tzShort = SimpleDateFormat("z", locale).apply { timeZone = tz }.format(Date(startMs))
        return "${hm.format(Date(startMs))} – ${hm.format(Date(endMs))} ($tzShort)"
    }

    /**
     * Shows clinic local time, and appends the user's device local time if the user is in a different timezone.
     */
    fun formatWindowDual(
        startMs: Long?,
        endMs: Long?,
        clinicTimezone: String,
        userTimezone: TimeZone = TimeZone.getDefault(),
        locale: Locale = Locale.getDefault()
    ): String {
        val clinicStr = formatWindowInZone(startMs, endMs, clinicTimezone, locale)
        if (startMs == null || endMs == null) return clinicStr
        val clinicTz = TimeZone.getTimeZone(clinicTimezone.ifBlank { "UTC" })
        if (clinicTz.getOffset(startMs) == userTimezone.getOffset(startMs)) {
            return clinicStr
        }
        val userStr = formatWindowInZone(startMs, endMs, userTimezone.id, locale)
        return "$clinicStr · $userStr"
    }

    /** Normalizes an international phone number to ITU-T E.164 format (+[1-9][0-9]{6,14}). */
    fun normalizePhoneE164(raw: String, defaultCallingCode: String? = null): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        if (!Regex("^[+\\d\\s\\-().]+$").matches(trimmed)) return null
        var cleaned = trimmed.replace(Regex("[\\s\\-().]"), "")
        if (cleaned.startsWith("00")) cleaned = "+" + cleaned.substring(2)

        if (cleaned.startsWith("+")) {
            val digits = cleaned.substring(1)
            return if (Regex("^[1-9]\\d{6,14}$").matches(digits)) "+$digits" else null
        }

        val ccDigits = defaultCallingCode?.replace("+", "")?.trim() ?: return null
        if (ccDigits.isEmpty()) return null
        val national = cleaned.trimStart('0')
        val full = ccDigits + national
        return if (Regex("^[1-9]\\d{6,14}$").matches(full)) "+$full" else null
    }
}
