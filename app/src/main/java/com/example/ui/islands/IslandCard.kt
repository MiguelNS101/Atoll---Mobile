package com.example.ui.islands

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.PauseCircleOutline
import androidx.compose.material.icons.filled.PlayCircleOutline
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.Island
import com.example.core.IslandStatus
import com.example.core.IslandTab
import com.example.ui.theme.LocalAtollTokens
import com.example.ui.util.copyUrlToClipboard
import com.example.ui.util.openUrlInCustomTab

@Composable
fun IslandCard(
    item: IslandWithTabs,
    isExpanded: Boolean,
    isFocused: Boolean,
    onToggleExpand: () -> Unit,
    onToggleStatus: () -> Unit,
    onTogglePin: () -> Unit,
    onEdit: () -> Unit,
    onPromote: () -> Unit,
    onDelete: () -> Unit,
    onAddTabClick: () -> Unit,
    onMoveTabUp: (String) -> Unit,
    onMoveTabDown: (String) -> Unit,
    onRemoveTab: (String) -> Unit,
    onCopyFeedback: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalAtollTokens.current
    val context = LocalContext.current
    val island: Island = item.island
    val accentColor = tokens.islandColors[island.colorToken.wireValue] ?: tokens.primary
    var confirmDelete by remember(island.id) { mutableStateOf(false) }

    val borderColor = if (isFocused) tokens.borderFocus else tokens.border
    val borderWidth = if (isFocused) {
        (tokens.borderWidth.value.coerceAtLeast(1f) + 1f).dp
    } else {
        tokens.borderWidth
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("island_card_${island.id}"),
        shape = tokens.cardShape,
        color = tokens.surface,
        border = BorderStroke(borderWidth, borderColor),
        shadowElevation = if (tokens.surfaceStyle == "elevated") tokens.elevation else 0.dp,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Header row
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpand)
                    .padding(tokens.cardPadding),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    // Color accent bar
                    Box(
                        modifier = Modifier
                            .width(4.dp)
                            .height(34.dp)
                            .clip(tokens.chipShape)
                            .background(accentColor),
                    )

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = tokens.formatLabel(
                                    if (tokens.terminalChrome && tokens.commandPrefix.isNotEmpty()) {
                                        "${tokens.commandPrefix}${island.name}"
                                    } else {
                                        island.name
                                    },
                                ),
                                style = MaterialTheme.typography.titleSmall,
                                color = tokens.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )

                            // Tab count badge
                            Surface(
                                shape = tokens.chipShape,
                                color = tokens.surfaceElevated,
                                border = BorderStroke(tokens.borderWidth, tokens.border),
                            ) {
                                Text(
                                    text = "${item.tabs.size}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = accentColor,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                )
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            val isParked = island.status == IslandStatus.PARKED
                            Surface(
                                shape = tokens.chipShape,
                                color = tokens.surfaceElevated,
                                border = BorderStroke(
                                    tokens.borderWidth,
                                    if (isParked) tokens.border else accentColor,
                                ),
                            ) {
                                Text(
                                    text = tokens.formatLabel(if (isParked) "Estacionada" else "Ativa"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isParked) tokens.textMuted else accentColor,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                )
                            }

                            if (island.isPinned) {
                                Surface(
                                    shape = tokens.chipShape,
                                    color = tokens.surfaceElevated,
                                    border = BorderStroke(tokens.borderWidth, tokens.primary),
                                ) {
                                    Text(
                                        text = tokens.formatLabel("Fixada"),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = tokens.primary,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                    )
                                }
                            }
                        }
                    }

                    IconButton(
                        onClick = onToggleExpand,
                        modifier = Modifier.testTag("island_expand_${island.id}"),
                    ) {
                        Icon(
                            imageVector = if (isExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                            contentDescription = if (isExpanded) "Recolher ilha" else "Expandir ilha",
                            tint = tokens.textMuted,
                        )
                    }
                }

                // Header action bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.End,
                ) {
                    IconButton(
                        onClick = onToggleStatus,
                        modifier = Modifier.testTag("island_status_${island.id}"),
                    ) {
                        Icon(
                            imageVector = if (island.status == IslandStatus.ACTIVE) {
                                Icons.Filled.PauseCircleOutline
                            } else {
                                Icons.Filled.PlayCircleOutline
                            },
                            contentDescription = if (island.status == IslandStatus.ACTIVE) {
                                "Estacionar ilha"
                            } else {
                                "Ativar ilha"
                            },
                            tint = tokens.textMuted,
                            modifier = Modifier.size(20.dp),
                        )
                    }

                    IconButton(
                        onClick = onTogglePin,
                        modifier = Modifier.testTag("island_pin_${island.id}"),
                    ) {
                        Icon(
                            imageVector = if (island.isPinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                            contentDescription = if (island.isPinned) "Desafixar ilha" else "Fixar ilha",
                            tint = if (island.isPinned) tokens.primary else tokens.textMuted,
                            modifier = Modifier.size(20.dp),
                        )
                    }

                    IconButton(
                        onClick = onEdit,
                        modifier = Modifier.testTag("island_edit_${island.id}"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Edit,
                            contentDescription = "Editar ilha",
                            tint = tokens.textMuted,
                            modifier = Modifier.size(20.dp),
                        )
                    }

                    IconButton(
                        onClick = onPromote,
                        modifier = Modifier.testTag("island_promote_${island.id}"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.BookmarkAdd,
                            contentDescription = "Arquivar ilha na Biblioteca",
                            tint = tokens.tertiary,
                            modifier = Modifier.size(20.dp),
                        )
                    }

                    if (confirmDelete) {
                        Surface(
                            modifier = Modifier
                                .clip(tokens.buttonShape)
                                .clickable {
                                    confirmDelete = false
                                    onDelete()
                                }
                                .testTag("island_delete_confirm_${island.id}"),
                            shape = tokens.buttonShape,
                            color = tokens.error,
                        ) {
                            Row(
                                modifier = Modifier
                                    .heightIn(min = 36.dp)
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Delete,
                                    contentDescription = "Confirmar exclusão",
                                    tint = tokens.onPrimary,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = tokens.formatLabel("Confirmar"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = tokens.onPrimary,
                                )
                            }
                        }
                    } else {
                        IconButton(
                            onClick = { confirmDelete = true },
                            modifier = Modifier.testTag("island_delete_${island.id}"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Delete,
                                contentDescription = "Excluir ilha",
                                tint = tokens.error,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }

            // Expanded body with "+ Adicionar link" and tabs list
            AnimatedVisibility(visible = isExpanded) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    HorizontalDivider(
                        thickness = tokens.borderWidth,
                        color = tokens.border,
                    )

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(tokens.cardPadding),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        // Compact "+ Adicionar link" button
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("island_add_tab_${island.id}")
                                .clip(tokens.buttonShape)
                                .clickable(onClick = onAddTabClick),
                            shape = tokens.buttonShape,
                            color = tokens.surfaceElevated,
                            border = BorderStroke(tokens.borderWidth, tokens.border),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 44.dp)
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Add,
                                    contentDescription = null,
                                    tint = tokens.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = tokens.formatLabel("Adicionar link"),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = tokens.primary,
                                )
                            }
                        }

                        if (item.tabs.isEmpty()) {
                            Text(
                                text = "Nenhuma aba nesta ilha ainda.",
                                style = MaterialTheme.typography.bodySmall,
                                color = tokens.textMuted,
                                modifier = Modifier.padding(vertical = 6.dp),
                            )
                        } else {
                            item.tabs.forEachIndexed { index, tab ->
                                IslandTabRow(
                                    tab = tab,
                                    canMoveUp = index > 0,
                                    canMoveDown = index < item.tabs.lastIndex,
                                    onOpen = {
                                        openUrlInCustomTab(
                                            context = context,
                                            url = tab.url,
                                            toolbarColorArgb = tokens.surface.toArgb(),
                                        )
                                    },
                                    onCopy = {
                                        if (copyUrlToClipboard(context, tab.url)) {
                                            onCopyFeedback("URL copiada: ${tab.domain}")
                                        }
                                    },
                                    onMoveUp = { onMoveTabUp(tab.id) },
                                    onMoveDown = { onMoveTabDown(tab.id) },
                                    onRemove = { onRemoveTab(tab.id) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun IslandTabRow(
    tab: IslandTab,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onOpen: () -> Unit,
    onCopy: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRemove: () -> Unit,
) {
    val tokens = LocalAtollTokens.current

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("island_tab_row_${tab.id}")
            .clip(tokens.buttonShape)
            .clickable(onClick = onOpen),
        shape = tokens.buttonShape,
        color = tokens.surfaceElevated,
        border = BorderStroke(tokens.borderWidth, tokens.border),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = tokens.itemMinHeight)
                .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.Public,
                contentDescription = null,
                tint = tokens.primary,
                modifier = Modifier.size(18.dp),
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = tab.title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = tokens.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = tab.domain,
                    style = MaterialTheme.typography.labelSmall,
                    color = tokens.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            IconButton(
                onClick = onCopy,
                modifier = Modifier.size(36.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.ContentCopy,
                    contentDescription = "Copiar URL",
                    tint = tokens.textMuted,
                    modifier = Modifier.size(16.dp),
                )
            }

            IconButton(
                onClick = onMoveUp,
                enabled = canMoveUp,
                modifier = Modifier.size(36.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.ArrowUpward,
                    contentDescription = "Mover aba para cima",
                    tint = if (canMoveUp) tokens.textPrimary else tokens.border,
                    modifier = Modifier.size(16.dp),
                )
            }

            IconButton(
                onClick = onMoveDown,
                enabled = canMoveDown,
                modifier = Modifier.size(36.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.ArrowDownward,
                    contentDescription = "Mover aba para baixo",
                    tint = if (canMoveDown) tokens.textPrimary else tokens.border,
                    modifier = Modifier.size(16.dp),
                )
            }

            IconButton(
                onClick = onRemove,
                modifier = Modifier.size(36.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = "Remover aba",
                    tint = tokens.error,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}
