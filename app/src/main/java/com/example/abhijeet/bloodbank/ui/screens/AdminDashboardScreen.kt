package com.example.abhijeet.bloodbank.ui.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import com.example.abhijeet.bloodbank.ui.components.tonalTextFieldColors
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.abhijeet.bloodbank.data.model.*
import com.example.abhijeet.bloodbank.data.repository.ApiRepository
import com.example.abhijeet.bloodbank.ui.theme.*
import androidx.compose.ui.text.style.TextOverflow
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun AdminDashboardScreen(
    onNavigateBack: () -> Unit,
    showBackButton: Boolean = true,
    onNavigateToEmergencyDetail: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()
    val apiRepo = remember { ApiRepository.getInstance() }
    val dataManager = remember { com.example.abhijeet.bloodbank.data.repository.DataManager.getInstance(context) }
    val currentAdmin = remember { dataManager.getCurrentUser() }
    val snackbarHostState = remember { SnackbarHostState() }

    var selectedTabIndex by remember { mutableStateOf(0) } // 0: Overview, 1: Emergencies, 2: Users, 3: Hospitals & Camps, 4: Audit Logs

    var stats by remember { mutableStateOf(AdminStats()) }
    var emergencies by remember { mutableStateOf<List<EmergencyRequest>>(emptyList()) }
    var users by remember { mutableStateOf<List<AdminUserItem>>(emptyList()) }
    var hospitals by remember { mutableStateOf<List<HospitalModel>>(emptyList()) }
    var auditLogs by remember { mutableStateOf<List<AdminAuditLogItem>>(emptyList()) }

    var emergencyFilter by remember { mutableStateOf("ACTIVE") } // ACTIVE, FULFILLED, CANCELLED, ALL
    var selectedEmergencyIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    val isEmergencySelectMode = selectedTabIndex == 1 && selectedEmergencyIds.isNotEmpty()
    var emergencyToCancelWithReason by remember { mutableStateOf<EmergencyRequest?>(null) }

    var userRoleFilter by remember { mutableStateOf("ALL") }
    var userSearchQuery by remember { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(false) }
    var isRefreshing by remember { mutableStateOf(false) }

    var showAddHospitalDialog by remember { mutableStateOf(false) }
    var editingHospital by remember { mutableStateOf<HospitalModel?>(null) }
    var removingHospital by remember { mutableStateOf<HospitalModel?>(null) }
    var removingHospitalImpact by remember { mutableStateOf<ApiRepository.HospitalImpact?>(null) }
    var isLoadingImpact by remember { mutableStateOf(false) }
    var showAddCampDialog by remember { mutableStateOf(false) }
    var showExportMenu by remember { mutableStateOf(false) }
    var showOnboardCoordinatorDialog by remember { mutableStateOf(false) }
    var selectedUserForAction by remember { mutableStateOf<AdminUserItem?>(null) }

    fun loadAllData(pullRefresh: Boolean = false) {
        if (pullRefresh) isRefreshing = true else isLoading = true
        coroutineScope.launch {
            when (val res = apiRepo.getAdminStats()) {
                is NetworkResult.Success -> stats = res.data
                else -> {}
            }
            when (val emRes = apiRepo.getAdminEmergencies()) {
                is NetworkResult.Success -> emergencies = emRes.data
                else -> {}
            }
            when (val uRes = apiRepo.getAdminUsers(userRoleFilter, userSearchQuery)) {
                is NetworkResult.Success -> users = uRes.data
                else -> {}
            }
            when (val hRes = apiRepo.getAdminHospitals()) {
                is NetworkResult.Success -> hospitals = hRes.data
                else -> {}
            }
            when (val logRes = apiRepo.getAdminAuditLogs()) {
                is NetworkResult.Success -> auditLogs = logRes.data
                else -> {}
            }
            isLoading = false
            isRefreshing = false
        }
    }

    fun handleAdminEmergencyAction(em: EmergencyRequest, resolve: Boolean, reason: String? = null) {
        val backup = emergencies
        emergencies = emergencies.filterNot { it.id == em.id }
        coroutineScope.launch {
            val res = snackbarHostState.showSnackbar(
                message = if (resolve) "Marked ${em.patientName.ifBlank { "SOS" }} fulfilled" else "Cancelled ${em.patientName.ifBlank { "SOS" }}",
                actionLabel = "Undo",
                duration = SnackbarDuration.Short
            )
            if (res == SnackbarResult.ActionPerformed) {
                emergencies = backup
            } else {
                val apiRes = if (resolve) apiRepo.resolveEmergency(em.id) else apiRepo.cancelEmergency(em.id, reason)
                if (apiRes !is NetworkResult.Success) {
                    emergencies = backup
                    snackbarHostState.showSnackbar("Action failed. Please try again.")
                } else {
                    loadAllData(pullRefresh = true)
                }
            }
        }
    }

    fun handleAdminBatchEmergencies(resolve: Boolean) {
        val ids = selectedEmergencyIds
        if (ids.isEmpty()) return
        val backup = emergencies
        emergencies = emergencies.filterNot { it.id in ids }
        selectedEmergencyIds = emptySet()
        coroutineScope.launch {
            val res = snackbarHostState.showSnackbar(
                message = if (resolve) "${ids.size} SOS marked fulfilled" else "${ids.size} SOS cancelled",
                actionLabel = "Undo",
                duration = SnackbarDuration.Short
            )
            if (res == SnackbarResult.ActionPerformed) {
                emergencies = backup
            } else {
                ids.forEach { id ->
                    if (resolve) apiRepo.resolveEmergency(id) else apiRepo.cancelEmergency(id)
                }
                loadAllData(pullRefresh = true)
            }
        }
    }

    fun handleAdminUserSwipe(user: AdminUserItem, suspend: Boolean) {
        if (suspend && (user.id == currentAdmin?.id || user.email.equals(currentAdmin?.email, ignoreCase = true))) {
            coroutineScope.launch { snackbarHostState.showSnackbar("You cannot suspend your own admin account.") }
            return
        }
        val newStatus = if (suspend) "SUSPENDED" else "ACTIVE"
        val backup = users
        users = users.map { if (it.id == user.id) it.copy(accountStatus = newStatus) else it }
        coroutineScope.launch {
            val res = snackbarHostState.showSnackbar(
                message = if (suspend) "Suspended ${user.name}" else "Reactivated ${user.name}",
                actionLabel = "Undo",
                duration = SnackbarDuration.Short
            )
            if (res == SnackbarResult.ActionPerformed) {
                users = backup
            } else {
                val apiRes = apiRepo.updateAdminUserStatus(user.id, newStatus)
                if (apiRes is NetworkResult.Error) {
                    users = backup
                    snackbarHostState.showSnackbar(apiRes.message.ifBlank { "Status update failed." })
                } else if (apiRes !is NetworkResult.Success) {
                    users = backup
                    snackbarHostState.showSnackbar("Status update failed.")
                }
            }
        }
    }

    BackHandler(enabled = isEmergencySelectMode) {
        selectedEmergencyIds = emptySet()
    }
    BackHandler(enabled = !isEmergencySelectMode && selectedTabIndex != 0) {
        selectedTabIndex = 0
    }

    LaunchedEffect(userRoleFilter, userSearchQuery) {
        if (selectedTabIndex == 2) {
            when (val uRes = apiRepo.getAdminUsers(userRoleFilter, userSearchQuery)) {
                is NetworkResult.Success -> users = uRes.data
                else -> {}
            }
        }
    }

    LaunchedEffect(selectedTabIndex) {
        loadAllData()
    }

    Scaffold(
        contentWindowInsets = if (showBackButton) ScaffoldDefaults.contentWindowInsets else WindowInsets(0.dp, 0.dp, 0.dp, 0.dp),
        snackbarHost = {
            SnackbarHost(snackbarHostState) { data ->
                Snackbar(
                    snackbarData = data,
                    shape = RoundedCornerShape(16.dp),
                    containerColor = MaterialTheme.colorScheme.inverseSurface,
                    contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                    actionColor = MaterialTheme.colorScheme.inversePrimary,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        },
        topBar = {
            Column {
                if (isEmergencySelectMode) {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                        ),
                        navigationIcon = {
                            IconButton(onClick = { selectedEmergencyIds = emptySet() }, modifier = Modifier.size(48.dp)) {
                                Icon(Icons.Default.Close, contentDescription = "Clear selection")
                            }
                        },
                        title = {
                            Text("${selectedEmergencyIds.size} selected", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        },
                        actions = {
                            IconButton(onClick = { handleAdminBatchEmergencies(resolve = true) }, modifier = Modifier.size(48.dp)) {
                                Icon(Icons.Outlined.CheckCircle, contentDescription = "Batch fulfill", tint = statusAvailableColor())
                            }
                            IconButton(onClick = { handleAdminBatchEmergencies(resolve = false) }, modifier = Modifier.size(48.dp)) {
                                Icon(Icons.Outlined.Cancel, contentDescription = "Batch cancel", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    )
                } else {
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
                            if (showBackButton) {
                                IconButton(onClick = onNavigateBack, modifier = Modifier.size(48.dp)) {
                                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                                }
                                Spacer(modifier = Modifier.width(4.dp))
                            } else {
                                Spacer(modifier = Modifier.width(12.dp))
                            }
                            Text(
                                text = "Admin Console",
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            fun exportAndShareCsv(path: String, fileName: String, title: String) {
                                coroutineScope.launch {
                                    snackbarHostState.showSnackbar("Preparing $title...")
                                    when (val res = apiRepo.downloadAdminCsv(path, fileName, context.cacheDir)) {
                                        is NetworkResult.Success -> {
                                            try {
                                                val uri = FileProvider.getUriForFile(
                                                    context,
                                                    "${context.packageName}.fileprovider",
                                                    res.data
                                                )
                                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                                    type = "text/csv"
                                                    putExtra(Intent.EXTRA_STREAM, uri)
                                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                                }
                                                context.startActivity(Intent.createChooser(shareIntent, "Export $title"))
                                            } catch (e: Exception) {
                                                snackbarHostState.showSnackbar("Unable to share CSV: ${e.message}")
                                            }
                                        }
                                        is NetworkResult.Error -> {
                                            snackbarHostState.showSnackbar(res.message.ifBlank { "Export failed" })
                                        }
                                        is NetworkResult.Loading -> {}
                                    }
                                }
                            }
                            Box {
                                IconButton(onClick = { showExportMenu = true }, modifier = Modifier.size(48.dp)) {
                                    Icon(Icons.Default.Download, contentDescription = "Export CSV", tint = MaterialTheme.colorScheme.primary)
                                }
                                DropdownMenu(
                                    expanded = showExportMenu,
                                    onDismissRequest = { showExportMenu = false }
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("Donations CSV") },
                                        leadingIcon = { Icon(Icons.Outlined.VolunteerActivism, contentDescription = null) },
                                        onClick = {
                                            showExportMenu = false
                                            exportAndShareCsv("admin/export/donations.csv", "lifeshare_donations.csv", "Donations CSV")
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Hospitals CSV") },
                                        leadingIcon = { Icon(Icons.Outlined.LocalHospital, contentDescription = null) },
                                        onClick = {
                                            showExportMenu = false
                                            exportAndShareCsv("admin/export/hospitals.csv", "lifeshare_hospitals.csv", "Hospitals CSV")
                                        }
                                    )
                                }
                            }
                            IconButton(onClick = { loadAllData() }, modifier = Modifier.size(48.dp)) {
                                Icon(Icons.Default.Refresh, contentDescription = "Refresh")
                            }
                        }
                    }
                }
                }
                ScrollableTabRow(
                    selectedTabIndex = selectedTabIndex,
                    containerColor = MaterialTheme.colorScheme.background,
                    contentColor = MaterialTheme.colorScheme.primary,
                    edgePadding = 8.dp
                ) {
                    val tabItems = listOf(
                        Pair("Overview", Icons.Default.Dashboard),
                        Pair("Emergencies (${emergencies.size})", Icons.Default.Emergency),
                        Pair("Users (${users.size})", Icons.Default.People),
                        Pair("Hospitals (${hospitals.size})", Icons.Default.LocalHospital),
                        Pair("Audit Logs", Icons.AutoMirrored.Filled.ReceiptLong)
                    )
                    tabItems.forEachIndexed { index, (title, icon) ->
                        Tab(
                            selected = selectedTabIndex == index,
                            onClick = { selectedTabIndex = index },
                            selectedContentColor = MaterialTheme.colorScheme.primary,
                            unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            text = {
                                Text(
                                    text = title,
                                    fontSize = 11.sp,
                                    fontWeight = if (selectedTabIndex == index) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            },
                            icon = {
                                Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                        )
                    }
                }
            }
        },
        floatingActionButton = {
            if (selectedTabIndex == 3) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ExtendedFloatingActionButton(
                        onClick = { showAddCampDialog = true },
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    ) {
                        Icon(Icons.Default.Event, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Add Camp", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    FloatingActionButton(
                        onClick = { showAddHospitalDialog = true },
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Add Hospital")
                    }
                }
            }
        }
    ) { padding ->
        if (isLoading) {
            Box(modifier = Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            }
        } else {
            when (selectedTabIndex) {
                0 -> {
                    // ================= OVERVIEW TAB =================
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(padding)
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        item {
                            val unverifiedHospitals = hospitals.count { !it.verified }
                            val unansweredCritical = emergencies.count {
                                it.isCritical && it.acceptedCount == 0 &&
                                    it.status.uppercase() !in setOf("FULFILLED", "COMPLETED", "CANCELLED")
                            }
                            if (unansweredCritical > 0) {
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            emergencyFilter = "ACTIVE"
                                            selectedTabIndex = 1
                                        },
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.errorContainer
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                                        Text(
                                            text = "$unansweredCritical critical SOS with 0 donors responded",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onErrorContainer,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.size(16.dp))
                                    }
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FilledTonalButton(
                                    onClick = {
                                        coroutineScope.launch {
                                            when (val res = apiRepo.runAdminCooldownScan()) {
                                                is NetworkResult.Success -> snackbarHostState.showSnackbar(res.data)
                                                is NetworkResult.Error -> snackbarHostState.showSnackbar(res.message)
                                                is NetworkResult.Loading -> {}
                                            }
                                        }
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(1f).height(40.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp)
                                ) {
                                    Icon(Icons.Outlined.Schedule, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Cooldown Scan", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                                }
                                FilledTonalButton(
                                    onClick = { showOnboardCoordinatorDialog = true },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(1f).height(40.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp)
                                ) {
                                    Icon(Icons.Outlined.PersonAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Add Coordinator", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                                }
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            if (stats.activeEmergencies > 0 || unverifiedHospitals > 0) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (stats.activeEmergencies > 0) {
                                        Surface(
                                            modifier = Modifier.weight(1f).clickable { selectedTabIndex = 1 },
                                            shape = RoundedCornerShape(14.dp),
                                            color = heroBlushContainerColor(),
                                            border = androidx.compose.foundation.BorderStroke(0.5.dp, heroBlushBorderColor())
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(Icons.Default.Emergency, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(
                                                    text = "${stats.activeEmergencies} Active SOS",
                                                    style = MaterialTheme.typography.labelLarge,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                    if (unverifiedHospitals > 0) {
                                        Surface(
                                            modifier = Modifier.weight(1f).clickable { selectedTabIndex = 3 },
                                            shape = RoundedCornerShape(14.dp),
                                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                                            border = androidx.compose.foundation.BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(Icons.Default.LocalHospital, contentDescription = null, tint = statusBusyColor(), modifier = Modifier.size(18.dp))
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(
                                                    text = "$unverifiedHospitals Unverified",
                                                    style = MaterialTheme.typography.labelLarge,
                                                    fontWeight = FontWeight.Bold,
                                                    color = statusBusyColor(),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        item {
                            Text("Realtime System Metrics", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        }

                        item {
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                AdminKpiCard(
                                    modifier = Modifier.weight(1f),
                                    title = "Total Users",
                                    value = "${stats.totalUsers}",
                                    subtitle = "${stats.activeDonors} Active Donors",
                                    icon = Icons.Default.People,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                AdminKpiCard(
                                    modifier = Modifier.weight(1f),
                                    title = "Hospitals",
                                    value = "${stats.hospitals}",
                                    subtitle = "Verified Centers",
                                    icon = Icons.Default.LocalHospital,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }

                        item {
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                AdminKpiCard(
                                    modifier = Modifier.weight(1f),
                                    title = "Active SOS",
                                    value = "${stats.activeEmergencies}",
                                    subtitle = "In Transit / Arrived",
                                    icon = Icons.Default.Emergency,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                AdminKpiCard(
                                    modifier = Modifier.weight(1f),
                                    title = "Certifications",
                                    value = "${stats.verifiedDonations}",
                                    subtitle = "Completed Donations",
                                    icon = Icons.Default.Verified,
                                    tint = statusAvailableColor()
                                )
                            }
                        }

                        item {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(20.dp),
                                colors = CardDefaults.cardColors(containerColor = heroBlushContainerColor()),
                                border = androidx.compose.foundation.BorderStroke(0.5.dp, heroBlushBorderColor()),
                                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
                            ) {
                                Column(modifier = Modifier.padding(18.dp)) {
                                    Text("Emergency Fulfillment Health", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text("Fulfillment Rate", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text("${stats.fulfillmentRate}%", fontWeight = FontWeight.Bold, color = statusAvailableColor())
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text("Average Response Time", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text("~${stats.avgResponseMinutes} mins", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                    }
                                }
                            }
                        }
                    }
                }

                1 -> {
                    // ================= EMERGENCIES TAB =================
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(padding)
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        item {
                            Text(
                                "Statewide Live SOS Broadcasts (${emergencies.size})",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(bottom = 8.dp)
                            )
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(bottom = 8.dp)
                            ) {
                                items(listOf("ACTIVE", "FULFILLED", "CANCELLED", "ALL")) { f ->
                                    FilterChip(
                                        selected = emergencyFilter == f,
                                        onClick = { emergencyFilter = f },
                                        label = {
                                            Text(
                                                f.lowercase().replaceFirstChar { it.uppercase() },
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        },
                                        shape = RoundedCornerShape(10.dp)
                                    )
                                }
                            }
                        }

                        val filteredEmergencies = emergencies.filter { em ->
                            val st = em.status.uppercase()
                            when (emergencyFilter) {
                                "ACTIVE" -> st !in setOf("FULFILLED", "COMPLETED", "DONATION_COMPLETED", "CANCELLED", "EXPIRED")
                                "FULFILLED" -> st in setOf("FULFILLED", "COMPLETED", "DONATION_COMPLETED")
                                "CANCELLED" -> st in setOf("CANCELLED", "EXPIRED")
                                else -> true
                            }
                        }

                        if (filteredEmergencies.isEmpty()) {
                            item {
                                Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                                    Text("No matching emergency SOS requests", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        } else {
                            itemsIndexed(filteredEmergencies, key = { index, em -> if (em.id.isNotBlank()) "${emergencyFilter}_${em.id}_$index" else "em_$index" }) { index, em ->
                                val statusUpper = em.status.uppercase()
                                val isClosed = statusUpper in setOf("FULFILLED", "COMPLETED", "DONATION_COMPLETED", "CANCELLED", "EXPIRED")
                                val isSelected = em.id in selectedEmergencyIds
                                val shape = segmentedListShape(index, filteredEmergencies.size)
                                val statusColor = when (statusUpper) {
                                    "FULFILLED", "COMPLETED" -> statusAvailableColor()
                                    "ACCEPTED", "RESPONDED" -> MaterialTheme.colorScheme.primary
                                    "CANCELLED" -> MaterialTheme.colorScheme.error
                                    else -> MaterialTheme.colorScheme.primary
                                }
                                val dismissState = rememberSwipeToDismissBoxState(
                                    positionalThreshold = { it * 0.35f },
                                    confirmValueChange = { target ->
                                        when (target) {
                                            SwipeToDismissBoxValue.StartToEnd -> {
                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                handleAdminEmergencyAction(em, resolve = true)
                                                true
                                            }
                                            SwipeToDismissBoxValue.EndToStart -> {
                                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                handleAdminEmergencyAction(em, resolve = false)
                                                true
                                            }
                                            SwipeToDismissBoxValue.Settled -> false
                                        }
                                    }
                                )
                                SwipeToDismissBox(
                                    state = dismissState,
                                    enableDismissFromStartToEnd = !isClosed && !isEmergencySelectMode,
                                    enableDismissFromEndToStart = !isClosed && !isEmergencySelectMode,
                                    backgroundContent = {
                                        val direction = dismissState.dismissDirection
                                        val isStartToEnd = direction == SwipeToDismissBoxValue.StartToEnd
                                        val bgColor = when (direction) {
                                            SwipeToDismissBoxValue.StartToEnd -> statusAvailableColor().copy(alpha = 0.18f)
                                            SwipeToDismissBoxValue.EndToStart -> MaterialTheme.colorScheme.errorContainer
                                            SwipeToDismissBoxValue.Settled -> Color.Transparent
                                        }
                                        val tint = if (isStartToEnd) statusAvailableColor() else MaterialTheme.colorScheme.onErrorContainer
                                        val icon = if (isStartToEnd) Icons.Outlined.CheckCircle else Icons.Outlined.Cancel
                                        val label = if (isStartToEnd) "Fulfill" else "Cancel"
                                        val iconScale by animateFloatAsState(
                                            targetValue = if (dismissState.targetValue != SwipeToDismissBoxValue.Settled) 1.08f else 0.92f,
                                            label = "AdminSosSwipeScale"
                                        )
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .clip(shape)
                                                .background(bgColor)
                                                .padding(horizontal = 20.dp),
                                            contentAlignment = if (isStartToEnd) Alignment.CenterStart else Alignment.CenterEnd
                                        ) {
                                            if (direction != SwipeToDismissBoxValue.Settled) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                    modifier = Modifier.scale(iconScale)
                                                ) {
                                                    if (isStartToEnd) {
                                                        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
                                                        Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = tint)
                                                    } else {
                                                        Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = tint)
                                                        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
                                                    }
                                                }
                                            }
                                        }
                                    }
                                ) {
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(shape)
                                        .combinedClickable(
                                            onClick = {
                                                if (isEmergencySelectMode) {
                                                    selectedEmergencyIds = if (isSelected) selectedEmergencyIds - em.id else selectedEmergencyIds + em.id
                                                } else if (em.id.isNotBlank()) {
                                                    onNavigateToEmergencyDetail(em.id)
                                                }
                                            },
                                            onLongClick = {
                                                if (!isClosed) {
                                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                    selectedEmergencyIds = if (isSelected) selectedEmergencyIds - em.id else selectedEmergencyIds + em.id
                                                }
                                            }
                                        ),
                                    shape = shape,
                                    color = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f) else MaterialTheme.colorScheme.surfaceContainerLow,
                                    shadowElevation = 0.dp
                                ) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Row(
                                                modifier = Modifier.weight(1f),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Surface(
                                                    shape = RoundedCornerShape(8.dp),
                                                    color = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(36.dp)
                                                ) {
                                                    Box(contentAlignment = Alignment.Center) {
                                                        Text(em.bloodGroup, color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
                                                    }
                                                }
                                                Spacer(modifier = Modifier.width(10.dp))
                                                Column(modifier = Modifier.weight(1f, fill = false)) {
                                                    Text(
                                                        text = em.patientName.ifBlank { "Patient in Need" },
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 14.sp,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = "${em.hospital} • ${em.city}",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        fontSize = 11.sp,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }

                                            Spacer(modifier = Modifier.width(8.dp))

                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = statusColor.copy(alpha = 0.12f)
                                            ) {
                                                Text(
                                                    text = statusUpper,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = statusColor,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }
                                        }

                                        Spacer(modifier = Modifier.height(10.dp))
                                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f), thickness = 0.5.dp)
                                        Spacer(modifier = Modifier.height(8.dp))

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "${em.unitsRequired} Unit${if (em.unitsRequired > 1) "s" else ""} • ${em.acceptedCount} Responded",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Medium
                                            )

                                            if (!isClosed) {
                                                TextButton(
                                                    onClick = { emergencyToCancelWithReason = em },
                                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                                ) {
                                                    Text("Cancel reason", fontSize = 11.sp, color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold)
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

                2 -> {
                    // ================= USERS TAB =================
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(padding)
                    ) {
                        TextField(
                            value = userSearchQuery,
                            onValueChange = { userSearchQuery = it },
                            placeholder = { Text("Search Users by Name or Email", fontSize = 13.sp) },
                            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            shape = RoundedCornerShape(24.dp),
                            singleLine = true,
                            colors = tonalTextFieldColors()
                        )

                        LazyRow(
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf("ALL", "DONOR", "COORDINATOR", "ADMIN").forEach { role ->
                                item {
                                    FilterChip(
                                        selected = userRoleFilter == role,
                                        onClick = { userRoleFilter = role },
                                        label = { Text(role, fontSize = 11.sp, fontWeight = FontWeight.SemiBold) },
                                        shape = RoundedCornerShape(10.dp)
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            itemsIndexed(users, key = { index, u -> if (u.id.isNotBlank()) "${u.id}_$index" else "au_$index" }) { index, user ->
                                val shape = segmentedListShape(index, users.size)
                                val isSuspendedUser = user.accountStatus.equals("SUSPENDED", ignoreCase = true) || user.accountStatus.equals("BLOCKED", ignoreCase = true)
                                val userDismiss = rememberSwipeToDismissBoxState(
                                    positionalThreshold = { it * 0.35f },
                                    confirmValueChange = { target ->
                                        when (target) {
                                            SwipeToDismissBoxValue.StartToEnd -> {
                                                if (isSuspendedUser) {
                                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    handleAdminUserSwipe(user, suspend = false)
                                                }
                                                false
                                            }
                                            SwipeToDismissBoxValue.EndToStart -> {
                                                if (!isSuspendedUser) {
                                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                    handleAdminUserSwipe(user, suspend = true)
                                                }
                                                false
                                            }
                                            SwipeToDismissBoxValue.Settled -> false
                                        }
                                    }
                                )
                                SwipeToDismissBox(
                                    state = userDismiss,
                                    enableDismissFromStartToEnd = isSuspendedUser,
                                    enableDismissFromEndToStart = !isSuspendedUser,
                                    backgroundContent = {
                                        val direction = userDismiss.dismissDirection
                                        val isStartToEnd = direction == SwipeToDismissBoxValue.StartToEnd
                                        val bgColor = when (direction) {
                                            SwipeToDismissBoxValue.StartToEnd -> statusAvailableColor().copy(alpha = 0.18f)
                                            SwipeToDismissBoxValue.EndToStart -> MaterialTheme.colorScheme.errorContainer
                                            SwipeToDismissBoxValue.Settled -> Color.Transparent
                                        }
                                        val tint = if (isStartToEnd) statusAvailableColor() else MaterialTheme.colorScheme.onErrorContainer
                                        val icon = if (isStartToEnd) Icons.Outlined.CheckCircle else Icons.Outlined.Block
                                        val label = if (isStartToEnd) "Reactivate" else "Suspend"
                                        val iconScale by animateFloatAsState(
                                            targetValue = if (userDismiss.targetValue != SwipeToDismissBoxValue.Settled) 1.08f else 0.92f,
                                            label = "AdminUserSwipeScale"
                                        )
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .clip(shape)
                                                .background(bgColor)
                                                .padding(horizontal = 20.dp),
                                            contentAlignment = if (isStartToEnd) Alignment.CenterStart else Alignment.CenterEnd
                                        ) {
                                            if (direction != SwipeToDismissBoxValue.Settled) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                    modifier = Modifier.scale(iconScale)
                                                ) {
                                                    if (isStartToEnd) {
                                                        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
                                                        Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = tint)
                                                    } else {
                                                        Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = tint)
                                                        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
                                                    }
                                                }
                                            }
                                        }
                                    }
                                ) {
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { selectedUserForAction = user },
                                    shape = shape,
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    shadowElevation = 0.dp
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Surface(
                                            modifier = Modifier.size(38.dp),
                                            shape = RoundedCornerShape(10.dp),
                                            color = if (user.role == "ADMIN") heroBlushContainerColor() else MaterialTheme.colorScheme.primaryContainer
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Text(
                                                    text = user.bloodGroup.ifBlank { user.name.take(1).uppercase() },
                                                    fontWeight = FontWeight.ExtraBold,
                                                    fontSize = 13.sp,
                                                    color = if (user.role == "ADMIN") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onPrimaryContainer
                                                )
                                            }
                                        }

                                        Spacer(modifier = Modifier.width(12.dp))

                                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Text(
                                                    text = user.name,
                                                    style = MaterialTheme.typography.bodyLarge,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f, fill = false)
                                                )

                                                val isSuspended = user.accountStatus.equals("SUSPENDED", ignoreCase = true) || user.accountStatus.equals("BLOCKED", ignoreCase = true)
                                                if (isSuspended) {
                                                    Surface(
                                                        shape = RoundedCornerShape(6.dp),
                                                        color = MaterialTheme.colorScheme.errorContainer
                                                    ) {
                                                        Text(
                                                            text = "Suspended",
                                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                                                            style = MaterialTheme.typography.labelSmall,
                                                            fontSize = 10.sp,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = MaterialTheme.colorScheme.onErrorContainer,
                                                            maxLines = 1,
                                                            softWrap = false
                                                        )
                                                    }
                                                } else {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(6.dp)
                                                            .clip(CircleShape)
                                                            .background(statusAvailableColor())
                                                    )
                                                }
                                            }

                                            val roleLabel = when (user.role.uppercase()) {
                                                "ADMIN" -> "Admin"
                                                "COORDINATOR" -> "Coordinator"
                                                else -> "Donor"
                                            }
                                            Text(
                                                text = if (user.email.isNotBlank()) "${user.email} · $roleLabel" else roleLabel,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }

                                        Icon(
                                            Icons.Outlined.ChevronRight,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                }
                            }
                        }
                    }
                }

                3 -> {
                    // ================= HOSPITALS TAB =================
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(padding)
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        item {
                            Text(
                                "Registered Hospital Facilities (${hospitals.size})",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(bottom = 8.dp)
                            )
                        }

                        itemsIndexed(hospitals, key = { index, h -> if (h.id.isNotBlank()) "${h.id}_$index" else "h_$index" }) { index, h ->
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = segmentedListShape(index, hospitals.size),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                shadowElevation = 0.dp
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Surface(
                                            shape = CircleShape,
                                            color = MaterialTheme.colorScheme.primaryContainer,
                                            modifier = Modifier.size(38.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(Icons.Outlined.LocalHospital, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(19.dp))
                                            }
                                        }
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Text(
                                            text = h.name,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            if (!h.isActive) {
                                                Surface(
                                                    shape = RoundedCornerShape(6.dp),
                                                    color = MaterialTheme.colorScheme.errorContainer
                                                ) {
                                                    Text(
                                                        "Archived",
                                                        fontSize = 10.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                                        maxLines = 1,
                                                        softWrap = false,
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                    )
                                                }
                                            } else if (h.verified) {
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Icon(Icons.Default.Verified, contentDescription = "Verified", tint = statusAvailableColor(), modifier = Modifier.size(16.dp))
                                            }
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "${h.address} • ${h.city}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                            Icon(Icons.Default.Phone, contentDescription = null, modifier = Modifier.size(13.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(h.phone.ifBlank { "No contact listed" }, style = MaterialTheme.typography.bodySmall, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                            IconButton(
                                                onClick = { editingHospital = h },
                                                modifier = Modifier.size(34.dp)
                                            ) {
                                                Icon(Icons.Outlined.Edit, contentDescription = "Edit hospital", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(17.dp))
                                            }
                                            if (!h.isActive) {
                                                IconButton(
                                                    onClick = {
                                                        coroutineScope.launch {
                                                            when (val res = apiRepo.updateAdminHospital(h.id, h.name, h.address, h.phone, isActive = true)) {
                                                                is NetworkResult.Success -> {
                                                                    snackbarHostState.showSnackbar("Hospital restored!")
                                                                    loadAllData()
                                                                }
                                                                is NetworkResult.Error -> snackbarHostState.showSnackbar(res.message)
                                                                is NetworkResult.Loading -> {}
                                                            }
                                                        }
                                                    },
                                                    modifier = Modifier.size(34.dp)
                                                ) {
                                                    Icon(Icons.Outlined.RestoreFromTrash, contentDescription = "Restore hospital", tint = statusAvailableColor(), modifier = Modifier.size(17.dp))
                                                }
                                            } else {
                                                IconButton(
                                                    onClick = {
                                                        removingHospital = h
                                                        removingHospitalImpact = null
                                                        isLoadingImpact = true
                                                        coroutineScope.launch {
                                                            when (val res = apiRepo.getHospitalImpact(h.id)) {
                                                                is NetworkResult.Success -> removingHospitalImpact = res.data
                                                                else -> removingHospitalImpact = ApiRepository.HospitalImpact()
                                                            }
                                                            isLoadingImpact = false
                                                        }
                                                    },
                                                    modifier = Modifier.size(34.dp)
                                                ) {
                                                    Icon(Icons.Outlined.Archive, contentDescription = "Archive or remove hospital", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(17.dp))
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                4 -> {
                    // ================= AUDIT LOGS TAB (CRASH-PROOF & MINIMAL) =================
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(padding)
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("System Audit Trail (${auditLogs.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                IconButton(onClick = { loadAllData() }, modifier = Modifier.size(28.dp)) {
                                    Icon(Icons.Default.Refresh, contentDescription = "Refresh", modifier = Modifier.size(16.dp))
                                }
                            }
                        }

                        if (auditLogs.isEmpty()) {
                            item {
                                Box(
                                    modifier = Modifier.fillMaxWidth().padding(32.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Surface(
                                            shape = CircleShape,
                                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                            modifier = Modifier.size(56.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(Icons.Outlined.History, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(28.dp))
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(10.dp))
                                        Text("No audit logs yet", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleSmall)
                                        Text("Admin actions will appear here automatically.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        } else {
                            itemsIndexed(auditLogs, key = { index, log -> if (log.id.isNotBlank()) "${log.id}_$index" else "log_$index" }) { index, log ->
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = segmentedListShape(index, auditLogs.size),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    shadowElevation = 0.dp
                                ) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = log.action.ifBlank { "System Event" },
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = if (log.timestamp.length >= 16) log.timestamp.substring(0, 16).replace("T", " ") else log.timestamp,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontSize = 10.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1
                                            )
                                        }

                                        Spacer(modifier = Modifier.height(4.dp))

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Surface(
                                                shape = RoundedCornerShape(4.dp),
                                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                                            ) {
                                                Text(
                                                    text = log.role.ifBlank { "SYSTEM" },
                                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                                                    fontSize = 9.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = log.userEmail.ifBlank { "Automated" },
                                                style = MaterialTheme.typography.bodySmall,
                                                fontSize = 11.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }

                                        if (log.details.isNotBlank()) {
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Text(
                                                text = log.details,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontSize = 11.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Add Hospital Dialog
        if (showAddHospitalDialog) {
            AddHospitalDialog(
                onDismiss = { showAddHospitalDialog = false },
                onCreated = {
                    showAddHospitalDialog = false
                    loadAllData()
                }
            )
        }

        if (showOnboardCoordinatorDialog) {
            var cName by remember { mutableStateOf("") }
            var cEmail by remember { mutableStateOf("") }
            var cMobile by remember { mutableStateOf("") }
            var cStaffId by remember { mutableStateOf("") }
            var cHospital by remember { mutableStateOf(hospitals.firstOrNull { it.isActive }) }
            var cExpanded by remember { mutableStateOf(false) }
            var isOnboarding by remember { mutableStateOf(false) }

            ModalBottomSheet(
                onDismissRequest = { if (!isOnboarding) showOnboardCoordinatorDialog = false },
                containerColor = MaterialTheme.colorScheme.surface
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 24.dp)
                        .navigationBarsPadding()
                        .imePadding()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Onboard Coordinator", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    TextField(value = cName, onValueChange = { cName = it }, label = { Text("Full Name") }, singleLine = true, shape = RoundedCornerShape(14.dp), colors = tonalTextFieldColors(), modifier = Modifier.fillMaxWidth())
                    TextField(value = cEmail, onValueChange = { cEmail = it }, label = { Text("Official Email") }, singleLine = true, shape = RoundedCornerShape(14.dp), colors = tonalTextFieldColors(), modifier = Modifier.fillMaxWidth())
                    TextField(value = cMobile, onValueChange = { cMobile = it }, label = { Text("Mobile Number") }, singleLine = true, shape = RoundedCornerShape(14.dp), colors = tonalTextFieldColors(), modifier = Modifier.fillMaxWidth())
                    TextField(value = cStaffId, onValueChange = { cStaffId = it }, label = { Text("Hospital Staff ID") }, singleLine = true, shape = RoundedCornerShape(14.dp), colors = tonalTextFieldColors(), modifier = Modifier.fillMaxWidth())
                    ExposedDropdownMenuBox(expanded = cExpanded, onExpandedChange = { cExpanded = !cExpanded }) {
                        TextField(
                            value = cHospital?.name ?: "Select Hospital",
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Assigned Hospital") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = cExpanded) },
                            shape = RoundedCornerShape(14.dp),
                            colors = tonalTextFieldColors(),
                            modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth()
                        )
                        ExposedDropdownMenu(expanded = cExpanded, onDismissRequest = { cExpanded = false }) {
                            hospitals.filter { it.isActive }.forEach { h ->
                                DropdownMenuItem(text = { Text(h.name, fontSize = 13.sp) }, onClick = { cHospital = h; cExpanded = false })
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            enabled = !isOnboarding,
                            onClick = { showOnboardCoordinatorDialog = false },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f).height(50.dp)
                        ) { Text("Cancel") }
                        Button(
                            enabled = !isOnboarding && cName.isNotBlank() && cEmail.isNotBlank() && cHospital != null,
                            onClick = {
                                isOnboarding = true
                                coroutineScope.launch {
                                    when (val res = apiRepo.onboardAdminCoordinator(cName, cEmail, cMobile, cHospital?.id.orEmpty(), cStaffId)) {
                                        is NetworkResult.Success -> {
                                            showOnboardCoordinatorDialog = false
                                            snackbarHostState.showSnackbar(res.data)
                                            loadAllData()
                                        }
                                        is NetworkResult.Error -> snackbarHostState.showSnackbar(res.message)
                                        is NetworkResult.Loading -> {}
                                    }
                                    isOnboarding = false
                                }
                            },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                            modifier = Modifier.weight(1.3f).height(50.dp)
                        ) {
                            Text(if (isOnboarding) "Onboarding..." else "Onboard", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        emergencyToCancelWithReason?.let { targetEm ->
            val reasons = listOf("Duplicate SOS", "Fulfilled externally", "Invalid / Fraud", "Hospital request")
            var selectedReason by remember(targetEm.id) { mutableStateOf(reasons.first()) }
            ModalBottomSheet(
                onDismissRequest = { emergencyToCancelWithReason = null },
                containerColor = MaterialTheme.colorScheme.surface
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 24.dp)
                        .navigationBarsPadding(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Cancel, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Cancel SOS Broadcast", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                    Text(
                        "Select a reason for cancelling ${targetEm.patientName.ifBlank { "this request" }}:",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        reasons.forEachIndexed { rIdx, reason ->
                            val isSelected = selectedReason == reason
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(segmentedListShape(rIdx, reasons.size))
                                    .clickable { selectedReason = reason },
                                shape = segmentedListShape(rIdx, reasons.size),
                                color = if (isSelected) heroBlushContainerColor() else MaterialTheme.colorScheme.surfaceContainerLow
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    RadioButton(selected = isSelected, onClick = { selectedReason = reason })
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        reason,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = { emergencyToCancelWithReason = null },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f).height(50.dp)
                        ) { Text("Keep active") }
                        Button(
                            onClick = {
                                emergencyToCancelWithReason = null
                                handleAdminEmergencyAction(targetEm, resolve = false, reason = selectedReason)
                            },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                            elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                            modifier = Modifier.weight(1.2f).height(50.dp)
                        ) {
                            Text("Confirm Cancel", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        editingHospital?.let { target ->
            var name by remember(target.id) { mutableStateOf(target.name) }
            var address by remember(target.id) { mutableStateOf(target.address) }
            var phone by remember(target.id) { mutableStateOf(target.phone) }
            var syncActive by remember(target.id) { mutableStateOf(false) }
            var isSaving by remember(target.id) { mutableStateOf(false) }
            var assignedCoords by remember(target.id) { mutableStateOf<List<ApiRepository.HospitalCoordinatorItem>>(emptyList()) }
            var loadingCoords by remember(target.id) { mutableStateOf(true) }

            LaunchedEffect(target.id) {
                when (val res = apiRepo.getHospitalCoordinators(target.id)) {
                    is NetworkResult.Success -> assignedCoords = res.data
                    else -> {}
                }
                loadingCoords = false
            }

            ModalBottomSheet(
                onDismissRequest = { if (!isSaving) editingHospital = null },
                containerColor = MaterialTheme.colorScheme.surface
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 24.dp)
                        .navigationBarsPadding()
                        .imePadding()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Edit Hospital", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    TextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Hospital Name") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = tonalTextFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    TextField(
                        value = address,
                        onValueChange = { address = it },
                        label = { Text("Address") },
                        maxLines = 2,
                        shape = RoundedCornerShape(14.dp),
                        colors = tonalTextFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    TextField(
                        value = phone,
                        onValueChange = { phone = it },
                        label = { Text("Contact Phone") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = tonalTextFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { syncActive = !syncActive }
                            .padding(vertical = 4.dp)
                    ) {
                        Checkbox(checked = syncActive, onCheckedChange = { syncActive = it })
                        Text(
                            "Sync name/address to active emergencies (past certificates stay unchanged)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (loadingCoords) {
                        Text("Loading assigned coordinators...", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else if (assignedCoords.isNotEmpty()) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        Text("Assigned Coordinators (${assignedCoords.size})", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        assignedCoords.forEach { coord ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(coord.name, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                    if (coord.email.isNotBlank()) {
                                        Text(coord.email, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                                    }
                                }
                                TextButton(
                                    onClick = {
                                        coroutineScope.launch {
                                            when (val res = apiRepo.unassignHospitalCoordinator(target.id, coord.id)) {
                                                is NetworkResult.Success -> {
                                                    assignedCoords = assignedCoords.filterNot { it.id == coord.id }
                                                    snackbarHostState.showSnackbar(res.data)
                                                }
                                                is NetworkResult.Error -> {
                                                    snackbarHostState.showSnackbar(res.message)
                                                }
                                                is NetworkResult.Loading -> {}
                                            }
                                        }
                                    }
                                ) {
                                    Text("Unassign", color = MaterialTheme.colorScheme.error, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            enabled = !isSaving,
                            onClick = { editingHospital = null },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f).height(50.dp)
                        ) { Text("Cancel") }
                        Button(
                            enabled = !isSaving && name.isNotBlank() && address.isNotBlank(),
                            onClick = {
                                isSaving = true
                                coroutineScope.launch {
                                    when (val res = apiRepo.updateAdminHospital(
                                        hospitalId = target.id,
                                        name = name,
                                        address = address,
                                        phone = phone,
                                        syncActiveEmergencies = syncActive
                                    )) {
                                        is NetworkResult.Success -> {
                                            snackbarHostState.showSnackbar(res.data)
                                            editingHospital = null
                                            loadAllData()
                                        }
                                        is NetworkResult.Error -> {
                                            snackbarHostState.showSnackbar(res.message)
                                        }
                                        is NetworkResult.Loading -> {}
                                    }
                                    isSaving = false
                                }
                            },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                            modifier = Modifier.weight(1.2f).height(50.dp)
                        ) {
                            Text(if (isSaving) "Saving..." else "Save", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        removingHospital?.let { target ->
            val impact = removingHospitalImpact
            var isWorking by remember(target.id) { mutableStateOf(false) }

            ModalBottomSheet(
                onDismissRequest = { if (!isWorking) removingHospital = null },
                containerColor = MaterialTheme.colorScheme.surface
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 24.dp)
                        .navigationBarsPadding(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Archive, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Archive or Remove", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                    Text(target.name, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleSmall)
                    if (isLoadingImpact) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Text("Checking linked emergencies & donors...", style = MaterialTheme.typography.bodySmall)
                        }
                    } else if (impact != null) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("Active emergencies: ${impact.activeEmergencies}", style = MaterialTheme.typography.bodySmall)
                                Text("Responding donors: ${impact.respondingDonors}", style = MaterialTheme.typography.bodySmall)
                                Text("Assigned coordinators: ${impact.coordinators}", style = MaterialTheme.typography.bodySmall)
                                Text("Past completed donations: ${impact.historicalDonations}", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        Text(
                            text = if (impact.canHardDelete) {
                                "No linked records found. Archiving hides it safely; deleting removes it permanently."
                            } else {
                                "Hard delete is blocked to protect active emergencies and past certificates. Archive hides this hospital from new SOS posts while keeping everything intact."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (impact?.canHardDelete == true) {
                            FilledTonalButton(
                                enabled = !isWorking,
                                onClick = {
                                    isWorking = true
                                    coroutineScope.launch {
                                        when (val res = apiRepo.archiveOrDeleteAdminHospital(target.id, archiveOnly = false)) {
                                            is NetworkResult.Success -> {
                                                snackbarHostState.showSnackbar(res.data)
                                                removingHospital = null
                                                loadAllData()
                                            }
                                            is NetworkResult.Error -> {
                                                snackbarHostState.showSnackbar(res.message)
                                            }
                                            is NetworkResult.Loading -> {}
                                        }
                                        isWorking = false
                                    }
                                },
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = MaterialTheme.colorScheme.errorContainer,
                                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                                ),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1f).height(50.dp)
                            ) {
                                Text("Delete", fontWeight = FontWeight.Bold)
                            }
                        } else {
                            OutlinedButton(
                                enabled = !isWorking,
                                onClick = { removingHospital = null },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1f).height(50.dp)
                            ) { Text("Cancel") }
                        }
                        Button(
                            enabled = !isWorking && !isLoadingImpact,
                            onClick = {
                                isWorking = true
                                coroutineScope.launch {
                                    when (val res = apiRepo.archiveOrDeleteAdminHospital(target.id, archiveOnly = true)) {
                                        is NetworkResult.Success -> {
                                            snackbarHostState.showSnackbar(res.data)
                                            removingHospital = null
                                            loadAllData()
                                        }
                                        is NetworkResult.Error -> {
                                            snackbarHostState.showSnackbar(res.message)
                                        }
                                        is NetworkResult.Loading -> {}
                                    }
                                    isWorking = false
                                }
                            },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                            modifier = Modifier.weight(1.2f).height(50.dp)
                        ) {
                            Text(if (isWorking) "Archiving..." else "Archive", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // Add Camp Dialog
        if (showAddCampDialog) {
            AddCampDialog(
                hospitals = hospitals,
                onDismiss = { showAddCampDialog = false },
                onCreated = {
                    showAddCampDialog = false
                    loadAllData()
                }
            )
        }

        // Manage User Dialog
        selectedUserForAction?.let { user ->
            ManageUserDialog(
                user = user,
                hospitals = hospitals,
                onDismiss = { selectedUserForAction = null },
                onUpdated = {
                    selectedUserForAction = null
                    loadAllData()
                }
            )
        }
    }
}

@Composable
fun AdminKpiCard(
    modifier: Modifier = Modifier,
    title: String,
    value: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(title, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(value, style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.ExtraBold, fontFeatureSettings = "tnum"), color = MaterialTheme.colorScheme.onSurface)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddHospitalDialog(
    onDismiss: () -> Unit,
    onCreated: () -> Unit
) {
    val coroutineScope = rememberCoroutineScope()
    val apiRepo = remember { ApiRepository.getInstance() }

    var name by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var city by remember { mutableStateOf("Bhubaneswar") }
    var isVerified by remember { mutableStateOf(true) }
    var emergencySupport by remember { mutableStateOf(true) }

    var isSubmitting by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Add Verified Hospital", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            errorMessage?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            TextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Hospital Name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = tonalTextFieldColors()
            )
            TextField(
                value = address,
                onValueChange = { address = it },
                label = { Text("Address / District") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = tonalTextFieldColors()
            )
            TextField(
                value = phone,
                onValueChange = { phone = it },
                label = { Text("Contact Phone") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = tonalTextFieldColors()
            )
            TextField(
                value = city,
                onValueChange = { city = it },
                label = { Text("City (Odisha)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = tonalTextFieldColors()
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f).height(50.dp)
                ) { Text("Cancel") }
                Button(
                    onClick = {
                        if (name.isBlank() || address.isBlank()) {
                            errorMessage = "Name and address are required"
                            return@Button
                        }
                        isSubmitting = true
                        coroutineScope.launch {
                            when (val res = apiRepo.createAdminHospital(
                                name = name,
                                address = address,
                                phone = phone,
                                city = city,
                                cityId = null,
                                verified = isVerified,
                                emergencySupport = emergencySupport
                            )) {
                                is NetworkResult.Success -> {
                                    isSubmitting = false
                                    onCreated()
                                }
                                is NetworkResult.Error -> {
                                    isSubmitting = false
                                    errorMessage = res.message
                                }
                                is NetworkResult.Loading -> {}
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                    enabled = !isSubmitting,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1.3f).height(50.dp)
                ) {
                    if (isSubmitting) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 2.dp)
                    } else {
                        Text("Save Hospital", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ManageUserDialog(
    user: AdminUserItem,
    hospitals: List<HospitalModel>,
    onDismiss: () -> Unit,
    onUpdated: () -> Unit
) {
    val coroutineScope = rememberCoroutineScope()
    val context = LocalContext.current
    val apiRepo = remember { ApiRepository.getInstance() }
    var selectedRole by remember { mutableStateOf(user.role) }
    var selectedHospital by remember { mutableStateOf<HospitalModel?>(hospitals.firstOrNull { it.isActive } ?: hospitals.firstOrNull()) }
    var isSubmitting by remember { mutableStateOf(false) }
    val isSuspended = user.accountStatus.equals("SUSPENDED", ignoreCase = true) || user.accountStatus.equals("BLOCKED", ignoreCase = true)

    ModalBottomSheet(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
                .navigationBarsPadding()
                .imePadding(),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Header: Avatar + Name + Email + Status
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    modifier = Modifier.size(44.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = if (user.role == "ADMIN") heroBlushContainerColor() else MaterialTheme.colorScheme.primaryContainer
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = user.bloodGroup.ifBlank { user.name.take(1).uppercase() },
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 14.sp,
                            color = if (user.role == "ADMIN") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = user.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = user.email,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (isSuspended) MaterialTheme.colorScheme.errorContainer else statusAvailableColor().copy(alpha = 0.14f)
                ) {
                    Text(
                        text = if (isSuspended) "Suspended" else "Active",
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (isSuspended) MaterialTheme.colorScheme.error else statusAvailableColor()
                    )
                }
            }

            // Role Selector: Full-width 3-option segmented pills
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Role",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("DONOR" to "Donor", "COORDINATOR" to "Coordinator", "ADMIN" to "Admin").forEach { (roleKey, roleLabel) ->
                        val selected = selectedRole == roleKey
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { selectedRole = roleKey },
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) heroBlushContainerColor() else MaterialTheme.colorScheme.surfaceContainerLow,
                            border = androidx.compose.foundation.BorderStroke(
                                0.5.dp,
                                if (selected) heroBlushBorderColor() else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                            )
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = roleLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }
            }

            if (selectedRole == "COORDINATOR" && hospitals.isNotEmpty()) {
                var expanded by remember { mutableStateOf(false) }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Assigned Hospital",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    ExposedDropdownMenuBox(
                        expanded = expanded,
                        onExpandedChange = { expanded = it }
                    ) {
                        TextField(
                            value = selectedHospital?.name ?: "Select Hospital",
                            onValueChange = {},
                            readOnly = true,
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                            modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable, true).fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            colors = tonalTextFieldColors()
                        )
                        ExposedDropdownMenu(
                            expanded = expanded,
                            onDismissRequest = { expanded = false }
                        ) {
                            hospitals.filter { it.isActive }.forEach { h ->
                                DropdownMenuItem(
                                    text = { Text(h.name, fontSize = 13.sp) },
                                    onClick = {
                                        selectedHospital = h
                                        expanded = false
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // Action Row: Suspend / Reactivate + Save
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FilledTonalButton(
                    enabled = !isSubmitting,
                    onClick = {
                        isSubmitting = true
                        val newStatus = if (isSuspended) "ACTIVE" else "SUSPENDED"
                        coroutineScope.launch {
                            when (val res = apiRepo.updateAdminUserStatus(user.id, newStatus)) {
                                is NetworkResult.Success -> onUpdated()
                                is NetworkResult.Error -> android.widget.Toast.makeText(context, res.message.ifBlank { "Status update failed." }, android.widget.Toast.LENGTH_LONG).show()
                                is NetworkResult.Loading -> {}
                            }
                            isSubmitting = false
                        }
                    },
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = if (isSuspended) statusAvailableColor().copy(alpha = 0.14f) else MaterialTheme.colorScheme.errorContainer,
                        contentColor = if (isSuspended) statusAvailableColor() else MaterialTheme.colorScheme.onErrorContainer
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f).height(50.dp)
                ) {
                    Text(
                        text = if (isSuspended) "Reactivate" else "Suspend",
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }

                Button(
                    onClick = {
                        isSubmitting = true
                        coroutineScope.launch {
                            val hospId = if (selectedRole == "COORDINATOR") selectedHospital?.id else null
                            val hospName = if (selectedRole == "COORDINATOR") selectedHospital?.name else null
                            when (val res = apiRepo.updateAdminUserRole(user.id, selectedRole, hospId, hospName)) {
                                is NetworkResult.Success -> onUpdated()
                                is NetworkResult.Error -> android.widget.Toast.makeText(context, res.message.ifBlank { "Role update failed." }, android.widget.Toast.LENGTH_LONG).show()
                                is NetworkResult.Loading -> {}
                            }
                            isSubmitting = false
                        }
                    },
                    enabled = !isSubmitting,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1.2f).height(50.dp)
                ) {
                    if (isSubmitting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = MaterialTheme.colorScheme.onPrimary,
                            strokeWidth = 2.dp
                        )
                    } else {
                        Text("Save", fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddCampDialog(
    hospitals: List<HospitalModel>,
    onDismiss: () -> Unit,
    onCreated: () -> Unit
) {
    val coroutineScope = rememberCoroutineScope()
    val apiRepo = remember { ApiRepository.getInstance() }

    var title by remember { mutableStateOf("") }
    var organizer by remember { mutableStateOf("Odisha Red Cross Society") }
    var selectedHospital by remember { mutableStateOf(hospitals.firstOrNull()?.name ?: "Capital Hospital") }
    var venue by remember { mutableStateOf("") }
    var city by remember { mutableStateOf("Bhubaneswar") }
    var startDate by remember { mutableStateOf("2026-10-01") }
    var endDate by remember { mutableStateOf("2026-10-02") }
    var targetUnits by remember { mutableStateOf("50") }
    var phone by remember { mutableStateOf("0674-2391234") }
    var isSubmitting by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Schedule Blood Camp", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            errorMessage?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            TextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("Camp Title / Drive Name") },
                placeholder = { Text("e.g. Mega Voluntary Blood Drive") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = tonalTextFieldColors()
            )
            TextField(
                value = organizer,
                onValueChange = { organizer = it },
                label = { Text("Organizer Organization") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = tonalTextFieldColors()
            )
            TextField(
                value = venue,
                onValueChange = { venue = it },
                label = { Text("Venue Address") },
                placeholder = { Text("e.g. Exhibition Ground, Unit-3") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = tonalTextFieldColors()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextField(
                    value = city,
                    onValueChange = { city = it },
                    label = { Text("City") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                    colors = tonalTextFieldColors()
                )
                TextField(
                    value = targetUnits,
                    onValueChange = { targetUnits = it },
                    label = { Text("Target Units") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                    colors = tonalTextFieldColors()
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextField(
                    value = startDate,
                    onValueChange = { startDate = it },
                    label = { Text("Start Date") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                    colors = tonalTextFieldColors()
                )
                TextField(
                    value = endDate,
                    onValueChange = { endDate = it },
                    label = { Text("End Date") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                    colors = tonalTextFieldColors()
                )
            }
            TextField(
                value = phone,
                onValueChange = { phone = it },
                label = { Text("Contact Phone") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = tonalTextFieldColors()
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f).height(50.dp)
                ) { Text("Cancel") }
                Button(
                    onClick = {
                        if (title.isBlank() || venue.isBlank()) {
                            errorMessage = "Title and Venue address are required"
                            return@Button
                        }
                        isSubmitting = true
                        coroutineScope.launch {
                            when (val res = apiRepo.createCamp(
                                title = title,
                                organizerName = organizer,
                                hospitalName = selectedHospital,
                                venueAddress = venue,
                                cityName = city,
                                startDate = startDate,
                                endDate = endDate,
                                targetUnits = targetUnits.toIntOrNull() ?: 50,
                                contactPhone = phone
                            )) {
                                is NetworkResult.Success -> {
                                    isSubmitting = false
                                    onCreated()
                                }
                                is NetworkResult.Error -> {
                                    isSubmitting = false
                                    errorMessage = res.message
                                }
                                is NetworkResult.Loading -> {}
                            }
                        }
                    },
                    enabled = !isSubmitting,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1.3f).height(50.dp)
                ) {
                    if (isSubmitting) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 2.dp)
                    } else {
                        Text("Publish Camp", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
