package com.example.abhijeet.bloodbank.data.repository

import android.content.Context
import com.example.abhijeet.bloodbank.data.model.UserProfile
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Thread-safe, non-blocking persistent session and preferences facade backed by Jetpack DataStore.
 *
 * Uses an in-memory snapshot hydrated asynchronously on [Dispatchers.IO] and kept in sync
 * with DataStore [Flow]s so UI callers never block the main thread with `runBlocking`.
 */
class DataManager private constructor(context: Context) {

    private val dataStore = LifeShareDataStore.getInstance(context.applicationContext)
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val initialized = CompletableDeferred<Unit>()

    private val _authToken = MutableStateFlow<String?>(null)
    private val _currentUser = MutableStateFlow<UserProfile?>(null)
    private val _isBiometricEnabled = MutableStateFlow(false)
    private val _isLocationSharingEnabled = MutableStateFlow(true)
    private val _darkModePreference = MutableStateFlow("SYSTEM")
    private val _isDynamicColorEnabled = MutableStateFlow(false)

    @Volatile
    private var cachedFcmToken: String? = null

    @Volatile
    private var cachedLastLocation: Pair<Double, Double>? = null

    companion object {
        @Volatile
        private var instance: DataManager? = null

        fun getInstance(context: Context): DataManager {
            return instance ?: synchronized(this) {
                instance ?: DataManager(context.applicationContext).also { instance = it }
            }
        }
    }

    init {
        ioScope.launch {
            try {
                _authToken.value = dataStore.getAuthToken()
                _currentUser.value = dataStore.getCurrentUser()
                _isBiometricEnabled.value = dataStore.isBiometricEnabledFlow.first()
                _isLocationSharingEnabled.value = dataStore.isLocationSharingEnabledFlow.first()
                _darkModePreference.value = dataStore.darkModePreferenceFlow.first()
                _isDynamicColorEnabled.value = dataStore.isDynamicColorEnabledFlow.first()
                cachedFcmToken = dataStore.getFcmToken()
                cachedLastLocation = dataStore.getLastKnownLocation()
            } finally {
                initialized.complete(Unit)
            }
        }

        ioScope.launch { dataStore.authTokenFlow.collect { _authToken.value = it } }
        ioScope.launch { dataStore.currentUserFlow.collect { _currentUser.value = it } }
        ioScope.launch { dataStore.isBiometricEnabledFlow.collect { _isBiometricEnabled.value = it } }
        ioScope.launch { dataStore.isLocationSharingEnabledFlow.collect { _isLocationSharingEnabled.value = it } }
        ioScope.launch { dataStore.darkModePreferenceFlow.collect { _darkModePreference.value = it } }
        ioScope.launch { dataStore.isDynamicColorEnabledFlow.collect { _isDynamicColorEnabled.value = it } }
    }

    /**
     * Suspends until the initial DataStore snapshot has been hydrated into memory.
     * Safe to call from `LaunchedEffect` / splash startup before reading [isLoggedIn].
     */
    suspend fun awaitInitialized() {
        initialized.await()
    }

    val authTokenFlow: Flow<String?> = dataStore.authTokenFlow
    val currentUserFlow: Flow<UserProfile?> = dataStore.currentUserFlow
    val isBiometricEnabledFlow: Flow<Boolean> = dataStore.isBiometricEnabledFlow
    val isLocationSharingEnabledFlow: Flow<Boolean> = dataStore.isLocationSharingEnabledFlow
    val darkModePreferenceFlow: Flow<String> = dataStore.darkModePreferenceFlow
    val isDynamicColorEnabledFlow: Flow<Boolean> = dataStore.isDynamicColorEnabledFlow

    var authToken: String?
        get() = _authToken.value
        set(value) {
            _authToken.value = value
            ioScope.launch { dataStore.saveAuthToken(value) }
        }

    val isLoggedIn: Boolean
        get() = !_authToken.value.isNullOrBlank()

    fun saveCurrentUser(user: UserProfile) {
        _currentUser.value = user
        if (!user.token.isNullOrBlank()) {
            _authToken.value = user.token
        }
        ioScope.launch { dataStore.saveCurrentUser(user) }
    }

    suspend fun saveCurrentUserAsync(user: UserProfile) {
        _currentUser.value = user
        if (!user.token.isNullOrBlank()) {
            _authToken.value = user.token
        }
        dataStore.saveCurrentUser(user)
    }

    fun getCurrentUser(): UserProfile? = _currentUser.value

    suspend fun getCurrentUserAsync(): UserProfile? {
        awaitInitialized()
        return _currentUser.value
    }

    fun setLastKnownLocation(lat: Double, lng: Double) {
        cachedLastLocation = Pair(lat, lng)
        ioScope.launch { dataStore.saveLastKnownLocation(lat, lng) }
    }

    fun getLastKnownLocation(): Pair<Double, Double>? = cachedLastLocation

    var isBiometricEnabled: Boolean
        get() = _isBiometricEnabled.value
        set(value) {
            _isBiometricEnabled.value = value
            ioScope.launch { dataStore.setBiometricEnabled(value) }
        }

    var isLocationSharingEnabled: Boolean
        get() = _isLocationSharingEnabled.value
        set(value) {
            _isLocationSharingEnabled.value = value
            ioScope.launch { dataStore.setLocationSharingEnabled(value) }
        }

    var darkModePreference: String
        get() = _darkModePreference.value
        set(value) {
            _darkModePreference.value = value
            ioScope.launch { dataStore.setDarkModePreference(value) }
        }

    var isDynamicColorEnabled: Boolean
        get() = _isDynamicColorEnabled.value
        set(value) {
            _isDynamicColorEnabled.value = value
            ioScope.launch { dataStore.setDynamicColorEnabled(value) }
        }

    var fcmToken: String?
        get() = cachedFcmToken
        set(value) {
            cachedFcmToken = value
            if (value != null) {
                ioScope.launch { dataStore.saveFcmToken(value) }
            }
        }

    fun clearSession() {
        _authToken.value = null
        _currentUser.value = null
        cachedFcmToken = null
        ioScope.launch { dataStore.clearSession() }
    }

    suspend fun clearSessionAsync() {
        _authToken.value = null
        _currentUser.value = null
        cachedFcmToken = null
        dataStore.clearSession()
    }

    fun seenSosIdsFlowForUser(userId: String?): Flow<Set<String>> = dataStore.seenSosIdsFlowForUser(userId)

    suspend fun markEmergenciesAsSeen(userId: String?, requestIds: Collection<String>) {
        dataStore.markEmergenciesAsSeen(userId, requestIds)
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
