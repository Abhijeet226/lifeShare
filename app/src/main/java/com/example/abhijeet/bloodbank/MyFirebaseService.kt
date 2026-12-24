package com.example.abhijeet.bloodbank

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.abhijeet.bloodbank.data.repository.ApiRepository
import com.example.abhijeet.bloodbank.data.repository.LifeShareDataStore
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class MyFirebaseService : FirebaseMessagingService() {

    private val serviceScope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    companion object {
        private const val TAG = "LifeShareFCM"

        const val CHANNEL_EMERGENCY_ID = "lifeshare_emergency_sos"
        const val CHANNEL_EMERGENCY_NAME = "Emergency SOS Alerts"

        const val CHANNEL_CHAT_ID = "lifeshare_chat"
        const val CHANNEL_CHAT_NAME = "Emergency Coordination Chat"

        const val CHANNEL_CERTIFICATES_ID = "lifeshare_certificates"
        const val CHANNEL_CERTIFICATES_NAME = "Donation Certificates & Karma"

        const val CHANNEL_GENERAL_ID = "lifeshare_general"
        const val CHANNEL_GENERAL_NAME = "Blood Drives & Updates"

        fun createNotificationChannels(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

                // 1. Emergency Channel (Max Priority with Custom Vibration & Red LED)
                val emergencyChannel = NotificationChannel(
                    CHANNEL_EMERGENCY_ID,
                    CHANNEL_EMERGENCY_NAME,
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Urgent blood coordination alerts matching your blood group and region"
                    enableLights(true)
                    lightColor = Color.RED
                    enableVibration(true)
                    vibrationPattern = longArrayOf(0, 500, 200, 500, 200, 500)
                }
                manager.createNotificationChannel(emergencyChannel)

                // 2. Chat Coordination Channel
                val chatChannel = NotificationChannel(
                    CHANNEL_CHAT_ID,
                    CHANNEL_CHAT_NAME,
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Direct messages and ETA updates between voluntary donors and hospital coordinators"
                    enableLights(true)
                    lightColor = Color.BLUE
                    enableVibration(true)
                }
                manager.createNotificationChannel(chatChannel)

                // 3. Certificates & Milestones Channel
                val certChannel = NotificationChannel(
                    CHANNEL_CERTIFICATES_ID,
                    CHANNEL_CERTIFICATES_NAME,
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "Verified blood donation certificates, Karma awards, and cooldown expiration alerts"
                    enableLights(true)
                    lightColor = Color.GREEN
                }
                manager.createNotificationChannel(certChannel)

                // 4. Blood Drives & General Updates Channel
                val generalChannel = NotificationChannel(
                    CHANNEL_GENERAL_ID,
                    CHANNEL_GENERAL_NAME,
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "LifeShare voluntary donation camp announcements and health updates"
                }
                manager.createNotificationChannel(generalChannel)
            }
        }
    }

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        Log.d(TAG, "FCM Token Refresh: $token")

        val dataStore = LifeShareDataStore.getInstance(applicationContext)
        serviceScope.launch {
            dataStore.saveFcmToken(token)
            val authToken = dataStore.getAuthToken()
            if (!authToken.isNullOrBlank()) {
                val apiRepo = ApiRepository.getInstance()
                apiRepo.tokenProvider = { authToken }
                apiRepo.registerDeviceToken(token)
            }
        }
    }

    override fun onMessageReceived(remoteMessage: RemoteMessage) {
        super.onMessageReceived(remoteMessage)
        Log.d(TAG, "FCM Message Received from: ${remoteMessage.from}")

        createNotificationChannels(applicationContext)

        val payloadMap = remoteMessage.data
        val notificationType = payloadMap["notificationType"]?.uppercase() ?: "GENERAL"
        val requestId = payloadMap["requestId"] ?: payloadMap["emergencyId"] ?: ""
        val certificateId = payloadMap["certificateId"] ?: ""
        val bloodGroup = payloadMap["bloodGroup"] ?: "Blood"
        val hospital = payloadMap["hospital"] ?: payloadMap["hospitalName"] ?: "Hospital"
        val units = payloadMap["units"] ?: payloadMap["unitsRequired"] ?: "1"
        val contactPhone = payloadMap["contactNumber"] ?: payloadMap["contactPhone"] ?: ""

        var title = remoteMessage.notification?.title ?: payloadMap["title"]
        var body = remoteMessage.notification?.body ?: payloadMap["body"]

        if (title.isNullOrBlank()) {
            when (notificationType) {
                "EMERGENCY_REQUEST" -> {
                    title = "Urgent $bloodGroup Blood Needed"
                    body = "Critical need for $units unit(s) at $hospital. Tap to respond."
                }
                "DONOR_ARRIVED" -> {
                    val donorName = payloadMap["donorName"] ?: "Voluntary Donor"
                    title = "Donor Arrived: $donorName"
                    body = "$donorName has arrived at $hospital to donate blood. Tap to verify."
                }
                "DONOR_ACCEPTED" -> {
                    title = "Donor Accepted Blood Request"
                    body = "A voluntary donor has responded to your emergency request at $hospital."
                }
                "DONATION_VERIFIED" -> {
                    title = "Blood Donation Certified"
                    body = "Your voluntary blood donation at $hospital has been certified. Tap to view certificate."
                }
                "CHAT_MESSAGE" -> {
                    title = "Coordination Message"
                    body = payloadMap["messageText"] ?: "New message regarding emergency coordination at $hospital."
                }
                else -> {
                    title = "LifeShare Notification"
                    body = "New update received on LifeShare voluntary blood network."
                }
            }
        }

        // Determine destination Intent and Deep Link
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            when (notificationType) {
                "DONOR_ACCEPTED", "DONOR_TRAVELLING" -> {
                    if (requestId.isNotBlank()) {
                        putExtra("emergency_id", requestId)
                        putExtra("is_tracking", true)
                        setData(Uri.parse("lifeshare://track?id=$requestId"))
                    }
                }
                "EMERGENCY_REQUEST" -> {
                    if (requestId.isNotBlank()) {
                        putExtra("emergency_id", requestId)
                        setData(Uri.parse("lifeshare://emergency/$requestId"))
                    }
                }
                "DONATION_VERIFIED", "CERTIFICATE_ISSUED" -> {
                    if (certificateId.isNotBlank()) {
                        putExtra("certificate_id", certificateId)
                        setData(Uri.parse("lifeshare://certificate/$certificateId"))
                    } else {
                        setData(Uri.parse("lifeshare://history"))
                    }
                }
                "CHAT_MESSAGE", "CHAT_ALERT" -> {
                    if (requestId.isNotBlank()) {
                        putExtra("emergency_id", requestId)
                        putExtra("is_chat", true)
                        setData(Uri.parse("lifeshare://chat?id=$requestId"))
                    }
                }
                "DONOR_ARRIVED", "COORDINATOR_ALERT" -> {
                    setData(Uri.parse("lifeshare://coordinator"))
                }
                else -> {
                    setData(Uri.parse("lifeshare://notifications"))
                }
            }
        }

        val pendingIntent = PendingIntent.getActivity(
            this,
            (System.currentTimeMillis() % 100000).toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val channelId = when (notificationType) {
            "EMERGENCY_REQUEST", "DONOR_ACCEPTED", "DONOR_ARRIVED" -> CHANNEL_EMERGENCY_ID
            "CHAT_MESSAGE" -> CHANNEL_CHAT_ID
            "DONATION_VERIFIED", "CERTIFICATE_ISSUED" -> CHANNEL_CERTIFICATES_ID
            else -> CHANNEL_GENERAL_ID
        }

        val priority = if (channelId == CHANNEL_EMERGENCY_ID) {
            NotificationCompat.PRIORITY_MAX
        } else {
            NotificationCompat.PRIORITY_HIGH
        }

        val builder = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(R.drawable.ic_blood_drop)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(priority)
            .setColor(Color.parseColor("#C62828"))
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION))

        // Actionable notification buttons
        if (notificationType == "EMERGENCY_REQUEST" && requestId.isNotBlank()) {
            builder.addAction(R.drawable.ic_blood_drop, "Respond to SOS", pendingIntent)
        } else if (notificationType == "DONOR_ARRIVED") {
            val coordIntent = Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                setData(Uri.parse("lifeshare://coordinator"))
            }
            val coordPendingIntent = PendingIntent.getActivity(
                this,
                103,
                coordIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(R.drawable.ic_verified_check, "Verify at Desk", coordPendingIntent)
        }

        // Quick Call Action for Emergency Alert
        if (channelId == CHANNEL_EMERGENCY_ID && contactPhone.isNotBlank()) {
            val callIntent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${contactPhone.trim()}"))
            val callPendingIntent = PendingIntent.getActivity(
                this,
                102,
                callIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(R.drawable.ic_call, "Call Coordinator", callPendingIntent)
        }

        val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        val notifId = if (requestId.isNotBlank()) requestId.hashCode() else System.currentTimeMillis().toInt()
        notificationManager?.notify(notifId, builder.build())
    }
}
