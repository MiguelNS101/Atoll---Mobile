package com.example.ui.vault

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.core.Bookmark
import com.example.core.FacetCount
import com.example.core.FolderTreeNode
import com.example.core.VaultQueries
import com.example.data.local.LocalSettingsRepository
import com.example.data.repository.BookmarksUseCases
import com.example.data.repository.IslandBookmarkBridgeUseCases
import com.example.data.repository.OutboxRepository
import com.example.data.repository.SaveBookmarkInput
import com.example.data.repository.SaveBookmarkStatus
import com.example.data.repository.SaveBookmarkUseCase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class VaultFacetTab {
    FOLDERS,
    DOMAINS,
    TAGS,
}

private data class VaultFilterState(
    val searchQuery: String = "",
    val activeFacetTab: VaultFacetTab = VaultFacetTab.FOLDERS,
    val selectedFolderPath: String? = null,
    val selectedDomain: String? = null,
    val selectedTag: String? = null,
    val onlyFavorites: Boolean = false,
)

private data class VaultSelectionState(
    val selectionMode: Boolean = false,
    val selectedIds: Set<String> = emptySet(),
)

data class VaultUiState(
    val allBookmarksCount: Int = 0,
    val filteredBookmarks: List<Bookmark> = emptyList(),
    val folderTree: List<FolderTreeNode> = emptyList(),
    val domains: List<FacetCount> = emptyList(),
    val tags: List<FacetCount> = emptyList(),
    val existingFolders: List<String> = emptyList(),
    val searchQuery: String = "",
    val activeFacetTab: VaultFacetTab = VaultFacetTab.FOLDERS,
    val selectedFolderPath: String? = null,
    val selectedDomain: String? = null,
    val selectedTag: String? = null,
    val onlyFavorites: Boolean = false,
    val selectionMode: Boolean = false,
    val selectedIds: Set<String> = emptySet(),
    val statusMessage: String? = null,
) {
    val hasActiveFilters: Boolean
        get() = searchQuery.isNotBlank() ||
            selectedFolderPath != null ||
            selectedDomain != null ||
            selectedTag != null ||
            onlyFavorites
}

class VaultViewModel(
    private val outboxRepository: OutboxRepository,
    private val localSettings: LocalSettingsRepository,
    private val saveBookmarkUseCase: SaveBookmarkUseCase,
    private val bookmarksUseCases: BookmarksUseCases,
    private val bridgeUseCases: IslandBookmarkBridgeUseCases,
) : ViewModel() {

    private val filterState = MutableStateFlow(VaultFilterState())
    private val selectionState = MutableStateFlow(VaultSelectionState())
    private val statusMessage = MutableStateFlow<String?>(null)

    private val currentDeviceId: StateFlow<String> = localSettings.deviceId.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = "android",
    )

    val uiState: StateFlow<VaultUiState> = combine(
        outboxRepository.observeActiveBookmarks(),
        filterState,
        selectionState,
        statusMessage,
    ) { allBookmarks, filter, selection, status ->
        val folderTree = VaultQueries.buildFolderTree(allBookmarks)
        val domains = VaultQueries.aggregateDomains(allBookmarks)
        val tags = VaultQueries.aggregateTags(allBookmarks)
        val existingFolders = buildList {
            add("Geral")
            allBookmarks.mapTo(this) { it.folderPath }
        }.distinct().sorted()

        var filtered = allBookmarks
        if (filter.onlyFavorites) {
            filtered = filtered.filter { it.isFavorite }
        }
        filter.selectedFolderPath?.let { folder ->
            filtered = filtered.filter { bm ->
                bm.folderPath == folder || bm.folderPath.startsWith("$folder/")
            }
        }
        filter.selectedDomain?.let { domain ->
            filtered = filtered.filter { bm -> bm.domain.equals(domain, ignoreCase = true) }
        }
        filter.selectedTag?.let { tag ->
            filtered = filtered.filter { bm -> tag in bm.tags }
        }
        if (filter.searchQuery.isNotBlank()) {
            filtered = VaultQueries.searchAllEntities(
                query = filter.searchQuery,
                islands = emptyList(),
                islandTabs = emptyList(),
                bookmarks = filtered,
            ).bookmarks
        }

        val activeIdSet = allBookmarks.map { it.id }.toSet()
        val prunedSelection = selection.selectedIds.intersect(activeIdSet)

        VaultUiState(
            allBookmarksCount = allBookmarks.size,
            filteredBookmarks = filtered,
            folderTree = folderTree,
            domains = domains,
            tags = tags,
            existingFolders = existingFolders,
            searchQuery = filter.searchQuery,
            activeFacetTab = filter.activeFacetTab,
            selectedFolderPath = filter.selectedFolderPath,
            selectedDomain = filter.selectedDomain,
            selectedTag = filter.selectedTag,
            onlyFavorites = filter.onlyFavorites,
            selectionMode = selection.selectionMode,
            selectedIds = prunedSelection,
            statusMessage = status,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = VaultUiState(),
    )

    fun setSearchQuery(query: String) {
        filterState.update { it.copy(searchQuery = query) }
    }

    fun setActiveFacetTab(tab: VaultFacetTab) {
        filterState.update { it.copy(activeFacetTab = tab) }
    }

    fun selectFolder(folderPath: String?) {
        filterState.update { it.copy(selectedFolderPath = folderPath) }
    }

    fun toggleDomain(domain: String) {
        filterState.update { current ->
            current.copy(selectedDomain = if (current.selectedDomain == domain) null else domain)
        }
    }

    fun toggleTag(tag: String) {
        filterState.update { current ->
            current.copy(selectedTag = if (current.selectedTag == tag) null else tag)
        }
    }

    fun toggleOnlyFavorites() {
        filterState.update { it.copy(onlyFavorites = !it.onlyFavorites) }
    }

    fun clearAllFilters() {
        filterState.update {
            it.copy(
                searchQuery = "",
                selectedFolderPath = null,
                selectedDomain = null,
                selectedTag = null,
                onlyFavorites = false,
            )
        }
    }

    fun toggleSelectionMode() {
        selectionState.update { current ->
            if (current.selectionMode) {
                VaultSelectionState(selectionMode = false, selectedIds = emptySet())
            } else {
                VaultSelectionState(selectionMode = true, selectedIds = emptySet())
            }
        }
    }

    fun toggleSelectItem(bookmarkId: String) {
        selectionState.update { current ->
            val nextIds = if (bookmarkId in current.selectedIds) {
                current.selectedIds - bookmarkId
            } else {
                current.selectedIds + bookmarkId
            }
            current.copy(selectionMode = true, selectedIds = nextIds)
        }
    }

    fun selectAllFiltered() {
        val allFilteredIds = uiState.value.filteredBookmarks.map { it.id }.toSet()
        selectionState.update { it.copy(selectionMode = true, selectedIds = allFilteredIds) }
    }

    fun clearSelection() {
        selectionState.value = VaultSelectionState(selectionMode = false, selectedIds = emptySet())
    }

    fun clearStatus() {
        statusMessage.value = null
    }

    fun postStatus(message: String) {
        statusMessage.value = message
    }

    fun saveNewBookmark(
        url: String,
        title: String?,
        folderPath: String?,
        extraTags: List<String>,
        notes: String,
        isFavorite: Boolean,
    ) {
        viewModelScope.launch {
            runCatching {
                saveBookmarkUseCase(
                    SaveBookmarkInput(
                        url = url,
                        title = title,
                        folderPath = folderPath,
                        extraTags = extraTags,
                        notes = notes,
                        isFavorite = isFavorite,
                    ),
                )
            }.onSuccess { result ->
                statusMessage.value = when (result.status) {
                    SaveBookmarkStatus.CREATED ->
                        "Favorito salvo em \"${result.bookmark.folderPath}\"."
                    SaveBookmarkStatus.MERGED ->
                        "Duplicata evitada: favorito existente mesclado em \"${result.bookmark.folderPath}\"."
                }
            }.onFailure { err ->
                statusMessage.value = err.message ?: "Não foi possível salvar o link."
            }
        }
    }

    fun updateBookmark(
        bookmarkId: String,
        title: String,
        folderPath: String,
        tags: List<String>,
        notes: String,
        isFavorite: Boolean,
    ) {
        viewModelScope.launch {
            val updated = bookmarksUseCases.updateBookmark(
                bookmarkId = bookmarkId,
                title = title,
                folderPath = folderPath,
                tags = tags,
                notes = notes,
                isFavorite = isFavorite,
            )
            if (updated != null) {
                statusMessage.value = "Favorito atualizado."
            }
        }
    }

    fun toggleFavorite(bookmarkId: String) {
        viewModelScope.launch {
            bookmarksUseCases.toggleFavorite(bookmarkId)
        }
    }

    fun deleteBookmark(bookmarkId: String) {
        viewModelScope.launch {
            if (bookmarksUseCases.deleteBookmark(bookmarkId)) {
                statusMessage.value = "Favorito removido."
            }
        }
    }

    fun batchMove(targetFolderPath: String) {
        val ids = uiState.value.selectedIds.toList()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            val count = bookmarksUseCases.batchMoveBookmarks(ids, targetFolderPath)
            clearSelection()
            statusMessage.value = "$count favoritos movidos para \"${bookmarksUseCases.sanitizeFolderPath(targetFolderPath)}\"."
        }
    }

    fun batchAddTags(extraTags: List<String>) {
        val ids = uiState.value.selectedIds.toList()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            val count = bookmarksUseCases.batchAddTagsToBookmarks(ids, extraTags)
            clearSelection()
            statusMessage.value = "Tags aplicadas em $count favoritos."
        }
    }

    fun batchDelete() {
        val ids = uiState.value.selectedIds.toList()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            val count = bookmarksUseCases.batchDeleteBookmarks(ids)
            clearSelection()
            statusMessage.value = "$count favoritos removidos."
        }
    }

    fun openFolderAsIsland(
        folderPath: String,
        onIslandCreated: (islandId: String) -> Unit,
    ) {
        viewModelScope.launch {
            val device = currentDeviceId.value.ifBlank { "android" }
            runCatching {
                bridgeUseCases.openFolderAsIsland(
                    folderPath = folderPath,
                    includeSubfolders = true,
                    sourceDevice = device,
                )
            }.onSuccess { result ->
                statusMessage.value =
                    "Ilha \"${result.island.name}\" criada com ${result.tabCount} abas."
                onIslandCreated(result.island.id)
            }.onFailure { err ->
                statusMessage.value = err.message ?: "Não foi possível abrir pasta como ilha."
            }
        }
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return VaultViewModel(
                        outboxRepository = container.outboxRepository,
                        localSettings = container.localSettings,
                        saveBookmarkUseCase = container.saveBookmarkUseCase,
                        bookmarksUseCases = container.bookmarksUseCases,
                        bridgeUseCases = container.islandBookmarkBridgeUseCases,
                    ) as T
                }
            }
    }
}
