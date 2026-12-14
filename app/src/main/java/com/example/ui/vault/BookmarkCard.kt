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
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import com.example.core.Bookmark
import com.example.ui.islands.atollTextFieldColors
import com.example.ui.theme.LocalAtollTokens
import com.example.ui.util.copyUrlToClipboard
import com.example.ui.util.openUrlInCustomTab

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BookmarkCard(
    bookmark: Bookmark,
    selectionMode: Boolean,
    isSelected: Boolean,
    onToggleSelect: () -> Unit,
    onToggleFavorite: () -> Unit,
    onSaveEdit: (
        title: String,
        folderPath: String,
        tags: List<String>,
        notes: String,
        isFavorite: Boolean,
    ) -> Unit,
    onDelete: () -> Unit,
    onCopyFeedback: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalAtollTokens.current
    val context = LocalContext.current

    var isEditing by remember(bookmark.id) { mutableStateOf(false) }
    var confirmDelete by remember(bookmark.id) { mutableStateOf(false) }

    var editTitle by remember(bookmark.id, isEditing) { mutableStateOf(bookmark.title) }
    var editFolder by remember(bookmark.id, isEditing) { mutableStateOf(bookmark.folderPath) }
    var editTagsText by remember(bookmark.id, isEditing) {
        mutableStateOf(bookmark.tags.joinToString(", "))
    }
    var editNotes by remember(bookmark.id, isEditing) { mutableStateOf(bookmark.notes) }
    var editFavorite by remember(bookmark.id, isEditing) { mutableStateOf(bookmark.isFavorite) }

    val borderColor = if (isSelected || isEditing) tokens.borderFocus else tokens.border

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("bookmark_card_${bookmark.id}")
            .clip(tokens.cardShape)
            .clickable(enabled = !isEditing) {
                if (selectionMode) {
                    onToggleSelect()
                } else {
                    openUrlInCustomTab(
                        context = context,
                        url = bookmark.url,
                        toolbarColorArgb = tokens.surface.toArgb(),
                    )
                }
            },
        shape = tokens.cardShape,
        color = if (isSelected) tokens.surfaceElevated else tokens.surface,
        border = BorderStroke(tokens.borderWidth, borderColor),
        shadowElevation = if (tokens.surfaceStyle == "elevated") tokens.elevation else 0.dp,
    ) {
        if (isEditing) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(tokens.cardPadding)
                    .testTag("bookmark_inline_editor_${bookmark.id}"),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = tokens.formatLabel("Editar favorito"),
                    style = MaterialTheme.typography.titleSmall,
                    color = tokens.primary,
                )

                OutlinedTextField(
                    value = editTitle,
                    onValueChange = { editTitle = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Título") },
                    singleLine = true,
                    shape = tokens.inputShape,
                    colors = atollTextFieldColors(),
                )

                OutlinedTextField(
                    value = editFolder,
                    onValueChange = { editFolder = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Pasta (ex.: Trabalho/Dev)") },
                    singleLine = true,
                    shape = tokens.inputShape,
                    colors = atollTextFieldColors(),
                )

                OutlinedTextField(
                    value = editTagsText,
                    onValueChange = { editTagsText = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Tags (separadas por vírgula)") },
                    singleLine = true,
                    shape = tokens.inputShape,
                    colors = atollTextFieldColors(),
                )

                OutlinedTextField(
                    value = editNotes,
                    onValueChange = { editNotes = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Notas") },
                    minLines = 2,
                    maxLines = 4,
                    shape = tokens.inputShape,
                    colors = atollTextFieldColors(),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Fixar favorito",
                        style = MaterialTheme.typography.bodyMedium,
                        color = tokens.textPrimary,
                    )
                    Switch(
                        checked = editFavorite,
                        onCheckedChange = { editFavorite = it },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = tokens.onPrimary,
                            checkedTrackColor = tokens.primary,
                            uncheckedThumbColor = tokens.textMuted,
                            uncheckedTrackColor = tokens.surfaceElevated,
                        ),
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                ) {
                    OutlinedButton(
                        onClick = { isEditing = false },
                        shape = tokens.buttonShape,
                        border = BorderStroke(tokens.borderWidth, tokens.border),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = tokens.textMuted),
                        modifier = Modifier.heightIn(min = 44.dp),
                    ) {
                        Text(tokens.formatLabel("Cancelar"))
                    }
                    Button(
                        onClick = {
                            val parsedTags = editTagsText
                                .split(',')
                                .map { it.trim() }
                                .filter { it.isNotEmpty() }
                            onSaveEdit(
                                editTitle.trim(),
                                editFolder.trim(),
                                parsedTags,
                                editNotes.trim(),
                                editFavorite,
                            )
                            isEditing = false
                        },
                        shape = tokens.buttonShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = tokens.primary,
                            contentColor = tokens.onPrimary,
                        ),
                        modifier = Modifier
                            .heightIn(min = 44.dp)
                            .testTag("bookmark_edit_save_${bookmark.id}"),
                    ) {
                        Text(tokens.formatLabel("Salvar"))
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(tokens.cardPadding),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (selectionMode) {
                        Checkbox(
                            checked = isSelected,
                            onCheckedChange = { onToggleSelect() },
                            colors = CheckboxDefaults.colors(
                                checkedColor = tokens.primary,
                                uncheckedColor = tokens.textMuted,
                                checkmarkColor = tokens.onPrimary,
                            ),
                            modifier = Modifier.testTag("bookmark_checkbox_${bookmark.id}"),
                        )
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = bookmark.title,
                            style = MaterialTheme.typography.titleSmall,
                            color = tokens.textPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Public,
                                    contentDescription = null,
                                    tint = tokens.textMuted,
                                    modifier = Modifier.size(13.dp),
                                )
                                Text(
                                    text = bookmark.domain,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = tokens.textMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Folder,
                                    contentDescription = null,
                                    tint = tokens.secondary,
                                    modifier = Modifier.size(13.dp),
                                )
                                Text(
                                    text = bookmark.folderPath,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = tokens.secondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        if (bookmark.notes.isNotBlank()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Description,
                                    contentDescription = "Possui notas",
                                    tint = tokens.tertiary,
                                    modifier = Modifier.size(13.dp),
                                )
                                Text(
                                    text = bookmark.notes,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = tokens.textMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }

                if (bookmark.tags.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        bookmark.tags.forEach { tag ->
                            Surface(
                                shape = tokens.chipShape,
                                color = tokens.surfaceElevated,
                                border = BorderStroke(tokens.borderWidth, tokens.border),
                            ) {
                                Text(
                                    text = "#${tokens.formatLabel(tag)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = tokens.textPrimary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                )
                            }
                        }
                    }
                }

                if (!selectionMode) {
                    HorizontalDivider(
                        thickness = tokens.borderWidth,
                        color = tokens.border,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.End,
                    ) {
                        IconButton(
                            onClick = onToggleFavorite,
                            modifier = Modifier.testTag("bookmark_star_${bookmark.id}"),
                        ) {
                            Icon(
                                imageVector = if (bookmark.isFavorite) {
                                    Icons.Filled.Star
                                } else {
                                    Icons.Outlined.StarBorder
                                },
                                contentDescription = if (bookmark.isFavorite) {
                                    "Remover dos fixados"
                                } else {
                                    "Fixar favorito"
                                },
                                tint = if (bookmark.isFavorite) {
                                    tokens.islandColor("yellow")
                                } else {
                                    tokens.textMuted
                                },
                                modifier = Modifier.size(20.dp),
                            )
                        }

                        IconButton(
                            onClick = {
                                if (copyUrlToClipboard(context, bookmark.url)) {
                                    onCopyFeedback("URL copiada: ${bookmark.domain}")
                                }
                            },
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ContentCopy,
                                contentDescription = "Copiar URL",
                                tint = tokens.textMuted,
                                modifier = Modifier.size(18.dp),
                            )
                        }

                        IconButton(
                            onClick = {
                                confirmDelete = false
                                isEditing = true
                            },
                            modifier = Modifier.testTag("bookmark_edit_${bookmark.id}"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Edit,
                                contentDescription = "Editar favorito",
                                tint = tokens.textMuted,
                                modifier = Modifier.size(18.dp),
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
                                    .testTag("bookmark_delete_confirm_${bookmark.id}"),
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
                                modifier = Modifier.testTag("bookmark_delete_${bookmark.id}"),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Delete,
                                    contentDescription = "Excluir favorito",
                                    tint = tokens.error,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
