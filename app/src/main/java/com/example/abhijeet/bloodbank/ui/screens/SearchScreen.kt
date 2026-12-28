package com.example.abhijeet.bloodbank.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.abhijeet.bloodbank.data.model.BloodGroup
import com.example.abhijeet.bloodbank.data.model.NetworkResult
import com.example.abhijeet.bloodbank.data.model.UserProfile
import com.example.abhijeet.bloodbank.data.repository.ApiRepository
import com.example.abhijeet.bloodbank.data.repository.LocationHelper
import com.example.abhijeet.bloodbank.ui.components.ShimmerDonorRow
import com.example.abhijeet.bloodbank.ui.theme.*
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen() {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val apiRepo = remember { ApiRepository.getInstance() }
    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior(rememberTopAppBarState())

    // Donor Search State
    var selectedGroup by remember { mutableStateOf("All") }
    var selectedRadiusKm by remember { mutableStateOf<Int?>(25) } // null = Any, 5, 10, 25, 50
    var cityQuery by remember { mutableStateOf("") }
    var donors by remember { mutableStateOf<List<UserProfile>>(ApiRepository.cachedDonors.orEmpty()) }
    var isDonorsLoading by remember { mutableStateOf(false) }

    fun performDonorSearch() {
        if (donors.isEmpty()) isDonorsLoading = true
        coroutineScope.launch {
            val bgParam = if (selectedGroup == "All") null else selectedGroup
            val cityParam = if (cityQuery.isBlank()) null else cityQuery.trim()

            // Geospatial radius search if radius is set and no specific text is typed
            if (selectedRadiusKm != null && cityParam == null) {
                val coords = LocationHelper.getCurrentLocation(context)
                if (coords != null) {
                    when (val res = apiRepo.getNearbyDonors(coords.first, coords.second, selectedRadiusKm!! * 1000, bgParam)) {
                        is NetworkResult.Success -> {
                            donors = res.data
                            ApiRepository.cachedDonors = res.data
                            isDonorsLoading = false
                            return@launch
                        }
                        else -> {}
                    }
                }
            }

            // Fallback to text / standard query
            when (val res = apiRepo.searchDonors(bgParam, cityParam)) {
                is NetworkResult.Success -> {
                    donors = res.data
                    ApiRepository.cachedDonors = res.data
                    isDonorsLoading = false
                }
                else -> {
                    isDonorsLoading = false
                }
            }
        }
    }

    LaunchedEffect(selectedGroup, selectedRadiusKm) {
        performDonorSearch()
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0.dp, 0.dp, 0.dp, 0.dp),
        topBar = {
            Surface(
                color = MaterialTheme.colorScheme.background,
                modifier = Modifier.fillMaxWidth().statusBarsPadding()
            ) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                        .height(52.dp),
                    shape = RoundedCornerShape(28.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shadowElevation = 0.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Default.Search,
                            contentDescription = "Search",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        androidx.compose.foundation.text.BasicTextField(
                            value = cityQuery,
                            onValueChange = {
                                cityQuery = it
                                performDonorSearch()
                            },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(
                                color = MaterialTheme.colorScheme.onSurface
                            ),
                            cursorBrush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.primary),
                            modifier = Modifier.weight(1f),
                            decorationBox = { innerTextField ->
                                Box(contentAlignment = Alignment.CenterStart) {
                                    if (cityQuery.isEmpty()) {
                                        Text(
                                            text = "Search donors by city or district",
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    innerTextField()
                                }
                            }
                        )
                        if (cityQuery.isNotEmpty()) {
                            IconButton(
                                onClick = {
                                    cityQuery = ""
                                    performDonorSearch()
                                },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    Icons.Default.Clear,
                                    contentDescription = "Clear",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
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

            // Blood Group Filter Chips
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    FilterChip(
                        selected = selectedGroup == "All",
                        onClick = { selectedGroup = "All" },
                        label = { Text("All Groups") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = heroBlushContainerColor(),
                            selectedLabelColor = MaterialTheme.colorScheme.primary
                        )
                    )
                }
                val bloodGroupsList = listOf("A+", "B+", "O+", "AB+", "A-", "B-", "O-", "AB-")
                items(bloodGroupsList) { bg ->
                    FilterChip(
                        selected = selectedGroup == bg,
                        onClick = { selectedGroup = bg },
                        label = { Text(bg) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = heroBlushContainerColor(),
                            selectedLabelColor = MaterialTheme.colorScheme.primary
                        )
                    )
                }
            }

            // Single-row Distance Radius Segmented Control
            val radiusOptions = listOf(
                5 to "5 km",
                10 to "10 km",
                25 to "25 km",
                50 to "50 km",
                null to "All"
            )
            SingleChoiceSegmentedButtonRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
            ) {
                radiusOptions.forEachIndexed { index, (rad, label) ->
                    SegmentedButton(
                        selected = selectedRadiusKm == rad,
                        onClick = { selectedRadiusKm = rad },
                        shape = SegmentedButtonDefaults.itemShape(index = index, count = radiusOptions.size),
                        icon = {},
                        colors = SegmentedButtonDefaults.colors(
                            activeContainerColor = heroBlushContainerColor(),
                            activeContentColor = MaterialTheme.colorScheme.primary,
                            activeBorderColor = heroBlushBorderColor(),
                            inactiveContainerColor = Color.Transparent,
                            inactiveContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            inactiveBorderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                        )
                    ) {
                        Text(
                            text = label,
                            fontSize = 12.sp,
                            fontWeight = if (selectedRadiusKm == rad) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            // Donors List with Pull-to-Refresh
            androidx.compose.material3.pulltorefresh.PullToRefreshBox(
                isRefreshing = isDonorsLoading && donors.isNotEmpty(),
                onRefresh = { performDonorSearch() },
                modifier = Modifier.fillMaxSize()
            ) {
            if (isDonorsLoading && donors.isEmpty()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    repeat(4) { ShimmerDonorRow() }
                }
            } else if (donors.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Outlined.PersonSearch, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(56.dp))
                        Spacer(modifier = Modifier.height(12.dp))
                        Text("No Donors Found", fontWeight = FontWeight.Bold)
                        Text(
                            "Try widening your distance radius or changing blood group filters.",
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 13.sp
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        FilledTonalButton(
                            onClick = {
                                selectedGroup = "All"
                                selectedRadiusKm = null
                                cityQuery = ""
                                performDonorSearch()
                            },
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Reset & Retry", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    itemsIndexed(donors, key = { index, d -> if (d.id.isNotBlank()) "${d.id}_$index" else "dn_$index" }) { index, donor ->
                        val shape = segmentedListShape(index, donors.size)
                        val haptics = LocalHapticFeedback.current
                        val hasPhone = donor.mobileNumber.isNotBlank()
                        val dismissState = rememberSwipeToDismissBoxState(
                            positionalThreshold = { it * 0.35f },
                            confirmValueChange = { target ->
                                if (target == SwipeToDismissBoxValue.StartToEnd && hasPhone) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    try {
                                        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${donor.mobileNumber}"))
                                        context.startActivity(intent)
                                    } catch (_: Exception) {}
                                }
                                false // Snap back cleanly
                            }
                        )
                        SwipeToDismissBox(
                            state = dismissState,
                            enableDismissFromStartToEnd = hasPhone,
                            enableDismissFromEndToStart = false,
                            backgroundContent = {
                                val direction = dismissState.dismissDirection
                                val iconScale by animateFloatAsState(
                                    targetValue = if (dismissState.targetValue != SwipeToDismissBoxValue.Settled) 1.08f else 0.92f,
                                    label = "SearchCallSwipeScale"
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
                                            Icon(Icons.Outlined.Call, contentDescription = null, tint = statusAvailableColor(), modifier = Modifier.size(20.dp))
                                            Text("Call", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = statusAvailableColor())
                                        }
                                    }
                                }
                            }
                        ) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = shape,
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shadowElevation = 0.dp
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // Left: Minimal rounded-square Blood Group Badge
                                Surface(
                                    modifier = Modifier.size(38.dp),
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.primary
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(donor.bloodGroup, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                    }
                                }

                                Spacer(modifier = Modifier.width(14.dp))

                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = donor.name,
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (donor.isVerified) {
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Icon(Icons.Default.Verified, contentDescription = "Verified", tint = statusAvailableColor(), modifier = Modifier.size(15.dp))
                                        }
                                    }
                                    val metaParts = buildList {
                                        add(donor.location)
                                        if (donor.distanceKm > 0) {
                                            add("${String.format(java.util.Locale.US, "%.1f", donor.distanceKm)} km")
                                        }
                                        if (donor.totalDonations > 0) {
                                            add("${donor.totalDonations} ${if (donor.totalDonations == 1) "donation" else "donations"}")
                                        }
                                    }
                                    Text(
                                        text = metaParts.joinToString(" • "),
                                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                Spacer(modifier = Modifier.width(8.dp))

                                // Clean icon-only Call Action (Gmail Expressive style)
                                if (donor.mobileNumber.isNotBlank()) {
                                    IconButton(
                                        onClick = {
                                            try {
                                                val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${donor.mobileNumber}"))
                                                context.startActivity(intent)
                                            } catch (_: Exception) {}
                                        }
                                    ) {
                                        Icon(Icons.Outlined.Call, contentDescription = "Call Donor", tint = statusAvailableColor(), modifier = Modifier.size(20.dp))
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
