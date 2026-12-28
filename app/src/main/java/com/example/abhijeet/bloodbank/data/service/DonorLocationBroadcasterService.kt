package com.example.abhijeet.bloodbank.data.service

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.location.Location
import android.os.Build
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.example.abhijeet.bloodbank.MainActivity
import com.example.abhijeet.bloodbank.R
import com.example.abhijeet.bloodbank.data.repository.ApiRepository
import com.example.abhijeet.bloodbank.data.repository.DataManager
import com.example.abhijeet.bloodbank.data.repository.LocationHelper
import com.example.abhijeet.bloodbank.data.model.NetworkResult
import com.google.android.gms.location.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class DonorLocationBroadcasterService : Service() {

    private val serviceScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private lateinit var locationCallback: LocationCallback

    private var emergencyId: String = ""
    private var hospitalName: String = "Hospital"
    private var hospitalLat: Double = 0.0
    private var hospitalLng: Double = 0.0
    private var isBroadcasting = false

    companion object {
        private const val TAG = "DonorLocationService"
        const val CHANNEL_ID = "lifeshare_donor_broadcaster"
        const val NOTIFICATION_ID = 2026

        const val ACTION_START = "ACTION_START_BROADCAST"
        const val ACTION_STOP = "ACTION_STOP_BROADCAST"

        const val EXTRA_EMERGENCY_ID = "EXTRA_EMERGENCY_ID"
        const val EXTRA_HOSPITAL_NAME = "EXTRA_HOSPITAL_NAME"
        const val EXTRA_HOSPITAL_LAT = "EXTRA_HOSPITAL_LAT"
        const val EXTRA_HOSPITAL_LNG = "EXTRA_HOSPITAL_LNG"

        fun startBroadcasting(
            context: Context,
            emergencyId: String,
            hospitalName: String,
            hospitalLat: Double,
            hospitalLng: Double
        ) {
            val intent = Intent(context, DonorLocationBroadcasterService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_EMERGENCY_ID, emergencyId)
                putExtra(EXTRA_HOSPITAL_NAME, hospitalName)
                putExtra(EXTRA_HOSPITAL_LAT, hospitalLat)
                putExtra(EXTRA_HOSPITAL_LNG, hospitalLng)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stopBroadcasting(context: Context) {
            val intent = Intent(context, DonorLocationBroadcasterService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)

        locationCallback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                val location = result.lastLocation ?: return
                handleNewLocation(location)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action

        if (action == ACTION_STOP) {
            stopBroadcastingInternal()
            return START_NOT_STICKY
        }

        if (action == ACTION_START) {
            emergencyId = intent.getStringExtra(EXTRA_EMERGENCY_ID).orEmpty()
            hospitalName = intent.getStringExtra(EXTRA_HOSPITAL_NAME) ?: "Hospital"
            hospitalLat = intent.getDoubleExtra(EXTRA_HOSPITAL_LAT, 0.0)
            hospitalLng = intent.getDoubleExtra(EXTRA_HOSPITAL_LNG, 0.0)

            startForegroundInternal()
            startLocationUpdates()
        }

        return START_STICKY
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Live Donor GPS Broadcaster",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Broadcasting live transit location to recipient hospital"
                setShowBadge(false)
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(channel)
        }
    }

    private fun startForegroundInternal() {
        val stopIntent = Intent(this, DonorLocationBroadcasterService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPendingIntent = PendingIntent.getService(
            this,
            201,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("emergency_id", emergencyId)
            putExtra("is_tracking", true)
        }
        val openPendingIntent = PendingIntent.getActivity(
            this,
            202,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_blood_drop)
            .setContentTitle("Broadcasting Live Transit GPS")
            .setContentText("En route to $hospitalName • Tap to view tracking")
            .setColor(Color.parseColor("#C62828"))
            .setOngoing(true)
            .setContentIntent(openPendingIntent)
            .addAction(R.drawable.ic_close, "Stop Transit", stopPendingIntent)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        isBroadcasting = true
    }

    @SuppressLint("MissingPermission")
    private fun startLocationUpdates() {
        val locationRequest = LocationRequest.Builder(
            Priority.PRIORITY_HIGH_ACCURACY,
            12000L // 12 seconds periodic interval
        ).apply {
            setMinUpdateIntervalMillis(8000L)
            setMinUpdateDistanceMeters(10f)
        }.build()

        try {
            fusedLocationClient.requestLocationUpdates(
                locationRequest,
                locationCallback,
                Looper.getMainLooper()
            )
        } catch (e: SecurityException) {
            Log.e(TAG, "Location permission missing", e)
            stopBroadcastingInternal()
        }
    }

    private fun handleNewLocation(location: Location) {
        if (emergencyId.isBlank()) return

        var distKm = 0.0
        var etaMins = 15

        if (hospitalLat != 0.0 && hospitalLng != 0.0) {
            distKm = LocationHelper.calculateDistanceKm(
                location.latitude,
                location.longitude,
                hospitalLat,
                hospitalLng
            )
            etaMins = LocationHelper.estimateEtaMinutes(distKm)
        }

        // Update foreground notification with live ETA
        updateNotificationContent(etaMins, distKm)

        // Post to backend /api/chat/:emergencyId/eta & verify active status
        serviceScope.launch {
            val dataManager = DataManager.getInstance(applicationContext)
            val apiRepo = ApiRepository.getInstance()
            val token = dataManager.authToken
            if (!token.isNullOrBlank()) {
                apiRepo.tokenProvider = { token }

                // Check if emergency was resolved or cancelled by requester
                when (val emRes = apiRepo.getEmergencyDetail(emergencyId)) {
                    is NetworkResult.Success -> {
                        val status = emRes.data.emergency?.status?.uppercase().orEmpty()
                        if (status == "FULFILLED" || status == "CANCELLED" || status == "COMPLETED") {
                            stopSelf()
                            return@launch
                        }
                    }
                    else -> {}
                }

                apiRepo.sendEtaUpdate(
                    emergencyId = emergencyId,
                    etaMinutes = etaMins,
                    lat = location.latitude,
                    lng = location.longitude
                )

                // If within 50 meters of hospital, auto-transition to ARRIVED
                if (distKm in 0.001..0.06) {
                    apiRepo.updateJourneyStatus(emergencyId, "ARRIVED")
                }
            }
        }
    }

    private fun updateNotificationContent(etaMins: Int, distKm: Double) {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

        val stopIntent = Intent(this, DonorLocationBroadcasterService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPendingIntent = PendingIntent.getService(
            this,
            201,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("emergency_id", emergencyId)
            putExtra("is_tracking", true)
        }
        val openPendingIntent = PendingIntent.getActivity(
            this,
            202,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val text = if (distKm > 0.0) {
            "ETA ~$etaMins mins • ${String.format(java.util.Locale.US, "%.1f km", distKm)} to $hospitalName"
        } else {
            "En route to $hospitalName"
        }

        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_blood_drop)
            .setContentTitle("Broadcasting Live Transit GPS")
            .setContentText(text)
            .setColor(Color.parseColor("#C62828"))
            .setOngoing(true)
            .setContentIntent(openPendingIntent)
            .addAction(R.drawable.ic_close, "Stop Transit", stopPendingIntent)
            .build()

        manager.notify(NOTIFICATION_ID, notification)
    }

    private fun stopBroadcastingInternal() {
        if (!isBroadcasting) return
        isBroadcasting = false
        fusedLocationClient.removeLocationUpdates(locationCallback)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        super.onDestroy()
        stopBroadcastingInternal()
        serviceScope.cancel()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
