package com.example.ui.devices

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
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
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.core.PairingDriver
import com.example.core.PairingPayload
import com.example.lan.LanServerForegroundService
import com.example.lan.LanServerState
import com.example.lan.TransferFileMeta
import com.example.sync.PairingUriCodec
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
    var preferTailscale by rememberSaveable { mutableStateOf(false) }
    var showPinSection by rememberSaveable { mutableStateOf(false) }
    var showCloudPairing by rememberSaveable { mutableStateOf(false) }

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

    val copyToClipboard: (label: String, text: String, feedback: String) -> Unit = { label, text, feedback ->
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText(label, text))
        viewModel.showFeedback(feedback)
    }

    val copyUrl: (String) -> Unit = { url ->
        copyToClipboard(
            "Atoll LAN URL",
            url,
            context.getString(R.string.devices_url_copied_feedback, url),
        )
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

            // Card 1: HERO — "Este celular é seu Servidor Atoll"
            item(key = "devices_hero_server_card") {
                PhoneHeroServerCard(
                    serverState = state.serverState,
                    preferTailscale = preferTailscale,
                    onSelectPreferTailscale = { preferTailscale = it },
                    showPinSection = showPinSection,
                    onTogglePinSection = { showPinSection = !showPinSection },
                    pinDraft = pinDraft,
                    onPinDraftChange = { pinDraft = it },
                    onStartServer = handleStartServer,
                    onStopServer = { LanServerForegroundService.stop(context) },
                    onRefreshAddresses = viewModel::refreshAddresses,
                    onCopyPairingUri = { pairingUri ->
                        copyToClipboard(
                            "Atoll PC Pairing Link",
                            pairingUri,
                            context.getString(R.string.devices_hero_pair_copied_feedback),
                        )
                    },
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

            // Card 3: Secondary Collapsible — Import Cloud / External Provider via QR or URI
            item(key = "devices_qr_pairing_card") {
                SecondaryCloudPairingCard(
                    expanded = showCloudPairing,
                    onToggleExpanded = { showCloudPairing = !showCloudPairing },
                    manualUri = manualPairUri,
                    onManualUriChange = { manualPairUri = it },
                    onOpenScanner = { showQrScanner = true },
                    onImportUri = { rawUri ->
                        val mgr = syncManager ?: return@SecondaryCloudPairingCard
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
                        val mgr = syncManager ?: return@SecondaryCloudPairingCard
                        scope.launch {
                            val uri = mgr.getPairingUri()
                            if (uri != null) {
                                copyToClipboard(
                                    "Atoll Pairing URI",
                                    uri,
                                    context.getString(R.string.devices_qr_copied_feedback),
                                )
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

private data class ResolvedLanPairingTarget(
    val primaryUrl: String,
    val fallbackUrl: String?,
    val pairingUri: String,
)

private fun resolveLanPairingTarget(
    serverState: LanServerState,
    preferTailscale: Boolean,
): ResolvedLanPairingTarget? {
    if (!serverState.isRunning) return null
    val wifiUrl = serverState.localUrls.firstOrNull()
    val tailscaleUrl = serverState.tailscaleUrls.firstOrNull()

    val primary = if (preferTailscale) {
        tailscaleUrl ?: wifiUrl
    } else {
        wifiUrl ?: tailscaleUrl
    } ?: return null

    val fallback = if (preferTailscale) {
        wifiUrl?.takeIf { it != primary }
    } else {
        tailscaleUrl?.takeIf { it != primary }
    }

    val config = LinkedHashMap<String, String>().apply {
        put("baseUrl", primary)
        if (!fallback.isNullOrBlank()) {
            put("fallbackUrl", fallback)
        }
    }

    val uri = runCatching {
        PairingUriCodec.encodePairingUri(
            PairingPayload(
                v = PairingUriCodec.PAIRING_VERSION,
                driver = PairingDriver.LAN,
                config = config,
            ),
        )
    }.getOrNull() ?: return null

    return ResolvedLanPairingTarget(
        primaryUrl = primary,
        fallbackUrl = fallback,
        pairingUri = uri,
    )
}

@Composable
private fun PhoneHeroServerCard(
    serverState: LanServerState,
    preferTailscale: Boolean,
    onSelectPreferTailscale: (Boolean) -> Unit,
    showPinSection: Boolean,
    onTogglePinSection: () -> Unit,
    pinDraft: String,
    onPinDraftChange: (String) -> Unit,
    onStartServer: () -> Unit,
    onStopServer: () -> Unit,
    onRefreshAddresses: () -> Unit,
    onCopyPairingUri: (String) -> Unit,
    onCopyUrl: (String) -> Unit,
    onApplyPin: () -> Unit,
    onRemovePin: () -> Unit,
) {
    val tokens = LocalAtollTokens.current
    val onlineColor = tokens.islandColor("green")
    val statusColor = if (serverState.isRunning) onlineColor else tokens.textMuted

    val pairingTarget = remember(
        serverState.isRunning,
        serverState.localUrls,
        serverState.tailscaleUrls,
        preferTailscale,
    ) {
        resolveLanPairingTarget(serverState, preferTailscale)
    }

    val qrFgArgb = tokens.primary.toArgb()
    val qrBgArgb = tokens.bg.toArgb()
    val qrBitmap = remember(pairingTarget?.pairingUri, qrFgArgb, qrBgArgb) {
        pairingTarget?.pairingUri?.let { uri ->
            QrBitmapGenerator.generateQrBitmap(
                content = uri,
                sizePx = 512,
                foregroundArgb = qrFgArgb,
                backgroundArgb = qrBgArgb,
            )
        }
    }

    val hasWifi = serverState.localUrls.isNotEmpty()
    val hasTailscale = serverState.tailscaleUrls.isNotEmpty()

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("devices_server_card"),
        shape = tokens.cardShape,
        color = tokens.surface,
        border = BorderStroke(
            width = if (serverState.isRunning) {
                (tokens.borderWidth.value.coerceAtLeast(1f) + 0.5f).dp
            } else {
                tokens.borderWidth
            },
            color = if (serverState.isRunning) tokens.borderFocus else tokens.border,
        ),
        shadowElevation = if (tokens.surfaceStyle == "elevated") tokens.elevation else 0.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(tokens.cardPadding),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Hero Header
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
                    Surface(
                        shape = tokens.buttonShape,
                        color = tokens.surfaceElevated,
                        border = BorderStroke(tokens.borderWidth, statusColor),
                    ) {
                        Box(
                            modifier = Modifier.size(38.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Router,
                                contentDescription = null,
                                tint = if (serverState.isRunning) onlineColor else tokens.primary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = tokens.formatLabel(stringResource(R.string.devices_hero_title)),
                            style = MaterialTheme.typography.titleMedium,
                            color = tokens.textPrimary,
                        )
                        val liveStatusLabel = if (serverState.isRunning && serverState.port != null) {
                            if (serverState.connectedClients == 1) {
                                stringResource(R.string.devices_hero_status_online_single, serverState.port)
                            } else {
                                stringResource(
                                    R.string.devices_hero_status_online,
                                    serverState.port,
                                    serverState.connectedClients,
                                )
                            }
                        } else {
                            stringResource(R.string.devices_status_offline)
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.testTag("devices_server_status_badge"),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(statusColor),
                            )
                            Text(
                                text = tokens.formatLabel(liveStatusLabel),
                                style = MaterialTheme.typography.labelMedium,
                                color = statusColor,
                            )
                        }
                    }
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
                text = stringResource(R.string.devices_hero_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = tokens.textMuted,
            )

            // Primary Big Start / Stop CTA
            Button(
                onClick = if (serverState.isRunning) onStopServer else onStartServer,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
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
                    modifier = Modifier.size(22.dp),
                )
                Spacer(modifier = Modifier.size(8.dp))
                Text(
                    text = tokens.formatLabel(
                        if (serverState.isRunning) {
                            stringResource(R.string.devices_hero_stop_button)
                        } else {
                            stringResource(R.string.devices_hero_start_button)
                        },
                    ),
                    style = MaterialTheme.typography.labelLarge,
                )
            }

            // Live Pairing QR + Priority Selector + Copy Link when ONLINE
            if (serverState.isRunning) {
                HorizontalDivider(thickness = tokens.borderWidth, color = tokens.border)

                if (pairingTarget == null) {
                    Text(
                        text = stringResource(R.string.devices_urls_none_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.textMuted,
                    )
                } else {
                    // Priority toggle chips (Wi-Fi Local vs Tailscale)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = tokens.formatLabel(stringResource(R.string.devices_hero_priority_label)),
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.textMuted,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            val wifiActive = !preferTailscale || !hasTailscale
                            val tailscaleActive = preferTailscale && hasTailscale || (!hasWifi && hasTailscale)

                            NetworkPriorityChip(
                                label = stringResource(R.string.devices_hero_priority_wifi),
                                icon = Icons.Filled.Wifi,
                                selected = wifiActive,
                                enabled = hasWifi,
                                onClick = { onSelectPreferTailscale(false) },
                                testTag = "devices_priority_wifi_chip",
                                modifier = Modifier.weight(1f),
                            )
                            NetworkPriorityChip(
                                label = stringResource(R.string.devices_hero_priority_tailscale),
                                icon = Icons.Filled.VpnLock,
                                selected = tailscaleActive,
                                enabled = hasTailscale,
                                onClick = { onSelectPreferTailscale(true) },
                                testTag = "devices_priority_tailscale_chip",
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }

                    // Themed QR Code Surface
                    if (qrBitmap != null) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("devices_hero_qr_card"),
                            shape = tokens.cardShape,
                            color = tokens.surfaceElevated,
                            border = BorderStroke(tokens.borderWidth, tokens.borderFocus),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Surface(
                                    shape = tokens.buttonShape,
                                    color = tokens.bg,
                                    border = BorderStroke(tokens.borderWidth, tokens.border),
                                ) {
                                    Image(
                                        bitmap = qrBitmap,
                                        contentDescription = stringResource(R.string.devices_hero_qr_cd),
                                        filterQuality = FilterQuality.None,
                                        modifier = Modifier
                                            .padding(10.dp)
                                            .size(196.dp)
                                            .testTag("devices_hero_qr_image"),
                                    )
                                }

                                Text(
                                    text = pairingTarget.primaryUrl,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = tokens.primary,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )

                                pairingTarget.fallbackUrl?.let { fb ->
                                    Text(
                                        text = stringResource(R.string.devices_hero_fallback_included, fb),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = tokens.textMuted,
                                        textAlign = TextAlign.Center,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }

                    // Primary Copy Pairing URI for PC button
                    Button(
                        onClick = { onCopyPairingUri(pairingTarget.pairingUri) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("devices_hero_copy_pair_button"),
                        shape = tokens.buttonShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = tokens.secondary,
                            contentColor = tokens.onPrimary,
                        ),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.size(8.dp))
                        Text(
                            text = tokens.formatLabel(stringResource(R.string.devices_hero_copy_pair_button)),
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    // Direct browser URLs
                    if (hasWifi) {
                        AddressGroupSection(
                            label = stringResource(R.string.devices_urls_wifi_label),
                            icon = Icons.Filled.Wifi,
                            urls = serverState.localUrls,
                            onCopyUrl = onCopyUrl,
                        )
                    }
                    if (hasTailscale) {
                        AddressGroupSection(
                            label = stringResource(R.string.devices_urls_tailscale_label),
                            icon = Icons.Filled.VpnLock,
                            urls = serverState.tailscaleUrls,
                            onCopyUrl = onCopyUrl,
                        )
                    }
                }
            }

            // Discreet Optional PIN Section (collapsible, instant apply)
            HorizontalDivider(thickness = tokens.borderWidth, color = tokens.border)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(tokens.buttonShape)
                    .clickable(role = Role.Button, onClick = onTogglePinSection)
                    .padding(horizontal = 4.dp, vertical = 6.dp)
                    .testTag("devices_pin_toggle_row"),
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

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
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
                    Icon(
                        imageVector = if (showPinSection) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = null,
                        tint = tokens.textMuted,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            AnimatedVisibility(visible = showPinSection) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = stringResource(R.string.devices_hero_pin_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.textMuted,
                    )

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
    }
}

@Composable
private fun NetworkPriorityChip(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalAtollTokens.current
    val containerColor = when {
        !enabled -> tokens.bg
        selected -> tokens.primary
        else -> tokens.surfaceElevated
    }
    val contentColor = when {
        !enabled -> tokens.textMuted
        selected -> tokens.onPrimary
        else -> tokens.textPrimary
    }

    Surface(
        modifier = modifier
            .heightIn(min = 48.dp)
            .testTag(testTag)
            .clip(tokens.chipShape)
            .clickable(enabled = enabled, role = Role.RadioButton, onClick = onClick),
        shape = tokens.chipShape,
        color = containerColor,
        border = BorderStroke(
            tokens.borderWidth,
            if (selected && enabled) tokens.primary else tokens.border,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.size(6.dp))
            Text(
                text = tokens.formatLabel(label),
                style = MaterialTheme.typography.labelMedium,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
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
private fun SecondaryCloudPairingCard(
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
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
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(tokens.buttonShape)
                    .clickable(role = Role.Button, onClick = onToggleExpanded)
                    .testTag("devices_secondary_cloud_toggle"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.Filled.QrCode2,
                        contentDescription = null,
                        tint = tokens.secondary,
                        modifier = Modifier.size(22.dp),
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = tokens.formatLabel(stringResource(R.string.devices_secondary_cloud_title)),
                            style = MaterialTheme.typography.titleSmall,
                            color = tokens.textPrimary,
                        )
                        Text(
                            text = stringResource(R.string.devices_secondary_cloud_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.textMuted,
                            maxLines = if (expanded) 4 else 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Icon(
                    imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = null,
                    tint = tokens.textMuted,
                    modifier = Modifier.size(22.dp),
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    HorizontalDivider(thickness = tokens.borderWidth, color = tokens.border)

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
