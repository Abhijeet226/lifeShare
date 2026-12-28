package com.example.abhijeet.bloodbank.ui.screens

import android.widget.Toast
import androidx.compose.animation.*
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.abhijeet.bloodbank.data.model.*
import com.example.abhijeet.bloodbank.data.repository.ApiRepository
import com.example.abhijeet.bloodbank.data.repository.DataManager
import com.example.abhijeet.bloodbank.ui.components.tonalTextFieldColors
import com.example.abhijeet.bloodbank.ui.theme.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun EmergencyChatScreen(
    emergencyId: String,
    onNavigateBack: () -> Unit,
    onNavigateToTracking: (String) -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val apiRepo = remember { ApiRepository.getInstance() }
    val dataManager = remember { DataManager.getInstance(context) }
    val currentUser = remember { dataManager.getCurrentUser() }
    val currentUserId = currentUser?.id.orEmpty()
    val currentUserName = currentUser?.name.orEmpty()

    val haptic = LocalHapticFeedback.current
    val listState = rememberLazyListState()
    val snackbarHostState = remember { SnackbarHostState() }

    var messages by remember { mutableStateOf<List<ChatMessage>>(emptyList()) }
    var fleetTracking by remember { mutableStateOf<EmergencyTrackingResponse?>(null) }
    var inputText by remember { mutableStateOf("") }
    var isOffline by remember { mutableStateOf(false) }
    var isInitialScrolled by remember { mutableStateOf(false) }
    val offlineQueue = remember { mutableStateListOf<ChatMessage>() }

    // Proactively initialize token for API repository
    LaunchedEffect(Unit) {
        val token = dataManager.authToken
        if (!token.isNullOrBlank()) {
            apiRepo.tokenProvider = { token }
        }
    }

    // Helper to check if a NetworkResult.Error is a genuine socket/network failure
    fun isRealNetworkFailure(error: NetworkResult.Error): Boolean {
        val msg = error.message.orEmpty()
        return error.statusCode == -1 ||
                error.statusCode == null ||
                msg.contains("connection", ignoreCase = true) ||
                msg.contains("timeout", ignoreCase = true) ||
                msg.contains("network", ignoreCase = true) ||
                msg.contains("failed to connect", ignoreCase = true) ||
                msg.contains("unreachable", ignoreCase = true)
    }

    // Safe Polling Loop for Server Messages & Live Fleet Status
    LaunchedEffect(emergencyId) {
        if (emergencyId.isBlank()) return@LaunchedEffect

        while (true) {
            val token = dataManager.authToken
            if (!token.isNullOrBlank()) {
                apiRepo.tokenProvider = { token }
            }

            // 1. Fetch Chat Messages
            when (val chatRes = apiRepo.getChatHistory(emergencyId)) {
                is NetworkResult.Success -> {
                    val isRecoveringFromOffline = isOffline
                    isOffline = false
                    val serverMessages = chatRes.data.messages.orEmpty()

                    // Deduplicate with pending offline queue
                    val pendingList = offlineQueue.toList()
                    val combined = ArrayList<ChatMessage>()
                    combined.addAll(serverMessages)
                    pendingList.forEach { pending ->
                        // Add only if server doesn't already have identical text from sender
                        if (serverMessages.none { it.senderId.orEmpty() == pending.senderId.orEmpty() && it.messageText.orEmpty() == pending.messageText.orEmpty() }) {
                            combined.add(pending)
                        }
                    }
                    messages = combined

                    // Scroll to bottom on initial load
                    if (!isInitialScrolled && messages.isNotEmpty()) {
                        isInitialScrolled = true
                        try {
                            listState.scrollToItem(messages.size - 1)
                        } catch (e: Exception) {}
                    }

                    // Flush pending offline queue if reconnected
                    if (isRecoveringFromOffline && pendingList.isNotEmpty()) {
                        val toSend = ArrayList(pendingList)
                        offlineQueue.clear()
                        for (pendingMsg in toSend) {
                            try {
                                val pText = pendingMsg.messageText.orEmpty()
                                val pType = pendingMsg.messageType.orEmpty().ifBlank { "TEXT" }
                                val sendRes = if (pType == "MILESTONE") {
                                    apiRepo.sendEtaUpdate(
                                        emergencyId = emergencyId,
                                        etaMinutes = null,
                                        lat = pendingMsg.latitude,
                                        lng = pendingMsg.longitude,
                                        customStatus = pText
                                    )
                                } else {
                                    apiRepo.sendChatMessage(emergencyId, pText, pType)
                                }
                                if (sendRes is NetworkResult.Error && isRealNetworkFailure(sendRes)) {
                                    offlineQueue.add(pendingMsg)
                                }
                            } catch (e: Exception) {
                                offlineQueue.add(pendingMsg)
                            }
                        }
                    }
                }
                is NetworkResult.Error -> {
                    if (isRealNetworkFailure(chatRes)) {
                        isOffline = true
                    } else if (chatRes.statusCode == 404) {
                        // Empty chatroom on server
                        isOffline = false
                        messages = offlineQueue.toList()
                    } else {
                        isOffline = false
                    }
                }
                is NetworkResult.Loading -> {}
            }

            // 2. Fetch Multi-Donor Fleet Tracking
            when (val trackRes = apiRepo.getEmergencyTracking(emergencyId)) {
                is NetworkResult.Success -> {
                    fleetTracking = trackRes.data
                }
                else -> {}
            }

            delay(3500) // 3.5s periodic polling interval
        }
    }

    // Function to send custom text message
    fun sendTextMessage(text: String) {
        val trimmed = text.trim()
        if (trimmed.isBlank()) return
        val senderDisplayName = if (currentUserName.isNotBlank()) currentUserName else "Me"
        val optimisticMsg = ChatMessage(
            id = "pending_${System.currentTimeMillis()}",
            emergencyId = emergencyId,
            senderId = currentUserId,
            senderName = senderDisplayName,
            senderRole = currentUser?.role.orEmpty().ifBlank { "DONOR" },
            messageText = trimmed,
            messageType = "TEXT",
            isSelf = true,
            isPending = true
        )

        messages = messages + optimisticMsg
        inputText = ""
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)

        coroutineScope.launch {
            try {
                if (messages.isNotEmpty()) {
                    listState.scrollToItem(messages.size - 1)
                }
            } catch (e: Exception) {}

            when (val res = apiRepo.sendChatMessage(emergencyId, trimmed, "TEXT")) {
                is NetworkResult.Success -> {
                    isOffline = false
                    val refreshed = apiRepo.getChatHistory(emergencyId)
                    if (refreshed is NetworkResult.Success) {
                        messages = refreshed.data.messages.orEmpty() + offlineQueue.toList()
                    }
                }
                is NetworkResult.Error -> {
                    if (isRealNetworkFailure(res)) {
                        isOffline = true
                        offlineQueue.add(optimisticMsg)
                        coroutineScope.launch { snackbarHostState.showSnackbar("Network offline: Message queued for auto-sync") }
                    } else {
                        isOffline = false
                        messages = messages.filter { it.id != optimisticMsg.id }
                        coroutineScope.launch { snackbarHostState.showSnackbar(res.message.orEmpty()) }
                    }
                }
                is NetworkResult.Loading -> {}
            }
        }
    }

    // Function to send quick milestone status chip
    fun sendMilestoneAction(action: MilestoneAction) {
        val senderDisplayName = if (currentUserName.isNotBlank()) currentUserName else "Me"
        val userLoc = dataManager.getLastKnownLocation()
        val optimisticMsg = ChatMessage(
            id = "milestone_${System.currentTimeMillis()}",
            emergencyId = emergencyId,
            senderId = currentUserId,
            senderName = senderDisplayName,
            senderRole = currentUser?.role.orEmpty().ifBlank { "DONOR" },
            messageText = action.text,
            messageType = "MILESTONE",
            latitude = userLoc?.first,
            longitude = userLoc?.second,
            isSelf = true,
            isPending = true
        )

        messages = messages + optimisticMsg

        coroutineScope.launch {
            try {
                if (messages.isNotEmpty()) {
                    listState.scrollToItem(messages.size - 1)
                }
            } catch (e: Exception) {}

            when (val res = apiRepo.sendEtaUpdate(
                emergencyId = emergencyId,
                etaMinutes = null,
                lat = userLoc?.first,
                lng = userLoc?.second,
                customStatus = action.text
            )) {
                is NetworkResult.Success -> {
                    isOffline = false
                    val refreshed = apiRepo.getChatHistory(emergencyId)
                    if (refreshed is NetworkResult.Success) {
                        messages = refreshed.data.messages.orEmpty() + offlineQueue.toList()
                    }
                }
                is NetworkResult.Error -> {
                    if (isRealNetworkFailure(res)) {
                        isOffline = true
                        offlineQueue.add(optimisticMsg)
                        coroutineScope.launch { snackbarHostState.showSnackbar("Network offline: Milestone queued for auto-sync") }
                    } else {
                        isOffline = false
                        messages = messages.filter { it.id != optimisticMsg.id }
                        coroutineScope.launch { snackbarHostState.showSnackbar(res.message.orEmpty()) }
                    }
                }
                is NetworkResult.Loading -> {}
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
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = onNavigateBack, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        Column(modifier = Modifier.weight(1f, fill = false)) {
                            Text(
                                text = "Coordination Room",
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onBackground,
                                maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (isOffline) "⚠️ Offline (Queued)" else "Live coordination",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                color = if (isOffline) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    }
                    IconButton(onClick = { onNavigateToTracking(emergencyId) }, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Default.Map, contentDescription = "Map Tracking", tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(MaterialTheme.colorScheme.background)
        ) {
            // Offline Warning Strip
            AnimatedVisibility(
                visible = isOffline || offlineQueue.isNotEmpty(),
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.CloudOff, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            "Network offline: Status & messages will automatically sync once connected.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            // Pinned Multi-Donor Live Fleet Ticker Banner
            val donorsList = fleetTracking?.donors.orEmpty()
            val activeEnRoute = donorsList.filter {
                val s = it.journeyStatus.orEmpty().uppercase()
                s == "TRAVELLING" || s == "ACCEPTED"
            }

            AnimatedVisibility(
                visible = activeEnRoute.isNotEmpty(),
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .clickable { onNavigateToTracking(emergencyId) },
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shadowElevation = 0.dp
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.DirectionsCar, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            if (activeEnRoute.size == 1) {
                                val d = activeEnRoute.first()
                                val donorName = d.name.orEmpty().ifBlank { "Donor" }
                                val bloodGrp = d.bloodGroup.orEmpty().ifBlank { "Blood" }
                                val eta = d.etaMinutes
                                val dist = d.distanceKm
                                Text(
                                    text = "En Route: $donorName ($bloodGrp)",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Text(
                                    text = "~${eta}m away • ${String.format(java.util.Locale.US, "%.1f km", dist)} (Tap for Live Map)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                                )
                            } else {
                                Text(
                                    text = "Fleet Radar (${activeEnRoute.size} Donors En Route)",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                val summary = activeEnRoute.sortedBy { it.etaMinutes }.joinToString(" • ") { donor ->
                                    val firstName = donor.name.orEmpty().split(" ").firstOrNull().orEmpty().ifBlank { "Donor" }
                                    "$firstName ~${donor.etaMinutes}m"
                                }
                                Text(
                                    text = "$summary (Tap for Live Map)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                                )
                            }
                        }
                        Icon(Icons.Default.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                }
            }

            // Chat Messages Feed or Empty State Hero
            if (messages.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(20.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        border = androidx.compose.foundation.BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = statusAvailableColor().copy(alpha = 0.14f),
                                modifier = Modifier.size(56.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Default.VerifiedUser,
                                        contentDescription = null,
                                        tint = statusAvailableColor(),
                                        modifier = Modifier.size(30.dp)
                                    )
                                }
                            }
                            Text(
                                text = "Emergency Coordination Room",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                            )
                            Text(
                                text = "Direct instant channel between Requester, Responding Donors, and Hospital Desk. All updates sync in real time.",
                                style = MaterialTheme.typography.bodySmall,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        Icons.Default.TouchApp,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Tap a milestone status below to notify the team instantly",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp),
                        state = listState,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        contentPadding = PaddingValues(vertical = 8.dp)
                    ) {
                        itemsIndexed(
                            items = messages,
                            key = { index, msg ->
                                val mId = msg.id.orEmpty()
                                val mTime = msg.createdAt.orEmpty()
                                if (mId.isNotBlank()) "${mId}_$index" else "msg_${mTime}_$index"
                            }
                        ) { index, msg ->
                            val prev = if (index > 0) messages[index - 1] else null
                            val isGrouped = prev != null &&
                                prev.senderId.orEmpty().isNotBlank() &&
                                prev.senderId.orEmpty() == msg.senderId.orEmpty() &&
                                prev.messageType.orEmpty().uppercase() == "TEXT" &&
                                msg.messageType.orEmpty().uppercase() == "TEXT"
                            val clipboard = LocalClipboardManager.current
                            ChatBubble(
                                message = msg,
                                currentUserId = currentUserId,
                                currentUserName = currentUserName,
                                isGroupedWithPrevious = isGrouped,
                                onCopyText = { text ->
                                    clipboard.setText(AnnotatedString(text))
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    coroutineScope.launch { snackbarHostState.showSnackbar("Message copied") }
                                }
                            )
                        }
                    }

                    // Floating Scroll-to-Bottom Pill when reading older messages
                    val showScrollToBottom by remember {
                        derivedStateOf {
                            messages.size > 4 &&
                                (listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) < messages.lastIndex - 1
                        }
                    }
                    if (showScrollToBottom) {
                        SmallFloatingActionButton(
                            onClick = {
                                coroutineScope.launch {
                                    listState.animateScrollToItem(messages.lastIndex)
                                }
                            },
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = MaterialTheme.colorScheme.primary,
                            shape = CircleShape,
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(end = 14.dp, bottom = 10.dp)
                        ) {
                            Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Scroll to latest")
                        }
                    }
                }
            }

            // Milestone Quick Action Chips Row
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(vertical = 8.dp),
                contentPadding = PaddingValues(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(MilestoneAction.ALL, key = { it.id }) { action ->
                    val (bgColor, textColor, borderColor) = when (action.id) {
                        "on_way" -> Triple(statusAvailableColor().copy(alpha = 0.14f), statusAvailableColor(), statusAvailableColor().copy(alpha = 0.35f))
                        "in_traffic" -> Triple(statusBusyColor().copy(alpha = 0.14f), statusBusyColor(), statusBusyColor().copy(alpha = 0.35f))
                        "reached_gate" -> Triple(MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        "at_desk" -> Triple(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f), MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f))
                        "which_ward" -> Triple(MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f), MaterialTheme.colorScheme.onTertiaryContainer, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.3f))
                        "started" -> Triple(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f), MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
                        else -> Triple(MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.colorScheme.onSurfaceVariant, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = bgColor,
                        border = androidx.compose.foundation.BorderStroke(0.5.dp, borderColor),
                        modifier = Modifier.clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            sendMilestoneAction(action)
                        }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.NearMe,
                                contentDescription = null,
                                tint = textColor,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = action.label,
                                color = textColor,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            // Chat Input Bar (flat surface + hairline divider)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shadowElevation = 0.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .imePadding()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextField(
                        value = inputText,
                        onValueChange = { inputText = it },
                        placeholder = { Text("Coordinate with team...") },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(24.dp),
                        maxLines = 3,
                        colors = tonalTextFieldColors()
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    val canSend = inputText.isNotBlank()
                    IconButton(
                        onClick = { if (canSend) sendTextMessage(inputText) },
                        enabled = canSend,
                        colors = IconButtonDefaults.iconButtonColors(
                            containerColor = if (canSend) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                            disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                        ),
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.Send,
                            contentDescription = "Send",
                            tint = if (canSend) Color.White else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChatBubble(
    message: ChatMessage,
    currentUserId: String = "",
    currentUserName: String = "",
    isGroupedWithPrevious: Boolean = false,
    onCopyText: (String) -> Unit = {}
) {
    val sId = message.senderId.orEmpty()
    val sName = message.senderName.orEmpty().ifBlank { "User" }
    val sRole = message.senderRole.orEmpty()
    val sText = message.messageText.orEmpty()
    val sType = message.messageType.orEmpty().uppercase()

    // Centered System Event Pill (Google Messages style)
    if (sType == "STATUS_CHANGE" || sType == "ETA_UPDATE") {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shadowElevation = 0.dp
            ) {
                Text(
                    text = sText,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                )
            }
        }
        return
    }

    // Robust Multi-Factor Self-Determination
    val isMine = message.isSelf ||
            message.isMine ||
            (currentUserId.isNotBlank() && sId.isNotBlank() && sId.equals(currentUserId, ignoreCase = true)) ||
            (currentUserName.isNotBlank() && sName.equals(currentUserName, ignoreCase = true)) ||
            sName.equals("Me", ignoreCase = true)

    val isMilestone = sType == "MILESTONE"

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isMine) Alignment.End else Alignment.Start
    ) {
        if (isMilestone) {
            // Milestone / Quick Status Message
            Surface(
                shape = RoundedCornerShape(
                    topStart = 16.dp,
                    topEnd = 16.dp,
                    bottomStart = if (isMine) 16.dp else 4.dp,
                    bottomEnd = if (isMine) 4.dp else 16.dp
                ),
                color = if (isMine) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondaryContainer,
                shadowElevation = 0.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Default.NearMe,
                        contentDescription = null,
                        tint = if (isMine) Color.White else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        if (!isMine && sName.isNotBlank()) {
                            Text(
                                text = if (sRole.isNotBlank()) "$sName ($sRole)" else sName,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f)
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                        }
                        Text(
                            text = sText,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            color = if (isMine) Color.White else MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        if (message.isPending) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(top = 2.dp)
                            ) {
                                Icon(
                                    Icons.Default.Schedule,
                                    contentDescription = "Pending Sync",
                                    tint = if (isMine) Color.White.copy(alpha = 0.7f) else MaterialTheme.colorScheme.outline,
                                    modifier = Modifier.size(11.dp)
                                )
                                Spacer(modifier = Modifier.width(3.dp))
                                Text(
                                    text = "Queued",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                    color = if (isMine) Color.White.copy(alpha = 0.7f) else MaterialTheme.colorScheme.outline
                                )
                            }
                        }
                    }
                }
            }
        } else {
            // Standard User Message Bubble (grouped cleanly)
            if (!isMine && !isGroupedWithPrevious) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(start = 8.dp, bottom = 2.dp)
                ) {
                    Text(
                        text = sName,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (sRole.isNotBlank()) {
                        val roleBg = when (sRole.uppercase()) {
                            "REQUESTER" -> MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                            "DONOR" -> statusAvailableColor().copy(alpha = 0.14f)
                            "COORDINATOR" -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                            "ADMIN" -> MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f)
                            else -> MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                        }
                        val roleText = when (sRole.uppercase()) {
                            "REQUESTER" -> MaterialTheme.colorScheme.primary
                            "DONOR" -> statusAvailableColor()
                            "COORDINATOR" -> MaterialTheme.colorScheme.primary
                            "ADMIN" -> MaterialTheme.colorScheme.tertiary
                            else -> MaterialTheme.colorScheme.primary
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = roleBg
                        ) {
                            Text(
                                text = sRole,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                                color = roleText,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
            }

            val bubbleShape = RoundedCornerShape(
                topStart = if (!isMine && isGroupedWithPrevious) 6.dp else 16.dp,
                topEnd = if (isMine && isGroupedWithPrevious) 6.dp else 16.dp,
                bottomStart = if (isMine) 16.dp else 4.dp,
                bottomEnd = if (isMine) 4.dp else 16.dp
            )
            Surface(
                modifier = Modifier
                    .clip(bubbleShape)
                    .combinedClickable(
                        onClick = {},
                        onLongClick = { if (sText.isNotBlank()) onCopyText(sText) }
                    ),
                shape = bubbleShape,
                color = if (isMine) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                shadowElevation = 0.dp
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                    Text(
                        text = sText,
                        color = if (isMine) Color.White else MaterialTheme.colorScheme.onSurface,
                        style = MaterialTheme.typography.bodyMedium
                    )

                    if (message.isPending) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(top = 2.dp).align(Alignment.End)
                        ) {
                            Icon(
                                Icons.Default.Schedule,
                                contentDescription = "Pending Sync",
                                tint = if (isMine) Color.White.copy(alpha = 0.7f) else MaterialTheme.colorScheme.outline,
                                modifier = Modifier.size(12.dp)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = "Queued",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = if (isMine) Color.White.copy(alpha = 0.7f) else MaterialTheme.colorScheme.outline
                            )
                        }
                    }
                }
            }
        }
    }
}
