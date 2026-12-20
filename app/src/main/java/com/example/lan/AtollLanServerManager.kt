package com.example.lan

import android.content.Context
import android.os.Build
import com.example.core.AtollJson
import com.example.core.Bookmark
import com.example.core.Island
import com.example.core.IslandTab
import com.example.core.SyncEntityType
import com.example.core.SyncRecord
import com.example.core.SyncRecordEntityType
import com.example.data.local.AtollDatabase
import com.example.data.local.LocalSettingsRepository
import com.example.data.local.toDomain
import com.example.data.repository.OutboxEntityRef
import com.example.ui.theme.AtollThemePack
import com.example.ui.theme.ThemeRegistry
import io.ktor.server.cio.CIO
import io.ktor.server.cio.CIOApplicationEngine
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Manages the lifecycle of the embedded Ktor CIO LAN server, keeping live reactive references
 * to the configured PIN, active theme pack, device IPv4 interfaces, and connected WS clients.
 */
class AtollLanServerManager(
    context: Context,
    private val localSettings: LocalSettingsRepository,
    private val themeRegistry: ThemeRegistry,
    private val fileStorage: FileTransferStorage,
    private val syncBridge: LanSyncBridge,
    private val database: AtollDatabase? = null,
    private val recordEncoder: (suspend (SyncRecord) -> SyncRecord?)? = null,
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lifecycleMutex = Mutex()
    private val wsHub = LanWebSocketHub()

    private val availableThemes: List<AtollThemePack> by lazy {
        themeRegistry.loadThemes(appContext)
    }

    private val currentPin = AtomicReference("")
    private val currentTheme = AtomicReference(themeRegistry.resolveTheme(availableThemes, null))

    private val cachedIndexHtml: String by lazy {
        runCatching {
            appContext.assets.open(WEB_INDEX_ASSET_PATH).bufferedReader().use { it.readText() }
        }.getOrElse {
            FALLBACK_INDEX_HTML
        }
    }

    private var server: EmbeddedServer<CIOApplicationEngine, CIOApplicationEngine.Configuration>? = null

    private val _state = MutableStateFlow(
        LanServerState(
            isRunning = false,
            port = null,
            addresses = NetworkIpResolver.resolveAddresses(),
            pinEnabled = false,
            connectedClients = 0,
            activeThemeId = ThemeRegistry.DEFAULT_THEME_ID,
            lastError = null,
        ),
    )
    val state: StateFlow<LanServerState> = _state.asStateFlow()

    init {
        scope.launch {
            localSettings.lanPin.collect { pin ->
                val cleaned = pin.trim()
                currentPin.set(cleaned)
                _state.update { it.copy(pinEnabled = cleaned.isNotEmpty()) }
            }
        }
        scope.launch {
            localSettings.selectedThemeId.collect { themeId ->
                val resolved = themeRegistry.resolveTheme(availableThemes, themeId)
                currentTheme.set(resolved)
                _state.update { it.copy(activeThemeId = resolved.id) }
            }
        }
        scope.launch {
            wsHub.connectedClients.collect { count ->
                _state.update { it.copy(connectedClients = count) }
            }
        }
    }

    suspend fun start(): Result<LanServerState> = lifecycleMutex.withLock {
        if (server != null && _state.value.isRunning) {
            val refreshed = NetworkIpResolver.resolveAddresses()
            _state.update { it.copy(addresses = refreshed, lastError = null) }
            return Result.success(_state.value)
        }

        return runCatching {
            val preferredPort = localSettings.lanPreferredPort.first()
            val pin = localSettings.lanPin.first().trim()
            val themeId = localSettings.selectedThemeId.first()
            val resolvedTheme = themeRegistry.resolveTheme(availableThemes, themeId)
            currentPin.set(pin)
            currentTheme.set(resolvedTheme)

            val chosenPort = withContext(Dispatchers.IO) {
                PortSelector.findAvailablePort(preferredPort = preferredPort)
            }
            val addresses = withContext(Dispatchers.IO) {
                NetworkIpResolver.resolveAddresses()
            }

            val deps = LanServerDependencies(
                deviceName = resolveDeviceDisplayName(),
                deviceIdProvider = { localSettings.ensureDeviceId() },
                pinProvider = { currentPin.get() },
                themeProvider = { currentTheme.get() },
                indexHtmlProvider = { cachedIndexHtml },
                fileStorage = fileStorage,
                syncBridge = syncBridge,
                wsHub = wsHub,
            )

            val engine = embeddedServer(
                factory = CIO,
                port = chosenPort,
                host = "0.0.0.0",
            ) {
                configureAtollLanServer(deps)
            }

            withContext(Dispatchers.IO) {
                engine.start(wait = false)
            }

            server = engine
            val runningState = LanServerState(
                isRunning = true,
                port = chosenPort,
                addresses = addresses,
                pinEnabled = pin.isNotEmpty(),
                connectedClients = wsHub.connectedClients.value,
                activeThemeId = resolvedTheme.id,
                lastError = null,
            )
            _state.value = runningState
            runningState
        }.onFailure { error ->
            server = null
            _state.update {
                it.copy(
                    isRunning = false,
                    port = null,
                    lastError = error.message ?: "Falha ao iniciar o servidor LAN.",
                )
            }
        }
    }

    suspend fun stop() = lifecycleMutex.withLock {
        val currentServer = server
        server = null
        runCatching { wsHub.closeAll() }
        if (currentServer != null) {
            withContext(Dispatchers.IO) {
                runCatching { currentServer.stop(gracePeriodMillis = 300, timeoutMillis = 1_000) }
            }
        }
        _state.update {
            it.copy(
                isRunning = false,
                port = null,
                connectedClients = 0,
                addresses = NetworkIpResolver.resolveAddresses(),
                lastError = null,
            )
        }
    }

    suspend fun refreshAddresses() {
        val refreshed = withContext(Dispatchers.IO) {
            NetworkIpResolver.resolveAddresses()
        }
        _state.update { it.copy(addresses = refreshed) }
    }

    suspend fun updatePin(pin: String) {
        val cleaned = pin.trim()
        currentPin.set(cleaned)
        localSettings.setLanPin(cleaned)
        _state.update { it.copy(pinEnabled = cleaned.isNotEmpty()) }
    }

    suspend fun broadcastDelta(records: List<SyncRecord>) {
        if (!_state.value.isRunning || records.isEmpty()) return
        wsHub.broadcastDelta(records)
    }

    /**
     * Automatically builds `SyncRecord`s for local phone mutations (Share Targets, Islands,
     * Bookmarks, Reorder, Deletes), encrypts via `recordEncoder` if E2EE is enabled/unlocked,
     * and pushes them live to all WebSocket `/api/v2/ws` PC clients.
     */
    fun broadcastLocalMutations(refs: List<OutboxEntityRef>) {
        if (!_state.value.isRunning || refs.isEmpty()) return
        val db = database ?: return

        scope.launch {
            runCatching {
                val uniqueRefs = LinkedHashSet(refs)
                val records = mutableListOf<SyncRecord>()

                for (ref in uniqueRefs) {
                    val plainRecord = when (ref.entityType) {
                        SyncEntityType.ISLAND -> {
                            val entity = db.islandDao().getIslandById(ref.entityId) ?: continue
                            val domain = entity.toDomain()
                            SyncRecord(
                                id = domain.id,
                                entityType = SyncRecordEntityType.ISLAND,
                                updatedAt = domain.updatedAt,
                                deletedAt = domain.deletedAt,
                                encrypted = false,
                                payload = AtollJson.encodeToString(Island.serializer(), domain),
                            )
                        }

                        SyncEntityType.ISLAND_TAB -> {
                            val entity = db.islandDao().getTabById(ref.entityId) ?: continue
                            val domain = entity.toDomain()
                            SyncRecord(
                                id = domain.id,
                                entityType = SyncRecordEntityType.ISLAND_TAB,
                                updatedAt = domain.updatedAt,
                                deletedAt = domain.deletedAt,
                                encrypted = false,
                                payload = AtollJson.encodeToString(IslandTab.serializer(), domain),
                            )
                        }

                        SyncEntityType.BOOKMARK -> {
                            val entity = db.bookmarkDao().getById(ref.entityId) ?: continue
                            val domain = entity.toDomain()
                            SyncRecord(
                                id = domain.id,
                                entityType = SyncRecordEntityType.BOOKMARK,
                                updatedAt = domain.updatedAt,
                                deletedAt = domain.deletedAt,
                                encrypted = false,
                                payload = AtollJson.encodeToString(Bookmark.serializer(), domain),
                            )
                        }
                    }

                    val encoded = if (recordEncoder != null) {
                        recordEncoder.invoke(plainRecord)
                    } else {
                        plainRecord
                    }
                    if (encoded != null) {
                        records += encoded
                    }
                }

                if (records.isNotEmpty() && _state.value.isRunning) {
                    wsHub.broadcastDelta(records)
                }
            }
        }
    }

    suspend fun notifyFilesChanged() {
        if (!_state.value.isRunning) return
        wsHub.broadcastFilesChanged()
    }

    private fun resolveDeviceDisplayName(): String {
        val manufacturer = Build.MANUFACTURER.orEmpty().trim()
        val model = Build.MODEL.orEmpty().trim()
        val combined = when {
            model.isEmpty() -> "Atoll Android"
            manufacturer.isEmpty() -> model
            model.startsWith(manufacturer, ignoreCase = true) -> model
            else -> "$manufacturer $model"
        }
        return combined.ifBlank { "Atoll Android" }
    }

    companion object {
        private const val WEB_INDEX_ASSET_PATH = "web/index.html"
        private const val FALLBACK_INDEX_HTML =
            "<!doctype html><html><head><meta charset=\"utf-8\"><title>Atoll LAN</title>" +
                "<link rel=\"stylesheet\" href=\"/api/v2/theme.css\"></head>" +
                "<body><h1>Atoll LAN Server</h1></body></html>"
    }
}
