package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.BuildConfig
import com.example.core.generateUuidV7
import com.example.ui.theme.ThemeRegistry
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private val Context.atollSettingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "atoll_local_settings",
)

/**
 * Local offline-first preferences wrapper backed by Jetpack DataStore Preferences.
 */
class LocalSettingsRepository(
    private val dataStore: DataStore<Preferences>,
    private val deviceIdGenerator: () -> String = { "android-${generateUuidV7()}" },
) {
    private val deviceIdMutex = Mutex()

    private val safePreferences: Flow<Preferences> = dataStore.data.catch { exception ->
        if (exception is IOException) {
            emit(emptyPreferences())
        } else {
            throw exception
        }
    }

    val selectedThemeId: Flow<String> = safePreferences
        .map { prefs -> prefs[KEY_SELECTED_THEME_ID] ?: ThemeRegistry.DEFAULT_THEME_ID }
        .distinctUntilChanged()

    val onboardingCompleted: Flow<Boolean> = safePreferences
        .map { prefs -> prefs[KEY_ONBOARDING_COMPLETED] ?: false }
        .distinctUntilChanged()

    /**
     * Emits the persisted unique device identifier, generating and saving one on first read.
     */
    val deviceId: Flow<String> = safePreferences
        .map { prefs -> prefs[KEY_DEVICE_ID]?.takeIf { it.isNotBlank() } }
        .onEach { existing ->
            if (existing == null) {
                ensureDeviceId()
            }
        }
        .filterNotNull()
        .distinctUntilChanged()

    val lastUsedIslandId: Flow<String?> = safePreferences
        .map { prefs -> prefs[KEY_LAST_USED_ISLAND_ID]?.takeIf { it.isNotBlank() } }
        .distinctUntilChanged()

    val lanPin: Flow<String> = safePreferences
        .map { prefs -> prefs[KEY_LAN_PIN]?.trim().orEmpty() }
        .distinctUntilChanged()

    val lanPreferredPort: Flow<Int> = safePreferences
        .map { prefs ->
            val raw = prefs[KEY_LAN_PREFERRED_PORT] ?: DEFAULT_LAN_PORT
            if (raw in MIN_LAN_PORT..MAX_LAN_PORT) raw else DEFAULT_LAN_PORT
        }
        .distinctUntilChanged()

    val lanE2eeMetaJson: Flow<String?> = safePreferences
        .map { prefs -> prefs[KEY_LAN_E2EE_META_JSON]?.takeIf { it.isNotBlank() } }
        .distinctUntilChanged()

    val islandsViewMode: Flow<String> = safePreferences
        .map { prefs ->
            when (prefs[KEY_ISLANDS_VIEW_MODE]) {
                ISLANDS_VIEW_GRID -> ISLANDS_VIEW_GRID
                else -> ISLANDS_VIEW_LIST
            }
        }
        .distinctUntilChanged()

    val updateGithubRepo: Flow<String> = safePreferences
        .map { prefs ->
            prefs[KEY_UPDATE_GITHUB_REPO]
                ?.takeIf { it.isNotBlank() && !it.contains("SEU_USUARIO", ignoreCase = true) }
                ?: BuildConfig.GITHUB_REPO
        }
        .distinctUntilChanged()

    val lastUpdateCheckAt: Flow<Long> = safePreferences
        .map { prefs -> prefs[KEY_LAST_UPDATE_CHECK_AT] ?: 0L }
        .distinctUntilChanged()

    val ignoredUpdateVersion: Flow<String> = safePreferences
        .map { prefs -> prefs[KEY_IGNORED_UPDATE_VERSION]?.trim().orEmpty() }
        .distinctUntilChanged()

    suspend fun setSelectedThemeId(themeId: String) {
        dataStore.edit { prefs ->
            prefs[KEY_SELECTED_THEME_ID] = themeId
        }
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_ONBOARDING_COMPLETED] = completed
        }
    }

    suspend fun setLastUsedIslandId(islandId: String) {
        dataStore.edit { prefs ->
            prefs[KEY_LAST_USED_ISLAND_ID] = islandId
        }
    }

    suspend fun setLanPin(pin: String) {
        val cleaned = pin.trim()
        dataStore.edit { prefs ->
            if (cleaned.isEmpty()) {
                prefs.remove(KEY_LAN_PIN)
            } else {
                prefs[KEY_LAN_PIN] = cleaned
            }
        }
    }

    suspend fun setLanPreferredPort(port: Int) {
        val validPort = port.coerceIn(MIN_LAN_PORT, MAX_LAN_PORT)
        dataStore.edit { prefs ->
            prefs[KEY_LAN_PREFERRED_PORT] = validPort
        }
    }

    suspend fun setLanE2eeMetaJson(metaJson: String?) {
        val cleaned = metaJson?.trim()
        dataStore.edit { prefs ->
            if (cleaned.isNullOrEmpty()) {
                prefs.remove(KEY_LAN_E2EE_META_JSON)
            } else {
                prefs[KEY_LAN_E2EE_META_JSON] = cleaned
            }
        }
    }

    suspend fun setIslandsViewMode(mode: String) {
        val safeMode = if (mode == ISLANDS_VIEW_GRID) ISLANDS_VIEW_GRID else ISLANDS_VIEW_LIST
        dataStore.edit { prefs ->
            prefs[KEY_ISLANDS_VIEW_MODE] = safeMode
        }
    }

    suspend fun setUpdateGithubRepo(repo: String) {
        val cleaned = repo.trim()
        dataStore.edit { prefs ->
            if (cleaned.isEmpty()) {
                prefs.remove(KEY_UPDATE_GITHUB_REPO)
            } else {
                prefs[KEY_UPDATE_GITHUB_REPO] = cleaned
            }
        }
    }

    suspend fun setLastUpdateCheckAt(timestampMs: Long) {
        dataStore.edit { prefs ->
            prefs[KEY_LAST_UPDATE_CHECK_AT] = timestampMs.coerceAtLeast(0L)
        }
    }

    suspend fun setIgnoredUpdateVersion(version: String) {
        val cleaned = version.trim()
        dataStore.edit { prefs ->
            if (cleaned.isEmpty()) {
                prefs.remove(KEY_IGNORED_UPDATE_VERSION)
            } else {
                prefs[KEY_IGNORED_UPDATE_VERSION] = cleaned
            }
        }
    }

    suspend fun ensureDeviceId(): String = deviceIdMutex.withLock {
        val current = safePreferences.first()[KEY_DEVICE_ID]
        if (!current.isNullOrBlank()) {
            return current
        }
        var resolved = ""
        dataStore.edit { prefs ->
            val existing = prefs[KEY_DEVICE_ID]
            resolved = if (!existing.isNullOrBlank()) {
                existing
            } else {
                deviceIdGenerator().also { prefs[KEY_DEVICE_ID] = it }
            }
        }
        return resolved
    }

    companion object {
        const val DEFAULT_LAN_PORT = 8080
        const val MIN_LAN_PORT = 8080
        const val MAX_LAN_PORT = 8099
        const val ISLANDS_VIEW_LIST = "list"
        const val ISLANDS_VIEW_GRID = "grid"

        private val KEY_SELECTED_THEME_ID = stringPreferencesKey("selected_theme_id")
        private val KEY_ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        private val KEY_DEVICE_ID = stringPreferencesKey("device_id")
        private val KEY_LAST_USED_ISLAND_ID = stringPreferencesKey("last_used_island_id")
        private val KEY_LAN_PIN = stringPreferencesKey("lan_pin")
        private val KEY_LAN_PREFERRED_PORT = intPreferencesKey("lan_preferred_port")
        private val KEY_LAN_E2EE_META_JSON = stringPreferencesKey("lan_e2ee_meta_json")
        private val KEY_ISLANDS_VIEW_MODE = stringPreferencesKey("islands_view_mode")
        private val KEY_UPDATE_GITHUB_REPO = stringPreferencesKey("update_github_repo")
        private val KEY_LAST_UPDATE_CHECK_AT = longPreferencesKey("last_update_check_at")
        private val KEY_IGNORED_UPDATE_VERSION = stringPreferencesKey("ignored_update_version")

        fun create(context: Context): LocalSettingsRepository =
            LocalSettingsRepository(context.applicationContext.atollSettingsDataStore)
    }
}
