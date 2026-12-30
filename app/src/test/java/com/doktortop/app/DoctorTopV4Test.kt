package com.doktortop.app

import com.doktortop.app.data.Clinic
import com.doktortop.app.data.ClinicPulse
import com.doktortop.app.data.ClinicStatus
import com.doktortop.app.data.Freshness
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DoctorTopV4Test {

    private fun sampleClinic(
        status: ClinicStatus = ClinicStatus.OPEN,
        verifiedStatus: String = "UNVERIFIED",
        totalDoctors: Int = 2,
        verifiedOnSite: Int = 1,
        walkIns: Int = 1,
        pulse: ClinicPulse? = null
    ) = Clinic(
        id = "c-1",
        name = "Test Clinic",
        countryCode = "UZ",
        regionName = "Qashqadaryo",
        city = "Qarshi",
        district = "Central",
        address = "1 Main St",
        latitude = 38.86,
        longitude = 65.79,
        timezone = "Asia/Tashkent",
        currencyCode = "UZS",
        contactPhone = "+998752200000",
        verifiedStatus = verifiedStatus,
        clinicStatus = status,
        openingHours = mapOf("mon_fri" to "08:00-18:00"),
        localClockLabel = null,
        accessibility = emptyList(),
        queueWaitAvailable = false,
        queueWaitMinutes = null,
        dataSource = "DEMO",
        totalDoctors = totalDoctors,
        verifiedOnSiteCount = verifiedOnSite,
        acceptingWalkInsCount = walkIns,
        clinicPulse = pulse
    )

    @Test
    fun buildConfigPointsToHttpsProductionBackend() {
        assertEquals("https://doctortop.onrender.com", BuildConfig.DEFAULT_API_URL)
        assertTrue(BuildConfig.DEFAULT_API_URL.startsWith("https://"))
        assertEquals("5.1.1", BuildConfig.VERSION_NAME)
        assertEquals(7, BuildConfig.VERSION_CODE)
    }

    @Test
    fun queueTicketHonestWaitEstimateIsNullWhenInsufficientHistory() {
        val ticket = com.doktortop.app.data.QueueTicket(
            id = "q-1",
            clinicId = "c-1",
            clinicName = "Test Clinic",
            doctorId = "d-1",
            doctorName = "Dr. Test",
            visitRequestId = "v-1",
            confirmationRef = "DT-12345",
            ticketNumber = "Q-001",
            queueDate = "2026-12-30",
            status = "WAITING",
            positionOrder = 1,
            peopleAhead = 0,
            approximatePosition = 1,
            currentCalledTicket = null,
            estimatedWaitMinutes = null,
            queuePaused = false
        )
        assertEquals("Q-001", ticket.ticketNumber)
        assertNull(ticket.estimatedWaitMinutes)
    }

    @Test
    fun clinicPulseSeparatesOpenClinicFromDoctorAvailabilityAndHonestUnknown() {
        val openNoDocs = sampleClinic(status = ClinicStatus.OPEN, totalDoctors = 2, verifiedOnSite = 0, walkIns = 0)
        val p1 = openNoDocs.effectivePulse()
        assertEquals("OPEN", p1.clinicStatus)
        assertEquals("UNAVAILABLE", p1.doctorStatus)
        assertEquals("NOT_ACCEPTING", p1.walkInStatus)
        assertEquals(Freshness.UNKNOWN, p1.freshness)
        assertNull(p1.waitEstimateMinutes)
        assertFalse(p1.verifiedClinic)

        val closed = sampleClinic(status = ClinicStatus.CLOSED, totalDoctors = 2, verifiedOnSite = 1, walkIns = 1)
        val p2 = closed.effectivePulse()
        assertEquals("CLOSED", p2.clinicStatus)
        assertEquals("UNAVAILABLE", p2.doctorStatus)
        assertEquals("NOT_ACCEPTING", p2.walkInStatus)
    }

    @Test
    fun serverProvidedClinicPulsePreservesFreshnessAndWaitEstimate() {
        val pulse = ClinicPulse(
            clinicStatus = "OPEN",
            doctorStatus = "AVAILABLE",
            walkInStatus = "ACCEPTING",
            availableDoctorsCount = 2,
            acceptingWalkInsCount = 1,
            totalDoctorsCount = 3,
            waitEstimateMinutes = 15,
            freshness = Freshness.FRESH,
            minutesSinceUpdate = 4,
            verifiedClinic = true
        )
        val c = sampleClinic(verifiedStatus = "VERIFIED", pulse = pulse)
        val effective = c.effectivePulse()
        assertEquals(Freshness.FRESH, effective.freshness)
        assertEquals(15, effective.waitEstimateMinutes)
        assertTrue(effective.verifiedClinic)
    }
}
