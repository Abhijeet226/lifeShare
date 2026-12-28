package com.example.abhijeet.bloodbank.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.abhijeet.bloodbank.data.model.*
import com.example.abhijeet.bloodbank.data.repository.ApiRepository
import com.example.abhijeet.bloodbank.data.repository.DataManager
import com.example.abhijeet.bloodbank.data.repository.LocationHelper
import androidx.compose.foundation.BorderStroke
import com.example.abhijeet.bloodbank.ui.components.tonalTextFieldColors
import com.example.abhijeet.bloodbank.ui.theme.statusAvailableColor
import com.example.abhijeet.bloodbank.ui.theme.heroBlushBorderColor
import com.example.abhijeet.bloodbank.ui.theme.heroBlushContainerColor
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateEmergencyScreen(
    onNavigateBack: () -> Unit,
    onEmergencyCreated: (String) -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val apiRepo = remember { ApiRepository.getInstance() }
    val dataManager = remember { DataManager.getInstance(context) }
    val currentUser = remember { dataManager.getCurrentUser() }

    var patientName by remember { mutableStateOf("") }
    var selectedHospital by remember { mutableStateOf<HospitalModel?>(null) }
    var customHospitalName by remember { mutableStateOf("") }
    var hospitalAddress by remember { mutableStateOf("") }
    var bloodGroup by remember { mutableStateOf(currentUser?.bloodGroup ?: "O+") }
    var unitsRequired by remember { mutableIntStateOf(1) }
    var urgency by remember { mutableStateOf("URGENT") }
    var contactDigits by remember {
        mutableStateOf(
            currentUser?.mobileNumber.orEmpty().replace("+91", "").replace(" ", "").trim()
        )
    }

    var selectedCity by remember { mutableStateOf(currentUser?.location ?: "Bhubaneswar") }
    var selectedCityId by remember { mutableStateOf(currentUser?.cityId) }
    var isCityLocked by remember { mutableStateOf(false) }

    var deviceLat by remember { mutableDoubleStateOf(20.2289) }
    var deviceLng by remember { mutableDoubleStateOf(85.7770) }
    var hasGpsLocation by remember { mutableStateOf(false) }

    var verifiedHospitals by remember { mutableStateOf<List<HospitalModel>>(emptyList()) }
    var canonicalCities by remember { mutableStateOf<List<CityModel>>(emptyList()) }

    var showHospitalDialog by remember { mutableStateOf(false) }
    var showCityDialog by remember { mutableStateOf(false) }
    var hospitalSearchQuery by remember { mutableStateOf("") }
    var isSubmitting by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var showDiscardDialog by remember { mutableStateOf(false) }
    val hasUnsavedDraft = patientName.isNotBlank() || customHospitalName.isNotBlank() || contactDigits.isNotBlank() || selectedHospital != null

    BackHandler(enabled = hasUnsavedDraft && !isSubmitting) {
        showDiscardDialog = true
    }

    if (showDiscardDialog) {
        AlertDialog(
            onDismissRequest = { showDiscardDialog = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = RoundedCornerShape(24.dp),
            title = { Text("Discard SOS draft?", fontWeight = FontWeight.Bold) },
            text = { Text("You have unsaved patient details. Leaving now will discard this broadcast.", color = MaterialTheme.colorScheme.onSurfaceVariant) },
            confirmButton = {
                TextButton(onClick = {
                    showDiscardDialog = false
                    onNavigateBack()
                }) {
                    Text("Discard", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardDialog = false }) {
                    Text("Keep editing")
                }
            }
        )
    }

    LaunchedEffect(Unit) {
        // 1. Fetch Odisha Canonical Cities
        when (val cityRes = apiRepo.getCities()) {
            is NetworkResult.Success -> {
                canonicalCities = cityRes.data
                if (selectedCityId == null) {
                    selectedCityId = cityRes.data.find { it.name.equals(selectedCity, ignoreCase = true) }?.id
                }
            }
            else -> {}
        }

        // 2. Fetch Verified Hospitals Directory
        when (val hospRes = apiRepo.getHospitals()) {
            is NetworkResult.Success -> verifiedHospitals = hospRes.data
            else -> {}
        }

        // 3. Auto-Fetch GPS Coordinates only if Live GPS Sharing is enabled in Settings
        if (dataManager.isLocationSharingEnabled) {
            val loc = LocationHelper.getCurrentLocation(context)
            loc?.let {
                deviceLat = it.first
                deviceLng = it.second
                hasGpsLocation = true
            }
        }
    }

    fun submitSos() {
        val finalHospitalName = selectedHospital?.name ?: customHospitalName.trim()
        if (patientName.isBlank()) {
            errorMessage = "Please enter patient name"
            return
        }
        if (finalHospitalName.isBlank()) {
            errorMessage = "Please select or enter a hospital name"
            return
        }
        if (contactDigits.length != 10) {
            errorMessage = "Please enter a valid 10-digit contact number"
            return
        }

        isSubmitting = true
        errorMessage = null

        coroutineScope.launch {
            val finalHospitalId = selectedHospital?.id
            val finalHospitalAddress = selectedHospital?.address ?: hospitalAddress.trim()
            val finalCity = selectedCity.trim()
            val finalCityId = selectedCityId
            val finalPhone = "+91$contactDigits"

            val hospLat = selectedHospital?.latitude ?: deviceLat
            val hospLng = selectedHospital?.longitude ?: deviceLng

            when (val res = apiRepo.createEmergency(
                patientName = patientName.trim(),
                hospital = finalHospitalName,
                hospitalId = finalHospitalId,
                city = finalCity,
                cityId = finalCityId,
                bloodGroup = bloodGroup.trim(),
                unitsRequired = unitsRequired,
                urgency = urgency,
                contactNumber = finalPhone,
                hospitalAddress = finalHospitalAddress,
                lat = hospLat,
                lng = hospLng
            )) {
                is NetworkResult.Success -> {
                    isSubmitting = false
                    Toast.makeText(context, "Emergency SOS Broadcast Created!", Toast.LENGTH_LONG).show()
                    com.example.abhijeet.bloodbank.NotificationHelper.showEmergencySosNotification(
                        context = context,
                        patientName = patientName.trim(),
                        hospital = finalHospitalName,
                        city = finalCity,
                        bloodGroup = bloodGroup.trim(),
                        unitsNeeded = unitsRequired,
                        contactPhone = finalPhone,
                        isDirectBloodMatch = true,
                        requestId = res.data.id
                    )
                    onEmergencyCreated(res.data.id)
                }
                is NetworkResult.Error -> {
                    isSubmitting = false
                    errorMessage = res.message
                }
                is NetworkResult.Loading -> {}
            }
        }
    }

    Scaffold(
        bottomBar = {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shadowElevation = 0.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth().navigationBarsPadding()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                    errorMessage?.let { msg ->
                        Surface(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.errorContainer
                        ) {
                            Text(
                                text = msg,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                    Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                        Button(
                            onClick = { submitSos() },
                            enabled = !isSubmitting,
                            modifier = Modifier.fillMaxWidth().height(52.dp),
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp)
                        ) {
                            if (isSubmitting) {
                                CircularProgressIndicator(color = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                                Spacer(modifier = Modifier.width(10.dp))
                                Text("Broadcasting Alert...", fontWeight = FontWeight.Bold)
                            } else {
                                Icon(Icons.Default.AddAlert, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                val unitLabel = if (unitsRequired == 1) "Unit" else "Units"
                                Text("Broadcast $bloodGroup SOS ($unitsRequired $unitLabel)", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            }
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
                    Text(
                        text = "Broadcast Emergency SOS",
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
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Hero Alert Notice
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = heroBlushContainerColor(),
                border = BorderStroke(0.5.dp, heroBlushBorderColor())
            ) {
                Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Emergency, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(26.dp))
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text("Immediate Donor Broadcast", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        Text("Notifies voluntary donors matching this blood group within your district.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            // Section 1: Patient Information
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("1. Patient Information", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)

                    TextField(
                        value = patientName,
                        onValueChange = { patientName = it },
                        label = { Text("Patient Full Name") },
                        leadingIcon = { Icon(Icons.Outlined.Person, contentDescription = null) },
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Words,
                            imeAction = ImeAction.Next
                        ),
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        singleLine = true,
                        colors = tonalTextFieldColors(MaterialTheme.colorScheme.surface)
                    )
                }
            }

            // Section 2: Hospital & Location Details
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("2. Hospital & District", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)

                    OutlinedButton(
                        onClick = { showHospitalDialog = true },
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(0.5.dp, heroBlushBorderColor()),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.primary)
                    ) {
                        Icon(Icons.Outlined.LocalHospital, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(selectedHospital?.let { "Selected: ${it.name}" } ?: "Select Verified Odisha Hospital")
                    }

                    val currentHospital = selectedHospital
                    if (currentHospital != null) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = statusAvailableColor().copy(alpha = 0.14f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.CheckCircle, contentDescription = null, tint = statusAvailableColor())
                                Spacer(modifier = Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(currentHospital.name, fontWeight = FontWeight.Bold, color = statusAvailableColor())
                                    Text(hospitalAddress, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                TextButton(onClick = {
                                    selectedHospital = null
                                    isCityLocked = false
                                }) {
                                    Text("Change", color = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    } else {
                        TextField(
                            value = customHospitalName,
                            onValueChange = { customHospitalName = it },
                            label = { Text("Hospital Name (Odisha)") },
                            leadingIcon = { Icon(Icons.Outlined.LocalHospital, contentDescription = null) },
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Words,
                                imeAction = ImeAction.Next
                            ),
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            singleLine = true,
                            colors = tonalTextFieldColors(MaterialTheme.colorScheme.surface)
                        )

                        TextField(
                            value = hospitalAddress,
                            onValueChange = { hospitalAddress = it },
                            label = { Text("Hospital Address / Ward / Room No.") },
                            leadingIcon = { Icon(Icons.Outlined.Place, contentDescription = null) },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            singleLine = true,
                            colors = tonalTextFieldColors(MaterialTheme.colorScheme.surface)
                        )
                    }

                    // District / City Picker
                    Box(modifier = Modifier.fillMaxWidth().clickable(enabled = !isCityLocked) { showCityDialog = true }) {
                        TextField(
                            value = selectedCity,
                            onValueChange = {},
                            readOnly = true,
                            enabled = false,
                            label = { Text("District / City (Odisha)") },
                            leadingIcon = { Icon(Icons.Outlined.LocationCity, contentDescription = null) },
                            trailingIcon = {
                                if (!isCityLocked) {
                                    Icon(Icons.Default.ArrowDropDown, contentDescription = "Select City")
                                } else {
                                    Icon(Icons.Outlined.Lock, contentDescription = "Locked to Hospital City")
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            colors = tonalTextFieldColors(MaterialTheme.colorScheme.surface)
                        )
                    }

                    // Live GPS Status Indicator
                    val usingHospitalGps = selectedHospital != null
                    val gpsLocked = usingHospitalGps || hasGpsLocation
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            if (gpsLocked) Icons.Default.GpsFixed else Icons.Default.GpsNotFixed,
                            contentDescription = null,
                            tint = if (gpsLocked) statusAvailableColor() else MaterialTheme.colorScheme.outline,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = when {
                                usingHospitalGps -> "Using Selected Hospital Location"
                                hasGpsLocation -> "GPS Coordinates Locked: ${String.format("%.4f, %.4f", deviceLat, deviceLng)}"
                                !dataManager.isLocationSharingEnabled -> "GPS Sharing Off — Using City Default"
                                else -> "Using City Default Coordinates"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Section 3: Blood Group & Units Required
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text("3. Blood Requirements", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)

                    Text("Blood Group Needed", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(listOf("A+", "A-", "B+", "B-"), listOf("AB+", "AB-", "O+", "O-")).forEach { rowGroups ->
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                rowGroups.forEach { bg ->
                                    val selected = bloodGroup == bg
                                    Surface(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(42.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable { bloodGroup = bg },
                                        shape = RoundedCornerShape(12.dp),
                                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                                        border = if (selected) null else BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                text = bg,
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.Bold,
                                                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Units Required Stepper
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("Units Required", fontWeight = FontWeight.SemiBold)
                            Text("Whole blood units", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            FilledTonalIconButton(
                                onClick = { if (unitsRequired > 1) unitsRequired-- },
                                enabled = unitsRequired > 1
                            ) {
                                Icon(Icons.Default.Remove, contentDescription = "Decrease")
                            }
                            Text(
                                text = "$unitsRequired",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(horizontal = 16.dp)
                            )
                            FilledTonalIconButton(
                                onClick = { if (unitsRequired < 10) unitsRequired++ },
                                enabled = unitsRequired < 10
                            ) {
                                Icon(Icons.Default.Add, contentDescription = "Increase")
                            }
                        }
                    }

                    // Urgency Level (Strictly CRITICAL, HIGH, URGENT)
                    Text("Urgency Level", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("CRITICAL", "HIGH", "URGENT").forEach { u ->
                            val selected = urgency == u
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(40.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { urgency = u },
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) heroBlushContainerColor() else MaterialTheme.colorScheme.surface,
                                border = BorderStroke(
                                    0.5.dp,
                                    if (selected) heroBlushBorderColor() else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                                )
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = u.lowercase().replaceFirstChar { it.uppercase() },
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Section 4: Emergency Contact Number
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("4. Emergency Contact", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)

                    TextField(
                        value = contactDigits,
                        onValueChange = {
                            val clean = it.filter { ch -> ch.isDigit() }
                            if (clean.length <= 10) contactDigits = clean
                        },
                        label = { Text("Contact Phone (for donor coordination)") },
                        prefix = { Text("+91 ", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary) },
                        leadingIcon = { Icon(Icons.Outlined.Phone, contentDescription = null) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        singleLine = true,
                        colors = tonalTextFieldColors(MaterialTheme.colorScheme.surface)
                    )
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }

        // Verified Hospital Picker Sheet (Shared ModalBottomSheet)
        if (showHospitalDialog) {
            com.example.abhijeet.bloodbank.ui.components.HospitalPickerBottomSheet(
                hospitals = verifiedHospitals,
                selectedHospitalId = selectedHospital?.id,
                onSelect = { h ->
                    selectedHospital = h
                    hospitalAddress = h.address
                    if (h.city.isNotBlank()) {
                        selectedCity = h.city
                        isCityLocked = true
                        selectedCityId = h.cityId
                            ?: canonicalCities.find { it.name.equals(h.city, ignoreCase = true) }?.id
                    }
                },
                onDismiss = { showHospitalDialog = false }
            )
        }

        // Canonical City Picker Sheet (Shared ModalBottomSheet)
        if (showCityDialog) {
            com.example.abhijeet.bloodbank.ui.components.CityPickerBottomSheet(
                cities = canonicalCities,
                selectedCityName = selectedCity,
                onSelect = { c ->
                    selectedCity = c.name
                    selectedCityId = c.id
                },
                onDismiss = { showCityDialog = false }
            )
        }
    }
}
