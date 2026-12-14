package com.example.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.EnhancedEncryption
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.NoEncryption
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.sync.SyncDriverId
import com.example.sync.SyncManager
import com.example.sync.SyncStatus
import com.example.sync.adapters.GistAdapter
import com.example.ui.theme.LocalAtollTokens
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.launch

@Composable
fun SyncSettingsCard(
    syncManager: SyncManager,
    pendingOutboxCount: Int,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalAtollTokens.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val syncState by syncManager.state.collectAsStateWithLifecycle()

    var selectedDriver by rememberSaveable { mutableStateOf(syncState.activeDriver) }
    var syncedDriverFromState by rememberSaveable { mutableStateOf(false) }

    // Driver form fields
    var lanUrl by rememberSaveable { mutableStateOf("") }
    var lanPin by rememberSaveable { mutableStateOf("") }

    var supabaseUrl by rememberSaveable { mutableStateOf("") }
    var supabaseKey by rememberSaveable { mutableStateOf("") }
    var supabaseEmail by rememberSaveable { mutableStateOf("") }
    var supabasePassword by rememberSaveable { mutableStateOf("") }

    var firebaseProjectId by rememberSaveable { mutableStateOf("") }
    var firebaseApiKey by rememberSaveable { mutableStateOf("") }
    var firebaseEmail by rememberSaveable { mutableStateOf("") }
    var firebasePassword by rememberSaveable { mutableStateOf("") }

    var gistToken by rememberSaveable { mutableStateOf("") }
    var gistId by rememberSaveable { mutableStateOf("") }
    var gistFilename by rememberSaveable { mutableStateOf(GistAdapter.DEFAULT_FILENAME) }

    // E2EE transient fields (never persisted)
    var passphrase by remember { mutableStateOf("") }
    var passphraseConfirm by remember { mutableStateOf("") }
    var confirmDisableE2ee by remember { mutableStateOf(false) }

    // Operation state
    var isWorking by remember { mutableStateOf(false) }
    var feedbackText by remember { mutableStateOf<String?>(null) }
    var feedbackIsError by remember { mutableStateOf(false) }

    // Hydrate fields whenever stored driver configs change (e.g., after QR pairing import)
    LaunchedEffect(syncState.activeDriver, syncState.driverConfigs) {
        if (!syncedDriverFromState || syncState.activeDriver != selectedDriver) {
            selectedDriver = syncState.activeDriver
            syncedDriverFromState = true
        }
        val lanCfg = syncState.driverConfigs[SyncDriverId.LAN.wireValue].orEmpty()
        if (lanCfg["baseUrl"] != null) lanUrl = lanCfg["baseUrl"].orEmpty()
        if (lanCfg["pin"] != null) lanPin = lanCfg["pin"].orEmpty()

        val sbCfg = syncState.driverConfigs[SyncDriverId.SUPABASE.wireValue].orEmpty()
        if (sbCfg["url"] != null) supabaseUrl = sbCfg["url"].orEmpty()
        if (sbCfg["anonKey"] != null) supabaseKey = sbCfg["anonKey"].orEmpty()
        if (sbCfg["email"] != null) supabaseEmail = sbCfg["email"].orEmpty()
        if (sbCfg["password"] != null) supabasePassword = sbCfg["password"].orEmpty()

        val fbCfg = syncState.driverConfigs[SyncDriverId.FIREBASE.wireValue].orEmpty()
        if (fbCfg["projectId"] != null) firebaseProjectId = fbCfg["projectId"].orEmpty()
        if (fbCfg["apiKey"] != null) firebaseApiKey = fbCfg["apiKey"].orEmpty()
        if (fbCfg["email"] != null) firebaseEmail = fbCfg["email"].orEmpty()
        if (fbCfg["password"] != null) firebasePassword = fbCfg["password"].orEmpty()

        val gCfg = syncState.driverConfigs[SyncDriverId.GIST.wireValue].orEmpty()
        if (gCfg["token"] != null) gistToken = gCfg["token"].orEmpty()
        if (gCfg["gistId"] != null) gistId = gCfg["gistId"].orEmpty()
        if (!gCfg["filename"].isNullOrBlank()) gistFilename = gCfg["filename"].orEmpty()
    }

    fun buildCurrentDriverConfig(): Map<String, String> = when (selectedDriver) {
        SyncDriverId.NONE -> emptyMap()
        SyncDriverId.LAN -> buildMap {
            put("baseUrl", lanUrl.trim())
            if (lanPin.isNotBlank()) put("pin", lanPin.trim())
        }
        SyncDriverId.SUPABASE -> buildMap {
            put("url", supabaseUrl.trim())
            put("anonKey", supabaseKey.trim())
            if (supabaseEmail.isNotBlank()) put("email", supabaseEmail.trim())
            if (supabasePassword.isNotBlank()) put("password", supabasePassword)
        }
        SyncDriverId.FIREBASE -> buildMap {
            put("projectId", firebaseProjectId.trim())
            put("apiKey", firebaseApiKey.trim())
            if (firebaseEmail.isNotBlank()) put("email", firebaseEmail.trim())
            if (firebasePassword.isNotBlank()) put("password", firebasePassword)
        }
        SyncDriverId.GIST -> buildMap {
            put("token", gistToken.trim())
            put("gistId", gistId.trim())
            put("filename", gistFilename.trim().ifBlank { GistAdapter.DEFAULT_FILENAME })
        }
    }

    val statusColor = when (syncState.status) {
        SyncStatus.SYNCED -> tokens.islandColor("green")
        SyncStatus.SYNCING -> tokens.primary
        SyncStatus.LOCKED -> tokens.islandColor("orange")
        SyncStatus.ERROR -> tokens.error
        SyncStatus.IDLE -> tokens.textMuted
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("settings_card_sync"),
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
            // Header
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
                        imageVector = Icons.Filled.Sync,
                        contentDescription = null,
                        tint = tokens.primary,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = tokens.formatLabel(
                            if (tokens.terminalChrome && tokens.statusPrefix.isNotEmpty()) {
                                "${tokens.statusPrefix}${stringResource(R.string.sync_card_title)}"
                            } else {
                                stringResource(R.string.sync_card_title)
                            },
                        ),
                        style = MaterialTheme.typography.titleMedium,
                        color = tokens.textPrimary,
                    )
                }

                Surface(
                    shape = tokens.chipShape,
                    color = tokens.surfaceElevated,
                    border = BorderStroke(tokens.borderWidth, statusColor),
                ) {
                    Text(
                        text = tokens.formatLabel(syncState.status.name),
                        style = MaterialTheme.typography.labelSmall,
                        color = statusColor,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }

            Text(
                text = stringResource(R.string.sync_card_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = tokens.textMuted,
            )

            // Driver selector strip
            val drivers = listOf(
                SyncDriverId.NONE to R.string.sync_driver_none,
                SyncDriverId.LAN to R.string.sync_driver_lan,
                SyncDriverId.SUPABASE to R.string.sync_driver_supabase,
                SyncDriverId.FIREBASE to R.string.sync_driver_firebase,
                SyncDriverId.GIST to R.string.sync_driver_gist,
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                drivers.forEach { (driver, labelRes) ->
                    val isSelected = selectedDriver == driver
                    Surface(
                        modifier = Modifier
                            .heightIn(min = 40.dp)
                            .testTag("sync_driver_chip_${driver.wireValue}")
                            .clip(tokens.chipShape)
                            .clickable(role = Role.RadioButton) {
                                selectedDriver = driver
                                feedbackText = null
                            },
                        shape = tokens.chipShape,
                        color = if (isSelected) tokens.primary else tokens.surfaceElevated,
                        border = BorderStroke(
                            tokens.borderWidth,
                            if (isSelected) tokens.primary else tokens.border,
                        ),
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = tokens.formatLabel(stringResource(labelRes)),
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isSelected) tokens.onPrimary else tokens.textPrimary,
                            )
                        }
                    }
                }
            }

            // Dynamic provider form
            when (selectedDriver) {
                SyncDriverId.NONE -> {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = tokens.buttonShape,
                        color = tokens.surfaceElevated,
                        border = BorderStroke(tokens.borderWidth, tokens.border),
                    ) {
                        Text(
                            text = stringResource(R.string.sync_driver_none_info),
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.textMuted,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }

                SyncDriverId.LAN -> {
                    SyncTextField(
                        value = lanUrl,
                        onValueChange = { lanUrl = it },
                        label = stringResource(R.string.sync_field_lan_url),
                        placeholder = "http://192.168.1.10:8787",
                        testTag = "sync_input_lan_url",
                    )
                    SyncSecretField(
                        value = lanPin,
                        onValueChange = { lanPin = it },
                        label = stringResource(R.string.sync_field_lan_pin),
                        testTag = "sync_input_lan_pin",
                    )
                }

                SyncDriverId.SUPABASE -> {
                    SyncTextField(
                        value = supabaseUrl,
                        onValueChange = { supabaseUrl = it },
                        label = stringResource(R.string.sync_field_supabase_url),
                        placeholder = "https://xxxxx.supabase.co",
                        testTag = "sync_input_supabase_url",
                    )
                    SyncSecretField(
                        value = supabaseKey,
                        onValueChange = { supabaseKey = it },
                        label = stringResource(R.string.sync_field_supabase_key),
                        testTag = "sync_input_supabase_key",
                    )
                    SyncTextField(
                        value = supabaseEmail,
                        onValueChange = { supabaseEmail = it },
                        label = stringResource(R.string.sync_field_email),
                        testTag = "sync_input_supabase_email",
                    )
                    SyncSecretField(
                        value = supabasePassword,
                        onValueChange = { supabasePassword = it },
                        label = stringResource(R.string.sync_field_password),
                        testTag = "sync_input_supabase_password",
                    )
                }

                SyncDriverId.FIREBASE -> {
                    SyncTextField(
                        value = firebaseProjectId,
                        onValueChange = { firebaseProjectId = it },
                        label = stringResource(R.string.sync_field_firebase_project),
                        testTag = "sync_input_firebase_project",
                    )
                    SyncSecretField(
                        value = firebaseApiKey,
                        onValueChange = { firebaseApiKey = it },
                        label = stringResource(R.string.sync_field_firebase_key),
                        testTag = "sync_input_firebase_key",
                    )
                    SyncTextField(
                        value = firebaseEmail,
                        onValueChange = { firebaseEmail = it },
                        label = stringResource(R.string.sync_field_email),
                        testTag = "sync_input_firebase_email",
                    )
                    SyncSecretField(
                        value = firebasePassword,
                        onValueChange = { firebasePassword = it },
                        label = stringResource(R.string.sync_field_password),
                        testTag = "sync_input_firebase_password",
                    )
                }

                SyncDriverId.GIST -> {
                    SyncSecretField(
                        value = gistToken,
                        onValueChange = { gistToken = it },
                        label = stringResource(R.string.sync_field_gist_token),
                        testTag = "sync_input_gist_token",
                    )
                    SyncTextField(
                        value = gistId,
                        onValueChange = { gistId = it },
                        label = stringResource(R.string.sync_field_gist_id),
                        testTag = "sync_input_gist_id",
                    )
                    SyncTextField(
                        value = gistFilename,
                        onValueChange = { gistFilename = it },
                        label = stringResource(R.string.sync_field_gist_filename),
                        testTag = "sync_input_gist_filename",
                    )
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                isWorking = true
                                feedbackText = null
                                val result = syncManager.createPrivateGist(
                                    token = gistToken,
                                    filename = gistFilename,
                                )
                                isWorking = false
                                result.onSuccess { createdId ->
                                    gistId = createdId
                                    feedbackIsError = false
                                    feedbackText = "Gist privado criado: $createdId"
                                }.onFailure { err ->
                                    feedbackIsError = true
                                    feedbackText = err.message ?: "Falha ao criar Gist."
                                }
                            }
                        },
                        enabled = !isWorking && gistToken.isNotBlank(),
                        shape = tokens.buttonShape,
                        border = BorderStroke(tokens.borderWidth, tokens.borderFocus),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("sync_create_gist_button"),
                    ) {
                        Text(
                            text = tokens.formatLabel(stringResource(R.string.sync_action_create_gist)),
                            color = tokens.primary,
                        )
                    }
                }
            }

            // Save & Test Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = {
                        scope.launch {
                            isWorking = true
                            feedbackText = null
                            val res = syncManager.saveDriverConfig(
                                driver = selectedDriver,
                                config = buildCurrentDriverConfig(),
                            )
                            isWorking = false
                            res.onSuccess {
                                feedbackIsError = false
                                feedbackText = "Configuração salva (${selectedDriver.wireValue})."
                            }.onFailure { err ->
                                feedbackIsError = true
                                feedbackText = err.message ?: "Configuração inválida."
                            }
                        }
                    },
                    enabled = !isWorking,
                    shape = tokens.buttonShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = tokens.primary,
                        contentColor = tokens.onPrimary,
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("sync_save_config_button"),
                ) {
                    Text(text = tokens.formatLabel(stringResource(R.string.sync_action_save)))
                }

                if (selectedDriver != SyncDriverId.NONE) {
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                isWorking = true
                                feedbackText = null
                                // Persist draft before testing so user doesn't test stale config
                                val saveRes = syncManager.saveDriverConfig(
                                    driver = selectedDriver,
                                    config = buildCurrentDriverConfig(),
                                )
                                if (saveRes.isFailure) {
                                    isWorking = false
                                    feedbackIsError = true
                                    feedbackText = saveRes.exceptionOrNull()?.message ?: "Configuração inválida."
                                    return@launch
                                }
                                val testRes = syncManager.testCurrentConnection()
                                isWorking = false
                                feedbackIsError = !testRes.ok
                                feedbackText = if (testRes.ok) {
                                    "${testRes.message} (${testRes.latencyMs}ms)"
                                } else {
                                    testRes.message
                                }
                            }
                        },
                        enabled = !isWorking,
                        shape = tokens.buttonShape,
                        border = BorderStroke(tokens.borderWidth, tokens.border),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("sync_test_connection_button"),
                    ) {
                        Text(
                            text = tokens.formatLabel(stringResource(R.string.sync_action_test)),
                            color = tokens.textPrimary,
                        )
                    }
                }
            }

            // Sync Now + Copy Pairing URI
            if (syncState.isConfigured) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = {
                            scope.launch {
                                isWorking = true
                                feedbackText = null
                                val res = syncManager.syncNow()
                                isWorking = false
                                res.onSuccess { report ->
                                    feedbackIsError = false
                                    feedbackText = context.getString(
                                        R.string.sync_status_report,
                                        report.pushedCount,
                                        report.pulledCount,
                                        report.appliedCount,
                                    )
                                }.onFailure { err ->
                                    feedbackIsError = true
                                    feedbackText = err.message ?: "Falha na sincronização."
                                }
                            }
                        },
                        enabled = !isWorking && syncState.status != SyncStatus.SYNCING,
                        shape = tokens.buttonShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = tokens.secondary,
                            contentColor = tokens.onPrimary,
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("sync_now_button"),
                    ) {
                        if (syncState.status == SyncStatus.SYNCING || isWorking) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = tokens.onPrimary,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Filled.CloudDone,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Spacer(modifier = Modifier.size(6.dp))
                        Text(
                            text = tokens.formatLabel(stringResource(R.string.sync_action_sync_now)),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                val uri = syncManager.getPairingUri()
                                if (uri != null) {
                                    val clipboard =
                                        context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    clipboard?.setPrimaryClip(ClipData.newPlainText("Atoll Pairing URI", uri))
                                    feedbackIsError = false
                                    feedbackText = context.getString(R.string.devices_qr_copied_feedback)
                                } else {
                                    feedbackIsError = true
                                    feedbackText = context.getString(R.string.devices_qr_not_configured_feedback)
                                }
                            }
                        },
                        enabled = !isWorking,
                        shape = tokens.buttonShape,
                        border = BorderStroke(tokens.borderWidth, tokens.border),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("sync_copy_pair_uri_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ContentCopy,
                            contentDescription = stringResource(R.string.sync_action_copy_pair),
                            tint = tokens.primary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            // Inline Sync feedback / error
            val displayFeedback = feedbackText ?: syncState.lastError
            if (!displayFeedback.isNullOrBlank()) {
                val isErr = if (feedbackText != null) feedbackIsError else syncState.status == SyncStatus.ERROR || syncState.status == SyncStatus.LOCKED
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("sync_feedback_box"),
                    shape = tokens.buttonShape,
                    color = tokens.surfaceElevated,
                    border = BorderStroke(tokens.borderWidth, if (isErr) tokens.error else tokens.primary),
                ) {
                    Text(
                        text = displayFeedback,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isErr) tokens.error else tokens.textPrimary,
                        modifier = Modifier.padding(10.dp),
                    )
                }
            }

            // Outbox & last sync meta
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = tokens.buttonShape,
                color = tokens.surfaceElevated,
                border = BorderStroke(tokens.borderWidth, tokens.border),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = tokens.formatLabel(
                            stringResource(R.string.settings_outbox_pending_count, pendingOutboxCount),
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = tokens.primary,
                        modifier = Modifier.testTag("settings_outbox_count_text"),
                    )
                    val lastSyncLabel = syncState.lastSyncAt?.let { ts ->
                        val formatted = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                            .format(Date(ts))
                        stringResource(R.string.sync_status_last_sync, formatted)
                    } ?: stringResource(R.string.sync_status_never)
                    Text(
                        text = lastSyncLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.textMuted,
                    )
                }
            }

            // E2EE Section
            HorizontalDivider(thickness = tokens.borderWidth, color = tokens.border)

            val e2eeBadgeColor = when {
                !syncState.e2eeEnabled -> tokens.textMuted
                syncState.e2eeUnlocked -> tokens.islandColor("green")
                else -> tokens.islandColor("orange")
            }
            val e2eeBadgeText = when {
                !syncState.e2eeEnabled -> stringResource(R.string.sync_e2ee_status_off)
                syncState.e2eeUnlocked -> stringResource(R.string.sync_e2ee_status_unlocked)
                else -> stringResource(R.string.sync_e2ee_status_locked)
            }
            val e2eeIcon = when {
                !syncState.e2eeEnabled -> Icons.Filled.NoEncryption
                syncState.e2eeUnlocked -> Icons.Filled.EnhancedEncryption
                else -> Icons.Filled.Lock
            }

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
                        imageVector = e2eeIcon,
                        contentDescription = null,
                        tint = e2eeBadgeColor,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = tokens.formatLabel(stringResource(R.string.sync_e2ee_section_title)),
                        style = MaterialTheme.typography.titleSmall,
                        color = tokens.textPrimary,
                    )
                }

                Surface(
                    modifier = Modifier.testTag("sync_e2ee_status_badge"),
                    shape = tokens.chipShape,
                    color = tokens.surfaceElevated,
                    border = BorderStroke(tokens.borderWidth, e2eeBadgeColor),
                ) {
                    Text(
                        text = tokens.formatLabel(e2eeBadgeText),
                        style = MaterialTheme.typography.labelSmall,
                        color = e2eeBadgeColor,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }

            Text(
                text = stringResource(R.string.sync_e2ee_memory_note),
                style = MaterialTheme.typography.bodySmall,
                color = tokens.textMuted,
            )

            when {
                !syncState.e2eeEnabled -> {
                    SyncSecretField(
                        value = passphrase,
                        onValueChange = { passphrase = it },
                        label = stringResource(R.string.sync_e2ee_passphrase_label),
                        testTag = "sync_e2ee_passphrase_input",
                    )
                    SyncSecretField(
                        value = passphraseConfirm,
                        onValueChange = { passphraseConfirm = it },
                        label = stringResource(R.string.sync_e2ee_confirm_label),
                        testTag = "sync_e2ee_confirm_input",
                    )
                    Button(
                        onClick = {
                            if (passphrase != passphraseConfirm) {
                                feedbackIsError = true
                                feedbackText = context.getString(R.string.sync_e2ee_mismatch_error)
                                return@Button
                            }
                            scope.launch {
                                isWorking = true
                                feedbackText = null
                                val res = syncManager.setupE2ee(passphrase)
                                isWorking = false
                                res.onSuccess {
                                    passphrase = ""
                                    passphraseConfirm = ""
                                    feedbackIsError = false
                                    feedbackText = "Criptografia E2EE ativada e destravada nesta sessão."
                                }.onFailure { err ->
                                    feedbackIsError = true
                                    feedbackText = err.message ?: "Erro ao ativar E2EE."
                                }
                            }
                        },
                        enabled = !isWorking && passphrase.length >= 4,
                        shape = tokens.buttonShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = tokens.primary,
                            contentColor = tokens.onPrimary,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("sync_e2ee_enable_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.EnhancedEncryption,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.size(8.dp))
                        Text(text = tokens.formatLabel(stringResource(R.string.sync_e2ee_enable_button)))
                    }
                }

                !syncState.e2eeUnlocked -> {
                    SyncSecretField(
                        value = passphrase,
                        onValueChange = { passphrase = it },
                        label = stringResource(R.string.sync_e2ee_passphrase_label),
                        testTag = "sync_e2ee_unlock_input",
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = {
                                scope.launch {
                                    isWorking = true
                                    feedbackText = null
                                    val res = syncManager.unlockE2ee(passphrase)
                                    isWorking = false
                                    res.onSuccess {
                                        passphrase = ""
                                        feedbackIsError = false
                                        feedbackText = "Cofre E2EE destravado com sucesso."
                                    }.onFailure { err ->
                                        feedbackIsError = true
                                        feedbackText = err.message ?: "Senha mestra incorreta."
                                    }
                                }
                            },
                            enabled = !isWorking && passphrase.isNotEmpty(),
                            shape = tokens.buttonShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = tokens.primary,
                                contentColor = tokens.onPrimary,
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("sync_e2ee_unlock_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.LockOpen,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.size(6.dp))
                            Text(text = tokens.formatLabel(stringResource(R.string.sync_e2ee_unlock_button)))
                        }

                        OutlinedButton(
                            onClick = {
                                if (confirmDisableE2ee) {
                                    confirmDisableE2ee = false
                                    scope.launch {
                                        syncManager.disableE2ee()
                                        passphrase = ""
                                        feedbackIsError = false
                                        feedbackText = "E2EE desativada neste dispositivo."
                                    }
                                } else {
                                    confirmDisableE2ee = true
                                }
                            },
                            enabled = !isWorking,
                            shape = tokens.buttonShape,
                            border = BorderStroke(
                                tokens.borderWidth,
                                if (confirmDisableE2ee) tokens.error else tokens.border,
                            ),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("sync_e2ee_disable_button"),
                        ) {
                            Text(
                                text = tokens.formatLabel(
                                    if (confirmDisableE2ee) {
                                        stringResource(R.string.sync_e2ee_disable_confirm)
                                    } else {
                                        stringResource(R.string.sync_e2ee_disable_button)
                                    },
                                ),
                                color = if (confirmDisableE2ee) tokens.error else tokens.textPrimary,
                            )
                        }
                    }
                }

                else -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = {
                                syncManager.lockE2ee()
                                confirmDisableE2ee = false
                                feedbackIsError = false
                                feedbackText = "Chave E2EE removida da memória. Cofre travado."
                            },
                            enabled = !isWorking,
                            shape = tokens.buttonShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = tokens.surfaceElevated,
                                contentColor = tokens.textPrimary,
                            ),
                            border = BorderStroke(tokens.borderWidth, tokens.borderFocus),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("sync_e2ee_lock_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Lock,
                                contentDescription = null,
                                tint = tokens.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.size(6.dp))
                            Text(text = tokens.formatLabel(stringResource(R.string.sync_e2ee_lock_button)))
                        }

                        OutlinedButton(
                            onClick = {
                                if (confirmDisableE2ee) {
                                    confirmDisableE2ee = false
                                    scope.launch {
                                        syncManager.disableE2ee()
                                        feedbackIsError = false
                                        feedbackText = "E2EE desativada neste dispositivo."
                                    }
                                } else {
                                    confirmDisableE2ee = true
                                }
                            },
                            enabled = !isWorking,
                            shape = tokens.buttonShape,
                            border = BorderStroke(
                                tokens.borderWidth,
                                if (confirmDisableE2ee) tokens.error else tokens.border,
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("sync_e2ee_disable_button"),
                        ) {
                            Text(
                                text = tokens.formatLabel(
                                    if (confirmDisableE2ee) {
                                        stringResource(R.string.sync_e2ee_disable_confirm)
                                    } else {
                                        stringResource(R.string.sync_e2ee_disable_button)
                                    },
                                ),
                                color = if (confirmDisableE2ee) tokens.error else tokens.textPrimary,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SyncTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    testTag: String,
    placeholder: String? = null,
) {
    val tokens = LocalAtollTokens.current
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag),
        singleLine = true,
        shape = tokens.inputShape,
        label = { Text(text = label, color = tokens.textMuted) },
        placeholder = placeholder?.let { hint ->
            { Text(text = hint, color = tokens.textMuted) }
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
}

@Composable
private fun SyncSecretField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    testTag: String,
) {
    val tokens = LocalAtollTokens.current
    var visible by remember { mutableStateOf(false) }

    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag),
        singleLine = true,
        shape = tokens.inputShape,
        label = { Text(text = label, color = tokens.textMuted) },
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        trailingIcon = {
            IconButton(
                onClick = { visible = !visible },
                modifier = Modifier.minimumInteractiveComponentSize(),
            ) {
                Icon(
                    imageVector = if (visible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                    contentDescription = label,
                    tint = tokens.textMuted,
                    modifier = Modifier.size(18.dp),
                )
            }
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
}
