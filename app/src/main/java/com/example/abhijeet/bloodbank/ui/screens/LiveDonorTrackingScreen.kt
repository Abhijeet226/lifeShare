package com.example.abhijeet.bloodbank.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.*
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.example.abhijeet.bloodbank.data.model.EmergencyTrackingResponse
import com.example.abhijeet.bloodbank.data.model.NetworkResult
import com.example.abhijeet.bloodbank.data.repository.ApiRepository
import com.example.abhijeet.bloodbank.data.service.DonorLocationBroadcasterService
import com.example.abhijeet.bloodbank.ui.theme.statusAvailableColor
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.XYTileSource
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polygon
import org.osmdroid.views.overlay.Polyline
import java.io.File

private val HUMANITARIAN_HOT = XYTileSource(
    "HumanitarianHOT",
    0, 19, 256, ".png",
    arrayOf(
        "https://a.tile.openstreetmap.fr/hot/",
        "https://b.tile.openstreetmap.fr/hot/",
        "https://c.tile.openstreetmap.fr/hot/"
    ),
    "© OpenStreetMap contributors, Humanitarian OpenStreetMap Team"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LiveDonorTrackingScreen(
    emergencyId: String,
    onNavigateBack: () -> Unit,
    onNavigateToChat: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val apiRepo = remember { ApiRepository.getInstance() }
    val snackbarHostState = remember { SnackbarHostState() }

    var trackingData by remember { mutableStateOf<EmergencyTrackingResponse?>(null) }
    var currentPollingInterval by remember { mutableStateOf(4000L) }
    var mapViewInstance by remember { mutableStateOf<MapView?>(null) }
    var isGpsBroadcasting by remember { mutableStateOf(false) }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { perms ->
        val granted = perms[Manifest.permission.ACCESS_FINE_LOCATION] == true || perms[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) {
            trackingData?.let { track ->
                runCatching {
                    DonorLocationBroadcasterService.startBroadcasting(
                        context = context,
                        emergencyId = emergencyId,
                        hospitalName = track.hospital,
                        hospitalLat = track.hospitalLat,
                        hospitalLng = track.hospitalLng
                    )
                    isGpsBroadcasting = true
                    coroutineScope.launch { snackbarHostState.showSnackbar("Broadcasting Live Transit Location to Hospital Desk") }
                }.onFailure { e ->
                    coroutineScope.launch { snackbarHostState.showSnackbar("Failed to start GPS broadcast: ${e.localizedMessage}") }
                }
            }
        } else {
            coroutineScope.launch { snackbarHostState.showSnackbar("Location permission required to broadcast transit GPS") }
        }
    }

    // Adaptive Geofenced Polling Loop
    LaunchedEffect(emergencyId) {
        while (true) {
            when (val res = apiRepo.getEmergencyTracking(emergencyId)) {
                is NetworkResult.Success -> {
                    trackingData = res.data
                    val track = res.data

                    val minDistanceKm = track.donors.minOfOrNull { it.distanceKm } ?: 10.0
                    currentPollingInterval = when {
                        minDistanceKm <= 1.0 -> 2000L
                        minDistanceKm <= 5.0 -> 4000L
                        else -> 8000L
                    }

                    mapViewInstance?.let { map ->
                        map.overlays.clear()

                        val hospPoint = GeoPoint(track.hospitalLat, track.hospitalLng)

                        // 1. Distinct Hospital Destination Pin (Red Medical Cross)
                        val hospMarker = Marker(map).apply {
                            position = hospPoint
                            title = "🏥 ${track.hospital} (Destination)"
                            snippet = "Verification Counter Desk • ${track.unitsFulfilled}/${track.unitsRequired} Units Secured"
                            icon = createHospitalMarkerBitmap(context)
                            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                        }
                        map.overlays.add(hospMarker)

                        // 2FA Desk Arrival Geofence Perimeter Overlay (500m Radius)
                        runCatching {
                            val geofenceCircle = Polygon(map).apply {
                                points = Polygon.pointsAsCircle(hospPoint, 500.0)
                                fillPaint.color = android.graphics.Color.argb(35, 46, 125, 50)
                                outlinePaint.color = android.graphics.Color.argb(180, 46, 125, 50)
                                outlinePaint.strokeWidth = 3f
                                title = "🏥 Hospital Desk 2FA Geofence (500m Arrival Perimeter)"
                            }
                            map.overlays.add(geofenceCircle)
                        }

                        val geoPoints = mutableListOf<GeoPoint>()
                        geoPoints.add(hospPoint)

                        // 2. Verified Responding Donors & Converging Route Polylines
                        track.donors.forEachIndexed { idx, donor ->
                            val donorPoint = GeoPoint(donor.latitude, donor.longitude)
                            geoPoints.add(donorPoint)

                            val donorMarker = Marker(map).apply {
                                position = donorPoint
                                title = "🚗 ${donor.name} (${donor.bloodGroup}) • En Route"
                                snippet = "ETA ~${donor.etaMinutes}m (${String.format(java.util.Locale.US, "%.1f", donor.distanceKm)} km away)"
                                icon = createDonorMarkerBitmap(context, donor.bloodGroup)
                                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                            }
                            map.overlays.add(donorMarker)

                            // Route Trajectory Polyline
                            val routeLine = Polyline().apply {
                                addPoint(donorPoint)
                                addPoint(hospPoint)
                                outlinePaint.color = if (idx == 0) android.graphics.Color.parseColor("#D32F2F") else android.graphics.Color.parseColor("#1976D2")
                                outlinePaint.strokeWidth = 7.0f
                                outlinePaint.isAntiAlias = true
                            }
                            map.overlays.add(routeLine)
                        }

                        if (geoPoints.size >= 2) {
                            val lats = geoPoints.map { it.latitude }
                            val lons = geoPoints.map { it.longitude }
                            val maxLat = lats.maxOrNull()
                            val minLat = lats.minOrNull()
                            val maxLon = lons.maxOrNull()
                            val minLon = lons.minOrNull()
                            if (maxLat != null && minLat != null && maxLon != null && minLon != null) {
                                val box = BoundingBox(
                                    maxLat + 0.014,
                                    maxLon + 0.012,
                                    minLat - 0.018,
                                    minLon - 0.012
                                )
                                map.zoomToBoundingBox(box, true, 170)
                            } else {
                                map.controller.setCenter(hospPoint)
                            }
                        } else {
                            map.controller.setCenter(hospPoint)
                        }
                        map.invalidate()
                    }
                }
                is NetworkResult.Error -> {}
                is NetworkResult.Loading -> {}
            }
            delay(currentPollingInterval)
        }
    }

    Scaffold(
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
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = padding.calculateBottomPadding())
        ) {
            // OSMDroid Native Android View (edge-to-edge behind status bar)
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    val osmConfig = Configuration.getInstance()
                    val prefs = ctx.getSharedPreferences("${ctx.packageName}_preferences", Context.MODE_PRIVATE)
                    osmConfig.load(ctx, prefs)
                    osmConfig.userAgentValue = "LifeShare-EmergencyDonorTracking/2.1 (contact: abhijeet.pradhan226@gmail.com; android)"
                    val osmBasePath = File(ctx.cacheDir, "osmdroid")
                    val osmTilesPath = File(osmBasePath, "tiles")
                    if (!osmTilesPath.exists()) osmTilesPath.mkdirs()
                    osmConfig.osmdroidBasePath = osmBasePath
                    osmConfig.osmdroidTileCache = osmTilesPath

                    MapView(ctx).apply {
                        setTileSource(HUMANITARIAN_HOT)
                        setMultiTouchControls(true)
                        isTilesScaledToDpi = true
                        controller.setZoom(14.0)
                        controller.setCenter(GeoPoint(20.2289, 85.7770))
                        onResume()
                        mapViewInstance = this
                    }
                },
                update = { map ->
                    mapViewInstance = map
                }
            )

            // Single Google Maps-style Floating Pill Header (saves ~70dp of map area!)
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.96f),
                shadowElevation = 2.dp,
                border = androidx.compose.foundation.BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(onClick = onNavigateBack, modifier = Modifier.size(44.dp)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                    Column(
                        modifier = Modifier.weight(1f).padding(horizontal = 4.dp)
                    ) {
                        Text(
                            text = trackingData?.hospital?.ifBlank { "Live Donor Radar" } ?: "Live Donor Radar",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Surface(
                                shape = androidx.compose.foundation.shape.CircleShape,
                                color = statusAvailableColor(),
                                modifier = Modifier.size(6.dp)
                            ) {}
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = trackingData?.let { "${it.unitsFulfilled}/${it.unitsRequired} units • ${it.donors.size} live" } ?: "Connecting to live radar...",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, fontFeatureSettings = "tnum"),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                            )
                        }
                    }
                    IconButton(
                        onClick = {
                            trackingData?.let { t ->
                                try {
                                    val gmmIntentUri = Uri.parse("google.navigation:q=${t.hospitalLat},${t.hospitalLng}&mode=d")
                                    val mapIntent = Intent(Intent.ACTION_VIEW, gmmIntentUri).apply {
                                        setPackage("com.google.android.apps.maps")
                                    }
                                    context.startActivity(mapIntent)
                                } catch (_: Exception) {
                                    try {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/dir/?api=1&destination=${t.hospitalLat},${t.hospitalLng}")))
                                    } catch (_: Exception) {}
                                }
                            }
                        },
                        modifier = Modifier.size(44.dp)
                    ) {
                        Icon(Icons.Default.Directions, contentDescription = "External Navigation", tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }

            // Right-edge Google Maps-style Recenter Pill
            Surface(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 14.dp),
                shape = androidx.compose.foundation.shape.CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.96f),
                shadowElevation = 2.dp,
                border = androidx.compose.foundation.BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            ) {
                IconButton(
                    onClick = {
                        val track = trackingData
                        if (track != null) {
                            mapViewInstance?.controller?.animateTo(GeoPoint(track.hospitalLat, track.hospitalLng))
                            mapViewInstance?.controller?.setZoom(15.0)
                        } else {
                            mapViewInstance?.controller?.animateTo(GeoPoint(20.2289, 85.7770))
                            mapViewInstance?.controller?.setZoom(14.0)
                        }
                    },
                    modifier = Modifier.size(44.dp)
                ) {
                    Icon(Icons.Default.CenterFocusStrong, contentDescription = "Recenter Map", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                }
            }

            // Fallback Bottom Card when radar data is loading or empty
            if (trackingData == null) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.95f)),
                    elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
                    border = androidx.compose.foundation.BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), color = MaterialTheme.colorScheme.primary, strokeWidth = 2.dp)
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = "Connecting to Transit Radar",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                                )
                            }
                            IconButton(onClick = { onNavigateToChat(emergencyId) }, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = "Team Chat", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            }
                        }
                        Text(
                            text = "Live telemetry locks on automatically as donors proceed to the desk. You can broadcast your location or coordinate via team chat.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = { onNavigateToChat(emergencyId) },
                                modifier = Modifier.weight(1f).height(42.dp),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Team Chat", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                            Button(
                                onClick = {
                                    val hasFine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                                    val hasCoarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
                                    if (hasFine || hasCoarse) {
                                        runCatching {
                                            DonorLocationBroadcasterService.startBroadcasting(
                                                context = context,
                                                emergencyId = emergencyId,
                                                hospitalName = "Emergency Destination Desk",
                                                hospitalLat = 20.2289,
                                                hospitalLng = 85.7770
                                            )
                                            isGpsBroadcasting = true
                                            coroutineScope.launch { snackbarHostState.showSnackbar("Broadcasting Live Transit Location") }
                                        }
                                    } else {
                                        locationPermissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                                    }
                                },
                                modifier = Modifier.weight(1f).height(42.dp),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary)
                            ) {
                                Icon(Icons.Default.GpsFixed, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Broadcast GPS", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White)
                            }
                        }
                    }
                }
            }

            // Bottom Floating Clean Status Summary & Fleet Deck
            trackingData?.let { track ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 10.dp)
                ) {
                    // 1. Horizontal Donor Fleet Cards Deck
                    if (track.donors.isNotEmpty()) {
                        LazyRow(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(track.donors, key = { it.donorId.ifBlank { it.name } }) { donor ->
                                Card(
                                    shape = RoundedCornerShape(16.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                    elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
                                    modifier = Modifier.width(220.dp)
                                ) {
                                    Column(modifier = Modifier.padding(10.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = donor.name,
                                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                                maxLines = 1,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                                            ) {
                                                Text(
                                                    text = donor.bloodGroup,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    fontSize = 11.sp,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(3.dp))
                                        Text(
                                            text = "ETA ~${donor.etaMinutes}m • ${String.format(java.util.Locale.US, "%.1f km", donor.distanceKm)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            OutlinedButton(
                                                onClick = {
                                                    mapViewInstance?.controller?.animateTo(GeoPoint(donor.latitude, donor.longitude))
                                                    mapViewInstance?.controller?.setZoom(16.0)
                                                },
                                                shape = RoundedCornerShape(8.dp),
                                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                                modifier = Modifier.height(28.dp)
                                            ) {
                                                Icon(Icons.Default.MyLocation, contentDescription = null, modifier = Modifier.size(13.dp))
                                                Spacer(modifier = Modifier.width(3.dp))
                                                Text("Focus", fontSize = 10.sp)
                                            }

                                            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                                IconButton(
                                                    onClick = { onNavigateToChat(emergencyId) },
                                                    modifier = Modifier.size(28.dp)
                                                ) {
                                                    Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = "Chat", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                                                }
                                                if (donor.phone.isNotBlank()) {
                                                    IconButton(
                                                        onClick = {
                                                            try {
                                                                val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${donor.phone.trim()}"))
                                                                context.startActivity(intent)
                                                            } catch (_: Exception) {}
                                                        },
                                                        modifier = Modifier.size(28.dp)
                                                    ) {
                                                        Icon(Icons.Default.Call, contentDescription = "Call", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 2. Main Tracking Summary & Actions Card
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                        border = androidx.compose.foundation.BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                    ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // Slim closest-ETA line (hospital name already lives in floating top pill)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                val closestDonor = track.donors.minByOrNull { it.distanceKm }
                                val subtext = if (closestDonor != null) {
                                    "Closest ETA ~${closestDonor.etaMinutes}m • ${String.format(java.util.Locale.US, "%.1f", closestDonor.distanceKm)} km"
                                } else {
                                    "Awaiting donor transit updates..."
                                }
                                Text(
                                    text = subtext,
                                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                            }
                        }

                        // Action Controls
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = {
                                    if (isGpsBroadcasting) {
                                        runCatching {
                                            DonorLocationBroadcasterService.stopBroadcasting(context)
                                        }
                                        isGpsBroadcasting = false
                                        coroutineScope.launch { snackbarHostState.showSnackbar("Live GPS Broadcast Stopped") }
                                    } else {
                                        val hasFine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                                        val hasCoarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
                                        if (hasFine || hasCoarse) {
                                            runCatching {
                                                DonorLocationBroadcasterService.startBroadcasting(
                                                    context = context,
                                                    emergencyId = emergencyId,
                                                    hospitalName = track.hospital,
                                                    hospitalLat = track.hospitalLat,
                                                    hospitalLng = track.hospitalLng
                                                )
                                                isGpsBroadcasting = true
                                                coroutineScope.launch { snackbarHostState.showSnackbar("Broadcasting Live Transit Location to Hospital Desk") }
                                            }.onFailure { e ->
                                                coroutineScope.launch { snackbarHostState.showSnackbar("Unable to start GPS broadcast: ${e.localizedMessage}") }
                                            }
                                        } else {
                                            locationPermissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                                        }
                                    }
                                },
                                modifier = Modifier.weight(1f).height(46.dp),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (isGpsBroadcasting) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = if (isGpsBroadcasting) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            ) {
                                Icon(
                                    if (isGpsBroadcasting) Icons.Default.LocationOff else Icons.Default.GpsFixed,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    if (isGpsBroadcasting) "Stop GPS" else "Share GPS",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }

                            Button(
                                onClick = {
                                    coroutineScope.launch {
                                        when (val res = apiRepo.updateJourneyStatus(emergencyId, "ARRIVED")) {
                                            is NetworkResult.Success -> {
                                                runCatching { DonorLocationBroadcasterService.stopBroadcasting(context) }
                                                isGpsBroadcasting = false
                                                snackbarHostState.showSnackbar("Marked as Arrived at Hospital Desk!")
                                            }
                                            is NetworkResult.Error -> {
                                                snackbarHostState.showSnackbar(res.message)
                                            }
                                            is NetworkResult.Loading -> {}
                                        }
                                    }
                                },
                                modifier = Modifier.weight(1f).height(46.dp),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = statusAvailableColor())
                            ) {
                                Icon(Icons.Default.CheckCircle, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("I've Arrived", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
            }
        }
    }
}
}

private fun createHospitalMarkerBitmap(context: Context): BitmapDrawable {
    val size = 96
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    // Red Circular Pin
    paint.color = android.graphics.Color.parseColor("#B71C1C")
    canvas.drawCircle(size / 2f, size / 2f, size / 2f - 4f, paint)

    paint.color = android.graphics.Color.WHITE
    paint.strokeWidth = 3.5f
    paint.style = Paint.Style.STROKE
    canvas.drawCircle(size / 2f, size / 2f, size / 2f - 4f, paint)

    // White Medical Cross in Center
    paint.style = Paint.Style.FILL
    paint.color = android.graphics.Color.WHITE
    val barW = 9f
    val barL = 38f
    val c = size / 2f
    canvas.drawRoundRect(c - barW / 2, c - barL / 2, c + barW / 2, c + barL / 2, 4f, 4f, paint)
    canvas.drawRoundRect(c - barL / 2, c - barW / 2, c + barL / 2, c + barW / 2, 4f, 4f, paint)

    return BitmapDrawable(context.resources, bitmap)
}

private fun createDonorMarkerBitmap(context: Context, bloodGroup: String): BitmapDrawable {
    val size = 96
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    // Vibrant Blue Transit Circle
    paint.color = android.graphics.Color.parseColor("#0D47A1")
    canvas.drawCircle(size / 2f, size / 2f, size / 2f - 4f, paint)

    paint.color = android.graphics.Color.WHITE
    paint.strokeWidth = 3.5f
    paint.style = Paint.Style.STROKE
    canvas.drawCircle(size / 2f, size / 2f, size / 2f - 4f, paint)

    // Inner Blood Group Text
    paint.style = Paint.Style.FILL
    paint.color = android.graphics.Color.WHITE
    paint.textSize = 28f
    paint.typeface = Typeface.DEFAULT_BOLD
    paint.textAlign = Paint.Align.CENTER
    val yPos = (size / 2f) - ((paint.descent() + paint.ascent()) / 2)
    canvas.drawText(bloodGroup.ifBlank { "O+" }, size / 2f, yPos, paint)

    return BitmapDrawable(context.resources, bitmap)
}
