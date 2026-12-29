package com.example

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.sync.SyncStatus
import com.example.ui.AtollShellScreen
import com.example.ui.AtollTab
import com.example.ui.AtollViewModel
import com.example.ui.browser.IslandBrowserScreen
import com.example.ui.browser.IslandWebViewPool
import com.example.ui.devices.DevicesScreen
import com.example.ui.devices.DevicesViewModel
import com.example.ui.islands.IslandsScreen
import com.example.ui.islands.IslandsViewModel
import com.example.ui.onboarding.OnboardingScreen
import com.example.ui.search.GlobalSearchSheet
import com.example.ui.settings.SettingsScreen
import com.example.ui.settings.SettingsViewModel
import com.example.ui.theme.AtollTheme
import com.example.ui.theme.LocalAtollTokens
import com.example.ui.update.UpdateAvailableBanner
import com.example.ui.update.UpdateReleaseDialog
import com.example.ui.vault.VaultScreen
import com.example.ui.vault.VaultViewModel
import com.example.widget.AtollWidgetProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val pendingWidgetAction = MutableStateFlow<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        dispatchWidgetIntent(intent)
        enableEdgeToEdge()
        setContent {
            val container = remember { (application as AtollApp).container }
            val scope = rememberCoroutineScope()
            val viewModel: AtollViewModel = viewModel()
            val islandsViewModel: IslandsViewModel = viewModel(
                factory = remember(container) { IslandsViewModel.factory(container) },
            )
            val vaultViewModel: VaultViewModel = viewModel(
                factory = remember(container) { VaultViewModel.factory(container) },
            )
            val devicesViewModel: DevicesViewModel = viewModel(
                factory = remember(container) { DevicesViewModel.factory(container) },
            )
            val settingsViewModel: SettingsViewModel = viewModel(
                factory = remember(container) { SettingsViewModel.factory(container) },
            )

            val activeThemePack by viewModel.activeThemePack.collectAsStateWithLifecycle()
            val selectedThemeId by viewModel.selectedThemeId.collectAsStateWithLifecycle()
            val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
            val deviceId by viewModel.deviceId.collectAsStateWithLifecycle()
            val activeIslandsCount by viewModel.activeIslandsCount.collectAsStateWithLifecycle()
            val activeBookmarksCount by viewModel.activeBookmarksCount.collectAsStateWithLifecycle()
            val activeIslands by viewModel.activeIslands.collectAsStateWithLifecycle()
            val activeTabs by viewModel.activeTabs.collectAsStateWithLifecycle()
            val activeBookmarks by viewModel.activeBookmarks.collectAsStateWithLifecycle()
            val lanServerState by container.lanServerManager.state.collectAsStateWithLifecycle()
            val syncState by container.syncManager.state.collectAsStateWithLifecycle()
            val updateState by settingsViewModel.updateState.collectAsStateWithLifecycle()
            val widgetAction by pendingWidgetAction.collectAsStateWithLifecycle()

            // Initial null avoids flashing the main shell before DataStore emits onboardingCompleted
            val onboardingCompleted by settingsViewModel.onboardingCompletedFlow.collectAsState(
                initial = null,
            )

            var showGlobalSearch by remember { mutableStateOf(false) }
            var showUpdateDialog by remember { mutableStateOf(false) }
            var openAddBookmarkTrigger by remember { mutableIntStateOf(0) }
            var openedBrowserSession by remember { mutableStateOf<Pair<String, String?>?>(null) }

            val browserWebViewPool = remember { IslandWebViewPool(maxAlive = 5) }
            DisposableEffect(Unit) {
                onDispose {
                    browserWebViewPool.destroyAll()
                }
            }

            LaunchedEffect(onboardingCompleted) {
                if (onboardingCompleted == true) {
                    settingsViewModel.maybeAutoCheckForUpdates()
                }
            }

            LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
                settingsViewModel.onResumeCheckPendingInstall(this@MainActivity)
            }

            val navigateToIsland: (String) -> Unit = remember(viewModel, islandsViewModel) {
                { islandId ->
                    showGlobalSearch = false
                    viewModel.selectTab(AtollTab.ISLANDS)
                    islandsViewModel.focusIsland(islandId)
                }
            }

            // Keep 4x1 Home Screen Widget synchronized with theme, counts, and LAN state
            LaunchedEffect(
                selectedThemeId,
                activeIslandsCount,
                activeBookmarksCount,
                lanServerState.isRunning,
            ) {
                AtollWidgetProvider.requestUpdate(applicationContext)
            }

            // Route 1-tap actions coming from the 4x1 Home Screen Widget
            LaunchedEffect(widgetAction, onboardingCompleted) {
                if (onboardingCompleted == true && widgetAction != null) {
                    when (widgetAction) {
                        AtollWidgetProvider.ACTION_OPEN_SEARCH -> {
                            showGlobalSearch = true
                        }
                        AtollWidgetProvider.ACTION_OPEN_ADD_BOOKMARK -> {
                            showGlobalSearch = false
                            viewModel.selectTab(AtollTab.LIBRARY)
                            openAddBookmarkTrigger += 1
                        }
                        AtollWidgetProvider.ACTION_OPEN_DEVICES -> {
                            showGlobalSearch = false
                            viewModel.selectTab(AtollTab.DEVICES)
                        }
                        AtollWidgetProvider.ACTION_OPEN_HOME -> {
                            showGlobalSearch = false
                        }
                    }
                    pendingWidgetAction.value = null
                }
            }

            AtollTheme(themePack = activeThemePack) {
                val tokens = LocalAtollTokens.current

                LaunchedEffect(tokens.isDark) {
                    val barStyle = if (tokens.isDark) {
                        SystemBarStyle.dark(Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    }
                    enableEdgeToEdge(
                        statusBarStyle = barStyle,
                        navigationBarStyle = barStyle,
                    )
                }

                when (onboardingCompleted) {
                    null -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(tokens.bg),
                        )
                    }

                    false -> {
                        OnboardingScreen(
                            availableThemes = viewModel.availableThemes,
                            selectedThemeId = selectedThemeId,
                            settingsViewModel = settingsViewModel,
                        )
                    }

                    true -> {
                        BackHandler(
                            enabled = openedBrowserSession == null &&
                                (showGlobalSearch || selectedTab != AtollTab.ISLANDS),
                        ) {
                            if (showGlobalSearch) {
                                showGlobalSearch = false
                            } else {
                                viewModel.selectTab(AtollTab.ISLANDS)
                            }
                        }

                        Box(modifier = Modifier.fillMaxSize()) {

                        AtollShellScreen(
                            selectedTab = selectedTab,
                            availableThemes = viewModel.availableThemes,
                            selectedThemeId = selectedThemeId,
                            deviceId = deviceId,
                            activeIslandsCount = activeIslandsCount,
                            activeBookmarksCount = activeBookmarksCount,
                            lanServerState = lanServerState,
                            syncState = syncState,
                            onSelectTab = viewModel::selectTab,
                            onSelectTheme = viewModel::selectTheme,
                            onCycleTheme = viewModel::cycleTheme,
                            onOpenGlobalSearch = { showGlobalSearch = true },
                            onTapSyncIndicator = {
                                if (syncState.isConfigured && syncState.status != SyncStatus.LOCKED) {
                                    scope.launch { container.syncManager.syncNow() }
                                } else {
                                    viewModel.selectTab(AtollTab.SETTINGS)
                                }
                            },
                            topBanner = if (updateState.shouldShowBanner) {
                                {
                                    val available = updateState.availableUpdate
                                    if (available != null) {
                                        UpdateAvailableBanner(
                                            update = available,
                                            onUpdateClick = { showUpdateDialog = true },
                                            onDismissClick = settingsViewModel::dismissUpdateBanner,
                                        )
                                    }
                                }
                            } else {
                                null
                            },
                            islandsContent = { tabModifier ->
                                IslandsScreen(
                                    viewModel = islandsViewModel,
                                    onOpenIslandBrowser = { islandId, initialTabId ->
                                        openedBrowserSession = islandId to initialTabId
                                    },
                                    onParkIsland = { islandId ->
                                        val tabIds = activeTabs
                                            .filter { it.islandId == islandId }
                                            .map { it.id }
                                        browserWebViewPool.destroyTabs(tabIds)
                                        if (openedBrowserSession?.first == islandId) {
                                            openedBrowserSession = null
                                        }
                                    },
                                    modifier = tabModifier,
                                )
                            },
                            libraryContent = { tabModifier ->
                                VaultScreen(
                                    viewModel = vaultViewModel,
                                    onOpenCreatedIsland = navigateToIsland,
                                    modifier = tabModifier,
                                    openAddDialogTrigger = openAddBookmarkTrigger,
                                )
                            },
                            devicesContent = { tabModifier ->
                                DevicesScreen(
                                    viewModel = devicesViewModel,
                                    modifier = tabModifier,
                                    syncManager = container.syncManager,
                                    onNavigateToSettings = { viewModel.selectTab(AtollTab.SETTINGS) },
                                )
                            },
                            settingsContent = { tabModifier ->
                                SettingsScreen(
                                    viewModel = settingsViewModel,
                                    availableThemes = viewModel.availableThemes,
                                    modifier = tabModifier,
                                    syncManager = container.syncManager,
                                )
                            },
                        )

                        if (showGlobalSearch) {
                            GlobalSearchSheet(
                                islands = activeIslands,
                                islandTabs = activeTabs,
                                bookmarks = activeBookmarks,
                                onSelectIsland = navigateToIsland,
                                onDismiss = { showGlobalSearch = false },
                            )
                        }

                        if (showUpdateDialog && updateState.availableUpdate != null) {
                            UpdateReleaseDialog(
                                updateState = updateState,
                                onDownloadAndInstall = {
                                    settingsViewModel.downloadAndInstallUpdate(this@MainActivity)
                                },
                                onOpenUnknownSources = {
                                    settingsViewModel.openUnknownSourcesSettings(this@MainActivity)
                                },
                                onDismiss = { showUpdateDialog = false },
                            )
                        }

                        openedBrowserSession?.let { (browserIslandId, initialTabId) ->
                            IslandBrowserScreen(
                                islandId = browserIslandId,
                                initialTabId = initialTabId,
                                container = container,
                                webViewPool = browserWebViewPool,
                                onMinimize = { openedBrowserSession = null },
                                onParked = { parkedName ->
                                    openedBrowserSession = null
                                    islandsViewModel.postStatus("Ilha \"$parkedName\" estacionada.")
                                },
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        dispatchWidgetIntent(intent)
    }

    private fun dispatchWidgetIntent(intent: Intent?) {
        val action = intent?.getStringExtra(AtollWidgetProvider.EXTRA_WIDGET_ACTION)
        if (!action.isNullOrBlank()) {
            pendingWidgetAction.value = action
            intent.removeExtra(AtollWidgetProvider.EXTRA_WIDGET_ACTION)
        }
    }
}
