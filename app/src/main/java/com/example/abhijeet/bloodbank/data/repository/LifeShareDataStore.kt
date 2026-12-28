package com.example.abhijeet.bloodbank.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import com.example.abhijeet.bloodbank.data.model.UserProfile
import com.google.gson.Gson
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "lifeshare_preferences_datastore")

/**
 * Modern Jetpack DataStore implementation for thread-safe, reactive persistent user preferences.
 */
class LifeShareDataStore(private val context: Context) {

    private val gson = Gson()

    companion object {
        private val KEY_AUTH_TOKEN = stringPreferencesKey("auth_token")
        private val KEY_USER_PROFILE_JSON = stringPreferencesKey("user_profile_json")
        private val KEY_FCM_TOKEN = stringPreferencesKey("fcm_device_token")
        private val KEY_LAST_LAT = doublePreferencesKey("last_known_lat")
        private val KEY_LAST_LNG = doublePreferencesKey("last_known_lng")
        private val KEY_BIOMETRIC_ENABLED = booleanPreferencesKey("biometric_enabled")
        private val KEY_LOCATION_SHARING_ENABLED = booleanPreferencesKey("location_sharing_enabled")
        private val KEY_DARK_MODE = stringPreferencesKey("dark_mode_preference")
        private val KEY_DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color_enabled")
        private val KEY_CUSTOM_BASE_URL = stringPreferencesKey("custom_base_url")
        private val KEY_SEEN_SOS_IDS = stringSetPreferencesKey("seen_sos_ids")
        private val KEY_OFFLINE_BLOODBANKS = stringPreferencesKey("offline_bloodbanks_json")
        private val KEY_OFFLINE_EMERGENCIES = stringPreferencesKey("offline_emergencies_json")
        private val KEY_OFFLINE_CAMPS = stringPreferencesKey("offline_camps_json")
        private val KEY_OFFLINE_CITIES = stringPreferencesKey("offline_cities_json")
        private val KEY_OFFLINE_PLATFORM_STATS = stringPreferencesKey("offline_platform_stats_json")

        @android.annotation.SuppressLint("StaticFieldLeak")
        @Volatile
        private var INSTANCE: LifeShareDataStore? = null

        fun getInstance(context: Context): LifeShareDataStore {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: LifeShareDataStore(context.applicationContext).also { INSTANCE = it }
            }
        }
    }

    val authTokenFlow: Flow<String?> = context.dataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { preferences -> preferences[KEY_AUTH_TOKEN] }

    val currentUserFlow: Flow<UserProfile?> = context.dataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { preferences ->
            val json = preferences[KEY_USER_PROFILE_JSON] ?: return@map null
            try {
                gson.fromJson(json, UserProfile::class.java)
            } catch (e: Exception) {
                null
            }
        }

    val isBiometricEnabledFlow: Flow<Boolean> = context.dataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { preferences -> preferences[KEY_BIOMETRIC_ENABLED] ?: false }

    val isLocationSharingEnabledFlow: Flow<Boolean> = context.dataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { preferences -> preferences[KEY_LOCATION_SHARING_ENABLED] ?: true }

    val darkModePreferenceFlow: Flow<String> = context.dataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { preferences -> preferences[KEY_DARK_MODE] ?: "SYSTEM" }

    val isDynamicColorEnabledFlow: Flow<Boolean> = context.dataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { preferences -> preferences[KEY_DYNAMIC_COLOR] ?: false }

    val customBaseUrlFlow: Flow<String?> = context.dataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { preferences -> preferences[KEY_CUSTOM_BASE_URL] }

    val seenSosIdsFlow: Flow<Set<String>> = context.dataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { preferences -> preferences[KEY_SEEN_SOS_IDS] ?: emptySet() }

    suspend fun saveAuthToken(token: String?) {
        context.dataStore.edit { preferences ->
            if (token.isNullOrBlank()) {
                preferences.remove(KEY_AUTH_TOKEN)
            } else {
                preferences[KEY_AUTH_TOKEN] = token
            }
        }
    }

    suspend fun getAuthToken(): String? {
        return context.dataStore.data.first()[KEY_AUTH_TOKEN]
    }

    suspend fun saveCurrentUser(user: UserProfile) {
        context.dataStore.edit { preferences ->
            try {
                preferences[KEY_USER_PROFILE_JSON] = gson.toJson(user)
                if (!user.token.isNullOrBlank()) {
                    preferences[KEY_AUTH_TOKEN] = user.token
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    suspend fun getCurrentUser(): UserProfile? {
        val json = context.dataStore.data.first()[KEY_USER_PROFILE_JSON] ?: return null
        return try {
            gson.fromJson(json, UserProfile::class.java)
        } catch (e: Exception) {
            null
        }
    }

    suspend fun saveFcmToken(token: String) {
        context.dataStore.edit { preferences ->
            preferences[KEY_FCM_TOKEN] = token
        }
    }

    suspend fun getFcmToken(): String? {
        return context.dataStore.data.first()[KEY_FCM_TOKEN]
    }

    suspend fun saveLastKnownLocation(lat: Double, lng: Double) {
        context.dataStore.edit { preferences ->
            preferences[KEY_LAST_LAT] = lat
            preferences[KEY_LAST_LNG] = lng
        }
    }

    suspend fun getLastKnownLocation(): Pair<Double, Double>? {
        val prefs = context.dataStore.data.first()
        val lat = prefs[KEY_LAST_LAT]
        val lng = prefs[KEY_LAST_LNG]
        return if (lat != null && lng != null) Pair(lat, lng) else null
    }

    suspend fun setBiometricEnabled(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[KEY_BIOMETRIC_ENABLED] = enabled
        }
    }

    suspend fun setLocationSharingEnabled(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[KEY_LOCATION_SHARING_ENABLED] = enabled
        }
    }

    suspend fun setDarkModePreference(mode: String) {
        context.dataStore.edit { preferences ->
            preferences[KEY_DARK_MODE] = mode
        }
    }

    suspend fun setDynamicColorEnabled(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[KEY_DYNAMIC_COLOR] = enabled
        }
    }

    suspend fun setCustomBaseUrl(url: String?) {
        context.dataStore.edit { preferences ->
            if (url.isNullOrBlank()) {
                preferences.remove(KEY_CUSTOM_BASE_URL)
            } else {
                preferences[KEY_CUSTOM_BASE_URL] = url.trim()
            }
        }
    }

    private fun seenSosKeyForUser(userId: String?): Preferences.Key<Set<String>> {
        val safeId = userId?.trim()?.takeIf { it.isNotBlank() } ?: "guest"
        return stringSetPreferencesKey("seen_sos_ids_$safeId")
    }

    fun seenSosIdsFlowForUser(userId: String?): Flow<Set<String>> {
        val key = seenSosKeyForUser(userId)
        return context.dataStore.data
            .catch { exception ->
                if (exception is IOException) emit(emptyPreferences()) else throw exception
            }
            .map { preferences -> preferences[key] ?: emptySet() }
    }

    suspend fun markEmergenciesAsSeen(userId: String?, requestIds: Collection<String>) {
        val cleanIds = requestIds.filter { it.isNotBlank() }
        if (cleanIds.isEmpty()) return
        val key = seenSosKeyForUser(userId)
        context.dataStore.edit { preferences ->
            val currentSet = preferences[key] ?: emptySet()
            preferences[key] = currentSet + cleanIds
        }
    }

    suspend fun markEmergencyAsSeen(requestId: String) {
        if (requestId.isBlank()) return
        context.dataStore.edit { preferences ->
            val currentSet = preferences[KEY_SEEN_SOS_IDS] ?: emptySet()
            preferences[KEY_SEEN_SOS_IDS] = currentSet + requestId
        }
    }

    suspend fun isEmergencySeen(requestId: String): Boolean {
        val currentSet = context.dataStore.data.first()[KEY_SEEN_SOS_IDS] ?: emptySet()
        return currentSet.contains(requestId)
    }

    suspend fun clearSession() {
        context.dataStore.edit { preferences ->
            preferences.remove(KEY_AUTH_TOKEN)
            preferences.remove(KEY_USER_PROFILE_JSON)
            preferences.remove(KEY_FCM_TOKEN)
        }
    }

    // =========================================================================
    // Persistent Offline Cache Accessors (Zero-Latency Boot & Basement Resilience)
    // =========================================================================

    suspend fun saveCachedBloodBanks(json: String) {
        context.dataStore.edit { it[KEY_OFFLINE_BLOODBANKS] = json }
    }

    suspend fun getCachedBloodBanks(): String? {
        return context.dataStore.data.first()[KEY_OFFLINE_BLOODBANKS]
    }

    suspend fun saveCachedEmergencies(json: String) {
        context.dataStore.edit { it[KEY_OFFLINE_EMERGENCIES] = json }
    }

    suspend fun getCachedEmergencies(): String? {
        return context.dataStore.data.first()[KEY_OFFLINE_EMERGENCIES]
    }

    suspend fun saveCachedCamps(json: String) {
        context.dataStore.edit { it[KEY_OFFLINE_CAMPS] = json }
    }

    suspend fun getCachedCamps(): String? {
        return context.dataStore.data.first()[KEY_OFFLINE_CAMPS]
    }

    suspend fun saveCachedCities(json: String) {
        context.dataStore.edit { it[KEY_OFFLINE_CITIES] = json }
    }

    suspend fun getCachedCities(): String? {
        return context.dataStore.data.first()[KEY_OFFLINE_CITIES]
    }

    suspend fun saveCachedPlatformStats(json: String) {
        context.dataStore.edit { it[KEY_OFFLINE_PLATFORM_STATS] = json }
    }

    suspend fun getCachedPlatformStats(): String? {
        return context.dataStore.data.first()[KEY_OFFLINE_PLATFORM_STATS]
    }

    suspend fun clearOfflineCache() {
        context.dataStore.edit { preferences ->
            preferences.remove(KEY_OFFLINE_BLOODBANKS)
            preferences.remove(KEY_OFFLINE_EMERGENCIES)
            preferences.remove(KEY_OFFLINE_CAMPS)
            preferences.remove(KEY_OFFLINE_CITIES)
            preferences.remove(KEY_OFFLINE_PLATFORM_STATS)
        }
    }
}
