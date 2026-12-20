package com.example.ui.update

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.InstallMobile
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.settings.UpdateUiState
import com.example.ui.theme.LocalAtollTokens
import com.example.update.UpdateCheckResult
import java.util.Locale

@Composable
fun UpdateAvailableBanner(
    update: UpdateCheckResult.UpdateAvailable,
    onUpdateClick: () -> Unit,
    onDismissClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalAtollTokens.current

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("update_available_banner"),
        color = tokens.surfaceElevated,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.SystemUpdate,
                    contentDescription = null,
                    tint = tokens.primary,
                    modifier = Modifier.size(18.dp),
                )

                Text(
                    text = tokens.formatLabel(
                        stringResource(R.string.update_banner_title, update.version),
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = tokens.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )

                TextButton(
                    onClick = onDismissClick,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("update_banner_later_button"),
                ) {
                    Text(
                        text = tokens.formatLabel(stringResource(R.string.update_banner_action_later)),
                        style = MaterialTheme.typography.labelMedium,
                        color = tokens.textMuted,
                    )
                }

                Button(
                    onClick = onUpdateClick,
                    shape = tokens.buttonShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = tokens.primary,
                        contentColor = tokens.onPrimary,
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("update_banner_update_button"),
                ) {
                    Text(
                        text = tokens.formatLabel(stringResource(R.string.update_banner_action_update)),
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }

            HorizontalDivider(
                thickness = tokens.borderWidth,
                color = tokens.borderFocus,
            )
        }
    }
}

@Composable
fun UpdateReleaseDialog(
    updateState: UpdateUiState,
    onDownloadAndInstall: () -> Unit,
    onOpenUnknownSources: () -> Unit,
    onDismiss: () -> Unit,
) {
    val tokens = LocalAtollTokens.current
    val update = updateState.availableUpdate ?: return
    val hasDownloadedApk = updateState.downloadedApkFile?.exists() == true

    AlertDialog(
        onDismissRequest = {
            if (!updateState.isDownloading) onDismiss()
        },
        containerColor = tokens.surface,
        shape = tokens.cardShape,
        icon = {
            Icon(
                imageVector = Icons.Filled.SystemUpdate,
                contentDescription = null,
                tint = tokens.primary,
            )
        },
        title = {
            Text(
                text = tokens.formatLabel(stringResource(R.string.update_dialog_title, update.version)),
                style = MaterialTheme.typography.titleMedium,
                color = tokens.textPrimary,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = tokens.chipShape,
                        color = tokens.surfaceElevated,
                        border = BorderStroke(tokens.borderWidth, tokens.primary),
                    ) {
                        Text(
                            text = "v${updateState.currentVersion} → ${update.tagName}",
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.primary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                    if (update.apkSizeBytes > 0L) {
                        Text(
                            text = formatMegabytes(update.apkSizeBytes),
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.textMuted,
                        )
                    }
                }

                Text(
                    text = tokens.formatLabel(stringResource(R.string.update_dialog_notes_heading)),
                    style = MaterialTheme.typography.labelMedium,
                    color = tokens.textMuted,
                )

                Surface(
                    shape = tokens.buttonShape,
                    color = tokens.surfaceElevated,
                    border = BorderStroke(tokens.borderWidth, tokens.border),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = update.releaseNotes.ifBlank {
                            stringResource(R.string.update_dialog_notes_empty)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.textPrimary,
                        modifier = Modifier.padding(12.dp),
                    )
                }

                if (updateState.isDownloading) {
                    UpdateDownloadProgressBlock(
                        downloadedBytes = updateState.downloadedBytes,
                        totalBytes = updateState.totalBytes,
                        percent = updateState.downloadPercent,
                    )
                }

                if (updateState.needsInstallPermission) {
                    UnknownSourcesHintBox(onOpenUnknownSources = onOpenUnknownSources)
                }

                updateState.errorMessage?.let { err ->
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.error,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDownloadAndInstall,
                enabled = !updateState.isDownloading,
                shape = tokens.buttonShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = tokens.primary,
                    contentColor = tokens.onPrimary,
                ),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("update_dialog_download_button"),
            ) {
                Icon(
                    imageVector = if (hasDownloadedApk) Icons.Filled.InstallMobile else Icons.Filled.Download,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = tokens.formatLabel(
                        stringResource(
                            if (hasDownloadedApk) {
                                R.string.update_card_install_downloaded
                            } else {
                                R.string.update_card_download_install
                            },
                        ),
                    ),
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !updateState.isDownloading,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(
                    text = tokens.formatLabel(stringResource(R.string.update_dialog_close)),
                    color = tokens.textMuted,
                )
            }
        },
    )
}

@Composable
fun GitHubUpdatesSettingsCard(
    updateState: UpdateUiState,
    onSaveRepo: (String) -> Unit,
    onCheckNow: (String) -> Unit,
    onDownloadAndInstall: () -> Unit,
    onOpenUnknownSources: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalAtollTokens.current
    var repoDraft by remember { mutableStateOf(updateState.githubRepo) }

    LaunchedEffect(updateState.githubRepo) {
        if (repoDraft != updateState.githubRepo && !updateState.isChecking) {
            repoDraft = updateState.githubRepo
        }
    }

    val hasDownloadedApk = updateState.downloadedApkFile?.exists() == true

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("settings_card_updates"),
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
            // Card header
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.SystemUpdate,
                            contentDescription = null,
                            tint = tokens.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = tokens.formatLabel(
                                if (tokens.terminalChrome && tokens.statusPrefix.isNotEmpty()) {
                                    "${tokens.statusPrefix}${stringResource(R.string.update_card_title)}"
                                } else {
                                    stringResource(R.string.update_card_title)
                                },
                            ),
                            style = MaterialTheme.typography.titleMedium,
                            color = tokens.textPrimary,
                        )
                    }

                    Surface(
                        shape = tokens.chipShape,
                        color = tokens.surfaceElevated,
                        border = BorderStroke(tokens.borderWidth, tokens.border),
                    ) {
                        Text(
                            text = "v${updateState.currentVersion}",
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.primary,
                            modifier = Modifier
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                                .testTag("settings_update_version_badge"),
                        )
                    }
                }

                Text(
                    text = stringResource(R.string.update_card_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.textMuted,
                )
            }

            // Current version + editable GitHub repo field
            OutlinedTextField(
                value = repoDraft,
                onValueChange = { updated ->
                    repoDraft = updated
                    onSaveRepo(updated)
                },
                label = { Text(stringResource(R.string.update_card_repo_label)) },
                placeholder = { Text(stringResource(R.string.update_card_repo_placeholder)) },
                singleLine = true,
                enabled = !updateState.isChecking && !updateState.isDownloading,
                shape = tokens.buttonShape,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = tokens.borderFocus,
                    unfocusedBorderColor = tokens.border,
                    focusedTextColor = tokens.textPrimary,
                    unfocusedTextColor = tokens.textPrimary,
                    focusedLabelColor = tokens.primary,
                    unfocusedLabelColor = tokens.textMuted,
                    cursorColor = tokens.primary,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_update_repo_input"),
            )

            // Check now CTA
            OutlinedButton(
                onClick = { onCheckNow(repoDraft) },
                enabled = !updateState.isChecking && !updateState.isDownloading,
                shape = tokens.buttonShape,
                border = BorderStroke(tokens.borderWidth, tokens.border),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("settings_update_check_button"),
            ) {
                if (updateState.isChecking) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        color = tokens.primary,
                        strokeWidth = 2.dp,
                    )
                } else {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = null,
                        tint = tokens.primary,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = tokens.formatLabel(
                        stringResource(
                            if (updateState.isChecking) {
                                R.string.update_card_checking
                            } else {
                                R.string.update_card_check_now
                            },
                        ),
                    ),
                    color = tokens.textPrimary,
                )
            }

            // Up-to-date confirmation
            if (updateState.isUpToDate && updateState.availableUpdate == null) {
                Surface(
                    shape = tokens.buttonShape,
                    color = tokens.surfaceElevated,
                    border = BorderStroke(tokens.borderWidth, tokens.islandColor("green")),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_update_uptodate_box"),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CheckCircle,
                            contentDescription = null,
                            tint = tokens.islandColor("green"),
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = stringResource(
                                R.string.update_card_up_to_date,
                                updateState.currentVersion,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.textPrimary,
                        )
                    }
                }
            }

            // Error box
            updateState.errorMessage?.let { err ->
                Surface(
                    shape = tokens.buttonShape,
                    color = tokens.surfaceElevated,
                    border = BorderStroke(tokens.borderWidth, tokens.error),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_update_error_box"),
                ) {
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.error,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }

            // Available update details + progress + download/install button
            updateState.availableUpdate?.let { update ->
                Surface(
                    shape = tokens.buttonShape,
                    color = tokens.surfaceElevated,
                    border = BorderStroke(tokens.borderWidth, tokens.primary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_update_available_box"),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = tokens.formatLabel(
                                    stringResource(R.string.update_banner_title, update.version),
                                ),
                                style = MaterialTheme.typography.titleSmall,
                                color = tokens.primary,
                            )
                            if (update.apkSizeBytes > 0L) {
                                Text(
                                    text = formatMegabytes(update.apkSizeBytes),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = tokens.textMuted,
                                )
                            }
                        }

                        Text(
                            text = update.releaseNotes.ifBlank {
                                stringResource(R.string.update_dialog_notes_empty)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.textPrimary,
                        )

                        if (updateState.isDownloading) {
                            UpdateDownloadProgressBlock(
                                downloadedBytes = updateState.downloadedBytes,
                                totalBytes = updateState.totalBytes,
                                percent = updateState.downloadPercent,
                            )
                        }

                        if (updateState.needsInstallPermission) {
                            UnknownSourcesHintBox(onOpenUnknownSources = onOpenUnknownSources)
                        }

                        Button(
                            onClick = onDownloadAndInstall,
                            enabled = !updateState.isDownloading,
                            shape = tokens.buttonShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = tokens.primary,
                                contentColor = tokens.onPrimary,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("settings_update_download_button"),
                        ) {
                            Icon(
                                imageVector = if (hasDownloadedApk) {
                                    Icons.Filled.InstallMobile
                                } else {
                                    Icons.Filled.Download
                                },
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = tokens.formatLabel(
                                    stringResource(
                                        if (hasDownloadedApk) {
                                            R.string.update_card_install_downloaded
                                        } else {
                                            R.string.update_card_download_install
                                        },
                                    ),
                                ),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UpdateDownloadProgressBlock(
    downloadedBytes: Long,
    totalBytes: Long,
    percent: Int,
) {
    val tokens = LocalAtollTokens.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("update_download_progress_block"),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (totalBytes > 0L) {
            LinearProgressIndicator(
                progress = { (percent.coerceIn(0, 100) / 100f) },
                modifier = Modifier.fillMaxWidth(),
                color = tokens.primary,
                trackColor = tokens.border,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.update_card_downloading, percent),
                    style = MaterialTheme.typography.labelSmall,
                    color = tokens.textPrimary,
                )
                Text(
                    text = "${formatMegabytes(downloadedBytes)} / ${formatMegabytes(totalBytes)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = tokens.textMuted,
                )
            }
        } else {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth(),
                color = tokens.primary,
                trackColor = tokens.border,
            )
            Text(
                text = stringResource(R.string.update_card_downloading_indeterminate),
                style = MaterialTheme.typography.labelSmall,
                color = tokens.textMuted,
            )
        }
    }
}

@Composable
private fun UnknownSourcesHintBox(
    onOpenUnknownSources: () -> Unit,
) {
    val tokens = LocalAtollTokens.current

    Surface(
        shape = tokens.buttonShape,
        color = tokens.surface,
        border = BorderStroke(tokens.borderWidth, tokens.islandColor("orange")),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Security,
                    contentDescription = null,
                    tint = tokens.islandColor("orange"),
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = stringResource(R.string.update_card_unknown_sources_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.textPrimary,
                )
            }

            OutlinedButton(
                onClick = onOpenUnknownSources,
                shape = tokens.buttonShape,
                border = BorderStroke(tokens.borderWidth, tokens.islandColor("orange")),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("update_open_unknown_sources_button"),
            ) {
                Text(
                    text = tokens.formatLabel(stringResource(R.string.update_card_open_permission)),
                    color = tokens.islandColor("orange"),
                )
            }
        }
    }
}

private fun formatMegabytes(bytes: Long): String {
    val mb = bytes.coerceAtLeast(0L).toDouble() / (1024.0 * 1024.0)
    return String.format(Locale.US, "%.1f MB", mb)
}
