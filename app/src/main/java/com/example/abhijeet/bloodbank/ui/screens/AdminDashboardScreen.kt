package com.example.abhijeet.bloodbank.ui.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.abhijeet.bloodbank.data.model.*
import com.example.abhijeet.bloodbank.data.repository.ApiRepository
import com.example.abhijeet.bloodbank.ui.theme.*
import androidx.compose.ui.text.style.TextOverflow
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminDashboardScreen(
    onNavigateBack: () -> Unit,
    showBackButton: Boolean = true
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val apiRepo = remember { ApiRepository.getInstance() }

    var selectedTabIndex by remember { mutableStateOf(0) } // 0: Overview, 1: Emergencies, 2: Users, 3: Hospitals & Camps, 4: Audit Logs

    var stats by remember { mutableStateOf(AdminStats()) }
    var emergencies by remember { mutableStateOf<List<EmergencyRequest>>(emptyList()) }
    var users by remember { mutableStateOf<List<AdminUserItem>>(emptyList()) }
    var hospitals by remember { mutableStateOf<List<HospitalModel>>(emptyList()) }
    var auditLogs by remember { mutableStateOf<List<AdminAuditLogItem>>(emptyList()) }

    var userRoleFilter by remember { mutableStateOf("ALL") }
    var userSearchQuery by remember { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(false) }

    var showAddHospitalDialog by remember { mutableStateOf(false) }
    var editingHospital by remember { mutableStateOf<HospitalModel?>(null) }
    var removingHospital by remember { mutableStateOf<HospitalModel?>(null) }
    var removingHospitalImpact by remember { mutableStateOf<ApiRepository.HospitalImpact?>(null) }
    var isLoadingImpact by remember { mutableStateOf(false) }
    var showAddCampDialog by remember { mutableStateOf(false) }
    var selectedUserForAction by remember { mutableStateOf<AdminUserItem?>(null) }

    fun loadAllData() {
        isLoading = true
        coroutineScope.launch {
            when (val res = apiRepo.getAdminStats()) {
                is NetworkResult.Success -> stats = res.data
                else -> {}
            }
            when (val emRes = apiRepo.getEmergencies()) {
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
        }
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
        topBar = {
            Column {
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
                            IconButton(onClick = {
                                val exportUrl = "${apiRepo.baseUrl}/admin/export/csv"
                                val browserIntent = Intent(Intent.ACTION_VIEW, Uri.parse(exportUrl))
                                context.startActivity(browserIntent)
                            }, modifier = Modifier.size(48.dp)) {
                                Icon(Icons.Default.Download, contentDescription = "Export CSV", tint = MaterialTheme.colorScheme.primary)
                            }
                            IconButton(onClick = { loadAllData() }, modifier = Modifier.size(48.dp)) {
                                Icon(Icons.Default.Refresh, contentDescription = "Refresh")
                            }
                        }
                    }
                }
                ScrollableTabRow(
                    selectedTabIndex = selectedTabIndex,
                    containerColor = MaterialTheme.colorScheme.background,
                    contentColor = BrandCrimson,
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
                            selectedContentColor = BrandCrimson,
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
                        containerColor = BrandCrimson,
                        contentColor = Color.White
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Add Hospital")
                    }
                }
            }
        }
    ) { padding ->
        if (isLoading) {
            Box(modifier = Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = BrandCrimson)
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
                                                Icon(Icons.Default.Emergency, contentDescription = null, tint = BrandCrimson, modifier = Modifier.size(18.dp))
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(
                                                    text = "${stats.activeEmergencies} Active SOS",
                                                    style = MaterialTheme.typography.labelLarge,
                                                    fontWeight = FontWeight.Bold,
                                                    color = BrandCrimson,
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
                                                Icon(Icons.Default.LocalHospital, contentDescription = null, tint = StatusBusy, modifier = Modifier.size(18.dp))
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(
                                                    text = "$unverifiedHospitals Unverified",
                                                    style = MaterialTheme.typography.labelLarge,
                                                    fontWeight = FontWeight.Bold,
                                                    color = StatusBusy,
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
                                    tint = BrandCrimson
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
                                    tint = BrandCrimsonDark
                                )
                                AdminKpiCard(
                                    modifier = Modifier.weight(1f),
                                    title = "Certifications",
                                    value = "${stats.verifiedDonations}",
                                    subtitle = "Completed Donations",
                                    icon = Icons.Default.Verified,
                                    tint = StatusAvailable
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
                                        Text("${stats.fulfillmentRate}%", fontWeight = FontWeight.Bold, color = StatusAvailable)
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text("Average Response Time", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text("~${stats.avgResponseMinutes} mins", fontWeight = FontWeight.Bold, color = BrandCrimson)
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
                        }

                        if (emergencies.isEmpty()) {
                            item {
                                Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                                    Text("No Active Emergency SOS Requests", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        } else {
                            itemsIndexed(emergencies, key = { index, em -> if (em.id.isNotBlank()) "${em.id}_$index" else "em_$index" }) { index, em ->
                                val statusUpper = em.status.uppercase()
                                val statusColor = when (statusUpper) {
                                    "FULFILLED", "COMPLETED" -> StatusAvailable
                                    "ACCEPTED", "RESPONDED" -> MaterialTheme.colorScheme.primary
                                    "CANCELLED" -> MaterialTheme.colorScheme.error
                                    else -> BrandCrimson
                                }
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = segmentedListShape(index, emergencies.size),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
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
                                                    color = BrandCrimson,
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

                                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                if (statusUpper != "FULFILLED" && statusUpper != "CANCELLED") {
                                                    FilledTonalButton(
                                                        onClick = {
                                                            coroutineScope.launch {
                                                                apiRepo.resolveEmergency(em.id)
                                                                loadAllData()
                                                            }
                                                        },
                                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                                        modifier = Modifier.height(28.dp)
                                                    ) {
                                                        Text("Fulfill", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                                    }
                                                    OutlinedButton(
                                                        onClick = {
                                                            coroutineScope.launch {
                                                                apiRepo.cancelEmergency(em.id)
                                                                loadAllData()
                                                            }
                                                        },
                                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                                        modifier = Modifier.height(28.dp)
                                                    ) {
                                                        Text("Cancel", fontSize = 11.sp, color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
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
                        OutlinedTextField(
                            value = userSearchQuery,
                            onValueChange = { userSearchQuery = it },
                            placeholder = { Text("Search Users by Name or Email", fontSize = 13.sp) },
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            shape = RoundedCornerShape(12.dp),
                            singleLine = true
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
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { selectedUserForAction = user },
                                    shape = segmentedListShape(index, users.size),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    shadowElevation = 0.dp
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Surface(
                                            modifier = Modifier.size(38.dp),
                                            shape = CircleShape,
                                            color = if (user.role == "ADMIN") BrandCrimsonContainer else MaterialTheme.colorScheme.primaryContainer
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Text(
                                                    text = user.bloodGroup.ifBlank { user.name.take(1).uppercase() },
                                                    fontWeight = FontWeight.ExtraBold,
                                                    fontSize = 13.sp,
                                                    color = if (user.role == "ADMIN") BrandCrimson else MaterialTheme.colorScheme.onPrimaryContainer
                                                )
                                            }
                                        }

                                        Spacer(modifier = Modifier.width(10.dp))

                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = user.name,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 14.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f, fill = false)
                                                )

                                                Spacer(modifier = Modifier.width(8.dp))

                                                val isSuspended = user.accountStatus.equals("SUSPENDED", ignoreCase = true)
                                                Surface(
                                                    shape = RoundedCornerShape(6.dp),
                                                    color = if (isSuspended) MaterialTheme.colorScheme.errorContainer else StatusAvailable.copy(alpha = 0.15f)
                                                ) {
                                                    Text(
                                                        text = if (isSuspended) "SUSPENDED" else "ACTIVE",
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                        fontSize = 9.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = if (isSuspended) MaterialTheme.colorScheme.error else StatusAvailable,
                                                        maxLines = 1,
                                                        softWrap = false
                                                    )
                                                }
                                            }

                                            Spacer(modifier = Modifier.height(3.dp))

                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = user.email,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    fontSize = 11.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f, fill = false)
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Surface(
                                                    shape = RoundedCornerShape(4.dp),
                                                    color = MaterialTheme.colorScheme.surfaceVariant
                                                ) {
                                                    Text(
                                                        text = user.role,
                                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                                                        fontSize = 9.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                        }

                                        IconButton(
                                            onClick = { selectedUserForAction = user },
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Icon(Icons.Default.MoreVert, contentDescription = "Manage User", modifier = Modifier.size(18.dp))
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
                                        Text(
                                            text = h.name,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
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
                                                Icon(Icons.Default.Verified, contentDescription = "Verified", tint = StatusAvailable, modifier = Modifier.size(16.dp))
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
                                                                    Toast.makeText(context, "Hospital restored!", Toast.LENGTH_SHORT).show()
                                                                    loadAllData()
                                                                }
                                                                is NetworkResult.Error -> Toast.makeText(context, res.message, Toast.LENGTH_SHORT).show()
                                                                is NetworkResult.Loading -> {}
                                                            }
                                                        }
                                                    },
                                                    modifier = Modifier.size(34.dp)
                                                ) {
                                                    Icon(Icons.Outlined.RestoreFromTrash, contentDescription = "Restore hospital", tint = StatusAvailable, modifier = Modifier.size(17.dp))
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

        editingHospital?.let { target ->
            var name by remember(target.id) { mutableStateOf(target.name) }
            var address by remember(target.id) { mutableStateOf(target.address) }
            var phone by remember(target.id) { mutableStateOf(target.phone) }
            var syncActive by remember(target.id) { mutableStateOf(false) }
            var isSaving by remember(target.id) { mutableStateOf(false) }

            AlertDialog(
                onDismissRequest = { if (!isSaving) editingHospital = null },
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(24.dp),
                title = { Text("Edit Hospital", fontWeight = FontWeight.Bold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = name,
                            onValueChange = { name = it },
                            label = { Text("Hospital Name") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = address,
                            onValueChange = { address = it },
                            label = { Text("Address") },
                            maxLines = 2,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = phone,
                            onValueChange = { phone = it },
                            label = { Text("Contact Phone") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().clickable { syncActive = !syncActive }
                        ) {
                            Checkbox(checked = syncActive, onCheckedChange = { syncActive = it })
                            Text(
                                "Sync name/address to active emergencies (past certificates stay unchanged)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                confirmButton = {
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
                                        Toast.makeText(context, res.data, Toast.LENGTH_SHORT).show()
                                        editingHospital = null
                                        loadAllData()
                                    }
                                    is NetworkResult.Error -> {
                                        Toast.makeText(context, res.message, Toast.LENGTH_LONG).show()
                                    }
                                    is NetworkResult.Loading -> {}
                                }
                                isSaving = false
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = BrandCrimson)
                    ) {
                        Text(if (isSaving) "Saving..." else "Save", fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(enabled = !isSaving, onClick = { editingHospital = null }) {
                        Text("Cancel")
                    }
                }
            )
        }

        removingHospital?.let { target ->
            val impact = removingHospitalImpact
            var isWorking by remember(target.id) { mutableStateOf(false) }

            AlertDialog(
                onDismissRequest = { if (!isWorking) removingHospital = null },
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(24.dp),
                icon = { Icon(Icons.Outlined.Archive, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                title = { Text("Archive or Remove", fontWeight = FontWeight.Bold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(target.name, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleSmall)
                        if (isLoadingImpact) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                Text("Checking linked emergencies & donors...", style = MaterialTheme.typography.bodySmall)
                            }
                        } else if (impact != null) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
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
                    }
                },
                confirmButton = {
                    Button(
                        enabled = !isWorking && !isLoadingImpact,
                        onClick = {
                            isWorking = true
                            coroutineScope.launch {
                                when (val res = apiRepo.archiveOrDeleteAdminHospital(target.id, archiveOnly = true)) {
                                    is NetworkResult.Success -> {
                                        Toast.makeText(context, res.data, Toast.LENGTH_LONG).show()
                                        removingHospital = null
                                        loadAllData()
                                    }
                                    is NetworkResult.Error -> {
                                        Toast.makeText(context, res.message, Toast.LENGTH_LONG).show()
                                    }
                                    is NetworkResult.Loading -> {}
                                }
                                isWorking = false
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = BrandCrimson)
                    ) {
                        Text(if (isWorking) "Archiving..." else "Archive", fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (impact?.canHardDelete == true) {
                            TextButton(
                                enabled = !isWorking,
                                onClick = {
                                    isWorking = true
                                    coroutineScope.launch {
                                        when (val res = apiRepo.archiveOrDeleteAdminHospital(target.id, archiveOnly = false)) {
                                            is NetworkResult.Success -> {
                                                Toast.makeText(context, res.data, Toast.LENGTH_LONG).show()
                                                removingHospital = null
                                                loadAllData()
                                            }
                                            is NetworkResult.Error -> {
                                                Toast.makeText(context, res.message, Toast.LENGTH_LONG).show()
                                            }
                                            is NetworkResult.Loading -> {}
                                        }
                                        isWorking = false
                                    }
                                }
                            ) {
                                Text("Delete", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                            }
                        }
                        TextButton(enabled = !isWorking, onClick = { removingHospital = null }) {
                            Text("Cancel")
                        }
                    }
                }
            )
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

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(24.dp),
        title = { Text("Add Verified Hospital Center", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                errorMessage?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Hospital Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )

                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it },
                    label = { Text("Address / District") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )

                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text("Contact Phone") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )

                OutlinedTextField(
                    value = city,
                    onValueChange = { city = it },
                    label = { Text("City (Odisha)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )
            }
        },
        confirmButton = {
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
                colors = ButtonDefaults.buttonColors(containerColor = BrandCrimson),
                enabled = !isSubmitting
            ) {
                if (isSubmitting) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.White)
                } else {
                    Text("Save Hospital", color = Color.White)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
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
    val apiRepo = remember { ApiRepository.getInstance() }
    var selectedRole by remember { mutableStateOf(user.role) }
    var selectedHospital by remember { mutableStateOf<HospitalModel?>(hospitals.firstOrNull()) }
    var isSubmitting by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(24.dp),
        title = { Text("Manage User: ${user.name}", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Current: ${user.email} • ${user.role} (${user.accountStatus})", style = MaterialTheme.typography.bodySmall)

                HorizontalDivider()

                Text("Assign Role:", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("DONOR", "COORDINATOR", "ADMIN").forEach { r ->
                        FilterChip(
                            selected = selectedRole == r,
                            onClick = { selectedRole = r },
                            label = { Text(r, fontSize = 11.sp, fontWeight = FontWeight.SemiBold) }
                        )
                    }
                }

                if (selectedRole == "COORDINATOR" && hospitals.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("Assign to Hospital Facility:", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    var expanded by remember { mutableStateOf(false) }
                    ExposedDropdownMenuBox(
                        expanded = expanded,
                        onExpandedChange = { expanded = it }
                    ) {
                        OutlinedTextField(
                            value = selectedHospital?.name ?: "Select Hospital",
                            onValueChange = {},
                            readOnly = true,
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                            modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable, true).fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        )
                        ExposedDropdownMenu(
                            expanded = expanded,
                            onDismissRequest = { expanded = false }
                        ) {
                            hospitals.forEach { h ->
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

                Spacer(modifier = Modifier.height(6.dp))

                Text("Account Access:", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Button(
                    onClick = {
                        val newStatus = if (user.accountStatus == "ACTIVE") "SUSPENDED" else "ACTIVE"
                        coroutineScope.launch {
                            apiRepo.updateAdminUserStatus(user.id, newStatus)
                            onUpdated()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (user.accountStatus == "ACTIVE") MaterialTheme.colorScheme.error else StatusAvailable
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (user.accountStatus == "ACTIVE") "Suspend User Account" else "Activate Account", color = Color.White)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    isSubmitting = true
                    coroutineScope.launch {
                        val hospId = if (selectedRole == "COORDINATOR") selectedHospital?.id else null
                        val hospName = if (selectedRole == "COORDINATOR") selectedHospital?.name else null
                        apiRepo.updateAdminUserRole(user.id, selectedRole, hospId, hospName)
                        isSubmitting = false
                        onUpdated()
                    }
                },
                enabled = !isSubmitting,
                colors = ButtonDefaults.buttonColors(containerColor = BrandCrimson),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("Save Role Changes", color = Color.White)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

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

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(24.dp),
        title = { Text("Schedule Blood Donation Camp", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                errorMessage?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Camp Title / Drive Name") },
                    placeholder = { Text("e.g. Mega Voluntary Blood Drive") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )

                OutlinedTextField(
                    value = organizer,
                    onValueChange = { organizer = it },
                    label = { Text("Organizer Organization") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )

                OutlinedTextField(
                    value = venue,
                    onValueChange = { venue = it },
                    label = { Text("Venue Address") },
                    placeholder = { Text("e.g. Exhibition Ground, Unit-3") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = city,
                        onValueChange = { city = it },
                        label = { Text("City") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    )
                    OutlinedTextField(
                        value = targetUnits,
                        onValueChange = { targetUnits = it },
                        label = { Text("Target Units") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = startDate,
                        onValueChange = { startDate = it },
                        label = { Text("Start Date") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    )
                    OutlinedTextField(
                        value = endDate,
                        onValueChange = { endDate = it },
                        label = { Text("End Date") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    )
                }

                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text("Contact Phone") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )
            }
        },
        confirmButton = {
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
                colors = ButtonDefaults.buttonColors(containerColor = BrandCrimson),
                shape = RoundedCornerShape(12.dp)
            ) {
                if (isSubmitting) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.White)
                } else {
                    Text("Publish Camp Drive", color = Color.White)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
