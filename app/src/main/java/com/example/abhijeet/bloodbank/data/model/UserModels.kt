package com.example.abhijeet.bloodbank.data.model

import com.google.gson.annotations.SerializedName

/**
 * Immutable User Profile model matching Express backend User schema
 */
data class UserProfile(
    @SerializedName("_id", alternate = ["id", "userId"])
    val id: String = "",
    val name: String = "",
    val firstName: String = "",
    val lastName: String = "",
    val dob: String? = null,
    val gender: String = "Male",
    val email: String = "",
    @SerializedName("mobileNumber", alternate = ["mobile", "phone"])
    val mobileNumber: String = "",
    val bloodGroup: String = "O+",
    @SerializedName("location", alternate = ["city", "cityName", "address"])
    val location: String = "Bhubaneswar",
    val cityId: String? = null,
    val role: String = "DONOR", // "DONOR", "RECIPIENT", "COORDINATOR", "ADMIN"
    val availabilityStatus: String = "AVAILABLE", // "AVAILABLE", "BUSY", "COOLDOWN"
    val isAvailable: Boolean = true,
    val lastDonationDate: String? = null,
    @SerializedName("totalDonations", alternate = ["donationsCount", "donations"])
    val totalDonations: Int = 0,
    val hospitalId: String? = null,
    val hospitalName: String? = null,
    @SerializedName("verified", alternate = ["isVerified"])
    val isVerified: Boolean = false,
    val verificationStatus: String = "UNVERIFIED", // "UNVERIFIED", "PHONE_VERIFIED", "DONOR_VERIFIED"
    val accountStatus: String = "ACTIVE",
    @SerializedName("karmaPoints", alternate = ["karmaScore", "karma"])
    val karmaPoints: Int = 100,
    val donorId: String = "",
    val distanceKm: Double = 0.0,
    val distanceMeters: Int = 0,
    val profilePhotoUrl: String? = null,
    val hideMobileNumber: Boolean = false,
    val hospitalOnlyVisibility: Boolean = false,
    val token: String? = null
) {
    val isCoordinator: Boolean
        get() = role.equals("COORDINATOR", ignoreCase = true)

    val isAdmin: Boolean
        get() = role.equals("ADMIN", ignoreCase = true)
}

/**
 * Login / Auth Response
 */
data class AuthResponse(
    val success: Boolean = false,
    val message: String = "",
    val token: String? = null,
    val user: UserProfile? = null
)

/**
 * Canonical Odisha City Model from /api/cities
 */
data class CityModel(
    @SerializedName("_id", alternate = ["id", "cityId"])
    val id: String = "",
    val name: String = "",
    val stateName: String = "Odisha",
    val stateCode: String = "OD",
    val latitude: Double? = null,
    val longitude: Double? = null
)

/**
 * Verified Hospital Center from /api/hospitals
 */
data class HospitalModel(
    @SerializedName("_id", alternate = ["id", "hospitalId"])
    val id: String = "",
    val name: String = "",
    val address: String = "",
    val city: String = "Bhubaneswar",
    val cityId: String? = null,
    val phone: String = "",
    val verified: Boolean = true,
    val isActive: Boolean = true,
    val emergencySupport: Boolean = true,
    val latitude: Double = 20.2961,
    val longitude: Double = 85.8245
)

/**
 * Blood Bank Center from /api/bloodbanks
 */
data class BloodBankModel(
    @SerializedName("_id", alternate = ["id", "bloodBankId"])
    val id: String = "",
    val name: String = "",
    val address: String = "",
    val city: String = "Bhubaneswar",
    val cityId: String? = null,
    val contactNumber: String = "",
    @SerializedName("availableUnits", alternate = ["units", "stock"])
    val availableUnits: Int = 10,
    val timings: String = "24 Hours Open",
    val type: String = "Government / Red Cross",
    val verified: Boolean = true
)

/**
 * Blood Donation Camp / Drive from /api/camps
 */
data class CampModel(
    @SerializedName("_id", alternate = ["id", "campId"])
    val id: String = "",
    val title: String = "",
    val organizerName: String = "",
    val hospitalName: String? = null,
    val hospitalId: String? = null,
    val venueAddress: String = "",
    val cityName: String = "Bhubaneswar",
    val cityId: String? = null,
    val latitude: Double = 20.2961,
    val longitude: Double = 85.8245,
    val startDate: String = "",
    val endDate: String = "",
    val targetUnits: Int = 50,
    val collectedUnits: Int = 0,
    val contactPhone: String = "",
    val status: String = "UPCOMING", // UPCOMING, ONGOING, COMPLETED
    val rsvpCount: Int = 0,
    val isUserRsvped: Boolean = false
)

/**
 * Community Hall of Fame Donor from /api/users/leaderboard
 */
data class LeaderboardDonor(
    val rank: Int = 1,
    val id: String = "",
    val displayName: String = "",
    val bloodGroup: String = "O+",
    val city: String = "Odisha",
    val donationsCount: Int = 0,
    val karmaPoints: Int = 0,
    val badgeCount: Int = 0
)

/**
 * Admin Realtime KPI Metrics from /api/admin/stats
 */
data class AdminStats(
    val totalUsers: Int = 0,
    val activeDonors: Int = 0,
    val coordinators: Int = 0,
    val hospitals: Int = 0,
    val activeEmergencies: Int = 0,
    val verifiedDonations: Int = 0,
    val totalEmergencies: Int = 0,
    val fulfilledEmergencies: Int = 0,
    val fulfillmentRate: Int = 100,
    val avgResponseMinutes: Int = 15
)

/**
 * Admin User Item from /api/admin/users
 */
data class AdminUserItem(
    val id: String = "",
    val name: String = "",
    val email: String = "",
    val mobile: String = "",
    val bloodGroup: String = "",
    val role: String = "DONOR",
    val accountStatus: String = "ACTIVE",
    val verificationStatus: String = "UNVERIFIED",
    val city: String = "",
    val donationsCount: Int = 0,
    val createdAt: String = ""
)

/**
 * Admin Audit Log Item from /api/admin/audit-logs
 */
data class AdminAuditLogItem(
    val id: String = "",
    val action: String = "",
    val userEmail: String = "",
    val role: String = "",
    val details: String = "",
    val ipAddress: String = "",
    val timestamp: String = ""
)

/**
 * Live public platform summary stats from /api/stats/summary
 */
data class PlatformStats(
    val totalDonors: Int = 0,
    val activeDonors: Int = 0,
    val activeEmergencies: Int = 0,
    val fulfilledEmergencies: Int = 0,
    val verifiedDonations: Int = 0,
    val bloodBanksCount: Int = 0,
    val hospitalsCount: Int = 0,
    val districtsCount: Int = 0,
    val updatedAt: String = ""
)
