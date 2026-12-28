package com.example.abhijeet.bloodbank.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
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
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.abhijeet.bloodbank.data.model.InAppNotification
import com.example.abhijeet.bloodbank.data.model.NetworkResult
import com.example.abhijeet.bloodbank.data.model.UserProfile
import com.example.abhijeet.bloodbank.data.repository.ApiRepository
import com.example.abhijeet.bloodbank.data.repository.DataManager
import com.example.abhijeet.bloodbank.ui.components.ShimmerDonorRow
import com.example.abhijeet.bloodbank.ui.theme.*
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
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
    val haptics = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()
    val apiRepo = remember { ApiRepository.getInstance() }
    val snackbarHostState = remember { SnackbarHostState() }
    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior(rememberTopAppBarState())

    var selectedChannel by remember { mutableStateOf("ALL") }
    var notifications by remember { mutableStateOf<List<InAppNotification>>(emptyList()) }
    var isLoading by remember { mutableStateOf(false) }
    var isRefreshing by remember { mutableStateOf(false) }
    var showClearAllDialog by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    val isSelectionMode = selectedIds.isNotEmpty()
    BackHandler(enabled = isSelectionMode) {
        selectedIds = emptySet()
    }

    fun loadNotifications(pullRefresh: Boolean = false) {
        if (pullRefresh) isRefreshing = true else isLoading = true
        coroutineScope.launch {
            when (val res = apiRepo.getNotifications(if (selectedChannel == "ALL") null else selectedChannel)) {
                is NetworkResult.Success -> {
                    notifications = res.data
                }
                else -> {}
            }
            isLoading = false
            isRefreshing = false
        }
    }

    fun markAllRead() {
        coroutineScope.launch {
            apiRepo.markAllNotificationsRead(if (selectedChannel == "ALL") null else selectedChannel)
            notifications = notifications.map { it.copy(isRead = true) }
            snackbarHostState.showSnackbar("All marked as read")
        }
    }

    fun clearAll() {
        coroutineScope.launch {
            apiRepo.clearAllNotifications(if (selectedChannel == "ALL") null else selectedChannel)
            selectedIds = emptySet()
            loadNotifications()
            snackbarHostState.showSnackbar("Notifications cleared")
        }
    }

    fun dismissGroupWithUndo(groupItems: List<InAppNotification>) {
        val groupIds = groupItems.map { it.id }.toSet()
        val backup = notifications
        notifications = notifications.filterNot { it.id in groupIds }
        selectedIds = selectedIds - groupIds

        coroutineScope.launch {
            val result = snackbarHostState.showSnackbar(
                message = if (groupItems.size > 1) "${groupItems.size} updates dismissed" else "Notification dismissed",
                actionLabel = "UNDO",
                duration = SnackbarDuration.Short
            )
            if (result == SnackbarResult.ActionPerformed) {
                notifications = backup
            } else {
                groupItems.forEach { apiRepo.deleteNotification(it.id) }
            }
        }
    }

    fun toggleGroupRead(groupItems: List<InAppNotification>) {
        val groupIds = groupItems.map { it.id }.toSet()
        val markAsRead = groupItems.any { !it.isRead }
        notifications = notifications.map { n ->
            if (n.id in groupIds) n.copy(isRead = markAsRead) else n
        }
        coroutineScope.launch {
            if (markAsRead) {
                groupItems.filter { !it.isRead }.forEach { apiRepo.markNotificationRead(it.id) }
            }
            snackbarHostState.showSnackbar(if (markAsRead) "Marked as read" else "Marked as unread")
        }
    }

    fun batchMarkRead() {
        val targets = notifications.filter { it.id in selectedIds && !it.isRead }
        val ids = selectedIds
        notifications = notifications.map { if (it.id in ids) it.copy(isRead = true) else it }
        selectedIds = emptySet()
        coroutineScope.launch {
            targets.forEach { apiRepo.markNotificationRead(it.id) }
            snackbarHostState.showSnackbar("${ids.size} marked as read")
        }
    }

    fun batchDelete() {
        val targets = notifications.filter { it.id in selectedIds }
        selectedIds = emptySet()
        dismissGroupWithUndo(targets)
    }

    LaunchedEffect(selectedChannel) {
        selectedIds = emptySet()
        loadNotifications()
    }

    if (showClearAllDialog) {
        AlertDialog(
            onDismissRequest = { showClearAllDialog = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = RoundedCornerShape(24.dp),
            icon = { Icon(Icons.Outlined.DeleteSweep, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text("Clear notifications?", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    if (selectedChannel == "ALL") "This removes all notifications from your inbox."
                    else "This removes all $selectedChannel notifications from your inbox.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearAllDialog = false
                        clearAll()
                    }
                ) {
                    Text("Clear All", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearAllDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    Scaffold(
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
                        IconButton(onClick = { batchMarkRead() }, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Outlined.MarkEmailRead, contentDescription = "Mark selected read")
                        }
                        IconButton(onClick = { batchDelete() }, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Outlined.Delete, contentDescription = "Delete selected", tint = MaterialTheme.colorScheme.error)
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
                    navigationIcon = {
                        IconButton(onClick = onNavigateBack, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    },
                    title = {
                        Text(
                            "Notifications",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    },
                    actions = {
                        if (notifications.any { !it.isRead }) {
                            IconButton(onClick = { markAllRead() }, modifier = Modifier.size(48.dp)) {
                                Icon(Icons.Default.DoneAll, contentDescription = "Mark All Read", tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                        if (notifications.isNotEmpty()) {
                            IconButton(onClick = { showClearAllDialog = true }, modifier = Modifier.size(48.dp)) {
                                Icon(Icons.Outlined.DeleteSweep, contentDescription = "Clear All")
                            }
                        }
                    }
                )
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
                        label = {
                            Text(
                                ch.lowercase().replaceFirstChar { it.uppercase() },
                                maxLines = 1,
                                softWrap = false
                            )
                        },
                        shape = RoundedCornerShape(12.dp)
                    )
                }
            }

            PullToRefreshBox(
                isRefreshing = isRefreshing,
                onRefresh = { loadNotifications(pullRefresh = true) },
                modifier = Modifier.fillMaxSize()
            ) {
                if (isLoading && notifications.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        repeat(5) { ShimmerDonorRow() }
                    }
                } else if (notifications.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier.size(64.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Outlined.NotificationsOff,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(30.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(14.dp))
                            Text("All caught up", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                "You have no notifications in this channel.",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall
                            )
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
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp)
                    ) {
                        itemsIndexed(
                            items = groupedList,
                            key = { _, items -> items.first().id }
                        ) { index, groupItems ->
                            val notif = groupItems.first()
                            val hasMultiple = groupItems.size > 1
                            val isUnread = groupItems.any { !it.isRead }
                            val groupIds = remember(groupItems) { groupItems.map { it.id }.toSet() }
                            val isSelected = groupIds.any { it in selectedIds }
                            var isExpanded by remember { mutableStateOf(false) }
                            val shape = segmentedListShape(index, groupedList.size)

                            val dismissState = rememberSwipeToDismissBoxState(
                                positionalThreshold = { it * 0.35f },
                                confirmValueChange = { target ->
                                    when (target) {
                                        SwipeToDismissBoxValue.StartToEnd -> {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            toggleGroupRead(groupItems)
                                            false // Snap back cleanly like Gmail
                                        }
                                        SwipeToDismissBoxValue.EndToStart -> {
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            dismissGroupWithUndo(groupItems)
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
                                        SwipeToDismissBoxValue.StartToEnd -> MaterialTheme.colorScheme.primaryContainer
                                        SwipeToDismissBoxValue.EndToStart -> MaterialTheme.colorScheme.errorContainer
                                        SwipeToDismissBoxValue.Settled -> Color.Transparent
                                    }
                                    val iconTint = if (isStartToEnd) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onErrorContainer
                                    val icon = when {
                                        isStartToEnd && isUnread -> Icons.Outlined.MarkEmailRead
                                        isStartToEnd -> Icons.Outlined.MarkEmailUnread
                                        else -> Icons.Outlined.Delete
                                    }
                                    val actionText = when {
                                        isStartToEnd && isUnread -> "Mark read"
                                        isStartToEnd -> "Mark unread"
                                        else -> "Delete"
                                    }
                                    val iconScale by animateFloatAsState(
                                        targetValue = if (dismissState.targetValue != SwipeToDismissBoxValue.Settled) 1.08f else 0.92f,
                                        label = "SwipeIconScale"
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
                                                    Icon(imageVector = icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(20.dp))
                                                    Text(actionText, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = iconTint)
                                                } else {
                                                    Text(actionText, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = iconTint)
                                                    Icon(imageVector = icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(20.dp))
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
                                                if (isSelectionMode) {
                                                    selectedIds = if (isSelected) selectedIds - groupIds else selectedIds + groupIds
                                                    return@combinedClickable
                                                }
                                                // Mark as read on backend
                                                groupItems.filter { !it.isRead }.forEach { unreadItem ->
                                                    coroutineScope.launch {
                                                        apiRepo.markNotificationRead(unreadItem.id)
                                                    }
                                                }
                                                notifications = notifications.map { n ->
                                                    if (n.id in groupIds) n.copy(isRead = true) else n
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
                                                    if (!reqId.isNullOrBlank()) onNavigateToTracking(reqId) else onNavigateToEmergency(reqId.orEmpty())
                                                } else if (channel == "CHAT" || type == "CHAT_MESSAGE" || notif.data?.chatRoomId != null) {
                                                    if (!reqId.isNullOrBlank()) onNavigateToChat(reqId)
                                                } else if (channel == "CERTIFICATES" || type == "DONATION_VERIFIED" || type == "CERTIFICATE_ISSUED") {
                                                    if (!certId.isNullOrBlank()) onNavigateToCertificate(certId) else onNavigateToHistory()
                                                } else if (type == "COORDINATOR_ALERT" || type == "DONOR_REACHED") {
                                                    onNavigateToCoordinator()
                                                } else if (channel == "EMERGENCY" || type == "EMERGENCY_REQUEST" || !reqId.isNullOrBlank()) {
                                                    if (!reqId.isNullOrBlank()) onNavigateToEmergency(reqId)
                                                } else if (notif.actionUrl.isNotBlank()) {
                                                    try {
                                                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(notif.actionUrl))
                                                        context.startActivity(intent)
                                                    } catch (_: Exception) {}
                                                }
                                            },
                                            onLongClick = {
                                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                selectedIds = if (isSelected) selectedIds - groupIds else selectedIds + groupIds
                                            }
                                        ),
                                    shape = shape,
                                    color = when {
                                        isSelected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                                        isUnread -> MaterialTheme.colorScheme.surfaceContainerLow
                                        else -> MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.85f)
                                    },
                                    shadowElevation = 0.dp
                                ) {
                                    Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Surface(
                                                modifier = Modifier.size(40.dp),
                                                shape = CircleShape,
                                                color = if (isSelected) {
                                                    MaterialTheme.colorScheme.primary
                                                } else when (notif.channel) {
                                                    "EMERGENCY" -> MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                                    "CERTIFICATES" -> statusAvailableColor().copy(alpha = 0.14f)
                                                    else -> MaterialTheme.colorScheme.primaryContainer
                                                }
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    if (isSelected) {
                                                        Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(20.dp))
                                                    } else {
                                                        Icon(
                                                            when (notif.channel) {
                                                                "EMERGENCY" -> Icons.Default.Emergency
                                                                "CERTIFICATES" -> Icons.Default.Verified
                                                                "CHAT" -> Icons.AutoMirrored.Filled.Chat
                                                                else -> Icons.Default.Notifications
                                                            },
                                                            contentDescription = null,
                                                            tint = when (notif.channel) {
                                                                "EMERGENCY" -> MaterialTheme.colorScheme.primary
                                                                "CERTIFICATES" -> statusAvailableColor()
                                                                else -> MaterialTheme.colorScheme.primary
                                                            },
                                                            modifier = Modifier.size(20.dp)
                                                        )
                                                    }
                                                }
                                            }
                                            Spacer(modifier = Modifier.width(12.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    if (isUnread) {
                                                        Surface(
                                                            shape = CircleShape,
                                                            color = if (notif.channel == "EMERGENCY") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primary,
                                                            modifier = Modifier.size(7.dp)
                                                        ) {}
                                                        Spacer(modifier = Modifier.width(6.dp))
                                                    }
                                                    Text(
                                                        text = notif.title,
                                                        style = MaterialTheme.typography.titleSmall,
                                                        fontWeight = if (isUnread) FontWeight.Bold else FontWeight.Medium,
                                                        color = if (isUnread) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.weight(1f, fill = false)
                                                    )
                                                    if (hasMultiple) {
                                                        Spacer(modifier = Modifier.width(6.dp))
                                                        Surface(
                                                            shape = RoundedCornerShape(8.dp),
                                                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                                                        ) {
                                                            Text(
                                                                text = "${groupItems.size}",
                                                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 10.sp),
                                                                color = MaterialTheme.colorScheme.primary,
                                                                maxLines = 1,
                                                                softWrap = false,
                                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                                            )
                                                        }
                                                    }
                                                }
                                                Spacer(modifier = Modifier.height(2.dp))
                                                Text(
                                                    text = notif.message,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = if (isExpanded) Int.MAX_VALUE else 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            if (hasMultiple) {
                                                IconButton(onClick = { isExpanded = !isExpanded }, modifier = Modifier.size(40.dp)) {
                                                    Icon(
                                                        if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                                        contentDescription = "Expand updates",
                                                        tint = MaterialTheme.colorScheme.outline
                                                    )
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
                                                        IconButton(onClick = { dismissGroupWithUndo(listOf(subItem)) }, modifier = Modifier.size(32.dp)) {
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
    val snackbarHostState = remember { SnackbarHostState() }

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
    var showDeleteAccountDialog by remember { mutableStateOf(false) }
    var isDeletingAccount by remember { mutableStateOf(false) }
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
                    coroutineScope.launch { snackbarHostState.showSnackbar("Could not save setting: ${res.message}") }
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
        tint: Color = MaterialTheme.colorScheme.primary,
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
        snackbarHost = { com.example.abhijeet.bloodbank.ui.components.LifeShareSnackbarHost(snackbarHostState) },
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
                        SettingsIconBadge(Icons.Default.LockReset, tint = MaterialTheme.colorScheme.primary)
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
                        SettingsIconBadge(Icons.Default.Fingerprint, tint = MaterialTheme.colorScheme.primary)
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
                                    coroutineScope.launch { snackbarHostState.showSnackbar("Biometric hardware is not available or not enrolled on this device") }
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
                                            coroutineScope.launch { snackbarHostState.showSnackbar("Authentication failed: $err") }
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
                        SettingsIconBadge(Icons.Default.MyLocation, tint = statusAvailableColor())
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
                                    val hasFine = androidx.core.content.ContextCompat.checkSelfPermission(
                                        context,
                                        android.Manifest.permission.ACCESS_FINE_LOCATION
                                    ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                                    val hasCoarse = androidx.core.content.ContextCompat.checkSelfPermission(
                                        context,
                                        android.Manifest.permission.ACCESS_COARSE_LOCATION
                                    ) == android.content.pm.PackageManager.PERMISSION_GRANTED

                                    if (!hasFine && !hasCoarse) {
                                        locationSharingEnabled = false
                                        dataManager.isLocationSharingEnabled = false
                                        coroutineScope.launch {
                                            snackbarHostState.showSnackbar("Grant location permission in App Settings to enable GPS sharing")
                                        }
                                        return@LifeShareSwitch
                                    }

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
                                            if (loc != null) {
                                                when (apiRepo.updateLocation(loc.first, loc.second)) {
                                                    is NetworkResult.Success -> snackbarHostState.showSnackbar("Live GPS location synced")
                                                    else -> snackbarHostState.showSnackbar("GPS enabled — could not sync location right now")
                                                }
                                            } else {
                                                snackbarHostState.showSnackbar("GPS enabled — waiting for a location fix")
                                            }
                                        }
                                    }
                                } else {
                                    locationSharingEnabled = false
                                    dataManager.isLocationSharingEnabled = false
                                    try {
                                        com.example.abhijeet.bloodbank.data.service.DonorLocationBroadcasterService.stopBroadcasting(context)
                                    } catch (_: Exception) {
                                    }
                                    coroutineScope.launch {
                                        when (apiRepo.clearLocation()) {
                                            is NetworkResult.Success -> snackbarHostState.showSnackbar("Live GPS sharing disabled")
                                            else -> snackbarHostState.showSnackbar("Live GPS sharing disabled on this device")
                                        }
                                    }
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
                        SettingsIconBadge(Icons.Default.VisibilityOff, tint = SettingsPrivacyBlue)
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
                        SettingsIconBadge(Icons.Default.LocalHospital, tint = SettingsHospitalPurple)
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
                                val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                    Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                        putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName)
                                    }
                                } else {
                                    Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                        data = android.net.Uri.fromParts("package", context.packageName, null)
                                    }
                                }
                                context.startActivity(intent)
                            } catch (e: Exception) {
                                coroutineScope.launch { snackbarHostState.showSnackbar("Could not open notification settings") }
                            }
                        }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SettingsIconBadge(Icons.Default.NotificationsActive, tint = SettingsAlertsOrange)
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
                        SettingsIconBadge(Icons.Default.BugReport, tint = MaterialTheme.colorScheme.primary)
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
                        SettingsIconBadge(Icons.Default.DeleteOutline, tint = MaterialTheme.colorScheme.error)
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Clear Offline Cache", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                            Text("Remove cached emergencies, blood banks & stats", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Icon(Icons.AutoMirrored.Filled.ArrowForwardIos, contentDescription = null, tint = MaterialTheme.colorScheme.outline, modifier = Modifier.size(14.dp))
                    }

                    SettingsRowDivider()

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showDeleteAccountDialog = true }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SettingsIconBadge(Icons.Outlined.PersonRemove, tint = MaterialTheme.colorScheme.error)
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Delete Account", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                            Text("Deactivate profile, cancel open SOS & notify donors", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Icon(Icons.AutoMirrored.Filled.ArrowForwardIos, contentDescription = null, tint = MaterialTheme.colorScheme.outline, modifier = Modifier.size(14.dp))
                    }
                }
            }

            if (showDeleteAccountDialog) {
                AlertDialog(
                    onDismissRequest = { if (!isDeletingAccount) showDeleteAccountDialog = false },
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(24.dp),
                    icon = { Icon(Icons.Outlined.PersonRemove, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                    title = { Text("Delete Account?", fontWeight = FontWeight.Bold) },
                    text = {
                        Text(
                            "Your profile will be anonymized and deactivated. Any open emergencies you posted will be cancelled and responding donors will be notified automatically.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    confirmButton = {
                        Button(
                            enabled = !isDeletingAccount,
                            onClick = {
                                val executeDelete = {
                                    isDeletingAccount = true
                                    coroutineScope.launch {
                                        when (val res = apiRepo.deleteMyAccount()) {
                                            is NetworkResult.Success -> {
                                                dataManager.clearSession()
                                                showDeleteAccountDialog = false
                                                Toast.makeText(context, "Account deleted.", Toast.LENGTH_LONG).show()
                                                val restart = context.packageManager.getLaunchIntentForPackage(context.packageName)
                                                restart?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                                                if (restart != null) context.startActivity(restart)
                                            }
                                            is NetworkResult.Error -> {
                                                coroutineScope.launch { snackbarHostState.showSnackbar(res.message) }
                                            }
                                            is NetworkResult.Loading -> {}
                                        }
                                        isDeletingAccount = false
                                    }
                                }
                                val activity = context as? androidx.fragment.app.FragmentActivity
                                if (biometricEnabled && activity != null && com.example.abhijeet.bloodbank.data.repository.BiometricHelper.isBiometricAvailable(context)) {
                                    com.example.abhijeet.bloodbank.data.repository.BiometricHelper.authenticate(
                                        activity = activity,
                                        title = "Confirm Account Deletion",
                                        subtitle = "Verify your identity to permanently delete your account",
                                        onSuccess = { executeDelete() },
                                        onError = { err ->
                                            coroutineScope.launch { snackbarHostState.showSnackbar("Verification cancelled: $err") }
                                        }
                                    )
                                } else {
                                    executeDelete()
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(if (isDeletingAccount) "Deleting..." else "Delete Account", fontWeight = FontWeight.Bold)
                        }
                    },
                    dismissButton = {
                        TextButton(enabled = !isDeletingAccount, onClick = { showDeleteAccountDialog = false }) {
                            Text("Cancel")
                        }
                    }
                )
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
                icon = { Icon(Icons.Default.DeleteOutline, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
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
                                coroutineScope.launch { snackbarHostState.showSnackbar("Offline cache cleared") }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary)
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
                        TextField(
                            value = serverUrlInput,
                            onValueChange = { serverUrlInput = it },
                            label = { Text("API Base URL") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            colors = tonalTextFieldColors(MaterialTheme.colorScheme.surface)
                        )

                        healthPingStatus?.let {
                            Text(text = it, style = MaterialTheme.typography.bodySmall, color = statusAvailableColor(), fontWeight = FontWeight.Bold)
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
                icon = { Icon(Icons.Default.LocationOff, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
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
                                coroutineScope.launch { snackbarHostState.showSnackbar("Could not open Location settings") }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary)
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
    tint: Color = MaterialTheme.colorScheme.primary,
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
fun EligibilityBullet(text: String, tint: Color = statusAvailableColor()) {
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
        bottomBar = {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shadowElevation = 0.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth().navigationBarsPadding()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                    Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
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
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Submit Feedback", fontWeight = FontWeight.SemiBold)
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
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                    modifier = Modifier.size(64.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.SupportAgent, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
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
                                tint = if (star <= userRating) TierGold else MaterialTheme.colorScheme.outline,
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
                    TextField(
                        value = feedbackText,
                        onValueChange = { feedbackText = it },
                        label = { Text("Your Message or Feature Request") },
                        modifier = Modifier.fillMaxWidth().height(160.dp),
                        shape = RoundedCornerShape(16.dp),
                        colors = tonalTextFieldColors(MaterialTheme.colorScheme.surface)
                    )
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
                Surface(
                    shape = CircleShape,
                    color = com.example.abhijeet.bloodbank.ui.theme.heroBlushContainerColor(),
                    shadowElevation = 0.dp,
                    modifier = Modifier.size(76.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(id = com.example.abhijeet.bloodbank.R.drawable.ic_blood_drop),
                            contentDescription = "LifeShare Logo",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(38.dp)
                        )
                    }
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
                        tint = MaterialTheme.colorScheme.primary,
                        label = "UI & Language",
                        value = "100% Kotlin • Jetpack Compose & Material 3"
                    )
                    SecondaryRowDivider()
                    AboutInfoRow(
                        icon = Icons.Default.Storage,
                        tint = MaterialTheme.colorScheme.primary,
                        label = "State & Offline Persistence",
                        value = "Coroutines, StateFlow & Jetpack DataStore"
                    )
                    SecondaryRowDivider()
                    AboutInfoRow(
                        icon = Icons.Default.NotificationsActive,
                        tint = statusBusyColor(),
                        label = "Push & Alert Engine",
                        value = "Multi-Channel Firebase Cloud Messaging (FCM)"
                    )
                    SecondaryRowDivider()
                    AboutInfoRow(
                        icon = Icons.Default.VerifiedUser,
                        tint = statusAvailableColor(),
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
                        SecondaryIconBadge(Icons.Default.Email, tint = MaterialTheme.colorScheme.primary)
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
