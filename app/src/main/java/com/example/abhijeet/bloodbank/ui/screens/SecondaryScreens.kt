package com.example.abhijeet.bloodbank.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.abhijeet.bloodbank.data.model.InAppNotification
import com.example.abhijeet.bloodbank.data.model.NetworkResult
import com.example.abhijeet.bloodbank.data.model.UserProfile
import com.example.abhijeet.bloodbank.data.repository.ApiRepository
import com.example.abhijeet.bloodbank.data.repository.DataManager
import com.example.abhijeet.bloodbank.ui.theme.*
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationCenterScreen(
    onNavigateBack: () -> Unit,
    onNavigateToEmergency: (String) -> Unit = {},
    onNavigateToTracking: (String) -> Unit = {},
    onNavigateToChat: (String) -> Unit = {},
    onNavigateToCertificate: (String) -> Unit = {},
    onNavigateToHistory: () -> Unit = {},
    onNavigateToCoordinator: () -> Unit = {}
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val apiRepo = remember { ApiRepository.getInstance() }

    var selectedChannel by remember { mutableStateOf("ALL") }
    var notifications by remember { mutableStateOf<List<InAppNotification>>(emptyList()) }
    var isLoading by remember { mutableStateOf(false) }

    fun loadNotifications() {
        isLoading = true
        coroutineScope.launch {
            when (val res = apiRepo.getNotifications(if (selectedChannel == "ALL") null else selectedChannel)) {
                is NetworkResult.Success -> {
                    notifications = res.data
                    isLoading = false
                }
                else -> {
                    isLoading = false
                }
            }
        }
    }

    fun markAllRead() {
        coroutineScope.launch {
            apiRepo.markAllNotificationsRead(if (selectedChannel == "ALL") null else selectedChannel)
            loadNotifications()
        }
    }

    fun clearAll() {
        coroutineScope.launch {
            apiRepo.clearAllNotifications(if (selectedChannel == "ALL") null else selectedChannel)
            loadNotifications()
        }
    }

    fun deleteSingle(id: String) {
        coroutineScope.launch {
            apiRepo.deleteNotification(id)
            notifications = notifications.filter { it.id != id }
        }
    }

    LaunchedEffect(selectedChannel) {
        loadNotifications()
    }

    Scaffold(
        topBar = {
            Surface(
                color = MaterialTheme.colorScheme.background,
                modifier = Modifier.fillMaxWidth().statusBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onNavigateBack, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Notification Center", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { markAllRead() }, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Default.DoneAll, contentDescription = "Mark All Read", tint = MaterialTheme.colorScheme.primary)
                        }
                        IconButton(onClick = { clearAll() }, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Default.DeleteSweep, contentDescription = "Clear All")
                        }
                    }
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            // Category Filter Chips
            LazyRow(
                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val channels = listOf("ALL", "EMERGENCY", "CHAT", "CERTIFICATES", "GENERAL")
                items(channels) { ch ->
                    FilterChip(
                        selected = selectedChannel == ch,
                        onClick = { selectedChannel = ch },
                        label = { Text(ch) },
                        shape = RoundedCornerShape(12.dp)
                    )
                }
            }

            if (isLoading) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = BrandCrimson)
                }
            } else if (notifications.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Outlined.NotificationsOff, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(56.dp))
                        Spacer(modifier = Modifier.height(16.dp))
                        Text("All Caught Up!", fontWeight = FontWeight.Bold)
                        Text("You have no notifications in this channel.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
                    }
                }
            } else {
                // Group notifications by emergency ID or sender to prevent spam
                val groupedList = remember(notifications) {
                    val map = linkedMapOf<String, MutableList<InAppNotification>>()
                    notifications.forEach { notif ->
                        val groupKey = notif.requestId?.ifBlank { null }
                            ?: notif.emergencyId?.ifBlank { null }
                            ?: notif.data?.requestId?.ifBlank { null }
                            ?: notif.data?.emergencyId?.ifBlank { null }
                            ?: notif.id
                        map.getOrPut(groupKey) { mutableListOf() }.add(notif)
                    }
                    map.values.toList()
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(vertical = 8.dp)
                ) {
                    items(groupedList, key = { it.first().id }) { groupItems ->
                        val notif = groupItems.first()
                        val hasMultiple = groupItems.size > 1
                        var isExpanded by remember { mutableStateOf(false) }

                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    // 1. Mark as read on backend
                                    groupItems.filter { !it.isRead }.forEach { unreadItem ->
                                        coroutineScope.launch {
                                            apiRepo.markNotificationRead(unreadItem.id)
                                        }
                                    }
                                    notifications = notifications.map { n ->
                                        if (groupItems.any { it.id == n.id }) n.copy(isRead = true) else n
                                    }

                                    val type = notif.type.uppercase()
                                    val channel = notif.channel.uppercase()
                                    val reqId = notif.requestId?.ifBlank { null }
                                        ?: notif.emergencyId?.ifBlank { null }
                                        ?: notif.data?.requestId?.ifBlank { null }
                                        ?: notif.data?.emergencyId?.ifBlank { null }
                                    val certId = notif.certificateId?.ifBlank { null }
                                        ?: notif.data?.certificateId?.ifBlank { null }

                                    if (type == "DONOR_ACCEPTED" || type == "DONOR_TRAVELLING" || type == "DONOR_ARRIVED" || notif.status == "TRAVELLING" || notif.status == "ACCEPTED") {
                                        if (!reqId.isNullOrBlank()) {
                                            onNavigateToTracking(reqId)
                                        } else {
                                            onNavigateToEmergency(reqId.orEmpty())
                                        }
                                    } else if (channel == "CHAT" || type == "CHAT_MESSAGE" || notif.data?.chatRoomId != null) {
                                        if (!reqId.isNullOrBlank()) {
                                            onNavigateToChat(reqId)
                                        }
                                    } else if (channel == "CERTIFICATES" || type == "DONATION_VERIFIED" || type == "CERTIFICATE_ISSUED") {
                                        if (!certId.isNullOrBlank()) {
                                            onNavigateToCertificate(certId)
                                        } else {
                                            onNavigateToHistory()
                                        }
                                    } else if (type == "COORDINATOR_ALERT" || type == "DONOR_REACHED") {
                                        onNavigateToCoordinator()
                                    } else if (channel == "EMERGENCY" || type == "EMERGENCY_REQUEST" || !reqId.isNullOrBlank()) {
                                        if (!reqId.isNullOrBlank()) {
                                            onNavigateToEmergency(reqId)
                                        }
                                    } else if (notif.actionUrl.isNotBlank()) {
                                        try {
                                            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(notif.actionUrl))
                                            context.startActivity(intent)
                                        } catch (e: Exception) {}
                                    }
                                },
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = if (groupItems.all { it.isRead }) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceVariant
                            ),
                            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Surface(
                                        modifier = Modifier.size(40.dp),
                                        shape = CircleShape,
                                        color = when (notif.channel) {
                                            "EMERGENCY" -> BrandCrimson.copy(alpha = 0.15f)
                                            "CERTIFICATES" -> StatusAvailable.copy(alpha = 0.15f)
                                            else -> MaterialTheme.colorScheme.primaryContainer
                                        }
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                when (notif.channel) {
                                                    "EMERGENCY" -> Icons.Default.Emergency
                                                    "CERTIFICATES" -> Icons.Default.Verified
                                                    "CHAT" -> Icons.AutoMirrored.Filled.Chat
                                                    else -> Icons.Default.Notifications
                                                },
                                                contentDescription = null,
                                                tint = when (notif.channel) {
                                                    "EMERGENCY" -> BrandCrimson
                                                    "CERTIFICATES" -> StatusAvailable
                                                    else -> MaterialTheme.colorScheme.primary
                                                }
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(14.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(notif.title, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f, fill = false))
                                            if (hasMultiple) {
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Surface(
                                                    shape = RoundedCornerShape(8.dp),
                                                    color = BrandCrimson.copy(alpha = 0.15f)
                                                ) {
                                                    Text(
                                                        text = "${groupItems.size} updates",
                                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 10.sp),
                                                        color = BrandCrimson,
                                                        maxLines = 1,
                                                        softWrap = false,
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                    )
                                                }
                                            }
                                        }
                                        Text(notif.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    if (hasMultiple) {
                                        IconButton(onClick = { isExpanded = !isExpanded }) {
                                            Icon(
                                                if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                                contentDescription = "Expand updates",
                                                tint = MaterialTheme.colorScheme.outline
                                            )
                                        }
                                    } else {
                                        IconButton(onClick = { deleteSingle(notif.id) }) {
                                            Icon(Icons.Default.Close, contentDescription = "Delete", tint = MaterialTheme.colorScheme.outline, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }

                                if (hasMultiple && isExpanded) {
                                    Spacer(modifier = Modifier.height(10.dp))
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        groupItems.drop(1).forEach { subItem ->
                                            Row(
                                                modifier = Modifier.fillMaxWidth().padding(start = 12.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(Icons.Default.SubdirectoryArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.outline, modifier = Modifier.size(14.dp))
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(subItem.title, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold))
                                                    Text(subItem.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                }
                                                IconButton(onClick = { deleteSingle(subItem.id) }) {
                                                    Icon(Icons.Default.Close, contentDescription = "Delete", tint = MaterialTheme.colorScheme.outline, modifier = Modifier.size(14.dp))
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingScreen(
    onNavigateBack: () -> Unit,
    onNavigateToUpdatePassword: () -> Unit = {}
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val dataManager = remember { DataManager.getInstance(context) }
    val apiRepo = remember { ApiRepository.getInstance() }

    var currentUser by remember { mutableStateOf(dataManager.getCurrentUser()) }
    var biometricEnabled by remember { mutableStateOf(dataManager.isBiometricEnabled) }
    var locationSharingEnabled by remember { mutableStateOf(dataManager.isLocationSharingEnabled) }
    var hideMobileNumber by remember { mutableStateOf(currentUser?.hideMobileNumber ?: false) }
    var hospitalOnlyVisibility by remember { mutableStateOf(currentUser?.hospitalOnlyVisibility ?: false) }
    var darkModePref by remember { mutableStateOf(dataManager.darkModePreference) }
    var dynamicColorEnabled by remember { mutableStateOf(dataManager.isDynamicColorEnabled) }

    var showServerUrlDialog by remember { mutableStateOf(false) }
    var serverUrlInput by remember { mutableStateOf(apiRepo.baseUrl) }
    var healthPingStatus by remember { mutableStateOf<String?>(null) }
    var isPinging by remember { mutableStateOf(false) }

    var showGpsEnableDialog by remember { mutableStateOf(false) }
    var showClearCacheDialog by remember { mutableStateOf(false) }
    var advancedExpanded by remember { mutableStateOf(false) }

    fun syncPrivacyUpdate(updated: UserProfile, successMsg: String, onFailure: () -> Unit) {
        currentUser = updated
        dataManager.saveCurrentUser(updated)
        coroutineScope.launch {
            when (val res = apiRepo.updateProfile(updated)) {
                is NetworkResult.Success -> {
                    currentUser = res.data
                    dataManager.saveCurrentUser(res.data)
                }
                is NetworkResult.Error -> {
                    onFailure()
                    Toast.makeText(context, "Could not save setting: ${res.message}", Toast.LENGTH_SHORT).show()
                }
                is NetworkResult.Loading -> {}
            }
        }
    }

    @Composable
    fun SettingsSectionLabel(title: String) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
            letterSpacing = 0.8.sp,
            modifier = Modifier.padding(start = 6.dp, top = 4.dp, bottom = 6.dp)
        )
    }

    @Composable
    fun SettingsRowDivider() {
        HorizontalDivider(
            modifier = Modifier.padding(horizontal = 16.dp),
            thickness = 0.5.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
        )
    }

    @Composable
    fun SettingsIconBadge(
        icon: androidx.compose.ui.graphics.vector.ImageVector,
        tint: Color = BrandCrimson,
        container: Color = tint.copy(alpha = 0.12f)
    ) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = container,
            modifier = Modifier.size(36.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
            }
        }
    }

    Scaffold(
        topBar = {
            Surface(
                color = MaterialTheme.colorScheme.background,
                modifier = Modifier.fillMaxWidth().statusBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onNavigateBack, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Settings & Privacy",
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            // 1. ACCOUNT & SECURITY
            SettingsSectionLabel("ACCOUNT & SECURITY")
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onNavigateToUpdatePassword() }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SettingsIconBadge(Icons.Default.LockReset, tint = BrandCrimson)
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Change Password & Credentials", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                            Text("Update login password & security credentials", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Icon(Icons.AutoMirrored.Filled.ArrowForwardIos, contentDescription = null, tint = MaterialTheme.colorScheme.outline, modifier = Modifier.size(14.dp))
                    }

                    SettingsRowDivider()

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SettingsIconBadge(Icons.Default.Fingerprint, tint = BrandCrimson)
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Biometric Authentication", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                            Text("Unlock LifeShare with Fingerprint / Face", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        com.example.abhijeet.bloodbank.ui.components.LifeShareSwitch(
                            checked = biometricEnabled,
                            onCheckedChange = { enabled ->
                                if (!com.example.abhijeet.bloodbank.data.repository.BiometricHelper.isBiometricAvailable(context)) {
                                    Toast.makeText(context, "Biometric hardware is not available or not enrolled on this device", Toast.LENGTH_LONG).show()
                                    return@LifeShareSwitch
                                }
                                val activity = context as? androidx.fragment.app.FragmentActivity
                                if (activity != null) {
                                    com.example.abhijeet.bloodbank.data.repository.BiometricHelper.authenticate(
                                        activity = activity,
                                        title = if (enabled) "Enable Biometric Security" else "Disable Biometric Security",
                                        subtitle = "Confirm your biometric identity",
                                        onSuccess = {
                                            biometricEnabled = enabled
                                            dataManager.isBiometricEnabled = enabled
                                        },
                                        onError = { err ->
                                            Toast.makeText(context, "Authentication failed: $err", Toast.LENGTH_SHORT).show()
                                        }
                                    )
                                }
                            }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // 2. PRIVACY & LOCATION
            SettingsSectionLabel("PRIVACY & LOCATION")
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SettingsIconBadge(Icons.Default.MyLocation, tint = StatusAvailable)
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Live GPS Location Sharing", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                            Text("Enable nearest donor dispatch in emergencies", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        com.example.abhijeet.bloodbank.ui.components.LifeShareSwitch(
                            checked = locationSharingEnabled,
                            onCheckedChange = { enabled ->
                                if (enabled) {
                                    val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as? android.location.LocationManager
                                    val isGpsActive = locationManager?.isProviderEnabled(android.location.LocationManager.GPS_PROVIDER) == true ||
                                            locationManager?.isProviderEnabled(android.location.LocationManager.NETWORK_PROVIDER) == true

                                    if (!isGpsActive) {
                                        showGpsEnableDialog = true
                                    } else {
                                        locationSharingEnabled = true
                                        dataManager.isLocationSharingEnabled = true
                                        coroutineScope.launch {
                                            val loc = com.example.abhijeet.bloodbank.data.repository.LocationHelper.getCurrentLocation(context)
                                            loc?.let { l ->
                                                apiRepo.updateLocation(l.first, l.second)
                                            }
                                        }
                                    }
                                } else {
                                    locationSharingEnabled = false
                                    dataManager.isLocationSharingEnabled = false
                                }
                            }
                        )
                    }

                    SettingsRowDivider()

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SettingsIconBadge(Icons.Default.VisibilityOff, tint = Color(0xFF1976D2))
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Hide Mobile Number", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                            Text("Keep your phone number hidden in public donor search", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        com.example.abhijeet.bloodbank.ui.components.LifeShareSwitch(
                            checked = hideMobileNumber,
                            onCheckedChange = { enabled ->
                                val base = currentUser ?: return@LifeShareSwitch
                                val prev = hideMobileNumber
                                hideMobileNumber = enabled
                                syncPrivacyUpdate(
                                    updated = base.copy(hideMobileNumber = enabled),
                                    successMsg = "",
                                    onFailure = { hideMobileNumber = prev }
                                )
                            }
                        )
                    }

                    SettingsRowDivider()

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SettingsIconBadge(Icons.Default.LocalHospital, tint = Color(0xFF7B1FA2))
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Hospital-Only Visibility", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                            Text("Only verified hospital coordinators can see your profile", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        com.example.abhijeet.bloodbank.ui.components.LifeShareSwitch(
                            checked = hospitalOnlyVisibility,
                            onCheckedChange = { enabled ->
                                val base = currentUser ?: return@LifeShareSwitch
                                val prev = hospitalOnlyVisibility
                                hospitalOnlyVisibility = enabled
                                syncPrivacyUpdate(
                                    updated = base.copy(hospitalOnlyVisibility = enabled),
                                    successMsg = "",
                                    onFailure = { hospitalOnlyVisibility = prev }
                                )
                            }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // 3. NOTIFICATIONS
            SettingsSectionLabel("NOTIFICATIONS")
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            try {
                                val intent = Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                    putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName)
                                }
                                context.startActivity(intent)
                            } catch (e: Exception) {
                                Toast.makeText(context, "Could not open notification settings", Toast.LENGTH_SHORT).show()
                            }
                        }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SettingsIconBadge(Icons.Default.NotificationsActive, tint = Color(0xFFE65100))
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Alert & SOS Notification Channels", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                        Text("Customize sounds, vibration & priority for emergencies", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Icon(Icons.AutoMirrored.Filled.ArrowForwardIos, contentDescription = null, tint = MaterialTheme.colorScheme.outline, modifier = Modifier.size(14.dp))
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // 4. APPEARANCE
            SettingsSectionLabel("APPEARANCE")
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SettingsIconBadge(Icons.Default.Palette, tint = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text("Theme Mode", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                            Text("Choose light, dark, or battery-saving AMOLED", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    val themeOptions = listOf("SYSTEM" to "System", "LIGHT" to "Light", "DARK" to "Dark", "AMOLED" to "AMOLED")
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        themeOptions.forEachIndexed { index, (key, label) ->
                            SegmentedButton(
                                selected = darkModePref == key,
                                onClick = {
                                    darkModePref = key
                                    dataManager.darkModePreference = key
                                },
                                shape = SegmentedButtonDefaults.itemShape(index = index, count = themeOptions.size),
                                icon = {},
                                colors = SegmentedButtonDefaults.colors(
                                    activeContainerColor = heroBlushContainerColor(),
                                    activeContentColor = BrandCrimson,
                                    activeBorderColor = heroBlushBorderColor(),
                                    inactiveContainerColor = Color.Transparent,
                                    inactiveContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    inactiveBorderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                                )
                            ) {
                                Text(
                                    text = label,
                                    fontSize = 12.sp,
                                    fontWeight = if (darkModePref == key) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        Spacer(modifier = Modifier.height(12.dp))
                        HorizontalDivider(
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SettingsIconBadge(Icons.Default.ColorLens, tint = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Material You Colors", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                                Text("Match app accent colors to your wallpaper", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            com.example.abhijeet.bloodbank.ui.components.LifeShareSwitch(
                                checked = dynamicColorEnabled,
                                onCheckedChange = { enabled ->
                                    dynamicColorEnabled = enabled
                                    dataManager.isDynamicColorEnabled = enabled
                                }
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // 5. STORAGE & DIAGNOSTICS
            SettingsSectionLabel("STORAGE & DIAGNOSTICS")
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                com.example.abhijeet.bloodbank.data.diagnostics.DiagnosticsTracker.shareDiagnosticReport(context)
                            }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SettingsIconBadge(Icons.Default.BugReport, tint = BrandCrimson)
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Export Diagnostic Report", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                            Text("Share system health & crash logs for support", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Icon(Icons.Default.Share, contentDescription = null, tint = MaterialTheme.colorScheme.outline, modifier = Modifier.size(18.dp))
                    }

                    SettingsRowDivider()

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showClearCacheDialog = true }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SettingsIconBadge(Icons.Default.DeleteOutline, tint = Color(0xFFC62828))
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Clear Offline Cache", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                            Text("Remove cached emergencies, blood banks & stats", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Icon(Icons.AutoMirrored.Filled.ArrowForwardIos, contentDescription = null, tint = MaterialTheme.colorScheme.outline, modifier = Modifier.size(14.dp))
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // 6. ADVANCED / DEVELOPER (Collapsed by default)
            SettingsSectionLabel("ADVANCED")
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { advancedExpanded = !advancedExpanded }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SettingsIconBadge(Icons.Default.Dns, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Developer & Server Settings", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                            Text("API endpoint & health diagnostics", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Icon(
                            if (advancedExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.outline
                        )
                    }

                    AnimatedVisibility(
                        visible = advancedExpanded,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        Column {
                            SettingsRowDivider()
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text(
                                    text = "Connected URL: ${apiRepo.baseUrl}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                Button(
                                    onClick = { showServerUrlDialog = true },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                    ),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Icon(Icons.Default.Dns, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Configure Server & Ping Health")
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // 7. ABOUT (Dynamic version from BuildConfig)
            Text(
                text = "LifeShare v${com.example.abhijeet.bloodbank.BuildConfig.VERSION_NAME} (Build ${com.example.abhijeet.bloodbank.BuildConfig.VERSION_CODE})",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(12.dp))
        }

        // Clear Cache Confirmation Dialog
        if (showClearCacheDialog) {
            AlertDialog(
                onDismissRequest = { showClearCacheDialog = false },
                icon = { Icon(Icons.Default.DeleteOutline, contentDescription = null, tint = BrandCrimson) },
                title = { Text("Clear Offline Cache?", fontWeight = FontWeight.Bold) },
                text = {
                    Text("This removes locally cached emergencies, blood banks, camps, cities, and dashboard stats. Fresh data will reload on your next network refresh.")
                },
                confirmButton = {
                    Button(
                        onClick = {
                            showClearCacheDialog = false
                            coroutineScope.launch {
                                dataManager.clearOfflineCache()
                                Toast.makeText(context, "Offline cache cleared", Toast.LENGTH_SHORT).show()
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = BrandCrimson)
                    ) {
                        Text("Clear")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showClearCacheDialog = false }) { Text("Cancel") }
                }
            )
        }

        // Server URL Configuration Dialog
        if (showServerUrlDialog) {
            AlertDialog(
                onDismissRequest = { showServerUrlDialog = false },
                title = { Text("Server Configuration", fontWeight = FontWeight.Bold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = serverUrlInput,
                            onValueChange = { serverUrlInput = it },
                            label = { Text("API Base URL") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp)
                        )

                        healthPingStatus?.let {
                            Text(text = it, style = MaterialTheme.typography.bodySmall, color = StatusAvailable, fontWeight = FontWeight.Bold)
                        }

                        OutlinedButton(
                            onClick = {
                                isPinging = true
                                coroutineScope.launch {
                                    apiRepo.baseUrl = serverUrlInput.trim()
                                    when (val res = apiRepo.checkHealth()) {
                                        is NetworkResult.Success -> healthPingStatus = res.data
                                        is NetworkResult.Error -> healthPingStatus = "Error: ${res.message}"
                                        is NetworkResult.Loading -> {}
                                    }
                                    isPinging = false
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            if (isPinging) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Default.NetworkCheck, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Ping Server Health")
                            }
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            apiRepo.baseUrl = serverUrlInput.trim()
                            showServerUrlDialog = false
                        }
                    ) {
                        Text("Apply")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showServerUrlDialog = false }) { Text("Cancel") }
                }
            )
        }

        // GPS Enable Alert Dialog
        if (showGpsEnableDialog) {
            AlertDialog(
                onDismissRequest = { showGpsEnableDialog = false },
                icon = { Icon(Icons.Default.LocationOff, contentDescription = null, tint = BrandCrimson) },
                title = { Text("Turn On Device Location", fontWeight = FontWeight.Bold) },
                text = {
                    Text("To share live GPS coordinates with emergency responders and nearby hospital centers, please enable Location services in Android Settings.")
                },
                confirmButton = {
                    Button(
                        onClick = {
                            showGpsEnableDialog = false
                            try {
                                context.startActivity(Intent(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                            } catch (e: Exception) {
                                Toast.makeText(context, "Could not open Location settings", Toast.LENGTH_SHORT).show()
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = BrandCrimson)
                    ) {
                        Text("Open Settings")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showGpsEnableDialog = false }) {
                        Text("Cancel")
                    }
                }
            )
        }
    }
}

@Composable
private fun SecondarySectionLabel(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
        letterSpacing = 0.8.sp,
        modifier = Modifier.padding(start = 6.dp, top = 4.dp, bottom = 6.dp)
    )
}

@Composable
private fun SecondaryRowDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 16.dp),
        thickness = 0.5.dp,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
    )
}

@Composable
private fun SecondaryIconBadge(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color = BrandCrimson,
    container: Color = tint.copy(alpha = 0.12f)
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = container,
        modifier = Modifier.size(36.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HealthScreen(
    onNavigateBack: () -> Unit
) {
    Scaffold(
        topBar = {
            Surface(
                color = MaterialTheme.colorScheme.background,
                modifier = Modifier.fillMaxWidth().statusBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onNavigateBack, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Donor Eligibility & Guidelines", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground)
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            SecondarySectionLabel("MANDATORY DONOR CRITERIA")
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Column {
                    val criteria = listOf(
                        "Age requirement: 18 to 65 years old",
                        "Weight requirement: Minimum 45 kg",
                        "Hemoglobin level: Minimum 12.5 g/dL",
                        "Cooldown gap: Minimum 90 days between whole blood donations",
                        "Healthy blood pressure and pulse rate at the time of donation"
                    )
                    criteria.forEachIndexed { idx, item ->
                        EligibilityBullet(item)
                        if (idx < criteria.lastIndex) SecondaryRowDivider()
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            SecondarySectionLabel("PRE & POST DONATION ADVICE")
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Column {
                    val advice = listOf(
                        "Drink 500ml of water or fruit juice before donating",
                        "Have a light, healthy meal within 4 hours before donating",
                        "Avoid strenuous physical exercise or heavy lifting for 24 hours post donation",
                        "Keep the bandage on your arm for at least 4–6 hours"
                    )
                    advice.forEachIndexed { idx, item ->
                        EligibilityBullet(item, tint = MaterialTheme.colorScheme.primary)
                        if (idx < advice.lastIndex) SecondaryRowDivider()
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "Final eligibility is always confirmed by the attending medical officer at the blood bank.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)
            )
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
fun EligibilityBullet(text: String, tint: Color = StatusAvailable) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = tint.copy(alpha = 0.12f),
            modifier = Modifier.size(26.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Default.Check, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FeedbackScreen(
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    var feedbackText by remember { mutableStateOf("") }
    var userRating by remember { mutableStateOf(5) }

    Scaffold(
        topBar = {
            Surface(
                color = MaterialTheme.colorScheme.background,
                modifier = Modifier.fillMaxWidth().statusBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onNavigateBack, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Feedback & Support", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground)
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Surface(
                    shape = CircleShape,
                    color = BrandCrimson.copy(alpha = 0.14f),
                    modifier = Modifier.size(64.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.SupportAgent, contentDescription = null, tint = BrandCrimson, modifier = Modifier.size(32.dp))
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    "We Value Your Feedback",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    "Help us improve voluntary blood coordination across Odisha.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            SecondarySectionLabel("YOUR RATING")
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                    horizontalArrangement = Arrangement.Center
                ) {
                    (1..5).forEach { star ->
                        IconButton(onClick = { userRating = star }) {
                            Icon(
                                if (star <= userRating) Icons.Default.Star else Icons.Default.StarBorder,
                                contentDescription = "Star $star",
                                tint = if (star <= userRating) Color(0xFFD4AF37) else MaterialTheme.colorScheme.outline,
                                modifier = Modifier.size(32.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            SecondarySectionLabel("MESSAGE")
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    OutlinedTextField(
                        value = feedbackText,
                        onValueChange = { feedbackText = it },
                        label = { Text("Your Message or Feature Request") },
                        modifier = Modifier.fillMaxWidth().height(140.dp),
                        shape = RoundedCornerShape(14.dp)
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Button(
                        onClick = {
                            val subject = "LifeShare Android Feedback ($userRating Stars)"
                            val body = """
                                User Rating: $userRating / 5
                                Feedback:
                                $feedbackText

                                --- System Information ---
                                Device: ${Build.MANUFACTURER} ${Build.MODEL}
                                Android OS: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})
                                LifeShare Version: ${com.example.abhijeet.bloodbank.BuildConfig.VERSION_NAME} (Build ${com.example.abhijeet.bloodbank.BuildConfig.VERSION_CODE})
                            """.trimIndent()

                            val intent = Intent(Intent.ACTION_SENDTO).apply {
                                data = Uri.parse("mailto:Abhijeet.pradhan@gmail.com")
                                putExtra(Intent.EXTRA_SUBJECT, subject)
                                putExtra(Intent.EXTRA_TEXT, body)
                            }
                            try {
                                context.startActivity(Intent.createChooser(intent, "Send Feedback via Email"))
                            } catch (e: Exception) {
                                Toast.makeText(context, "No email app found on device", Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier.fillMaxWidth().height(50.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = BrandCrimson)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Submit Feedback", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun AboutInfoRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    label: String,
    value: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SecondaryIconBadge(icon = icon, tint = tint)
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    Scaffold(
        topBar = {
            Surface(
                color = MaterialTheme.colorScheme.background,
                modifier = Modifier.fillMaxWidth().statusBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onNavigateBack, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("About LifeShare", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground)
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
                    modifier = Modifier.size(80.dp)
                ) {
                    Image(
                        painter = painterResource(id = com.example.abhijeet.bloodbank.R.drawable.app_logo),
                        contentDescription = "LifeShare Logo",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    "LifeShare Network",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    "Voluntary Blood Donation & Emergency Coordination Platform for Odisha.",
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 12.dp)
                )
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = "v${com.example.abhijeet.bloodbank.BuildConfig.VERSION_NAME} • Build ${com.example.abhijeet.bloodbank.BuildConfig.VERSION_CODE}",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            SecondarySectionLabel("PLATFORM ARCHITECTURE")
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Column {
                    AboutInfoRow(
                        icon = Icons.Default.Code,
                        tint = BrandCrimson,
                        label = "UI & Language",
                        value = "100% Kotlin • Jetpack Compose & Material 3"
                    )
                    SecondaryRowDivider()
                    AboutInfoRow(
                        icon = Icons.Default.Storage,
                        tint = Color(0xFF1976D2),
                        label = "State & Offline Persistence",
                        value = "Coroutines, StateFlow & Jetpack DataStore"
                    )
                    SecondaryRowDivider()
                    AboutInfoRow(
                        icon = Icons.Default.NotificationsActive,
                        tint = Color(0xFFE65100),
                        label = "Push & Alert Engine",
                        value = "Multi-Channel Firebase Cloud Messaging (FCM)"
                    )
                    SecondaryRowDivider()
                    AboutInfoRow(
                        icon = Icons.Default.VerifiedUser,
                        tint = StatusAvailable,
                        label = "Donation Verification",
                        value = "500m Geofence Lock, 2FA Desk PIN & QR Certificates"
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            SecondarySectionLabel("MISSION & SUPPORT")
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Column {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "Dedicated to connecting voluntary lifesavers, hospitals, and emergency coordinators across Odisha with fast, privacy-first coordination.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    SecondaryRowDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                val intent = Intent(Intent.ACTION_SENDTO).apply {
                                    data = Uri.parse("mailto:Abhijeet.pradhan@gmail.com")
                                    putExtra(Intent.EXTRA_SUBJECT, "LifeShare Support Inquiry")
                                }
                                try {
                                    context.startActivity(Intent.createChooser(intent, "Contact Support"))
                                } catch (e: Exception) {
                                    Toast.makeText(context, "No email app found on device", Toast.LENGTH_SHORT).show()
                                }
                            }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SecondaryIconBadge(Icons.Default.Email, tint = BrandCrimson)
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Contact Support", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            Text("Abhijeet.pradhan@gmail.com", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Icon(Icons.AutoMirrored.Filled.ArrowForwardIos, contentDescription = null, tint = MaterialTheme.colorScheme.outline, modifier = Modifier.size(14.dp))
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = "LifeShare v${com.example.abhijeet.bloodbank.BuildConfig.VERSION_NAME} (Build ${com.example.abhijeet.bloodbank.BuildConfig.VERSION_CODE})",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}
