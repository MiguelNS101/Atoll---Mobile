package com.example.ui.islands

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.core.Island
import com.example.ui.theme.LocalAtollTokens

@Composable
fun IslandsScreen(
    viewModel: IslandsViewModel,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalAtollTokens.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()

    var showCreateDialog by remember { mutableStateOf(false) }
    var editingIsland by remember { mutableStateOf<Island?>(null) }
    var addTabTarget by remember { mutableStateOf<Island?>(null) }
    var promoteTarget by remember { mutableStateOf<Island?>(null) }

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
            // Compact top summary bar + "+ Nova ilha"
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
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
                        .heightIn(min = 44.dp)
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

            if (state.islands.isEmpty()) {
                // Clean-start empty state with direct "+ Nova ilha" CTA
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
                            onToggleExpand = { viewModel.toggleExpand(island.id) },
                            onToggleStatus = { viewModel.toggleStatus(island.id) },
                            onTogglePin = { viewModel.togglePin(island.id) },
                            onEdit = { editingIsland = island },
                            onPromote = { promoteTarget = island },
                            onDelete = { viewModel.deleteIsland(island.id) },
                            onAddTabClick = { addTabTarget = island },
                            onMoveTabUp = { tabId -> viewModel.moveTabUp(island.id, tabId) },
                            onMoveTabDown = { tabId -> viewModel.moveTabDown(island.id, tabId) },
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
