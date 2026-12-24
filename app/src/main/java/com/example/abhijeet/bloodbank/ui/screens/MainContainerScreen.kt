package com.example.abhijeet.bloodbank.ui.screens

import android.app.Activity
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.foundation.layout.*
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
    var selectedTab by rememberSaveable { mutableStateOf(BottomNavTab.Home) }
    val saveableStateHolder = rememberSaveableStateHolder()
    var isBottomBarVisible by remember { mutableStateOf(true) }
    var lastBackPressTime by remember { mutableLongStateOf(0L) }
    var activeSosCount by remember { mutableIntStateOf(com.example.abhijeet.bloodbank.data.repository.ApiRepository.cachedPlatformStats?.activeEmergencies ?: 0) }

    LaunchedEffect(Unit) {
        when (val res = com.example.abhijeet.bloodbank.data.repository.ApiRepository.getInstance().getPlatformStats()) {
            is com.example.abhijeet.bloodbank.data.model.NetworkResult.Success -> activeSosCount = res.data.activeEmergencies
            else -> {}
        }
    }

    // 1. If on Search, SOS, or Profile tab, Back gesture returns to Home tab first
    BackHandler(enabled = selectedTab != BottomNavTab.Home) {
        selectedTab = BottomNavTab.Home
    }

    // 2. If on Home tab, require double-back press within 2s to exit app
    BackHandler(enabled = selectedTab == BottomNavTab.Home) {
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
                        NavigationBarItem(
                            selected = isSelected,
                            onClick = {
                                if (selectedTab != tab) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    selectedTab = tab
                                }
                            },
                            icon = {
                                if (tab == BottomNavTab.Emergency && activeSosCount > 0) {
                                    BadgedBox(
                                        badge = {
                                            Badge(
                                                containerColor = BrandCrimson,
                                                contentColor = androidx.compose.ui.graphics.Color.White
                                            ) {
                                                Text(if (activeSosCount > 99) "99+" else "$activeSosCount")
                                            }
                                        }
                                    ) {
                                        Icon(
                                            imageVector = getTabIcon(tab, isSelected),
                                            contentDescription = tab.title
                                        )
                                    }
                                } else {
                                    Icon(
                                        imageVector = getTabIcon(tab, isSelected),
                                        contentDescription = tab.title
                                    )
                                }
                            },
                            label = { Text(tab.title) },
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
            saveableStateHolder.SaveableStateProvider(selectedTab.name) {
                when (selectedTab) {
                    BottomNavTab.Home -> HomeScreen(
                        onNavigateToEmergencyDetail = onNavigateToEmergencyDetail,
                        onNavigateToSOSBroadcast = onNavigateToCreateEmergency,
                        onNavigateToSearch = { selectedTab = BottomNavTab.Search },
                        onNavigateToNotifications = onNavigateToNotifications,
                        onNavigateToHistory = onNavigateToHistory,
                        onNavigateToCoordinator = onNavigateToCoordinator,
                        onNavigateToAdmin = onNavigateToAdmin
                    )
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
                        onLogout = onLogout
                    )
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
