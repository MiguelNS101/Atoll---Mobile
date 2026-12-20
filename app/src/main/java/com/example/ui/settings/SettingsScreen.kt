package com.example.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.sync.SyncManager
import com.example.ui.LiveThemePreviewCard
import com.example.ui.ThemeOptionCard
import com.example.ui.theme.AtollThemePack
import com.example.ui.theme.LocalAtollTokens
import com.example.ui.update.GitHubUpdatesSettingsCard

@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    availableThemes: List<AtollThemePack>,
    modifier: Modifier = Modifier,
    syncManager: SyncManager? = null,
) {
    val tokens = LocalAtollTokens.current
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val updateState by viewModel.updateState.collectAsStateWithLifecycle()

    // 4 strictly MIME-isolated SAF launchers (zero storage permissions needed)
    val exportHtmlLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/html"),
    ) { uri ->
        if (uri != null) {
            viewModel.exportNetscapeHtmlToUri(context, uri)
        }
    }

    val exportJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) {
            viewModel.exportBackupJsonToUri(context, uri)
        }
    }

    val importHtmlLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            viewModel.importNetscapeHtmlFromUri(context, uri)
        }
    }

    val importJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            viewModel.importBackupJsonFromUri(context, uri)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(tokens.bg),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
                .testTag("settings_screen_list"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(tokens.listGap),
        ) {
            // Inline feedback / progress banner
            if (state.isBusy || state.statusMessage != null) {
                item(key = "settings_status_banner") {
                    SettingsStatusBanner(
                        isBusy = state.isBusy,
                        message = state.statusMessage.orEmpty(),
                        isError = state.isError,
                        onDismiss = viewModel::clearStatus,
                    )
                }
            }

            // Card 1 — Aparência
            item(key = "card_appearance") {
                SettingsCardShell(
                    icon = Icons.Filled.Palette,
                    title = stringResource(R.string.settings_section_appearance),
                    subtitle = stringResource(R.string.settings_appearance_subtitle),
                    testTag = "settings_card_appearance",
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(tokens.listGap)) {
                        availableThemes.forEach { pack ->
                            ThemeOptionCard(
                                themePack = pack,
                                isSelected = pack.id == state.selectedThemeId,
                                onClick = { viewModel.selectTheme(pack.id) },
                            )
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        LiveThemePreviewCard()
                    }
                }
            }

            // Card 2 — Smart Organizer (Offline)
            item(key = "card_smart_organizer") {
                SettingsCardShell(
                    icon = Icons.Filled.AutoAwesome,
                    title = stringResource(R.string.settings_organizer_title),
                    subtitle = stringResource(
                        R.string.settings_organizer_counters,
                        state.totalBookmarksCount,
                        state.pendingCategorizationCount,
                    ),
                    testTag = "settings_card_organizer",
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = { viewModel.runSmartOrganizer(onlyPending = true) },
                            enabled = !state.isBusy && state.pendingCategorizationCount > 0,
                            shape = tokens.buttonShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = tokens.primary,
                                contentColor = tokens.onPrimary,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("settings_organize_pending_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AutoAwesome,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.size(8.dp))
                            Text(
                                text = tokens.formatLabel(
                                    stringResource(
                                        R.string.settings_organize_pending_button,
                                        state.pendingCategorizationCount,
                                    ),
                                ),
                            )
                        }

                        OutlinedButton(
                            onClick = { viewModel.runSmartOrganizer(onlyPending = false) },
                            enabled = !state.isBusy && state.totalBookmarksCount > 0,
                            shape = tokens.buttonShape,
                            border = BorderStroke(tokens.borderWidth, tokens.border),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("settings_organize_all_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.RestartAlt,
                                contentDescription = null,
                                tint = tokens.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.size(8.dp))
                            Text(
                                text = tokens.formatLabel(stringResource(R.string.settings_organize_all_button)),
                                color = tokens.textPrimary,
                            )
                        }

                        Text(
                            text = stringResource(R.string.settings_organizer_custom_folders_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.textMuted,
                        )
                    }
                }
            }

            // Card 3 — Backup & Migração (Local / Google Drive)
            item(key = "card_backup_migration") {
                SettingsCardShell(
                    icon = Icons.Filled.CloudQueue,
                    title = stringResource(R.string.settings_backup_title),
                    subtitle = stringResource(R.string.settings_backup_subtitle),
                    testTag = "settings_card_backup",
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = tokens.formatLabel(stringResource(R.string.settings_backup_import_heading)),
                            style = MaterialTheme.typography.labelMedium,
                            color = tokens.textMuted,
                        )

                        OutlinedButton(
                            onClick = {
                                importHtmlLauncher.launch(
                                    arrayOf("text/html", "application/xhtml+xml"),
                                )
                            },
                            enabled = !state.isBusy,
                            shape = tokens.buttonShape,
                            border = BorderStroke(tokens.borderWidth, tokens.border),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("settings_import_html_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Upload,
                                contentDescription = null,
                                tint = tokens.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.size(8.dp))
                            Text(
                                text = tokens.formatLabel(stringResource(R.string.settings_import_html_button)),
                                color = tokens.textPrimary,
                            )
                        }

                        OutlinedButton(
                            onClick = {
                                importJsonLauncher.launch(
                                    arrayOf("application/json", "text/plain"),
                                )
                            },
                            enabled = !state.isBusy,
                            shape = tokens.buttonShape,
                            border = BorderStroke(tokens.borderWidth, tokens.border),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("settings_import_json_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Upload,
                                contentDescription = null,
                                tint = tokens.secondary,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.size(8.dp))
                            Text(
                                text = tokens.formatLabel(stringResource(R.string.settings_import_json_button)),
                                color = tokens.textPrimary,
                            )
                        }

                        HorizontalDivider(thickness = tokens.borderWidth, color = tokens.border)

                        Text(
                            text = tokens.formatLabel(stringResource(R.string.settings_backup_export_heading)),
                            style = MaterialTheme.typography.labelMedium,
                            color = tokens.textMuted,
                        )

                        Button(
                            onClick = { exportHtmlLauncher.launch("atoll_bookmarks.html") },
                            enabled = !state.isBusy,
                            shape = tokens.buttonShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = tokens.surfaceElevated,
                                contentColor = tokens.textPrimary,
                            ),
                            border = BorderStroke(tokens.borderWidth, tokens.border),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("settings_export_html_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Download,
                                contentDescription = null,
                                tint = tokens.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.size(8.dp))
                            Text(
                                text = tokens.formatLabel(stringResource(R.string.settings_export_html_button)),
                                color = tokens.textPrimary,
                            )
                        }

                        Button(
                            onClick = { exportJsonLauncher.launch("atoll_backup_v2.json") },
                            enabled = !state.isBusy,
                            shape = tokens.buttonShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = tokens.primary,
                                contentColor = tokens.onPrimary,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("settings_export_json_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Download,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.size(8.dp))
                            Text(
                                text = tokens.formatLabel(stringResource(R.string.settings_export_json_button)),
                            )
                        }
                    }
                }
            }

            // Card 4 — Sincronização (BYOB) & E2EE
            if (syncManager != null) {
                item(key = "card_sync_byob") {
                    SyncSettingsCard(
                        syncManager = syncManager,
                        pendingOutboxCount = state.pendingSyncOutboxCount,
                    )
                }
            }

            // Card 5 — Atualizações (GitHub Releases)
            item(key = "card_github_updates") {
                GitHubUpdatesSettingsCard(
                    updateState = updateState,
                    onSaveRepo = viewModel::saveUpdateGithubRepo,
                    onCheckNow = viewModel::checkForUpdatesNow,
                    onDownloadAndInstall = { viewModel.downloadAndInstallUpdate(context) },
                    onOpenUnknownSources = { viewModel.openUnknownSourcesSettings(context) },
                )
            }

            // Card 6 — Dispositivo Local & Boas-vindas
            item(key = "card_sync_about") {
                SettingsCardShell(
                    icon = Icons.Outlined.Info,
                    title = stringResource(R.string.settings_device_section),
                    subtitle = stringResource(R.string.settings_offline_mode_label),
                    testTag = "settings_card_sync_about",
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = tokens.buttonShape,
                            color = tokens.surfaceElevated,
                            border = BorderStroke(tokens.borderWidth, tokens.border),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                if (syncManager == null) {
                                    Text(
                                        text = tokens.formatLabel(
                                            stringResource(
                                                R.string.settings_outbox_pending_count,
                                                state.pendingSyncOutboxCount,
                                            ),
                                        ),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = tokens.primary,
                                        modifier = Modifier.testTag("settings_outbox_count_text"),
                                    )
                                }
                                Text(
                                    text = stringResource(
                                        R.string.settings_device_id_compact,
                                        summarizeDeviceId(state.deviceId),
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = tokens.textMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.testTag("settings_device_id_text"),
                                )
                            }
                        }

                        OutlinedButton(
                            onClick = viewModel::reopenOnboarding,
                            enabled = !state.isBusy,
                            shape = tokens.buttonShape,
                            border = BorderStroke(tokens.borderWidth, tokens.border),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("settings_reopen_onboarding_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Info,
                                contentDescription = null,
                                tint = tokens.tertiary,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.size(8.dp))
                            Text(
                                text = tokens.formatLabel(stringResource(R.string.settings_reopen_onboarding_button)),
                                color = tokens.textPrimary,
                            )
                        }
                    }
                }
            }

            item(key = "settings_bottom_spacer") {
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

@Composable
internal fun SettingsStatusBanner(
    isBusy: Boolean,
    message: String,
    isError: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalAtollTokens.current
    val accent = if (isError) tokens.error else tokens.primary
    val displayMessage = if (tokens.terminalChrome && tokens.statusPrefix.isNotEmpty()) {
        "${tokens.statusPrefix}$message"
    } else {
        message
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("settings_status_banner"),
        shape = tokens.cardShape,
        color = tokens.surfaceElevated,
        border = BorderStroke(tokens.borderWidth, accent),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (isBusy) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    color = accent,
                    strokeWidth = 2.dp,
                )
            }
            Text(
                text = displayMessage,
                style = MaterialTheme.typography.bodySmall,
                color = if (isError) tokens.error else tokens.textPrimary,
                modifier = Modifier.weight(1f),
            )
            if (!isBusy) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("settings_status_dismiss_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = stringResource(R.string.cd_dismiss_status),
                        tint = tokens.textMuted,
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsCardShell(
    icon: ImageVector,
    title: String,
    subtitle: String,
    testTag: String,
    content: @Composable () -> Unit,
) {
    val tokens = LocalAtollTokens.current

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag),
        shape = tokens.cardShape,
        color = tokens.surface,
        border = BorderStroke(tokens.borderWidth, tokens.border),
        shadowElevation = if (tokens.surfaceStyle == "elevated") tokens.elevation else 0.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(tokens.cardPadding),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = tokens.primary,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = tokens.formatLabel(
                            if (tokens.terminalChrome && tokens.statusPrefix.isNotEmpty()) {
                                "${tokens.statusPrefix}$title"
                            } else {
                                title
                            },
                        ),
                        style = MaterialTheme.typography.titleMedium,
                        color = tokens.textPrimary,
                    )
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.textMuted,
                )
            }

            content()
        }
    }
}

private fun summarizeDeviceId(deviceId: String): String {
    if (deviceId.isBlank()) return "…"
    return if (deviceId.length <= 22) {
        deviceId
    } else {
        "${deviceId.take(16)}…${deviceId.takeLast(4)}"
    }
}
