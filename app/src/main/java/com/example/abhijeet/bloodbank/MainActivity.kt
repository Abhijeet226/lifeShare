package com.example.abhijeet.bloodbank

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import com.example.abhijeet.bloodbank.data.repository.ApiRepository
import com.example.abhijeet.bloodbank.data.repository.BiometricHelper
import com.example.abhijeet.bloodbank.data.repository.DataManager
import com.example.abhijeet.bloodbank.ui.navigation.LifeShareNavHost
import com.example.abhijeet.bloodbank.ui.navigation.Screen
import com.example.abhijeet.bloodbank.ui.theme.LifeShareTheme
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.launch

class MainActivity : FragmentActivity() {

    private var activeNavController: NavHostController? = null
    private var isNetworkAvailableState = mutableStateOf(true)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        // Initialize 4 high-priority notification channels
        NotificationHelper.createNotificationChannels(this)

        // Register Network Connectivity Callback
        registerNetworkCallback()

        // Fetch FCM Device Token proactively
        fetchAndRegisterFcmToken()

        setContent {
            val dataManager = remember { DataManager.getInstance(this) }
            val themePref by dataManager.darkModePreferenceFlow.collectAsState(initial = dataManager.darkModePreference)
            val dynamicColorEnabled by dataManager.isDynamicColorEnabledFlow.collectAsState(initial = dataManager.isDynamicColorEnabled)
            val isSystemDark = isSystemInDarkTheme()
            val isDark = when (themePref) {
                "DARK", "AMOLED" -> true
                "LIGHT" -> false
                else -> isSystemDark
            }
            val isAmoled = themePref == "AMOLED"

            val isOnline by isNetworkAvailableState
            val navController = rememberNavController()
            activeNavController = navController

            // Biometric App Lock Gate (cold launch when logged in & enabled)
            var isAppUnlocked by remember { mutableStateOf(true) }
            LaunchedEffect(Unit) {
                dataManager.awaitInitialized()
                val shouldLock = dataManager.isLoggedIn &&
                    dataManager.isBiometricEnabled &&
                    BiometricHelper.isBiometricAvailable(this@MainActivity)
                if (shouldLock) {
                    isAppUnlocked = false
                    BiometricHelper.authenticate(
                        activity = this@MainActivity,
                        onSuccess = { isAppUnlocked = true },
                        onError = { /* Stay locked; user can tap Unlock */ }
                    )
                }
            }

            // Request Core Runtime Permissions (Location & Notifications on startup)
            val permissionsLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestMultiplePermissions()
            ) { permissionsMap ->
                permissionsMap.forEach { (perm, isGranted) ->
                    Log.d("LifeShareAuth", "Permission $perm granted: $isGranted")
                }
            }

            LaunchedEffect(Unit) {
                val neededPermissions = mutableListOf<String>()

                val hasFineLocation = ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                val hasCoarseLocation = ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
                if (!hasFineLocation && !hasCoarseLocation) {
                    neededPermissions.add(Manifest.permission.ACCESS_FINE_LOCATION)
                    neededPermissions.add(Manifest.permission.ACCESS_COARSE_LOCATION)
                }

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    val hasPostNotifications = ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
                    if (!hasPostNotifications) {
                        neededPermissions.add(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }

                if (neededPermissions.isNotEmpty()) {
                    permissionsLauncher.launch(neededPermissions.toTypedArray())
                }

                // Handle intent deep linking on cold start
                handleNotificationIntent(intent, navController)
            }

            LifeShareTheme(
                darkTheme = isDark,
                dynamicColor = dynamicColorEnabled,
                amoledMode = isAmoled
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    // Global Offline Banner (Material You pill strictly below status bar)
                    AnimatedVisibility(
                        visible = !isOnline,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.background)
                                .statusBarsPadding()
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Surface(
                                color = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                                shape = CircleShape
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        Icons.Default.CloudOff,
                                        contentDescription = null,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Offline • Showing cached data",
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }

                    Box(modifier = Modifier.weight(1f)) {
                        if (isAppUnlocked) {
                            LifeShareNavHost(navController = navController)
                        } else {
                            Surface(
                                color = MaterialTheme.colorScheme.background,
                                modifier = Modifier.fillMaxSize()
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxSize().padding(32.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                                        modifier = Modifier.size(72.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                Icons.Outlined.Lock,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(34.dp)
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(18.dp))
                                    Text(
                                        text = "LifeShare is locked",
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onBackground
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = "Use your fingerprint, face, or screen lock to continue.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(modifier = Modifier.height(24.dp))
                                    Button(
                                        onClick = {
                                            BiometricHelper.authenticate(
                                                activity = this@MainActivity,
                                                onSuccess = { isAppUnlocked = true },
                                                onError = {}
                                            )
                                        },
                                        shape = RoundedCornerShape(14.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                                        modifier = Modifier.height(48.dp)
                                    ) {
                                        Text("Unlock", fontWeight = FontWeight.Bold, color = Color.White, modifier = Modifier.padding(horizontal = 20.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        activeNavController?.let { nc ->
            handleNotificationIntent(intent, nc)
        }
    }

    private fun handleNotificationIntent(intent: Intent?, navController: NavHostController) {
        if (intent == null) return
        val emergencyId = intent.getStringExtra("emergency_id") ?: intent.getStringExtra("requestId")
        val certificateId = intent.getStringExtra("certificate_id") ?: intent.getStringExtra("certificateId")
        val dataUri = intent.data

        if (!emergencyId.isNullOrBlank()) {
            val isTracking = intent.getBooleanExtra("is_tracking", false) || dataUri?.toString()?.contains("track") == true
            val isChat = intent.getBooleanExtra("is_chat", false) || dataUri?.toString()?.contains("chat") == true

            if (isTracking) {
                navController.navigate(Screen.LiveDonorTracking.createRoute(emergencyId))
            } else if (isChat) {
                navController.navigate(Screen.EmergencyChat.createRoute(emergencyId))
            } else {
                navController.navigate(Screen.EmergencyDetail.createRoute(emergencyId))
            }
        } else if (!certificateId.isNullOrBlank()) {
            navController.navigate(Screen.DonationCertificate.createRoute(certificateId))
        } else if (dataUri != null) {
            val uriStr = dataUri.toString()
            if (uriStr.contains("coordinator")) {
                navController.navigate(Screen.CoordinatorVerification.route)
            } else if (uriStr.contains("history")) {
                navController.navigate(Screen.DonationHistory.route)
            } else if (uriStr.contains("notifications")) {
                navController.navigate(Screen.NotificationCenter.route)
            }
        }
    }

    private fun registerNetworkCallback() {
        val connectivityManager = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        val networkRequest = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()

        val activeNetwork = connectivityManager.activeNetwork
        val caps = connectivityManager.getNetworkCapabilities(activeNetwork)
        isNetworkAvailableState.value = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true

        connectivityManager.registerNetworkCallback(networkRequest, object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                runOnUiThread { isNetworkAvailableState.value = true }
            }

            override fun onLost(network: Network) {
                runOnUiThread { isNetworkAvailableState.value = false }
            }
        })
    }

    private fun fetchAndRegisterFcmToken() {
        try {
            FirebaseMessaging.getInstance().token.addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    val token = task.result
                    Log.d("LifeShareFCM", "Proactive FCM Registration Token: $token")
                    val dataManager = DataManager.getInstance(this)
                    dataManager.fcmToken = token

                    lifecycleScope.launch {
                        val authToken = dataManager.authToken
                        if (dataManager.isLoggedIn && !authToken.isNullOrBlank()) {
                            val api = ApiRepository.getInstance()
                            api.tokenProvider = { authToken }
                            api.registerDeviceToken(token)
                        }
                    }
                } else {
                    Log.w("LifeShareFCM", "Fetching FCM registration token failed", task.exception)
                }
            }
        } catch (e: Exception) {
            Log.w("LifeShareFCM", "Firebase unavailable or not configured", e)
        }
    }
}
