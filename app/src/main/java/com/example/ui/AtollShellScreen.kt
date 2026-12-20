package com.example.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.CircleShape
import com.example.R
import com.example.lan.LanServerState
import com.example.sync.SyncManagerState
import com.example.sync.SyncStatus
import com.example.ui.theme.AtollThemePack
import com.example.ui.theme.LocalAtollTokens
import com.example.ui.theme.ThemeRegistry

private data class TabSpec(
    val tab: AtollTab,
    val labelRes: Int,
    val activeIcon: ImageVector,
    val inactiveIcon: ImageVector,
    val testTag: String,
)

private val AtollTabs = listOf(
    TabSpec(
        tab = AtollTab.ISLANDS,
        labelRes = R.string.tab_islands,
        activeIcon = Icons.Filled.Layers,
        inactiveIcon = Icons.Outlined.Layers,
        testTag = "nav_tab_islands",
    ),
    TabSpec(
        tab = AtollTab.LIBRARY,
        labelRes = R.string.tab_library,
        activeIcon = Icons.Filled.Bookmarks,
        inactiveIcon = Icons.Outlined.Bookmarks,
        testTag = "nav_tab_library",
    ),
    TabSpec(
        tab = AtollTab.DEVICES,
        labelRes = R.string.tab_devices,
        activeIcon = Icons.Filled.Devices,
        inactiveIcon = Icons.Outlined.Devices,
        testTag = "nav_tab_devices",
    ),
    TabSpec(
        tab = AtollTab.SETTINGS,
        labelRes = R.string.tab_settings,
        activeIcon = Icons.Filled.Tune,
        inactiveIcon = Icons.Outlined.Tune,
        testTag = "nav_tab_settings",
    ),
)

@Composable
fun AtollShellScreen(
    selectedTab: AtollTab,
    availableThemes: List<AtollThemePack>,
    selectedThemeId: String,
    deviceId: String,
    activeIslandsCount: Int = 0,
    activeBookmarksCount: Int = 0,
    lanServerState: LanServerState = LanServerState(),
    syncState: SyncManagerState = SyncManagerState(),
    onSelectTab: (AtollTab) -> Unit,
    onSelectTheme: (String) -> Unit,
    onCycleTheme: () -> Unit,
    onOpenGlobalSearch: () -> Unit = {},
    onTapSyncIndicator: () -> Unit = { onSelectTab(AtollTab.SETTINGS) },
    topBanner: (@Composable () -> Unit)? = null,
    islandsContent: (@Composable (Modifier) -> Unit)? = null,
    libraryContent: (@Composable (Modifier) -> Unit)? = null,
    devicesContent: (@Composable (Modifier) -> Unit)? = null,
    settingsContent: (@Composable (Modifier) -> Unit)? = null,
) {
    val tokens = LocalAtollTokens.current

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(tokens.bg),
    ) {
        val useNavigationRail = maxWidth >= 600.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = tokens.bg,
            contentColor = tokens.textPrimary,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    AtollTopHeader(
                        selectedThemeId = selectedThemeId,
                        lanServerState = lanServerState,
                        syncState = syncState,
                        onTapLanIndicator = { onSelectTab(AtollTab.DEVICES) },
                        onTapSyncIndicator = onTapSyncIndicator,
                        onOpenGlobalSearch = onOpenGlobalSearch,
                        onCycleTheme = onCycleTheme,
                    )
                    topBanner?.invoke()
                }
            },
            bottomBar = {
                if (!useNavigationRail) {
                    AtollBottomBar(
                        selectedTab = selectedTab,
                        onSelectTab = onSelectTab,
                    )
                }
            },
        ) { innerPadding ->
            if (useNavigationRail) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                ) {
                    AtollSideNavigationRail(
                        selectedTab = selectedTab,
                        onSelectTab = onSelectTab,
                    )
                    AtollTabContent(
                        selectedTab = selectedTab,
                        availableThemes = availableThemes,
                        selectedThemeId = selectedThemeId,
                        deviceId = deviceId,
                        activeIslandsCount = activeIslandsCount,
                        activeBookmarksCount = activeBookmarksCount,
                        onSelectTheme = onSelectTheme,
                        islandsContent = islandsContent,
                        libraryContent = libraryContent,
                        devicesContent = devicesContent,
                        settingsContent = settingsContent,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    )
                }
            } else {
                AtollTabContent(
                    selectedTab = selectedTab,
                    availableThemes = availableThemes,
                    selectedThemeId = selectedThemeId,
                    deviceId = deviceId,
                    activeIslandsCount = activeIslandsCount,
                    activeBookmarksCount = activeBookmarksCount,
                    onSelectTheme = onSelectTheme,
                    islandsContent = islandsContent,
                    libraryContent = libraryContent,
                    devicesContent = devicesContent,
                    settingsContent = settingsContent,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                )
            }
        }
    }
}

@Composable
private fun AtollTopHeader(
    selectedThemeId: String,
    lanServerState: LanServerState,
    syncState: SyncManagerState,
    onTapLanIndicator: () -> Unit,
    onTapSyncIndicator: () -> Unit,
    onOpenGlobalSearch: () -> Unit,
    onCycleTheme: () -> Unit,
) {
    val tokens = LocalAtollTokens.current
    val appName = stringResource(R.string.app_name)
    val cycleThemeCd = stringResource(R.string.cd_cycle_theme)
    val globalSearchCd = stringResource(R.string.cd_global_search)

    val blinkTransition = rememberInfiniteTransition(label = "header_cursor_blink")
    val cursorAlpha by blinkTransition.animateFloat(
        initialValue = 1f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 550),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "header_cursor_alpha",
    )

    val themeIcon = when (selectedThemeId) {
        ThemeRegistry.THEME_CYBER_NEON -> Icons.Filled.Terminal
        ThemeRegistry.THEME_CLEAN_DARK -> Icons.Filled.DarkMode
        else -> Icons.Filled.LightMode
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = tokens.surface,
        shadowElevation = if (tokens.surfaceStyle == "elevated") tokens.elevation else 0.dp,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (tokens.terminalChrome && tokens.commandPrefix.isNotEmpty()) {
                            Text(
                                text = tokens.commandPrefix,
                                style = MaterialTheme.typography.titleLarge,
                                color = tokens.primary,
                            )
                        }
                        Text(
                            text = tokens.formatLabel(appName),
                            style = MaterialTheme.typography.titleLarge,
                            color = tokens.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("header_app_title"),
                        )
                        if (tokens.terminalChrome && tokens.blinkCursor) {
                            Spacer(modifier = Modifier.width(3.dp))
                            Box(
                                modifier = Modifier
                                    .alpha(cursorAlpha)
                                    .size(width = 8.dp, height = 18.dp)
                                    .background(tokens.primary),
                            )
                        }
                    }

                    // Discreet mode/theme badge
                    Surface(
                        modifier = Modifier.testTag("header_theme_badge"),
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

                    // Subtle LAN active indicator when embedded Ktor server is online
                    val activePort = lanServerState.port
                    if (lanServerState.isRunning && activePort != null) {
                        val onlineColor = tokens.islandColor("green")
                        val lanCd = stringResource(R.string.cd_header_lan_active, activePort)
                        val lanText = if (tokens.terminalChrome) {
                            stringResource(R.string.header_lan_badge_tui, activePort)
                        } else {
                            stringResource(R.string.header_lan_badge, activePort)
                        }
                        Surface(
                            modifier = Modifier
                                .testTag("header_lan_status_badge")
                                .semantics { contentDescription = lanCd }
                                .clip(tokens.chipShape)
                                .clickable(role = Role.Button, onClick = onTapLanIndicator),
                            shape = tokens.chipShape,
                            color = tokens.surfaceElevated,
                            border = BorderStroke(tokens.borderWidth, onlineColor),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                if (!tokens.terminalChrome) {
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .clip(CircleShape)
                                            .background(onlineColor),
                                    )
                                }
                                Text(
                                    text = tokens.formatLabel(lanText),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = onlineColor,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    // Clickable Sync status indicator when Sync or E2EE is active
                    if (syncState.isConfigured || syncState.e2eeEnabled) {
                        val syncTint = when (syncState.status) {
                            SyncStatus.SYNCED -> tokens.islandColor("green")
                            SyncStatus.SYNCING -> tokens.primary
                            SyncStatus.LOCKED -> tokens.islandColor("orange")
                            SyncStatus.ERROR -> tokens.error
                            SyncStatus.IDLE -> tokens.textMuted
                        }
                        val syncIcon = when (syncState.status) {
                            SyncStatus.SYNCED -> Icons.Filled.CloudDone
                            SyncStatus.LOCKED -> Icons.Filled.Lock
                            SyncStatus.ERROR -> Icons.Filled.ErrorOutline
                            SyncStatus.SYNCING, SyncStatus.IDLE -> Icons.Filled.Sync
                        }
                        val syncLabel = when (syncState.status) {
                            SyncStatus.SYNCED -> stringResource(R.string.header_sync_synced)
                            SyncStatus.SYNCING -> stringResource(R.string.header_sync_syncing)
                            SyncStatus.LOCKED -> stringResource(R.string.header_sync_locked)
                            SyncStatus.ERROR -> stringResource(R.string.header_sync_error)
                            SyncStatus.IDLE -> stringResource(R.string.header_sync_idle)
                        }
                        val syncCd = stringResource(R.string.cd_header_sync_indicator, syncLabel)
                        Surface(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("header_sync_indicator_button")
                                .semantics { contentDescription = syncCd }
                                .clip(tokens.buttonShape)
                                .clickable(
                                    role = Role.Button,
                                    onClick = onTapSyncIndicator,
                                ),
                            shape = tokens.buttonShape,
                            color = tokens.surfaceElevated,
                            border = BorderStroke(tokens.borderWidth, syncTint),
                        ) {
                            Box(
                                modifier = Modifier
                                    .heightIn(min = 40.dp)
                                    .padding(horizontal = 9.dp, vertical = 8.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = syncIcon,
                                    contentDescription = null,
                                    tint = syncTint,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }

                    // Global search button (48.dp minimum interactive target)
                    Surface(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("header_global_search_button")
                            .semantics { contentDescription = globalSearchCd }
                            .clip(tokens.buttonShape)
                            .clickable(
                                role = Role.Button,
                                onClick = onOpenGlobalSearch,
                            ),
                        shape = tokens.buttonShape,
                        color = tokens.surfaceElevated,
                        border = BorderStroke(tokens.borderWidth, tokens.border),
                    ) {
                        Box(
                            modifier = Modifier
                                .heightIn(min = 40.dp)
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Search,
                                contentDescription = null,
                                tint = tokens.primary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }

                    // Quick theme switcher button (48.dp minimum interactive target)
                    Surface(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("header_cycle_theme_button")
                            .semantics { contentDescription = cycleThemeCd }
                            .clip(tokens.buttonShape)
                            .clickable(
                                role = Role.Button,
                                onClick = onCycleTheme,
                            ),
                        shape = tokens.buttonShape,
                        color = tokens.surfaceElevated,
                        border = BorderStroke(tokens.borderWidth, tokens.border),
                    ) {
                        Row(
                            modifier = Modifier
                                .heightIn(min = 40.dp)
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = themeIcon,
                                contentDescription = null,
                                tint = tokens.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = tokens.formatLabel(tokens.shortCode),
                                style = MaterialTheme.typography.labelMedium,
                                color = tokens.textPrimary,
                            )
                        }
                    }
                }
            }
            HorizontalDivider(
                thickness = tokens.borderWidth,
                color = tokens.border,
            )
        }
    }
}

@Composable
private fun AtollBottomBar(
    selectedTab: AtollTab,
    onSelectTab: (AtollTab) -> Unit,
) {
    val tokens = LocalAtollTokens.current

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = tokens.surface,
        shadowElevation = if (tokens.surfaceStyle == "elevated") tokens.elevation else 0.dp,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            HorizontalDivider(
                thickness = tokens.borderWidth,
                color = tokens.border,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                AtollTabs.forEach { spec ->
                    val isSelected = spec.tab == selectedTab
                    val label = tokens.formatLabel(stringResource(spec.labelRes))
                    val contentColor = if (isSelected) tokens.primary else tokens.textMuted

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 52.dp)
                            .testTag(spec.testTag)
                            .semantics { selected = isSelected }
                            .clip(tokens.buttonShape)
                            .clickable(
                                role = Role.Tab,
                                onClick = { onSelectTab(spec.tab) },
                            )
                            .padding(vertical = 4.dp, horizontal = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Surface(
                            shape = tokens.chipShape,
                            color = if (isSelected) tokens.surfaceElevated else tokens.surface,
                            border = if (isSelected) {
                                BorderStroke(tokens.borderWidth, tokens.borderFocus)
                            } else {
                                null
                            },
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = if (isSelected) spec.activeIcon else spec.inactiveIcon,
                                    contentDescription = label,
                                    tint = contentColor,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
                            color = contentColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AtollSideNavigationRail(
    selectedTab: AtollTab,
    onSelectTab: (AtollTab) -> Unit,
) {
    val tokens = LocalAtollTokens.current

    Row(modifier = Modifier.fillMaxHeight()) {
        Column(
            modifier = Modifier
                .width(96.dp)
                .fillMaxHeight()
                .background(tokens.surface)
                .navigationBarsPadding()
                .padding(horizontal = 8.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AtollTabs.forEach { spec ->
                val isSelected = spec.tab == selectedTab
                val label = tokens.formatLabel(stringResource(spec.labelRes))
                val contentColor = if (isSelected) tokens.primary else tokens.textMuted

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .testTag(spec.testTag)
                        .semantics { selected = isSelected }
                        .clip(tokens.buttonShape)
                        .background(if (isSelected) tokens.surfaceElevated else tokens.surface)
                        .clickable(
                            role = Role.Tab,
                            onClick = { onSelectTab(spec.tab) },
                        )
                        .padding(vertical = 8.dp, horizontal = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = if (isSelected) spec.activeIcon else spec.inactiveIcon,
                        contentDescription = label,
                        tint = contentColor,
                        modifier = Modifier.size(22.dp),
                    )
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = contentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        VerticalDivider(
            thickness = tokens.borderWidth,
            color = tokens.border,
        )
    }
}

@Composable
private fun AtollTabContent(
    selectedTab: AtollTab,
    availableThemes: List<AtollThemePack>,
    selectedThemeId: String,
    deviceId: String,
    activeIslandsCount: Int,
    activeBookmarksCount: Int,
    onSelectTheme: (String) -> Unit,
    islandsContent: (@Composable (Modifier) -> Unit)?,
    libraryContent: (@Composable (Modifier) -> Unit)?,
    devicesContent: (@Composable (Modifier) -> Unit)?,
    settingsContent: (@Composable (Modifier) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    when (selectedTab) {
        AtollTab.ISLANDS -> if (islandsContent != null) {
            islandsContent(modifier)
        } else {
            EmptyTabState(
                icon = Icons.Outlined.Layers,
                title = stringResource(R.string.empty_islands_title),
                subtitle = stringResource(R.string.empty_islands_subtitle),
                countLabel = if (activeIslandsCount == 1) {
                    stringResource(R.string.count_islands_singular)
                } else {
                    stringResource(R.string.count_islands_badge, activeIslandsCount)
                },
                testTag = "empty_state_islands",
                countTestTag = "empty_count_islands",
                modifier = modifier,
            )
        }
        AtollTab.LIBRARY -> if (libraryContent != null) {
            libraryContent(modifier)
        } else {
            EmptyTabState(
                icon = Icons.Outlined.Bookmarks,
                title = stringResource(R.string.empty_library_title),
                subtitle = stringResource(R.string.empty_library_subtitle),
                countLabel = if (activeBookmarksCount == 1) {
                    stringResource(R.string.count_bookmarks_singular)
                } else {
                    stringResource(R.string.count_bookmarks_badge, activeBookmarksCount)
                },
                testTag = "empty_state_library",
                countTestTag = "empty_count_library",
                modifier = modifier,
            )
        }
        AtollTab.DEVICES -> if (devicesContent != null) {
            devicesContent(modifier)
        } else {
            EmptyTabState(
                icon = Icons.Outlined.Devices,
                title = stringResource(R.string.empty_devices_title),
                subtitle = stringResource(R.string.empty_devices_subtitle),
                countLabel = null,
                testTag = "empty_state_devices",
                countTestTag = null,
                modifier = modifier,
            )
        }
        AtollTab.SETTINGS -> if (settingsContent != null) {
            settingsContent(modifier)
        } else {
            SettingsAppearanceScreen(
                themes = availableThemes,
                selectedThemeId = selectedThemeId,
                deviceId = deviceId,
                onSelectTheme = onSelectTheme,
                modifier = modifier,
            )
        }
    }
}

@Composable
private fun EmptyTabState(
    icon: ImageVector,
    title: String,
    subtitle: String,
    countLabel: String?,
    testTag: String,
    countTestTag: String?,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalAtollTokens.current

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(tokens.bg)
            .padding(24.dp)
            .testTag(testTag),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 440.dp),
            shape = tokens.cardShape,
            color = tokens.surface,
            border = BorderStroke(tokens.borderWidth, tokens.border),
            shadowElevation = if (tokens.surfaceStyle == "elevated") tokens.elevation else 0.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    shape = tokens.buttonShape,
                    color = tokens.surfaceElevated,
                    border = BorderStroke(tokens.borderWidth, tokens.border),
                ) {
                    Box(
                        modifier = Modifier.size(56.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = tokens.primary,
                            modifier = Modifier.size(28.dp),
                        )
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))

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
                    textAlign = TextAlign.Center,
                )

                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = tokens.textMuted,
                    textAlign = TextAlign.Center,
                )

                if (countLabel != null) {
                    Surface(
                        modifier = if (countTestTag != null) Modifier.testTag(countTestTag) else Modifier,
                        shape = tokens.chipShape,
                        color = tokens.surfaceElevated,
                        border = BorderStroke(tokens.borderWidth, tokens.border),
                    ) {
                        Text(
                            text = tokens.formatLabel(countLabel),
                            style = MaterialTheme.typography.labelMedium,
                            color = tokens.primary,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                        )
                    }
                }
            }
        }
    }
}
