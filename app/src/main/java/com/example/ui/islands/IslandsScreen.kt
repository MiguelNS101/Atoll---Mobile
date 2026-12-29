package com.example.ui.islands

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.core.Island
import com.example.data.local.LocalSettingsRepository
import com.example.ui.theme.LocalAtollTokens

@Composable
fun IslandsScreen(
    viewModel: IslandsViewModel,
    onOpenIslandBrowser: (islandId: String, initialTabId: String?) -> Unit = { _, _ -> },
    onParkIsland: (islandId: String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val tokens = LocalAtollTokens.current
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()

    var showCreateDialog by remember { mutableStateOf(false) }
    var editingIsland by remember { mutableStateOf<Island?>(null) }
    var addTabTarget by remember { mutableStateOf<Island?>(null) }
    var promoteTarget by remember { mutableStateOf<Island?>(null) }
    var pendingExportIslandId by remember { mutableStateOf<String?>(null) }

    val importIslandsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            viewModel.importIslandsFromUri(context, uri)
        }
    }

    val exportAllIslandsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) {
            viewModel.exportAllIslandsToUri(context, uri)
        }
    }

    val exportSingleIslandLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        val targetId = pendingExportIslandId
        pendingExportIslandId = null
        if (uri != null && targetId != null) {
            viewModel.exportSingleIslandToUri(context, targetId, uri)
        }
    }

    LaunchedEffect(state.focusedIslandId, state.islands.size) {
        val focusedId = state.focusedIslandId ?: return@LaunchedEffect
        val index = state.islands.indexOfFirst { it.island.id == focusedId }
        if (index >= 0) {
            listState.animateScrollToItem(index)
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
            // Top bar: summary counter + "+ Nova ilha"
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = tokens.formatLabel(
                            "${state.islands.size} ${if (state.islands.size == 1) "ilha" else "ilhas"} • " +
                                "${state.totalTabs} ${if (state.totalTabs == 1) "aba" else "abas"}",
                        ),
                        style = MaterialTheme.typography.labelLarge,
                        color = tokens.textMuted,
                        modifier = Modifier.testTag("islands_summary_counter"),
                    )

                    Button(
                        onClick = { showCreateDialog = true },
                        shape = tokens.buttonShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = tokens.primary,
                            contentColor = tokens.onPrimary,
                        ),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("islands_new_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Add,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(tokens.formatLabel("Nova ilha"))
                    }
                }

                // Controls strip: Lista | Grid toggle + Import / Export all (.json)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    ViewModeSegmentedToggle(
                        viewMode = state.viewMode,
                        onSelect = viewModel::setViewMode,
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        IconButton(
                            onClick = {
                                importIslandsLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                            },
                            enabled = !state.isBusy,
                            modifier = Modifier.testTag("islands_import_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.UploadFile,
                                contentDescription = stringResource(R.string.islands_import_json_cd),
                                tint = tokens.primary,
                                modifier = Modifier.size(20.dp),
                            )
                        }

                        IconButton(
                            onClick = {
                                exportAllIslandsLauncher.launch(viewModel.buildAllIslandsExportFilename())
                            },
                            enabled = !state.isBusy && state.islands.isNotEmpty(),
                            modifier = Modifier.testTag("islands_export_all_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Download,
                                contentDescription = stringResource(R.string.islands_export_all_cd),
                                tint = if (state.islands.isNotEmpty()) tokens.secondary else tokens.border,
                                modifier = Modifier.size(20.dp),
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
                        .testTag("islands_status_banner"),
                    shape = tokens.buttonShape,
                    color = tokens.surfaceElevated,
                    border = BorderStroke(tokens.borderWidth, tokens.borderFocus),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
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
                        IconButton(onClick = viewModel::clearStatus) {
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

            if (state.islands.isEmpty()) {
                // Clean-start empty state with direct "+ Nova ilha" and "Importar (.json)" CTAs
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp)
                        .testTag("empty_state_islands"),
                    contentAlignment = Alignment.Center,
                ) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 440.dp),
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
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Surface(
                                shape = tokens.buttonShape,
                                color = tokens.surfaceElevated,
                                border = BorderStroke(tokens.borderWidth, tokens.border),
                            ) {
                                Box(
                                    modifier = Modifier.size(56.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Layers,
                                        contentDescription = null,
                                        tint = tokens.primary,
                                        modifier = Modifier.size(28.dp),
                                    )
                                }
                            }

                            Text(
                                text = tokens.formatLabel(
                                    if (tokens.terminalChrome && tokens.statusPrefix.isNotEmpty()) {
                                        "${tokens.statusPrefix}${stringResource(R.string.empty_islands_title)}"
                                    } else {
                                        stringResource(R.string.empty_islands_title)
                                    },
                                ),
                                style = MaterialTheme.typography.titleMedium,
                                color = tokens.textPrimary,
                                textAlign = TextAlign.Center,
                            )

                            Text(
                                text = stringResource(R.string.empty_islands_subtitle),
                                style = MaterialTheme.typography.bodyMedium,
                                color = tokens.textMuted,
                                textAlign = TextAlign.Center,
                            )

                            Spacer(modifier = Modifier.height(4.dp))

                            Button(
                                onClick = { showCreateDialog = true },
                                shape = tokens.buttonShape,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = tokens.primary,
                                    contentColor = tokens.onPrimary,
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("empty_islands_create_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Add,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(tokens.formatLabel("Nova ilha"))
                            }

                            OutlinedButton(
                                onClick = {
                                    importIslandsLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                                },
                                shape = tokens.buttonShape,
                                border = BorderStroke(tokens.borderWidth, tokens.border),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = tokens.primary,
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("empty_islands_import_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.UploadFile,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(tokens.formatLabel("Importar (.json)"))
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 4.dp,
                        bottom = 24.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(tokens.listGap),
                ) {
                    items(
                        items = state.islands,
                        key = { it.island.id },
                    ) { item ->
                        val island = item.island
                        IslandCard(
                            item = item,
                            isExpanded = island.id in state.expandedIslandIds,
                            isFocused = island.id == state.focusedIslandId,
                            viewMode = state.viewMode,
                            onToggleExpand = { viewModel.toggleExpand(island.id) },
                            onOpenIslandBrowser = { initialTabId ->
                                viewModel.ensureIslandActive(island.id)
                                onOpenIslandBrowser(island.id, initialTabId)
                            },
                            onParkIsland = {
                                onParkIsland(island.id)
                                viewModel.parkIsland(island.id)
                            },
                            onTogglePin = { viewModel.togglePin(island.id) },
                            onEdit = { editingIsland = island },
                            onPromote = { promoteTarget = island },
                            onExportIsland = {
                                pendingExportIslandId = island.id
                                exportSingleIslandLauncher.launch(
                                    viewModel.buildSingleIslandExportFilename(island),
                                )
                            },
                            onDelete = { viewModel.deleteIsland(island.id) },
                            onAddTabClick = { addTabTarget = island },
                            onMoveTabUp = { tabId -> viewModel.moveTabUp(island.id, tabId) },
                            onMoveTabDown = { tabId -> viewModel.moveTabDown(island.id, tabId) },
                            onReorderTabs = { orderedIds ->
                                viewModel.reorderTabs(island.id, orderedIds)
                            },
                            onRemoveTab = viewModel::removeTab,
                            onCopyFeedback = viewModel::postStatus,
                        )
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        IslandEditorDialog(
            initialIsland = null,
            onDismiss = { showCreateDialog = false },
            onSave = { name, color ->
                showCreateDialog = false
                viewModel.createIsland(name, color)
            },
        )
    }

    editingIsland?.let { target ->
        IslandEditorDialog(
            initialIsland = target,
            onDismiss = { editingIsland = null },
            onSave = { name, color ->
                editingIsland = null
                viewModel.updateIsland(target.id, name, color)
            },
        )
    }

    addTabTarget?.let { target ->
        AddTabDialog(
            islandName = target.name,
            onDismiss = { addTabTarget = null },
            onSave = { url, title ->
                addTabTarget = null
                viewModel.addTab(target.id, url, title)
            },
        )
    }

    promoteTarget?.let { target ->
        PromoteIslandDialog(
            island = target,
            onDismiss = { promoteTarget = null },
            onConfirm = { folderPath, afterAction ->
                promoteTarget = null
                viewModel.promoteIslandToFolder(target.id, folderPath, afterAction)
            },
        )
    }
}

@Composable
private fun ViewModeSegmentedToggle(
    viewMode: String,
    onSelect: (String) -> Unit,
) {
    val tokens = LocalAtollTokens.current
    val isList = viewMode != LocalSettingsRepository.ISLANDS_VIEW_GRID

    Surface(
        shape = tokens.buttonShape,
        color = tokens.surface,
        border = BorderStroke(tokens.borderWidth, tokens.border),
    ) {
        Row(
            modifier = Modifier.padding(2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            ViewModeSegment(
                label = stringResource(R.string.islands_view_list),
                icon = Icons.AutoMirrored.Filled.ViewList,
                selected = isList,
                testTag = "islands_view_mode_list",
                onClick = { onSelect(LocalSettingsRepository.ISLANDS_VIEW_LIST) },
            )
            ViewModeSegment(
                label = stringResource(R.string.islands_view_grid),
                icon = Icons.Filled.GridView,
                selected = !isList,
                testTag = "islands_view_mode_grid",
                onClick = { onSelect(LocalSettingsRepository.ISLANDS_VIEW_GRID) },
            )
        }
    }
}

@Composable
private fun ViewModeSegment(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit,
) {
    val tokens = LocalAtollTokens.current
    Surface(
        modifier = Modifier
            .clip(tokens.buttonShape)
            .clickable(onClick = onClick)
            .testTag(testTag),
        shape = tokens.buttonShape,
        color = if (selected) tokens.primary else tokens.surface,
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = 48.dp)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (selected) tokens.onPrimary else tokens.textMuted,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = tokens.formatLabel(label),
                style = MaterialTheme.typography.labelMedium,
                color = if (selected) tokens.onPrimary else tokens.textMuted,
            )
        }
    }
}
