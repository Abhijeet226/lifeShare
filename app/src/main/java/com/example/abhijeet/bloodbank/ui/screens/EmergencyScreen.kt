package com.example.abhijeet.bloodbank.ui.screens

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.abhijeet.bloodbank.data.model.*
import com.example.abhijeet.bloodbank.data.repository.ApiRepository
import com.example.abhijeet.bloodbank.ui.components.ShimmerEmergencyRow
import com.example.abhijeet.bloodbank.ui.theme.statusAvailableColor
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun EmergencyScreen(
    onNavigateToEmergencyDetail: (String) -> Unit,
    onNavigateToCreateEmergency: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val haptics = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()
    val apiRepo = remember { ApiRepository.getInstance() }
    val dataManager = remember { com.example.abhijeet.bloodbank.data.repository.DataManager.getInstance(context) }
    val currentUser = remember { dataManager.getCurrentUser() }
    val snackbarHostState = remember { SnackbarHostState() }

    var emergencies by remember { mutableStateOf<List<EmergencyRequest>>(ApiRepository.cachedEmergencies.orEmpty()) }
    var myEmergencies by remember { mutableStateOf<List<EmergencyRequest>>(emptyList()) }
    var selectedFilter by remember { mutableIntStateOf(0) } // 0 = All Active, 1 = My Requests
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    val isSelectionMode = selectedIds.isNotEmpty()
    BackHandler(enabled = isSelectionMode) {
        selectedIds = emptySet()
    }
    var isRefreshing by remember { mutableStateOf(false) }
    var isLoadingInitial by remember { mutableStateOf(ApiRepository.cachedEmergencies.isNullOrEmpty()) }

    fun isPostedByCurrentUser(req: EmergencyRequest): Boolean {
        val user = currentUser ?: return false
        return req.postedBy.isNotBlank() &&
            (req.postedBy == user.id || req.postedBy.equals(user.email, ignoreCase = true))
    }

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
            when (val myRes = apiRepo.getMyEmergencies()) {
                is NetworkResult.Success -> {
                    myEmergencies = myRes.data
                }
                else -> {}
            }
            isRefreshing = false
            isLoadingInitial = false
        }
    }

    fun handleSwipeAction(req: EmergencyRequest, resolve: Boolean) {
        val backup = emergencies
        emergencies = emergencies.filterNot { it.id == req.id }
        coroutineScope.launch {
            val result = snackbarHostState.showSnackbar(
                message = if (resolve) "Marked ${req.patientName.ifBlank { "request" }} fulfilled" else "Cancelled ${req.patientName.ifBlank { "broadcast" }}",
                actionLabel = "UNDO",
                duration = SnackbarDuration.Short
            )
            if (result == SnackbarResult.ActionPerformed) {
                emergencies = backup
            } else {
                val res = if (resolve) apiRepo.resolveEmergency(req.id) else apiRepo.cancelEmergency(req.id)
                if (res !is NetworkResult.Success) {
                    emergencies = backup
                    snackbarHostState.showSnackbar("Action failed. Please try again.")
                }
            }
        }
    }

    fun handleBatchAction(resolve: Boolean) {
        val ids = selectedIds
        if (ids.isEmpty()) return
        val backupAll = emergencies
        val backupMine = myEmergencies
        emergencies = emergencies.filterNot { it.id in ids }
        myEmergencies = myEmergencies.map { if (it.id in ids) it.copy(status = if (resolve) "FULFILLED" else "CANCELLED") else it }
        selectedIds = emptySet()

        coroutineScope.launch {
            val result = snackbarHostState.showSnackbar(
                message = if (resolve) "${ids.size} request(s) marked fulfilled" else "${ids.size} request(s) cancelled",
                actionLabel = "Undo",
                duration = SnackbarDuration.Short
            )
            if (result == SnackbarResult.ActionPerformed) {
                emergencies = backupAll
                myEmergencies = backupMine
            } else {
                ids.forEach { id ->
                    if (resolve) apiRepo.resolveEmergency(id) else apiRepo.cancelEmergency(id)
                }
                refreshEmergencies(showSpinner = false)
            }
        }
    }

    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior(rememberTopAppBarState())
    val listState = rememberLazyListState()
    val isFabExpanded by remember {
        derivedStateOf {
            listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset < 40
        }
    }

    LaunchedEffect(Unit) {
        refreshEmergencies(showSpinner = emergencies.isEmpty())
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0.dp, 0.dp, 0.dp, 0.dp),
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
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
            if (isSelectionMode) {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                        scrolledContainerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                    ),
                    navigationIcon = {
                        IconButton(onClick = { selectedIds = emptySet() }, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Default.Close, contentDescription = "Cancel selection")
                        }
                    },
                    title = {
                        Text(
                            "${selectedIds.size} selected",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    },
                    actions = {
                        IconButton(onClick = { handleBatchAction(resolve = true) }, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Outlined.CheckCircle, contentDescription = "Mark fulfilled", tint = statusAvailableColor())
                        }
                        IconButton(onClick = { handleBatchAction(resolve = false) }, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Outlined.Cancel, contentDescription = "Cancel broadcasts", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                )
            } else {
                TopAppBar(
                    scrollBehavior = scrollBehavior,
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainerLow
                    ),
                    title = {
                        Text(
                            text = "Emergency SOS",
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    },
                    actions = {
                        if (emergencies.isNotEmpty()) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.padding(end = 16.dp)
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
                )
            }
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onNavigateToCreateEmergency,
                expanded = isFabExpanded,
                icon = { Icon(Icons.Default.AddAlert, contentDescription = "Broadcast SOS") },
                text = { Text("Broadcast SOS", fontWeight = FontWeight.Bold) },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shape = RoundedCornerShape(18.dp),
                elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 2.dp, pressedElevation = 4.dp)
            )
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
                val displayedList = if (selectedFilter == 0) emergencies else myEmergencies
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    contentPadding = PaddingValues(top = 6.dp, bottom = 96.dp)
                ) {
                    item {
                        SingleChoiceSegmentedButtonRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 10.dp)
                        ) {
                            SegmentedButton(
                                selected = selectedFilter == 0,
                                onClick = { selectedFilter = 0 },
                                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                                label = { Text("All Active (${emergencies.size})", maxLines = 1, softWrap = false) }
                            )
                            SegmentedButton(
                                selected = selectedFilter == 1,
                                onClick = { selectedFilter = 1 },
                                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                                label = { Text("My Requests (${myEmergencies.size})", maxLines = 1, softWrap = false) }
                            )
                        }
                    }

                    item {
                        Text(
                            text = if (selectedFilter == 0) {
                                "Tap any request to view full medical details and coordinate."
                            } else {
                                "Track your posted requests — active, fulfilled, or cancelled."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 4.dp, bottom = 10.dp)
                        )
                    }

                    if (displayedList.isEmpty()) {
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
                                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                                        modifier = Modifier.size(64.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(Icons.Outlined.EmergencyShare, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(14.dp))
                                    Text(
                                        if (selectedFilter == 0) "No Active SOS Broadcasts" else "No Posted Requests Yet",
                                        fontWeight = FontWeight.Bold,
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        if (selectedFilter == 0) "Tap 'Broadcast SOS' to post a verified blood requirement."
                                        else "Emergencies you broadcast will appear here for easy tracking.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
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
                        itemsIndexed(displayedList, key = { index, req -> if (req.id.isNotBlank()) "${selectedFilter}_${req.id}_$index" else "em_${selectedFilter}_$index" }) { index, req ->
                            val shape = segmentedListShape(index, displayedList.size)
                            val isOwner = isPostedByCurrentUser(req)
                            val isClosed = req.status.uppercase() in setOf("CANCELLED", "COMPLETED", "FULFILLED", "DONATION_COMPLETED", "EXPIRED")
                            val canManage = !isClosed && (currentUser?.let { user ->
                                user.isAdmin || user.isCoordinator || isOwner
                            } == true)

                            if (canManage) {
                                val isSelected = req.id in selectedIds
                                val dismissState = rememberSwipeToDismissBoxState(
                                    positionalThreshold = { it * 0.35f },
                                    confirmValueChange = { target ->
                                        when (target) {
                                            SwipeToDismissBoxValue.StartToEnd -> {
                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                handleSwipeAction(req, resolve = true)
                                                true
                                            }
                                            SwipeToDismissBoxValue.EndToStart -> {
                                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                handleSwipeAction(req, resolve = false)
                                                true
                                            }
                                            SwipeToDismissBoxValue.Settled -> false
                                        }
                                    }
                                )
                                SwipeToDismissBox(
                                    state = dismissState,
                                    enableDismissFromStartToEnd = !isSelectionMode,
                                    enableDismissFromEndToStart = !isSelectionMode,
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
                                        val actionText = if (isStartToEnd) "Fulfill" else "Cancel"
                                        val iconScale by animateFloatAsState(
                                            targetValue = if (dismissState.targetValue != SwipeToDismissBoxValue.Settled) 1.08f else 0.92f,
                                            label = "SosSwipeIconScale"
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
                                                        Icon(imageVector = icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
                                                        Text(actionText, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = tint)
                                                    } else {
                                                        Text(actionText, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = tint)
                                                        Icon(imageVector = icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
                                                    }
                                                }
                                            }
                                        }
                                    }
                                ) {
                                    EmergencyItemCard(
                                        request = req,
                                        shape = shape,
                                        isPostedByYou = isOwner,
                                        showStatusBadge = selectedFilter == 1,
                                        isSelected = isSelected,
                                        onClick = {
                                            if (isSelectionMode) {
                                                selectedIds = if (isSelected) selectedIds - req.id else selectedIds + req.id
                                            } else {
                                                onNavigateToEmergencyDetail(req.id)
                                            }
                                        },
                                        onLongClick = {
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            selectedIds = if (isSelected) selectedIds - req.id else selectedIds + req.id
                                        }
                                    )
                                }
                            } else {
                                EmergencyItemCard(
                                    request = req,
                                    shape = shape,
                                    isPostedByYou = isOwner,
                                    showStatusBadge = selectedFilter == 1,
                                    onClick = { onNavigateToEmergencyDetail(req.id) }
                                )
                            }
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun EmergencyItemCard(
    request: EmergencyRequest,
    shape: RoundedCornerShape = RoundedCornerShape(20.dp),
    isPostedByYou: Boolean = false,
    showStatusBadge: Boolean = false,
    isSelected: Boolean = false,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            ),
        shape = shape,
        color = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f) else MaterialTheme.colorScheme.surfaceContainerLow,
        shadowElevation = 0.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left: Minimal rounded-square Blood Group Badge
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(38.dp)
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
                        color = if (request.isCritical) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (request.isCritical) {
                                val pulseTransition = rememberInfiniteTransition(label = "CriticalPulse")
                                val dotAlpha by pulseTransition.animateFloat(
                                    initialValue = 1f,
                                    targetValue = 0.25f,
                                    animationSpec = infiniteRepeatable(
                                        animation = tween(durationMillis = 800),
                                        repeatMode = RepeatMode.Reverse
                                    ),
                                    label = "DotAlpha"
                                )
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.error.copy(alpha = dotAlpha),
                                    modifier = Modifier.size(6.dp)
                                ) {}
                            }
                            Text(
                                text = request.urgency.uppercase(),
                                color = if (request.isCritical) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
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

                if (isPostedByYou || showStatusBadge) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (isPostedByYou) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.primaryContainer
                            ) {
                                Text(
                                    text = "Posted by you",
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 10.sp,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        if (showStatusBadge) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh
                            ) {
                                Text(
                                    text = request.statusDisplay,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 10.sp,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
