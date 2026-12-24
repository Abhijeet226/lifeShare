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
    var leaderboard by remember { mutableStateOf<List<LeaderboardDonor>>(emptyList()) }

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

    // Refresh profile and leaderboard from server
    LaunchedEffect(Unit) {
        when (val res = apiRepo.getProfile()) {
            is NetworkResult.Success -> {
                user = res.data
                dataManager.saveCurrentUser(res.data)
                isAvailable = if (isUnderCooldown) false else res.data.isAvailable
            }
            else -> {}
        }
        when (val leadRes = apiRepo.getLeaderboard()) {
            is NetworkResult.Success -> leaderboard = leadRes.data
            else -> {}
        }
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
        topBar = {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth().statusBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Donor Profile",
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleMedium
                    )
                    IconButton(onClick = onNavigateToSettings, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Default.Settings, contentDescription = "Settings", modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(top = 2.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Digital Donor Identity Card
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                elevation = CardDefaults.cardElevation(defaultElevation = 3.dp)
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
                                Icon(Icons.Default.LocationOn, contentDescription = null, tint = BrandCrimson, modifier = Modifier.size(15.dp))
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
                            color = BrandCrimson,
                            shadowElevation = 3.dp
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
                                shadowElevation = 2.dp,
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
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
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
                            color = if (isAvailable && !isUnderCooldown) StatusAvailable.copy(alpha = 0.12f) else MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                            modifier = Modifier.size(40.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    if (isAvailable && !isUnderCooldown) Icons.Default.VolunteerActivism else Icons.Default.Block,
                                    contentDescription = null,
                                    tint = if (isAvailable && !isUnderCooldown) StatusAvailable else MaterialTheme.colorScheme.error,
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

                    Switch(
                        checked = isAvailable && !isUnderCooldown,
                        enabled = !isUnderCooldown && !isUpdatingAvailability,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = BrandCrimson
                        ),
                        onCheckedChange = { checked ->
                            if (isUnderCooldown) {
                                Toast.makeText(context, "Cannot enable availability during 90-day cooldown", Toast.LENGTH_SHORT).show()
                                return@Switch
                            }
                            isAvailable = checked
                            isUpdatingAvailability = true
                            coroutineScope.launch {
                                val updatedUser = (user ?: UserProfile()).copy(isAvailable = checked)
                                user = updatedUser
                                dataManager.saveCurrentUser(updatedUser)
                                apiRepo.updateAvailability(checked)
                                isUpdatingAvailability = false
                                Toast.makeText(context, if (checked) "Active for emergency donations" else "Availability set to inactive", Toast.LENGTH_SHORT).show()
                            }
                        }
                    )
                }
            }

            // 90-Day Donation Cooldown & Eligibility Card (Symmetrical & Proportionate)
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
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
                                tint = if (isUnderCooldown) Color(0xFFE65100) else StatusAvailable,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (isUnderCooldown) "90-Day Cooldown Active" else "Eligible to Donate",
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleSmall,
                                color = if (isUnderCooldown) Color(0xFFE65100) else StatusAvailable
                            )
                        }

                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (isUnderCooldown) Color(0xFFFFE0B2) else StatusAvailable.copy(alpha = 0.15f)
                        ) {
                            Text(
                                text = if (isUnderCooldown) "$daysRemaining Days Left" else "Ready",
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                color = if (isUnderCooldown) Color(0xFFE65100) else StatusAvailable,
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
                        color = if (isUnderCooldown) Color(0xFFE65100) else StatusAvailable,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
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
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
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
                            border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Default.Star,
                                    contentDescription = null,
                                    tint = Color(0xFFE5A93C),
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
                        donations >= 10 -> Color(0xFF5E35B1)
                        donations >= 5 -> Color(0xFFD4AF37)
                        donations >= 2 -> Color(0xFF78909C)
                        donations >= 1 -> Color(0xFFCD7F32)
                        else -> BrandCrimson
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
                        border = androidx.compose.foundation.BorderStroke(1.dp, tierColor.copy(alpha = 0.35f))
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
                            accentColor = BrandCrimson,
                            modifier = Modifier.weight(1f)
                        )
                        BadgeItem(
                            icon = Icons.Default.HealthAndSafety,
                            title = "Rare Hero",
                            isUnlocked = isRareGroup,
                            accentColor = Color(0xFF26A69A),
                            modifier = Modifier.weight(1f)
                        )
                        BadgeItem(
                            icon = Icons.Default.Favorite,
                            title = "3x Saver",
                            isUnlocked = donations >= 3,
                            accentColor = Color(0xFF78909C),
                            modifier = Modifier.weight(1f)
                        )
                        BadgeItem(
                            icon = Icons.Default.WorkspacePremium,
                            title = "5x Hero",
                            isUnlocked = donations >= 5,
                            accentColor = Color(0xFFD4AF37),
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

            // Quick Actions Menu Card
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column {
                    ProfileMenuRow(
                        icon = Icons.Default.Person,
                        title = "Personal Information",
                        subtitle = "Edit name, blood group, canonical city & phone",
                        onClick = onNavigateToUpdateProfile
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
                    if (user?.isAdmin == true) {
                        ProfileMenuRow(
                            icon = Icons.Default.AdminPanelSettings,
                            title = "Admin Console",
                            subtitle = "KPI metrics, user permissions & audit logs",
                            onClick = onNavigateToAdmin
                        )
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
                    }
                    if (user?.isCoordinator == true || user?.isAdmin == true) {
                        ProfileMenuRow(
                            icon = Icons.Default.VerifiedUser,
                            title = "Hospital Desk 2FA Verification",
                            subtitle = "Scan donor passes & certify units at counter",
                            onClick = onNavigateToCoordinator
                        )
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
                    }
                    ProfileMenuRow(
                        icon = Icons.Default.History,
                        title = "Donation History & Certificates",
                        subtitle = "View tamper-proof certificates & QR receipts",
                        onClick = onNavigateToHistory
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
                    ProfileMenuRow(
                        icon = Icons.Default.LocalHospital,
                        title = "Nearby Blood Banks & Centers",
                        subtitle = "Explore verified blood banks & inventory across Odisha",
                        onClick = { showBloodBanksDialog = true }
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
                    ProfileMenuRow(
                        icon = Icons.Default.Settings,
                        title = "Settings & Privacy",
                        subtitle = "Password, biometrics, live GPS & dynamic theme",
                        onClick = onNavigateToSettings
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
                    ProfileMenuRow(
                        icon = Icons.Default.Feedback,
                        title = "Feedback & Suggestions",
                        subtitle = "Help us improve voluntary blood reach",
                        onClick = onNavigateToFeedback
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
                    ProfileMenuRow(
                        icon = Icons.Default.Info,
                        title = "About LifeShare",
                        subtitle = "Version 3.0 (Compose Edition)",
                        onClick = onNavigateToAbout
                    )
                }
            }

            // Logout Action
            Button(
                onClick = {
                    dataManager.clearSession()
                    onLogout()
                },
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer)
            ) {
                Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Sign Out", fontWeight = FontWeight.Bold)
            }

            Spacer(modifier = Modifier.height(20.dp))
        }

        // Fullscreen / Zoomed QR Code Dialog
        if (showQrZoomDialog && qrBitmap != null) {
            Dialog(onDismissRequest = { showQrZoomDialog = false }) {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth().padding(16.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Digital Donor Pass",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Present this QR code at hospital counter for instant verification",
                            style = MaterialTheme.typography.bodySmall,
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = Color.White,
                            shadowElevation = 3.dp,
                            modifier = Modifier.padding(6.dp)
                        ) {
                            Image(
                                bitmap = qrBitmap!!.asImageBitmap(),
                                contentDescription = "Zoomed Donor QR",
                                modifier = Modifier.size(220.dp).padding(10.dp)
                            )
                        }

                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(user?.name ?: "Donor", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                            Text("Blood Group: ${user?.bloodGroup ?: "O+"} • ${user?.location ?: "Odisha"}", style = MaterialTheme.typography.bodyMedium, color = BrandCrimson, fontWeight = FontWeight.SemiBold)
                            Text("ID: ${user?.id ?: ""}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }

                        Button(
                            onClick = { showQrZoomDialog = false },
                            modifier = Modifier.fillMaxWidth().height(44.dp),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = BrandCrimson)
                        ) {
                            Text("Close", color = Color.White, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // Community Hall of Fame Dialog / Modal (Clean & Cohesive)
        if (showHallOfFameSheet) {
            Dialog(onDismissRequest = { showHallOfFameSheet = false }) {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth().padding(8.dp)
                ) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.EmojiEvents, contentDescription = null, tint = Color(0xFFD4AF37))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Community Hall of Fame", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                        }
                        Spacer(modifier = Modifier.height(14.dp))

                        if (leaderboard.isEmpty()) {
                            Text("Loading leaderboard records...", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            Column(
                                modifier = Modifier.fillMaxWidth().heightIn(max = 380.dp).verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                leaderboard.forEach { d ->
                                    Card(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f), RoundedCornerShape(12.dp)),
                                        shape = RoundedCornerShape(12.dp),
                                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Surface(
                                                shape = CircleShape,
                                                color = if (d.rank <= 3) Color(0xFFD4AF37) else MaterialTheme.colorScheme.primaryContainer,
                                                modifier = Modifier.size(32.dp)
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Text(
                                                        text = "#${d.rank}",
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 12.sp,
                                                        color = if (d.rank <= 3) Color.Black else MaterialTheme.colorScheme.onPrimaryContainer
                                                    )
                                                }
                                            }
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(d.displayName, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                Text("${d.city} • ${d.bloodGroup}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            }
                                            Column(horizontalAlignment = Alignment.End) {
                                                Text("${d.donationsCount} Donations", fontWeight = FontWeight.Bold, color = BrandCrimson, fontSize = 11.sp)
                                                Text("${d.karmaPoints} pts", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        TextButton(
                            onClick = { showHallOfFameSheet = false },
                            modifier = Modifier.align(Alignment.End)
                        ) {
                            Text("Close", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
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

    Dialog(onDismissRequest = onDismiss) {
        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth().padding(4.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.LocalHospital, contentDescription = null, tint = BrandCrimson)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Odisha Blood Banks", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Close")
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                OutlinedTextField(
                    value = cityQuery,
                    onValueChange = {
                        cityQuery = it
                        fetchBloodBanks()
                    },
                    placeholder = { Text("Filter by City / District") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )

                Spacer(modifier = Modifier.height(10.dp))

                if (isLoading) {
                    Box(modifier = Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = BrandCrimson)
                    }
                } else if (bloodBanks.isEmpty()) {
                    Box(modifier = Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) {
                        Text("No Blood Banks Found for \"$cityQuery\"", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        itemsIndexed(bloodBanks, key = { index, b -> if (b.id.isNotBlank()) "${b.id}_$index" else "bb_$index" }) { _, bank ->
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f), RoundedCornerShape(14.dp)),
                                shape = RoundedCornerShape(14.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(bank.name, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text("${bank.city}, Odisha • ${bank.type}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(bank.address, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }

                                        Row {
                                            if (bank.contactNumber.isNotBlank()) {
                                                IconButton(
                                                    onClick = {
                                                        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${bank.contactNumber}"))
                                                        context.startActivity(intent)
                                                    },
                                                    modifier = Modifier.size(36.dp)
                                                ) {
                                                    Icon(Icons.Default.Call, contentDescription = "Call", tint = StatusAvailable, modifier = Modifier.size(20.dp))
                                                }
                                            }
                                            IconButton(
                                                onClick = {
                                                    val mapUri = Uri.parse("https://www.google.com/maps/search/?api=1&query=${Uri.encode("${bank.name}, ${bank.city}")}")
                                                    context.startActivity(Intent(Intent.ACTION_VIEW, mapUri))
                                                },
                                                modifier = Modifier.size(36.dp)
                                            ) {
                                                Icon(Icons.Default.Directions, contentDescription = "Navigate", tint = BrandCrimson, modifier = Modifier.size(20.dp))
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
                                            color = BrandCrimsonContainer.copy(alpha = 0.6f)
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(Icons.Default.WaterDrop, contentDescription = null, tint = BrandCrimson, modifier = Modifier.size(14.dp))
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text(
                                                    text = "${bank.availableUnits} Units Available",
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = BrandOnCrimsonContainer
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

                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth().height(42.dp),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = BrandCrimson)
                ) {
                    Text("Close", fontWeight = FontWeight.Bold, color = Color.White)
                }
            }
        }
    }
}

