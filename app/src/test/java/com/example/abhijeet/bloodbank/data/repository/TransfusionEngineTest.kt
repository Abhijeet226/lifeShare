package com.example.abhijeet.bloodbank.data.repository

import com.example.abhijeet.bloodbank.data.model.EmergencyRequest
import com.example.abhijeet.bloodbank.data.model.UserProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class TransfusionEngineTest {

    @Test
    fun universalDonorONegative_canDonateToAllGroups() {
        val groups = listOf("O-", "O+", "A-", "A+", "B-", "B+", "AB-", "AB+")
        for (recipient in groups) {
            assertTrue("O- should be compatible with $recipient", TransfusionEngine.isBloodCompatible("O-", recipient))
        }
    }

    @Test
    fun oPositive_canDonateOnlyToPositiveGroups() {
        assertTrue(TransfusionEngine.isBloodCompatible("O+", "O+"))
        assertTrue(TransfusionEngine.isBloodCompatible("O+", "A+"))
        assertTrue(TransfusionEngine.isBloodCompatible("O+", "B+"))
        assertTrue(TransfusionEngine.isBloodCompatible("O+", "AB+"))
        assertFalse(TransfusionEngine.isBloodCompatible("O+", "O-"))
        assertFalse(TransfusionEngine.isBloodCompatible("O+", "A-"))
        assertFalse(TransfusionEngine.isBloodCompatible("O+", "B-"))
        assertFalse(TransfusionEngine.isBloodCompatible("O+", "AB-"))
    }

    @Test
    fun abPositive_canDonateOnlyToAbPositive() {
        assertTrue(TransfusionEngine.isBloodCompatible("AB+", "AB+"))
        assertFalse(TransfusionEngine.isBloodCompatible("AB+", "A+"))
        assertFalse(TransfusionEngine.isBloodCompatible("AB+", "B+"))
        assertFalse(TransfusionEngine.isBloodCompatible("AB+", "O+"))
    }

    @Test
    fun bloodCompatibility_handlesCaseAndWhitespace() {
        assertTrue(TransfusionEngine.isBloodCompatible(" o- ", "ab+"))
        assertFalse(TransfusionEngine.isBloodCompatible(" a+ ", " b- "))
    }

    @Test
    fun isSelfRequest_matchesIdEmailOrMobile() {
        val user = UserProfile(
            id = "user-123",
            email = "donor@lifeshare.org",
            mobileNumber = "+91 9876543210"
        )

        assertTrue(TransfusionEngine.isSelfRequest(EmergencyRequest(postedBy = "USER-123"), user))
        assertTrue(TransfusionEngine.isSelfRequest(EmergencyRequest(postedBy = "donor@lifeshare.org"), user))
        assertTrue(TransfusionEngine.isSelfRequest(EmergencyRequest(contactNumber = "9876543210"), user))
        assertFalse(
            TransfusionEngine.isSelfRequest(
                EmergencyRequest(postedBy = "other-user", contactNumber = "9123456789"),
                user
            )
        )
        assertFalse(TransfusionEngine.isSelfRequest(EmergencyRequest(postedBy = "user-123"), null))
    }

    @Test
    fun matchesArea_checksCityAndHospitalName() {
        val req = EmergencyRequest(city = "Bhubaneswar", hospital = "AIIMS Bhubaneswar")
        assertTrue(TransfusionEngine.matchesArea(req, "bhubaneswar"))
        assertTrue(TransfusionEngine.matchesArea(req, ""))
        assertFalse(TransfusionEngine.matchesArea(req, "Cuttack"))

        val hospitalMatch = EmergencyRequest(city = "", hospital = "SCB Medical College Cuttack")
        assertTrue(TransfusionEngine.matchesArea(hospitalMatch, "Cuttack"))
    }

    @Test
    fun calculateMedicalEligibility_respects90DayCooldown() {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)

        val eligibleNoHistory = TransfusionEngine.calculateMedicalEligibility(null)
        assertTrue(eligibleNoHistory.isEligible)
        assertEquals(0, eligibleNoHistory.daysRemaining)

        val tenDaysAgo = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -10) }
        val inCooldown = TransfusionEngine.calculateMedicalEligibility(sdf.format(tenDaysAgo.time))
        assertFalse(inCooldown.isEligible)
        assertTrue("Expected remaining days > 70, got ${inCooldown.daysRemaining}", inCooldown.daysRemaining > 70)

        val hundredDaysAgo = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -100) }
        val recovered = TransfusionEngine.calculateMedicalEligibility(sdf.format(hundredDaysAgo.time))
        assertTrue(recovered.isEligible)
        assertEquals(0, recovered.daysRemaining)
    }
}
