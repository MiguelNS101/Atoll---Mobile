package com.example.ui.onboarding

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.ui.ThemeOptionCard
import com.example.ui.settings.SettingsStatusBanner
import com.example.ui.settings.SettingsViewModel
import com.example.ui.theme.AtollThemePack
import com.example.ui.theme.LocalAtollTokens

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OnboardingScreen(
    availableThemes: List<AtollThemePack>,
    selectedThemeId: String,
    settingsViewModel: SettingsViewModel,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalAtollTokens.current
    val context = LocalContext.current
    val state by settingsViewModel.uiState.collectAsStateWithLifecycle()

    // Isolated SAF launchers for optional backup restore during onboarding
    val importHtmlLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            settingsViewModel.importNetscapeHtmlFromUri(context, uri)
        }
    }

    val importJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            settingsViewModel.importBackupJsonFromUri(context, uri)
        }
    }

    val blinkTransition = rememberInfiniteTransition(label = "onboarding_cursor_blink")
    val cursorAlpha by blinkTransition.animateFloat(
        initialValue = 1f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 550),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "onboarding_cursor_alpha",
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(tokens.bg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("onboarding_screen"),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 640.dp),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Identity Header reacting live to selected theme
            item(key = "onboarding_header") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (tokens.terminalChrome && tokens.commandPrefix.isNotEmpty()) {
                                Text(
                                    text = tokens.commandPrefix,
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = tokens.primary,
                                )
                            }
                            Text(
                                text = tokens.formatLabel(stringResource(R.string.app_name)),
                                style = MaterialTheme.typography.headlineSmall,
                                color = tokens.textPrimary,
                            )
                            if (tokens.terminalChrome && tokens.blinkCursor) {
                                Spacer(modifier = Modifier.width(4.dp))
                                Box(
                                    modifier = Modifier
                                        .alpha(cursorAlpha)
                                        .size(width = 10.dp, height = 22.dp)
                                        .background(tokens.primary),
                                )
                            }
                        }

                        Surface(
                            shape = tokens.chipShape,
                            color = tokens.surfaceElevated,
                            border = BorderStroke(tokens.borderWidth, tokens.border),
                        ) {
                            Text(
                                text = tokens.shortCode,
                                style = MaterialTheme.typography.labelSmall,
                                color = tokens.primary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                    }

                    Text(
                        text = stringResource(R.string.onboarding_tagline),
                        style = MaterialTheme.typography.bodyMedium,
                        color = tokens.textMuted,
                    )
                }
            }

            // Optional import feedback banner
            if (state.isBusy || state.statusMessage != null) {
                item(key = "onboarding_status_banner") {
                    SettingsStatusBanner(
                        isBusy = state.isBusy,
                        message = state.statusMessage.orEmpty(),
                        isError = state.isError,
                        onDismiss = settingsViewModel::clearStatus,
                    )
                }
            }

            // Step 1 — Choose your look
            item(key = "onboarding_step_theme") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OnboardingStepHeader(
                        badge = "1",
                        title = stringResource(R.string.onboarding_step1_title),
                    )
                    availableThemes.forEach { pack ->
                        ThemeOptionCard(
                            themePack = pack,
                            isSelected = pack.id == selectedThemeId,
                            onClick = { settingsViewModel.selectTheme(pack.id) },
                        )
                    }
                }
            }

            // Step 2 — How to capture links on Android
            item(key = "onboarding_step_share") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OnboardingStepHeader(
                        badge = "2",
                        title = stringResource(R.string.onboarding_step2_title),
                    )
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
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
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Share,
                                    contentDescription = null,
                                    tint = tokens.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = stringResource(R.string.onboarding_step2_intro),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = tokens.textMuted,
                                )
                            }

                            ShareShortcutTipRow(
                                icon = Icons.Filled.BookmarkAdd,
                                title = stringResource(R.string.share_target_bookmark_label),
                                description = stringResource(R.string.onboarding_share_bookmark_desc),
                            )

                            ShareShortcutTipRow(
                                icon = Icons.Filled.Layers,
                                title = stringResource(R.string.share_target_island_label),
                                description = stringResource(R.string.onboarding_share_island_desc),
                            )
                        }
                    }
                }
            }

            // Step 3 — Starting point (Clean Start or optional SAF import)
            item(key = "onboarding_step_start") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OnboardingStepHeader(
                        badge = "3",
                        title = stringResource(R.string.onboarding_step3_title),
                    )

                    Button(
                        onClick = settingsViewModel::completeOnboarding,
                        enabled = !state.isBusy,
                        shape = tokens.buttonShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = tokens.primary,
                            contentColor = tokens.onPrimary,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 54.dp)
                            .testTag("onboarding_start_clean_button"),
                    ) {
                        Text(
                            text = tokens.formatLabel(stringResource(R.string.onboarding_start_clean_button)),
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    }

                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = tokens.cardShape,
                        color = tokens.surface,
                        border = BorderStroke(tokens.borderWidth, tokens.border),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(tokens.cardPadding),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.onboarding_have_backup_label),
                                style = MaterialTheme.typography.labelLarge,
                                color = tokens.textPrimary,
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        importHtmlLauncher.launch(
                                            arrayOf("text/html", "application/xhtml+xml"),
                                        )
                                    },
                                    enabled = !state.isBusy,
                                    shape = tokens.chipShape,
                                    border = BorderStroke(tokens.borderWidth, tokens.border),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("onboarding_import_html_chip"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Upload,
                                        contentDescription = null,
                                        tint = tokens.primary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = tokens.formatLabel(stringResource(R.string.onboarding_import_html_chip)),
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
                                    shape = tokens.chipShape,
                                    border = BorderStroke(tokens.borderWidth, tokens.border),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("onboarding_import_json_chip"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Upload,
                                        contentDescription = null,
                                        tint = tokens.secondary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = tokens.formatLabel(stringResource(R.string.onboarding_import_json_chip)),
                                        color = tokens.textPrimary,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item(key = "onboarding_bottom_spacer") {
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun OnboardingStepHeader(
    badge: String,
    title: String,
) {
    val tokens = LocalAtollTokens.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Surface(
            shape = tokens.chipShape,
            color = tokens.primary,
        ) {
            Text(
                text = badge,
                style = MaterialTheme.typography.labelSmall,
                color = tokens.onPrimary,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            )
        }
        Text(
            text = tokens.formatLabel(title),
            style = MaterialTheme.typography.titleSmall,
            color = tokens.textPrimary,
        )
    }
}

@Composable
private fun ShareShortcutTipRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    description: String,
) {
    val tokens = LocalAtollTokens.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = tokens.buttonShape,
        color = tokens.surfaceElevated,
        border = BorderStroke(tokens.borderWidth, tokens.border),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tokens.primary,
                modifier = Modifier.size(20.dp),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = tokens.formatLabel(title),
                    style = MaterialTheme.typography.labelLarge,
                    color = tokens.textPrimary,
                )
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.textMuted,
                )
            }
        }
    }
}
