package com.example.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.AtollThemePack
import com.example.ui.theme.LocalAtollTokens
import com.example.ui.theme.ThemeRegistry
import com.example.ui.theme.toAtollTokens

@Composable
fun SettingsAppearanceScreen(
    themes: List<AtollThemePack>,
    selectedThemeId: String,
    deviceId: String,
    onSelectTheme: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalAtollTokens.current

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(tokens.bg),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(
                horizontal = 16.dp,
                vertical = 16.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(tokens.listGap + 4.dp),
        ) {
            item(key = "appearance_header") {
                SectionHeader(
                    icon = Icons.Outlined.Palette,
                    title = stringResource(R.string.settings_section_appearance),
                    subtitle = stringResource(R.string.settings_appearance_subtitle),
                )
            }

            items(
                count = themes.size,
                key = { index -> themes[index].id },
            ) { index ->
                val pack = themes[index]
                ThemeOptionCard(
                    themePack = pack,
                    isSelected = pack.id == selectedThemeId,
                    onClick = { onSelectTheme(pack.id) },
                )
            }

            item(key = "live_preview") {
                Spacer(modifier = Modifier.height(4.dp))
                LiveThemePreviewCard()
            }

            item(key = "local_device_info") {
                Spacer(modifier = Modifier.height(4.dp))
                LocalDeviceCard(deviceId = deviceId)
            }

            item(key = "bottom_spacer") {
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun SectionHeader(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
) {
    val tokens = LocalAtollTokens.current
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
                    if (tokens.terminalChrome) "${tokens.statusPrefix}$title" else title,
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
}

@Composable
internal fun ThemeOptionCard(
    themePack: AtollThemePack,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    val activeTokens = LocalAtollTokens.current
    val previewTokens = remember(themePack) { themePack.toAtollTokens() }

    val cardTitle = if (themePack.id == ThemeRegistry.THEME_CYBER_NEON) {
        stringResource(R.string.theme_label_cyber_neon_tui)
    } else {
        themePack.displayName
    }

    val cardDescription = when (themePack.id) {
        ThemeRegistry.THEME_CLEAN_LIGHT -> stringResource(R.string.theme_desc_clean_light)
        ThemeRegistry.THEME_CLEAN_DARK -> stringResource(R.string.theme_desc_clean_dark)
        ThemeRegistry.THEME_CYBER_NEON -> stringResource(R.string.theme_desc_cyber_neon)
        else -> themePack.displayName
    }

    val borderColor = if (isSelected) activeTokens.borderFocus else activeTokens.border
    val borderWidth = if (isSelected) {
        (activeTokens.borderWidth.value.coerceAtLeast(1f) + 1f).dp
    } else {
        activeTokens.borderWidth
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("theme_card_${themePack.id}")
            .semantics { selected = isSelected }
            .clip(activeTokens.cardShape)
            .clickable(
                role = Role.RadioButton,
                onClick = onClick,
            ),
        shape = activeTokens.cardShape,
        color = if (isSelected) activeTokens.surfaceElevated else activeTokens.surface,
        border = BorderStroke(borderWidth, borderColor),
        shadowElevation = if (activeTokens.surfaceStyle == "elevated") activeTokens.elevation else 0.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(activeTokens.cardPadding),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = activeTokens.itemMinHeight),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = activeTokens.formatLabel(cardTitle),
                            style = MaterialTheme.typography.titleSmall,
                            color = activeTokens.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Surface(
                            shape = activeTokens.chipShape,
                            color = activeTokens.bg,
                            border = BorderStroke(activeTokens.borderWidth, activeTokens.border),
                        ) {
                            Text(
                                text = themePack.shortCode,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isSelected) activeTokens.primary else activeTokens.textMuted,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                    }
                    Text(
                        text = cardDescription,
                        style = MaterialTheme.typography.bodySmall,
                        color = activeTokens.textMuted,
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                if (isSelected) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CheckCircle,
                            contentDescription = stringResource(R.string.theme_active_badge),
                            tint = activeTokens.primary,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .border(
                                width = activeTokens.borderWidth,
                                color = activeTokens.border,
                                shape = if (activeTokens.terminalChrome) activeTokens.chipShape else CircleShape,
                            ),
                    )
                }
            }

            // Live color swatches extracted directly from this theme's JSON tokens
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val swatches = listOf(
                    previewTokens.bg,
                    previewTokens.surface,
                    previewTokens.primary,
                    previewTokens.secondary,
                    previewTokens.tertiary,
                    previewTokens.textPrimary,
                )
                swatches.forEach { swatchColor ->
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(previewTokens.chipShape)
                            .background(swatchColor)
                            .border(
                                width = 1.dp,
                                color = activeTokens.border,
                                shape = previewTokens.chipShape,
                            ),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LiveThemePreviewCard() {
    val tokens = LocalAtollTokens.current
    val infiniteTransition = rememberInfiniteTransition(label = "preview_cursor_blink")
    val cursorAlpha by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 550),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "cursor_alpha",
    )

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("theme_live_preview_card"),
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
                Text(
                    text = tokens.formatLabel(
                        if (tokens.terminalChrome) {
                            "${tokens.statusPrefix}${stringResource(R.string.settings_live_preview_title)}"
                        } else {
                            stringResource(R.string.settings_live_preview_title)
                        },
                    ),
                    style = MaterialTheme.typography.titleSmall,
                    color = tokens.textPrimary,
                )
                Text(
                    text = tokens.formatLabel("${tokens.surfaceStyle} • ${tokens.densityPreset}"),
                    style = MaterialTheme.typography.labelSmall,
                    color = tokens.textMuted,
                )
            }

            // Simulated search input preview reflecting searchPlaceholder, inputShape & blinkCursor
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("preview_search_placeholder"),
                shape = tokens.inputShape,
                color = tokens.surfaceElevated,
                border = BorderStroke(tokens.borderWidth, tokens.borderFocus),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = tokens.itemMinHeight)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Search,
                        contentDescription = null,
                        tint = tokens.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = tokens.searchPlaceholder,
                        style = MaterialTheme.typography.bodyMedium,
                        color = tokens.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (tokens.blinkCursor) {
                        Box(
                            modifier = Modifier
                                .alpha(cursorAlpha)
                                .size(width = 8.dp, height = 16.dp)
                                .background(tokens.primary),
                        )
                    }
                }
            }

            // 8 Island Palette chips
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = tokens.formatLabel(stringResource(R.string.settings_live_preview_palette)),
                    style = MaterialTheme.typography.labelMedium,
                    color = tokens.textMuted,
                )
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("preview_island_palette_chips"),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    tokens.islandColors.forEach { (tokenName, color) ->
                        Surface(
                            modifier = Modifier.testTag("preview_island_chip_$tokenName"),
                            shape = tokens.chipShape,
                            color = tokens.surfaceElevated,
                            border = BorderStroke(tokens.borderWidth, color),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(tokens.chipShape)
                                        .background(color),
                                )
                                Text(
                                    text = tokens.formatLabel(tokenName),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = tokens.textPrimary,
                                    fontWeight = FontWeight.Medium,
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
private fun LocalDeviceCard(deviceId: String) {
    val tokens = LocalAtollTokens.current

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("settings_local_device_card"),
        shape = tokens.cardShape,
        color = tokens.surface,
        border = BorderStroke(tokens.borderWidth, tokens.border),
        shadowElevation = if (tokens.surfaceStyle == "elevated") tokens.elevation else 0.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(tokens.cardPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                shape = tokens.buttonShape,
                color = tokens.surfaceElevated,
                border = BorderStroke(tokens.borderWidth, tokens.border),
            ) {
                Box(
                    modifier = Modifier.size(40.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Smartphone,
                        contentDescription = null,
                        tint = tokens.tertiary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = tokens.formatLabel(stringResource(R.string.settings_device_id_label)),
                    style = MaterialTheme.typography.labelMedium,
                    color = tokens.textMuted,
                )
                Text(
                    text = deviceId.ifBlank { "…" },
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(R.string.settings_offline_mode_label),
                    style = MaterialTheme.typography.labelSmall,
                    color = tokens.tertiary,
                )
            }
        }
    }
}
