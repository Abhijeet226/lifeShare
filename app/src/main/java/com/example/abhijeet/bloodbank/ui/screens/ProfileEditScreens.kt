package com.example.abhijeet.bloodbank.ui.screens

import android.app.DatePickerDialog
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.abhijeet.bloodbank.data.model.BloodGroup
import com.example.abhijeet.bloodbank.data.model.CityModel
import com.example.abhijeet.bloodbank.data.model.NetworkResult
import com.example.abhijeet.bloodbank.data.model.UserProfile
import com.example.abhijeet.bloodbank.data.repository.ApiRepository
import com.example.abhijeet.bloodbank.data.repository.DataManager
import com.example.abhijeet.bloodbank.ui.components.tonalTextFieldColors
import com.example.abhijeet.bloodbank.ui.theme.statusAvailableColor
import com.example.abhijeet.bloodbank.ui.theme.heroBlushBorderColor
import com.example.abhijeet.bloodbank.ui.theme.heroBlushContainerColor
import kotlinx.coroutines.launch
import java.util.Calendar

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UpdateProfileScreen(
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val apiRepo = remember { ApiRepository.getInstance() }
    val dataManager = remember { DataManager.getInstance(context) }
    val currentUser = remember { dataManager.getCurrentUser() }

    var firstName by remember { mutableStateOf(currentUser?.firstName.orEmpty().ifBlank { currentUser?.name?.split(" ")?.firstOrNull().orEmpty() }) }
    var lastName by remember { mutableStateOf(currentUser?.lastName.orEmpty().ifBlank { currentUser?.name?.split(" ")?.drop(1)?.joinToString(" ").orEmpty() }) }
    var dob by remember { mutableStateOf(currentUser?.dob ?: "2000-01-01") }
    var gender by remember { mutableStateOf(currentUser?.gender ?: "Male") }
    var bloodGroup by remember { mutableStateOf(currentUser?.bloodGroup ?: "O+") }
    var city by remember { mutableStateOf(currentUser?.location ?: "Bhubaneswar") }
    var selectedCityId by remember { mutableStateOf(currentUser?.cityId) }
    var mobileDigits by remember {
        mutableStateOf(
            currentUser?.mobileNumber.orEmpty().replace("+91", "").replace(" ", "").trim()
        )
    }

    var canonicalCities by remember { mutableStateOf<List<CityModel>>(emptyList()) }
    var showCityDialog by remember { mutableStateOf(false) }

    var isSaving by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        when (val res = apiRepo.getCities()) {
            is NetworkResult.Success -> {
                canonicalCities = res.data
                if (selectedCityId == null) {
                    selectedCityId = res.data.find { it.name.equals(city, ignoreCase = true) }?.id
                }
            }
            else -> {}
        }
    }

    fun showDatePicker() {
        val cal = Calendar.getInstance()
        try {
            val parts = dob.split("-")
            if (parts.size == 3) {
                cal.set(Calendar.YEAR, parts[0].toInt())
                cal.set(Calendar.MONTH, parts[1].toInt() - 1)
                cal.set(Calendar.DAY_OF_MONTH, parts[2].toInt())
            }
        } catch (ignored: Exception) {}

        DatePickerDialog(
            context,
            { _, year, month, day ->
                val monthStr = (month + 1).toString().padStart(2, '0')
                val dayStr = day.toString().padStart(2, '0')
                dob = "$year-$monthStr-$dayStr"
            },
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH),
            cal.get(Calendar.DAY_OF_MONTH)
        ).show()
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
                    Text("Edit Personal Profile", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground)
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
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

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TextField(
                    value = firstName,
                    onValueChange = { firstName = it },
                    label = { Text("First Name") },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(16.dp),
                    singleLine = true,
                    colors = tonalTextFieldColors()
                )
                TextField(
                    value = lastName,
                    onValueChange = { lastName = it },
                    label = { Text("Last Name") },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(16.dp),
                    singleLine = true,
                    colors = tonalTextFieldColors()
                )
            }

            Box(modifier = Modifier.fillMaxWidth().clickable { showDatePicker() }) {
                TextField(
                    value = dob,
                    onValueChange = {},
                    readOnly = true,
                    enabled = false,
                    label = { Text("Date of Birth") },
                    leadingIcon = { Icon(Icons.Outlined.DateRange, contentDescription = null) },
                    trailingIcon = { Icon(Icons.Outlined.EditCalendar, contentDescription = "Pick Date") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = tonalTextFieldColors()
                )
            }

            Text("Gender", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Male", "Female", "Other").forEach { g ->
                    val selected = gender == g
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { gender = g },
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) heroBlushContainerColor() else MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(
                            0.5.dp,
                            if (selected) heroBlushBorderColor() else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                        )
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = g,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            Text("Blood Group", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerLow,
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

            // Whole field click to open City Picker Dialog
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showCityDialog = true }
            ) {
                TextField(
                    value = city,
                    onValueChange = {},
                    readOnly = true,
                    enabled = false,
                    label = { Text("District / City (Odisha)") },
                    leadingIcon = { Icon(Icons.Outlined.LocationCity, contentDescription = null) },
                    trailingIcon = { Icon(Icons.Default.ArrowDropDown, contentDescription = "Select City") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = tonalTextFieldColors()
                )
            }

            // Mobile Number with editable +91 prefix
            TextField(
                value = mobileDigits,
                onValueChange = {
                    val clean = it.filter { ch -> ch.isDigit() }
                    if (clean.length <= 10) {
                        mobileDigits = clean
                    }
                },
                label = { Text("Mobile Number") },
                prefix = { Text("+91 ", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary) },
                leadingIcon = { Icon(Icons.Outlined.Phone, contentDescription = null) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                singleLine = true,
                colors = tonalTextFieldColors()
            )

            Spacer(modifier = Modifier.height(12.dp))

            Button(
                onClick = {
                    if (firstName.isBlank() || lastName.isBlank()) {
                        errorMessage = "First and last name are required"
                        return@Button
                    }
                    if (mobileDigits.length != 10) {
                        errorMessage = "Please enter a valid 10-digit mobile number"
                        return@Button
                    }
                    isSaving = true
                    errorMessage = null

                    coroutineScope.launch {
                        val fullName = "$firstName $lastName".trim()
                        val fullPhone = "+91$mobileDigits"
                        val updatedUser = (currentUser ?: UserProfile()).copy(
                            name = fullName,
                            firstName = firstName.trim(),
                            lastName = lastName.trim(),
                            dob = dob,
                            gender = gender,
                            bloodGroup = bloodGroup,
                            location = city.trim(),
                            cityId = selectedCityId,
                            mobileNumber = fullPhone
                        )

                        when (val res = apiRepo.updateProfile(updatedUser)) {
                            is NetworkResult.Success -> {
                                isSaving = false
                                dataManager.saveCurrentUser(res.data)
                                Toast.makeText(context, "Profile updated successfully!", Toast.LENGTH_SHORT).show()
                                onNavigateBack()
                            }
                            is NetworkResult.Error -> {
                                isSaving = false
                                errorMessage = res.message
                            }
                            is NetworkResult.Loading -> {}
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                enabled = !isSaving
            ) {
                if (isSaving) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 2.dp)
                } else {
                    Text("Save Changes", color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold)
                }
            }
        }

        // City Picker Sheet (Shared ModalBottomSheet)
        if (showCityDialog) {
            com.example.abhijeet.bloodbank.ui.components.CityPickerBottomSheet(
                cities = canonicalCities,
                selectedCityName = city,
                onSelect = { c ->
                    city = c.name
                    selectedCityId = c.id
                },
                onDismiss = { showCityDialog = false }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UpdatePasswordScreen(
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val apiRepo = remember { ApiRepository.getInstance() }

    var oldPassword by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }

    var isSubmitting by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var successMessage by remember { mutableStateOf<String?>(null) }

    val passwordsMatch = newPassword.isNotEmpty() && confirmPassword.isNotEmpty() && newPassword == confirmPassword
    val passwordLengthOk = newPassword.length >= 6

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
                    Text("Password & Credentials", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground)
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = heroBlushContainerColor(),
                border = BorderStroke(0.5.dp, heroBlushBorderColor()),
                modifier = Modifier.size(56.dp).align(Alignment.CenterHorizontally)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.LockReset, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
                }
            }

            Text(
                "Change Password & Credentials",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.fillMaxWidth()
            )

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

            successMessage?.let {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = statusAvailableColor().copy(alpha = 0.15f)
                ) {
                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.CheckCircle, contentDescription = null, tint = statusAvailableColor())
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(text = it, color = statusAvailableColor(), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
                    }
                }
            }

            TextField(
                value = oldPassword,
                onValueChange = { oldPassword = it },
                label = { Text("Current Password") },
                leadingIcon = { Icon(Icons.Outlined.Key, contentDescription = null) },
                visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                singleLine = true,
                colors = tonalTextFieldColors()
            )

            TextField(
                value = newPassword,
                onValueChange = { newPassword = it },
                label = { Text("New Password (Min 6 chars)") },
                leadingIcon = { Icon(Icons.Outlined.Lock, contentDescription = null) },
                trailingIcon = {
                    IconButton(onClick = { passwordVisible = !passwordVisible }) {
                        Icon(if (passwordVisible) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff, contentDescription = null)
                    }
                },
                visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                singleLine = true,
                colors = tonalTextFieldColors()
            )

            TextField(
                value = confirmPassword,
                onValueChange = { confirmPassword = it },
                label = { Text("Confirm New Password") },
                leadingIcon = { Icon(Icons.Outlined.LockReset, contentDescription = null) },
                visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                singleLine = true,
                colors = tonalTextFieldColors()
            )

            // Real-time Match and Strength Indicators
            if (newPassword.isNotEmpty() || confirmPassword.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            if (passwordLengthOk) Icons.Default.CheckCircle else Icons.Default.Cancel,
                            contentDescription = null,
                            tint = if (passwordLengthOk) statusAvailableColor() else MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (passwordLengthOk) "At least 6 characters" else "Must be at least 6 characters",
                            fontSize = 12.sp,
                            color = if (passwordLengthOk) statusAvailableColor() else MaterialTheme.colorScheme.error
                        )
                    }

                    if (confirmPassword.isNotEmpty()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                if (passwordsMatch) Icons.Default.CheckCircle else Icons.Default.Cancel,
                                contentDescription = null,
                                tint = if (passwordsMatch) statusAvailableColor() else MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (passwordsMatch) "Passwords match" else "Passwords do not match",
                                fontSize = 12.sp,
                                color = if (passwordsMatch) statusAvailableColor() else MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Button(
                onClick = {
                    if (oldPassword.isBlank()) {
                        errorMessage = "Please enter your current password"
                        return@Button
                    }
                    if (!passwordLengthOk) {
                        errorMessage = "New password must be at least 6 characters"
                        return@Button
                    }
                    if (!passwordsMatch) {
                        errorMessage = "New passwords do not match"
                        return@Button
                    }
                    isSubmitting = true
                    errorMessage = null
                    successMessage = null

                    coroutineScope.launch {
                        when (val res = apiRepo.changePassword(newPassword.trim())) {
                            is NetworkResult.Success -> {
                                isSubmitting = false
                                successMessage = "Password updated successfully!"
                                Toast.makeText(context, "Password updated successfully!", Toast.LENGTH_SHORT).show()
                                oldPassword = ""
                                newPassword = ""
                                confirmPassword = ""
                                onNavigateBack()
                            }
                            is NetworkResult.Error -> {
                                isSubmitting = false
                                errorMessage = res.message
                            }
                            is NetworkResult.Loading -> {}
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                enabled = !isSubmitting
            ) {
                if (isSubmitting) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 2.dp)
                } else {
                    Text("Update Password", color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
