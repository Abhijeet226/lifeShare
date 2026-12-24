package com.example.abhijeet.bloodbank.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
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
    var donors by remember { mutableStateOf<List<UserProfile>>(emptyList()) }
    var isDonorsLoading by remember { mutableStateOf(false) }

    fun performDonorSearch() {
        isDonorsLoading = true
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
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Find Voluntary Donors",
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleMedium
                    )
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            // Search Text Field
            OutlinedTextField(
                value = cityQuery,
                onValueChange = {
                    cityQuery = it
                    performDonorSearch()
                },
                placeholder = { Text("Search by City or District in Odisha", fontSize = 12.sp) },
                label = { Text("Search District in Odisha", fontSize = 12.sp) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(20.dp)) },
                trailingIcon = {
                    if (cityQuery.isNotEmpty()) {
                        IconButton(onClick = {
                            cityQuery = ""
                            performDonorSearch()
                        }) {
                            Icon(Icons.Default.Clear, contentDescription = "Clear")
                        }
                    }
                },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(top = 2.dp, bottom = 4.dp),
                shape = RoundedCornerShape(14.dp)
            )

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
                            selectedContainerColor = BrandCrimsonContainer,
                            selectedLabelColor = BrandCrimson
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
                            selectedContainerColor = BrandCrimsonContainer,
                            selectedLabelColor = BrandCrimson
                        )
                    )
                }
            }

            // Radius Filter Chips
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val radiusOptions = listOf(
                    5 to "Within 5 km",
                    10 to "Within 10 km",
                    25 to "Within 25 km",
                    50 to "Within 50 km",
                    null to "All Odisha"
                )
                items(radiusOptions) { (rad, label) ->
                    FilterChip(
                        selected = selectedRadiusKm == rad,
                        onClick = { selectedRadiusKm = rad },
                        label = { Text(label, fontSize = 12.sp) },
                        leadingIcon = {
                            if (rad != null) Icon(Icons.Default.NearMe, contentDescription = null, modifier = Modifier.size(14.dp))
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            // Donors List
            if (isDonorsLoading) {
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
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 80.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    itemsIndexed(donors, key = { index, d -> if (d.id.isNotBlank()) "${d.id}_$index" else "dn_$index" }) { _, donor ->
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // Blood Group Squircle Badge
                                Surface(
                                    modifier = Modifier.size(50.dp),
                                    shape = RoundedCornerShape(14.dp),
                                    color = BrandCrimson,
                                    shadowElevation = 2.dp
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(donor.bloodGroup, color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
                                    }
                                }

                                Spacer(modifier = Modifier.width(12.dp))

                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = donor.name,
                                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (donor.isVerified) {
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Icon(Icons.Default.Verified, contentDescription = "Verified", tint = StatusAvailable, modifier = Modifier.size(16.dp))
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Default.LocationOn, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(14.dp))
                                        Spacer(modifier = Modifier.width(2.dp))
                                        Text(
                                            text = "${donor.location}, Odisha",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (donor.distanceKm > 0) {
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = "${String.format("%.1f", donor.distanceKm)} km away",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.width(8.dp))

                                // Clean Call Action Button
                                if (donor.mobileNumber.isNotBlank()) {
                                    FilledTonalButton(
                                        onClick = {
                                            val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${donor.mobileNumber}"))
                                            context.startActivity(intent)
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        colors = ButtonDefaults.filledTonalButtonColors(
                                            containerColor = StatusAvailableContainer,
                                            contentColor = StatusAvailable
                                        ),
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                                    ) {
                                        Icon(Icons.Default.Call, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Call", fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, softWrap = false)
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
