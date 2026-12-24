package com.example.abhijeet.bloodbank.ui.screens

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.abhijeet.bloodbank.data.model.*
import com.example.abhijeet.bloodbank.data.repository.ApiRepository
import com.example.abhijeet.bloodbank.ui.components.ShimmerEmergencyRow
import com.example.abhijeet.bloodbank.ui.theme.BrandCrimson
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EmergencyScreen(
    onNavigateToEmergencyDetail: (String) -> Unit,
    onNavigateToCreateEmergency: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val apiRepo = remember { ApiRepository.getInstance() }
    val dataManager = remember { com.example.abhijeet.bloodbank.data.repository.DataManager.getInstance(context) }
    val currentUser = remember { dataManager.getCurrentUser() }

    var emergencies by remember { mutableStateOf<List<EmergencyRequest>>(ApiRepository.cachedEmergencies.orEmpty()) }
    var isRefreshing by remember { mutableStateOf(false) }
    var isLoadingInitial by remember { mutableStateOf(ApiRepository.cachedEmergencies.isNullOrEmpty()) }

    fun refreshEmergencies(showSpinner: Boolean = true) {
        if (showSpinner) isRefreshing = true
        coroutineScope.launch {
            when (val res = apiRepo.getEmergencies()) {
                is NetworkResult.Success -> {
                    emergencies = res.data
                    val userKey = currentUser?.id?.takeIf { it.isNotBlank() } ?: currentUser?.email
                    dataManager.markEmergenciesAsSeen(userKey, res.data.map { it.id })
                    com.example.abhijeet.bloodbank.NotificationHelper.checkAndNotifyNewEmergencies(context, res.data, currentUser)
                }
                else -> {}
            }
            isRefreshing = false
            isLoadingInitial = false
        }
    }

    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior(rememberTopAppBarState())

    LaunchedEffect(Unit) {
        refreshEmergencies(showSpinner = emergencies.isEmpty())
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
                        .padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Emergency SOS",
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.weight(1f)
                    )
                    if (emergencies.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                text = "${emergencies.size} Active",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
            }
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onNavigateToCreateEmergency,
                containerColor = BrandCrimson,
                contentColor = Color.White,
                shape = RoundedCornerShape(18.dp),
                elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 2.dp, pressedElevation = 4.dp)
            ) {
                Icon(Icons.Default.AddAlert, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Broadcast SOS", fontWeight = FontWeight.Bold)
            }
        }
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = { refreshEmergencies() },
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            if (isLoadingInitial && emergencies.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    repeat(4) {
                        ShimmerEmergencyRow()
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    contentPadding = PaddingValues(top = 6.dp, bottom = 96.dp)
                ) {
                    item {
                        Text(
                            text = "Tap any request to view full medical details and coordinate.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 4.dp, bottom = 10.dp)
                        )
                    }

                    if (emergencies.isEmpty()) {
                        item {
                            Card(
                                modifier = Modifier.fillMaxWidth().padding(top = 32.dp),
                                shape = RoundedCornerShape(20.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                            ) {
                                Column(
                                    modifier = Modifier.padding(32.dp).fillMaxWidth(),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = BrandCrimson.copy(alpha = 0.12f),
                                        modifier = Modifier.size(64.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(Icons.Outlined.EmergencyShare, contentDescription = null, tint = BrandCrimson, modifier = Modifier.size(32.dp))
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(14.dp))
                                    Text("No Active SOS Broadcasts", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text("Tap 'Broadcast SOS' to post a verified blood requirement.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Spacer(modifier = Modifier.height(14.dp))
                                    FilledTonalButton(
                                        onClick = { refreshEmergencies() },
                                        shape = RoundedCornerShape(12.dp)
                                    ) {
                                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Refresh", fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }
                    } else {
                        itemsIndexed(emergencies, key = { index, req -> if (req.id.isNotBlank()) "${req.id}_$index" else "em_$index" }) { index, req ->
                            EmergencyItemCard(
                                request = req,
                                shape = segmentedListShape(index, emergencies.size),
                                onClick = { onNavigateToEmergencyDetail(req.id) }
                            )
                        }
                    }
                }
            }
        }
    }
}

fun segmentedListShape(index: Int, totalCount: Int): RoundedCornerShape {
    val outer = 20.dp
    val inner = 4.dp
    return when {
        totalCount <= 1 -> RoundedCornerShape(outer)
        index == 0 -> RoundedCornerShape(topStart = outer, topEnd = outer, bottomStart = inner, bottomEnd = inner)
        index == totalCount - 1 -> RoundedCornerShape(topStart = inner, topEnd = inner, bottomStart = outer, bottomEnd = outer)
        else -> RoundedCornerShape(inner)
    }
}

@Composable
fun EmergencyItemCard(
    request: EmergencyRequest,
    shape: RoundedCornerShape = RoundedCornerShape(20.dp),
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() },
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shadowElevation = 0.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left: Circular Blood Group Badge (Gmail Expressive style)
            Surface(
                shape = CircleShape,
                color = BrandCrimson,
                modifier = Modifier.size(44.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = request.bloodGroup,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
            }

            Spacer(modifier = Modifier.width(14.dp))

            // 3-line scannable hierarchy
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = request.patientName.ifBlank { "Patient in Need" },
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = if (request.isCritical) MaterialTheme.colorScheme.errorContainer else BrandCrimson.copy(alpha = 0.10f)
                    ) {
                        Text(
                            text = request.urgency.uppercase(),
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                            color = if (request.isCritical) MaterialTheme.colorScheme.error else BrandCrimson,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                Text(
                    text = "${request.hospital.ifBlank { "Hospital" }} • ${request.city.ifBlank { "Odisha" }}",
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                )

                val unitLabel = "${request.unitsRequired} ${if (request.unitsRequired == 1) "unit" else "units"} needed"
                val responseLabel = if (request.acceptedCount > 0) {
                    "${request.acceptedCount} ${if (request.acceptedCount == 1) "donor" else "donors"} responded"
                } else {
                    "Awaiting donors"
                }
                Text(
                    text = "$unitLabel • $responseLabel • ${request.relativeTimeLabel}",
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                )
            }
        }
    }
}
