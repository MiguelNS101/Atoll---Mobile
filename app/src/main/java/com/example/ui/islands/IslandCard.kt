package com.example.ui.islands

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PauseCircleOutline
import androidx.compose.material.icons.filled.PlayCircleOutline
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.R
import com.example.core.Island
import com.example.core.IslandStatus
import com.example.core.IslandTab
import com.example.data.local.LocalSettingsRepository
import com.example.ui.theme.LocalAtollTokens
import com.example.ui.util.copyUrlToClipboard
import com.example.ui.util.openUrlInCustomTab
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun IslandCard(
    item: IslandWithTabs,
    isExpanded: Boolean,
    isFocused: Boolean,
    viewMode: String = LocalSettingsRepository.ISLANDS_VIEW_LIST,
    onToggleExpand: () -> Unit,
    onOpenIslandBrowser: (initialTabId: String?) -> Unit,
    onParkIsland: () -> Unit,
    onTogglePin: () -> Unit,
    onEdit: () -> Unit,
    onPromote: () -> Unit,
    onExportIsland: () -> Unit = {},
    onDelete: () -> Unit,
    onAddTabClick: () -> Unit,
    onMoveTabUp: (String) -> Unit,
    onMoveTabDown: (String) -> Unit,
    onReorderTabs: (List<String>) -> Unit = {},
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

                // Primary Island Actions: Restore / Open Browser, Park (when active), and Archive
                val isParked = island.status == IslandStatus.PARKED
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Surface(
                        modifier = Modifier
                            .clip(tokens.buttonShape)
                            .clickable {
                                onOpenIslandBrowser(item.tabs.firstOrNull()?.id)
                            }
                            .testTag("island_open_browser_${island.id}"),
                        shape = tokens.buttonShape,
                        color = tokens.primary,
                    ) {
                        Row(
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = if (isParked) {
                                    Icons.Filled.PlayCircleOutline
                                } else {
                                    Icons.Filled.Public
                                },
                                contentDescription = null,
                                tint = tokens.onPrimary,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = tokens.formatLabel(
                                    stringResource(
                                        if (isParked) R.string.island_action_restore else R.string.island_action_open,
                                    ),
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = tokens.onPrimary,
                            )
                        }
                    }

                    if (!isParked) {
                        Surface(
                            modifier = Modifier
                                .clip(tokens.buttonShape)
                                .clickable(onClick = onParkIsland)
                                .testTag("island_status_${island.id}"),
                            shape = tokens.buttonShape,
                            color = tokens.surfaceElevated,
                            border = BorderStroke(tokens.borderWidth, tokens.border),
                        ) {
                            Row(
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.PauseCircleOutline,
                                    contentDescription = null,
                                    tint = tokens.textPrimary,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = tokens.formatLabel(stringResource(R.string.island_action_park)),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = tokens.textPrimary,
                                )
                            }
                        }
                    }

                    Surface(
                        modifier = Modifier
                            .clip(tokens.buttonShape)
                            .clickable(onClick = onPromote)
                            .testTag("island_promote_${island.id}"),
                        shape = tokens.buttonShape,
                        color = tokens.surfaceElevated,
                        border = BorderStroke(tokens.borderWidth, tokens.border),
                    ) {
                        Row(
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.BookmarkAdd,
                                contentDescription = null,
                                tint = tokens.tertiary,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = tokens.formatLabel(stringResource(R.string.island_action_archive)),
                                style = MaterialTheme.typography.labelMedium,
                                color = tokens.textPrimary,
                            )
                        }
                    }
                }

                // Secondary utility icons (Pin, Edit, Export, Delete — full 48dp touch targets)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.End,
                ) {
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
                        onClick = onExportIsland,
                        modifier = Modifier.testTag("island_export_${island.id}"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Download,
                            contentDescription = stringResource(R.string.islands_export_single_cd),
                            tint = tokens.secondary,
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
                                    .heightIn(min = 48.dp)
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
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

            // Expanded body with "+ Adicionar link" and List or Grid tabs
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
                                    .heightIn(min = 48.dp)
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
                            if (item.tabs.size > 1) {
                                Text(
                                    text = stringResource(R.string.islands_drag_reorder_hint),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = tokens.textMuted,
                                )
                            }

                            if (viewMode == LocalSettingsRepository.ISLANDS_VIEW_GRID) {
                                ReorderableTabGrid(
                                    tabs = item.tabs,
                                    accentColor = accentColor,
                                    onOpen = { tab ->
                                        onOpenIslandBrowser(tab.id)
                                    },
                                    onOpenExternal = { tab ->
                                        openUrlInCustomTab(
                                            context = context,
                                            url = tab.url,
                                            toolbarColorArgb = tokens.surface.toArgb(),
                                        )
                                    },
                                    onCopy = { tab ->
                                        if (copyUrlToClipboard(context, tab.url)) {
                                            onCopyFeedback("URL copiada: ${tab.domain}")
                                        }
                                    },
                                    onMoveUp = onMoveTabUp,
                                    onMoveDown = onMoveTabDown,
                                    onReorder = onReorderTabs,
                                    onRemove = onRemoveTab,
                                )
                            } else {
                                ReorderableTabList(
                                    tabs = item.tabs,
                                    onOpen = { tab ->
                                        onOpenIslandBrowser(tab.id)
                                    },
                                    onOpenExternal = { tab ->
                                        openUrlInCustomTab(
                                            context = context,
                                            url = tab.url,
                                            toolbarColorArgb = tokens.surface.toArgb(),
                                        )
                                    },
                                    onCopy = { tab ->
                                        if (copyUrlToClipboard(context, tab.url)) {
                                            onCopyFeedback("URL copiada: ${tab.domain}")
                                        }
                                    },
                                    onMoveUp = onMoveTabUp,
                                    onMoveDown = onMoveTabDown,
                                    onReorder = onReorderTabs,
                                    onRemove = onRemoveTab,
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
private fun ReorderableTabList(
    tabs: List<IslandTab>,
    onOpen: (IslandTab) -> Unit,
    onOpenExternal: (IslandTab) -> Unit,
    onCopy: (IslandTab) -> Unit,
    onMoveUp: (String) -> Unit,
    onMoveDown: (String) -> Unit,
    onReorder: (List<String>) -> Unit,
    onRemove: (String) -> Unit,
) {
    val tokens = LocalAtollTokens.current
    val haptics = LocalHapticFeedback.current
    val gapPx = with(LocalDensity.current) { 8.dp.toPx() }

    var draggingIndex by remember(tabs) { mutableIntStateOf(-1) }
    var targetIndex by remember(tabs) { mutableIntStateOf(-1) }
    var dragOffsetY by remember(tabs) { mutableFloatStateOf(0f) }
    var rowHeightPx by remember { mutableFloatStateOf(160f) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        tabs.forEachIndexed { index, tab ->
            val isDragging = draggingIndex == index
            val isDropTarget = draggingIndex >= 0 && targetIndex == index && !isDragging

            IslandTabRow(
                tab = tab,
                canMoveUp = index > 0,
                canMoveDown = index < tabs.lastIndex,
                isDragging = isDragging,
                isDropTarget = isDropTarget,
                showDragHandle = tabs.size > 1,
                onOpen = { onOpen(tab) },
                onOpenExternal = { onOpenExternal(tab) },
                onCopy = { onCopy(tab) },
                onMoveUp = { onMoveUp(tab.id) },
                onMoveDown = { onMoveDown(tab.id) },
                onRemove = { onRemove(tab.id) },
                modifier = Modifier
                    .zIndex(if (isDragging) 2f else 0f)
                    .onSizeChanged { size ->
                        if (size.height > 0) {
                            rowHeightPx = size.height.toFloat()
                        }
                    }
                    .graphicsLayer {
                        if (isDragging) {
                            translationY = dragOffsetY
                            scaleX = 1.02f
                            scaleY = 1.02f
                            shadowElevation = 12f
                        }
                    }
                    .pointerInput(tabs, index) {
                        if (tabs.size <= 1) return@pointerInput
                        detectDragGesturesAfterLongPress(
                            onDragStart = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                draggingIndex = index
                                targetIndex = index
                                dragOffsetY = 0f
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                dragOffsetY += dragAmount.y
                                val step = (rowHeightPx + gapPx).coerceAtLeast(1f)
                                val deltaSlots = (dragOffsetY / step).roundToInt()
                                targetIndex = (index + deltaSlots).coerceIn(0, tabs.lastIndex)
                            },
                            onDragEnd = {
                                val from = draggingIndex
                                val to = targetIndex
                                draggingIndex = -1
                                targetIndex = -1
                                dragOffsetY = 0f
                                if (from >= 0 && to >= 0 && from != to && from in tabs.indices && to in tabs.indices) {
                                    val reordered = tabs.map { it.id }.toMutableList()
                                    val moved = reordered.removeAt(from)
                                    reordered.add(to, moved)
                                    onReorder(reordered)
                                }
                            },
                            onDragCancel = {
                                draggingIndex = -1
                                targetIndex = -1
                                dragOffsetY = 0f
                            },
                        )
                    },
            )
        }
    }
}

@Composable
private fun ReorderableTabGrid(
    tabs: List<IslandTab>,
    accentColor: Color,
    onOpen: (IslandTab) -> Unit,
    onOpenExternal: (IslandTab) -> Unit,
    onCopy: (IslandTab) -> Unit,
    onMoveUp: (String) -> Unit,
    onMoveDown: (String) -> Unit,
    onReorder: (List<String>) -> Unit,
    onRemove: (String) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val gapPx = with(LocalDensity.current) { 10.dp.toPx() }

    var draggingIndex by remember(tabs) { mutableIntStateOf(-1) }
    var targetIndex by remember(tabs) { mutableIntStateOf(-1) }
    var dragOffsetX by remember(tabs) { mutableFloatStateOf(0f) }
    var dragOffsetY by remember(tabs) { mutableFloatStateOf(0f) }
    var cellWidthPx by remember { mutableFloatStateOf(300f) }
    var cellHeightPx by remember { mutableFloatStateOf(260f) }

    val rows = remember(tabs) { tabs.chunked(2) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("island_tabs_grid"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        rows.forEachIndexed { rowIndex, rowTabs ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                rowTabs.forEachIndexed { colIndex, tab ->
                    val index = rowIndex * 2 + colIndex
                    val isDragging = draggingIndex == index
                    val isDropTarget = draggingIndex >= 0 && targetIndex == index && !isDragging

                    IslandTabGridCard(
                        tab = tab,
                        accentColor = accentColor,
                        canMoveUp = index > 0,
                        canMoveDown = index < tabs.lastIndex,
                        isDragging = isDragging,
                        isDropTarget = isDropTarget,
                        showDragHandle = tabs.size > 1,
                        onOpen = { onOpen(tab) },
                        onOpenExternal = { onOpenExternal(tab) },
                        onCopy = { onCopy(tab) },
                        onMoveUp = { onMoveUp(tab.id) },
                        onMoveDown = { onMoveDown(tab.id) },
                        onRemove = { onRemove(tab.id) },
                        modifier = Modifier
                            .weight(1f)
                            .zIndex(if (isDragging) 2f else 0f)
                            .onSizeChanged { size ->
                                if (size.width > 0) cellWidthPx = size.width.toFloat()
                                if (size.height > 0) cellHeightPx = size.height.toFloat()
                            }
                            .graphicsLayer {
                                if (isDragging) {
                                    translationX = dragOffsetX
                                    translationY = dragOffsetY
                                    scaleX = 1.03f
                                    scaleY = 1.03f
                                    shadowElevation = 14f
                                }
                            }
                            .pointerInput(tabs, index) {
                                if (tabs.size <= 1) return@pointerInput
                                detectDragGesturesAfterLongPress(
                                    onDragStart = {
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        draggingIndex = index
                                        targetIndex = index
                                        dragOffsetX = 0f
                                        dragOffsetY = 0f
                                    },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        dragOffsetX += dragAmount.x
                                        dragOffsetY += dragAmount.y
                                        val colStep = (cellWidthPx + gapPx).coerceAtLeast(1f)
                                        val rowStep = (cellHeightPx + gapPx).coerceAtLeast(1f)
                                        val deltaCol = (dragOffsetX / colStep).roundToInt()
                                        val deltaRow = (dragOffsetY / rowStep).roundToInt()
                                        val newCol = (colIndex + deltaCol).coerceIn(0, 1)
                                        val newRow = (rowIndex + deltaRow).coerceAtLeast(0)
                                        targetIndex = (newRow * 2 + newCol).coerceIn(0, tabs.lastIndex)
                                    },
                                    onDragEnd = {
                                        val from = draggingIndex
                                        val to = targetIndex
                                        draggingIndex = -1
                                        targetIndex = -1
                                        dragOffsetX = 0f
                                        dragOffsetY = 0f
                                        if (from >= 0 && to >= 0 && from != to && from in tabs.indices && to in tabs.indices) {
                                            val reordered = tabs.map { it.id }.toMutableList()
                                            val moved = reordered.removeAt(from)
                                            reordered.add(to, moved)
                                            onReorder(reordered)
                                        }
                                    },
                                    onDragCancel = {
                                        draggingIndex = -1
                                        targetIndex = -1
                                        dragOffsetX = 0f
                                        dragOffsetY = 0f
                                    },
                                )
                            },
                    )
                }

                if (rowTabs.size == 1) {
                    Spacer(modifier = Modifier.weight(1f))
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
    isDragging: Boolean,
    isDropTarget: Boolean,
    showDragHandle: Boolean,
    onOpen: () -> Unit,
    onOpenExternal: () -> Unit,
    onCopy: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalAtollTokens.current
    var menuExpanded by remember(tab.id) { mutableStateOf(false) }

    val borderColor = when {
        isDragging -> tokens.primary
        isDropTarget -> tokens.borderFocus
        else -> tokens.border
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("island_tab_row_${tab.id}")
            .clip(tokens.buttonShape)
            .clickable(onClick = onOpen),
        shape = tokens.buttonShape,
        color = if (isDragging) tokens.surface else tokens.surfaceElevated,
        border = BorderStroke(
            width = if (isDragging || isDropTarget) {
                (tokens.borderWidth.value.coerceAtLeast(1f) + 1f).dp
            } else {
                tokens.borderWidth
            },
            color = borderColor,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = tokens.itemMinHeight.coerceAtLeast(52.dp))
                .padding(start = 8.dp, end = 2.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (showDragHandle) {
                Icon(
                    imageVector = Icons.Filled.DragIndicator,
                    contentDescription = null,
                    tint = if (isDragging) tokens.primary else tokens.textMuted,
                    modifier = Modifier.size(18.dp),
                )
            }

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

            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.testTag("island_tab_menu_${tab.id}"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.MoreVert,
                        contentDescription = stringResource(R.string.islands_tab_more_actions_cd),
                        tint = tokens.textMuted,
                        modifier = Modifier.size(20.dp),
                    )
                }

                TabActionsMenu(
                    expanded = menuExpanded,
                    canMoveUp = canMoveUp,
                    canMoveDown = canMoveDown,
                    onDismiss = { menuExpanded = false },
                    onOpenExternal = onOpenExternal,
                    onCopy = onCopy,
                    onMoveUp = onMoveUp,
                    onMoveDown = onMoveDown,
                    onRemove = onRemove,
                )
            }
        }
    }
}

@Composable
private fun IslandTabGridCard(
    tab: IslandTab,
    accentColor: Color,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    isDragging: Boolean,
    isDropTarget: Boolean,
    showDragHandle: Boolean,
    onOpen: () -> Unit,
    onOpenExternal: () -> Unit,
    onCopy: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalAtollTokens.current
    var menuExpanded by remember(tab.id) { mutableStateOf(false) }

    val monogram = remember(tab.domain, tab.title) {
        val seed = tab.domain.removePrefix("www.").ifBlank { tab.title }
        seed.firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()?.toString() ?: "A"
    }

    val borderColor = when {
        isDragging -> tokens.primary
        isDropTarget -> tokens.borderFocus
        else -> tokens.border
    }

    Surface(
        modifier = modifier
            .testTag("island_tab_grid_${tab.id}")
            .clip(tokens.buttonShape)
            .clickable(onClick = onOpen),
        shape = tokens.buttonShape,
        color = if (isDragging) tokens.surface else tokens.surfaceElevated,
        border = BorderStroke(
            width = if (isDragging || isDropTarget) {
                (tokens.borderWidth.value.coerceAtLeast(1f) + 1f).dp
            } else {
                tokens.borderWidth
            },
            color = borderColor,
        ),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Stylized preview header tinted by island accent
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(68.dp)
                    .background(accentColor.copy(alpha = 0.14f))
                    .padding(start = 10.dp, end = 2.dp, top = 6.dp, bottom = 6.dp),
            ) {
                Row(
                    modifier = Modifier.align(Alignment.CenterStart),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(accentColor.copy(alpha = 0.22f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = monogram,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = accentColor,
                        )
                    }
                    Surface(
                        shape = tokens.chipShape,
                        color = tokens.surface.copy(alpha = 0.92f),
                        border = BorderStroke(tokens.borderWidth, tokens.border),
                        modifier = Modifier.weight(1f, fill = false),
                    ) {
                        Text(
                            text = tab.domain,
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                        )
                    }
                    Spacer(modifier = Modifier.width(36.dp))
                }

                Box(modifier = Modifier.align(Alignment.TopEnd)) {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.testTag("island_tab_grid_menu_${tab.id}"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.MoreVert,
                            contentDescription = stringResource(R.string.islands_tab_more_actions_cd),
                            tint = tokens.textMuted,
                            modifier = Modifier.size(18.dp),
                        )
                    }

                    TabActionsMenu(
                        expanded = menuExpanded,
                        canMoveUp = canMoveUp,
                        canMoveDown = canMoveDown,
                        onDismiss = { menuExpanded = false },
                        onOpenExternal = onOpenExternal,
                        onCopy = onCopy,
                        onMoveUp = onMoveUp,
                        onMoveDown = onMoveDown,
                        onRemove = onRemove,
                    )
                }
            }

            // Title & subtle drag grip footer
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 66.dp)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = tab.title,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    color = tokens.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )

                if (showDragHandle) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DragIndicator,
                            contentDescription = null,
                            tint = if (isDragging) tokens.primary else tokens.textMuted,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TabActionsMenu(
    expanded: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onDismiss: () -> Unit,
    onOpenExternal: () -> Unit,
    onCopy: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRemove: () -> Unit,
) {
    val tokens = LocalAtollTokens.current
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        containerColor = tokens.surface,
    ) {
        DropdownMenuItem(
            text = { Text(stringResource(R.string.island_tab_open_chrome), color = tokens.textPrimary) },
            leadingIcon = {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                    contentDescription = null,
                    tint = tokens.primary,
                    modifier = Modifier.size(18.dp),
                )
            },
            onClick = {
                onDismiss()
                onOpenExternal()
            },
        )
        DropdownMenuItem(
            text = { Text("Copiar URL", color = tokens.textPrimary) },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Filled.ContentCopy,
                    contentDescription = null,
                    tint = tokens.textMuted,
                    modifier = Modifier.size(18.dp),
                )
            },
            onClick = {
                onDismiss()
                onCopy()
            },
        )
        DropdownMenuItem(
            text = {
                Text(
                    "Mover para cima",
                    color = if (canMoveUp) tokens.textPrimary else tokens.textMuted,
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Filled.ArrowUpward,
                    contentDescription = null,
                    tint = if (canMoveUp) tokens.textPrimary else tokens.border,
                    modifier = Modifier.size(18.dp),
                )
            },
            enabled = canMoveUp,
            onClick = {
                onDismiss()
                onMoveUp()
            },
        )
        DropdownMenuItem(
            text = {
                Text(
                    "Mover para baixo",
                    color = if (canMoveDown) tokens.textPrimary else tokens.textMuted,
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Filled.ArrowDownward,
                    contentDescription = null,
                    tint = if (canMoveDown) tokens.textPrimary else tokens.border,
                    modifier = Modifier.size(18.dp),
                )
            },
            enabled = canMoveDown,
            onClick = {
                onDismiss()
                onMoveDown()
            },
        )
        DropdownMenuItem(
            text = { Text("Remover aba", color = tokens.error) },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = null,
                    tint = tokens.error,
                    modifier = Modifier.size(18.dp),
                )
            },
            onClick = {
                onDismiss()
                onRemove()
            },
        )
    }
}
