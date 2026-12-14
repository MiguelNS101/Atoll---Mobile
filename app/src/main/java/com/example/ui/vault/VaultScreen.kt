package com.example.ui.vault

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.ui.islands.atollTextFieldColors
import com.example.ui.theme.LocalAtollTokens

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VaultScreen(
    viewModel: VaultViewModel,
    onOpenCreatedIsland: (islandId: String) -> Unit,
    modifier: Modifier = Modifier,
    openAddDialogTrigger: Int = 0,
) {
    val tokens = LocalAtollTokens.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    var showAddDialog by remember { mutableStateOf(false) }
    var showBatchMoveDialog by remember { mutableStateOf(false) }
    var showBatchTagsDialog by remember { mutableStateOf(false) }

    LaunchedEffect(openAddDialogTrigger) {
        if (openAddDialogTrigger > 0) {
            showAddDialog = true
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(tokens.bg),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
        ) {
            // Local search bar + favorites star filter + selection toggle
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = state.searchQuery,
                    onValueChange = viewModel::setSearchQuery,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("vault_search_input"),
                    placeholder = {
                        Text(
                            text = tokens.searchPlaceholder,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.Search,
                            contentDescription = null,
                            tint = tokens.primary,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                    trailingIcon = {
                        if (state.searchQuery.isNotEmpty()) {
                            IconButton(
                                onClick = { viewModel.setSearchQuery("") },
                                modifier = Modifier.testTag("vault_search_clear"),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = "Limpar busca",
                                    tint = tokens.textMuted,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    },
                    singleLine = true,
                    shape = tokens.inputShape,
                    colors = atollTextFieldColors(),
                )

                // Favorites filter button
                Surface(
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("vault_only_favorites_toggle")
                        .clip(tokens.buttonShape)
                        .clickable(onClick = viewModel::toggleOnlyFavorites),
                    shape = tokens.buttonShape,
                    color = if (state.onlyFavorites) tokens.surfaceElevated else tokens.surface,
                    border = BorderStroke(
                        tokens.borderWidth,
                        if (state.onlyFavorites) tokens.borderFocus else tokens.border,
                    ),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (state.onlyFavorites) Icons.Filled.Star else Icons.Outlined.StarBorder,
                            contentDescription = "Filtrar só fixados",
                            tint = if (state.onlyFavorites) tokens.islandColor("yellow") else tokens.textMuted,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }

                // Selection mode toggle
                Surface(
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("vault_selection_mode_toggle")
                        .clip(tokens.buttonShape)
                        .clickable(onClick = viewModel::toggleSelectionMode),
                    shape = tokens.buttonShape,
                    color = if (state.selectionMode) tokens.primary else tokens.surface,
                    border = BorderStroke(
                        tokens.borderWidth,
                        if (state.selectionMode) tokens.primary else tokens.border,
                    ),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.Checklist,
                            contentDescription = "Alternar seleção em lote",
                            tint = if (state.selectionMode) tokens.onPrimary else tokens.textMuted,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }

            // 3-view segmented control: Pastas | Domínios | Smart Tags
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val segments = listOf(
                    VaultFacetTab.FOLDERS to "Pastas",
                    VaultFacetTab.DOMAINS to "Domínios",
                    VaultFacetTab.TAGS to "Smart Tags",
                )
                segments.forEach { (tab, label) ->
                    val selected = state.activeFacetTab == tab
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 40.dp)
                            .testTag("vault_facet_${tab.name.lowercase()}")
                            .clip(tokens.buttonShape)
                            .clickable { viewModel.setActiveFacetTab(tab) },
                        shape = tokens.buttonShape,
                        color = if (selected) tokens.primary else tokens.surface,
                        border = BorderStroke(
                            tokens.borderWidth,
                            if (selected) tokens.primary else tokens.border,
                        ),
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = tokens.formatLabel(label),
                                style = MaterialTheme.typography.labelMedium,
                                color = if (selected) tokens.onPrimary else tokens.textMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            // Inline feedback banner
            state.statusMessage?.let { msg ->
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 8.dp)
                        .testTag("vault_status_banner"),
                    shape = tokens.buttonShape,
                    color = tokens.surfaceElevated,
                    border = BorderStroke(tokens.borderWidth, tokens.borderFocus),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (tokens.terminalChrome && tokens.statusPrefix.isNotEmpty()) {
                                "${tokens.statusPrefix}$msg"
                            } else {
                                msg
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.textPrimary,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(
                            onClick = viewModel::clearStatus,
                            modifier = Modifier.size(36.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "Fechar aviso",
                                tint = tokens.textMuted,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }

            // Scrollable facet panel + bookmarks list
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 4.dp,
                    bottom = 88.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(tokens.listGap),
            ) {
                // Active facet view
                item(key = "vault_facet_panel") {
                    when (state.activeFacetTab) {
                        VaultFacetTab.FOLDERS -> {
                            FolderTreeFilter(
                                nodes = state.folderTree,
                                totalBookmarkCount = state.allBookmarksCount,
                                selectedFolderPath = state.selectedFolderPath,
                                onSelectFolder = viewModel::selectFolder,
                                onOpenFolderAsIsland = { path ->
                                    viewModel.openFolderAsIsland(path, onOpenCreatedIsland)
                                },
                            )
                        }

                        VaultFacetTab.DOMAINS -> {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = tokens.cardShape,
                                color = tokens.surface,
                                border = BorderStroke(tokens.borderWidth, tokens.border),
                            ) {
                                if (state.domains.isEmpty()) {
                                    Text(
                                        text = "Nenhum domínio indexado ainda.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = tokens.textMuted,
                                        modifier = Modifier.padding(12.dp),
                                    )
                                } else {
                                    FlowRow(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(10.dp),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        state.domains.forEach { facet ->
                                            val active = state.selectedDomain == facet.key
                                            Surface(
                                                modifier = Modifier
                                                    .clip(tokens.chipShape)
                                                    .clickable { viewModel.toggleDomain(facet.key) },
                                                shape = tokens.chipShape,
                                                color = if (active) tokens.primary else tokens.surfaceElevated,
                                                border = BorderStroke(
                                                    tokens.borderWidth,
                                                    if (active) tokens.primary else tokens.border,
                                                ),
                                            ) {
                                                Text(
                                                    text = "${facet.key} (${facet.count})",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = if (active) tokens.onPrimary else tokens.textPrimary,
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        VaultFacetTab.TAGS -> {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = tokens.cardShape,
                                color = tokens.surface,
                                border = BorderStroke(tokens.borderWidth, tokens.border),
                            ) {
                                if (state.tags.isEmpty()) {
                                    Text(
                                        text = "Nenhuma Smart Tag gerada ainda.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = tokens.textMuted,
                                        modifier = Modifier.padding(12.dp),
                                    )
                                } else {
                                    FlowRow(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(10.dp),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        state.tags.forEach { facet ->
                                            val active = state.selectedTag == facet.key
                                            Surface(
                                                modifier = Modifier
                                                    .clip(tokens.chipShape)
                                                    .clickable { viewModel.toggleTag(facet.key) },
                                                shape = tokens.chipShape,
                                                color = if (active) tokens.primary else tokens.surfaceElevated,
                                                border = BorderStroke(
                                                    tokens.borderWidth,
                                                    if (active) tokens.primary else tokens.border,
                                                ),
                                            ) {
                                                Text(
                                                    text = "#${tokens.formatLabel(facet.key)} (${facet.count})",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = if (active) tokens.onPrimary else tokens.textPrimary,
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Active filter summary strip
                if (state.hasActiveFilters) {
                    item(key = "vault_active_filters") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = tokens.formatLabel(
                                    "${state.filteredBookmarks.size} de ${state.allBookmarksCount} favoritos",
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                color = tokens.textMuted,
                            )
                            Surface(
                                modifier = Modifier
                                    .clip(tokens.chipShape)
                                    .clickable(onClick = viewModel::clearAllFilters),
                                shape = tokens.chipShape,
                                color = tokens.surfaceElevated,
                                border = BorderStroke(tokens.borderWidth, tokens.border),
                            ) {
                                Text(
                                    text = tokens.formatLabel("Limpar filtros"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = tokens.primary,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                )
                            }
                        }
                    }
                }

                if (state.filteredBookmarks.isEmpty()) {
                    item(key = "vault_empty_state") {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp)
                                .testTag("empty_state_library"),
                            shape = tokens.cardShape,
                            color = tokens.surface,
                            border = BorderStroke(tokens.borderWidth, tokens.border),
                            shadowElevation = if (tokens.surfaceStyle == "elevated") tokens.elevation else 0.dp,
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 24.dp, vertical = 28.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Surface(
                                    shape = tokens.buttonShape,
                                    color = tokens.surfaceElevated,
                                    border = BorderStroke(tokens.borderWidth, tokens.border),
                                ) {
                                    Box(
                                        modifier = Modifier.size(52.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Bookmarks,
                                            contentDescription = null,
                                            tint = tokens.primary,
                                            modifier = Modifier.size(26.dp),
                                        )
                                    }
                                }

                                val emptyTitle = if (state.allBookmarksCount == 0) {
                                    stringResource(R.string.empty_library_title)
                                } else {
                                    "Nenhum favorito encontrado"
                                }
                                val emptySubtitle = if (state.allBookmarksCount == 0) {
                                    stringResource(R.string.empty_library_subtitle)
                                } else {
                                    "Ajuste a busca ou limpe os filtros ativos para ver todos os favoritos."
                                }

                                Text(
                                    text = tokens.formatLabel(
                                        if (tokens.terminalChrome && tokens.statusPrefix.isNotEmpty()) {
                                            "${tokens.statusPrefix}$emptyTitle"
                                        } else {
                                            emptyTitle
                                        },
                                    ),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = tokens.textPrimary,
                                    textAlign = TextAlign.Center,
                                )

                                Text(
                                    text = emptySubtitle,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = tokens.textMuted,
                                    textAlign = TextAlign.Center,
                                )

                                Spacer(modifier = Modifier.height(4.dp))

                                if (state.allBookmarksCount == 0) {
                                    Button(
                                        onClick = { showAddDialog = true },
                                        shape = tokens.buttonShape,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = tokens.primary,
                                            contentColor = tokens.onPrimary,
                                        ),
                                        modifier = Modifier.heightIn(min = 48.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Add,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(tokens.formatLabel("Novo link"))
                                    }
                                }
                            }
                        }
                    }
                } else {
                    items(
                        items = state.filteredBookmarks,
                        key = { it.id },
                    ) { bookmark ->
                        BookmarkCard(
                            bookmark = bookmark,
                            selectionMode = state.selectionMode,
                            isSelected = bookmark.id in state.selectedIds,
                            onToggleSelect = { viewModel.toggleSelectItem(bookmark.id) },
                            onToggleFavorite = { viewModel.toggleFavorite(bookmark.id) },
                            onSaveEdit = { title, folder, tags, notes, isFav ->
                                viewModel.updateBookmark(
                                    bookmarkId = bookmark.id,
                                    title = title,
                                    folderPath = folder,
                                    tags = tags,
                                    notes = notes,
                                    isFavorite = isFav,
                                )
                            },
                            onDelete = { viewModel.deleteBookmark(bookmark.id) },
                            onCopyFeedback = viewModel::postStatus,
                        )
                    }
                }
            }

            // Contextual BatchActionBar anchored at bottom when items are selected
            if (state.selectedIds.isNotEmpty()) {
                BatchActionBar(
                    selectedCount = state.selectedIds.size,
                    onSelectAll = viewModel::selectAllFiltered,
                    onMoveClick = { showBatchMoveDialog = true },
                    onAddTagClick = { showBatchTagsDialog = true },
                    onConfirmDelete = viewModel::batchDelete,
                    onClose = viewModel::clearSelection,
                )
            }
        }

        // Floating "+ Novo link" button when not obstructed by batch action bar
        if (state.selectedIds.isEmpty()) {
            FloatingActionButton(
                onClick = { showAddDialog = true },
                shape = tokens.buttonShape,
                containerColor = tokens.primary,
                contentColor = tokens.onPrimary,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(16.dp)
                    .testTag("vault_fab_new_link"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Add,
                        contentDescription = "Novo link",
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = tokens.formatLabel("Novo link"),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
    }

    if (showAddDialog) {
        AddBookmarkDialog(
            existingFolders = state.existingFolders,
            onDismiss = { showAddDialog = false },
            onSave = { url, title, folder, extraTags, notes, isFav ->
                showAddDialog = false
                viewModel.saveNewBookmark(
                    url = url,
                    title = title,
                    folderPath = folder,
                    extraTags = extraTags,
                    notes = notes,
                    isFavorite = isFav,
                )
            },
        )
    }

    if (showBatchMoveDialog) {
        BatchMoveDialog(
            selectedCount = state.selectedIds.size,
            existingFolders = state.existingFolders,
            onDismiss = { showBatchMoveDialog = false },
            onConfirm = { targetFolder ->
                showBatchMoveDialog = false
                viewModel.batchMove(targetFolder)
            },
        )
    }

    if (showBatchTagsDialog) {
        BatchTagsDialog(
            selectedCount = state.selectedIds.size,
            onDismiss = { showBatchTagsDialog = false },
            onConfirm = { extraTags ->
                showBatchTagsDialog = false
                viewModel.batchAddTags(extraTags)
            },
        )
    }
}
