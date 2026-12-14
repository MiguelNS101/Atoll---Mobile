package com.example.ui.devices

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.VpnLock
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.lan.LanServerForegroundService
import com.example.lan.LanServerState
import com.example.lan.TransferFileMeta
import com.example.sync.SyncManager
import com.example.ui.theme.LocalAtollTokens
import java.util.Locale
import kotlinx.coroutines.launch

@Composable
fun DevicesScreen(
    viewModel: DevicesViewModel,
    modifier: Modifier = Modifier,
    syncManager: SyncManager? = null,
    onNavigateToSettings: () -> Unit = {},
) {
    val tokens = LocalAtollTokens.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    var pinDraft by rememberSaveable { mutableStateOf("") }
    var initializedPin by rememberSaveable { mutableStateOf(false) }
    var pendingExportFileName by remember { mutableStateOf<String?>(null) }
    var pendingDeleteFileName by remember { mutableStateOf<String?>(null) }
    var showQrScanner by remember { mutableStateOf(false) }
    var manualPairUri by rememberSaveable { mutableStateOf("") }

    LaunchedEffect(state.savedPin) {
        if (!initializedPin) {
            pinDraft = state.savedPin
            initializedPin = true
        }
    }

    LaunchedEffect(Unit) {
        viewModel.refreshAddresses()
        viewModel.refreshFiles()
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { _ ->
        // Even if the user denies POST_NOTIFICATIONS, ForegroundService still runs cleanly
        LanServerForegroundService.start(context)
    }

    val openDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            viewModel.importFileFromUri(context, uri)
        }
    }

    val createDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*"),
    ) { uri ->
        val fileName = pendingExportFileName
        pendingExportFileName = null
        if (uri != null && fileName != null) {
            viewModel.exportFileToUri(context, fileName, uri)
        }
    }

    val handleStartServer: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                LanServerForegroundService.start(context)
            }
        } else {
            LanServerForegroundService.start(context)
        }
    }

    val copyUrl: (String) -> Unit = { url ->
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText("Atoll LAN URL", url))
        viewModel.showFeedback(context.getString(R.string.devices_url_copied_feedback, url))
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(tokens.bg)
            .testTag("devices_screen"),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(tokens.listGap + 4.dp),
        ) {
            if (state.isBusy) {
                item(key = "devices_busy_indicator") {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth(),
                        color = tokens.primary,
                        trackColor = tokens.surfaceElevated,
                    )
                }
            }

            if (state.feedbackMessage != null || state.serverState.lastError != null) {
                item(key = "devices_feedback_banner") {
                    val message = state.feedbackMessage ?: state.serverState.lastError.orEmpty()
                    val isError = if (state.feedbackMessage != null) state.feedbackIsError else true
                    DevicesFeedbackBanner(
                        message = message,
                        isError = isError,
                        onDismiss = viewModel::dismissFeedback,
                    )
                }
            }

            // Card 1: LAN & Tailscale Server
            item(key = "devices_lan_server_card") {
                LanServerControlCard(
                    serverState = state.serverState,
                    pinDraft = pinDraft,
                    onPinDraftChange = { pinDraft = it },
                    onStartServer = handleStartServer,
                    onStopServer = { LanServerForegroundService.stop(context) },
                    onRefreshAddresses = viewModel::refreshAddresses,
                    onCopyUrl = copyUrl,
                    onApplyPin = { viewModel.applyPin(pinDraft) },
                    onRemovePin = {
                        pinDraft = ""
                        viewModel.removePin()
                    },
                )
            }

            // Card 2: File Transfer Hub
            item(key = "devices_file_hub_card") {
                FileTransferHubCard(
                    files = state.files,
                    pendingDeleteFileName = pendingDeleteFileName,
                    onAddFile = { openDocumentLauncher.launch(arrayOf("*/*")) },
                    onRefreshFiles = viewModel::refreshFiles,
                    onSaveCopy = { fileName ->
                        pendingExportFileName = fileName
                        createDocumentLauncher.launch(fileName)
                    },
                    onDeleteTap = { fileName ->
                        if (pendingDeleteFileName == fileName) {
                            pendingDeleteFileName = null
                            viewModel.deleteFile(fileName)
                        } else {
                            pendingDeleteFileName = fileName
                        }
                    },
                )
            }

            // Card 3: QR Code & atoll://pair Pairing
            item(key = "devices_qr_pairing_card") {
                QrPairingCard(
                    manualUri = manualPairUri,
                    onManualUriChange = { manualPairUri = it },
                    onOpenScanner = { showQrScanner = true },
                    onImportUri = { rawUri ->
                        val mgr = syncManager ?: return@QrPairingCard
                        scope.launch {
                            val result = mgr.applyPairingUri(rawUri)
                            result.onSuccess { payload ->
                                manualPairUri = ""
                                viewModel.showFeedback(
                                    context.getString(
                                        R.string.devices_qr_imported_feedback,
                                        payload.driver.wireValue,
                                    ),
                                )
                            }.onFailure { err ->
                                viewModel.showFeedback(
                                    err.message ?: "URI de pareamento inválida.",
                                    isError = true,
                                )
                            }
                        }
                    },
                    onCopyMyUri = {
                        val mgr = syncManager ?: return@QrPairingCard
                        scope.launch {
                            val uri = mgr.getPairingUri()
                            if (uri != null) {
                                val clipboard =
                                    context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                clipboard?.setPrimaryClip(ClipData.newPlainText("Atoll Pairing URI", uri))
                                viewModel.showFeedback(context.getString(R.string.devices_qr_copied_feedback))
                            } else {
                                viewModel.showFeedback(
                                    context.getString(R.string.devices_qr_not_configured_feedback),
                                    isError = true,
                                )
                            }
                        }
                    },
                    onOpenSyncSettings = onNavigateToSettings,
                )
            }
        }
    }

    if (showQrScanner) {
        QrScannerDialog(
            onQrDetected = { scannedUri ->
                showQrScanner = false
                val mgr = syncManager
                if (mgr != null) {
                    scope.launch {
                        val result = mgr.applyPairingUri(scannedUri)
                        result.onSuccess { payload ->
                            viewModel.showFeedback(
                                context.getString(
                                    R.string.devices_qr_imported_feedback,
                                    payload.driver.wireValue,
                                ),
                            )
                        }.onFailure { err ->
                            viewModel.showFeedback(
                                err.message ?: "QR Code de pareamento inválido.",
                                isError = true,
                            )
                        }
                    }
                }
            },
            onDismiss = { showQrScanner = false },
        )
    }
}

@Composable
private fun DevicesFeedbackBanner(
    message: String,
    isError: Boolean,
    onDismiss: () -> Unit,
) {
    val tokens = LocalAtollTokens.current
    val borderColor = if (isError) tokens.error else tokens.primary
    val textColor = if (isError) tokens.error else tokens.textPrimary

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("devices_feedback_banner"),
        shape = tokens.buttonShape,
        color = tokens.surfaceElevated,
        border = BorderStroke(tokens.borderWidth, borderColor),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = textColor,
                modifier = Modifier.weight(1f),
            )
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.minimumInteractiveComponentSize(),
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = stringResource(R.string.cd_dismiss_status),
                    tint = tokens.textMuted,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun LanServerControlCard(
    serverState: LanServerState,
    pinDraft: String,
    onPinDraftChange: (String) -> Unit,
    onStartServer: () -> Unit,
    onStopServer: () -> Unit,
    onRefreshAddresses: () -> Unit,
    onCopyUrl: (String) -> Unit,
    onApplyPin: () -> Unit,
    onRemovePin: () -> Unit,
) {
    val tokens = LocalAtollTokens.current
    val onlineColor = tokens.islandColor("green")
    val statusColor = if (serverState.isRunning) onlineColor else tokens.textMuted

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("devices_server_card"),
        shape = tokens.cardShape,
        color = tokens.surface,
        border = BorderStroke(
            tokens.borderWidth,
            if (serverState.isRunning) tokens.borderFocus else tokens.border,
        ),
        shadowElevation = if (tokens.surfaceStyle == "elevated") tokens.elevation else 0.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(tokens.cardPadding),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Card Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Router,
                        contentDescription = null,
                        tint = tokens.primary,
                        modifier = Modifier.size(22.dp),
                    )
                    Text(
                        text = tokens.formatLabel(stringResource(R.string.devices_server_title)),
                        style = MaterialTheme.typography.titleMedium,
                        color = tokens.textPrimary,
                    )
                }

                IconButton(
                    onClick = onRefreshAddresses,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("devices_refresh_ips_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = stringResource(R.string.devices_refresh_ips_cd),
                        tint = tokens.textMuted,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            Text(
                text = stringResource(R.string.devices_server_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = tokens.textMuted,
            )

            // Status Badges Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    modifier = Modifier.testTag("devices_server_status_badge"),
                    shape = tokens.chipShape,
                    color = tokens.surfaceElevated,
                    border = BorderStroke(tokens.borderWidth, statusColor),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(statusColor),
                        )
                        Text(
                            text = if (serverState.isRunning) {
                                stringResource(R.string.devices_status_online)
                            } else {
                                stringResource(R.string.devices_status_offline)
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = statusColor,
                        )
                    }
                }

                if (serverState.isRunning && serverState.port != null) {
                    Surface(
                        shape = tokens.chipShape,
                        color = tokens.surfaceElevated,
                        border = BorderStroke(tokens.borderWidth, tokens.border),
                    ) {
                        Text(
                            text = tokens.formatLabel(
                                stringResource(R.string.devices_port_badge, serverState.port),
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.textPrimary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }

                    Surface(
                        shape = tokens.chipShape,
                        color = tokens.surfaceElevated,
                        border = BorderStroke(tokens.borderWidth, tokens.border),
                    ) {
                        Text(
                            text = stringResource(
                                R.string.devices_clients_badge,
                                serverState.connectedClients,
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.textMuted,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }
            }

            // Primary Start / Stop CTA
            Button(
                onClick = if (serverState.isRunning) onStopServer else onStartServer,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("devices_server_toggle_button"),
                shape = tokens.buttonShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (serverState.isRunning) tokens.error else tokens.primary,
                    contentColor = tokens.onPrimary,
                ),
            ) {
                Icon(
                    imageVector = if (serverState.isRunning) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.size(8.dp))
                Text(
                    text = tokens.formatLabel(
                        if (serverState.isRunning) {
                            stringResource(R.string.devices_stop_server_button)
                        } else {
                            stringResource(R.string.devices_start_server_button)
                        },
                    ),
                    style = MaterialTheme.typography.labelLarge,
                )
            }

            // Copyable Access URLs (when online)
            if (serverState.isRunning) {
                HorizontalDivider(thickness = tokens.borderWidth, color = tokens.border)

                val wifiUrls = serverState.localUrls
                val tailscaleUrls = serverState.tailscaleUrls

                if (wifiUrls.isEmpty() && tailscaleUrls.isEmpty()) {
                    Text(
                        text = stringResource(R.string.devices_urls_none_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.textMuted,
                    )
                } else {
                    if (wifiUrls.isNotEmpty()) {
                        AddressGroupSection(
                            label = stringResource(R.string.devices_urls_wifi_label),
                            icon = Icons.Filled.Wifi,
                            urls = wifiUrls,
                            onCopyUrl = onCopyUrl,
                        )
                    }
                    if (tailscaleUrls.isNotEmpty()) {
                        AddressGroupSection(
                            label = stringResource(R.string.devices_urls_tailscale_label),
                            icon = Icons.Filled.VpnLock,
                            urls = tailscaleUrls,
                            onCopyUrl = onCopyUrl,
                        )
                    }
                }
            }

            // Optional PIN Section
            HorizontalDivider(thickness = tokens.borderWidth, color = tokens.border)

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = if (serverState.pinEnabled) Icons.Filled.Lock else Icons.Filled.LockOpen,
                        contentDescription = null,
                        tint = if (serverState.pinEnabled) tokens.primary else tokens.textMuted,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = tokens.formatLabel(stringResource(R.string.devices_pin_section_label)),
                        style = MaterialTheme.typography.titleSmall,
                        color = tokens.textPrimary,
                    )
                }

                Surface(
                    shape = tokens.chipShape,
                    color = tokens.surfaceElevated,
                    border = BorderStroke(
                        tokens.borderWidth,
                        if (serverState.pinEnabled) tokens.primary else tokens.border,
                    ),
                ) {
                    Text(
                        text = tokens.formatLabel(
                            if (serverState.pinEnabled) {
                                stringResource(R.string.devices_pin_active_badge)
                            } else {
                                stringResource(R.string.devices_pin_open_badge)
                            },
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (serverState.pinEnabled) tokens.primary else tokens.textMuted,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }

            OutlinedTextField(
                value = pinDraft,
                onValueChange = { next ->
                    if (next.length <= 32) {
                        onPinDraftChange(next)
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("devices_pin_input"),
                singleLine = true,
                shape = tokens.inputShape,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                placeholder = {
                    Text(
                        text = stringResource(R.string.devices_pin_placeholder),
                        color = tokens.textMuted,
                    )
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = tokens.borderFocus,
                    unfocusedBorderColor = tokens.border,
                    focusedTextColor = tokens.textPrimary,
                    unfocusedTextColor = tokens.textPrimary,
                    cursorColor = tokens.primary,
                    focusedContainerColor = tokens.bg,
                    unfocusedContainerColor = tokens.bg,
                ),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = onApplyPin,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("devices_apply_pin_button"),
                    shape = tokens.buttonShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = tokens.primary,
                        contentColor = tokens.onPrimary,
                    ),
                ) {
                    Text(
                        text = tokens.formatLabel(stringResource(R.string.devices_pin_apply_button)),
                        style = MaterialTheme.typography.labelMedium,
                    )
                }

                if (serverState.pinEnabled || pinDraft.isNotBlank()) {
                    OutlinedButton(
                        onClick = onRemovePin,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("devices_remove_pin_button"),
                        shape = tokens.buttonShape,
                        border = BorderStroke(tokens.borderWidth, tokens.border),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = tokens.textPrimary,
                        ),
                    ) {
                        Text(
                            text = tokens.formatLabel(stringResource(R.string.devices_pin_remove_button)),
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AddressGroupSection(
    label: String,
    icon: ImageVector,
    urls: List<String>,
    onCopyUrl: (String) -> Unit,
) {
    val tokens = LocalAtollTokens.current

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tokens.primary,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = tokens.formatLabel(label),
                style = MaterialTheme.typography.labelMedium,
                color = tokens.textMuted,
            )
        }

        urls.forEach { url ->
            val copyCd = stringResource(R.string.devices_copy_url_cd, url)
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .semantics { contentDescription = copyCd }
                    .clip(tokens.buttonShape)
                    .clickable(role = Role.Button, onClick = { onCopyUrl(url) }),
                shape = tokens.buttonShape,
                color = tokens.surfaceElevated,
                border = BorderStroke(tokens.borderWidth, tokens.border),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = url,
                        style = MaterialTheme.typography.bodyMedium,
                        color = tokens.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(modifier = Modifier.size(8.dp))
                    Icon(
                        imageVector = Icons.Filled.ContentCopy,
                        contentDescription = null,
                        tint = tokens.textMuted,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun FileTransferHubCard(
    files: List<TransferFileMeta>,
    pendingDeleteFileName: String?,
    onAddFile: () -> Unit,
    onRefreshFiles: () -> Unit,
    onSaveCopy: (String) -> Unit,
    onDeleteTap: (String) -> Unit,
) {
    val tokens = LocalAtollTokens.current

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("devices_file_hub_card"),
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.Filled.FolderOpen,
                        contentDescription = null,
                        tint = tokens.primary,
                        modifier = Modifier.size(22.dp),
                    )
                    Text(
                        text = tokens.formatLabel(stringResource(R.string.devices_files_title)),
                        style = MaterialTheme.typography.titleMedium,
                        color = tokens.textPrimary,
                    )
                }

                IconButton(
                    onClick = onRefreshFiles,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("devices_refresh_files_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = stringResource(R.string.devices_files_refresh_cd),
                        tint = tokens.textMuted,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            Text(
                text = stringResource(R.string.devices_files_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = tokens.textMuted,
            )

            OutlinedButton(
                onClick = onAddFile,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("devices_add_file_button"),
                shape = tokens.buttonShape,
                border = BorderStroke(tokens.borderWidth, tokens.borderFocus),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = tokens.primary,
                ),
            ) {
                Icon(
                    imageVector = Icons.Filled.UploadFile,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.size(8.dp))
                Text(
                    text = tokens.formatLabel(stringResource(R.string.devices_files_add_button)),
                    style = MaterialTheme.typography.labelLarge,
                )
            }

            if (files.isEmpty()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = tokens.buttonShape,
                    color = tokens.surfaceElevated,
                    border = BorderStroke(tokens.borderWidth, tokens.border),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = tokens.formatLabel(stringResource(R.string.devices_files_empty_title)),
                            style = MaterialTheme.typography.titleSmall,
                            color = tokens.textPrimary,
                        )
                        Text(
                            text = stringResource(R.string.devices_files_empty_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.textMuted,
                        )
                    }
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(tokens.listGap),
                ) {
                    files.forEach { file ->
                        val isConfirmingDelete = pendingDeleteFileName == file.name
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = tokens.buttonShape,
                            color = tokens.surfaceElevated,
                            border = BorderStroke(
                                tokens.borderWidth,
                                if (isConfirmingDelete) tokens.error else tokens.border,
                            ),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = file.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = tokens.textPrimary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = formatHumanFileSize(file.size),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = tokens.textMuted,
                                    )
                                }

                                IconButton(
                                    onClick = { onSaveCopy(file.name) },
                                    modifier = Modifier.minimumInteractiveComponentSize(),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Download,
                                        contentDescription = stringResource(
                                            R.string.devices_file_save_copy_cd,
                                            file.name,
                                        ),
                                        tint = tokens.primary,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }

                                if (isConfirmingDelete) {
                                    Surface(
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .clip(tokens.buttonShape)
                                            .clickable(
                                                role = Role.Button,
                                                onClick = { onDeleteTap(file.name) },
                                            ),
                                        shape = tokens.buttonShape,
                                        color = tokens.error,
                                    ) {
                                        Box(
                                            modifier = Modifier.padding(horizontal = 12.dp),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                text = tokens.formatLabel(
                                                    stringResource(R.string.devices_file_confirm_delete),
                                                ),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = tokens.onPrimary,
                                            )
                                        }
                                    }
                                } else {
                                    IconButton(
                                        onClick = { onDeleteTap(file.name) },
                                        modifier = Modifier.minimumInteractiveComponentSize(),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.DeleteOutline,
                                            contentDescription = stringResource(
                                                R.string.devices_file_delete_cd,
                                                file.name,
                                            ),
                                            tint = tokens.error,
                                            modifier = Modifier.size(20.dp),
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
}

@Composable
private fun QrPairingCard(
    manualUri: String,
    onManualUriChange: (String) -> Unit,
    onOpenScanner: () -> Unit,
    onImportUri: (String) -> Unit,
    onCopyMyUri: () -> Unit,
    onOpenSyncSettings: () -> Unit,
) {
    val tokens = LocalAtollTokens.current

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("devices_qr_pairing_card"),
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
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.QrCode2,
                    contentDescription = null,
                    tint = tokens.secondary,
                    modifier = Modifier.size(22.dp),
                )
                Text(
                    text = tokens.formatLabel(stringResource(R.string.devices_qr_title)),
                    style = MaterialTheme.typography.titleMedium,
                    color = tokens.textPrimary,
                )
            }

            Text(
                text = stringResource(R.string.devices_qr_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = tokens.textMuted,
            )

            Button(
                onClick = onOpenScanner,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("devices_scan_qr_button"),
                shape = tokens.buttonShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = tokens.primary,
                    contentColor = tokens.onPrimary,
                ),
            ) {
                Icon(
                    imageVector = Icons.Filled.QrCodeScanner,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.size(8.dp))
                Text(
                    text = tokens.formatLabel(stringResource(R.string.devices_qr_scan_button)),
                    style = MaterialTheme.typography.labelLarge,
                )
            }

            OutlinedTextField(
                value = manualUri,
                onValueChange = onManualUriChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("devices_pair_uri_input"),
                singleLine = true,
                shape = tokens.inputShape,
                placeholder = {
                    Text(
                        text = stringResource(R.string.devices_qr_paste_label),
                        color = tokens.textMuted,
                    )
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = tokens.borderFocus,
                    unfocusedBorderColor = tokens.border,
                    focusedTextColor = tokens.textPrimary,
                    unfocusedTextColor = tokens.textPrimary,
                    cursorColor = tokens.primary,
                    focusedContainerColor = tokens.bg,
                    unfocusedContainerColor = tokens.bg,
                ),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = { onImportUri(manualUri) },
                    enabled = manualUri.isNotBlank(),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("devices_import_pair_uri_button"),
                    shape = tokens.buttonShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = tokens.secondary,
                        contentColor = tokens.onPrimary,
                    ),
                ) {
                    Text(
                        text = tokens.formatLabel(stringResource(R.string.devices_qr_import_button)),
                        style = MaterialTheme.typography.labelMedium,
                    )
                }

                OutlinedButton(
                    onClick = onCopyMyUri,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("devices_copy_pair_uri_button"),
                    shape = tokens.buttonShape,
                    border = BorderStroke(tokens.borderWidth, tokens.border),
                ) {
                    Icon(
                        imageVector = Icons.Filled.ContentCopy,
                        contentDescription = null,
                        tint = tokens.primary,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.size(6.dp))
                    Text(
                        text = tokens.formatLabel(stringResource(R.string.devices_qr_copy_mine_button)),
                        style = MaterialTheme.typography.labelMedium,
                        color = tokens.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            OutlinedButton(
                onClick = onOpenSyncSettings,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("devices_open_sync_settings_button"),
                shape = tokens.buttonShape,
                border = BorderStroke(tokens.borderWidth, tokens.border),
            ) {
                Icon(
                    imageVector = Icons.Filled.Tune,
                    contentDescription = null,
                    tint = tokens.tertiary,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.size(6.dp))
                Text(
                    text = tokens.formatLabel(stringResource(R.string.devices_qr_open_settings_button)),
                    style = MaterialTheme.typography.labelMedium,
                    color = tokens.textPrimary,
                )
            }
        }
    }
}

internal fun formatHumanFileSize(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format(Locale.US, "%.2f MB", mb)
    val gb = mb / 1024.0
    return String.format(Locale.US, "%.2f GB", gb)
}
