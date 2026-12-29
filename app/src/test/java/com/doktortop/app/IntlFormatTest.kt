package com.doktortop.app

import com.doktortop.app.util.IntlFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

class IntlFormatTest {

    @Test
    fun currencyPrecisionAndFormattingAcrossIso4217Currencies() {
        assertEquals(0, IntlFormat.currencyExponent("UZS"))
        assertEquals(0, IntlFormat.currencyExponent("JPY"))
        assertEquals(2, IntlFormat.currencyExponent("USD"))
        assertEquals(2, IntlFormat.currencyExponent("EUR"))
        assertEquals(3, IntlFormat.currencyExponent("KWD"))

        assertEquals("150000", IntlFormat.minorToDecimalString(150000L, "UZS"))
        assertEquals("45.50", IntlFormat.minorToDecimalString(4550L, "EUR"))
        assertEquals("1.250", IntlFormat.minorToDecimalString(1250L, "KWD"))

        val formattedEur = IntlFormat.formatMoney(4550L, "EUR", Locale.US)
        assertTrue("Expected 45.50 in $formattedEur", formattedEur.contains("45.50"))
    }

    @Test
    fun timezoneAndDstFormattingInClinicAndDualTimezones() {
        // 2026-03-29 08:30 UTC (after EU DST spring-forward -> Europe/Berlin is 10:30 UTC+2)
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            set(2026, Calendar.MARCH, 29, 8, 30, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val springMs = cal.timeInMillis

        val berlinSpring = IntlFormat.formatTimeInZone(springMs, "Europe/Berlin", Locale.US)
        assertTrue("Expected 10:30 in Berlin spring DST, got $berlinSpring", berlinSpring.startsWith("10:30"))

        val tashkent = IntlFormat.formatTimeInZone(springMs, "Asia/Tashkent", Locale.US)
        assertTrue("Expected 13:30 in Tashkent, got $tashkent", tashkent.startsWith("13:30"))

        // Dual timezone display when user is in Asia/Tashkent viewing a Europe/Berlin clinic window
        val dual = IntlFormat.formatWindowDual(
            springMs,
            springMs + 30 * 60_000L,
            "Europe/Berlin",
            TimeZone.getTimeZone("Asia/Tashkent"),
            Locale.US
        )
        assertTrue("Expected clinic time 10:30 in $dual", dual.contains("10:30"))
        assertTrue("Expected user time 13:30 in $dual", dual.contains("13:30"))
    }

    @Test
    fun internationalPhoneE164Normalization() {
        assertEquals("+998901234567", IntlFormat.normalizePhoneE164("+998 (90) 123-45-67"))
        assertEquals("+493012345678", IntlFormat.normalizePhoneE164("+49 30 12345678"))
        assertEquals("+442079460000", IntlFormat.normalizePhoneE164("0044 20 7946 0000"))
        assertEquals("+493012345678", IntlFormat.normalizePhoneE164("030 12345678", "+49"))
        assertNull(IntlFormat.normalizePhoneE164("12345"))
        assertNull(IntlFormat.normalizePhoneE164("not-a-phone"))
    }
}
