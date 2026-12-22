package com.example.ui.share

import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Language
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.AtollApp
import com.example.R
import com.example.core.ColorToken
import com.example.core.Island
import com.example.core.IslandStatus
import com.example.core.ParsedShareBatch
import com.example.core.ParsedShareLink
import com.example.core.parseSharedLinks
import com.example.ui.islands.atollTextFieldColors
import com.example.ui.theme.AtollTheme
import com.example.ui.theme.LocalAtollTokens
import com.example.ui.theme.ThemeRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Translucent overlay Share Target ("Enviar para Ilha") rendering a Material 3
 * ModalBottomSheet directly over the calling browser/app to send one or multiple
 * links to an existing or newly created Island in one tap.
 */
class ShareIslandActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val container = (application as AtollApp).container
        val (sharedTexts, sharedSubject) = extractSharedPayload(intent, applicationContext)

        val batch = parseSharedLinks(
            sharedTexts = sharedTexts,
            sharedSubject = sharedSubject,
            trackingParams = container.smartRules.trackingParams,
        )

        if (batch.links.isEmpty()) {
            Toast.makeText(
                applicationContext,
                "Atoll • Nenhum link encontrado",
                Toast.LENGTH_SHORT,
            ).show()
            finishWithoutAnimation()
            return
        }

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT),
        )

        setContent {
            val availableThemes = remember {
                container.themeRegistry.loadThemes(applicationContext)
            }
            val selectedThemeId by container.localSettings.selectedThemeId
                .collectAsStateWithLifecycle(initialValue = ThemeRegistry.DEFAULT_THEME_ID)
            val activeThemePack = remember(availableThemes, selectedThemeId) {
                container.themeRegistry.resolveTheme(availableThemes, selectedThemeId)
            }

            val islands by container.outboxRepository.observeActiveIslands()
                .collectAsStateWithLifecycle(initialValue = emptyList())
            val lastUsedIslandId by container.localSettings.lastUsedIslandId
                .collectAsStateWithLifecycle(initialValue = null)

            val scope = rememberCoroutineScope()
            var isSubmitting by remember { mutableStateOf(false) }

            AtollTheme(themePack = activeThemePack) {
                ShareToIslandBottomSheet(
                    batch = batch,
                    islands = islands,
                    lastUsedIslandId = lastUsedIslandId,
                    isSubmitting = isSubmitting,
                    onSelectIsland = { island, linksToSend, singleEditedTitle ->
                        if (isSubmitting || linksToSend.isEmpty()) return@ShareToIslandBottomSheet
                        isSubmitting = true
                        scope.launch {
                            try {
                                withContext(Dispatchers.IO) {
                                    val deviceId = container.localSettings.ensureDeviceId()
                                    val isSingle = linksToSend.size == 1
                                    for (link in linksToSend) {
                                        val tabTitle = if (isSingle) {
                                            singleEditedTitle.trim().ifBlank { link.title }
                                        } else {
                                            link.title
                                        }
                                        container.islandsUseCases.addTabToIsland(
                                            islandId = island.id,
                                            url = link.rawUrl,
                                            title = tabTitle,
                                            sourceDevice = deviceId,
                                        )
                                    }
                                    container.localSettings.setLastUsedIslandId(island.id)
                                }
                                val toastText = if (linksToSend.size == 1) {
                                    "Enviado para ${island.name}"
                                } else {
                                    "${linksToSend.size} abas enviadas para ${island.name}"
                                }
                                Toast.makeText(
                                    applicationContext,
                                    toastText,
                                    Toast.LENGTH_SHORT,
                                ).show()
                                finishWithoutAnimation()
                            } catch (_: Exception) {
                                isSubmitting = false
                                Toast.makeText(
                                    applicationContext,
                                    "Atoll • Não foi possível enviar o link",
                                    Toast.LENGTH_SHORT,
                                ).show()
                            }
                        }
                    },
                    onCreateAndSend = { newIslandName, colorToken, linksToSend, singleEditedTitle ->
                        if (isSubmitting || linksToSend.isEmpty()) return@ShareToIslandBottomSheet
                        val trimmedName = newIslandName.trim()
                        if (trimmedName.isEmpty()) return@ShareToIslandBottomSheet
                        isSubmitting = true
                        scope.launch {
                            try {
                                val createdIsland = withContext(Dispatchers.IO) {
                                    val deviceId = container.localSettings.ensureDeviceId()
                                    val created = container.islandsUseCases.createIsland(
                                        name = trimmedName,
                                        colorToken = colorToken,
                                    )
                                    val isSingle = linksToSend.size == 1
                                    for (link in linksToSend) {
                                        val tabTitle = if (isSingle) {
                                            singleEditedTitle.trim().ifBlank { link.title }
                                        } else {
                                            link.title
                                        }
                                        container.islandsUseCases.addTabToIsland(
                                            islandId = created.id,
                                            url = link.rawUrl,
                                            title = tabTitle,
                                            sourceDevice = deviceId,
                                        )
                                    }
                                    container.localSettings.setLastUsedIslandId(created.id)
                                    created
                                }
                                val toastText = if (linksToSend.size == 1) {
                                    "Enviado para ${createdIsland.name}"
                                } else {
                                    "${linksToSend.size} abas enviadas para ${createdIsland.name}"
                                }
                                Toast.makeText(
                                    applicationContext,
                                    toastText,
                                    Toast.LENGTH_SHORT,
                                ).show()
                                finishWithoutAnimation()
                            } catch (_: Exception) {
                                isSubmitting = false
                                Toast.makeText(
                                    applicationContext,
                                    "Atoll • Não foi possível criar a ilha",
                                    Toast.LENGTH_SHORT,
                                ).show()
                            }
                        }
                    },
                    onDismiss = { finishWithoutAnimation() },
                )
            }
        }
    }

    private fun finishWithoutAnimation() {
        finish()
        if (Build.VERSION.SDK_INT >= 34) {
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun ShareToIslandBottomSheet(
    batch: ParsedShareBatch,
    islands: List<Island>,
    lastUsedIslandId: String?,
    isSubmitting: Boolean,
    onSelectIsland: (island: Island, links: List<ParsedShareLink>, singleEditedTitle: String) -> Unit,
    onCreateAndSend: (
        name: String,
        colorToken: String,
        links: List<ParsedShareLink>,
        singleEditedTitle: String,
    ) -> Unit,
    onDismiss: () -> Unit,
) {
    val tokens = LocalAtollTokens.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var selectedLinks by remember(batch) { mutableStateOf(batch.links) }
    val isBatchMode = selectedLinks.size > 1
    val singleLink = selectedLinks.firstOrNull() ?: return

    var editedTitle by rememberSaveable(singleLink.normalized.canonicalUrl) {
        mutableStateOf(singleLink.title)
    }
    var showLinksPreview by rememberSaveable { mutableStateOf(true) }
    var showCreateForm by rememberSaveable { mutableStateOf(false) }
    var newIslandName by rememberSaveable { mutableStateOf("") }
    var selectedColorToken by rememberSaveable { mutableStateOf(ColorToken.BLUE.wireValue) }

    val suggestedBatchName = remember(batch.suggestedGroupName, selectedLinks) {
        resolveSuggestedIslandName(
            suggestedGroupName = batch.suggestedGroupName,
            links = selectedLinks,
        )
    }

    val orderedIslands = remember(islands, lastUsedIslandId) {
        if (lastUsedIslandId == null) {
            islands
        } else {
            val lastUsed = islands.firstOrNull { it.id == lastUsedIslandId }
            if (lastUsed != null) {
                listOf(lastUsed) + islands.filterNot { it.id == lastUsedIslandId }
            } else {
                islands
            }
        }
    }

    val hostLabel = remember(singleLink) { formatLinkHost(singleLink) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = tokens.cardShape,
        containerColor = tokens.surface,
        contentColor = tokens.textPrimary,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 12.dp, bottom = 6.dp)
                    .size(width = 36.dp, height = 4.dp)
                    .clip(CircleShape)
                    .background(tokens.border),
            )
        },
        modifier = Modifier.testTag("share_island_sheet"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Sheet Header
            val rawHeaderTitle = if (isBatchMode) {
                stringResource(R.string.share_island_batch_header, selectedLinks.size)
            } else {
                stringResource(R.string.share_island_sheet_title)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = tokens.formatLabel(
                        if (tokens.terminalChrome && tokens.commandPrefix.isNotEmpty()) {
                            "${tokens.commandPrefix}$rawHeaderTitle"
                        } else {
                            rawHeaderTitle
                        },
                    ),
                    style = MaterialTheme.typography.titleMedium,
                    color = tokens.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .testTag(if (isBatchMode) "share_island_batch_header" else "share_island_header"),
                )

                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("share_island_close_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = stringResource(R.string.cd_close_share_sheet),
                        tint = tokens.textMuted,
                    )
                }
            }

            if (isBatchMode) {
                // Multi-link collapsible & scrollable preview card with per-item remove button
                BatchLinksPreviewCard(
                    links = selectedLinks,
                    expanded = showLinksPreview,
                    enabled = !isSubmitting,
                    onToggleExpanded = { showLinksPreview = !showLinksPreview },
                    onRemoveLink = { linkToRemove ->
                        val updated = selectedLinks.filterNot {
                            it.normalized.canonicalUrl == linkToRemove.normalized.canonicalUrl
                        }
                        if (updated.isEmpty()) {
                            onDismiss()
                        } else {
                            selectedLinks = updated
                        }
                    },
                )

                // Prominent CTA to create a new island with all links in this batch
                Button(
                    onClick = {
                        if (!showCreateForm && newIslandName.isBlank()) {
                            newIslandName = suggestedBatchName
                        }
                        showCreateForm = !showCreateForm
                    },
                    enabled = !isSubmitting,
                    shape = tokens.buttonShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = tokens.primary,
                        contentColor = tokens.onPrimary,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("share_island_batch_create_button"),
                ) {
                    Text(
                        text = tokens.formatLabel(
                            stringResource(R.string.share_island_batch_create_button, selectedLinks.size),
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            } else {
                // Exact single-link preview card + editable title
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("share_island_preview_card"),
                    shape = tokens.cardShape,
                    color = tokens.surfaceElevated,
                    border = BorderStroke(tokens.borderWidth, tokens.border),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Language,
                                contentDescription = null,
                                tint = tokens.primary,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = hostLabel,
                                style = MaterialTheme.typography.labelLarge,
                                color = tokens.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        Text(
                            text = singleLink.normalized.canonicalUrl,
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )

                        OutlinedTextField(
                            value = editedTitle,
                            onValueChange = { editedTitle = it },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("share_island_title_input"),
                            singleLine = true,
                            shape = tokens.inputShape,
                            colors = atollTextFieldColors(),
                            label = {
                                Text(
                                    text = stringResource(R.string.share_island_title_label),
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            },
                        )
                    }
                }

                // Inline "+ Nova ilha" toggle button (single-link mode)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = tokens.formatLabel(stringResource(R.string.tab_islands)),
                        style = MaterialTheme.typography.labelMedium,
                        color = tokens.textMuted,
                    )

                    Surface(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("share_island_new_button")
                            .clip(tokens.buttonShape)
                            .clickable(
                                enabled = !isSubmitting,
                                role = Role.Button,
                                onClick = { showCreateForm = !showCreateForm },
                            ),
                        shape = tokens.buttonShape,
                        color = if (showCreateForm) tokens.primary else tokens.surfaceElevated,
                        border = BorderStroke(
                            tokens.borderWidth,
                            if (showCreateForm) tokens.primary else tokens.border,
                        ),
                    ) {
                        Row(
                            modifier = Modifier
                                .heightIn(min = 38.dp)
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Add,
                                contentDescription = null,
                                tint = if (showCreateForm) tokens.onPrimary else tokens.primary,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = tokens.formatLabel(stringResource(R.string.share_island_new_button)),
                                style = MaterialTheme.typography.labelMedium,
                                color = if (showCreateForm) tokens.onPrimary else tokens.textPrimary,
                            )
                        }
                    }
                }
            }

            // Inline mini-form to create a new Island and insert the tab(s) in one tap
            AnimatedVisibility(visible = showCreateForm) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("share_island_create_form"),
                    shape = tokens.cardShape,
                    color = tokens.surfaceElevated,
                    border = BorderStroke(tokens.borderWidth, tokens.borderFocus),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedTextField(
                            value = newIslandName,
                            onValueChange = { if (it.length <= 80) newIslandName = it },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("share_island_new_name_input"),
                            singleLine = true,
                            shape = tokens.inputShape,
                            colors = atollTextFieldColors(),
                            label = {
                                Text(
                                    text = stringResource(R.string.share_island_new_name_label),
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            },
                        )

                        // 8-color swatch selector strictly from tokens.islandColors
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            tokens.islandColors.forEach { (tokenKey, swatchColor) ->
                                val isSelected = tokenKey == selectedColorToken
                                Box(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .size(36.dp)
                                        .testTag("share_island_color_$tokenKey")
                                        .semantics { contentDescription = tokenKey }
                                        .clip(CircleShape)
                                        .background(swatchColor)
                                        .border(
                                            width = if (isSelected) 3.dp else tokens.borderWidth,
                                            color = if (isSelected) tokens.textPrimary else tokens.border,
                                            shape = CircleShape,
                                        )
                                        .clickable(
                                            enabled = !isSubmitting,
                                            role = Role.RadioButton,
                                            onClick = { selectedColorToken = tokenKey },
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Filled.Check,
                                            contentDescription = null,
                                            tint = tokens.onPrimary,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedButton(
                                onClick = { showCreateForm = false },
                                enabled = !isSubmitting,
                                shape = tokens.buttonShape,
                                border = BorderStroke(tokens.borderWidth, tokens.border),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp),
                            ) {
                                Text(
                                    text = tokens.formatLabel(stringResource(R.string.share_island_cancel)),
                                    color = tokens.textPrimary,
                                )
                            }
                            Button(
                                onClick = {
                                    onCreateAndSend(
                                        newIslandName,
                                        selectedColorToken,
                                        selectedLinks,
                                        editedTitle,
                                    )
                                },
                                enabled = !isSubmitting && newIslandName.trim().isNotEmpty(),
                                shape = tokens.buttonShape,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = tokens.primary,
                                    contentColor = tokens.onPrimary,
                                ),
                                modifier = Modifier
                                    .weight(1.4f)
                                    .heightIn(min = 48.dp)
                                    .testTag("share_island_create_submit"),
                            ) {
                                Text(
                                    text = tokens.formatLabel(stringResource(R.string.share_island_create_and_send)),
                                )
                            }
                        }
                    }
                }
            }

            HorizontalDivider(thickness = tokens.borderWidth, color = tokens.border)

            if (isBatchMode) {
                Text(
                    text = tokens.formatLabel(stringResource(R.string.tab_islands)),
                    style = MaterialTheme.typography.labelMedium,
                    color = tokens.textMuted,
                )
            }

            // Quick list of Islands (with lastUsedIslandId pinned at top)
            if (orderedIslands.isEmpty()) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 24.dp)
                        .testTag("share_island_empty_list"),
                    shape = tokens.cardShape,
                    color = tokens.surfaceElevated,
                    border = BorderStroke(tokens.borderWidth, tokens.border),
                ) {
                    Text(
                        text = stringResource(
                            if (isBatchMode) {
                                R.string.share_island_batch_empty_hint
                            } else {
                                R.string.share_island_empty_hint
                            },
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = tokens.textMuted,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = if (isBatchMode) 240.dp else 320.dp)
                        .testTag("share_island_list"),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(
                        items = orderedIslands,
                        key = { it.id },
                    ) { island ->
                        val isLastUsed = island.id == lastUsedIslandId
                        val accentColor = tokens.islandColors[island.colorToken.wireValue]
                            ?: tokens.primary

                        ShareIslandRow(
                            island = island,
                            accentColor = accentColor,
                            isLastUsed = isLastUsed,
                            enabled = !isSubmitting,
                            onClick = { onSelectIsland(island, selectedLinks, editedTitle) },
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))
        }
    }
}

@Composable
private fun BatchLinksPreviewCard(
    links: List<ParsedShareLink>,
    expanded: Boolean,
    enabled: Boolean,
    onToggleExpanded: () -> Unit,
    onRemoveLink: (ParsedShareLink) -> Unit,
) {
    val tokens = LocalAtollTokens.current

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("share_island_batch_preview_card"),
        shape = tokens.cardShape,
        color = tokens.surfaceElevated,
        border = BorderStroke(tokens.borderWidth, tokens.border),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("share_island_batch_preview_toggle")
                    .clickable(
                        enabled = enabled,
                        role = Role.Button,
                        onClick = onToggleExpanded,
                    )
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Language,
                        contentDescription = null,
                        tint = tokens.primary,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = tokens.formatLabel(
                            stringResource(
                                if (expanded) {
                                    R.string.share_island_batch_preview_hide
                                } else {
                                    R.string.share_island_batch_preview_show
                                },
                                links.size,
                            ),
                        ),
                        style = MaterialTheme.typography.labelLarge,
                        color = tokens.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Icon(
                    imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = null,
                    tint = tokens.textMuted,
                    modifier = Modifier.size(20.dp),
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    HorizontalDivider(thickness = tokens.borderWidth, color = tokens.border)
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 180.dp)
                            .testTag("share_island_batch_links_list"),
                    ) {
                        items(
                            items = links,
                            key = { it.normalized.canonicalUrl },
                        ) { link ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(1.dp),
                                ) {
                                    Text(
                                        text = link.title,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = tokens.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = formatLinkHost(link),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = tokens.textMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }

                                IconButton(
                                    onClick = { onRemoveLink(link) },
                                    enabled = enabled,
                                    modifier = Modifier.testTag(
                                        "share_island_batch_remove_${link.normalized.canonicalUrl.hashCode()}",
                                    ),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Close,
                                        contentDescription = stringResource(
                                            R.string.share_island_batch_remove_link_cd,
                                            link.title,
                                        ),
                                        tint = tokens.textMuted,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ShareIslandRow(
    island: Island,
    accentColor: Color,
    isLastUsed: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val tokens = LocalAtollTokens.current
    val statusText = if (island.status == IslandStatus.ACTIVE) {
        stringResource(R.string.island_status_active)
    } else {
        stringResource(R.string.island_status_parked)
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 54.dp)
            .testTag("share_island_row_${island.id}")
            .clip(tokens.buttonShape)
            .clickable(
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            ),
        shape = tokens.buttonShape,
        color = tokens.surfaceElevated,
        border = BorderStroke(
            width = tokens.borderWidth,
            color = if (isLastUsed) tokens.borderFocus else tokens.border,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(accentColor),
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = island.name,
                        style = MaterialTheme.typography.bodyMedium,
                        color = tokens.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )

                    if (isLastUsed) {
                        Surface(
                            modifier = Modifier.testTag("share_island_last_used_chip"),
                            shape = tokens.chipShape,
                            color = tokens.surface,
                            border = BorderStroke(tokens.borderWidth, tokens.borderFocus),
                        ) {
                            Text(
                                text = tokens.formatLabel(
                                    stringResource(R.string.share_island_last_used_badge),
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = tokens.primary,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                }

                Text(
                    text = tokens.formatLabel(statusText),
                    style = MaterialTheme.typography.labelSmall,
                    color = tokens.textMuted,
                )
            }

            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = tokens.textMuted,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

private fun formatLinkHost(link: ParsedShareLink): String =
    if (link.normalized.subdomain != "@") {
        "${link.normalized.subdomain}.${link.normalized.domain}"
    } else {
        link.normalized.domain
    }

private fun resolveSuggestedIslandName(
    suggestedGroupName: String?,
    links: List<ParsedShareLink>,
): String {
    val explicit = suggestedGroupName?.trim().orEmpty()
    if (explicit.isNotEmpty()) return explicit.take(80)

    val counts = LinkedHashMap<String, Int>()
    for (link in links) {
        val domain = link.normalized.domain.trim()
        if (domain.isNotEmpty()) {
            counts[domain] = (counts[domain] ?: 0) + 1
        }
    }
    val topDomain = counts.entries.maxByOrNull { it.value }?.key.orEmpty()
    return topDomain.take(80)
}
