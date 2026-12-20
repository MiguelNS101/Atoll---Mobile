package com.example.sync

import androidx.compose.runtime.Immutable
import com.example.core.AtollJson
import com.example.core.CryptoEnvelope
import com.example.core.E2eeMeta
import com.example.core.PairingPayload
import com.example.core.SyncRecord
import com.example.data.local.AtollDatabase
import com.example.sync.adapters.GistAdapter
import java.util.concurrent.atomic.AtomicReference
import javax.crypto.SecretKey
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

enum class SyncStatus {
    IDLE,
    SYNCING,
    SYNCED,
    LOCKED,
    ERROR,
}

@Immutable
data class SyncManagerState(
    val activeDriver: SyncDriverId = SyncDriverId.NONE,
    val driverConfigs: Map<String, Map<String, String>> = emptyMap(),
    val status: SyncStatus = SyncStatus.IDLE,
    val lastSyncAt: Long? = null,
    val lastError: String? = null,
    val lastReport: SyncRunReport? = null,
    val e2eeEnabled: Boolean = false,
    val e2eeUnlocked: Boolean = false,
    val isConfigured: Boolean = false,
    val hasRemoteMeta: Boolean = false,
)

/**
 * Orchestrates BYOB sync drivers, outbox auto-sync debounce, pairing URI import/export,
 * and strictly in-memory E2EE key management (`SecretKey` never touches disk).
 */
class SyncManager(
    private val database: AtollDatabase,
    private val configStorage: SyncConfigStorage,
    private val adapterFactory: SyncAdapterFactory = SyncAdapterFactory(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val autoSyncDebounceMs: Long = AUTO_SYNC_DEBOUNCE_MS,
    private val enableAutoSync: Boolean = true,
    private val onDataSyncedCallback: (() -> Unit)? = null,
) {
    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val syncOperationMutex = Mutex()

    // STRICT SECURITY INVARIANT: Master SecretKey exists EXCLUSIVELY in volatile memory.
    private val secretKeyRef = AtomicReference<SecretKey?>(null)

    private var cachedSettings: StoredSyncSettings = StoredSyncSettings()
    private var unsubscribeRealtime: (() -> Unit)? = null
    private var debounceJob: Job? = null

    private val _state = MutableStateFlow(SyncManagerState())
    val state: StateFlow<SyncManagerState> = _state.asStateFlow()

    init {
        scope.launch {
            configStorage.settings.collect { loaded ->
                cachedSettings = loaded
                syncStateFromSettings(loaded)
                restartRealtimeSubscription(loaded)
            }
        }

        if (enableAutoSync) {
            scope.launch {
                database.syncOutboxDao().observeCount().collect { pendingCount ->
                    if (pendingCount > 0) {
                        scheduleAutoSync()
                    }
                }
            }
        }
    }

    fun getConfigForDriver(driver: SyncDriverId): Map<String, String> =
        cachedSettings.driverConfigs[driver.wireValue].orEmpty()

    suspend fun saveDriverConfig(
        driver: SyncDriverId,
        config: Map<String, String>,
    ): Result<Unit> = withContext(ioDispatcher) {
        runCatching {
            val cleaned = config.mapValues { it.value.trim() }.filterValues { it.isNotEmpty() }
            if (driver != SyncDriverId.NONE) {
                // Validate config upfront using adapterFactory
                adapterFactory.createConfigured(driver, cleaned)
            }
            val updated = configStorage.update { current ->
                val nextConfigs = current.driverConfigs.toMutableMap()
                if (driver != SyncDriverId.NONE) {
                    nextConfigs[driver.wireValue] = cleaned
                }
                current.copy(
                    activeDriver = driver,
                    driverConfigs = nextConfigs,
                )
            }
            cachedSettings = updated
            syncStateFromSettings(updated, clearError = true)
            restartRealtimeSubscription(updated)
        }.onFailure { err ->
            _state.update { it.copy(status = SyncStatus.ERROR, lastError = err.message) }
        }
    }

    suspend fun testCurrentConnection(): ConnectionTestResult = withContext(ioDispatcher) {
        val current = configStorage.load()
        cachedSettings = current
        if (current.activeDriver == SyncDriverId.NONE) {
            return@withContext ConnectionTestResult(
                ok = false,
                latencyMs = 0L,
                message = "Modo Local Apenas ativo. Selecione um provedor primeiro.",
            )
        }
        runCatching {
            val adapter = createActiveAdapter(current)
                ?: return@runCatching ConnectionTestResult(
                    ok = false,
                    latencyMs = 0L,
                    message = "Provedor não configurado.",
                )
            adapter.testConnection()
        }.getOrElse { err ->
            ConnectionTestResult(
                ok = false,
                latencyMs = 0L,
                message = err.message ?: "Erro ao testar conexão.",
            )
        }
    }

    suspend fun syncNow(nowMs: Long = System.currentTimeMillis()): Result<SyncRunReport> =
        withContext(ioDispatcher) {
            syncOperationMutex.withLock {
                val current = configStorage.load()
                cachedSettings = current

                if (current.activeDriver == SyncDriverId.NONE) {
                    return@withLock Result.failure(
                        IllegalStateException("Nenhum provedor de sincronização configurado."),
                    )
                }

                // STRICT LOCK CHECK: never push plaintext when E2EE is enabled and locked
                if (current.e2eeEnabled && secretKeyRef.get() == null) {
                    _state.update {
                        it.copy(
                            status = SyncStatus.LOCKED,
                            e2eeEnabled = true,
                            e2eeUnlocked = false,
                            lastError = "Cofre E2EE bloqueado. Destrave com sua senha mestra antes de sincronizar.",
                        )
                    }
                    return@withLock Result.failure(E2eeKeyRequiredException())
                }

                _state.update { it.copy(status = SyncStatus.SYNCING, lastError = null) }

                runCatching {
                    val adapter = createActiveAdapter(current)
                        ?: throw IllegalStateException("Provedor de sincronização inválido.")

                    // Check if remote backend already enabled E2EE while local hasn't unlocked yet
                    if (!current.e2eeEnabled && secretKeyRef.get() == null) {
                        val remoteMeta = runCatching { adapter.fetchE2eeMeta() }.getOrNull()
                        if (remoteMeta != null) {
                            val lockedSettings = configStorage.update {
                                it.copy(e2eeEnabled = true, e2eeMeta = remoteMeta)
                            }
                            cachedSettings = lockedSettings
                            _state.update {
                                it.copy(
                                    status = SyncStatus.LOCKED,
                                    e2eeEnabled = true,
                                    e2eeUnlocked = false,
                                    hasRemoteMeta = true,
                                    lastError = "Cofre remoto protegido por E2EE. Informe a senha mestra para destravar.",
                                )
                            }
                            throw E2eeKeyRequiredException()
                        }
                    }

                    val engine = buildEngine(adapter, current)
                    val report = engine.syncOnce(nowMs)

                    _state.update {
                        it.copy(
                            status = SyncStatus.SYNCED,
                            lastSyncAt = nowMs,
                            lastReport = report,
                            lastError = null,
                        )
                    }
                    if (report.appliedCount > 0 || report.pushedCount > 0) {
                        onDataSyncedCallback?.invoke()
                    }
                    report
                }.onFailure { err ->
                    val nextStatus = if (err is E2eeKeyRequiredException) {
                        SyncStatus.LOCKED
                    } else {
                        SyncStatus.ERROR
                    }
                    _state.update {
                        it.copy(
                            status = nextStatus,
                            lastError = err.message ?: "Falha durante sincronização.",
                        )
                    }
                }
            }
        }

    suspend fun setupE2ee(
        passphrase: String,
        iterations: Int = CryptoVault.PBKDF2_ITERATIONS,
    ): Result<E2eeMeta> = withContext(ioDispatcher) {
        runCatching {
            require(passphrase.length >= 4) {
                "Use uma senha mestra com pelo menos 4 caracteres."
            }
            val (meta, key) = CryptoVault.createE2eeMeta(
                passphrase = passphrase,
                iterations = iterations,
            )
            secretKeyRef.set(key)

            val updated = configStorage.update { current ->
                current.copy(
                    e2eeEnabled = true,
                    e2eeMeta = meta,
                )
            }
            cachedSettings = updated

            // Publish E2EE metadata to active remote adapter if configured
            val adapter = runCatching { createActiveAdapter(updated) }.getOrNull()
            if (adapter != null) {
                runCatching { adapter.saveE2eeMeta(meta) }
            }

            syncStateFromSettings(updated, clearError = true)
            meta
        }.onFailure { err ->
            _state.update { it.copy(lastError = err.message) }
        }
    }

    suspend fun unlockE2ee(passphrase: String): Result<Unit> = withContext(ioDispatcher) {
        runCatching {
            require(passphrase.isNotEmpty()) { "Informe a senha mestra E2EE." }
            val current = configStorage.load()
            cachedSettings = current

            val meta = current.e2eeMeta
                ?: runCatching { createActiveAdapter(current)?.fetchE2eeMeta() }.getOrNull()
                ?: throw IllegalStateException("Metadados E2EE não encontrados localmente nem no provedor remoto.")

            val key = CryptoVault.unlockE2eeMeta(passphrase, meta)
            secretKeyRef.set(key)

            val updated = if (current.e2eeMeta == null || !current.e2eeEnabled) {
                configStorage.update { it.copy(e2eeEnabled = true, e2eeMeta = meta) }
            } else {
                current
            }
            cachedSettings = updated
            syncStateFromSettings(updated, clearError = true)
        }.onFailure { err ->
            _state.update {
                it.copy(
                    status = if (cachedSettings.e2eeEnabled) SyncStatus.LOCKED else it.status,
                    lastError = err.message ?: "Senha mestra incorreta.",
                )
            }
        }
    }

    fun lockE2ee() {
        secretKeyRef.set(null)
        _state.update { current ->
            current.copy(
                e2eeUnlocked = false,
                status = if (current.e2eeEnabled) SyncStatus.LOCKED else SyncStatus.IDLE,
            )
        }
    }

    suspend fun disableE2ee(): Result<Unit> = withContext(ioDispatcher) {
        runCatching {
            secretKeyRef.set(null)
            val updated = configStorage.update { current ->
                current.copy(e2eeEnabled = false, e2eeMeta = null)
            }
            cachedSettings = updated
            syncStateFromSettings(updated, clearError = true)
        }
    }

    suspend fun getPairingUri(): String? = withContext(ioDispatcher) {
        val current = configStorage.load()
        cachedSettings = current
        if (current.activeDriver == SyncDriverId.NONE) return@withContext null
        val adapter = runCatching { createActiveAdapter(current) }.getOrNull() ?: return@withContext null
        runCatching {
            PairingUriCodec.encodePairingUri(adapter.exportPairingConfig())
        }.getOrNull()
    }

    /**
     * Imports a public `atoll://pair?...` URI, switching the active driver and merging ONLY
     * public config fields without overwriting any locally stored secrets for that driver.
     */
    suspend fun applyPairingUri(uri: String): Result<PairingPayload> = withContext(ioDispatcher) {
        runCatching {
            val payload = PairingUriCodec.decodePairingUri(uri)
            val targetDriver = SyncDriverId.fromPairingDriver(payload.driver)

            val updated = configStorage.update { current ->
                val nextConfigs = current.driverConfigs.toMutableMap()
                val existingDriverConfig = nextConfigs[targetDriver.wireValue].orEmpty().toMutableMap()
                // Overlay only the validated public keys from the pairing URI; preserve local secrets
                for ((k, v) in payload.config) {
                    existingDriverConfig[k] = v
                }
                nextConfigs[targetDriver.wireValue] = existingDriverConfig
                current.copy(
                    activeDriver = targetDriver,
                    driverConfigs = nextConfigs,
                )
            }
            cachedSettings = updated
            syncStateFromSettings(updated, clearError = true)
            restartRealtimeSubscription(updated)
            payload
        }.onFailure { err ->
            _state.update { it.copy(lastError = err.message ?: "URI de pareamento inválida.") }
        }
    }

    suspend fun createPrivateGist(
        token: String,
        filename: String = GistAdapter.DEFAULT_FILENAME,
    ): Result<String> = withContext(ioDispatcher) {
        runCatching {
            val helper = adapterFactory.createGistHelper()
            val gistId = helper.createVaultGist(
                githubToken = token,
                targetFilename = filename.ifBlank { GistAdapter.DEFAULT_FILENAME },
            )
            saveDriverConfig(
                driver = SyncDriverId.GIST,
                config = mapOf(
                    "token" to token.trim(),
                    "gistId" to gistId,
                    "filename" to filename.ifBlank { GistAdapter.DEFAULT_FILENAME },
                ),
            ).getOrThrow()
            gistId
        }.onFailure { err ->
            _state.update { it.copy(status = SyncStatus.ERROR, lastError = err.message) }
        }
    }

    /**
     * Bridge hook for the embedded LAN Server (`LanSyncBridge`): decrypts incoming encrypted
     * records when E2EE is unlocked on this phone, or returns `null` (triggering 423 Locked)
     * when the vault is locked.
     */
    suspend fun decryptIncomingLanRecord(record: SyncRecord): String? {
        if (!record.encrypted) return record.payload
        val key = secretKeyRef.get() ?: return null
        val envelope = runCatching {
            AtollJson.decodeFromString(CryptoEnvelope.serializer(), record.payload)
        }.getOrNull() ?: return null
        return runCatching {
            CryptoVault.decryptJsonPayload(envelope, key)
        }.getOrNull()
    }

    /**
     * Prepares an outgoing local mutation record for real-time LAN WebSocket broadcast:
     * - If E2EE is disabled, returns the record in plaintext.
     * - If E2EE is enabled and unlocked in memory, encrypts the payload with AES-256-GCM.
     * - If E2EE is enabled but locked, returns `null` so plaintext is never broadcast.
     */
    suspend fun encodeOutgoingRecord(record: SyncRecord): SyncRecord? {
        if (!cachedSettings.e2eeEnabled) return record
        val key = secretKeyRef.get() ?: return null
        return runCatching {
            val envelope = CryptoVault.encryptJsonPayload(record.payload, key)
            record.copy(
                encrypted = true,
                payload = AtollJson.encodeToString(CryptoEnvelope.serializer(), envelope),
            )
        }.getOrNull()
    }

    fun shutdown() {
        debounceJob?.cancel()
        unsubscribeRealtime?.invoke()
        unsubscribeRealtime = null
        secretKeyRef.set(null)
    }

    private fun scheduleAutoSync() {
        val snapshot = _state.value
        if (!snapshot.isConfigured) return
        if (snapshot.e2eeEnabled && !snapshot.e2eeUnlocked) {
            _state.update { it.copy(status = SyncStatus.LOCKED) }
            return
        }
        debounceJob?.cancel()
        debounceJob = scope.launch {
            delay(autoSyncDebounceMs)
            syncNow()
        }
    }

    private suspend fun createActiveAdapter(settings: StoredSyncSettings): SyncAdapter? {
        if (settings.activeDriver == SyncDriverId.NONE) return null
        val cfg = settings.driverConfigs[settings.activeDriver.wireValue].orEmpty()
        return adapterFactory.createConfigured(settings.activeDriver, cfg)
    }

    private fun buildEngine(
        adapter: SyncAdapter,
        settings: StoredSyncSettings,
    ): SyncEngine = SyncEngine(
        database = database,
        adapter = adapter,
        secretKeyProvider = { secretKeyRef.get() },
        requireEncryptionProvider = { settings.e2eeEnabled },
        onE2eeMetaRecord = { meta ->
            val updated = configStorage.update { it.copy(e2eeEnabled = true, e2eeMeta = meta) }
            cachedSettings = updated
            syncStateFromSettings(updated)
        },
    )

    private fun syncStateFromSettings(
        settings: StoredSyncSettings,
        clearError: Boolean = false,
    ) {
        val unlocked = secretKeyRef.get() != null
        val activeConfig = settings.driverConfigs[settings.activeDriver.wireValue].orEmpty()
        val configured = settings.activeDriver != SyncDriverId.NONE && activeConfig.isNotEmpty()
        val nextStatus = when {
            settings.e2eeEnabled && !unlocked -> SyncStatus.LOCKED
            clearError -> SyncStatus.IDLE
            _state.value.status == SyncStatus.LOCKED && (!settings.e2eeEnabled || unlocked) -> SyncStatus.IDLE
            else -> _state.value.status
        }
        _state.update { prev ->
            prev.copy(
                activeDriver = settings.activeDriver,
                driverConfigs = settings.driverConfigs,
                status = nextStatus,
                e2eeEnabled = settings.e2eeEnabled,
                e2eeUnlocked = unlocked,
                isConfigured = configured,
                hasRemoteMeta = settings.e2eeMeta != null,
                lastError = if (clearError) null else prev.lastError,
            )
        }
    }

    private fun restartRealtimeSubscription(settings: StoredSyncSettings) {
        unsubscribeRealtime?.invoke()
        unsubscribeRealtime = null
        if (!enableAutoSync || settings.activeDriver == SyncDriverId.NONE) return
        if (settings.e2eeEnabled && secretKeyRef.get() == null) return

        scope.launch {
            val adapter = runCatching { createActiveAdapter(settings) }.getOrNull() ?: return@launch
            val engine = buildEngine(adapter, settings)
            unsubscribeRealtime = adapter.subscribe { records ->
                if (records.isNotEmpty()) {
                    scope.launch {
                        runCatching {
                            val report = engine.applyRemoteRecords(records)
                            if (report.appliedCount > 0) {
                                onDataSyncedCallback?.invoke()
                            }
                        }
                    }
                }
            }
        }
    }

    companion object {
        const val AUTO_SYNC_DEBOUNCE_MS: Long = 2_500L
    }
}
