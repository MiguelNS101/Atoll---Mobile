package com.example.ui.islands

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.core.ColorToken
import com.example.core.Island
import com.example.data.repository.PromoteAfterAction
import com.example.ui.theme.LocalAtollTokens

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun IslandEditorDialog(
    initialIsland: Island?,
    onDismiss: () -> Unit,
    onSave: (name: String, colorToken: String) -> Unit,
) {
    val tokens = LocalAtollTokens.current
    var name by remember(initialIsland?.id) { mutableStateOf(initialIsland?.name.orEmpty()) }
    var selectedColor by remember(initialIsland?.id) {
        mutableStateOf(initialIsland?.colorToken?.wireValue ?: ColorToken.BLUE.wireValue)
    }
    val trimmed = name.trim()
    val isValid = trimmed.length in 1..80

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("island_editor_dialog"),
            shape = tokens.cardShape,
            color = tokens.surface,
            border = BorderStroke(tokens.borderWidth, tokens.border),
            shadowElevation = if (tokens.surfaceStyle == "elevated") tokens.elevation else 0.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(
                    text = tokens.formatLabel(
                        if (initialIsland == null) "Nova ilha" else "Editar ilha",
                    ),
                    style = MaterialTheme.typography.titleMedium,
                    color = tokens.textPrimary,
                )

                OutlinedTextField(
                    value = name,
                    onValueChange = { if (it.length <= 80) name = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("island_name_input"),
                    label = { Text("Nome da ilha") },
                    placeholder = { Text("Ex.: Pesquisa Android") },
                    singleLine = true,
                    shape = tokens.inputShape,
                    supportingText = {
                        Text(
                            text = "${trimmed.length}/80",
                            color = tokens.textMuted,
                            style = MaterialTheme.typography.labelSmall,
                        )
                    },
                    colors = atollTextFieldColors(),
                )

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = tokens.formatLabel("Cor da ilha"),
                        style = MaterialTheme.typography.labelMedium,
                        color = tokens.textMuted,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        tokens.islandColors.forEach { (tokenKey, color) ->
                            val isChosen = tokenKey == selectedColor
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .testTag("island_color_option_$tokenKey")
                                    .clip(tokens.chipShape)
                                    .background(color)
                                    .border(
                                        width = if (isChosen) 2.5.dp else tokens.borderWidth,
                                        color = if (isChosen) tokens.textPrimary else tokens.border,
                                        shape = tokens.chipShape,
                                    )
                                    .clickable(
                                        role = Role.RadioButton,
                                        onClick = { selectedColor = tokenKey },
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (isChosen) {
                                    Icon(
                                        imageVector = Icons.Filled.Check,
                                        contentDescription = tokenKey,
                                        tint = tokens.onPrimary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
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
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("island_editor_cancel"),
                    ) {
                        Text(tokens.formatLabel("Cancelar"))
                    }
                    Button(
                        onClick = { if (isValid) onSave(trimmed, selectedColor) },
                        enabled = isValid,
                        shape = tokens.buttonShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = tokens.primary,
                            contentColor = tokens.onPrimary,
                        ),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("island_editor_save"),
                    ) {
                        Text(tokens.formatLabel("Salvar"))
                    }
                }
            }
        }
    }
}

@Composable
fun AddTabDialog(
    islandName: String,
    onDismiss: () -> Unit,
    onSave: (url: String, title: String?) -> Unit,
) {
    val tokens = LocalAtollTokens.current
    var url by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    val isValid = url.trim().isNotEmpty()

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("add_tab_dialog"),
            shape = tokens.cardShape,
            color = tokens.surface,
            border = BorderStroke(tokens.borderWidth, tokens.border),
            shadowElevation = if (tokens.surfaceStyle == "elevated") tokens.elevation else 0.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = tokens.formatLabel("Adicionar link"),
                    style = MaterialTheme.typography.titleMedium,
                    color = tokens.textPrimary,
                )
                Text(
                    text = islandName,
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.textMuted,
                )

                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("add_tab_url_input"),
                    label = { Text("URL *") },
                    placeholder = { Text("https://exemplo.com/artigo") },
                    singleLine = true,
                    shape = tokens.inputShape,
                    colors = atollTextFieldColors(),
                )

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("add_tab_title_input"),
                    label = { Text("Título (opcional)") },
                    placeholder = { Text("Inferido automaticamente se vazio") },
                    singleLine = true,
                    shape = tokens.inputShape,
                    colors = atollTextFieldColors(),
                )

                Spacer(modifier = Modifier.height(4.dp))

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
                                onSave(url.trim(), title.trim().ifEmpty { null })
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
                            .testTag("add_tab_confirm"),
                    ) {
                        Text(tokens.formatLabel("Adicionar"))
                    }
                }
            }
        }
    }
}

@Composable
fun PromoteIslandDialog(
    island: Island,
    onDismiss: () -> Unit,
    onConfirm: (folderPath: String, afterAction: PromoteAfterAction) -> Unit,
) {
    val tokens = LocalAtollTokens.current
    val defaultPath = remember(island.id, island.name) {
        "Ilhas/" + island.name.replace("/", "-").trim()
    }
    var folderPath by remember(island.id, defaultPath) { mutableStateOf(defaultPath) }
    var afterAction by remember(island.id) { mutableStateOf(PromoteAfterAction.PARK) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("promote_island_dialog"),
            shape = tokens.cardShape,
            color = tokens.surface,
            border = BorderStroke(tokens.borderWidth, tokens.border),
            shadowElevation = if (tokens.surfaceStyle == "elevated") tokens.elevation else 0.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = tokens.formatLabel("Arquivar na Biblioteca"),
                    style = MaterialTheme.typography.titleMedium,
                    color = tokens.textPrimary,
                )

                OutlinedTextField(
                    value = folderPath,
                    onValueChange = { folderPath = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("promote_folder_input"),
                    label = { Text("Pasta de destino") },
                    singleLine = true,
                    shape = tokens.inputShape,
                    colors = atollTextFieldColors(),
                )

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = tokens.formatLabel("Após arquivar"),
                        style = MaterialTheme.typography.labelMedium,
                        color = tokens.textMuted,
                    )
                    val options = listOf(
                        PromoteAfterAction.KEEP to "Manter ilha ativa",
                        PromoteAfterAction.PARK to "Estacionar ilha",
                        PromoteAfterAction.DELETE to "Remover ilha",
                    )
                    options.forEach { (action, label) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(tokens.buttonShape)
                                .clickable(
                                    role = Role.RadioButton,
                                    onClick = { afterAction = action },
                                )
                                .padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = afterAction == action,
                                onClick = { afterAction = action },
                                colors = RadioButtonDefaults.colors(
                                    selectedColor = tokens.primary,
                                    unselectedColor = tokens.textMuted,
                                ),
                            )
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodyMedium,
                                color = tokens.textPrimary,
                            )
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
                        onClick = { onConfirm(folderPath.trim().ifEmpty { defaultPath }, afterAction) },
                        shape = tokens.buttonShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = tokens.primary,
                            contentColor = tokens.onPrimary,
                        ),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("promote_island_confirm"),
                    ) {
                        Text(tokens.formatLabel("Arquivar"))
                    }
                }
            }
        }
    }
}

@Composable
internal fun atollTextFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = LocalAtollTokens.current.textPrimary,
    unfocusedTextColor = LocalAtollTokens.current.textPrimary,
    focusedContainerColor = LocalAtollTokens.current.surfaceElevated,
    unfocusedContainerColor = LocalAtollTokens.current.surfaceElevated,
    focusedBorderColor = LocalAtollTokens.current.borderFocus,
    unfocusedBorderColor = LocalAtollTokens.current.border,
    focusedLabelColor = LocalAtollTokens.current.primary,
    unfocusedLabelColor = LocalAtollTokens.current.textMuted,
    focusedPlaceholderColor = LocalAtollTokens.current.textMuted,
    unfocusedPlaceholderColor = LocalAtollTokens.current.textMuted,
    cursorColor = LocalAtollTokens.current.primary,
)
