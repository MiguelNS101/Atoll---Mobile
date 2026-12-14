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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.ui.islands.atollTextFieldColors
import com.example.ui.theme.LocalAtollTokens

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddBookmarkDialog(
    existingFolders: List<String>,
    onDismiss: () -> Unit,
    onSave: (
        url: String,
        title: String?,
        folderPath: String?,
        extraTags: List<String>,
        notes: String,
        isFavorite: Boolean,
    ) -> Unit,
) {
    val tokens = LocalAtollTokens.current
    var url by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    var folderPath by remember { mutableStateOf("") }
    var extraTags by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var isFavorite by remember { mutableStateOf(false) }

    val isValid = url.trim().isNotEmpty()

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("add_bookmark_dialog"),
            shape = tokens.cardShape,
            color = tokens.surface,
            border = BorderStroke(tokens.borderWidth, tokens.border),
            shadowElevation = if (tokens.surfaceStyle == "elevated") tokens.elevation else 0.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = tokens.formatLabel("Novo favorito"),
                    style = MaterialTheme.typography.titleMedium,
                    color = tokens.textPrimary,
                )

                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("add_bookmark_url_input"),
                    label = { Text("URL *") },
                    placeholder = { Text("https://exemplo.com/guia") },
                    singleLine = true,
                    shape = tokens.inputShape,
                    colors = atollTextFieldColors(),
                )

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Título (opcional)") },
                    singleLine = true,
                    shape = tokens.inputShape,
                    colors = atollTextFieldColors(),
                )

                OutlinedTextField(
                    value = folderPath,
                    onValueChange = { folderPath = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Pasta (opcional — Smart Organizer se vazio)") },
                    placeholder = { Text("Ex.: Trabalho/Dev") },
                    singleLine = true,
                    shape = tokens.inputShape,
                    colors = atollTextFieldColors(),
                )

                if (existingFolders.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        existingFolders.take(8).forEach { suggestion ->
                            Surface(
                                modifier = Modifier
                                    .clip(tokens.chipShape)
                                    .clickable { folderPath = suggestion },
                                shape = tokens.chipShape,
                                color = tokens.surfaceElevated,
                                border = BorderStroke(tokens.borderWidth, tokens.border),
                            ) {
                                Text(
                                    text = suggestion,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = tokens.textMuted,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                )
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = extraTags,
                    onValueChange = { extraTags = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Tags extras (vírgula)") },
                    singleLine = true,
                    shape = tokens.inputShape,
                    colors = atollTextFieldColors(),
                )

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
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
                        checked = isFavorite,
                        onCheckedChange = { isFavorite = it },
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
                        onClick = onDismiss,
                        shape = tokens.buttonShape,
                        border = BorderStroke(tokens.borderWidth, tokens.border),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = tokens.textMuted),
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(tokens.formatLabel("Cancelar"))
                    }
                    Button(
                        onClick = {
                            if (isValid) {
                                val parsedTags = extraTags
                                    .split(',')
                                    .map { it.trim() }
                                    .filter { it.isNotEmpty() }
                                onSave(
                                    url.trim(),
                                    title.trim().ifEmpty { null },
                                    folderPath.trim().ifEmpty { null },
                                    parsedTags,
                                    notes.trim(),
                                    isFavorite,
                                )
                            }
                        },
                        enabled = isValid,
                        shape = tokens.buttonShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = tokens.primary,
                            contentColor = tokens.onPrimary,
                        ),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("add_bookmark_confirm"),
                    ) {
                        Text(tokens.formatLabel("Salvar"))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BatchMoveDialog(
    selectedCount: Int,
    existingFolders: List<String>,
    onDismiss: () -> Unit,
    onConfirm: (targetFolderPath: String) -> Unit,
) {
    val tokens = LocalAtollTokens.current
    var targetFolder by remember { mutableStateOf("") }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("batch_move_dialog"),
            shape = tokens.cardShape,
            color = tokens.surface,
            border = BorderStroke(tokens.borderWidth, tokens.border),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = tokens.formatLabel("Mover $selectedCount favoritos"),
                    style = MaterialTheme.typography.titleMedium,
                    color = tokens.textPrimary,
                )

                OutlinedTextField(
                    value = targetFolder,
                    onValueChange = { targetFolder = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Pasta de destino") },
                    placeholder = { Text("Geral ou Trabalho/Dev") },
                    singleLine = true,
                    shape = tokens.inputShape,
                    colors = atollTextFieldColors(),
                )

                if (existingFolders.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        existingFolders.take(10).forEach { folder ->
                            Surface(
                                modifier = Modifier
                                    .clip(tokens.chipShape)
                                    .clickable { targetFolder = folder },
                                shape = tokens.chipShape,
                                color = tokens.surfaceElevated,
                                border = BorderStroke(tokens.borderWidth, tokens.border),
                            ) {
                                Text(
                                    text = folder,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = tokens.textPrimary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        shape = tokens.buttonShape,
                        border = BorderStroke(tokens.borderWidth, tokens.border),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = tokens.textMuted),
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(tokens.formatLabel("Cancelar"))
                    }
                    Button(
                        onClick = { onConfirm(targetFolder.trim().ifEmpty { "Geral" }) },
                        shape = tokens.buttonShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = tokens.primary,
                            contentColor = tokens.onPrimary,
                        ),
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(tokens.formatLabel("Mover"))
                    }
                }
            }
        }
    }
}

@Composable
fun BatchTagsDialog(
    selectedCount: Int,
    onDismiss: () -> Unit,
    onConfirm: (extraTags: List<String>) -> Unit,
) {
    val tokens = LocalAtollTokens.current
    var rawTags by remember { mutableStateOf("") }
    val parsed = rawTags.split(',').map { it.trim() }.filter { it.isNotEmpty() }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("batch_tags_dialog"),
            shape = tokens.cardShape,
            color = tokens.surface,
            border = BorderStroke(tokens.borderWidth, tokens.border),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = tokens.formatLabel("Adicionar tags ($selectedCount)"),
                    style = MaterialTheme.typography.titleMedium,
                    color = tokens.textPrimary,
                )

                OutlinedTextField(
                    value = rawTags,
                    onValueChange = { rawTags = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Tags separadas por vírgula") },
                    placeholder = { Text("kotlin, leitura, sprint") },
                    singleLine = true,
                    shape = tokens.inputShape,
                    colors = atollTextFieldColors(),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        shape = tokens.buttonShape,
                        border = BorderStroke(tokens.borderWidth, tokens.border),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = tokens.textMuted),
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(tokens.formatLabel("Cancelar"))
                    }
                    Button(
                        onClick = { if (parsed.isNotEmpty()) onConfirm(parsed) },
                        enabled = parsed.isNotEmpty(),
                        shape = tokens.buttonShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = tokens.primary,
                            contentColor = tokens.onPrimary,
                        ),
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(tokens.formatLabel("Aplicar"))
                    }
                }
            }
        }
    }
}
