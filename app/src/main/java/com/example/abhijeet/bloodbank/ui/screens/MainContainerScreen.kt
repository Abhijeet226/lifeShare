package com.example.abhijeet.bloodbank.ui.screens

import android.app.Activity
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.ui.draw.scale
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import com.example.abhijeet.bloodbank.ui.navigation.BottomNavTab
import com.example.abhijeet.bloodbank.ui.theme.BrandCrimson
import com.example.abhijeet.bloodbank.ui.theme.BrandCrimsonContainer

@Composable
fun MainContainerScreen(
    onNavigateToEmergencyDetail: (String) -> Unit,
    onNavigateToChat: (String) -> Unit = {},
    onNavigateToCreateEmergency: () -> Unit,
    onNavigateToNotifications: () -> Unit,
    onNavigateToHistory: () -> Unit,
    onNavigateToCoordinator: () -> Unit,
    onNavigateToAdmin: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onNavigateToUpdateProfile: () -> Unit,
    onNavigateToUpdatePassword: () -> Unit,
    onNavigateToFeedback: () -> Unit,
    onNavigateToAbout: () -> Unit,
    onLogout: () -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val dataManager = remember { com.example.abhijeet.bloodbank.data.repository.DataManager.getInstance(context) }
    val currentUser by dataManager.currentUserFlow.collectAsState(initial = dataManager.getCurrentUser())
    val isAdmin = currentUser?.isAdmin == true
    val isCoordinator = !isAdmin && currentUser?.isCoordinator == true

    var previewDonorHome by rememberSaveable { mutableStateOf(false) }
    var selectedTab by rememberSaveable { mutableStateOf(BottomNavTab.Home) }
    val saveableStateHolder = rememberSaveableStateHolder()
    var isBottomBarVisible by remember { mutableStateOf(true) }
    var lastBackPressTime by remember { mutableLongStateOf(0L) }
    val userKey = currentUser?.id?.takeIf { it.isNotBlank() } ?: currentUser?.email
    val seenSosIds by remember(userKey) { dataManager.seenSosIdsFlowForUser(userKey) }.collectAsState(initial = emptySet())
    var optimisticSeenIds by remember(userKey) { mutableStateOf(emptySet<String>()) }
    var knownSosIds by remember {
        mutableStateOf(
            com.example.abhijeet.bloodbank.data.repository.ApiRepository.cachedEmergencies
                ?.map { it.id }?.filter { it.isNotBlank() }?.distinct() ?: emptyList()
        )
    }
    val allSeenIds = remember(seenSosIds, optimisticSeenIds) { seenSosIds + optimisticSeenIds }
    val unseenSosCount = remember(knownSosIds, allSeenIds) {
        knownSosIds.count { it !in allSeenIds }
    }

    LaunchedEffect(userKey) {
        when (val res = com.example.abhijeet.bloodbank.data.repository.ApiRepository.getInstance().getEmergencies()) {
            is com.example.abhijeet.bloodbank.data.model.NetworkResult.Success -> {
                knownSosIds = res.data.map { it.id }.filter { it.isNotBlank() }.distinct()
            }
            else -> {}
        }
    }

    LaunchedEffect(selectedTab, knownSosIds, userKey) {
        if (selectedTab == BottomNavTab.Emergency && knownSosIds.isNotEmpty()) {
            optimisticSeenIds = optimisticSeenIds + knownSosIds
            dataManager.markEmergenciesAsSeen(userKey, knownSosIds)
        }
    }

    // 1. If on Search, SOS, or Profile tab, Back gesture returns to Home tab first
    BackHandler(enabled = selectedTab != BottomNavTab.Home) {
        selectedTab = BottomNavTab.Home
    }

    // 1b. If Admin/Coordinator is previewing Donor Home, Back returns to Console/Desk first
    BackHandler(enabled = selectedTab == BottomNavTab.Home && (isAdmin || isCoordinator) && previewDonorHome) {
        previewDonorHome = false
    }

    // 2. If on Home tab, require double-back press within 2s to exit app
    BackHandler(enabled = selectedTab == BottomNavTab.Home && !((isAdmin || isCoordinator) && previewDonorHome)) {
        val now = System.currentTimeMillis()
        if (now - lastBackPressTime < 2000L) {
            (context as? Activity)?.finish()
        } else {
            lastBackPressTime = now
            Toast.makeText(context, "Press back again to exit", Toast.LENGTH_SHORT).show()
        }
    }

    val scrollConnection = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                val delta = available.y
                if (delta < -14f && isBottomBarVisible) {
                    isBottomBarVisible = false
                } else if (delta > 14f && !isBottomBarVisible) {
                    isBottomBarVisible = true
                }
                return Offset.Zero
            }
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0.dp, 0.dp, 0.dp, 0.dp),
        bottomBar = {
            AnimatedVisibility(
                visible = isBottomBarVisible,
                enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
                exit = slideOutVertically(targetOffsetY = { it }) + fadeOut()
            ) {
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    tonalElevation = 0.dp
                ) {
                    BottomNavTab.ALL.forEach { tab ->
                        val isSelected = selectedTab == tab
                        val tabLabel = when {
                            tab == BottomNavTab.Home && isAdmin && !previewDonorHome -> "Console"
                            tab == BottomNavTab.Home && isCoordinator && !previewDonorHome -> "Desk"
                            else -> tab.title
                        }
                        val tabIcon = when {
                            tab == BottomNavTab.Home && isAdmin && !previewDonorHome -> if (isSelected) Icons.Filled.AdminPanelSettings else Icons.Outlined.AdminPanelSettings
                            tab == BottomNavTab.Home && isCoordinator && !previewDonorHome -> if (isSelected) Icons.Filled.VerifiedUser else Icons.Outlined.VerifiedUser
                            else -> getTabIcon(tab, isSelected)
                        }
                        val iconScale by animateFloatAsState(
                            targetValue = if (isSelected) 1.12f else 1.0f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                stiffness = Spring.StiffnessMedium
                            ),
                            label = "NavIconScale"
                        )
                        NavigationBarItem(
                            selected = isSelected,
                            onClick = {
                                if (tab == BottomNavTab.Emergency && knownSosIds.isNotEmpty()) {
                                    optimisticSeenIds = optimisticSeenIds + knownSosIds
                                }
                                if (selectedTab != tab) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    selectedTab = tab
                                }
                            },
                            icon = {
                                if (tab == BottomNavTab.Emergency && unseenSosCount > 0) {
                                    BadgedBox(
                                        badge = {
                                            Badge(
                                                containerColor = MaterialTheme.colorScheme.primary,
                                                contentColor = androidx.compose.ui.graphics.Color.White
                                            ) {
                                                Text(if (unseenSosCount > 99) "99+" else "$unseenSosCount")
                                            }
                                        }
                                    ) {
                                        Icon(
                                            imageVector = tabIcon,
                                            contentDescription = tabLabel,
                                            modifier = Modifier.scale(iconScale)
                                        )
                                    }
                                } else {
                                    Icon(
                                        imageVector = tabIcon,
                                        contentDescription = tabLabel,
                                        modifier = Modifier.scale(iconScale)
                                    )
                                }
                            },
                            label = { Text(tabLabel) },
                            alwaysShowLabel = true,
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        )
                    }
                }
            }
        },
        modifier = Modifier.nestedScroll(scrollConnection)
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = if (isBottomBarVisible) padding.calculateBottomPadding() else 0.dp)
        ) {
            Crossfade(
                targetState = selectedTab,
                animationSpec = tween(durationMillis = 180),
                label = "BottomTabCrossfade"
            ) { currentTab ->
                saveableStateHolder.SaveableStateProvider(currentTab.name) {
                    when (currentTab) {
                        BottomNavTab.Home -> when {
                            isAdmin && !previewDonorHome -> AdminDashboardScreen(
                                onNavigateBack = { selectedTab = BottomNavTab.Profile },
                                showBackButton = false,
                                onNavigateToEmergencyDetail = onNavigateToEmergencyDetail
                            )
                            isCoordinator && !previewDonorHome -> CoordinatorVerificationScreen(
                                onNavigateBack = { selectedTab = BottomNavTab.Profile },
                                showBackButton = false,
                                onBroadcastSos = onNavigateToCreateEmergency,
                                onNavigateToEmergencyDetail = onNavigateToEmergencyDetail,
                                onNavigateToChat = onNavigateToChat
                            )
                            else -> HomeScreen(
                                onNavigateToEmergencyDetail = onNavigateToEmergencyDetail,
                                onNavigateToSOSBroadcast = onNavigateToCreateEmergency,
                                onNavigateToSearch = { selectedTab = BottomNavTab.Search },
                                onNavigateToNotifications = onNavigateToNotifications,
                                onNavigateToHistory = onNavigateToHistory,
                                onNavigateToCoordinator = onNavigateToCoordinator,
                                onNavigateToAdmin = onNavigateToAdmin
                            )
                        }
                        BottomNavTab.Emergency -> EmergencyScreen(
                            onNavigateToEmergencyDetail = onNavigateToEmergencyDetail,
                            onNavigateToCreateEmergency = onNavigateToCreateEmergency
                        )
                        BottomNavTab.Search -> SearchScreen()
                        BottomNavTab.Profile -> ProfileScreen(
                            onNavigateToUpdateProfile = onNavigateToUpdateProfile,
                            onNavigateToUpdatePassword = onNavigateToUpdatePassword,
                            onNavigateToHistory = onNavigateToHistory,
                            onNavigateToSettings = onNavigateToSettings,
                            onNavigateToFeedback = onNavigateToFeedback,
                            onNavigateToAbout = onNavigateToAbout,
                            onNavigateToAdmin = onNavigateToAdmin,
                            onNavigateToCoordinator = onNavigateToCoordinator,
                            isPreviewingDonorHome = previewDonorHome,
                            onToggleDonorHomePreview = {
                                previewDonorHome = !previewDonorHome
                                selectedTab = BottomNavTab.Home
                            },
                            onLogout = onLogout
                        )
                    }
                }
            }
        }
    }
}

private fun getTabIcon(tab: BottomNavTab, selected: Boolean): ImageVector {
    return when (tab) {
        BottomNavTab.Home -> if (selected) Icons.Filled.Home else Icons.Outlined.Home
        BottomNavTab.Emergency -> if (selected) Icons.Filled.Emergency else Icons.Outlined.Emergency
        BottomNavTab.Search -> if (selected) Icons.Filled.Search else Icons.Outlined.Search
        BottomNavTab.Profile -> if (selected) Icons.Filled.Person else Icons.Outlined.Person
    }
}
