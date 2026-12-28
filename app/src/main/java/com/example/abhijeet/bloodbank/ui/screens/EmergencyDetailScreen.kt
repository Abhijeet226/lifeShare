package com.example.abhijeet.bloodbank.ui.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import android.graphics.Bitmap
import android.location.Location
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.ui.viewinterop.AndroidView
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.XYTileSource
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import java.io.File

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.abhijeet.bloodbank.data.model.*
import com.example.abhijeet.bloodbank.data.repository.ApiRepository
import com.example.abhijeet.bloodbank.data.repository.DataManager
import com.example.abhijeet.bloodbank.data.repository.LocationHelper
import com.example.abhijeet.bloodbank.ui.components.ShimmerEmergencyRow
import com.example.abhijeet.bloodbank.ui.theme.*
import com.google.gson.JsonObject
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.launch

private val PREVIEW_HUMANITARIAN_HOT = XYTileSource(
    "HOT-Preview",
    1,
    19,
    256,
    ".png",
    arrayOf(
        "https://a.tile.openstreetmap.fr/hot/",
        "https://b.tile.openstreetmap.fr/hot/",
        "https://c.tile.openstreetmap.fr/hot/"
    )
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EmergencyDetailScreen(
    emergencyId: String,
    onNavigateBack: () -> Unit,
    onNavigateToChat: (String) -> Unit,
    onNavigateToTracking: (String) -> Unit,
    onNavigateToCertificate: (String) -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val apiRepo = remember { ApiRepository.getInstance() }
    val dataManager = remember { DataManager.getInstance(context) }
    val currentUser = remember { dataManager.getCurrentUser() }
    val snackbarHostState = remember { SnackbarHostState() }

    var detailResponse by remember { mutableStateOf<EmergencyDetailResponse?>(null) }
    var unavailableMessage by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var isRefreshing by remember { mutableStateOf(false) }
    var isActionLoading by remember { mutableStateOf(false) }
    var showCancelDialog by remember { mutableStateOf(false) }

    fun loadDetail(manualRefresh: Boolean = false) {
        if (manualRefresh) isRefreshing = true
        coroutineScope.launch {
            when (val res = apiRepo.getEmergencyDetail(emergencyId)) {
                is NetworkResult.Success -> {
                    if (res.data.emergency == null) {
                        detailResponse = null
                        unavailableMessage = "This emergency post is no longer present."
                    } else {
                        detailResponse = res.data
                        unavailableMessage = null
                    }
                    isLoading = false
                }
                is NetworkResult.Error -> {
                    isLoading = false
                    if (detailResponse?.emergency == null) {
                        unavailableMessage = res.message.ifBlank {
                            "This emergency post is no longer present."
                        }
                    }
                }
                is NetworkResult.Loading -> {}
            }
            isRefreshing = false
        }
    }

    fun submitJourney(action: String) {
        isActionLoading = true
        coroutineScope.launch {
            val userLoc = dataManager.getLastKnownLocation()
            when (val res = apiRepo.updateJourneyStatus(emergencyId, action, userLoc?.first, userLoc?.second)) {
                is NetworkResult.Success -> {
                    isActionLoading = false
                    snackbarHostState.showSnackbar(res.data)
                    loadDetail()
                }
                is NetworkResult.Error -> {
                    isActionLoading = false
                    snackbarHostState.showSnackbar(res.message)
                }
                is NetworkResult.Loading -> {}
            }
        }
    }

    var showFulfillDialog by remember { mutableStateOf(false) }

    fun doFulfillEmergency() {
        isActionLoading = true
        coroutineScope.launch {
            when (val res = apiRepo.resolveEmergency(emergencyId)) {
                is NetworkResult.Success -> {
                    isActionLoading = false
                    snackbarHostState.showSnackbar("Emergency marked as Fulfilled! Thank you to all donors.")
                    loadDetail()
                }
                is NetworkResult.Error -> {
                    isActionLoading = false
                    snackbarHostState.showSnackbar(res.message)
                }
                is NetworkResult.Loading -> {}
            }
        }
    }

    fun doCancelEmergency() {
        isActionLoading = true
        coroutineScope.launch {
            when (val res = apiRepo.cancelEmergency(emergencyId)) {
                is NetworkResult.Success -> {
                    isActionLoading = false
                    Toast.makeText(context, "Emergency broadcast resolved/cancelled.", Toast.LENGTH_SHORT).show()
                    onNavigateBack()
                }
                is NetworkResult.Error -> {
                    isActionLoading = false
                    snackbarHostState.showSnackbar(res.message)
                }
                is NetworkResult.Loading -> {}
            }
        }
    }

    fun shareEmergencySos(em: EmergencyRequest) {
        val shareBody = """
            🚨 URGENT: Voluntary Blood Needed!
            Patient: ${em.patientName}
            Blood Group: ${em.bloodGroup} (Transfusion Required)
            Units Needed: ${em.unitsRequired} Unit(s)
            Hospital: ${em.hospital}
            Address: ${em.hospitalAddress.ifBlank { em.city }}
            Urgency: ${em.urgency}
            
            Respond or coordinate directly on LifeShare:
            https://lifeshare-74c2.onrender.com/emergency/${em.id}
            lifeshare://emergency/${em.id}
        """.trimIndent()

        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            putExtra(Intent.EXTRA_TEXT, shareBody)
            type = "text/plain"
        }
        context.startActivity(Intent.createChooser(sendIntent, "Broadcast Emergency SOS via WhatsApp / SMS"))
    }

    fun shareMilestone(patientName: String, hospital: String, bloodGroup: String) {
        val shareBody = """
            LifeShare Voluntary Blood Donor Milestone
            I just successfully completed a voluntary blood donation for $patientName ($bloodGroup) at $hospital.
            
            Every drop counts. Join the voluntary life-saving network on LifeShare:
            https://lifeshare-74c2.onrender.com/emergency/$emergencyId
        """.trimIndent()

        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            putExtra(Intent.EXTRA_TEXT, shareBody)
            type = "text/plain"
        }
        context.startActivity(Intent.createChooser(sendIntent, "Share Donation Milestone"))
    }

    fun openTurnByTurnNavigation(lat: Double, lng: Double, label: String) {
        val geoUri = Uri.parse("geo:$lat,$lng?q=${Uri.encode(label)}")
        val mapIntent = Intent(Intent.ACTION_VIEW, geoUri).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        try {
            context.startActivity(mapIntent)
        } catch (_: Exception) {
            try {
                val webUri = Uri.parse("https://www.google.com/maps/dir/?api=1&destination=$lat,$lng")
                context.startActivity(Intent(Intent.ACTION_VIEW, webUri))
            } catch (_: Exception) {
                coroutineScope.launch { snackbarHostState.showSnackbar("No maps app available") }
            }
        }
    }

    var userCurrentLocation by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    var isGeofenceChecking by remember { mutableStateOf(false) }

    fun checkGeofenceProximity() {
        isGeofenceChecking = true
        coroutineScope.launch {
            val loc = LocationHelper.getCurrentLocation(context) ?: dataManager.getLastKnownLocation()
            userCurrentLocation = loc
            isGeofenceChecking = false
        }
    }

    LaunchedEffect(emergencyId) {
        checkGeofenceProximity()
        while (true) {
            if (unavailableMessage != null) break
            loadDetail()
            kotlinx.coroutines.delay(5000L)
        }
    }

    Scaffold(
        snackbarHost = { com.example.abhijeet.bloodbank.ui.components.LifeShareSnackbarHost(snackbarHostState) },
        bottomBar = {
            val activeEmergency = detailResponse?.emergency
            val isReqOrCoord = activeEmergency != null && unavailableMessage == null &&
                (detailResponse?.isRequester == true || currentUser?.isCoordinator == true || currentUser?.isAdmin == true)
            val isDonorView = activeEmergency != null && unavailableMessage == null && !isReqOrCoord
            val emStatusUpper = activeEmergency?.status?.uppercase().orEmpty()
            val isClosedEm = emStatusUpper in setOf("FULFILLED", "COMPLETED", "DONATION_COMPLETED", "CANCELLED", "EXPIRED")

            if (isReqOrCoord && !isClosedEm) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shadowElevation = 0.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.fillMaxWidth().navigationBarsPadding()) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = { showCancelDialog = true },
                                modifier = Modifier.height(48.dp),
                                shape = RoundedCornerShape(14.dp),
                                enabled = !isActionLoading
                            ) {
                                Text("Cancel", color = MaterialTheme.colorScheme.error, maxLines = 1, softWrap = false)
                            }
                            Button(
                                onClick = { showFulfillDialog = true },
                                modifier = Modifier.weight(1f).height(48.dp),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = statusAvailableColor()),
                                enabled = !isActionLoading
                            ) {
                                Icon(Icons.Default.CheckCircle, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Mark Fulfilled", fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
            } else if (isDonorView) {
                val barJourneyState = JourneyState.fromString(detailResponse?.myJourney?.status)
                if (barJourneyState in listOf(
                        JourneyState.NOTIFIED,
                        JourneyState.VIEWED,
                        JourneyState.ACCEPTED,
                        JourneyState.TRAVELLING,
                        JourneyState.COMPLETED,
                        JourneyState.DONATED
                    )
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shadowElevation = 0.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.fillMaxWidth().navigationBarsPadding()) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp)
                            ) {
                                when (barJourneyState) {
                                    JourneyState.NOTIFIED, JourneyState.VIEWED -> {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            OutlinedButton(
                                                onClick = { submitJourney("DECLINED") },
                                                modifier = Modifier.height(48.dp),
                                                shape = RoundedCornerShape(14.dp),
                                                enabled = !isActionLoading
                                            ) {
                                                Text("Decline", maxLines = 1, softWrap = false)
                                            }
                                            Button(
                                                onClick = { submitJourney("ACCEPTED") },
                                                modifier = Modifier.weight(1f).height(48.dp),
                                                shape = RoundedCornerShape(14.dp),
                                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary),
                                                enabled = !isActionLoading
                                            ) {
                                                Text("Accept SOS", fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, softWrap = false)
                                            }
                                        }
                                    }
                                    JourneyState.ACCEPTED -> {
                                        Button(
                                            onClick = { submitJourney("TRAVELLING") },
                                            modifier = Modifier.fillMaxWidth().height(48.dp),
                                            shape = RoundedCornerShape(14.dp),
                                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary),
                                            enabled = !isActionLoading
                                        ) {
                                            Icon(Icons.Default.DirectionsCar, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text("Start Journey to Hospital", fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, softWrap = false)
                                        }
                                    }
                                    JourneyState.TRAVELLING -> {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            FilledTonalButton(
                                                onClick = { onNavigateToTracking(emergencyId) },
                                                modifier = Modifier.height(48.dp),
                                                shape = RoundedCornerShape(14.dp)
                                            ) {
                                                Icon(Icons.Default.Map, contentDescription = null, modifier = Modifier.size(18.dp))
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text("GPS Map", maxLines = 1, softWrap = false)
                                            }
                                            Button(
                                                onClick = { submitJourney("ARRIVED") },
                                                modifier = Modifier.weight(1f).height(48.dp),
                                                shape = RoundedCornerShape(14.dp),
                                                colors = ButtonDefaults.buttonColors(containerColor = statusAvailableColor()),
                                                enabled = !isActionLoading
                                            ) {
                                                Icon(Icons.Default.CheckCircle, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text("I've Arrived", fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, softWrap = false)
                                            }
                                        }
                                    }
                                    JourneyState.COMPLETED, JourneyState.DONATED -> {
                                        Button(
                                            onClick = {
                                                shareMilestone(activeEmergency.patientName, activeEmergency.hospital, activeEmergency.bloodGroup)
                                            },
                                            modifier = Modifier.fillMaxWidth().height(48.dp),
                                            shape = RoundedCornerShape(14.dp),
                                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary)
                                        ) {
                                            Icon(Icons.Default.Share, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text("Share Donation Milestone", color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                                        }
                                    }
                                    else -> {}
                                }
                            }
                        }
                    }
                }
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
                        IconButton(onClick = onNavigateBack, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Emergency Coordination",
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    }

                    detailResponse?.emergency?.let { em ->
                        val topIsReq = detailResponse?.isRequester == true
                        val topIsCoord = currentUser?.isCoordinator == true || currentUser?.isAdmin == true
                        val topJourneyStep = JourneyState.fromString(detailResponse?.myJourney?.status).stepNumber
                        val topCanChat = topIsReq || topIsCoord || topJourneyStep >= 2
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (topCanChat) {
                                IconButton(onClick = { onNavigateToChat(emergencyId) }, modifier = Modifier.size(48.dp)) {
                                    Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = "Live Chat", tint = MaterialTheme.colorScheme.primary)
                                }
                            }
                            IconButton(onClick = { shareEmergencySos(em) }, modifier = Modifier.size(48.dp)) {
                                Icon(Icons.Default.Share, contentDescription = "Share SOS", tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }
        }
    ) { padding ->
        if (isLoading) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                repeat(3) { ShimmerEmergencyRow() }
            }
        } else if (detailResponse?.emergency == null || unavailableMessage != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shadowElevation = 0.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                            modifier = Modifier.size(64.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Outlined.EventBusy, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
                            }
                        }
                        Text(
                            text = "Post No Longer Available",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = unavailableMessage ?: "This emergency post is no longer present. It may have been fulfilled, cancelled, or removed.",
                            style = MaterialTheme.typography.bodySmall,
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Button(
                            onClick = onNavigateBack,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary)
                        ) {
                            Text("Back to SOS Feed", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        } else {
            val emergency = detailResponse?.emergency ?: return@Scaffold
            val journey = detailResponse?.myJourney
            val isRequester = detailResponse?.isRequester == true
            val isCoordinator = currentUser?.isCoordinator == true || currentUser?.isAdmin == true
            val journeyState = JourneyState.fromString(journey?.status)
            val canAccessLiveOps = isRequester || isCoordinator || journeyState.stepNumber >= 2

            PullToRefreshBox(
                isRefreshing = isRefreshing,
                onRefresh = { loadDetail(manualRefresh = true) },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
            ) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    contentPadding = PaddingValues(top = 6.dp, bottom = 36.dp)
                ) {
                // Header Hero Card (Soft blush-pink spotlight on neutral canvas)
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = heroBlushContainerColor()),
                        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                        border = BorderStroke(0.5.dp, heroBlushBorderColor())
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Top
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = emergency.patientName.ifBlank { "Patient in Need" },
                                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Default.LocalHospital, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(15.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = emergency.hospital.ifBlank { "Hospital" },
                                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                        )
                                    }
                                    if (emergency.hospitalAddress.isNotBlank()) {
                                        Text(
                                            text = emergency.hospitalAddress,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                                            maxLines = 2,
                                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(top = 2.dp)
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.width(12.dp))

                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.primary
                                ) {
                                    Text(
                                        text = emergency.bloodGroup,
                                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp),
                                        color = Color.White,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 16.sp,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(12.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = if (emergency.isCritical) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                                ) {
                                    Text(
                                        text = emergency.urgency,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = if (emergency.isCritical) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primary
                                    )
                                }

                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f)
                                ) {
                                    Text(
                                        text = emergency.statusDisplay,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(14.dp))

                            // Unit Fulfillment Progress Indicator
                            val reqUnits = emergency.unitsRequired.coerceAtLeast(1)
                            val fldUnits = emergency.unitsFulfilled
                            val progress = (fldUnits.toFloat() / reqUnits.toFloat()).coerceIn(0f, 1f)

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Blood Units: $fldUnits / $reqUnits Fulfilled",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = if (fldUnits >= reqUnits) statusAvailableColor() else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "${(progress * 100).toInt()}%",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = if (fldUnits >= reqUnits) statusAvailableColor() else MaterialTheme.colorScheme.primary
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            LinearProgressIndicator(
                                progress = { progress },
                                modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                                color = if (fldUnits >= reqUnits) statusAvailableColor() else MaterialTheme.colorScheme.primary,
                                trackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                            )

                            Spacer(modifier = Modifier.height(14.dp))
                            HorizontalDivider(
                                thickness = 0.5.dp,
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                            )
                            Spacer(modifier = Modifier.height(10.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val donorCount = emergency.acceptedCount
                                Text(
                                    text = "$donorCount ${if (donorCount == 1) "Donor" else "Donors"} Responded",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )

                                // Turn-by-Turn Navigation Button
                                FilledTonalButton(
                                    onClick = {
                                        val lat = emergency.hospitalLatitude
                                        val lng = emergency.hospitalLongitude
                                        openTurnByTurnNavigation(lat, lng, emergency.hospital.ifBlank { "Hospital" })
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Icon(Icons.Default.Directions, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Navigate", fontSize = 12.sp, maxLines = 1, softWrap = false)
                                }
                            }

                            // Google Messages-style Mini Hospital Map Preview
                            val mapLat = emergency.hospitalLatitude
                            val mapLng = emergency.hospitalLongitude
                            if (mapLat != 0.0 && mapLng != 0.0) {
                                Spacer(modifier = Modifier.height(12.dp))
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(124.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable {
                                            openTurnByTurnNavigation(mapLat, mapLng, emergency.hospital.ifBlank { "Hospital" })
                                        }
                                ) {
                                    AndroidView(
                                        modifier = Modifier.fillMaxSize(),
                                        factory = { ctx ->
                                            val osmConfig = Configuration.getInstance()
                                            val prefs = ctx.getSharedPreferences("${ctx.packageName}_preferences", android.content.Context.MODE_PRIVATE)
                                            osmConfig.load(ctx, prefs)
                                            osmConfig.userAgentValue = "LifeShare-EmergencyDonorTracking/2.1 (contact: abhijeet.pradhan226@gmail.com; android)"
                                            val osmBasePath = File(ctx.cacheDir, "osmdroid")
                                            val osmTilesPath = File(osmBasePath, "tiles")
                                            if (!osmTilesPath.exists()) osmTilesPath.mkdirs()
                                            osmConfig.osmdroidBasePath = osmBasePath
                                            osmConfig.osmdroidTileCache = osmTilesPath

                                            MapView(ctx).apply {
                                                setTileSource(PREVIEW_HUMANITARIAN_HOT)
                                                setMultiTouchControls(false)
                                                isTilesScaledToDpi = true
                                                zoomController.setVisibility(org.osmdroid.views.CustomZoomButtonsController.Visibility.NEVER)
                                                controller.setZoom(15.0)
                                                controller.setCenter(GeoPoint(mapLat, mapLng))
                                                setOnTouchListener { _, _ -> true }
                                                onResume()
                                            }
                                        },
                                        update = { map ->
                                            map.controller.setCenter(GeoPoint(mapLat, mapLng))
                                        }
                                    )
                                    // Centered hospital pin
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.primary,
                                        border = BorderStroke(2.dp, Color.White),
                                        shadowElevation = 3.dp,
                                        modifier = Modifier.size(30.dp).align(Alignment.Center)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(Icons.Default.LocalHospital, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                        }
                                    }
                                    // Subtle bottom-left location chip
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                                        modifier = Modifier.align(Alignment.BottomStart).padding(8.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(12.dp))
                                            Text(
                                                text = emergency.city.ifBlank { "Open in Maps" },
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Dynamic GPS Geofenced 2FA Handshake Pass (Visible when ARRIVED or Handshake Code is generated)
                if (journeyState == JourneyState.ARRIVED && !journey?.handshakeCode.isNullOrBlank()) {
                    item {
                        val distMeters = remember(userCurrentLocation, emergency.hospitalLatitude, emergency.hospitalLongitude) {
                        val loc = userCurrentLocation
                        if (loc != null) {
                            val results = FloatArray(1)
                            Location.distanceBetween(
                                loc.first,
                                loc.second,
                                emergency.hospitalLatitude,
                                emergency.hospitalLongitude,
                                results
                            )
                            results[0]
                        } else null
                    }
                    val isWithinGeofence = distMeters == null || distMeters <= 500f

                    val qrPayloadJson = remember(journey?.handshakeCode, emergency.id, currentUser?.id) {
                        JsonObject().apply {
                            addProperty("type", "LIFESHARE_DONOR_HANDSHAKE")
                            addProperty("emergencyId", emergency.id)
                            addProperty("donorId", currentUser?.id.orEmpty())
                            addProperty("donorName", currentUser?.name ?: "Voluntary Donor")
                            addProperty("bloodGroup", currentUser?.bloodGroup ?: emergency.bloodGroup)
                            addProperty("handshakeCode", journey?.handshakeCode.orEmpty())
                            addProperty("hospital", emergency.hospital)
                            addProperty("timestamp", System.currentTimeMillis())
                        }.toString()
                    }

                    val qrBitmap = remember(qrPayloadJson, isWithinGeofence) {
                        if (isWithinGeofence && !journey?.handshakeCode.isNullOrBlank()) {
                            try {
                                val writer = QRCodeWriter()
                                val bitMatrix = writer.encode(qrPayloadJson, BarcodeFormat.QR_CODE, 512, 512)
                                val w = bitMatrix.width
                                val h = bitMatrix.height
                                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565)
                                for (x in 0 until w) {
                                    for (y in 0 until h) {
                                        bmp.setPixel(x, y, if (bitMatrix[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
                                    }
                                }
                                bmp
                            } catch (e: Exception) {
                                null
                            }
                        } else null
                    }

                    Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(22.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = if (isWithinGeofence) heroBlushContainerColor() else MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f)
                            ),
                            border = if (isWithinGeofence) BorderStroke(0.5.dp, heroBlushBorderColor()) else null,
                            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(20.dp).fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        if (isWithinGeofence) Icons.Default.VerifiedUser else Icons.Default.Lock,
                                        contentDescription = null,
                                        tint = if (isWithinGeofence) statusAvailableColor() else MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (isWithinGeofence) "HOSPITAL DESK 2FA PASS (GEOFENCE VERIFIED)" else "HOSPITAL DESK 2FA PASS LOCKED",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = if (isWithinGeofence) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.primary,
                                        letterSpacing = 1.2.sp
                                    )
                                }

                                Spacer(modifier = Modifier.height(12.dp))

                                if (isWithinGeofence) {
                                    // Scannable Dynamic QR Code
                                    if (qrBitmap != null) {
                                        Surface(
                                            shape = RoundedCornerShape(16.dp),
                                            color = Color.White,
                                            shadowElevation = 0.dp,
                                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                                            modifier = Modifier.padding(bottom = 12.dp)
                                        ) {
                                            Image(
                                                bitmap = qrBitmap.asImageBitmap(),
                                                contentDescription = "Desk 2FA QR Pass",
                                                modifier = Modifier
                                                    .size(175.dp)
                                                    .padding(12.dp)
                                            )
                                        }
                                    }

                                    // 4-Digit Handshake PIN
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = MaterialTheme.colorScheme.surface,
                                        shadowElevation = 0.dp
                                    ) {
                                        Text(
                                            text = journey?.handshakeCode.orEmpty(),
                                            modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                                            style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.ExtraBold),
                                            color = MaterialTheme.colorScheme.primary,
                                            letterSpacing = 8.sp,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }

                                    Spacer(modifier = Modifier.height(10.dp))
                                    Text(
                                        text = "Present this QR Code or 4-digit PIN to the hospital blood bank desk coordinator to certify your donation.",
                                        style = MaterialTheme.typography.bodySmall,
                                        textAlign = TextAlign.Center,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                } else {
                                    // Outside Geofence Protection View
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
                                        modifier = Modifier.size(54.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(Icons.Default.LocationOff, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(10.dp))
                                    Text(
                                        text = "Arrival Geofence Protection",
                                        fontWeight = FontWeight.Bold,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = "You are currently ${distMeters?.let { "%.1f km".format(it / 1000f) } ?: "outside"} away from ${emergency.hospital}. The 2FA QR Code & PIN unlock automatically once you arrive within 500 meters of the hospital desk.",
                                        style = MaterialTheme.typography.bodySmall,
                                        textAlign = TextAlign.Center,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )

                                    Spacer(modifier = Modifier.height(12.dp))
                                    OutlinedButton(
                                        onClick = { checkGeofenceProximity() },
                                        enabled = !isGeofenceChecking,
                                        shape = RoundedCornerShape(12.dp)
                                    ) {
                                        if (isGeofenceChecking) {
                                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Checking GPS...", fontSize = 12.sp)
                                        } else {
                                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Refresh GPS Proximity", fontSize = 12.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Pixel / Google Order-Tracker Style Donation Journey (Donor View)
                if (!isRequester) {
                    item {
                        var showAllSteps by remember { mutableStateOf(false) }
                        val currentStep = journeyState.stepNumber.coerceIn(1, 5)
                        val isCertified = journeyState == JourneyState.DONATED || journeyState == JourneyState.COMPLETED
                        val stageTitle = when (journeyState) {
                            JourneyState.NOTIFIED, JourneyState.VIEWED -> "Request received"
                            JourneyState.ACCEPTED -> "Emergency accepted"
                            JourneyState.TRAVELLING -> "In transit to hospital"
                            JourneyState.ARRIVED -> "Arrived at hospital"
                            JourneyState.DONATED, JourneyState.COMPLETED -> "Donation certified"
                            else -> "Awaiting action"
                        }
                        val stageHint = when (journeyState) {
                            JourneyState.NOTIFIED, JourneyState.VIEWED -> "Matched with this blood requirement. Tap Accept SOS below when ready."
                            JourneyState.ACCEPTED -> "You're committed to donate. Start your journey when heading to the hospital."
                            JourneyState.TRAVELLING -> "Live GPS tracking is active. Tap I've Arrived at the hospital desk."
                            JourneyState.ARRIVED -> "Show your 2FA handshake pass at the hospital counter for verification."
                            JourneyState.DONATED, JourneyState.COMPLETED -> "Doctor verified & certificate issued. Thank you for saving a life."
                            else -> "Follow the steps below to coordinate smoothly."
                        }
                        val barActiveColor = if (isCertified) statusAvailableColor() else MaterialTheme.colorScheme.primary

                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shadowElevation = 0.dp
                        ) {
                            Column(modifier = Modifier.padding(18.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "DONATION JOURNEY",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            letterSpacing = 0.8.sp
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = stageTitle,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = if (isCertified) statusAvailableColor().copy(alpha = 0.14f) else MaterialTheme.colorScheme.primaryContainer
                                    ) {
                                        Text(
                                            text = "Step $currentStep of 5",
                                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                            fontWeight = FontWeight.Bold,
                                            color = if (isCertified) statusAvailableColor() else MaterialTheme.colorScheme.primary,
                                            maxLines = 1,
                                            softWrap = false,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(14.dp))

                                // 5-segment horizontal pill progress bar
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    for (step in 1..5) {
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(5.dp)
                                                .clip(RoundedCornerShape(3.dp))
                                                .background(
                                                    if (step <= currentStep) barActiveColor
                                                    else MaterialTheme.colorScheme.surfaceContainerHighest
                                                )
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(10.dp))

                                Text(
                                    text = stageHint,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )

                                Spacer(modifier = Modifier.height(8.dp))

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { showAllSteps = !showAllSteps }
                                        .padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = if (showAllSteps) "Hide steps" else "Steps",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Icon(
                                        imageVector = if (showAllSteps) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }

                                AnimatedVisibility(visible = showAllSteps) {
                                    val steps = listOf(
                                        Triple(1, "Request received", journeyState == JourneyState.NOTIFIED || journeyState == JourneyState.VIEWED),
                                        Triple(2, "Emergency accepted", journeyState == JourneyState.ACCEPTED),
                                        Triple(3, "In transit to hospital", journeyState == JourneyState.TRAVELLING),
                                        Triple(4, "Arrived at hospital", journeyState == JourneyState.ARRIVED),
                                        Triple(5, "Donation certified", isCertified)
                                    )
                                    Column(modifier = Modifier.padding(top = 6.dp)) {
                                        steps.forEachIndexed { idx, (stepNum, label, isActive) ->
                                            val isDone = journeyState.stepNumber >= stepNum
                                            val isLast = idx == steps.lastIndex
                                            val dotColor = when {
                                                isDone -> barActiveColor
                                                isActive -> barActiveColor
                                                else -> MaterialTheme.colorScheme.surfaceContainerHighest
                                            }
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(28.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Box(
                                                    modifier = Modifier.width(18.dp).fillMaxHeight(),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    if (!isLast) {
                                                        Box(
                                                            modifier = Modifier
                                                                .width(2.dp)
                                                                .height(14.dp)
                                                                .align(Alignment.BottomCenter)
                                                                .background(
                                                                    if (journeyState.stepNumber > stepNum) barActiveColor
                                                                    else MaterialTheme.colorScheme.surfaceContainerHighest
                                                                )
                                                        )
                                                    }
                                                    if (idx > 0) {
                                                        Box(
                                                            modifier = Modifier
                                                                .width(2.dp)
                                                                .height(14.dp)
                                                                .align(Alignment.TopCenter)
                                                                .background(
                                                                    if (journeyState.stepNumber >= stepNum) barActiveColor
                                                                    else MaterialTheme.colorScheme.surfaceContainerHighest
                                                                )
                                                        )
                                                    }
                                                    Surface(
                                                        shape = CircleShape,
                                                        color = if (isActive && !isCertified) MaterialTheme.colorScheme.surfaceContainerLow else dotColor,
                                                        border = if (isActive && !isCertified) BorderStroke(2.dp, barActiveColor) else null,
                                                        modifier = Modifier.size(if (isActive) 10.dp else 8.dp)
                                                    ) {}
                                                }
                                                Spacer(modifier = Modifier.width(10.dp))
                                                Text(
                                                    text = label,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    fontWeight = if (isActive) FontWeight.Bold else if (isDone) FontWeight.Medium else FontWeight.Normal,
                                                    color = when {
                                                        isActive -> MaterialTheme.colorScheme.onSurface
                                                        isDone -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f)
                                                        else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                                                    },
                                                    maxLines = 1,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                if (isActive) {
                                                    Text(
                                                        text = "Now",
                                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                                        fontWeight = FontWeight.Bold,
                                                        color = barActiveColor
                                                    )
                                                } else if (isDone) {
                                                    Text(
                                                        text = "Done",
                                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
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

                // If Requester or Coordinator View -> Display List of Accepted Donors & Control Actions
                if (isRequester || isCoordinator) {
                    item {
                        val donors = detailResponse?.acceptedDonors.orEmpty()
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 4.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Responding Donors",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                                )
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = "${donors.size} Active",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Bold
                                    )
                                    FilledTonalButton(
                                        onClick = { onNavigateToTracking(emergencyId) },
                                        shape = RoundedCornerShape(10.dp),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                        modifier = Modifier.height(30.dp)
                                    ) {
                                        Icon(Icons.Default.Navigation, contentDescription = null, modifier = Modifier.size(13.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Track Fleet", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                                    }
                                }
                            }

                            if (donors.isEmpty()) {
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(20.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    shadowElevation = 0.dp
                                ) {
                                    Text(
                                        text = "Awaiting response from registered donors in this district...",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(16.dp)
                                    )
                                }
                            } else {
                                donors.forEachIndexed { idx, d ->
                                    Surface(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = segmentedListShape(idx, donors.size),
                                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                                        shadowElevation = 0.dp
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 12.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Surface(
                                                    shape = RoundedCornerShape(10.dp),
                                                    color = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(38.dp)
                                                ) {
                                                    Box(contentAlignment = Alignment.Center) {
                                                        Text(
                                                            text = d.bloodGroup.ifBlank { "O+" },
                                                            color = Color.White,
                                                            fontWeight = FontWeight.Bold,
                                                            fontSize = 12.sp
                                                        )
                                                    }
                                                }
                                                Spacer(modifier = Modifier.width(12.dp))
                                                Column {
                                                    Text(d.name, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                                                    val statusColor = when (d.journeyStatus.uppercase()) {
                                                        "ARRIVED" -> statusAvailableColor()
                                                        "TRAVELLING" -> MaterialTheme.colorScheme.primary
                                                        "COMPLETED", "DONATED" -> statusAvailableColor()
                                                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                                                    }
                                                    Text(
                                                        text = d.journeyStatusDisplay,
                                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                                        color = statusColor
                                                    )
                                                }
                                            }

                                            if (d.phone.isNotBlank()) {
                                                IconButton(
                                                    onClick = {
                                                        try {
                                                            val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${d.phone.trim()}"))
                                                            context.startActivity(intent)
                                                        } catch (_: Exception) {}
                                                    },
                                                    modifier = Modifier.size(38.dp)
                                                ) {
                                                    Icon(Icons.Outlined.Call, contentDescription = "Call Donor", tint = statusAvailableColor(), modifier = Modifier.size(18.dp))
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Duplicate Live Chat / Track Fleet row and stacked Fulfill/Cancel moved to top bar, donor header & sticky bottomBar
            }
            }
        }

        if (showFulfillDialog) {
            AlertDialog(
                onDismissRequest = { showFulfillDialog = false },
                title = { Text("Confirm Emergency Fulfilled?", fontWeight = FontWeight.Bold) },
                text = { Text("This will mark this blood emergency as completely fulfilled and notify all voluntary donors that units have been secured.") },
                confirmButton = {
                    Button(
                        onClick = {
                            showFulfillDialog = false
                            doFulfillEmergency()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = statusAvailableColor())
                    ) {
                        Text("Confirm Fulfilled", color = Color.White)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showFulfillDialog = false }) { Text("Cancel") }
                }
            )
        }

        if (showCancelDialog) {
            AlertDialog(
                onDismissRequest = { showCancelDialog = false },
                title = { Text("Cancel Emergency Broadcast?", fontWeight = FontWeight.Bold) },
                text = { Text("Are you sure you want to cancel this emergency request? Active donors will be notified.") },
                confirmButton = {
                    Button(
                        onClick = {
                            showCancelDialog = false
                            doCancelEmergency()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                    ) {
                        Text("Confirm Cancel", color = Color.White)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showCancelDialog = false }) { Text("Keep Active") }
                }
            )
        }
    }
}

@Composable
fun JourneyStepRow(
    title: String,
    subtitle: String,
    isCompleted: Boolean,
    isActive: Boolean
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            modifier = Modifier.size(28.dp),
            shape = CircleShape,
            color = when {
                isCompleted -> statusAvailableColor()
                isActive -> MaterialTheme.colorScheme.primary
                else -> MaterialTheme.colorScheme.outlineVariant
            }
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (isCompleted) {
                    Icon(Icons.Default.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                } else {
                    Surface(shape = CircleShape, color = Color.White, modifier = Modifier.size(6.dp)) {}
                }
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontWeight = if (isActive || isCompleted) FontWeight.Bold else FontWeight.Normal,
                color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
