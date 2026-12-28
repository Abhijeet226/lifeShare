package com.example.abhijeet.bloodbank.ui.screens

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.abhijeet.bloodbank.data.model.BloodBankModel
import com.example.abhijeet.bloodbank.data.model.LeaderboardDonor
import com.example.abhijeet.bloodbank.data.model.NetworkResult
import com.example.abhijeet.bloodbank.data.model.UserProfile
import com.example.abhijeet.bloodbank.data.repository.ApiRepository
import com.example.abhijeet.bloodbank.data.repository.DataManager
import com.example.abhijeet.bloodbank.ui.theme.*
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.TimeUnit

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(
    onNavigateToUpdateProfile: () -> Unit = {},
    onNavigateToUpdatePassword: () -> Unit = {},
    onNavigateToHistory: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onNavigateToFeedback: () -> Unit,
    onNavigateToAbout: () -> Unit,
    onNavigateToAdmin: () -> Unit = {},
    onNavigateToCoordinator: () -> Unit = {},
    isPreviewingDonorHome: Boolean = false,
    onToggleDonorHomePreview: () -> Unit = {},
    onLogout: () -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val dataManager = remember { DataManager.getInstance(context) }
    val apiRepo = remember { ApiRepository.getInstance() }

    var user by remember { mutableStateOf(dataManager.getCurrentUser()) }
    var isAvailable by remember { mutableStateOf(user?.isAvailable ?: true) }
    var isUpdatingAvailability by remember { mutableStateOf(false) }

    var qrBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var showQrZoomDialog by remember { mutableStateOf(false) }
    var showHallOfFameSheet by remember { mutableStateOf(false) }
    var showBloodBanksDialog by remember { mutableStateOf(false) }
    var leaderboard by remember { mutableStateOf<List<LeaderboardDonor>>(ApiRepository.cachedLeaderboard.orEmpty()) }
    var isRefreshing by remember { mutableStateOf(false) }

    // Calculate 90-day cooldown
    val (isUnderCooldown, daysRemaining, nextEligibleDateStr, cooldownProgress) = remember(user?.lastDonationDate) {
        val lastDateStr = user?.lastDonationDate
        if (lastDateStr.isNullOrBlank() || lastDateStr.equals("null", ignoreCase = true)) {
            Quad(false, 0, "Eligible Now", 1.0f)
        } else {
            try {
                val format = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
                val lastDate = format.parse(lastDateStr.take(10)) ?: Date()
                val diffMs = Date().time - lastDate.time
                val daysPassed = TimeUnit.MILLISECONDS.toDays(diffMs).toInt()
                val remaining = (90 - daysPassed).coerceAtLeast(0)
                val cal = Calendar.getInstance().apply {
                    time = lastDate
                    add(Calendar.DAY_OF_YEAR, 90)
                }
                val nextDate = format.format(cal.time)
                val progress = (daysPassed / 90f).coerceIn(0f, 1f)
                Quad(remaining > 0, remaining, nextDate, progress)
            } catch (e: Exception) {
                Quad(false, 0, "Eligible Now", 1.0f)
            }
        }
    }

    fun refreshProfile(showSpinner: Boolean = true) {
        if (showSpinner) isRefreshing = true
        coroutineScope.launch {
            when (val res = apiRepo.getProfile()) {
                is NetworkResult.Success -> {
                    user = res.data
                    dataManager.saveCurrentUser(res.data)
                    isAvailable = if (isUnderCooldown) false else res.data.isAvailable
                }
                else -> {}
            }
            when (val leadRes = apiRepo.getLeaderboard()) {
                is NetworkResult.Success -> {
                    leaderboard = leadRes.data
                    ApiRepository.cachedLeaderboard = leadRes.data
                }
                else -> {}
            }
            isRefreshing = false
        }
    }

    // Refresh profile and leaderboard from server (silent when cached)
    LaunchedEffect(Unit) {
        refreshProfile(showSpinner = false)
    }

    LaunchedEffect(user?.id) {
        val donorId = user?.id ?: "donor_lifeshare"
        try {
            val writer = QRCodeWriter()
            val bitMatrix = writer.encode(
                "LIFESHARE_DONOR:$donorId:${user?.bloodGroup ?: "O+"}:${user?.name ?: "Donor"}",
                BarcodeFormat.QR_CODE,
                512,
                512
            )
            val bmp = Bitmap.createBitmap(512, 512, Bitmap.Config.RGB_565)
            for (x in 0 until 512) {
                for (y in 0 until 512) {
                    bmp.setPixel(x, y, if (bitMatrix.get(x, y)) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
                }
            }
            qrBitmap = bmp
        } catch (e: Exception) {
            qrBitmap = null
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0.dp, 0.dp, 0.dp, 0.dp),
        topBar = {
            Surface(
                color = MaterialTheme.colorScheme.background,
                modifier = Modifier.fillMaxWidth().statusBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .padding(horizontal = 20.dp, vertical = 0.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Donor Profile",
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    IconButton(onClick = onNavigateToSettings, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Default.Settings, contentDescription = "Settings")
                    }
                }
            }
        }
    ) { padding ->
        androidx.compose.material3.pulltorefresh.PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = { refreshProfile() },
            modifier = Modifier.fillMaxSize().padding(padding)
        ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(top = 2.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Digital Donor Identity Card (Soft blush-pink hero)
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = heroBlushContainerColor()),
                border = androidx.compose.foundation.BorderStroke(0.5.dp, heroBlushBorderColor()),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "LIFESHARE DONOR PASS",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f),
                                letterSpacing = 1.5.sp
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = user?.name ?: "Voluntary Donor",
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "Unique ID: ${user?.id ?: "OD-DONOR"}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.LocationOn, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(15.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "${user?.location ?: "Bhubaneswar"}, Odisha",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primary,
                            shadowElevation = 0.dp
                        ) {
                            Text(
                                text = user?.bloodGroup ?: "O+",
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                color = Color.White,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 18.sp,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.15f))
                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "Verified Donations",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f)
                            )
                            Text(
                                text = "${user?.totalDonations ?: 0} Units Donated",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }

                        qrBitmap?.let { bmp ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = Color.White,
                                shadowElevation = 0.dp,
                                modifier = Modifier.clickable { showQrZoomDialog = true }
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.padding(4.dp)
                                ) {
                                    Image(
                                        bitmap = bmp.asImageBitmap(),
                                        contentDescription = "Donor QR",
                                        modifier = Modifier.size(52.dp)
                                    )
                                    Text(
                                        text = "Tap to Zoom",
                                        fontSize = 8.sp,
                                        color = Color.DarkGray,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Donor Availability Toggle Card (Symmetrical & Clean)
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = if (isAvailable && !isUnderCooldown) statusAvailableColor().copy(alpha = 0.12f) else MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                            modifier = Modifier.size(40.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    if (isAvailable && !isUnderCooldown) Icons.Default.VolunteerActivism else Icons.Default.Block,
                                    contentDescription = null,
                                    tint = if (isAvailable && !isUnderCooldown) statusAvailableColor() else MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.padding(end = 8.dp)) {
                            Text(
                                text = if (isUnderCooldown) "Donor Unavailable (In Cooldown)" else if (isAvailable) "Active Voluntary Donor" else "Inactive / Hidden",
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (isUnderCooldown) "Disabled during 90-day cooldown ($daysRemaining days left)" else if (isAvailable) "Discoverable for emergency SOS in Odisha" else "Hidden from emergency searches",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    com.example.abhijeet.bloodbank.ui.components.LifeShareSwitch(
                        checked = isAvailable && !isUnderCooldown,
                        enabled = !isUnderCooldown && !isUpdatingAvailability,
                        onCheckedChange = { checked ->
                            if (isUnderCooldown) {
                                Toast.makeText(context, "Cannot enable availability during 90-day cooldown", Toast.LENGTH_SHORT).show()
                                return@LifeShareSwitch
                            }
                            isAvailable = checked
                            isUpdatingAvailability = true
                            coroutineScope.launch {
                                val updatedUser = (user ?: UserProfile()).copy(isAvailable = checked)
                                user = updatedUser
                                dataManager.saveCurrentUser(updatedUser)
                                apiRepo.updateAvailability(checked)
                                isUpdatingAvailability = false
                            }
                        }
                    )
                }
            }

            // 90-Day Donation Cooldown & Eligibility Card (Symmetrical & Proportionate)
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                if (isUnderCooldown) Icons.Default.HourglassTop else Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = if (isUnderCooldown) statusBusyColor() else statusAvailableColor(),
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (isUnderCooldown) "90-Day Cooldown Active" else "Eligible to Donate",
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleSmall,
                                color = if (isUnderCooldown) statusBusyColor() else statusAvailableColor()
                            )
                        }

                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (isUnderCooldown) statusBusyColor().copy(alpha = 0.14f) else statusAvailableColor().copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = if (isUnderCooldown) "$daysRemaining Days Left" else "Ready",
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                color = if (isUnderCooldown) statusBusyColor() else statusAvailableColor(),
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    LinearProgressIndicator(
                        progress = { cooldownProgress },
                        modifier = Modifier.fillMaxWidth().height(6.dp),
                        color = if (isUnderCooldown) statusBusyColor() else statusAvailableColor(),
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        strokeCap = androidx.compose.ui.graphics.StrokeCap.Round
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Last Donated: ${user?.lastDonationDate?.take(10) ?: "None recorded"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "Next: $nextEligibleDateStr",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            // Karma & Milestone Badges Card (Symmetrical & Clean Layout)
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    // Header with Karma pill on top right
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Karma & Milestone Badges",
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleMedium
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "Verified voluntary lifesaving impact",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        // Karma points pill
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            border = androidx.compose.foundation.BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Default.Star,
                                    contentDescription = null,
                                    tint = TierGoldWarm,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = "${user?.karmaPoints ?: 0} Karma",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }

                    // Gamified Tier Progress Banner
                    val donations = user?.totalDonations ?: 0
                    val tierName = when {
                        donations >= 10 -> "Platinum Sentinel"
                        donations >= 5 -> "Gold Champion"
                        donations >= 2 -> "Silver Guardian"
                        donations >= 1 -> "Bronze Lifesaver"
                        else -> "Voluntary Recruit"
                    }
                    val tierColor = when {
                        donations >= 10 -> TierPlatinum
                        donations >= 5 -> TierGold
                        donations >= 2 -> TierSilverMuted
                        donations >= 1 -> TierBronze
                        else -> MaterialTheme.colorScheme.primary
                    }
                    val nextTarget = when {
                        donations >= 10 -> 10
                        donations >= 5 -> 10
                        donations >= 2 -> 5
                        donations >= 1 -> 2
                        else -> 1
                    }
                    val baseTarget = when {
                        donations >= 10 -> 10
                        donations >= 5 -> 5
                        donations >= 2 -> 2
                        donations >= 1 -> 1
                        else -> 0
                    }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = tierColor.copy(alpha = 0.12f),
                        border = androidx.compose.foundation.BorderStroke(0.5.dp, tierColor.copy(alpha = 0.35f))
                    ) {
                        Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Shield, contentDescription = null, tint = tierColor, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(text = "Rank: $tierName", fontWeight = FontWeight.Bold, color = tierColor, fontSize = 13.sp)
                                }
                                Text(
                                    text = if (donations >= 10) "MAX RANK" else "${nextTarget - donations} to next tier",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (donations < 10) {
                                Spacer(modifier = Modifier.height(6.dp))
                                val tierProgress = ((donations - baseTarget).toFloat() / (nextTarget - baseTarget).toFloat()).coerceIn(0f, 1f)
                                LinearProgressIndicator(
                                    progress = { tierProgress },
                                    modifier = Modifier.fillMaxWidth().height(4.dp),
                                    color = tierColor,
                                    trackColor = tierColor.copy(alpha = 0.2f),
                                    strokeCap = androidx.compose.ui.graphics.StrokeCap.Round
                                )
                            }
                        }
                    }

                    // 4 Symmetrical Achievement Badges Row
                    val isRareGroup = listOf("AB-", "B-", "O-", "A-").contains(user?.bloodGroup?.uppercase())

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        BadgeItem(
                            icon = Icons.Default.WaterDrop,
                            title = "First Drop",
                            isUnlocked = donations >= 1,
                            accentColor = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f)
                        )
                        BadgeItem(
                            icon = Icons.Default.HealthAndSafety,
                            title = "Rare Hero",
                            isUnlocked = isRareGroup,
                            accentColor = TierTeal,
                            modifier = Modifier.weight(1f)
                        )
                        BadgeItem(
                            icon = Icons.Default.Favorite,
                            title = "3x Saver",
                            isUnlocked = donations >= 3,
                            accentColor = TierSilverMuted,
                            modifier = Modifier.weight(1f)
                        )
                        BadgeItem(
                            icon = Icons.Default.WorkspacePremium,
                            title = "5x Hero",
                            isUnlocked = donations >= 5,
                            accentColor = TierGold,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    // Full-Width View Community Hall of Fame Button
                    Surface(
                        onClick = { showHallOfFameSheet = true },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                    ) {
                        Row(
                            modifier = Modifier.padding(vertical = 12.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.Star,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "View Community Hall of Fame",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            // Grouped Quick Actions Menu (ACCOUNT, DONATIONS, APP & SUPPORT)
            @Composable
            fun ProfileSection(label: String, items: List<Triple<androidx.compose.ui.graphics.vector.ImageVector, Pair<String, String>, () -> Unit>>) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        letterSpacing = 0.8.sp,
                        modifier = Modifier.padding(start = 6.dp, top = 4.dp, bottom = 4.dp)
                    )
                    items.forEachIndexed { idx, (icon, texts, onClick) ->
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = segmentedListShape(idx, items.size),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shadowElevation = 0.dp
                        ) {
                            ProfileMenuRow(
                                icon = icon,
                                title = texts.first,
                                subtitle = texts.second,
                                onClick = onClick
                            )
                        }
                    }
                }
            }

            val accountItems = buildList<Triple<androidx.compose.ui.graphics.vector.ImageVector, Pair<String, String>, () -> Unit>> {
                add(Triple(Icons.Default.Person, "Personal Information" to "Edit name, blood group, canonical city & phone", onNavigateToUpdateProfile))
                if (user?.isAdmin == true) {
                    add(Triple(Icons.Default.AdminPanelSettings, "Admin Console" to "KPI metrics, user permissions & audit logs", onNavigateToAdmin))
                }
                if (user?.isCoordinator == true || user?.isAdmin == true) {
                    add(Triple(Icons.Default.VerifiedUser, "Hospital Desk 2FA Verification" to "Scan donor passes & certify units at counter", onNavigateToCoordinator))
                    val switchTitle = if (isPreviewingDonorHome) {
                        if (user?.isAdmin == true) "Back to Admin Console" else "Back to Hospital Desk"
                    } else {
                        "View Donor Home"
                    }
                    val switchSub = if (isPreviewingDonorHome) {
                        "Return to your primary role workspace"
                    } else {
                        "Preview the donor feed & compatibility matrix"
                    }
                    add(Triple(Icons.Default.SwapHoriz, switchTitle to switchSub, onToggleDonorHomePreview))
                }
            }

            val donationItems = listOf(
                Triple(Icons.Default.History, "Donation History & Certificates" to "View tamper-proof certificates & QR receipts", onNavigateToHistory),
                Triple(Icons.Default.LocalHospital, "Nearby Blood Banks & Centers" to "Explore verified blood banks & inventory across Odisha") { showBloodBanksDialog = true }
            )

            val appItems = listOf(
                Triple(Icons.Default.Settings, "Settings & Privacy" to "Password, biometrics, live GPS & dynamic theme", onNavigateToSettings),
                Triple(Icons.Default.Feedback, "Feedback & Suggestions" to "Help us improve voluntary blood reach", onNavigateToFeedback),
                Triple(Icons.Default.Info, "About LifeShare" to "v${com.example.abhijeet.bloodbank.BuildConfig.VERSION_NAME} (Build ${com.example.abhijeet.bloodbank.BuildConfig.VERSION_CODE})", onNavigateToAbout)
            )

            ProfileSection("ACCOUNT", accountItems)
            ProfileSection("DONATIONS", donationItems)
            ProfileSection("APP & SUPPORT", appItems)

            // Subtle destructive Sign Out
            TextButton(
                onClick = {
                    dataManager.clearSession()
                    onLogout()
                },
                modifier = Modifier.fillMaxWidth().height(48.dp),
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
            ) {
                Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Sign Out", fontWeight = FontWeight.SemiBold)
            }

            Spacer(modifier = Modifier.height(20.dp))
        }
        }

        // Fullscreen / Zoomed QR Code Dialog (Wide, Flat QR Pass)
        if (showQrZoomDialog && qrBitmap != null) {
            Dialog(
                onDismissRequest = { showQrZoomDialog = false },
                properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
            ) {
                Card(
                    shape = RoundedCornerShape(28.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "Digital Donor Pass",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Present this QR code at the hospital desk for verification",
                                style = MaterialTheme.typography.bodySmall,
                                textAlign = TextAlign.Center,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        // Flat high-contrast QR container (0.dp shadow + crisp hairline border)
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = Color.White,
                            border = androidx.compose.foundation.BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                            shadowElevation = 0.dp
                        ) {
                            qrBitmap?.let { bmp ->
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = "Zoomed Donor QR",
                                    modifier = Modifier.size(240.dp).padding(16.dp)
                                )
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = heroBlushContainerColor(),
                            border = androidx.compose.foundation.BorderStroke(0.5.dp, heroBlushBorderColor()),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(user?.name ?: "Donor", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = "Blood Group: ${user?.bloodGroup ?: "O+"} • ${user?.location ?: "Odisha"}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "ID: ${user?.id ?: ""}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Button(
                            onClick = { showQrZoomDialog = false },
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                contentColor = MaterialTheme.colorScheme.onSurface
                            ),
                            elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp)
                        ) {
                            Text("Close", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }

        // Community Hall of Fame Sheet (Shared Component)
        if (showHallOfFameSheet) {
            com.example.abhijeet.bloodbank.ui.components.HallOfFameBottomSheet(
                leaderboard = leaderboard,
                onDismiss = { showHallOfFameSheet = false }
            )
        }

        // Odisha Blood Banks Directory Dialog
        if (showBloodBanksDialog) {
            BloodBanksDirectoryDialog(onDismiss = { showBloodBanksDialog = false })
        }
    }
}

@Composable
fun BadgeItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    isUnlocked: Boolean,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(CircleShape)
                .background(if (isUnlocked) accentColor.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(if (isUnlocked) accentColor else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = if (isUnlocked) Color.White else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f),
                    modifier = Modifier.size(16.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = title,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
            textAlign = TextAlign.Center,
            color = if (isUnlocked) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

@Composable
fun ProfileMenuRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            modifier = Modifier.size(38.dp),
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
            }
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(Icons.Default.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BloodBanksDirectoryDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val apiRepo = remember { ApiRepository.getInstance() }

    var bloodBanks by remember { mutableStateOf<List<BloodBankModel>>(emptyList()) }
    var cityQuery by remember { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(false) }

    fun fetchBloodBanks() {
        isLoading = true
        coroutineScope.launch {
            val query = if (cityQuery.isBlank()) null else cityQuery.trim()
            when (val res = apiRepo.getBloodBanks(query)) {
                is NetworkResult.Success -> bloodBanks = res.data
                else -> {}
            }
            isLoading = false
        }
    }

    LaunchedEffect(Unit) {
        fetchBloodBanks()
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.background,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = heroBlushContainerColor(),
                    border = androidx.compose.foundation.BorderStroke(0.5.dp, heroBlushBorderColor()),
                    modifier = Modifier.size(44.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.LocalHospital, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Odisha Blood Banks",
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "Verified centers & live unit availability",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Gmail-style search pill
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                shape = RoundedCornerShape(24.dp),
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
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    androidx.compose.foundation.text.BasicTextField(
                        value = cityQuery,
                        onValueChange = {
                            cityQuery = it
                            fetchBloodBanks()
                        },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                        cursorBrush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.primary),
                        modifier = Modifier.weight(1f),
                        decorationBox = { inner ->
                            Box(contentAlignment = Alignment.CenterStart) {
                                if (cityQuery.isEmpty()) {
                                    Text(
                                        text = "Search city or district",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                inner()
                            }
                        }
                    )
                    if (cityQuery.isNotEmpty()) {
                        IconButton(
                            onClick = {
                                cityQuery = ""
                                fetchBloodBanks()
                            },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.Default.Clear, contentDescription = "Clear", modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (isLoading) {
                Box(modifier = Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
            } else if (bloodBanks.isEmpty()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shadowElevation = 0.dp
                ) {
                    Box(modifier = Modifier.fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) {
                        Text(
                            text = if (cityQuery.isBlank()) "No blood banks available right now." else "No blood banks found for \"$cityQuery\"",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    itemsIndexed(bloodBanks, key = { index, b -> if (b.id.isNotBlank()) "${b.id}_$index" else "bb_$index" }) { index, bank ->
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = segmentedListShape(index, bloodBanks.size),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shadowElevation = 0.dp
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            text = bank.name,
                                            fontWeight = FontWeight.Bold,
                                            style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${bank.city}, Odisha • ${bank.type}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (bank.address.isNotBlank()) {
                                            Text(
                                                text = bank.address,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }

                                    Row {
                                        if (bank.contactNumber.isNotBlank()) {
                                            IconButton(
                                                onClick = {
                                                    try {
                                                        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${bank.contactNumber}"))
                                                        context.startActivity(intent)
                                                    } catch (_: Exception) {}
                                                },
                                                modifier = Modifier.size(40.dp)
                                            ) {
                                                Icon(Icons.Outlined.Call, contentDescription = "Call", tint = statusAvailableColor(), modifier = Modifier.size(20.dp))
                                            }
                                        }
                                        IconButton(
                                            onClick = {
                                                try {
                                                    val mapUri = Uri.parse("https://www.google.com/maps/search/?api=1&query=${Uri.encode("${bank.name}, ${bank.city}")}")
                                                    context.startActivity(Intent(Intent.ACTION_VIEW, mapUri))
                                                } catch (_: Exception) {}
                                            },
                                            modifier = Modifier.size(40.dp)
                                        ) {
                                            Icon(Icons.Default.Directions, contentDescription = "Navigate", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(8.dp))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = heroBlushContainerColor(),
                                        border = androidx.compose.foundation.BorderStroke(0.5.dp, heroBlushBorderColor())
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(Icons.Default.WaterDrop, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(13.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                text = "${bank.availableUnits} Units Available",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }

                                    Text(
                                        text = bank.timings,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            Button(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    contentColor = MaterialTheme.colorScheme.onSurface
                ),
                elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp)
            ) {
                Text("Close", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

