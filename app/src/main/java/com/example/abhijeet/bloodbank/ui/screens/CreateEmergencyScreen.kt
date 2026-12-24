package com.example.abhijeet.bloodbank.ui.screens

import android.widget.Toast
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.abhijeet.bloodbank.data.model.*
import com.example.abhijeet.bloodbank.data.repository.ApiRepository
import com.example.abhijeet.bloodbank.data.repository.DataManager
import com.example.abhijeet.bloodbank.data.repository.LocationHelper
import com.example.abhijeet.bloodbank.ui.theme.BrandCrimson
import com.example.abhijeet.bloodbank.ui.theme.StatusAvailable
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

        // 3. Auto-Fetch GPS Coordinates
        val loc = LocationHelper.getCurrentLocation(context)
        loc?.let {
            deviceLat = it.first
            deviceLng = it.second
            hasGpsLocation = true
        }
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
                color = BrandCrimson.copy(alpha = 0.12f)
            ) {
                Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Emergency, contentDescription = null, tint = BrandCrimson, modifier = Modifier.size(28.dp))
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text("Immediate Donor Broadcast", fontWeight = FontWeight.Bold, color = BrandCrimson)
                        Text("Notifies voluntary donors matching this blood group within your district.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
                    }
                }
            }

            errorMessage?.let {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.errorContainer
                ) {
                    Text(
                        text = it,
                        modifier = Modifier.padding(12.dp),
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodySmall
                    )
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

                    OutlinedTextField(
                        value = patientName,
                        onValueChange = { patientName = it },
                        label = { Text("Patient Full Name") },
                        leadingIcon = { Icon(Icons.Default.Person, contentDescription = null) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        singleLine = true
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
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = BrandCrimson)
                    ) {
                        Icon(Icons.Default.LocalHospital, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(if (selectedHospital != null) "Selected: ${selectedHospital!!.name}" else "Select Verified Odisha Hospital")
                    }

                    if (selectedHospital != null) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = StatusAvailable.copy(alpha = 0.15f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.CheckCircle, contentDescription = null, tint = StatusAvailable)
                                Spacer(modifier = Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(selectedHospital!!.name, fontWeight = FontWeight.Bold, color = StatusAvailable)
                                    Text(hospitalAddress, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                TextButton(onClick = {
                                    selectedHospital = null
                                    isCityLocked = false
                                }) {
                                    Text("Change", color = BrandCrimson)
                                }
                            }
                        }
                    } else {
                        OutlinedTextField(
                            value = customHospitalName,
                            onValueChange = { customHospitalName = it },
                            label = { Text("Hospital Name (Odisha)") },
                            leadingIcon = { Icon(Icons.Default.LocalHospital, contentDescription = null) },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            singleLine = true
                        )

                        OutlinedTextField(
                            value = hospitalAddress,
                            onValueChange = { hospitalAddress = it },
                            label = { Text("Hospital Address / Ward / Room No.") },
                            leadingIcon = { Icon(Icons.Default.Place, contentDescription = null) },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            singleLine = true
                        )
                    }

                    // District / City Picker
                    Box(modifier = Modifier.fillMaxWidth().clickable(enabled = !isCityLocked) { showCityDialog = true }) {
                        OutlinedTextField(
                            value = selectedCity,
                            onValueChange = {},
                            readOnly = true,
                            enabled = false,
                            label = { Text("District / City (Odisha)") },
                            leadingIcon = { Icon(Icons.Default.LocationCity, contentDescription = null) },
                            trailingIcon = {
                                if (!isCityLocked) {
                                    Icon(Icons.Default.ArrowDropDown, contentDescription = "Select City")
                                } else {
                                    Icon(Icons.Default.Lock, contentDescription = "Locked to Hospital City")
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                disabledTextColor = MaterialTheme.colorScheme.onSurface,
                                disabledBorderColor = MaterialTheme.colorScheme.outline,
                                disabledLeadingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                disabledTrailingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                disabledLabelColor = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        )
                    }

                    // Live GPS Status Indicator
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            if (hasGpsLocation) Icons.Default.GpsFixed else Icons.Default.GpsNotFixed,
                            contentDescription = null,
                            tint = if (hasGpsLocation) StatusAvailable else MaterialTheme.colorScheme.outline,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (hasGpsLocation) "GPS Coordinates Locked: ${String.format("%.4f, %.4f", deviceLat, deviceLng)}" else "Using City Default Coordinates",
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

                    Text("Blood Group Needed", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("A+", "A-", "B+", "B-").forEach { bg ->
                                FilterChip(
                                    selected = bloodGroup == bg,
                                    onClick = { bloodGroup = bg },
                                    label = { Text(bg, fontWeight = FontWeight.Bold) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("AB+", "AB-", "O+", "O-").forEach { bg ->
                                FilterChip(
                                    selected = bloodGroup == bg,
                                    onClick = { bloodGroup = bg },
                                    label = { Text(bg, fontWeight = FontWeight.Bold) },
                                    modifier = Modifier.weight(1f)
                                )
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
                    Text("Urgency Level", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("CRITICAL", "HIGH", "URGENT").forEach { u ->
                            FilterChip(
                                selected = urgency == u,
                                onClick = { urgency = u },
                                label = { Text(u, fontSize = 12.sp, fontWeight = if (urgency == u) FontWeight.Bold else FontWeight.Normal) },
                                modifier = Modifier.weight(1f)
                            )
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

                    OutlinedTextField(
                        value = contactDigits,
                        onValueChange = {
                            val clean = it.filter { ch -> ch.isDigit() }
                            if (clean.length <= 10) contactDigits = clean
                        },
                        label = { Text("Contact Phone (for donor coordination)") },
                        prefix = { Text("+91 ", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary) },
                        leadingIcon = { Icon(Icons.Default.Phone, contentDescription = null) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        singleLine = true
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Button(
                onClick = {
                    val finalHospitalName = selectedHospital?.name ?: customHospitalName.trim()
                    if (patientName.isBlank()) {
                        errorMessage = "Please enter patient name"
                        return@Button
                    }
                    if (finalHospitalName.isBlank()) {
                        errorMessage = "Please select or enter a hospital name"
                        return@Button
                    }
                    if (contactDigits.length != 10) {
                        errorMessage = "Please enter a valid 10-digit contact number"
                        return@Button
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
                },
                enabled = !isSubmitting,
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = BrandCrimson, contentColor = Color.White)
            ) {
                if (isSubmitting) {
                    CircularProgressIndicator(color = Color.White, modifier = Modifier.size(24.dp))
                    Spacer(modifier = Modifier.width(12.dp))
                    Text("Broadcasting Alert...", fontWeight = FontWeight.Bold)
                } else {
                    Icon(Icons.Default.AddAlert, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Broadcast Emergency SOS", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                }
            }

            Spacer(modifier = Modifier.height(32.dp))
        }

        // Verified Hospital Picker Dialog (Wide M3 layout)
        if (showHospitalDialog) {
            Dialog(
                onDismissRequest = { showHospitalDialog = false },
                properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
            ) {
                Card(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp),
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
                ) {
                    Column(modifier = Modifier.padding(20.dp)) {
                        Text("Select Verified Hospital", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(10.dp))

                        OutlinedTextField(
                            value = hospitalSearchQuery,
                            onValueChange = { hospitalSearchQuery = it },
                            placeholder = { Text("Search hospital or city...") },
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            singleLine = true
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        val filtered = verifiedHospitals.filter {
                            it.name.contains(hospitalSearchQuery, ignoreCase = true) ||
                            it.city.contains(hospitalSearchQuery, ignoreCase = true) ||
                            it.address.contains(hospitalSearchQuery, ignoreCase = true)
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 360.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (filtered.isEmpty()) {
                                Text(
                                    text = "No matching hospitals found.",
                                    modifier = Modifier.padding(16.dp),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            filtered.forEach { h ->
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable {
                                            selectedHospital = h
                                            hospitalAddress = h.address
                                            if (h.city.isNotBlank()) {
                                                selectedCity = h.city
                                                isCityLocked = true
                                                if (h.cityId != null) {
                                                    selectedCityId = h.cityId
                                                } else {
                                                    selectedCityId = canonicalCities.find { it.name.equals(h.city, ignoreCase = true) }?.id
                                                }
                                            }
                                            showHospitalDialog = false
                                        },
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Default.LocalHospital, contentDescription = null, tint = BrandCrimson)
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(h.name, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                                            Text("${h.address} • ${h.city}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))
                        TextButton(
                            onClick = { showHospitalDialog = false },
                            modifier = Modifier.align(Alignment.End)
                        ) {
                            Text("Close")
                        }
                    }
                }
            }
        }

        // Canonical City Picker Dialog (Wide M3 layout)
        if (showCityDialog) {
            Dialog(
                onDismissRequest = { showCityDialog = false },
                properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
            ) {
                Card(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp),
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
                ) {
                    Column(modifier = Modifier.padding(20.dp)) {
                        Text("Select District / City", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                        Text("Choose patient's district in Odisha", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(modifier = Modifier.height(12.dp))

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 360.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            canonicalCities.forEach { c ->
                                val isSelected = selectedCity.equals(c.name, ignoreCase = true)
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable {
                                            selectedCity = c.name
                                            selectedCityId = c.id
                                            showCityDialog = false
                                        },
                                    shape = RoundedCornerShape(14.dp),
                                    color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Default.LocationOn, contentDescription = null, tint = if (isSelected) MaterialTheme.colorScheme.primary else BrandCrimson, modifier = Modifier.size(20.dp))
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Text(
                                            text = c.name,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                            color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (isSelected) {
                                            Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))
                        TextButton(
                            onClick = { showCityDialog = false },
                            modifier = Modifier.align(Alignment.End)
                        ) {
                            Text("Cancel")
                        }
                    }
                }
            }
        }
    }
}
