package com.example.abhijeet.bloodbank.data.repository

import android.content.Context
import com.example.abhijeet.bloodbank.data.model.UserProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

/**
 * Thread-safe persistent session and preferences facade backed by Jetpack DataStore
 */
class DataManager private constructor(context: Context) {

    private val dataStore = LifeShareDataStore.getInstance(context.applicationContext)

    companion object {
        @Volatile
        private var instance: DataManager? = null

        fun getInstance(context: Context): DataManager {
            return instance ?: synchronized(this) {
                instance ?: DataManager(context.applicationContext).also { instance = it }
            }
        }
    }

    val authTokenFlow: Flow<String?> = dataStore.authTokenFlow
    val currentUserFlow: Flow<UserProfile?> = dataStore.currentUserFlow
    val isBiometricEnabledFlow: Flow<Boolean> = dataStore.isBiometricEnabledFlow
    val isLocationSharingEnabledFlow: Flow<Boolean> = dataStore.isLocationSharingEnabledFlow
    val darkModePreferenceFlow: Flow<String> = dataStore.darkModePreferenceFlow

    var authToken: String?
        get() = runBlocking { dataStore.getAuthToken() }
        set(value) = runBlocking { dataStore.saveAuthToken(value) }

    val isLoggedIn: Boolean
        get() = !authToken.isNullOrBlank()

    fun saveCurrentUser(user: UserProfile) {
        runBlocking { dataStore.saveCurrentUser(user) }
    }

    fun getCurrentUser(): UserProfile? {
        return runBlocking { dataStore.getCurrentUser() }
    }

    fun setLastKnownLocation(lat: Double, lng: Double) {
        runBlocking { dataStore.saveLastKnownLocation(lat, lng) }
    }

    fun getLastKnownLocation(): Pair<Double, Double>? {
        return runBlocking { dataStore.getLastKnownLocation() }
    }

    var isBiometricEnabled: Boolean
        get() = runBlocking { dataStore.isBiometricEnabledFlow.first() }
        set(value) = runBlocking { dataStore.setBiometricEnabled(value) }

    var isLocationSharingEnabled: Boolean
        get() = runBlocking { dataStore.isLocationSharingEnabledFlow.first() }
        set(value) = runBlocking { dataStore.setLocationSharingEnabled(value) }

    var darkModePreference: String
        get() = runBlocking { dataStore.darkModePreferenceFlow.first() }
        set(value) = runBlocking { dataStore.setDarkModePreference(value) }

    var fcmToken: String?
        get() = runBlocking { dataStore.getFcmToken() }
        set(value) = runBlocking { if (value != null) dataStore.saveFcmToken(value) }

    fun clearSession() {
        runBlocking { dataStore.clearSession() }
    }

    suspend fun saveCachedBloodBanks(json: String) = dataStore.saveCachedBloodBanks(json)
    suspend fun getCachedBloodBanks(): String? = dataStore.getCachedBloodBanks()
    suspend fun saveCachedEmergencies(json: String) = dataStore.saveCachedEmergencies(json)
    suspend fun getCachedEmergencies(): String? = dataStore.getCachedEmergencies()
    suspend fun saveCachedCamps(json: String) = dataStore.saveCachedCamps(json)
    suspend fun getCachedCamps(): String? = dataStore.getCachedCamps()
    suspend fun saveCachedCities(json: String) = dataStore.saveCachedCities(json)
    suspend fun getCachedCities(): String? = dataStore.getCachedCities()
    suspend fun saveCachedPlatformStats(json: String) = dataStore.saveCachedPlatformStats(json)
    suspend fun getCachedPlatformStats(): String? = dataStore.getCachedPlatformStats()
    suspend fun clearOfflineCache() = dataStore.clearOfflineCache()
}
