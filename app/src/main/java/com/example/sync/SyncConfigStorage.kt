package com.example.sync

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.core.AtollJson
import com.example.core.E2eeMeta
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable

private val Context.atollSyncDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "atoll_sync_settings",
)

@Serializable
data class StoredSyncSettings(
    val activeDriver: SyncDriverId = SyncDriverId.NONE,
    val driverConfigs: Map<String, Map<String, String>> = emptyMap(),
    val e2eeEnabled: Boolean = false,
    val e2eeMeta: E2eeMeta? = null,
)

/**
 * Persists BYOB sync configuration and public E2EE KDF metadata in DataStore.
 * Strictly strips any master E2EE passphrase keys before writing so the passphrase NEVER hits disk.
 */
class SyncConfigStorage(
    private val dataStore: DataStore<Preferences>,
) {
    private val safePrefs: Flow<Preferences> = dataStore.data.catch { err ->
        if (err is IOException) emit(emptyPreferences()) else throw err
    }

    val settings: Flow<StoredSyncSettings> = safePrefs
        .map { prefs ->
            val raw = prefs[KEY_SYNC_SETTINGS_JSON]
            if (raw.isNullOrBlank()) {
                StoredSyncSettings()
            } else {
                runCatching {
                    AtollJson.decodeFromString(StoredSyncSettings.serializer(), raw)
                }.getOrDefault(StoredSyncSettings())
            }
        }
        .distinctUntilChanged()

    suspend fun load(): StoredSyncSettings = settings.first()

    suspend fun readRawStoredJson(): String? = safePrefs.first()[KEY_SYNC_SETTINGS_JSON]

    suspend fun save(settings: StoredSyncSettings) {
        val sanitized = settings.copy(
            driverConfigs = settings.driverConfigs.mapValues { (_, driverMap) ->
                driverMap.filterKeys { key -> !isForbiddenDiskKey(key) }
            },
        )
        val encoded = AtollJson.encodeToString(StoredSyncSettings.serializer(), sanitized)
        dataStore.edit { prefs ->
            prefs[KEY_SYNC_SETTINGS_JSON] = encoded
        }
    }

    suspend fun update(transform: (StoredSyncSettings) -> StoredSyncSettings): StoredSyncSettings {
        var result = StoredSyncSettings()
        dataStore.edit { prefs ->
            val current = prefs[KEY_SYNC_SETTINGS_JSON]?.let { raw ->
                runCatching {
                    AtollJson.decodeFromString(StoredSyncSettings.serializer(), raw)
                }.getOrNull()
            } ?: StoredSyncSettings()

            val next = transform(current)
            val sanitized = next.copy(
                driverConfigs = next.driverConfigs.mapValues { (_, driverMap) ->
                    driverMap.filterKeys { key -> !isForbiddenDiskKey(key) }
                },
            )
            result = sanitized
            prefs[KEY_SYNC_SETTINGS_JSON] = AtollJson.encodeToString(
                StoredSyncSettings.serializer(),
                sanitized,
            )
        }
        return result
    }

    private fun isForbiddenDiskKey(key: String): Boolean {
        val lower = key.trim().lowercase()
        return lower == "passphrase" ||
            lower == "e2eepassphrase" ||
            lower == "e2ee_passphrase" ||
            lower == "masterkey" ||
            lower == "master_key" ||
            lower == "masterpassphrase" ||
            lower == "encryptionkey"
    }

    companion object {
        private val KEY_SYNC_SETTINGS_JSON = stringPreferencesKey("sync_settings_v2_json")

        fun create(context: Context): SyncConfigStorage =
            SyncConfigStorage(context.applicationContext.atollSyncDataStore)
    }
}
