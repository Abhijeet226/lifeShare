package com.example.abhijeet.bloodbank.data.repository

import com.example.abhijeet.bloodbank.data.model.*
import com.google.gson.*
import com.example.abhijeet.bloodbank.data.diagnostics.DiagnosticsTracker
import com.example.abhijeet.bloodbank.data.network.RetryWithBackoffInterceptor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.logging.HttpLoggingInterceptor
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Idiomatic Kotlin Coroutines Network Repository for LifeShare
 * Communicates with the Express + MongoDB backend.
 */
class ApiRepository private constructor() {

    companion object {
        const val DEFAULT_BASE_URL = "https://lifeshare-74c2.onrender.com/api"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        @Volatile
        private var instance: ApiRepository? = null

        fun getInstance(): ApiRepository {
            return instance ?: synchronized(this) {
                instance ?: ApiRepository().also { instance = it }
            }
        }

        // In-memory fallback caches for offline/zero-delay startup resilience
        var cachedEmergencies: List<EmergencyRequest>? = null
        var cachedBloodBanks: List<BloodBankModel>? = null
        var cachedCamps: List<CampModel>? = null
        var cachedCities: List<CityModel>? = null
        var cachedPlatformStats: PlatformStats? = null
        var cachedLeaderboard: List<LeaderboardDonor>? = null
        var cachedDonors: List<UserProfile>? = null
    }

    var baseUrl: String = DEFAULT_BASE_URL
    var tokenProvider: (() -> String?)? = null
    var dataManager: DataManager? = null

    fun initPersistentCache(dm: DataManager) {
        this.dataManager = dm
        CoroutineScope(Dispatchers.IO).launch {
            try {
                dm.getCachedEmergencies()?.let { json ->
                    val type = object : com.google.gson.reflect.TypeToken<List<EmergencyRequest>>() {}.type
                    cachedEmergencies = gson.fromJson(json, type)
                }
                dm.getCachedBloodBanks()?.let { json ->
                    val type = object : com.google.gson.reflect.TypeToken<List<BloodBankModel>>() {}.type
                    cachedBloodBanks = gson.fromJson(json, type)
                }
                dm.getCachedCamps()?.let { json ->
                    val type = object : com.google.gson.reflect.TypeToken<List<CampModel>>() {}.type
                    cachedCamps = gson.fromJson(json, type)
                }
                dm.getCachedCities()?.let { json ->
                    val type = object : com.google.gson.reflect.TypeToken<List<CityModel>>() {}.type
                    cachedCities = gson.fromJson(json, type)
                }
                dm.getCachedPlatformStats()?.let { json ->
                    cachedPlatformStats = gson.fromJson(json, PlatformStats::class.java)
                }
            } catch (ignored: Exception) {}
        }
    }

    private val gson: Gson = GsonBuilder().setStrictness(Strictness.LENIENT).create()

    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .addInterceptor(RetryWithBackoffInterceptor(maxRetries = 3, initialBackoffMs = 1000L))
        .addInterceptor(HttpLoggingInterceptor().apply {
            level = HttpLoggingInterceptor.Level.BASIC
        })
        .addInterceptor { chain ->
            val requestBuilder = chain.request().newBuilder()
            requestBuilder.addHeader("Accept", "application/json")
            requestBuilder.addHeader("User-Agent", "LifeShare-Android/3.0-Compose")

            val token = tokenProvider?.invoke()
            if (!token.isNullOrBlank()) {
                requestBuilder.addHeader("Authorization", "Bearer $token")
            }
            chain.proceed(requestBuilder.build())
        }
        .build()

    private suspend fun executeRequest(request: Request): NetworkResult<JsonObject> = withContext(Dispatchers.IO) {
        try {
            DiagnosticsTracker.logBreadcrumb("HTTP", "${request.method} ${request.url.encodedPath}")
            val response = okHttpClient.newCall(request).execute()
            val responseBody = response.body?.string().orEmpty()

            val json = try {
                val element = JsonParser.parseString(responseBody)
                if (element.isJsonObject) {
                    element.asJsonObject
                } else if (element.isJsonArray) {
                    val obj = JsonObject()
                    obj.add("data", element.asJsonArray)
                    obj.add("emergencies", element.asJsonArray)
                    obj.add("donors", element.asJsonArray)
                    obj.add("notifications", element.asJsonArray)
                    obj.add("cities", element.asJsonArray)
                    obj.add("hospitals", element.asJsonArray)
                    obj.add("bloodBanks", element.asJsonArray)
                    obj.add("camps", element.asJsonArray)
                    obj
                } else {
                    JsonObject()
                }
            } catch (e: Exception) {
                val obj = JsonObject()
                obj.addProperty("raw", responseBody)
                obj
            }

            if (response.isSuccessful) {
                NetworkResult.Success(json)
            } else {
                val errorMsg = if (json.has("message")) json.get("message").asString else "HTTP Error ${response.code}"
                NetworkResult.Error(errorMsg, response.code)
            }
        } catch (e: Exception) {
            DiagnosticsTracker.logBreadcrumb("HTTP_FAIL", "${request.method} ${request.url.encodedPath}: ${e.message}")
            NetworkResult.Error(e.localizedMessage ?: "Network connection error", -1)
        }
    }

    // ==========================================
    // HEALTH & SYSTEM ENDPOINTS
    // ==========================================

    suspend fun checkHealth(): NetworkResult<String> {
        val request = Request.Builder().url("$baseUrl/health").get().build()
        return when (val res = executeRequest(request)) {
            is NetworkResult.Success -> {
                val db = if (res.data.has("database")) res.data.get("database").asString else "Connected"
                NetworkResult.Success("Backend Online (DB: $db)")
            }
            is NetworkResult.Error -> res
            is NetworkResult.Loading -> NetworkResult.Loading
        }
    }

    // ==========================================
    // AUTH & ONBOARDING ENDPOINTS
    // ==========================================

    suspend fun login(emailOrMobile: String, password: String): NetworkResult<AuthResponse> {
        val payload = JsonObject().apply {
            addProperty("email", emailOrMobile)
            addProperty("password", password)
        }
        val request = Request.Builder()
            .url("$baseUrl/auth/login")
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        return when (val res = executeRequest(request)) {
            is NetworkResult.Success -> {
                val json = res.data
                val token = if (json.has("token")) json.get("token").asString else null
                val user = if (json.has("user") && json.get("user").isJsonObject) {
                    gson.fromJson(json.getAsJsonObject("user"), UserProfile::class.java).copy(token = token)
                } else null
                NetworkResult.Success(AuthResponse(true, "Login successful", token, user))
            }
            is NetworkResult.Error -> res
            is NetworkResult.Loading -> NetworkResult.Loading
        }
    }

    suspend fun register(
        firstName: String,
        lastName: String,
        email: String,
        password: String,
        mobileNumber: String,
        bloodGroup: String,
        city: String,
        cityId: String? = null,
        dob: String? = null,
        gender: String = "Male",
        isAvailable: Boolean = true
    ): NetworkResult<AuthResponse> {
        val payload = JsonObject().apply {
            addProperty("name", "$firstName $lastName".trim())
            addProperty("firstName", firstName.trim())
            addProperty("lastName", lastName.trim())
            addProperty("email", email.trim())
            addProperty("password", password.trim())
            addProperty("mobile", mobileNumber.trim())
            addProperty("bloodGroup", bloodGroup)
            addProperty("city", city.trim())
            if (!cityId.isNullOrBlank()) addProperty("cityId", cityId)
            if (!dob.isNullOrBlank()) addProperty("dob", dob)
            addProperty("gender", gender)
            addProperty("isAvailable", isAvailable)
            addProperty("role", "DONOR")
        }
        val request = Request.Builder()
            .url("$baseUrl/auth/register")
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        return when (val res = executeRequest(request)) {
            is NetworkResult.Success -> {
                val json = res.data
                val token = if (json.has("token")) json.get("token").asString else null
                val createdUser = if (json.has("user") && json.get("user").isJsonObject) {
                    gson.fromJson(json.getAsJsonObject("user"), UserProfile::class.java).copy(token = token)
                } else null
                NetworkResult.Success(AuthResponse(true, "Registration successful", token, createdUser))
            }
            is NetworkResult.Error -> res
            is NetworkResult.Loading -> NetworkResult.Loading
        }
    }

    suspend fun sendForgotPasswordOtp(email: String): NetworkResult<String> {
        val payload = JsonObject().apply { addProperty("email", email.trim()) }
        val request = Request.Builder()
            .url("$baseUrl/auth/forgot-password")
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        return when (val res = executeRequest(request)) {
            is NetworkResult.Success -> {
                val msg = if (res.data.has("message")) res.data.get("message").asString else "OTP sent to your email"
                NetworkResult.Success(msg)
            }
            is NetworkResult.Error -> res
            is NetworkResult.Loading -> NetworkResult.Loading
        }
    }

    suspend fun verifyResetOtp(email: String, otp: String, newPassword: String): NetworkResult<String> {
        val payload = JsonObject().apply {
            addProperty("email", email.trim())
            addProperty("otp", otp.trim())
            addProperty("newPassword", newPassword.trim())
        }
        val request = Request.Builder()
            .url("$baseUrl/auth/reset-password")
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        return when (val res = executeRequest(request)) {
            is NetworkResult.Success -> {
                val msg = if (res.data.has("message")) res.data.get("message").asString else "Password reset successfully"
                NetworkResult.Success(msg)
            }
            is NetworkResult.Error -> res
            is NetworkResult.Loading -> NetworkResult.Loading
        }
    }

    suspend fun changePassword(newPassword: String): NetworkResult<String> {
        val payload = JsonObject().apply { addProperty("newPassword", newPassword.trim()) }
        val request = Request.Builder()
            .url("$baseUrl/users/change-password")
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        return when (val res = executeRequest(request)) {
            is NetworkResult.Success -> {
                val msg = if (res.data.has("message")) res.data.get("message").asString else "Password updated successfully"
                NetworkResult.Success(msg)
            }
            is NetworkResult.Error -> res
            is NetworkResult.Loading -> NetworkResult.Loading
        }
    }

    // ==========================================
    // USER PROFILE & GPS LOCATION
    // ==========================================

    suspend fun deleteMyAccount(): NetworkResult<String> {
        val request = Request.Builder()
            .url("$baseUrl/users/account")
            .delete()
            .build()
        return when (val res = executeRequest(request)) {
            is NetworkResult.Success -> NetworkResult.Success(
                res.data.get("message")?.asString ?: "Account deleted successfully."
            )
            is NetworkResult.Error -> res
            is NetworkResult.Loading -> NetworkResult.Loading
        }
    }

    suspend fun getProfile(): NetworkResult<UserProfile> {
        val request = Request.Builder().url("$baseUrl/users/me").get().build()
        return when (val res = executeRequest(request)) {
            is NetworkResult.Success -> {
                val json = res.data
                val userObj = if (json.has("user")) json.getAsJsonObject("user") else json
                val user = gson.fromJson(userObj, UserProfile::class.java)
                NetworkResult.Success(user)
            }
            is NetworkResult.Error -> res
            is NetworkResult.Loading -> NetworkResult.Loading
        }
    }

    suspend fun updateProfile(user: UserProfile): NetworkResult<UserProfile> {
        val payload = JsonObject().apply {
            if (user.name.isNotBlank()) addProperty("name", user.name)
            if (user.firstName.isNotBlank()) addProperty("firstName", user.firstName)
            if (user.lastName.isNotBlank()) addProperty("lastName", user.lastName)
            if (!user.dob.isNullOrBlank()) addProperty("dob", user.dob)
            if (user.gender.isNotBlank()) addProperty("gender", user.gender)
            if (user.mobileNumber.isNotBlank()) addProperty("mobile", user.mobileNumber)
            if (user.location.isNotBlank()) addProperty("city", user.location)
            if (!user.cityId.isNullOrBlank()) addProperty("cityId", user.cityId)
            if (user.bloodGroup.isNotBlank()) addProperty("bloodGroup", user.bloodGroup)
            addProperty("isAvailable", user.isAvailable)
            addProperty("hideMobileNumber", user.hideMobileNumber)
            addProperty("hospitalOnlyVisibility", user.hospitalOnlyVisibility)
        }
        val request = Request.Builder()
            .url("$baseUrl/users/profile")
            .put(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        return when (val res = executeRequest(request)) {
            is NetworkResult.Success -> {
                val json = res.data
                val userObj = if (json.has("user")) json.getAsJsonObject("user") else json
                NetworkResult.Success(gson.fromJson(userObj, UserProfile::class.java))
            }
            is NetworkResult.Error -> res
            is NetworkResult.Loading -> NetworkResult.Loading
        }
    }

    suspend fun updateLocation(latitude: Double, longitude: Double): NetworkResult<String> {
        val payload = JsonObject().apply {
            addProperty("latitude", latitude)
            addProperty("longitude", longitude)
        }
        val request = Request.Builder()
            .url("$baseUrl/users/location")
            .put(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        return when (val res = executeRequest(request)) {
            is NetworkResult.Success -> NetworkResult.Success("Location updated")
            is NetworkResult.Error -> res
            is NetworkResult.Loading -> NetworkResult.Loading
        }
    }

    suspend fun clearLocation(): NetworkResult<String> {
        val request = Request.Builder()
            .url("$baseUrl/users/location")
            .delete()
            .build()

        return when (val res = executeRequest(request)) {
            is NetworkResult.Success -> NetworkResult.Success("Location cleared")
            is NetworkResult.Error -> res
            is NetworkResult.Loading -> NetworkResult.Loading
        }
    }

    suspend fun updateAvailability(isAvailable: Boolean): NetworkResult<Boolean> {
        val payload = JsonObject().apply { addProperty("isAvailable", isAvailable) }
        val request = Request.Builder()
            .url("$baseUrl/users/availability")
            .put(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        return when (val res = executeRequest(request)) {
            is NetworkResult.Success -> NetworkResult.Success(isAvailable)
            is NetworkResult.Error -> res
            is NetworkResult.Loading -> NetworkResult.Loading
        }
    }

    suspend fun getLeaderboard(): NetworkResult<List<LeaderboardDonor>> {
        val request = Request.Builder().url("$baseUrl/users/leaderboard").get().build()
        return when (val res = executeRequest(request)) {
            is NetworkResult.Success -> {
                val list = mutableListOf<LeaderboardDonor>()
                val arr = if (res.data.has("leaderboard") && res.data.get("leaderboard").isJsonArray) {
                    res.data.getAsJsonArray("leaderboard")
                } else null
                arr?.forEach { el ->
                    if (el.isJsonObject) list.add(gson.fromJson(el, LeaderboardDonor::class.java))
                }
                NetworkResult.Success(list)
            }
            is NetworkResult.Error -> res
            is NetworkResult.Loading -> NetworkResult.Loading
        }
    }

    // ==========================================
    // GEOSPATIAL & STANDARD DONOR SEARCH
    // ==========================================

    suspend fun getNearbyDonors(
        latitude: Double,
        longitude: Double,
        radiusMeters: Int = 25000,
        bloodGroup: String? = null
    ): NetworkResult<List<UserProfile>> {
        val urlBuilder = "$baseUrl/donors/nearby".toHttpUrlOrNull()?.newBuilder() ?: return NetworkResult.Error("Invalid URL")
        urlBuilder.addQueryParameter("latitude", latitude.toString())
        urlBuilder.addQueryParameter("longitude", longitude.toString())
        urlBuilder.addQueryParameter("radius", radiusMeters.toString())
        if (!bloodGroup.isNullOrBlank() && bloodGroup != "All") {
            urlBuilder.addQueryParameter("bloodGroup", bloodGroup)
        }

        val request = Request.Builder().url(urlBuilder.build()).get().build()
        return when (val res = executeRequest(request)) {
            is NetworkResult.Success -> {
                val list = mutableListOf<UserProfile>()
                val arr = if (res.data.has("donors") && res.data.get("donors").isJsonArray) {
                    res.data.getAsJsonArray("donors")
                } else null
                arr?.forEach { el ->
                    if (el.isJsonObject) list.add(gson.fromJson(el, UserProfile::class.java))
                }
                NetworkResult.Success(list)
            }
            is NetworkResult.Error -> res
            is NetworkResult.Loading -> NetworkResult.Loading
        }
    }

    suspend fun searchDonors(bloodGroup: String?, city: String?): NetworkResult<List<UserProfile>> {
        val urlBuilder = "$baseUrl/donors".toHttpUrlOrNull()?.newBuilder() ?: return NetworkResult.Error("Invalid URL")
        if (!bloodGroup.isNullOrBlank() && bloodGroup != "All") urlBuilder.addQueryParameter("bloodGroup", bloodGroup)
        if (!city.isNullOrBlank() && city != "All") urlBuilder.addQueryParameter("city", city)

        val request = Request.Builder().url(urlBuilder.build()).get().build()
        return when (val res = executeRequest(request)) {
            is NetworkResult.Success -> {
                val list = mutableListOf<UserProfile>()
                val arr = if (res.data.has("donors") && res.data.get("donors").isJsonArray) {
                    res.data.getAsJsonArray("donors")
                } else null
                arr?.forEach { el ->
                    if (el.isJsonObject) list.add(gson.fromJson(el, UserProfile::class.java))
                }
                NetworkResult.Success(list)
            }
            is NetworkResult.Error -> res
            is NetworkResult.Loading -> NetworkResult.Loading
        }
    }

    // ==========================================
    // CANONICAL CITIES & HOSPITALS & BLOOD BANKS
    // ==========================================

    suspend fun getCities(): NetworkResult<List<CityModel>> {
        val request = Request.Builder().url("$baseUrl/cities").get().build()
        return when (val res = executeRequest(request)) {
            is NetworkResult.Success -> {
                val list = mutableListOf<CityModel>()
                val arr = if (res.data.has("cities") && res.data.get("cities").isJsonArray) {
                    res.data.getAsJsonArray("cities")
                } else null
                arr?.forEach { el ->
                    if (el.isJsonObject) list.add(gson.fromJson(el, CityModel::class.java))
                }
                NetworkResult.Success(list)
            }
            is NetworkResult.Error -> res
            is NetworkResult.Loading -> NetworkResult.Loading
        }
    }

    suspend fun getHospitals(): NetworkResult<List<HospitalModel>> {
        val request = Request.Builder().url("$baseUrl/hospitals").get().build()
        return when (val res = executeRequest(request)) {
            is NetworkResult.Success -> {
                val list = mutableListOf<HospitalModel>()
                val arr = if (res.data.has("hospitals") && res.data.get("hospitals").isJsonArray) {
                    res.data.getAsJsonArray("hospitals")
                } else null
                arr?.forEach { el ->
                    if (el.isJsonObject) list.add(gson.fromJson(el, HospitalModel::class.java))
                }
                NetworkResult.Success(list)
            }
            is NetworkResult.Error -> res
            is NetworkResult.Loading -> NetworkResult.Loading
        }
    }

    suspend fun getBloodBanks(city: String? = null): NetworkResult<List<BloodBankModel>> {
        val urlBuilder = "$baseUrl/bloodbanks".toHttpUrlOrNull()?.newBuilder() ?: return NetworkResult.Error("Invalid URL")
        if (!city.isNullOrBlank() && city != "All") urlBuilder.addQueryParameter("city", city)

        val request = Request.Builder().url(urlBuilder.build()).get().build()
        return when (val res = executeRequest(request)) {
            is NetworkResult.Success -> {
                val list = mutableListOf<BloodBankModel>()
                val arr = if (res.data.has("bloodBanks") && res.data.get("bloodBanks").isJsonArray) {
                    res.data.getAsJsonArray("bloodBanks")
                } else null
                arr?.forEach { el ->
                    if (el.isJsonObject) list.add(gson.fromJson(el, BloodBankModel::class.java))
                }
                if (city.isNullOrBlank() || city == "All") {
                    cachedBloodBanks = list
                    dataManager?.let { dm ->
                        CoroutineScope(Dispatchers.IO).launch {
                            try { dm.saveCachedBloodBanks(gson.toJson(list)) } catch (ignored: Exception) {}
                        }
                    }
                }
                NetworkResult.Success(list)
            }
            is NetworkResult.Error -> {
                if (!cachedBloodBanks.isNullOrEmpty() && (city.isNullOrBlank() || city == "All")) {
                    NetworkResult.Success(cachedBloodBanks!!)
                } else res
            }
            is NetworkResult.Loading -> NetworkResult.Loading
        }
    }

    suspend fun getCamps(cityId: String? = null): NetworkResult<List<CampModel>> {
        val urlBuilder = "$baseUrl/camps".toHttpUrlOrNull()?.newBuilder() ?: return NetworkResult.Error("Invalid URL")
        if (!cityId.isNullOrBlank()) urlBuilder.addQueryParameter("cityId", cityId)

        val request = Request.Builder().url(urlBuilder.build()).get().build()
        return when (val res = executeRequest(request)) {
            is NetworkResult.Success -> {
                val list = mutableListOf<CampModel>()
                val arr = if (res.data.has("camps") && res.data.get("camps").isJsonArray) {
                    res.data.getAsJsonArray("camps")
                } else null
                arr?.forEach { el ->
                    if (el.isJsonObject) list.add(gson.fromJson(el, CampModel::class.java))
                }
                if (cityId.isNullOrBlank()) {
                    cachedCamps = list
                }
                NetworkResult.Success(list)
            }
            is NetworkResult.Error -> {
                if (!cachedCamps.isNullOrEmpty() && cityId.isNullOrBlank()) {
                    NetworkResult.Success(cachedCamps!!)
                } else res
            }
            is NetworkResult.Loading -> NetworkResult.Loading
        }
    }

    suspend fun rsvpCamp(campId: String): NetworkResult<Boolean> {
        val request = Request.Builder()
            .url("$baseUrl/camps/$campId/rsvp")
            .post("{}".toRequestBody(JSON_MEDIA_TYPE))
            .build()

        return when (val res = executeRequest(request)) {
            is NetworkResult.Success -> {
                val isRsvped = if (res.data.has("isUserRsvped")) res.data.get("isUserRsvped").asBoolean else true
                NetworkResult.Success(isRsvped)
            }
            is NetworkResult.Error -> res
            is NetworkResult.Loading -> NetworkResult.Loading
        }
    }

    suspend fun createCamp(
        title: String,
        organizerName: String,
        hospitalName: String,
        venueAddress: String,
        cityName: String,
        startDate: String,
        endDate: String,
        targetUnits: Int,
        contactPhone: String
    ): NetworkResult<CampModel> {
        val payload = JsonObject().apply {
            addProperty("title", title.trim())
            addProperty("organizerName", organizerName.trim())
            addProperty("hospitalName", hospitalName.trim())
            addProperty("venueAddress", venueAddress.trim())
            addProperty("cityName", cityName.trim())
            addProperty("startDate", startDate.trim())
            addProperty("endDate", endDate.trim())
            addProperty("targetUnits", targetUnits)
            addProperty("contactPhone", contactPhone.trim())
        }
        val request = Request.Builder()
            .url("$baseUrl/camps")
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        return when (val res = executeRequest(request)) {
            is NetworkResult.Success -> {
                val campObj = if (res.data.has("camp")) res.data.getAsJsonObject("camp") else res.data
                NetworkResult.Success(gson.fromJson(campObj, CampModel::class.java))
            }
            is NetworkResult.Error -> res
            is NetworkResult.Loading -> NetworkResult.Loading
        }
    }

    // ==========================================
    // DEVICE TOKENS (FCM)
    // ==========================================

    suspend fun registerDeviceToken(token: String): NetworkResult<String> {
        val payload = JsonObject().apply {
            addProperty("token", token.trim())
            addProperty("platform", "ANDROID")
        }
        val request = Request.Builder()
            .url("$baseUrl/device-tokens")
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        return when (val res = executeRequest(request)) {
            is NetworkResult.Success -> NetworkResult.Success("Token registered")
            is NetworkResult.Error -> res
            is NetworkResult.Loading -> NetworkResult.Loading
        }
    }

    suspend fun unregisterDeviceToken(token: String?): NetworkResult<String> {
        val payload = JsonObject().apply {
            if (!token.isNullOrBlank()) addProperty("token", token.trim())
        }
        val request = Request.Builder()
            .url("$baseUrl/device-tokens")
            .delete(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        return when (val res = executeRequest(request)) {
            is NetworkResult.Success -> NetworkResult.Success("Token unregistered")
            is NetworkResult.Error -> res
            is NetworkResult.Loading -> NetworkResult.Loading
        }
    }

    // ==========================================
    // EMERGENCY SOS & TRACKING
    // ==========================================

    private fun normalizeEmergency(raw: EmergencyRequest): EmergencyRequest {
        @Suppress("USELESS_ELVIS")
        return raw.copy(
            id = raw.id ?: "",
            patientName = raw.patientName ?: "Patient in Need",
            hospital = raw.hospital ?: "Hospital",
            hospitalAddress = raw.hospitalAddress ?: "",
            bloodGroup = raw.bloodGroup ?: "O+",
            urgency = raw.urgency ?: "URGENT",
            status = raw.status ?: "SEARCHING",
            contactNumber = raw.contactNumber ?: "",
            postedBy = raw.postedBy ?: "",
            city = raw.city ?: "Odisha",
            createdAt = raw.createdAt ?: "",
            timeAgo = raw.timeAgo ?: "Just now"
        )
    }

    suspend fun getEmergencies(city: String? = null, bloodGroup: String? = null): NetworkResult<List<EmergencyRequest>> {
        val urlBuilder = "$baseUrl/emergencies/list".toHttpUrlOrNull()?.newBuilder() ?: return NetworkResult.Error("Invalid URL")
        if (!city.isNullOrBlank()) urlBuilder.addQueryParameter("city", city)
        if (!bloodGroup.isNullOrBlank()) urlBuilder.addQueryParameter("bloodGroup", bloodGroup)

        val request = Request.Builder().url(urlBuilder.build()).get().build()
        return when (val res = executeRequest(request)) {
            is NetworkResult.Success -> {
                val json = res.data
                val list = mutableListOf<EmergencyRequest>()
                val arr = when {
                    json.has("requests") && json.get("requests").isJsonArray -> json.getAsJsonArray("requests")
                    json.has("emergencies") && json.get("emergencies").isJsonArray -> json.getAsJsonArray("emergencies")
                    json.has("data") && json.get("data").isJsonArray -> json.getAsJsonArray("data")
                    else -> null
                }
                arr?.forEach { elem ->
                    if (elem.isJsonObject) {
                        try {
                            list.add(normalizeEmergency(gson.fromJson(elem, EmergencyRequest::class.java)))
                        } catch (_: Exception) {}
                    }
                }
                if (city.isNullOrBlank() && bloodGroup.isNullOrBlank()) {
                    cachedEmergencies = list
                    dataManager?.let { dm ->
                        CoroutineScope(Dispatchers.IO).launch {
                            try { dm.saveCachedEmergencies(gson.toJson(list)) } catch (ignored: Exception) {}
                        }
                    }
                }
                NetworkResult.Success(list)
            }
            is NetworkResult.Error -> {
                if (!cachedEmergencies.isNullOrEmpty() && city.isNullOrBlank() && bloodGroup.isNullOrBlank()) {
                    NetworkResult.Success(cachedEmergencies!!)
                } else res
            }
            is NetworkResult.Loading -> NetworkResult.Loading
        }
    }

    suspend fun getMyEmergencies(): NetworkResult<List<EmergencyRequest>> {
        val request = Request.Builder().url("$baseUrl/emergencies/my-requests").get().build()
        return when (val res = executeRequest(request)) {
            is NetworkResult.Success -> {
                val json = res.data
                val list = mutableListOf<EmergencyRequest>()
                val arr = when {
                    json.has("requests") && json.get("requests").isJsonArray -> json.getAsJsonArray("requests")
                    json.has("emergencies") && json.get("emergencies").isJsonArray -> json.getAsJsonArray("emergencies")
                    json.has("data") && json.get("data").isJsonArray -> json.getAsJsonArray("data")
                    else -> null
                }
                arr?.forEach { elem ->
                    if (elem.isJsonObject) {
                        try {
                            list.add(normalizeEmergency(gson.fromJson(elem, EmergencyRequest::class.java)))
                        } catch (_: Exception) {}
                    }
                }
                NetworkResult.Success(list)
            }
            is NetworkResult.Error -> res
            is NetworkResult.Loading -> NetworkResult.Loading
        }
    }

    suspend fun getEmergencyDetail(emergencyId: String): NetworkResult<EmergencyDetailResponse> {
        val request = Request.Builder().url("$baseUrl/emergencies/$emergencyId").get().build()
        return when (val res = executeRequest(request)) {
            is NetworkResult.Success -> {
                val json = res.data
                val rawEmergency = if (json.has("emergency") && json.get("emergency").isJsonObject) {
                    try {
                        gson.fromJson(json.getAsJsonObject("emergency"), EmergencyRequest::class.java)
                    } catch (_: Exception) {
                        null
                    }
                } else null
                val emergency = rawEmergency?.let { normalizeEmergency(it) }

                val myJourney = if (json.has("myJourney") && json.get("myJourney").isJsonObject) {
                    gson.fromJson(json.getAsJsonObject("myJourney"), DonorJourneyInfo::class.java)
                } else null

                val isRequester = json.has("isRequester") && json.get("isRequester").asBoolean
                val notifiedCount = if (json.has("notifiedCount")) json.get("notifiedCount").asInt else 0
                val acceptedCount = if (json.has("acceptedCount")) json.get("acceptedCount").asInt else 0
                val remainingUnits = if (json.has("remainingUnits")) json.get("remainingUnits").asInt else 1

                val donors = mutableListOf<AcceptedDonorItem>()
                if (json.has("acceptedDonors") && json.get("acceptedDonors").isJsonArray) {
                    json.getAsJsonArray("acceptedDonors").forEach { el ->
                        if (el.isJsonObject) donors.add(gson.fromJson(el, AcceptedDonorItem::class.java))
                    }
                }

                NetworkResult.Success(EmergencyDetailResponse(
                    emergency = emergency,
                    myJourney = myJourney,
                    isRequester = isRequester,
                    notifiedCount = notifiedCount,
                    acceptedCount = acceptedCount,
                    remainingUnits = remainingUnits,
                    acceptedDonors = donors
                ))
            }
            is NetworkResult.Error -> res
            is NetworkResult.Loading -> NetworkResult.Loading
        }
    }

    suspend fun createEmergency(
        patientName: String,
        hospital: String,
        hospitalId: String? = null,
        city: String = "Bhubaneswar",
        cityId: String? = null,
        bloodGroup: String,
        unitsRequired: Int,
        urgency: String = "URGENT",
        contactNumber: String,
        hospitalAddress: String = "",
        lat: Double = 20.2289,
        lng: Double = 85.7770
    ): NetworkResult<EmergencyRequest> {
        val payload = JsonObject().apply {
            addProperty("patientName", patientName.trim())
            addProperty("hospital", hospital.trim())
            if (!hospitalId.isNullOrBlank()) addProperty("hospitalId", hospitalId)
            addProperty("city", city.trim())
            if (!cityId.isNullOrBlank()) addProperty("cityId", cityId)
            addProperty("bloodGroup", bloodGroup.trim())
            addProperty("unitsRequired", unitsRequired)
            addProperty("urgency", urgency)
            addProperty("contactNumber", contactNumber.trim())
            addProperty("hospitalAddress", hospitalAddress.trim())
            addProperty("hospitalLatitude", lat)
            addProperty("hospitalLongitude", lng)
            addProperty("latitude", lat)
            addProperty("longitude", lng)
        }

        val request = Request.Builder()
            .url("$baseUrl/emergencies/create")
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        return when (val res = executeRequest(request)) {
            is NetworkResult.Success -> {
                val json = res.data
                val emObj = when {
                    json.has("request") && json.get("request").isJsonObject -> json.getAsJsonObject("request")
                    json.has("emergency") && json.get("emergency").isJsonObject -> json.getAsJsonObject("emergency")
                    else -> json
                }
                NetworkResult.Success(gson.fromJson(emObj, EmergencyRequest::class.java))
            }
            is NetworkResult.Error -> res
            is NetworkResult.Loading -> NetworkResult.Loading
        }
    }

    suspend fun cancelEmergency(emergencyId: String, reason: String? = null): NetworkResult<String> {
        val builder = Request.Builder().url("$baseUrl/emergencies/$emergencyId")
        val request = if (!reason.isNullOrBlank()) {
            val payload = JsonObject().apply { addProperty("reason", reason.trim()) }
            builder.delete(payload.toString().toRequestBody(JSON_MEDIA_TYPE)).build()
        } else {
            builder.delete().build()
        }

        return when (val res = executeRequest(request)) {
            is NetworkResult.Success -> NetworkResult.Success(
                res.data.get("message")?.asString ?: "Emergency cancelled successfully"
            )
            is NetworkResult.Error -> res
            is NetworkResult.Loading -> NetworkResult.Loading
        }
    }

    suspend fun resolveEmergency(emergencyId: String): NetworkResult<String> {
        val payload = JsonObject().apply {
            addProperty("reason", "Fulfilled - Required blood units secured successfully.")
        }
        val request = Request.Builder()
            .url("$baseUrl/emergencies/$emergencyId/resolve")
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        return when (val res = executeRequest(request)) {
            is NetworkResult.Success -> NetworkResult.Success(
                res.data.get("message")?.asString ?: "Emergency resolved and marked as fulfilled"
            )
            is NetworkResult.Error -> res
            is NetworkResult.Loading -> NetworkResult.Loading
        }
    }

    data class CoordinatorHistoryItem(
        val id: String = "",
        val certificateId: String = "",
        val donorName: String = "Voluntary Donor",
        val donorBloodGroup: String = "O+",
        val hospital: String = "Hospital",
        val unitsDonated: Int = 1,
        val verifiedAt: String = "",
        val status: String = "VERIFIED"
    )

    suspend fun getCoordinatorHospitalEmergencies(): NetworkResult<List<EmergencyRequest>> {
        val request = Request.Builder().url("$baseUrl/emergencies/coordinator/hospital-emergencies").get().build()
        return when (val res = executeRequest(request)) {
            is NetworkResult.Success -> {
                val list = mutableListOf<EmergencyRequest>()
                val arr = res.data.getAsJsonArray("emergencies")
                arr?.forEach { elem ->
                    if (elem.isJsonObject) {
                        try {
                            list.add(normalizeEmergency(gson.fromJson(elem, EmergencyRequest::class.java)))
                        } catch (_: Exception) {}
                    }
                }
                NetworkResult.Success(list)
            }
            is NetworkResult.Error -> res
            is NetworkResult.Loading -> NetworkResult.Loading
        }
    }

    suspend fun getCoordinatorHistory(): NetworkResult<List<CoordinatorHistoryItem>> {
        val request = Request.Builder().url("$baseUrl/emergencies/coordinator/history").get().build()
        return when (val res = executeRequest(request)) {
            is NetworkResult.Success -> {
                val list = mutableListOf<CoordinatorHistoryItem>()
                val arr = res.data.getAsJsonArray("history")
                arr?.forEach { elem ->
                    if (elem.isJsonObject) {
                        val obj = elem.asJsonObject
                        list.add(
                            CoordinatorHistoryItem(
                                id = obj.get("id")?.takeIf { !it.isJsonNull }?.asString.orEmpty(),
                                certificateId = obj.get("certificateId")?.takeIf { !it.isJsonNull }?.asString.orEmpty(),
                                donorName = obj.get("donorName")?.takeIf { !it.isJsonNull }?.asString ?: "Voluntary Donor",
                                donorBloodGroup = obj.get("donorBloodGroup")?.takeIf { !it.isJsonNull }?.asString ?: "O+",
                                hospital = obj.get("hospital")?.takeIf { !it.isJsonNull }?.asString ?: "Hospital",
                                unitsDonated = obj.get("unitsDonated")?.takeIf { !it.isJsonNull }?.asInt ?: 1,
                                verifiedAt = obj.get("verifiedAt")?.takeIf { !it.isJsonNull }?.asString.orEmpty(),
                                status = obj.get("status")?.takeIf { !it.isJsonNull }?.asString ?: "VERIFIED"
                            )
                        )
                    }
                }
                NetworkResult.Success(list)
            }
            is NetworkResult.Error -> res
            is NetworkResult.Loading -> NetworkResult.Loading
        }
    }

    suspend fun getAdminEmergencies(): NetworkResult<List<EmergencyRequest>> {
        val request = Request.Builder().url("$baseUrl/admin/emergencies").get().build()
        return when (val res = executeRequest(request)) {
            is NetworkResult.Success -> {
                val json = res.data
                val list = mutableListOf<EmergencyRequest>()
                val arr = when {
                    json.has("emergencies") && json.get("emergencies").isJsonArray -> json.getAsJsonArray("emergencies")
                    json.has("requests") && json.get("requests").isJsonArray -> json.getAsJsonArray("requests")
                    else -> null
                }
                arr?.forEach { elem ->
                    if (elem.isJsonObject) {
                        try {
                            list.add(normalizeEmergency(gson.fromJson(elem, EmergencyRequest::class.java)))
                        } catch (_: Exception) {}
                    }
                }
                NetworkResult.Success(list)
            }
            is NetworkResult.Error -> res
            is NetworkResult.Loading -> NetworkResult.Loading
        }
    }

    suspend fun updateJourneyStatus(
        emergencyId: String,
        action: String,
        lat: Double? = null,
        lng: Double? = null
    ): NetworkResult<String> {
        val payload = JsonObject().apply {
            addProperty("action", action)
            if (lat != null) addProperty("latitude", lat)
            if (lng != null) addProperty("longitude", lng)
        }
        val request = Request.Builder()
            .url("$baseUrl/emergencies/$emergencyId/journey")
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        return when (val res = executeRequest(request)) {
            is NetworkResult.Success -> {
                val msg = if (res.data.has("message")) res.data.get("message").asString else "Status updated"
                NetworkResult.Success(msg)
            }
            is NetworkResult.Error -> res
            is NetworkResult.Loading -> NetworkResult.Loading
        }
    }

    suspend fun getEmergencyTracking(emergencyId: String): NetworkResult<EmergencyTrackingResponse> {
        val request = Request.Builder().url("$baseUrl/emergency/$emergencyId/tracking").get().build()
        return when (val res = executeRequest(request)) {
            is NetworkResult.Success -> {
                val body = res.data
                val donors = mutableListOf<DonorTrackInfo>()
                if (body.has("donors") && body.get("donors").isJsonArray) {
                    body.getAsJsonArray("donors").forEach { el ->
                        if (el.isJsonObject) {
                            try {
                                donors.add(gson.fromJson(el, DonorTrackInfo::class.java))
                            } catch (_: Exception) {}
                        }
                    }
                }
                var hospLat = 20.2289
                var hospLng = 85.7770
                if (body.has("hospitalLocation") && body.get("hospitalLocation").isJsonObject) {
                    val hl = body.getAsJsonObject("hospitalLocation")
                    if (hl.has("latitude")) hospLat = hl.get("latitude").asDouble
                    if (hl.has("longitude")) hospLng = hl.get("longitude").asDouble
                }

                NetworkResult.Success(EmergencyTrackingResponse(
                    emergencyId = emergencyId,
                    patientName = if (body.has("patientName")) body.get("patientName").asString else "Patient",
                    hospital = if (body.has("hospital")) body.get("hospital").asString else "Hospital",
                    hospitalAddress = if (body.has("hospitalAddress")) body.get("hospitalAddress").asString else "",
                    hospitalLat = hospLat,
                    hospitalLng = hospLng,
                    unitsRequired = if (body.has("unitsRequired")) body.get("unitsRequired").asInt else 1,
                    acceptedCount = if (body.has("acceptedCount")) body.get("acceptedCount").asInt else 0,
                    unitsFulfilled = if (body.has("unitsFulfilled")) body.get("unitsFulfilled").asInt else 0,
                    donors = donors
                ))
            }
            is NetworkResult.Error -> res
            is NetworkResult.Loading -> NetworkResult.Loading
        }
    }

    // ==========================================
    // COORDINATOR 2FA & VERIFICATION
    // ==========================================

    suspend fun getPendingVerifications(): NetworkResult<List<PendingVerificationItem>> {
        val request = Request.Builder().url("$baseUrl/emergencies/coordinator/pending-verifications").get().build()
        return when (val res = executeRequest(request)) {
            is NetworkResult.Success -> {
                val list = mutableListOf<PendingVerificationItem>()
                val arr = if (res.data.has("pendingVerifications") && res.data.get("pendingVerifications").isJsonArray) {
                    res.data.getAsJsonArray("pendingVerifications")
                } else null
                arr?.forEach { el ->
                    if (el.isJsonObject) {
                        try {
                            val obj = el.asJsonObject
                            val item = PendingVerificationItem(
                                responseId = obj.get("responseId")?.takeIf { !it.isJsonNull }?.asString ?: "",
                                requestId = obj.get("requestId")?.takeIf { !it.isJsonNull }?.asString ?: "",
                                patientName = obj.get("patientName")?.takeIf { !it.isJsonNull }?.asString ?: "Patient",
                                hospital = obj.get("hospital")?.takeIf { !it.isJsonNull }?.asString ?: "Hospital",
                                bloodGroup = obj.get("bloodGroup")?.takeIf { !it.isJsonNull }?.asString ?: "O+",
                                unitsRequired = obj.get("unitsRequired")?.takeIf { !it.isJsonNull }?.asInt ?: 1,
                                unitsFulfilled = obj.get("unitsFulfilled")?.takeIf { !it.isJsonNull }?.asInt ?: 0,
                                donorId = obj.get("donorId")?.takeIf { !it.isJsonNull }?.asString ?: "",
                                donorName = obj.get("donorName")?.takeIf { !it.isJsonNull }?.asString ?: "Voluntary Donor",
                                donorMobile = obj.get("donorMobile")?.takeIf { !it.isJsonNull }?.asString ?: "",
                                donorBloodGroup = obj.get("donorBloodGroup")?.takeIf { !it.isJsonNull }?.asString ?: "O+",
                                donorVerificationStatus = obj.get("donorVerificationStatus")?.takeIf { !it.isJsonNull }?.asString ?: "UNVERIFIED",
                                handshakeCode = obj.get("handshakeCode")?.takeIf { !it.isJsonNull }?.asString ?: "",
                                arrivedAt = obj.get("arrivedAt")?.takeIf { !it.isJsonNull }?.asString ?: "",
                                createdAt = obj.get("createdAt")?.takeIf { !it.isJsonNull }?.asString ?: "",
                                status = obj.get("status")?.takeIf { !it.isJsonNull }?.asString ?: "ARRIVED"
                            )
                            list.add(item)
                        } catch (e: Exception) {
                            try {
                                list.add(gson.fromJson(el, PendingVerificationItem::class.java))
                            } catch (_: Exception) {}
                        }
                    }
                }
                NetworkResult.Success(list)
            }
            is NetworkResult.Error -> res
            is NetworkResult.Loading -> NetworkResult.Loading
        }
    }

    suspend fun verifyDonation(
        emergencyId: String,
        donorId: String,
        doctorName: String,
        doctorRegNo: String,
        units: Int,
        handshakeCode: String?,
        isOverride: Boolean
    ): NetworkResult<JsonObject> {
        val payload = JsonObject().apply {
            addProperty("donorId", donorId)
            addProperty("doctorName", doctorName)
            addProperty("doctorRegistrationNo", doctorRegNo)
            addProperty("unitsDonated", units)
            if (!handshakeCode.isNullOrBlank()) addProperty("handshakeCode", handshakeCode)
            if (isOverride) addProperty("isOverride", true)
        }
        val request = Request.Builder()
            .url("$baseUrl/emergencies/$emergencyId/verify-donation")
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()
        return executeRequest(request)
    }

    suspend fun onboardWalkInDonor(
        name: String,
        mobile: String,
        bloodGroup: String,
        cityId: String?,
        gender: String = "Male"
    ): NetworkResult<UserProfile> {
        val payload = JsonObject().apply {
            addProperty("name", name.trim())
            addProperty("mobile", mobile.trim())
            addProperty("bloodGroup", bloodGroup)
            if (!cityId.isNullOrBlank()) addProperty("cityId", cityId)
            addProperty("gender", gender)
        }
        val request = Request.Builder()
            .url("$baseUrl/users/coordinator-onboard-donor")
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        return when (val res = executeRequest(request)) {
            is NetworkResult.Success -> {
                val userObj = if (res.data.has("user")) res.data.getAsJsonObject("user") else res.data
                NetworkResult.Success(gson.fromJson(userObj, UserProfile::class.java))
            }
            is NetworkResult.Error -> res
            is NetworkResult.Loading -> NetworkResult.Loading
        }
    }

    // ==========================================
    // CHAT & MESSAGING
    // ==========================================

    suspend fun getChatHistory(emergencyId: String): NetworkResult<ChatHistoryResponse> {
        val request = Request.Builder().url("$baseUrl/chat/$emergencyId/messages").get().build()
        return when (val res = executeRequest(request)) {
            is NetworkResult.Success -> {
                val json = res.data
                val em = if (json.has("emergency") && json.get("emergency").isJsonObject) json.getAsJsonObject("emergency") else null
                val messages = mutableListOf<ChatMessage>()
                if (json.has("messages") && json.get("messages").isJsonArray) {
                    json.getAsJsonArray("messages").forEach { el ->
                        if (el.isJsonObject) messages.add(gson.fromJson(el, ChatMessage::class.java))
                    }
                }
                NetworkResult.Success(ChatHistoryResponse(em, messages))
            }
            is NetworkResult.Error -> res
            is NetworkResult.Loading -> NetworkResult.Loading
        }
    }

    suspend fun sendChatMessage(
        emergencyId: String,
        text: String,
        messageType: String = "TEXT",
        etaMins: Int? = null,
        lat: Double? = null,
        lng: Double? = null
    ): NetworkResult<ChatMessage> {
        val payload = JsonObject().apply {
            addProperty("messageText", text)
            addProperty("messageType", messageType)
            if (etaMins != null) addProperty("etaMinutes", etaMins)
            if (lat != null) addProperty("latitude", lat)
            if (lng != null) addProperty("longitude", lng)
        }
        val request = Request.Builder()
            .url("$baseUrl/chat/$emergencyId/messages")
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        return when (val res = executeRequest(request)) {
            is NetworkResult.Success -> {
                val msgObj = if (res.data.has("chatMessage")) res.data.getAsJsonObject("chatMessage") else res.data
                NetworkResult.Success(gson.fromJson(msgObj, ChatMessage::class.java))
            }
            is NetworkResult.Error -> res
            is NetworkResult.Loading -> NetworkResult.Loading
        }
    }

    suspend fun sendEtaUpdate(
        emergencyId: String,
        etaMinutes: Int?,
        lat: Double?,
        lng: Double?,
        customStatus: String? = null
    ): NetworkResult<JsonObject> {
        val payload = JsonObject().apply {
            if (etaMinutes != null) addProperty("etaMinutes", etaMinutes)
            if (lat != null) addProperty("latitude", lat)
            if (lng != null) addProperty("longitude", lng)
            if (customStatus != null) addProperty("customStatus", customStatus)
        }
        val request = Request.Builder()
            .url("$baseUrl/chat/$emergencyId/eta")
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()
        return executeRequest(request)
    }

    // ==========================================
    // CERTIFICATES & DONATION HISTORY
    // ==========================================

    suspend fun getDonationCertificate(certificateId: String): NetworkResult<DonationCertificate> {
        val request = Request.Builder().url("$baseUrl/donations/certificate/$certificateId").get().build()
        return when (val res = executeRequest(request)) {
            is NetworkResult.Success -> {
                val certObj = if (res.data.has("certificate")) res.data.getAsJsonObject("certificate") else res.data
                NetworkResult.Success(gson.fromJson(certObj, DonationCertificate::class.java))
            }
            is NetworkResult.Error -> {
                val pubRequest = Request.Builder().url("$baseUrl/donations/verify/$certificateId").get().build()
                when (val pubRes = executeRequest(pubRequest)) {
                    is NetworkResult.Success -> {
                        val certObj = if (pubRes.data.has("certificate")) pubRes.data.getAsJsonObject("certificate") else pubRes.data
                        NetworkResult.Success(gson.fromJson(certObj, DonationCertificate::class.java))
                    }
                    else -> res
                }
            }
            is NetworkResult.Loading -> NetworkResult.Loading
        }
    }

    suspend fun getDonationHistory(): NetworkResult<List<DonationHistoryItem>> {
        val request = Request.Builder().url("$baseUrl/donations/my-history").get().build()
        return when (val res = executeRequest(request)) {
            is NetworkResult.Success -> {
                val list = mutableListOf<DonationHistoryItem>()
                val arr = when {
                    res.data.has("donations") && res.data.get("donations").isJsonArray -> res.data.getAsJsonArray("donations")
                    res.data.has("history") && res.data.get("history").isJsonArray -> res.data.getAsJsonArray("history")
                    else -> null
                }
                arr?.forEach { el ->
                    if (el.isJsonObject) list.add(gson.fromJson(el, DonationHistoryItem::class.java))
                }
                NetworkResult.Success(list)
            }
            is NetworkResult.Error -> res
            is NetworkResult.Loading -> NetworkResult.Loading
        }
    }

    // ==========================================
    // NOTIFICATIONS
    // ==========================================

    suspend fun getNotifications(channel: String? = null): NetworkResult<List<InAppNotification>> {
        val urlBuilder = "$baseUrl/notifications".toHttpUrlOrNull()?.newBuilder() ?: return NetworkResult.Error("Invalid URL")
        if (!channel.isNullOrBlank() && channel != "ALL") {
            urlBuilder.addQueryParameter("channel", channel)
        }
        val request = Request.Builder().url(urlBuilder.build()).get().build()
        return when (val res = executeRequest(request)) {
            is NetworkResult.Success -> {
                val list = mutableListOf<InAppNotification>()
                val arr = if (res.data.has("notifications") && res.data.get("notifications").isJsonArray) {
                    res.data.getAsJsonArray("notifications")
                } else null
                arr?.forEach { el ->
                    if (el.isJsonObject) list.add(gson.fromJson(el, InAppNotification::class.java))
                }
                NetworkResult.Success(list)
            }
            is NetworkResult.Error -> res
            is NetworkResult.Loading -> NetworkResult.Loading
        }
    }

    suspend fun markNotificationRead(id: String): NetworkResult<Int> {
        val request = Request.Builder()
            .url("$baseUrl/notifications/$id/read")
            .patch("{}".toRequestBody(JSON_MEDIA_TYPE))
            .build()

        return when (val res = executeRequest(request)) {
            is NetworkResult.Success -> {
                val unread = if (res.data.has("unreadCount")) res.data.get("unreadCount").asInt else 0
                NetworkResult.Success(unread)
            }
            is NetworkResult.Error -> res
            is NetworkResult.Loading -> NetworkResult.Loading
        }
    }

    suspend fun markAllNotificationsRead(channel: String? = null): NetworkResult<Int> {
        val payload = JsonObject().apply {
            if (!channel.isNullOrBlank() && channel != "ALL") addProperty("channel", channel)
        }
        val request = Request.Builder()
            .url("$baseUrl/notifications/mark-all-read")
            .patch(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        return when (val res = executeRequest(request)) {
            is NetworkResult.Success -> {
                val unread = if (res.data.has("unreadCount")) res.data.get("unreadCount").asInt else 0
                NetworkResult.Success(unread)
            }
            is NetworkResult.Error -> res
            is NetworkResult.Loading -> NetworkResult.Loading
        }
    }

    suspend fun deleteNotification(id: String): NetworkResult<Int> {
        val request = Request.Builder().url("$baseUrl/notifications/$id").delete().build()
        return when (val res = executeRequest(request)) {
            is NetworkResult.Success -> {
                val unread = if (res.data.has("unreadCount")) res.data.get("unreadCount").asInt else 0
                NetworkResult.Success(unread)
            }
            is NetworkResult.Error -> res
            is NetworkResult.Loading -> NetworkResult.Loading
        }
    }

    suspend fun clearAllNotifications(channel: String? = null): NetworkResult<Unit> {
        val urlBuilder = "$baseUrl/notifications/clear-all".toHttpUrlOrNull()?.newBuilder() ?: return NetworkResult.Error("Invalid URL")
        if (!channel.isNullOrBlank() && channel != "ALL") urlBuilder.addQueryParameter("channel", channel)
        val request = Request.Builder().url(urlBuilder.build()).delete().build()

        return when (val res = executeRequest(request)) {
            is NetworkResult.Success -> NetworkResult.Success(Unit)
            is NetworkResult.Error -> res
            is NetworkResult.Loading -> NetworkResult.Loading
        }
    }

    // ==========================================
    // PUBLIC LIVE PLATFORM STATS
    // ==========================================

    suspend fun getPlatformStats(): NetworkResult<PlatformStats> {
        val request = Request.Builder().url("$baseUrl/stats/summary").get().build()
        return when (val res = executeRequest(request)) {
            is NetworkResult.Success -> {
                val statsObj = if (res.data.has("stats") && res.data.get("stats").isJsonObject) {
                    res.data.getAsJsonObject("stats")
                } else res.data
                val stats = gson.fromJson(statsObj, PlatformStats::class.java)
                cachedPlatformStats = stats
                dataManager?.let { dm ->
                    CoroutineScope(Dispatchers.IO).launch {
                        try {
                            dm.saveCachedPlatformStats(gson.toJson(stats))
                        } catch (ignored: Exception) {}
                    }
                }
                NetworkResult.Success(stats)
            }
            is NetworkResult.Error -> {
                val fallback = cachedPlatformStats
                if (fallback != null) NetworkResult.Success(fallback) else res
            }
            is NetworkResult.Loading -> NetworkResult.Loading
        }
    }

    // ==========================================
    // ADMIN OPERATIONS
    // ==========================================

    suspend fun getAdminStats(): NetworkResult<AdminStats> {
        val request = Request.Builder().url("$baseUrl/admin/stats").get().build()
        return when (val res = executeRequest(request)) {
            is NetworkResult.Success -> {
                val statsObj = if (res.data.has("stats")) res.data.getAsJsonObject("stats") else res.data
                NetworkResult.Success(gson.fromJson(statsObj, AdminStats::class.java))
            }
            is NetworkResult.Error -> res
            is NetworkResult.Loading -> NetworkResult.Loading
        }
    }

    suspend fun getAdminUsers(role: String? = null, search: String? = null): NetworkResult<List<AdminUserItem>> {
        val urlBuilder = "$baseUrl/admin/users".toHttpUrlOrNull()?.newBuilder() ?: return NetworkResult.Error("Invalid URL")
        if (!role.isNullOrBlank() && role != "ALL") urlBuilder.addQueryParameter("role", role)
        if (!search.isNullOrBlank()) urlBuilder.addQueryParameter("search", search)

        val request = Request.Builder().url(urlBuilder.build()).get().build()
        return when (val res = executeRequest(request)) {
            is NetworkResult.Success -> {
                val list = mutableListOf<AdminUserItem>()
                val arr = if (res.data.has("users") && res.data.get("users").isJsonArray) {
                    res.data.getAsJsonArray("users")
                } else null
                arr?.forEach { el ->
                    if (el.isJsonObject) list.add(gson.fromJson(el, AdminUserItem::class.java))
                }
                NetworkResult.Success(list)
            }
            is NetworkResult.Error -> res
            is NetworkResult.Loading -> NetworkResult.Loading
        }
    }

    suspend fun updateAdminUserStatus(userId: String, status: String): NetworkResult<String> {
        val payload = JsonObject().apply { addProperty("status", status) }
        val request = Request.Builder()
            .url("$baseUrl/admin/users/$userId/status")
            .patch(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        return when (val res = executeRequest(request)) {
            is NetworkResult.Success -> NetworkResult.Success("User status updated to $status")
            is NetworkResult.Error -> res
            is NetworkResult.Loading -> NetworkResult.Loading
        }
    }

    suspend fun updateAdminUserRole(
        userId: String,
        role: String,
        hospitalId: String? = null,
        hospitalName: String? = null
    ): NetworkResult<String> {
        val payload = JsonObject().apply {
            addProperty("role", role)
            if (!hospitalId.isNullOrBlank()) addProperty("hospitalId", hospitalId)
            if (!hospitalName.isNullOrBlank()) addProperty("hospitalName", hospitalName)
        }
        val request = Request.Builder()
            .url("$baseUrl/admin/users/$userId/role")
            .patch(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        return when (val res = executeRequest(request)) {
            is NetworkResult.Success -> NetworkResult.Success("User role updated to $role")
            is NetworkResult.Error -> res
            is NetworkResult.Loading -> NetworkResult.Loading
        }
    }

    suspend fun getAdminHospitals(): NetworkResult<List<HospitalModel>> {
        val request = Request.Builder().url("$baseUrl/admin/hospitals").get().build()
        return when (val res = executeRequest(request)) {
            is NetworkResult.Success -> {
                val list = mutableListOf<HospitalModel>()
                val arr = if (res.data.has("hospitals") && res.data.get("hospitals").isJsonArray) {
                    res.data.getAsJsonArray("hospitals")
                } else null
                arr?.forEach { el ->
                    if (el.isJsonObject) list.add(gson.fromJson(el, HospitalModel::class.java))
                }
                NetworkResult.Success(list)
            }
            is NetworkResult.Error -> res
            is NetworkResult.Loading -> NetworkResult.Loading
        }
    }

    suspend fun createAdminHospital(
        name: String,
        address: String,
        phone: String,
        city: String,
        cityId: String?,
        verified: Boolean,
        emergencySupport: Boolean
    ): NetworkResult<HospitalModel> {
        val payload = JsonObject().apply {
            addProperty("name", name.trim())
            addProperty("address", address.trim())
            addProperty("phone", phone.trim())
            addProperty("city", city.trim())
            if (!cityId.isNullOrBlank()) addProperty("cityId", cityId)
            addProperty("verified", verified)
            addProperty("emergencySupport", emergencySupport)
        }
        val request = Request.Builder()
            .url("$baseUrl/admin/hospitals")
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        return when (val res = executeRequest(request)) {
            is NetworkResult.Success -> {
                val hObj = if (res.data.has("hospital")) res.data.getAsJsonObject("hospital") else res.data
                NetworkResult.Success(gson.fromJson(hObj, HospitalModel::class.java))
            }
            is NetworkResult.Error -> res
            is NetworkResult.Loading -> NetworkResult.Loading
        }
    }

    data class HospitalImpact(
        val activeEmergencies: Int = 0,
        val respondingDonors: Int = 0,
        val coordinators: Int = 0,
        val historicalDonations: Int = 0,
        val canHardDelete: Boolean = false
    )

    suspend fun getHospitalImpact(hospitalId: String): NetworkResult<HospitalImpact> {
        val request = Request.Builder().url("$baseUrl/admin/hospitals/$hospitalId/impact").get().build()
        return when (val res = executeRequest(request)) {
            is NetworkResult.Success -> {
                val imp = res.data.getAsJsonObject("impact")
                if (imp != null) {
                    NetworkResult.Success(
                        HospitalImpact(
                            activeEmergencies = imp.get("activeEmergencies")?.asInt ?: 0,
                            respondingDonors = imp.get("respondingDonors")?.asInt ?: 0,
                            coordinators = imp.get("coordinators")?.asInt ?: 0,
                            historicalDonations = imp.get("historicalDonations")?.asInt ?: 0,
                            canHardDelete = imp.get("canHardDelete")?.asBoolean ?: false
                        )
                    )
                } else NetworkResult.Success(HospitalImpact())
            }
            is NetworkResult.Error -> res
            is NetworkResult.Loading -> NetworkResult.Loading
        }
    }

    suspend fun updateAdminHospital(
        hospitalId: String,
        name: String,
        address: String,
        phone: String,
        isActive: Boolean? = null,
        syncActiveEmergencies: Boolean = false
    ): NetworkResult<String> {
        val payload = JsonObject().apply {
            addProperty("name", name.trim())
            addProperty("address", address.trim())
            addProperty("phone", phone.trim())
            if (isActive != null) addProperty("isActive", isActive)
            addProperty("syncActiveEmergencies", syncActiveEmergencies)
        }
        val request = Request.Builder()
            .url("$baseUrl/admin/hospitals/$hospitalId")
            .patch(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()
        return when (val res = executeRequest(request)) {
            is NetworkResult.Success -> NetworkResult.Success(res.data.get("message")?.asString ?: "Hospital updated")
            is NetworkResult.Error -> res
            is NetworkResult.Loading -> NetworkResult.Loading
        }
    }

    suspend fun archiveOrDeleteAdminHospital(hospitalId: String, archiveOnly: Boolean = true): NetworkResult<String> {
        val suffix = if (archiveOnly) "?archive=true" else ""
        val request = Request.Builder()
            .url("$baseUrl/admin/hospitals/$hospitalId$suffix")
            .delete()
            .build()
        return when (val res = executeRequest(request)) {
            is NetworkResult.Success -> NetworkResult.Success(res.data.get("message")?.asString ?: if (archiveOnly) "Hospital archived" else "Hospital deleted")
            is NetworkResult.Error -> res
            is NetworkResult.Loading -> NetworkResult.Loading
        }
    }

    suspend fun runAdminCooldownScan(): NetworkResult<String> {
        val request = Request.Builder()
            .url("$baseUrl/admin/cooldown-scan")
            .post("{}".toRequestBody(JSON_MEDIA_TYPE))
            .build()
        return when (val res = executeRequest(request)) {
            is NetworkResult.Success -> NetworkResult.Success(
                res.data.get("message")?.asString ?: "Cooldown scan completed."
            )
            is NetworkResult.Error -> res
            is NetworkResult.Loading -> NetworkResult.Loading
        }
    }

    suspend fun updateAdminUserVerification(userId: String, verificationStatus: String): NetworkResult<String> {
        val payload = JsonObject().apply { addProperty("verificationStatus", verificationStatus) }
        val request = Request.Builder()
            .url("$baseUrl/admin/users/$userId/verification")
            .patch(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()
        return when (val res = executeRequest(request)) {
            is NetworkResult.Success -> NetworkResult.Success(
                res.data.get("message")?.asString ?: "Verification status updated."
            )
            is NetworkResult.Error -> res
            is NetworkResult.Loading -> NetworkResult.Loading
        }
    }

    suspend fun onboardAdminCoordinator(
        name: String,
        email: String,
        mobile: String,
        hospitalId: String,
        staffId: String
    ): NetworkResult<String> {
        val payload = JsonObject().apply {
            addProperty("name", name.trim())
            addProperty("email", email.trim())
            addProperty("mobile", mobile.trim())
            addProperty("hospitalId", hospitalId)
            addProperty("staffId", staffId.trim())
        }
        val request = Request.Builder()
            .url("$baseUrl/admin/coordinators/onboard")
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()
        return when (val res = executeRequest(request)) {
            is NetworkResult.Success -> NetworkResult.Success(
                res.data.get("message")?.asString ?: "Coordinator onboarded."
            )
            is NetworkResult.Error -> res
            is NetworkResult.Loading -> NetworkResult.Loading
        }
    }

    data class HospitalCoordinatorItem(
        val id: String = "",
        val name: String = "Coordinator",
        val email: String = "",
        val mobile: String = "",
        val staffId: String = ""
    )

    suspend fun getHospitalCoordinators(hospitalId: String): NetworkResult<List<HospitalCoordinatorItem>> {
        val request = Request.Builder().url("$baseUrl/admin/hospitals/$hospitalId/coordinators").get().build()
        return when (val res = executeRequest(request)) {
            is NetworkResult.Success -> {
                val list = mutableListOf<HospitalCoordinatorItem>()
                val arr = res.data.getAsJsonArray("activeCoordinators")
                    ?: res.data.getAsJsonArray("coordinators")
                arr?.forEach { elem ->
                    if (elem.isJsonObject) {
                        val obj = elem.asJsonObject
                        list.add(
                            HospitalCoordinatorItem(
                                id = obj.get("_id")?.takeIf { !it.isJsonNull }?.asString
                                    ?: obj.get("id")?.takeIf { !it.isJsonNull }?.asString
                                    ?: obj.get("coordinatorId")?.takeIf { !it.isJsonNull }?.asString.orEmpty(),
                                name = obj.get("name")?.takeIf { !it.isJsonNull }?.asString ?: "Coordinator",
                                email = obj.get("email")?.takeIf { !it.isJsonNull }?.asString.orEmpty(),
                                mobile = obj.get("mobile")?.takeIf { !it.isJsonNull }?.asString.orEmpty(),
                                staffId = obj.get("staffId")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                            )
                        )
                    }
                }
                NetworkResult.Success(list)
            }
            is NetworkResult.Error -> res
            is NetworkResult.Loading -> NetworkResult.Loading
        }
    }

    suspend fun unassignHospitalCoordinator(
        hospitalId: String,
        coordinatorId: String,
        reason: String = "Unassigned by Admin"
    ): NetworkResult<String> {
        val payload = JsonObject().apply { addProperty("reason", reason) }
        val request = Request.Builder()
            .url("$baseUrl/admin/hospitals/$hospitalId/coordinators/$coordinatorId/unassign")
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()
        return when (val res = executeRequest(request)) {
            is NetworkResult.Success -> NetworkResult.Success(
                res.data.get("message")?.asString ?: "Coordinator unassigned."
            )
            is NetworkResult.Error -> res
            is NetworkResult.Loading -> NetworkResult.Loading
        }
    }

    suspend fun downloadAdminCsv(
        path: String,
        fileName: String,
        cacheDir: java.io.File
    ): NetworkResult<java.io.File> = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        try {
            val reqBuilder = Request.Builder().url("$baseUrl/$path").get()
            tokenProvider?.invoke()?.takeIf { it.isNotBlank() }?.let { tok ->
                reqBuilder.header("Authorization", "Bearer $tok")
            }
            okHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@use NetworkResult.Error("Export failed (HTTP ${resp.code})", resp.code)
                }
                val bytes = resp.body?.bytes()
                    ?: return@use NetworkResult.Error("Empty CSV response")
                val outDir = java.io.File(cacheDir, "exports").apply { if (!exists()) mkdirs() }
                val outFile = java.io.File(outDir, fileName)
                outFile.writeBytes(bytes)
                NetworkResult.Success(outFile)
            }
        } catch (e: Exception) {
            NetworkResult.Error(e.message ?: "Failed to download CSV")
        }
    }

    suspend fun getAdminAuditLogs(): NetworkResult<List<AdminAuditLogItem>> {
        val request = Request.Builder().url("$baseUrl/admin/audit-logs").get().build()
        return when (val res = executeRequest(request)) {
            is NetworkResult.Success -> {
                val list = mutableListOf<AdminAuditLogItem>()
                val arr = if (res.data.has("logs") && res.data.get("logs").isJsonArray) {
                    res.data.getAsJsonArray("logs")
                } else null
                arr?.forEach { el ->
                    if (el.isJsonObject) {
                        val obj = el.asJsonObject
                        val id = when {
                            obj.has("_id") && !obj.get("_id").isJsonNull -> obj.get("_id").asString
                            obj.has("id") && !obj.get("id").isJsonNull -> obj.get("id").asString
                            else -> java.util.UUID.randomUUID().toString()
                        }
                        val action = when {
                            obj.has("actionDisplay") && !obj.get("actionDisplay").isJsonNull -> obj.get("actionDisplay").asString
                            obj.has("action") && !obj.get("action").isJsonNull -> obj.get("action").asString
                            else -> "System Operation"
                        }
                        val actorObj = if (obj.has("actorId") && obj.get("actorId").isJsonObject) obj.getAsJsonObject("actorId") else null
                        val userEmail = when {
                            actorObj != null && actorObj.has("email") && !actorObj.get("email").isJsonNull -> actorObj.get("email").asString
                            actorObj != null && actorObj.has("name") && !actorObj.get("name").isJsonNull -> actorObj.get("name").asString
                            obj.has("userEmail") && !obj.get("userEmail").isJsonNull -> obj.get("userEmail").asString
                            obj.has("actorRole") && !obj.get("actorRole").isJsonNull -> obj.get("actorRole").asString
                            else -> "System Automated"
                        }
                        val role = when {
                            actorObj != null && actorObj.has("role") && !actorObj.get("role").isJsonNull -> actorObj.get("role").asString
                            obj.has("actorRole") && !obj.get("actorRole").isJsonNull -> obj.get("actorRole").asString
                            else -> "SYSTEM"
                        }
                        val details = when {
                            obj.has("detailsDisplay") && !obj.get("detailsDisplay").isJsonNull -> obj.get("detailsDisplay").asString
                            obj.has("details") && !obj.get("details").isJsonNull -> obj.get("details").asString
                            obj.has("metadata") && !obj.get("metadata").isJsonNull -> obj.get("metadata").toString()
                            else -> ""
                        }
                        val timestamp = when {
                            obj.has("createdAt") && !obj.get("createdAt").isJsonNull -> obj.get("createdAt").asString
                            obj.has("timestamp") && !obj.get("timestamp").isJsonNull -> obj.get("timestamp").asString
                            else -> ""
                        }
                        list.add(
                            AdminAuditLogItem(
                                id = id,
                                action = action,
                                userEmail = userEmail,
                                role = role,
                                details = details,
                                timestamp = timestamp
                            )
                        )
                    }
                }
                NetworkResult.Success(list)
            }
            is NetworkResult.Error -> res
            is NetworkResult.Loading -> NetworkResult.Loading
        }
    }
}
