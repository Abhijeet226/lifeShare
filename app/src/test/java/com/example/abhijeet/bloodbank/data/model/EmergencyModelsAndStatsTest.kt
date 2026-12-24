package com.example.abhijeet.bloodbank.data.model

import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

class EmergencyModelsAndStatsTest {

    @Test
    fun platformStats_parsesFromBackendJson() {
        val json = """
            {
              "totalDonors": 142,
              "activeDonors": 98,
              "activeEmergencies": 6,
              "fulfilledEmergencies": 41,
              "verifiedDonations": 53,
              "bloodBanksCount": 18,
              "hospitalsCount": 24,
              "districtsCount": 30,
              "updatedAt": "2026-12-24T09:00:00.000Z"
            }
        """.trimIndent()

        val stats = Gson().fromJson(json, PlatformStats::class.java)
        assertEquals(142, stats.totalDonors)
        assertEquals(98, stats.activeDonors)
        assertEquals(6, stats.activeEmergencies)
        assertEquals(30, stats.districtsCount)
    }

    @Test
    fun emergencyRequest_isCriticalMatchesUrgencyValues() {
        assertTrue(EmergencyRequest(urgency = "CRITICAL").isCritical)
        assertTrue(EmergencyRequest(urgency = "high").isCritical)
        assertFalse(EmergencyRequest(urgency = "URGENT").isCritical)
        assertFalse(EmergencyRequest(urgency = "NORMAL").isCritical)
    }

    @Test
    fun emergencyRequest_relativeTimeLabelFormatsRecentTimestamps() {
        val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }

        val twoHoursAgo = sdf.format(Date(System.currentTimeMillis() - 2 * 60 * 60 * 1000L))
        assertEquals("2h ago", EmergencyRequest(createdAt = twoHoursAgo).relativeTimeLabel)

        val fifteenMinutesAgo = sdf.format(Date(System.currentTimeMillis() - 15 * 60 * 1000L))
        assertEquals("15m ago", EmergencyRequest(createdAt = fifteenMinutesAgo).relativeTimeLabel)

        assertEquals("Just now", EmergencyRequest(createdAt = "").relativeTimeLabel)
    }
}
