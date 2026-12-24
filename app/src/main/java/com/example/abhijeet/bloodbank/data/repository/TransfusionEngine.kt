package com.example.abhijeet.bloodbank.data.repository

import com.example.abhijeet.bloodbank.data.model.EmergencyRequest
import com.example.abhijeet.bloodbank.data.model.UserProfile

/**
 * Transfusion Compatibility & Region Notification Filter Engine
 */
object TransfusionEngine {

    /**
     * Determines whether a donor with [donorGroup] can donate red blood cells to a recipient with [recipientGroup]
     */
    fun isBloodCompatible(donorGroup: String?, recipientGroup: String?): Boolean {
        if (donorGroup.isNullOrBlank() || recipientGroup.isNullOrBlank()) return true

        val d = donorGroup.trim().uppercase()
        val r = recipientGroup.trim().uppercase()

        if (d == r) return true

        return when (d) {
            "O-" -> true // Universal Donor
            "O+" -> r in listOf("O+", "A+", "B+", "AB+")
            "A-" -> r in listOf("A-", "A+", "AB-", "AB+")
            "A+" -> r in listOf("A+", "AB+")
            "B-" -> r in listOf("B-", "B+", "AB-", "AB+")
            "B+" -> r in listOf("B+", "AB+")
            "AB-" -> r in listOf("AB-", "AB+")
            "AB+" -> r == "AB+"
            else -> true
        }
    }

    /**
     * Multi-Factor Self-Exclusion Check
     * Prevents triggering push notifications/alerts to the creator of the emergency
     */
    fun isSelfRequest(req: EmergencyRequest, currentUser: UserProfile?): Boolean {
        if (currentUser == null) return false

        val userId = currentUser.id.trim()
        val userEmail = currentUser.email.trim()
        val userMobile = currentUser.mobileNumber.replace(Regex("[^0-9]"), "")
        val contactNum = req.contactNumber.replace(Regex("[^0-9]"), "")
        val reqPostedBy = req.postedBy.trim()

        if (userId.isNotBlank() && userId.equals(reqPostedBy, ignoreCase = true)) return true
        if (userEmail.isNotBlank() && userEmail.equals(reqPostedBy, ignoreCase = true)) return true
        if (userMobile.isNotBlank() && contactNum.isNotBlank() && (userMobile.endsWith(contactNum) || contactNum.endsWith(userMobile))) return true

        return false
    }

    /**
     * Area / City Matching Check
     */
    fun matchesArea(req: EmergencyRequest, userCity: String?): Boolean {
        val city = userCity?.trim() ?: ""
        if (city.isBlank()) return true

        val reqCity = req.city.trim()
        val reqHospital = req.hospital.trim()

        return reqCity.isBlank() || reqCity.equals(city, ignoreCase = true) || reqHospital.contains(city, ignoreCase = true)
    }

    /**
     * Calculates 90-Day Medical Eligibility & Recovery Status
     */
    fun calculateMedicalEligibility(lastDonationDateStr: String?): com.example.abhijeet.bloodbank.data.model.EligibilityStatus {
        if (lastDonationDateStr.isNullOrBlank()) {
            return com.example.abhijeet.bloodbank.data.model.EligibilityStatus(isEligible = true, daysRemaining = 0, nextEligibleDate = null)
        }
        return try {
            val datePart = lastDonationDateStr.take(10)
            val parts = datePart.split("-")
            if (parts.size == 3) {
                val year = parts[0].toInt()
                val month = parts[1].toInt() - 1
                val day = parts[2].toInt()
                val cal = java.util.Calendar.getInstance().apply {
                    set(year, month, day, 0, 0, 0)
                    add(java.util.Calendar.DAY_OF_YEAR, 90)
                }
                val nextDateMillis = cal.timeInMillis
                val todayMillis = System.currentTimeMillis()
                val diffDays = ((nextDateMillis - todayMillis) / (1000 * 60 * 60 * 24)).toInt()

                val sdf = java.text.SimpleDateFormat("dd MMM yyyy", java.util.Locale.getDefault())
                val formattedNextDate = sdf.format(cal.time)

                if (diffDays <= 0) {
                    com.example.abhijeet.bloodbank.data.model.EligibilityStatus(isEligible = true, daysRemaining = 0, nextEligibleDate = formattedNextDate)
                } else {
                    com.example.abhijeet.bloodbank.data.model.EligibilityStatus(isEligible = false, daysRemaining = diffDays, nextEligibleDate = formattedNextDate)
                }
            } else {
                com.example.abhijeet.bloodbank.data.model.EligibilityStatus(isEligible = true, daysRemaining = 0, nextEligibleDate = null)
            }
        } catch (e: Exception) {
            com.example.abhijeet.bloodbank.data.model.EligibilityStatus(isEligible = true, daysRemaining = 0, nextEligibleDate = null)
        }
    }
}
