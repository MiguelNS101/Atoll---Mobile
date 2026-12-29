package com.example.ui.islands

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.core.Island
import com.example.core.IslandStatus
import com.example.core.IslandTab
import com.example.core.IslandsTransfer
import com.example.data.local.LocalSettingsRepository
import com.example.data.repository.AddTabStatus
import com.example.data.repository.IslandBookmarkBridgeUseCases
import com.example.data.repository.IslandsUseCases
import com.example.data.repository.MaintenanceUseCases
import com.example.data.repository.OutboxRepository
import com.example.data.repository.PromoteAfterAction
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class IslandWithTabs(
    val island: Island,
    val tabs: List<IslandTab>,
)

data class IslandsUiState(
    val islands: List<IslandWithTabs> = emptyList(),
    val expandedIslandIds: Set<String> = emptySet(),
    val focusedIslandId: String? = null,
    val viewMode: String = LocalSettingsRepository.ISLANDS_VIEW_LIST,
    val isBusy: Boolean = false,
    val statusMessage: String? = null,
) {
    val totalTabs: Int get() = islands.sumOf { it.tabs.size }
}

class IslandsViewModel(
    private val outboxRepository: OutboxRepository,
    private val localSettings: LocalSettingsRepository,
    private val islandsUseCases: IslandsUseCases,
    private val bridgeUseCases: IslandBookmarkBridgeUseCases,
    private val maintenanceUseCases: MaintenanceUseCases,
) : ViewModel() {

    private val expandedIslandIds = MutableStateFlow<Set<String>>(emptySet())
    private val focusedIslandId = MutableStateFlow<String?>(null)
    private val isBusy = MutableStateFlow(false)
    private val statusMessage = MutableStateFlow<String?>(null)

    private val currentDeviceId: StateFlow<String> = localSettings.deviceId.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = "android",
    )

    private val combinedIslands = combine(
        outboxRepository.observeActiveIslands(),
        outboxRepository.observeAllActiveTabs(),
    ) { islands, tabs ->
        val tabsByIsland = tabs
            .groupBy { it.islandId }
            .mapValues { (_, list) -> list.sortedBy { it.sortOrder } }

        islands
            .sortedWith(
                compareByDescending<Island> { it.isPinned }
                    .thenBy { if (it.status == IslandStatus.ACTIVE) 0 else 1 }
                    .thenBy { it.sortOrder }
                    .thenBy { it.createdAt },
            )
            .map { island ->
                IslandWithTabs(
                    island = island,
                    tabs = tabsByIsland[island.id].orEmpty(),
                )
            }
    }

    private val viewPrefsState = combine(
        localSettings.islandsViewMode,
        isBusy,
        statusMessage,
    ) { viewMode, busy, status ->
        Triple(viewMode, busy, status)
    }

    val uiState: StateFlow<IslandsUiState> = combine(
        combinedIslands,
        expandedIslandIds,
        focusedIslandId,
        viewPrefsState,
    ) { islands, expanded, focused, (viewMode, busy, status) ->
        IslandsUiState(
            islands = islands,
            expandedIslandIds = expanded,
            focusedIslandId = focused,
            viewMode = viewMode,
            isBusy = busy,
            statusMessage = status,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = IslandsUiState(),
    )

    fun toggleExpand(islandId: String) {
        expandedIslandIds.update { current ->
            if (islandId in current) current - islandId else current + islandId
        }
        if (focusedIslandId.value == islandId) {
            focusedIslandId.value = null
        }
    }

    fun focusIsland(islandId: String) {
        expandedIslandIds.update { it + islandId }
        focusedIslandId.value = islandId
    }

    fun setViewMode(mode: String) {
        viewModelScope.launch {
            localSettings.setIslandsViewMode(mode)
        }
    }

    fun clearStatus() {
        statusMessage.value = null
    }

    fun postStatus(message: String) {
        statusMessage.value = message
    }

    fun buildAllIslandsExportFilename(): String =
        "atoll-islands-${System.currentTimeMillis()}.json"

    fun buildSingleIslandExportFilename(island: Island): String =
        "atoll-island-${IslandsTransfer.slugifyIslandName(island.name)}.json"

    fun exportAllIslandsToUri(context: Context, uri: Uri) {
        exportIslandsInternal(context = context, uri = uri, islandId = null)
    }

    fun exportSingleIslandToUri(context: Context, islandId: String, uri: Uri) {
        exportIslandsInternal(context = context, uri = uri, islandId = islandId)
    }

    private fun exportIslandsInternal(context: Context, uri: Uri, islandId: String?) {
        val appContext = context.applicationContext
        viewModelScope.launch {
            isBusy.value = true
            runCatching {
                val payload = withContext(Dispatchers.IO) {
                    val filePayload = maintenanceUseCases.exportIslandsJson(islandId = islandId)
                    val stream = appContext.contentResolver.openOutputStream(uri)
                        ?: throw IOException("Não foi possível abrir o destino selecionado.")
                    stream.bufferedWriter(Charsets.UTF_8).use { writer ->
                        writer.write(filePayload.content)
                    }
                    filePayload
                }
                payload
            }.onSuccess { payload ->
                statusMessage.value = if (islandId != null) {
                    "Ilha exportada com sucesso (${payload.filename})."
                } else {
                    "Todas as ilhas exportadas (${payload.itemCount} itens)."
                }
            }.onFailure { err ->
                statusMessage.value = err.message ?: "Não foi possível exportar as ilhas."
            }
            isBusy.value = false
        }
    }

    fun importIslandsFromUri(context: Context, uri: Uri) {
        val appContext = context.applicationContext
        viewModelScope.launch {
            isBusy.value = true
            runCatching {
                withContext(Dispatchers.IO) {
                    val stream = appContext.contentResolver.openInputStream(uri)
                        ?: throw IOException("Não foi possível ler o arquivo selecionado.")
                    val jsonContent = stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    maintenanceUseCases.importIslandsJson(jsonContent)
                }
            }.onSuccess { report ->
                val skippedSuffix = if (report.skipped > 0) " (${report.skipped} ignorados)" else ""
                statusMessage.value =
                    "Importação concluída: ${report.islandsImported} ilhas e ${report.tabsImported} abas$skippedSuffix."
            }.onFailure { err ->
                statusMessage.value = err.message ?: "Não foi possível importar o arquivo JSON."
            }
            isBusy.value = false
        }
    }

    fun createIsland(name: String, colorToken: String) {
        viewModelScope.launch {
            runCatching {
                islandsUseCases.createIsland(name = name, colorToken = colorToken)
            }.onSuccess { created ->
                expandedIslandIds.update { it + created.id }
                focusedIslandId.value = created.id
                statusMessage.value = "Ilha \"${created.name}\" criada."
            }.onFailure { err ->
                statusMessage.value = err.message ?: "Não foi possível criar a ilha."
            }
        }
    }

    fun updateIsland(islandId: String, name: String, colorToken: String) {
        viewModelScope.launch {
            runCatching {
                islandsUseCases.updateIsland(
                    islandId = islandId,
                    name = name,
                    colorToken = colorToken,
                )
            }.onSuccess { updated ->
                if (updated != null) {
                    statusMessage.value = "Ilha \"${updated.name}\" atualizada."
                }
            }.onFailure { err ->
                statusMessage.value = err.message ?: "Não foi possível atualizar a ilha."
            }
        }
    }

    fun togglePin(islandId: String) {
        viewModelScope.launch {
            val updated = islandsUseCases.toggleIslandPin(islandId)
            if (updated != null) {
                statusMessage.value = if (updated.isPinned) {
                    "Ilha \"${updated.name}\" fixada."
                } else {
                    "Ilha \"${updated.name}\" desafixada."
                }
            }
        }
    }

    fun toggleStatus(islandId: String) {
        viewModelScope.launch {
            val updated = islandsUseCases.toggleIslandStatus(islandId)
            if (updated != null) {
                statusMessage.value = if (updated.status == IslandStatus.PARKED) {
                    "Ilha \"${updated.name}\" estacionada."
                } else {
                    "Ilha \"${updated.name}\" reativada."
                }
            }
        }
    }

    fun ensureIslandActive(islandId: String) {
        val current = uiState.value.islands.firstOrNull { it.island.id == islandId }?.island
        if (current != null && current.status == IslandStatus.ACTIVE) return
        viewModelScope.launch {
            islandsUseCases.updateIsland(
                islandId = islandId,
                status = IslandStatus.ACTIVE.wireValue,
            )
        }
    }

    fun parkIsland(islandId: String) {
        viewModelScope.launch {
            val updated = islandsUseCases.updateIsland(
                islandId = islandId,
                status = IslandStatus.PARKED.wireValue,
            )
            if (updated != null) {
                statusMessage.value = "Ilha \"${updated.name}\" estacionada."
            }
        }
    }

    fun deleteIsland(islandId: String) {
        viewModelScope.launch {
            val deleted = islandsUseCases.deleteIsland(islandId)
            if (deleted) {
                expandedIslandIds.update { it - islandId }
                if (focusedIslandId.value == islandId) {
                    focusedIslandId.value = null
                }
                statusMessage.value = "Ilha removida."
            }
        }
    }

    fun addTab(islandId: String, url: String, title: String?) {
        viewModelScope.launch {
            val device = currentDeviceId.value.ifBlank { "android" }
            runCatching {
                islandsUseCases.addTabToIsland(
                    islandId = islandId,
                    url = url,
                    title = title,
                    sourceDevice = device,
                )
            }.onSuccess { result ->
                expandedIslandIds.update { it + islandId }
                statusMessage.value = when (result.status) {
                    AddTabStatus.CREATED -> "Link adicionado: ${result.tab.title}"
                    AddTabStatus.UPDATED -> "Link já existia na ilha e foi atualizado."
                }
            }.onFailure { err ->
                statusMessage.value = err.message ?: "URL inválida."
            }
        }
    }

    fun removeTab(tabId: String) {
        viewModelScope.launch {
            if (islandsUseCases.removeTabFromIsland(tabId)) {
                statusMessage.value = "Aba removida da ilha."
            }
        }
    }

    fun moveTabUp(islandId: String, tabId: String) {
        reorderRelative(islandId, tabId, delta = -1)
    }

    fun moveTabDown(islandId: String, tabId: String) {
        reorderRelative(islandId, tabId, delta = 1)
    }

    fun reorderTabs(islandId: String, orderedTabIds: List<String>) {
        if (orderedTabIds.isEmpty()) return
        viewModelScope.launch {
            islandsUseCases.reorderIslandTabs(
                islandId = islandId,
                orderedTabIds = orderedTabIds,
            )
        }
    }

    private fun reorderRelative(islandId: String, tabId: String, delta: Int) {
        val tabs = uiState.value.islands
            .firstOrNull { it.island.id == islandId }
            ?.tabs
            ?: return
        val index = tabs.indexOfFirst { it.id == tabId }
        val targetIndex = index + delta
        if (index < 0 || targetIndex !in tabs.indices) return

        val reordered = tabs.map { it.id }.toMutableList()
        val moved = reordered.removeAt(index)
        reordered.add(targetIndex, moved)

        reorderTabs(islandId = islandId, orderedTabIds = reordered)
    }

    fun promoteIslandToFolder(
        islandId: String,
        folderPath: String,
        afterAction: PromoteAfterAction,
    ) {
        viewModelScope.launch {
            runCatching {
                bridgeUseCases.promoteIslandToFolder(
                    islandId = islandId,
                    folderPath = folderPath,
                    afterAction = afterAction,
                )
            }.onSuccess { result ->
                if (afterAction == PromoteAfterAction.DELETE) {
                    expandedIslandIds.update { it - islandId }
                }
                statusMessage.value =
                    "Ilha arquivada em ${result.folderPath} (${result.createdCount} criados, ${result.mergedCount} atualizados)"
            }.onFailure { err ->
                statusMessage.value = err.message ?: "Não foi possível arquivar a ilha."
            }
        }
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return IslandsViewModel(
                        outboxRepository = container.outboxRepository,
                        localSettings = container.localSettings,
                        islandsUseCases = container.islandsUseCases,
                        bridgeUseCases = container.islandBookmarkBridgeUseCases,
                        maintenanceUseCases = container.maintenanceUseCases,
                    ) as T
                }
            }
    }
}
