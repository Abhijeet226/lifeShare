package com.example.abhijeet.bloodbank.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.abhijeet.bloodbank.data.model.InAppNotification
import com.example.abhijeet.bloodbank.data.model.NetworkResult
import com.example.abhijeet.bloodbank.data.repository.ApiRepository
import com.example.abhijeet.bloodbank.data.repository.DataManager
import com.example.abhijeet.bloodbank.ui.theme.BrandCrimson
import com.example.abhijeet.bloodbank.ui.theme.StatusAvailable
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
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth().statusBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onNavigateBack, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", modifier = Modifier.size(20.dp))
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Notification Center", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { markAllRead() }, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Default.DoneAll, contentDescription = "Mark All Read", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                        }
                        IconButton(onClick = { clearAll() }, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Default.DeleteSweep, contentDescription = "Clear All", modifier = Modifier.size(20.dp))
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
                            elevation = CardDefaults.cardElevation(defaultElevation = if (groupItems.all { it.isRead }) 1.dp else 3.dp)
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

    var biometricEnabled by remember { mutableStateOf(dataManager.isBiometricEnabled) }
    var locationSharingEnabled by remember { mutableStateOf(dataManager.isLocationSharingEnabled) }
    var darkModePref by remember { mutableStateOf(dataManager.darkModePreference) }

    var showServerUrlDialog by remember { mutableStateOf(false) }
    var serverUrlInput by remember { mutableStateOf(apiRepo.baseUrl) }
    var healthPingStatus by remember { mutableStateOf<String?>(null) }
    var isPinging by remember { mutableStateOf(false) }

    var showGpsEnableDialog by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth().statusBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onNavigateBack, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", modifier = Modifier.size(20.dp))
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Settings & Privacy",
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleMedium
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
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Security & Privacy Card
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Account Security & Access", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                    Spacer(modifier = Modifier.height(14.dp))

                    // Change Password & Credentials Option
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onNavigateToUpdatePassword() },
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.LockReset, contentDescription = null, tint = BrandCrimson, modifier = Modifier.size(24.dp))
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Change Password & Credentials", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                                Text("Update login password & security credentials", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Icon(Icons.AutoMirrored.Filled.ArrowForwardIos, contentDescription = null, tint = MaterialTheme.colorScheme.outline, modifier = Modifier.size(16.dp))
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Biometric Authentication", fontWeight = FontWeight.SemiBold)
                            Text("Unlock LifeShare with Fingerprint / Face", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(
                            checked = biometricEnabled,
                            onCheckedChange = { enabled ->
                                if (!com.example.abhijeet.bloodbank.data.repository.BiometricHelper.isBiometricAvailable(context)) {
                                    Toast.makeText(context, "Biometric hardware is not available or not enrolled on this device", Toast.LENGTH_LONG).show()
                                    return@Switch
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
                                            Toast.makeText(context, if (enabled) "Biometric Lock enabled" else "Biometric Lock disabled", Toast.LENGTH_SHORT).show()
                                        },
                                        onError = { err ->
                                            Toast.makeText(context, "Authentication failed: $err", Toast.LENGTH_SHORT).show()
                                        }
                                    )
                                }
                            }
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Live GPS Location Sharing", fontWeight = FontWeight.SemiBold)
                            Text("Enable nearest donor dispatch in emergencies", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(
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
                                                Toast.makeText(context, "Live GPS coordinates synchronized", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    }
                                } else {
                                    locationSharingEnabled = false
                                    dataManager.isLocationSharingEnabled = false
                                    Toast.makeText(context, "Location sharing disabled", Toast.LENGTH_SHORT).show()
                                }
                            }
                        )
                    }
                }
            }

            // Theme Appearance Card
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Theme Appearance", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = darkModePref == "SYSTEM",
                            onClick = {
                                darkModePref = "SYSTEM"
                                dataManager.darkModePreference = "SYSTEM"
                            },
                            label = { Text("System") }
                        )
                        FilterChip(
                            selected = darkModePref == "LIGHT",
                            onClick = {
                                darkModePref = "LIGHT"
                                dataManager.darkModePreference = "LIGHT"
                            },
                            label = { Text("Light") }
                        )
                        FilterChip(
                            selected = darkModePref == "DARK",
                            onClick = {
                                darkModePref = "DARK"
                                dataManager.darkModePreference = "DARK"
                            },
                            label = { Text("Dark") }
                        )
                        FilterChip(
                            selected = darkModePref == "AMOLED",
                            onClick = {
                                darkModePref = "AMOLED"
                                dataManager.darkModePreference = "AMOLED"
                            },
                            label = { Text("AMOLED") }
                        )
                    }
                }
            }

            // Backend Server Configuration Card
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Backend Server Connection", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("Connected URL: ${apiRepo.baseUrl}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(modifier = Modifier.height(12.dp))

                    Button(
                        onClick = { showServerUrlDialog = true },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.Dns, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Configure Server & Ping Health")
                    }
                }
            }

            // Enterprise Diagnostics & System Health Card
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            shape = CircleShape,
                            color = BrandCrimson.copy(alpha = 0.12f),
                            modifier = Modifier.size(36.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.BugReport, contentDescription = null, tint = BrandCrimson, modifier = Modifier.size(18.dp))
                            }
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text("Diagnostics & Offline Storage", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                            Text("Healthcare-grade system health & logs", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = {
                                com.example.abhijeet.bloodbank.data.diagnostics.DiagnosticsTracker.shareDiagnosticReport(context)
                            },
                            modifier = Modifier.weight(1f).height(44.dp),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondaryContainer, contentColor = MaterialTheme.colorScheme.onSecondaryContainer)
                        ) {
                            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Export Report", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                        }

                        OutlinedButton(
                            onClick = {
                                coroutineScope.launch {
                                    dataManager.clearOfflineCache()
                                    Toast.makeText(context, "Offline cache cleared", Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = Modifier.weight(1f).height(44.dp),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Default.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Clear Cache", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                        }
                    }
                }
            }

            // App Version Info
            Text(
                text = "LifeShare v3.0 Modern Android • Build 2026.08",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HealthScreen(
    onNavigateBack: () -> Unit
) {
    Scaffold(
        topBar = {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth().statusBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onNavigateBack, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", modifier = Modifier.size(20.dp))
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Donor Eligibility & Guidelines", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(shape = CircleShape, color = BrandCrimson.copy(alpha = 0.15f), modifier = Modifier.size(40.dp)) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.MedicalServices, contentDescription = null, tint = BrandCrimson)
                            }
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Text("Mandatory Donor Criteria", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                    EligibilityBullet("Age requirement: 18 to 65 years old")
                    EligibilityBullet("Weight requirement: Minimum 45 kg")
                    EligibilityBullet("Hemoglobin level: Minimum 12.5 g/dL")
                    EligibilityBullet("Cooldown gap: Minimum 90 days between whole blood donations")
                    EligibilityBullet("Healthy blood pressure and pulse rate at the time of donation")
                }
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.size(40.dp)) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.HealthAndSafety, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Text("Pre & Post Donation Advice", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                    EligibilityBullet("Drink 500ml of water or fruit juice before donating")
                    EligibilityBullet("Have a light, healthy meal within 4 hours before donating")
                    EligibilityBullet("Avoid strenuous physical exercise or heavy lifting for 24 hours post donation")
                    EligibilityBullet("Keep the bandage on your arm for at least 4-6 hours")
                }
            }
        }
    }
}

@Composable
fun EligibilityBullet(text: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Default.Check, contentDescription = null, tint = StatusAvailable, modifier = Modifier.size(16.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium)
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
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth().statusBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onNavigateBack, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", modifier = Modifier.size(20.dp))
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Feedback & Support", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Surface(shape = CircleShape, color = BrandCrimson.copy(alpha = 0.15f), modifier = Modifier.size(60.dp).align(Alignment.CenterHorizontally)) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.SupportAgent, contentDescription = null, tint = BrandCrimson, modifier = Modifier.size(32.dp))
                }
            }

            Text("We Value Your Feedback", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            Text("Help us continuously improve voluntary blood coordination across Odisha.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())

            // Star Rating
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                (1..5).forEach { star ->
                    IconButton(onClick = { userRating = star }) {
                        Icon(
                            if (star <= userRating) Icons.Default.Star else Icons.Default.StarBorder,
                            contentDescription = "Star $star",
                            tint = Color(0xFFD4AF37),
                            modifier = Modifier.size(32.dp)
                        )
                    }
                }
            }

            OutlinedTextField(
                value = feedbackText,
                onValueChange = { feedbackText = it },
                label = { Text("Your Message or Feature Request") },
                modifier = Modifier.fillMaxWidth().height(140.dp),
                shape = RoundedCornerShape(16.dp)
            )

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
                        LifeShare Version: 3.0-Compose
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
                Text("Submit Feedback")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(
    onNavigateBack: () -> Unit
) {
    Scaffold(
        topBar = {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth().statusBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onNavigateBack, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", modifier = Modifier.size(20.dp))
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("About LifeShare", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = BrandCrimson.copy(alpha = 0.15f),
                modifier = Modifier.size(72.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.VolunteerActivism, contentDescription = null, tint = BrandCrimson, modifier = Modifier.size(36.dp))
                }
            }

            Text("LifeShare Network", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold)
            Text(
                "Modernized Voluntary Blood Donation & Emergency Coordination Platform for Odisha.",
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("System & Application Info", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                    HorizontalDivider()
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Architecture", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("Jetpack Compose & Kotlin Coroutines", fontWeight = FontWeight.SemiBold)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("State Management", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("UDF & DataStore Preferences", fontWeight = FontWeight.SemiBold)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Push Engine", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("Multi-Channel Firebase FCM", fontWeight = FontWeight.SemiBold)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Verification", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("2FA Desk PIN & QR Certification", fontWeight = FontWeight.SemiBold)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Version", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("3.0.0 (Release 2026.08)", fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            Text(
                "Dedicated to voluntary lifesavers across all 30 districts of Odisha.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}
