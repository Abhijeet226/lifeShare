package com.example.abhijeet.bloodbank.data.model

import com.google.gson.annotations.SerializedName

/**
 * Digital Tamper-Proof Donation Certificate
 */
data class DonationCertificate(
    val certificateId: String = "",
    val donorName: String = "",
    val bloodGroup: String = "O+",
    val unitsDonated: Int = 1,
    val hospital: String = "",
    val donationDate: String = "",
    val verifiedAt: String = "",
    val status: String = "CERTIFIED",
    val attendingDoctor: String = "Attending Medical Officer",
    val doctorRegistrationNo: String = "",
    val verifiedBy: String = "",
    val certificateHash: String = "",
    val isTamperProofValid: Boolean = true
)

/**
 * Donation History Record
 */
data class DonationHistoryItem(
    @SerializedName("_id", alternate = ["id"])
    val id: String = "",
    val certificateId: String = "",
    val donorName: String = "",
    @SerializedName("bloodGroup", alternate = ["donorBloodGroup"])
    val donorBloodGroup: String = "O+",
    val hospital: String = "",
    val unitsDonated: Int = 1,
    @SerializedName("donationDate", alternate = ["verifiedAt", "createdAt"])
    val verifiedAt: String = "",
    val status: String = "VERIFIED"
)

/**
 * 90-Day Medical Eligibility Check
 */
data class EligibilityStatus(
    val isEligible: Boolean = true,
    val daysRemaining: Int = 0,
    val nextEligibleDate: String? = null
)

/**
 * Data payload inside in-app / push notifications
 */
data class NotificationDataPayload(
    val requestId: String? = null,
    val emergencyId: String? = null,
    val certificateId: String? = null,
    val donorId: String? = null,
    val donorName: String? = null,
    val patientName: String? = null,
    val hospitalName: String? = null,
    val bloodGroup: String? = null,
    val chatRoomId: String? = null
)

/**
 * In-App Notification Record
 */
data class InAppNotification(
    @SerializedName("_id", alternate = ["id"])
    val id: String = "",
    val title: String = "",
    @SerializedName("message", alternate = ["body", "content"])
    val message: String = "",
    @SerializedName("type", alternate = ["notificationType"])
    val type: String = "GENERAL",
    @SerializedName("channel", alternate = ["category"])
    val channel: String = "UPDATES",
    val status: String = "ACTIVE",
    val requestId: String? = null,
    val emergencyId: String? = null,
    val certificateId: String? = null,
    val donorId: String? = null,
    val data: NotificationDataPayload? = null,
    val createdAt: String = "",
    val isRead: Boolean = false,
    val actionUrl: String = ""
)
