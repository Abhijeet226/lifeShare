package com.example.abhijeet.bloodbank.data.model

import com.google.gson.JsonObject
import com.google.gson.annotations.SerializedName

/**
 * Coordination Chat Message
 */
data class ChatMessage(
    @SerializedName("_id", alternate = ["id"])
    val id: String = "",
    @SerializedName("emergencyRequestId", alternate = ["emergencyId"])
    val emergencyId: String = "",
    val senderId: String = "",
    val senderName: String = "LifeShare User",
    val senderRole: String = "DONOR",
    val messageText: String = "",
    val messageType: String = "TEXT", // "TEXT", "ETA_UPDATE", "STATUS_CHANGE", "MILESTONE", "SYSTEM"
    val isSystemEvent: Boolean = false,
    val etaMinutes: Int? = null,
    val distanceKm: Double? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val createdAt: String = "",
    @SerializedName("isSelf")
    val isSelf: Boolean = false,
    val isPending: Boolean = false,
    val isFailed: Boolean = false
) {
    val isMine: Boolean
        get() = isSelf
}

/**
 * Chat History API Response
 */
data class ChatHistoryResponse(
    val emergency: JsonObject? = null,
    val messages: List<ChatMessage> = emptyList()
)

/**
 * Quick Action Milestone Definition
 */
data class MilestoneAction(
    val id: String,
    val label: String,
    val text: String
) {
    companion object {
        val ALL = listOf(
            MilestoneAction("on_way", "🚗 On My Way", "On my way to the hospital"),
            MilestoneAction("in_traffic", "🚦 In Traffic", "Delayed in traffic, currently en route"),
            MilestoneAction("reached_gate", "🏥 Reached Gate", "Reached Hospital Main Gate"),
            MilestoneAction("at_desk", "📍 At Blood Bank Desk", "Present at Blood Bank Verification Counter"),
            MilestoneAction("which_ward", "❓ Which Ward?", "Which floor or ward is the patient admitted in?"),
            MilestoneAction("started", "🩸 Donation Started", "Blood donation procedure started")
        )
    }
}
