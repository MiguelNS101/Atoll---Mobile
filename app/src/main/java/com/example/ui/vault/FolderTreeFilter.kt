package com.example.ui.vault

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.outlined.Folder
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.FolderTreeNode
import com.example.ui.theme.LocalAtollTokens

@Composable
fun FolderTreeFilter(
    nodes: List<FolderTreeNode>,
    totalBookmarkCount: Int,
    selectedFolderPath: String?,
    onSelectFolder: (String?) -> Unit,
    onOpenFolderAsIsland: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalAtollTokens.current
    var expandedPaths by remember { mutableStateOf<Set<String>>(emptySet()) }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("vault_folder_tree"),
        shape = tokens.cardShape,
        color = tokens.surface,
        border = BorderStroke(tokens.borderWidth, tokens.border),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            // "Todas as pastas" root option
            val allSelected = selectedFolderPath == null
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("folder_tree_all")
                    .clip(tokens.buttonShape)
                    .clickable { onSelectFolder(null) },
                shape = tokens.buttonShape,
                color = if (allSelected) tokens.surfaceElevated else tokens.surface,
                border = if (allSelected) BorderStroke(tokens.borderWidth, tokens.borderFocus) else null,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 42.dp)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = if (allSelected) Icons.Filled.FolderOpen else Icons.Outlined.Folder,
                            contentDescription = null,
                            tint = if (allSelected) tokens.primary else tokens.textMuted,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = tokens.formatLabel("Todas as pastas"),
                            style = MaterialTheme.typography.labelLarge,
                            color = if (allSelected) tokens.primary else tokens.textPrimary,
                        )
                    }
                    Surface(
                        shape = tokens.chipShape,
                        color = tokens.bg,
                        border = BorderStroke(tokens.borderWidth, tokens.border),
                    ) {
                        Text(
                            text = "$totalBookmarkCount",
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.textMuted,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                        )
                    }
                }
            }

            if (nodes.isEmpty()) {
                Text(
                    text = "Nenhuma pasta criada ainda.",
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.textMuted,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                )
            } else {
                nodes.forEach { node ->
                    FolderTreeNodeItem(
                        node = node,
                        depth = 0,
                        selectedFolderPath = selectedFolderPath,
                        expandedPaths = expandedPaths,
                        onToggleExpand = { path ->
                            expandedPaths = if (path in expandedPaths) {
                                expandedPaths - path
                            } else {
                                expandedPaths + path
                            }
                        },
                        onSelectFolder = onSelectFolder,
                        onOpenFolderAsIsland = onOpenFolderAsIsland,
                    )
                }
            }
        }
    }
}

@Composable
private fun FolderTreeNodeItem(
    node: FolderTreeNode,
    depth: Int,
    selectedFolderPath: String?,
    expandedPaths: Set<String>,
    onToggleExpand: (String) -> Unit,
    onSelectFolder: (String?) -> Unit,
    onOpenFolderAsIsland: (String) -> Unit,
) {
    val tokens = LocalAtollTokens.current
    val isSelected = selectedFolderPath == node.fullPath
    val hasChildren = node.children.isNotEmpty()
    val isExpanded = node.fullPath in expandedPaths

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = (depth * 14).dp)
            .testTag("folder_node_${node.fullPath}")
            .clip(tokens.buttonShape)
            .clickable { onSelectFolder(if (isSelected) null else node.fullPath) },
        shape = tokens.buttonShape,
        color = if (isSelected) tokens.surfaceElevated else tokens.surface,
        border = if (isSelected) BorderStroke(tokens.borderWidth, tokens.borderFocus) else null,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 42.dp)
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (hasChildren) {
                IconButton(
                    onClick = { onToggleExpand(node.fullPath) },
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = if (isExpanded) Icons.Filled.ExpandMore else Icons.Filled.ChevronRight,
                        contentDescription = if (isExpanded) "Recolher pasta" else "Expandir pasta",
                        tint = tokens.textMuted,
                        modifier = Modifier.size(18.dp),
                    )
                }
            } else {
                Spacer(modifier = Modifier.width(32.dp))
            }

            Icon(
                imageVector = if (isSelected) Icons.Filled.FolderOpen else Icons.Filled.Folder,
                contentDescription = null,
                tint = if (isSelected) tokens.primary else tokens.secondary,
                modifier = Modifier.size(18.dp),
            )

            Spacer(modifier = Modifier.width(4.dp))

            Text(
                text = node.name,
                style = MaterialTheme.typography.bodyMedium,
                color = if (isSelected) tokens.primary else tokens.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )

            Surface(
                shape = tokens.chipShape,
                color = tokens.bg,
                border = BorderStroke(tokens.borderWidth, tokens.border),
            ) {
                Text(
                    text = "${node.totalCount}",
                    style = MaterialTheme.typography.labelSmall,
                    color = tokens.textMuted,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }

            // Compact "Abrir como Ilha" button
            Surface(
                modifier = Modifier
                    .testTag("folder_open_as_island_${node.fullPath}")
                    .clip(tokens.chipShape)
                    .clickable { onOpenFolderAsIsland(node.fullPath) },
                shape = tokens.chipShape,
                color = tokens.surfaceElevated,
                border = BorderStroke(tokens.borderWidth, tokens.border),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Layers,
                        contentDescription = "Abrir pasta ${node.name} como Ilha",
                        tint = tokens.tertiary,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = tokens.formatLabel("Ilha"),
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.tertiary,
                    )
                }
            }
        }
    }

    if (hasChildren && isExpanded) {
        node.children.forEach { child ->
            FolderTreeNodeItem(
                node = child,
                depth = depth + 1,
                selectedFolderPath = selectedFolderPath,
                expandedPaths = expandedPaths,
                onToggleExpand = onToggleExpand,
                onSelectFolder = onSelectFolder,
                onOpenFolderAsIsland = onOpenFolderAsIsland,
            )
        }
    }
}
