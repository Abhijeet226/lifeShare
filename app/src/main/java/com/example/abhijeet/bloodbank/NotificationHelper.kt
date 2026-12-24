package com.example.abhijeet.bloodbank

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Color
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import com.example.abhijeet.bloodbank.data.model.EmergencyRequest
import com.example.abhijeet.bloodbank.data.model.UserProfile

object NotificationHelper {

    const val CHANNEL_EMERGENCY_ID = "lifeshare_emergency_sos"
    const val CHANNEL_EMERGENCY_NAME = "Emergency SOS Alerts"

    const val CHANNEL_CHAT_ID = "lifeshare_chat"
    const val CHANNEL_CHAT_NAME = "Emergency Coordination Chat"

    const val CHANNEL_CERTIFICATES_ID = "lifeshare_certificates"
    const val CHANNEL_CERTIFICATES_NAME = "Donation Certificates & Karma"

    const val CHANNEL_GENERAL_ID = "lifeshare_general"
    const val CHANNEL_GENERAL_NAME = "Blood Drives & Updates"

    private const val PREF_NOTIFICATIONS = "lifeshare_notif_prefs"
    private const val KEY_SEEN_SOS_IDS = "seen_sos_ids"

    fun createNotificationChannels(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

            // 1. Emergency Channel (Max Priority with Custom Vibration & Red LED)
            val emergencyChannel = NotificationChannel(
                CHANNEL_EMERGENCY_ID,
                CHANNEL_EMERGENCY_NAME,
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Instant urgent blood need alerts matching your blood group and region"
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

    /**
     * Checks if donor blood group can donate to requested recipient blood group
     */
    fun isBloodCompatible(donorGroup: String?, recipientGroup: String?): Boolean {
        if (donorGroup.isNullOrBlank() || recipientGroup.isNullOrBlank()) return true
        val d = donorGroup.trim().uppercase()
        val r = recipientGroup.trim().uppercase()

        if (d == r) return true
        if (d == "O-") return true
        if (d == "O+" && (r == "O+" || r == "A+" || r == "B+" || r == "AB+")) return true
        if (d == "A-" && (r == "A-" || r == "A+" || r == "AB-" || r == "AB+")) return true
        if (d == "A+" && (r == "A+" || r == "AB+")) return true
        if (d == "B-" && (r == "B-" || r == "B+" || r == "AB-" || r == "AB+")) return true
        if (d == "B+" && (r == "B+" || r == "AB+")) return true
        if (d == "AB-" && (r == "AB-" || r == "AB+")) return true
        return d == "AB+" && r == "AB+"
    }

    fun showEmergencySosNotification(
        context: Context,
        patientName: String,
        hospital: String,
        city: String,
        bloodGroup: String,
        unitsNeeded: Int,
        contactPhone: String,
        isDirectBloodMatch: Boolean = false,
        requestId: String? = null
    ) {
        createNotificationChannels(context)

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            if (!requestId.isNullOrBlank()) {
                putExtra("emergency_id", requestId)
                data = Uri.parse("lifeshare://emergency/$requestId")
            }
        }

        val contentPendingIntent = PendingIntent.getActivity(
            context,
            if (!requestId.isNullOrBlank()) requestId.hashCode() else 101,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val locationStr = if (city.isBlank()) "Odisha" else city
        val title = if (isDirectBloodMatch) {
            "MATCH: Your $bloodGroup Blood Needed in $locationStr!"
        } else {
            "URGENT: $bloodGroup Blood Needed in $locationStr!"
        }

        val content = "$patientName at $hospital needs $unitsNeeded ${if (unitsNeeded == 1) "unit" else "units"} urgently."

        val builder = NotificationCompat.Builder(context, CHANNEL_EMERGENCY_ID)
            .setSmallIcon(R.drawable.ic_blood_drop)
            .setContentTitle(title)
            .setContentText(content)
            .setStyle(NotificationCompat.BigTextStyle().bigText("$content\nTap to view details, track donors, and respond immediately."))
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setColor(Color.parseColor("#C62828"))
            .setAutoCancel(true)
            .setContentIntent(contentPendingIntent)
            .setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION))

        if (contactPhone.isNotBlank()) {
            val callIntent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${contactPhone.trim()}"))
            val callPendingIntent = PendingIntent.getActivity(
                context,
                102,
                callIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(R.drawable.ic_call, "Call Contact", callPendingIntent)
        }

        builder.addAction(R.drawable.ic_nav_emergency, "View SOS Details", contentPendingIntent)

        try {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            val notifId = if (!requestId.isNullOrBlank()) ("sos_$requestId").hashCode() else 1001
            manager?.notify(notifId, builder.build())
        } catch (t: Throwable) {
            t.printStackTrace()
        }
    }

    fun showTrackingNotification(
        context: Context,
        donorName: String,
        hospital: String,
        emergencyId: String
    ) {
        createNotificationChannels(context)

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra("emergency_id", emergencyId)
            data = Uri.parse("lifeshare://track?id=$emergencyId")
        }

        val pendingIntent = PendingIntent.getActivity(
            context,
            ("track_$emergencyId").hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_EMERGENCY_ID)
            .setSmallIcon(R.drawable.ic_blood_drop)
            .setContentTitle("Donor en Route: $donorName")
            .setContentText("$donorName is travelling to $hospital. Tap to track live GPS.")
            .setStyle(NotificationCompat.BigTextStyle().bigText("$donorName has accepted the request and is en route to $hospital. Tap to open real-time live navigation."))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setColor(Color.parseColor("#1B5E20"))
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        manager?.notify(("track_$emergencyId").hashCode(), builder.build())
    }

    fun showChatNotification(
        context: Context,
        senderName: String,
        message: String,
        emergencyId: String
    ) {
        createNotificationChannels(context)

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra("emergency_id", emergencyId)
            data = Uri.parse("lifeshare://chat?id=$emergencyId")
        }

        val pendingIntent = PendingIntent.getActivity(
            context,
            ("chat_$emergencyId").hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_CHAT_ID)
            .setSmallIcon(R.drawable.ic_chat_bubble)
            .setContentTitle("Message from $senderName")
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText("$senderName: $message"))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setColor(Color.parseColor("#1976D2"))
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        manager?.notify(("chat_$emergencyId").hashCode(), builder.build())
    }

    fun markEmergencyAsSeen(context: Context, requestId: String?) {
        if (requestId.isNullOrBlank()) return
        try {
            val sp = context.getSharedPreferences(PREF_NOTIFICATIONS, Context.MODE_PRIVATE)
            val seenIds = HashSet(sp.getStringSet(KEY_SEEN_SOS_IDS, emptySet()) ?: emptySet())
            seenIds.add(requestId)
            sp.edit().putStringSet(KEY_SEEN_SOS_IDS, seenIds).apply()
        } catch (t: Throwable) {
            t.printStackTrace()
        }
    }

    fun checkAndNotifyNewEmergencies(
        context: Context,
        requests: List<EmergencyRequest>,
        currentUser: UserProfile?
    ) {
        if (requests.isEmpty()) return

        // 1. Guardrail: If user is unavailable or busy, suppress passive emergency alerts
        if (currentUser != null) {
            if (!currentUser.isAvailable || currentUser.availabilityStatus == "BUSY") {
                return
            }
        }

        val sp = context.getSharedPreferences(PREF_NOTIFICATIONS, Context.MODE_PRIVATE)
        val seenIds = HashSet(sp.getStringSet(KEY_SEEN_SOS_IDS, emptySet()) ?: emptySet())
        var hasNew = false

        val userId = currentUser?.id.orEmpty().trim()
        val userCity = currentUser?.location.orEmpty().trim()
        val userEmail = currentUser?.email.orEmpty().trim()
        val userMobile = currentUser?.mobileNumber.orEmpty().replace("+91", "").replace(" ", "").trim()
        val userBlood = currentUser?.bloodGroup.orEmpty().trim()

        for (req in requests) {
            if (req.id.isBlank()) continue

            if (!seenIds.contains(req.id)) {
                seenIds.add(req.id)
                hasNew = true

                // Robust Multi-Factor Self-Exclusion Check
                val contactNum = req.contactNumber.replace("+91", "").replace(" ", "").trim()
                val reqPostedBy = req.postedBy.trim()

                val isSelf = (userId.isNotBlank() && userId.equals(reqPostedBy, ignoreCase = true)) ||
                        (userEmail.isNotBlank() && userEmail.equals(reqPostedBy, ignoreCase = true)) ||
                        (userMobile.isNotBlank() && contactNum.isNotBlank() && (userMobile.endsWith(contactNum) || contactNum.endsWith(userMobile)))

                if (!isSelf) {
                    val reqCity = req.city
                    val reqHospital = req.hospital
                    val reqBlood = req.bloodGroup

                    // Location / Area Matching: matches user's city or hospital name includes city
                    val matchesArea = userCity.isBlank() ||
                            reqCity.isBlank() ||
                            reqCity.equals(userCity, ignoreCase = true) ||
                            reqHospital.contains(userCity, ignoreCase = true)

                    // Blood Compatibility Check
                    val isCompatible = isBloodCompatible(userBlood, reqBlood)
                    val isDirectMatch = userBlood.isNotBlank() && userBlood.equals(reqBlood, ignoreCase = true)

                    if (matchesArea && isCompatible) {
                        showEmergencySosNotification(
                            context = context,
                            patientName = req.patientName,
                            hospital = req.hospital,
                            city = req.city,
                            bloodGroup = req.bloodGroup,
                            unitsNeeded = req.unitsRequired,
                            contactPhone = req.contactNumber,
                            isDirectBloodMatch = isDirectMatch,
                            requestId = req.id
                        )
                    }
                }
            }
        }

        if (hasNew) {
            sp.edit().putStringSet(KEY_SEEN_SOS_IDS, seenIds).apply()
        }
    }

    /**
     * Shows a high-priority local notification carrying a server-generated 6-digit OTP
     * when running without live SMS/SMTP gateways configured.
     */
    fun showLocalOtpNotification(
        context: Context,
        otpCode: String,
        purpose: String = "Password Reset"
    ) {
        if (otpCode.isBlank()) return
        createNotificationChannels(context)
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

        val notification = NotificationCompat.Builder(context, CHANNEL_CHAT_ID)
            .setSmallIcon(R.drawable.ic_blood_drop)
            .setContentTitle("LifeShare $purpose Code")
            .setContentText("Your verification OTP is $otpCode (valid for 10 minutes)")
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText("Your LifeShare verification OTP is $otpCode. Valid for 10 minutes. Do not share this code.")
            )
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()

        manager.notify(9100 + (otpCode.hashCode() and 0xFF), notification)
    }
}
