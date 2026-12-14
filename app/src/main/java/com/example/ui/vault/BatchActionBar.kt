package com.example.ui.vault

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.SelectAll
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalAtollTokens

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BatchActionBar(
    selectedCount: Int,
    onSelectAll: () -> Unit,
    onMoveClick: () -> Unit,
    onAddTagClick: () -> Unit,
    onConfirmDelete: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalAtollTokens.current
    var confirmDelete by remember(selectedCount) { mutableStateOf(false) }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("vault_batch_action_bar"),
        color = tokens.surface,
        border = BorderStroke(tokens.borderWidth, tokens.borderFocus),
        shadowElevation = if (tokens.surfaceStyle == "elevated") tokens.elevation else 0.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = tokens.formatLabel("$selectedCount selecionados"),
                    style = MaterialTheme.typography.labelLarge,
                    color = tokens.primary,
                )
                IconButton(
                    onClick = onClose,
                    modifier = Modifier
                        .size(36.dp)
                        .testTag("batch_close_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Fechar seleção",
                        tint = tokens.textMuted,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                BatchPillAction(
                    icon = Icons.Filled.SelectAll,
                    label = "Selecionar todos",
                    tint = tokens.textPrimary,
                    background = tokens.surfaceElevated,
                    border = tokens.border,
                    testTag = "batch_select_all",
                    onClick = onSelectAll,
                )
                BatchPillAction(
                    icon = Icons.AutoMirrored.Filled.DriveFileMove,
                    label = "Mover",
                    tint = tokens.primary,
                    background = tokens.surfaceElevated,
                    border = tokens.border,
                    testTag = "batch_move",
                    onClick = {
                        confirmDelete = false
                        onMoveClick()
                    },
                )
                BatchPillAction(
                    icon = Icons.AutoMirrored.Filled.Label,
                    label = "+ Tag",
                    tint = tokens.tertiary,
                    background = tokens.surfaceElevated,
                    border = tokens.border,
                    testTag = "batch_add_tag",
                    onClick = {
                        confirmDelete = false
                        onAddTagClick()
                    },
                )
                if (confirmDelete) {
                    BatchPillAction(
                        icon = Icons.Filled.Delete,
                        label = "Confirmar exclusão",
                        tint = tokens.onPrimary,
                        background = tokens.error,
                        border = tokens.error,
                        testTag = "batch_delete_confirm",
                        onClick = {
                            confirmDelete = false
                            onConfirmDelete()
                        },
                    )
                } else {
                    BatchPillAction(
                        icon = Icons.Filled.Delete,
                        label = "Excluir",
                        tint = tokens.error,
                        background = tokens.surfaceElevated,
                        border = tokens.error,
                        testTag = "batch_delete",
                        onClick = { confirmDelete = true },
                    )
                }
            }
        }
    }
}

@Composable
private fun BatchPillAction(
    icon: ImageVector,
    label: String,
    tint: Color,
    background: Color,
    border: Color,
    testTag: String,
    onClick: () -> Unit,
) {
    val tokens = LocalAtollTokens.current
    Surface(
        modifier = Modifier
            .testTag(testTag)
            .clip(tokens.buttonShape)
            .clickable(onClick = onClick),
        shape = tokens.buttonShape,
        color = background,
        border = BorderStroke(tokens.borderWidth, border),
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = 38.dp)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = tokens.formatLabel(label),
                style = MaterialTheme.typography.labelSmall,
                color = tint,
            )
        }
    }
}
