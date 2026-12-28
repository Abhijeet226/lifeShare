package com.example.abhijeet.bloodbank.ui.screens

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.automirrored.outlined.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.abhijeet.bloodbank.data.model.BloodGroup
import com.example.abhijeet.bloodbank.data.model.CityModel
import com.example.abhijeet.bloodbank.data.model.EmergencyRequest
import com.example.abhijeet.bloodbank.data.model.NetworkResult
import com.example.abhijeet.bloodbank.data.model.PendingVerificationItem
import com.example.abhijeet.bloodbank.data.repository.ApiRepository
import com.google.gson.JsonParser
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.example.abhijeet.bloodbank.ui.components.tonalTextFieldColors
import com.example.abhijeet.bloodbank.ui.theme.*
import androidx.compose.ui.text.style.TextOverflow

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CoordinatorVerificationScreen(
    onNavigateBack: () -> Unit,
    showBackButton: Boolean = true,
    onBroadcastSos: (() -> Unit)? = null,
    onNavigateToEmergencyDetail: (String) -> Unit = {},
    onNavigateToChat: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()
    val apiRepo = remember { ApiRepository.getInstance() }
    val snackbarHostState = remember { SnackbarHostState() }

    var selectedDeskTab by remember { mutableIntStateOf(0) } // 0 = Pending, 1 = Hospital SOS, 2 = History
    var pendingList by remember { mutableStateOf<List<PendingVerificationItem>>(emptyList()) }
    var hospitalEmergencies by remember { mutableStateOf<List<EmergencyRequest>>(emptyList()) }
    var verifiedHistory by remember { mutableStateOf<List<ApiRepository.CoordinatorHistoryItem>>(emptyList()) }
    var searchQuery by remember { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(false) }
    var selectedItemForVerification by remember { mutableStateOf<PendingVerificationItem?>(null) }
    var showOnboardDialog by remember { mutableStateOf(false) }

    val filteredList = remember(pendingList, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isBlank()) pendingList
        else {
            pendingList.filter {
                it.safeDonorName.lowercase().contains(q) ||
                it.safeHandshakeCode.lowercase().contains(q) ||
                it.safeBloodGroup.lowercase().contains(q) ||
                it.safeDonorMobile.contains(q) ||
                it.safePatientName.lowercase().contains(q)
            }
        }
    }

    fun loadPending() {
        isLoading = true
        coroutineScope.launch {
            when (val res = apiRepo.getPendingVerifications()) {
                is NetworkResult.Success -> pendingList = res.data
                is NetworkResult.Error -> snackbarHostState.showSnackbar(res.message.ifBlank { "Unable to load queue" })
                is NetworkResult.Loading -> {}
            }
            when (val hRes = apiRepo.getCoordinatorHospitalEmergencies()) {
                is NetworkResult.Success -> hospitalEmergencies = hRes.data
                else -> {}
            }
            when (val histRes = apiRepo.getCoordinatorHistory()) {
                is NetworkResult.Success -> verifiedHistory = histRes.data
                else -> {}
            }
            isLoading = false
        }
    }

    // Enhanced QR Code Scanner Launcher (Decodes both JSON handshake passes and raw IDs)
    val qrScanLauncher = rememberLauncherForActivityResult(contract = ScanContract()) { result ->
        if (result.contents != null) {
            val scannedCode = result.contents.trim()
            var matchedDonorId = ""
            var matchedHandshake = ""
            var matchedEmergencyId = ""

            // Attempt to parse structured JSON QR pass
            try {
                val json = JsonParser.parseString(scannedCode).asJsonObject
                if (json.has("donorId")) matchedDonorId = json.get("donorId").asString
                if (json.has("handshakeCode")) matchedHandshake = json.get("handshakeCode").asString
                if (json.has("emergencyId")) matchedEmergencyId = json.get("emergencyId").asString
            } catch (e: Exception) {
                // Raw text QR code, handle via fallback
            }

            val matchedItem = pendingList.find {
                (matchedDonorId.isNotBlank() && it.safeDonorId.equals(matchedDonorId, ignoreCase = true)) ||
                (matchedHandshake.isNotBlank() && it.safeHandshakeCode.equals(matchedHandshake, ignoreCase = true)) ||
                (matchedEmergencyId.isNotBlank() && it.safeRequestId.equals(matchedEmergencyId, ignoreCase = true)) ||
                it.safeDonorId.equals(scannedCode, ignoreCase = true) ||
                it.safeHandshakeCode.equals(scannedCode, ignoreCase = true) ||
                (it.safeDonorMobile.isNotBlank() && it.safeDonorMobile.replace(Regex("[^0-9]"), "").endsWith(scannedCode.replace(Regex("[^0-9]"), "")))
            }
            if (matchedItem != null) {
                selectedItemForVerification = matchedItem
                coroutineScope.launch { snackbarHostState.showSnackbar("Matched Arrived Donor: ${matchedItem.safeDonorName} (${matchedItem.safeBloodGroup})") }
            } else {
                coroutineScope.launch { snackbarHostState.showSnackbar("Scanned: $scannedCode. Select matching queue record manually.") }
            }
        }
    }

    var isRefreshing by remember { mutableStateOf(false) }

    fun refreshPending() {
        isRefreshing = true
        coroutineScope.launch {
            when (val res = apiRepo.getPendingVerifications()) {
                is NetworkResult.Success -> {
                    pendingList = res.data
                }
                else -> {}
            }
            isRefreshing = false
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            loadPending()
            delay(15000) // Live auto-poll desk queue every 15 seconds
        }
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
                            text = "Hospital Desk",
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = {
                            val options = ScanOptions().apply {
                                setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                                setPrompt("Scan Donor 2FA QR Pass or Digital ID")
                                setCameraId(0)
                                setBeepEnabled(true)
                                setBarcodeImageEnabled(false)
                                setOrientationLocked(true)
                                setCaptureActivity(com.journeyapps.barcodescanner.CaptureActivity::class.java)
                            }
                            qrScanLauncher.launch(options)
                        }, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Default.QrCodeScanner, contentDescription = "Scan QR", tint = MaterialTheme.colorScheme.primary)
                        }
                        IconButton(onClick = { loadPending() }, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Default.Refresh, contentDescription = "Refresh")
                        }
                    }
                }
            }
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showOnboardDialog = true },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            ) {
                Icon(Icons.Default.PersonAdd, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Onboard Walk-In Donor")
            }
        }
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = { refreshPending() },
            modifier = Modifier.fillMaxSize().padding(padding)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp)
            ) {
                // Top Hospital Desk Metrics & Search Strip (Blush-pink Hero)
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = heroBlushContainerColor()),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                    border = androidx.compose.foundation.BorderStroke(0.5.dp, heroBlushBorderColor())
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Surface(
                                    shape = CircleShape,
                                    color = statusAvailableColor(),
                                    modifier = Modifier.size(8.dp)
                                ) {}
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Hospital Desk 2FA Queue",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (pendingList.isNotEmpty()) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant
                            ) {
                                Text(
                                    text = "${pendingList.size} Pending",
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.ExtraBold),
                                    color = if (pendingList.isNotEmpty()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        // Fast Search / PIN Lookup
                        TextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("Filter by PIN, donor name, or mobile...", fontSize = 13.sp) },
                            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                            trailingIcon = {
                                if (searchQuery.isNotBlank()) {
                                    IconButton(onClick = { searchQuery = "" }, modifier = Modifier.size(28.dp)) {
                                        Icon(Icons.Default.Close, contentDescription = "Clear", modifier = Modifier.size(16.dp))
                                    }
                                }
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(24.dp),
                            colors = tonalTextFieldColors(MaterialTheme.colorScheme.surfaceContainerLow),
                            modifier = Modifier.fillMaxWidth().height(50.dp)
                        )

                        if (onBroadcastSos != null) {
                            FilledTonalButton(
                                onClick = onBroadcastSos,
                                modifier = Modifier.fillMaxWidth().height(42.dp),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                )
                            ) {
                                Icon(Icons.Default.AddAlert, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Broadcast Hospital SOS", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            }
                        }
                    }
                }

                SingleChoiceSegmentedButtonRow(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                ) {
                    SegmentedButton(
                        selected = selectedDeskTab == 0,
                        onClick = { selectedDeskTab = 0 },
                        shape = SegmentedButtonDefaults.itemShape(0, 3),
                        label = { Text("Pending (${pendingList.size})", fontSize = 11.sp, maxLines = 1, softWrap = false) }
                    )
                    SegmentedButton(
                        selected = selectedDeskTab == 1,
                        onClick = { selectedDeskTab = 1 },
                        shape = SegmentedButtonDefaults.itemShape(1, 3),
                        label = { Text("SOS (${hospitalEmergencies.size})", fontSize = 11.sp, maxLines = 1, softWrap = false) }
                    )
                    SegmentedButton(
                        selected = selectedDeskTab == 2,
                        onClick = { selectedDeskTab = 2 },
                        shape = SegmentedButtonDefaults.itemShape(2, 3),
                        label = { Text("History (${verifiedHistory.size})", fontSize = 11.sp, maxLines = 1, softWrap = false) }
                    )
                }

                if (selectedDeskTab == 1) {
                    if (hospitalEmergencies.isEmpty()) {
                        Box(modifier = Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                            Text("No active SOS requests for your hospital.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                            contentPadding = PaddingValues(bottom = 96.dp)
                        ) {
                            itemsIndexed(hospitalEmergencies, key = { idx, e -> if (e.id.isNotBlank()) "hsos_${e.id}_$idx" else "hsos_$idx" }) { index, em ->
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { if (em.id.isNotBlank()) onNavigateToEmergencyDetail(em.id) },
                                    shape = segmentedListShape(index, hospitalEmergencies.size),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    shadowElevation = 0.dp
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(38.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Text(em.bloodGroup.ifBlank { "O+" }, color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
                                            }
                                        }
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(em.patientName.ifBlank { "Patient" }, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(
                                                "${em.unitsFulfilled}/${em.unitsRequired} units • ${em.statusDisplay}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1
                                            )
                                        }
                                        IconButton(onClick = { onNavigateToChat(em.id) }, modifier = Modifier.size(36.dp)) {
                                            Icon(Icons.AutoMirrored.Outlined.Chat, contentDescription = "Chat", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else if (selectedDeskTab == 2) {
                    if (verifiedHistory.isEmpty()) {
                        Box(modifier = Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                            Text("No verified donations recorded yet.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                            contentPadding = PaddingValues(bottom = 96.dp)
                        ) {
                            itemsIndexed(verifiedHistory, key = { idx, h -> if (h.id.isNotBlank()) "hist_${h.id}_$idx" else "hist_$idx" }) { index, h ->
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = segmentedListShape(index, verifiedHistory.size),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    shadowElevation = 0.dp
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = statusAvailableColor(),
                                            modifier = Modifier.size(38.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Text(h.donorBloodGroup.ifBlank { "O+" }, color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
                                            }
                                        }
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(h.donorName, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(
                                                "${h.unitsDonated} unit(s) • ${h.hospital}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        if (h.certificateId.isNotBlank()) {
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = statusAvailableColor().copy(alpha = 0.14f)
                                            ) {
                                                Text(
                                                    text = h.certificateId.takeLast(6),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = statusAvailableColor(),
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else if (isLoading && pendingList.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    }
                } else if (pendingList.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Card(
                            shape = RoundedCornerShape(20.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                            border = androidx.compose.foundation.BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                                    modifier = Modifier.size(60.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            Icons.AutoMirrored.Outlined.FactCheck,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(32.dp)
                                        )
                                    }
                                }
                                Text("Desk Queue Clear", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "When a donor arrives at the blood bank counter, their entry will appear here for 2FA certification.",
                                    textAlign = TextAlign.Center,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 13.sp
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            val options = ScanOptions().apply {
                                                setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                                                setPrompt("Scan Donor 2FA QR Pass or Digital ID")
                                                setCameraId(0)
                                                setBeepEnabled(true)
                                                setBarcodeImageEnabled(false)
                                                setOrientationLocked(true)
                                                setCaptureActivity(com.journeyapps.barcodescanner.CaptureActivity::class.java)
                                            }
                                            qrScanLauncher.launch(options)
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Default.QrCodeScanner, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Scan Pass", fontSize = 12.sp)
                                    }
                                    Button(
                                        onClick = { showOnboardDialog = true },
                                        shape = RoundedCornerShape(12.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = MaterialTheme.colorScheme.primary,
                                            contentColor = MaterialTheme.colorScheme.onPrimary
                                        ),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Default.PersonAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Walk-In", fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }
                } else if (filteredList.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(Icons.Default.SearchOff, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(48.dp))
                            Text("No donors match '$searchQuery'", fontWeight = FontWeight.SemiBold)
                            TextButton(onClick = { searchQuery = "" }) {
                                Text("Clear Search", color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(top = 4.dp, bottom = 96.dp)
                    ) {
                        item {
                            Text(
                                text = "Pending Donors (${filteredList.size})",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        itemsIndexed(filteredList, key = { index, it ->
                            val id = it.safeDonorId.ifBlank { it.safeResponseId }
                            if (id.isNotBlank()) "${id}_$index" else "p_$index"
                        }) { index, item ->
                    val shape = segmentedListShape(index, filteredList.size)
                    val dismissState = rememberSwipeToDismissBoxState(
                        positionalThreshold = { it * 0.35f },
                        confirmValueChange = { target ->
                            if (target == SwipeToDismissBoxValue.StartToEnd) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                selectedItemForVerification = item
                            }
                            false // Snap back cleanly; always require 2FA dialog
                        }
                    )
                    SwipeToDismissBox(
                        state = dismissState,
                        enableDismissFromStartToEnd = true,
                        enableDismissFromEndToStart = false,
                        backgroundContent = {
                            val direction = dismissState.dismissDirection
                            val iconScale by animateFloatAsState(
                                targetValue = if (dismissState.targetValue != SwipeToDismissBoxValue.Settled) 1.08f else 0.92f,
                                label = "CoordVerifySwipeScale"
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(shape)
                                    .background(if (direction == SwipeToDismissBoxValue.StartToEnd) statusAvailableColor().copy(alpha = 0.16f) else Color.Transparent)
                                    .padding(horizontal = 20.dp),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                if (direction == SwipeToDismissBoxValue.StartToEnd) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.scale(iconScale)
                                    ) {
                                        Icon(Icons.Outlined.VerifiedUser, contentDescription = null, tint = statusAvailableColor(), modifier = Modifier.size(20.dp))
                                        Text("Verify", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = statusAvailableColor())
                                    }
                                }
                            }
                        }
                    ) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selectedItemForVerification = item },
                        shape = shape,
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
                                        shape = RoundedCornerShape(10.dp),
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(38.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(item.safeBloodGroup.ifBlank { "O+" }, fontWeight = FontWeight.ExtraBold, color = Color.White, fontSize = 13.sp)
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f, fill = false)) {
                                        Text(
                                            text = item.safeDonorName.ifBlank { "Voluntary Donor" },
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = item.safePatientName.ifBlank { "Emergency Requirement" },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            fontSize = 11.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.width(8.dp))

                                val hasPin = item.safeHandshakeCode.isNotBlank()
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = if (hasPin) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primaryContainer
                                ) {
                                    Text(
                                        text = if (hasPin) "PIN: ${item.safeHandshakeCode}" else "DESK PASS",
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                        color = if (hasPin) Color.White else MaterialTheme.colorScheme.onPrimaryContainer,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 11.sp,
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
                                val arrivalText = remember(item.safeArrivedAt) {
                                    val raw = item.safeArrivedAt.trim()
                                    when {
                                        raw.isBlank() || raw.equals("null", ignoreCase = true) -> "Arrived: Counter Queue"
                                        raw.contains("T") -> {
                                            try {
                                                val timePart = raw.substringAfter("T").take(5)
                                                val datePart = raw.substringBefore("T").takeLast(5)
                                                "Arrived: $datePart $timePart"
                                            } catch (e: Exception) {
                                                "Arrived: ${raw.take(16)}"
                                            }
                                        }
                                        else -> "Arrived: $raw"
                                    }
                                }

                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Default.AccessTime, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = arrivalText,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                Spacer(modifier = Modifier.width(8.dp))

                                if (item.requestId?.isNotBlank() == true) {
                                    IconButton(
                                        onClick = { onNavigateToEmergencyDetail(item.requestId) },
                                        modifier = Modifier.size(30.dp)
                                    ) {
                                        Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = "View SOS", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                                    }
                                    IconButton(
                                        onClick = { onNavigateToChat(item.requestId) },
                                        modifier = Modifier.size(30.dp)
                                    ) {
                                        Icon(Icons.AutoMirrored.Outlined.Chat, contentDescription = "Open Chat", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                                    }
                                }
                                Button(
                                    onClick = { selectedItemForVerification = item },
                                    colors = ButtonDefaults.buttonColors(containerColor = statusAvailableColor()),
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp),
                                    modifier = Modifier.height(30.dp)
                                ) {
                                    Icon(Icons.Default.Verified, contentDescription = null, modifier = Modifier.size(14.dp), tint = Color.White)
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Certify", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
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

        // Verification Dialog
        selectedItemForVerification?.let { item ->
            VerificationActionDialog(
                item = item,
                onDismiss = { selectedItemForVerification = null },
                onVerified = {
                    selectedItemForVerification = null
                    loadPending()
                }
            )
        }

        // Onboard Walk-In Donor Dialog
        if (showOnboardDialog) {
            OnboardWalkInDonorDialog(
                onDismiss = { showOnboardDialog = false },
                onSuccess = {
                    showOnboardDialog = false
                    coroutineScope.launch { snackbarHostState.showSnackbar("Walk-in donor enrolled into live rescue pool.") }
                }
            )
        }
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VerificationActionDialog(
    item: PendingVerificationItem,
    onDismiss: () -> Unit,
    onVerified: () -> Unit
) {
    val coroutineScope = rememberCoroutineScope()
    val apiRepo = remember { ApiRepository.getInstance() }

    var doctorName by remember { mutableStateOf("Dr. Ramesh Senapati") }
    var doctorRegNo by remember { mutableStateOf("OD-MCI-48291") }
    var enteredHandshakeCode by remember { mutableStateOf(item.safeHandshakeCode) }
    var unitsDonated by remember { mutableStateOf(1) }
    var isOverride by remember { mutableStateOf(false) }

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
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.VerifiedUser, contentDescription = null, tint = statusAvailableColor())
                Spacer(modifier = Modifier.width(8.dp))
                Text("Certify Blood Donation", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = heroBlushContainerColor(),
                border = androidx.compose.foundation.BorderStroke(0.5.dp, heroBlushBorderColor())
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Donor: ${item.safeDonorName} (${item.safeBloodGroup})", fontWeight = FontWeight.Bold)
                    Text("Patient: ${item.safePatientName}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        text = if (item.safeHandshakeCode.isNotBlank()) "Expected PIN: ${item.safeHandshakeCode}" else "Expected PIN: None (Use Override)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            errorMessage?.let {
                Text(text = it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }

            TextField(
                value = enteredHandshakeCode,
                onValueChange = { enteredHandshakeCode = it },
                label = { Text("Donor 4-Digit Handshake PIN") },
                leadingIcon = { Icon(Icons.Outlined.Pin, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = tonalTextFieldColors()
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { isOverride = !isOverride }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(checked = isOverride, onCheckedChange = { isOverride = it })
                Spacer(modifier = Modifier.width(4.dp))
                Column {
                    Text("Coordinator Desk Override", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Text("Bypass PIN if donor cannot access mobile device", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                }
            }

            TextField(
                value = doctorName,
                onValueChange = { doctorName = it },
                label = { Text("Supervising Medical Officer") },
                leadingIcon = { Icon(Icons.Outlined.Person, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = tonalTextFieldColors()
            )

            TextField(
                value = doctorRegNo,
                onValueChange = { doctorRegNo = it },
                label = { Text("Doctor Medical Registration No.") },
                leadingIcon = { Icon(Icons.Outlined.Badge, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = tonalTextFieldColors()
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Units Donated", modifier = Modifier.weight(1f), fontWeight = FontWeight.Medium)
                FilledTonalIconButton(onClick = { if (unitsDonated > 1) unitsDonated-- }, enabled = unitsDonated > 1) {
                    Icon(Icons.Default.Remove, contentDescription = "Decrease")
                }
                Text("$unitsDonated", fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.padding(horizontal = 14.dp))
                FilledTonalIconButton(onClick = { if (unitsDonated < 4) unitsDonated++ }, enabled = unitsDonated < 4) {
                    Icon(Icons.Default.Add, contentDescription = "Increase")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f).height(50.dp),
                    shape = RoundedCornerShape(14.dp)
                ) { Text("Cancel") }
                Button(
                    onClick = {
                        if (doctorName.isBlank() || doctorRegNo.isBlank()) {
                            errorMessage = "Doctor name and registration number are required"
                            return@Button
                        }
                        if (item.safeDonorId.isBlank() || item.safeRequestId.isBlank()) {
                            errorMessage = "Invalid donor or emergency record ID."
                            return@Button
                        }
                        isSubmitting = true
                        coroutineScope.launch {
                            when (val res = apiRepo.verifyDonation(
                                emergencyId = item.safeRequestId,
                                donorId = item.safeDonorId,
                                doctorName = doctorName.trim(),
                                doctorRegNo = doctorRegNo.trim(),
                                units = unitsDonated,
                                handshakeCode = enteredHandshakeCode.trim(),
                                isOverride = isOverride
                            )) {
                                is NetworkResult.Success -> {
                                    isSubmitting = false
                                    onVerified()
                                }
                                is NetworkResult.Error -> {
                                    isSubmitting = false
                                    errorMessage = res.message
                                }
                                is NetworkResult.Loading -> {}
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = statusAvailableColor(), contentColor = Color.White),
                    enabled = !isSubmitting,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1.4f).height(50.dp)
                ) {
                    if (isSubmitting) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                    } else {
                        Text("Sign & Certify", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OnboardWalkInDonorDialog(
    onDismiss: () -> Unit,
    onSuccess: () -> Unit
) {
    val coroutineScope = rememberCoroutineScope()
    val apiRepo = remember { ApiRepository.getInstance() }

    var name by remember { mutableStateOf("") }
    var mobile by remember { mutableStateOf("") }
    var bloodGroup by remember { mutableStateOf("O+") }
    var gender by remember { mutableStateOf("Male") }
    var cityId by remember { mutableStateOf<String?>(null) }
    var cities by remember { mutableStateOf<List<CityModel>>(emptyList()) }

    var isSubmitting by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        when (val res = apiRepo.getCities()) {
            is NetworkResult.Success -> {
                cities = res.data
                cityId = res.data.firstOrNull()?.id
            }
            else -> {}
        }
    }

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
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.PersonAdd, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Onboard Walk-In Donor", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }

            errorMessage?.let {
                Text(text = it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }

            TextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Donor Full Name") },
                leadingIcon = { Icon(Icons.Outlined.Person, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = tonalTextFieldColors()
            )

            TextField(
                value = mobile,
                onValueChange = { mobile = it.filter { ch -> ch.isDigit() }.take(10) },
                label = { Text("Mobile Number (10 Digits)") },
                prefix = { Text("+91 ") },
                leadingIcon = { Icon(Icons.Outlined.Phone, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = tonalTextFieldColors()
            )

            Text("Blood Group", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("A+", "B+", "O+", "AB+").forEach { bg ->
                    val selected = bloodGroup == bg
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { bloodGroup = bg },
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(bg, fontWeight = FontWeight.Bold, color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }
            }

            Text("Gender", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Male", "Female", "Other").forEach { g ->
                    val selected = gender == g
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { gender = g },
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) heroBlushContainerColor() else MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                g,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f).height(50.dp),
                    shape = RoundedCornerShape(14.dp)
                ) { Text("Cancel") }
                Button(
                    onClick = {
                        if (name.isBlank() || mobile.isBlank()) {
                            errorMessage = "Donor name and mobile are required"
                            return@Button
                        }
                        isSubmitting = true
                        coroutineScope.launch {
                            val cleanMobile = "+91 ${mobile.replace(Regex("[^0-9]"), "")}"
                            when (val res = apiRepo.onboardWalkInDonor(
                                name = name.trim(),
                                mobile = cleanMobile,
                                bloodGroup = bloodGroup,
                                cityId = cityId,
                                gender = gender
                            )) {
                                is NetworkResult.Success -> {
                                    isSubmitting = false
                                    onSuccess()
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
                    enabled = !isSubmitting,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1.4f).height(50.dp)
                ) {
                    if (isSubmitting) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 2.dp)
                    } else {
                        Text("Enrol Donor", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
