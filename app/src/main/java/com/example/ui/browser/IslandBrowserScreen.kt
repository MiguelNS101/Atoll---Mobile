package com.example.ui.browser

import android.graphics.Bitmap
import android.view.View
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.PauseCircleOutline
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.AppContainer
import com.example.R
import com.example.core.Island
import com.example.core.IslandStatus
import com.example.core.IslandTab
import com.example.data.repository.SaveBookmarkInput
import com.example.data.repository.SaveBookmarkStatus
import com.example.ui.islands.atollTextFieldColors
import com.example.ui.theme.LocalAtollTokens
import com.example.ui.util.openUrlInCustomTab
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Full-screen internal multi-tab browser for an active Island, mirroring the "Living Island"
 * experience of the desktop extension. Every tab mutation (new tab, live URL/title navigation,
 * closing tab, parking island) persists atomically to Room + `sync_outbox`.
 */
@Composable
fun IslandBrowserScreen(
    islandId: String,
    initialTabId: String?,
    container: AppContainer,
    webViewPool: IslandWebViewPool,
    onMinimize: () -> Unit,
    onParked: (islandName: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalAtollTokens.current
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()

    val islandFlow = remember(container, islandId) {
        container.outboxRepository.observeActiveIslands().map { list ->
            list.firstOrNull { it.id == islandId }
        }
    }
    val tabsFlow = remember(container, islandId) {
        container.outboxRepository.observeAllActiveTabs().map { list ->
            list.filter { it.islandId == islandId }.sortedBy { it.sortOrder }
        }
    }

    val island by islandFlow.collectAsStateWithLifecycle(initialValue = null)
    val tabs by tabsFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val deviceId by container.localSettings.deviceId.collectAsStateWithLifecycle(initialValue = "android")

    var selectedTabId by remember(islandId, initialTabId) { mutableStateOf(initialTabId) }
    var urlInput by remember(islandId) { mutableStateOf("") }
    var isUrlFocused by remember { mutableStateOf(false) }
    var canGoBack by remember { mutableStateOf(false) }
    var canGoForward by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(false) }
    var loadProgress by remember { mutableIntStateOf(0) }
    var activePageTitle by remember { mutableStateOf("") }
    var feedbackMessage by remember { mutableStateOf<String?>(null) }
    var showNewTabDialog by remember { mutableStateOf(false) }

    // Reference to the hosted FrameLayout container for swapping pooled WebViews
    var containerFrameRef by remember { mutableStateOf<FrameLayout?>(null) }

    // Debounce jobs & last-persisted guards per tabId for live Room + sync_outbox sync
    val navSyncJobs = remember(islandId) { mutableMapOf<String, Job>() }
    val lastSyncedNav = remember(islandId) { mutableMapOf<String, Pair<String, String>>() }

    val tabStripState = rememberLazyListState()

    // Keep selectedTabId valid as Room tabs emit/update
    LaunchedEffect(tabs) {
        for (t in tabs) {
            lastSyncedNav.putIfAbsent(t.id, t.url to t.title)
        }
        val currentId = selectedTabId
        if (currentId == null || tabs.none { it.id == currentId }) {
            selectedTabId = when {
                initialTabId != null && tabs.any { it.id == initialTabId } -> initialTabId
                else -> tabs.firstOrNull()?.id
            }
        }
    }

    val selectedTab: IslandTab? = remember(tabs, selectedTabId) {
        tabs.firstOrNull { it.id == selectedTabId } ?: tabs.firstOrNull()
    }

    // Auto-scroll bottom tab strip to keep the active tab visible
    LaunchedEffect(selectedTab?.id, tabs.size) {
        val index = tabs.indexOfFirst { it.id == selectedTab?.id }
        if (index >= 0) {
            tabStripState.animateScrollToItem(index)
        }
    }

    // Auto-dismiss transient inline feedback after 2.6 seconds
    LaunchedEffect(feedbackMessage) {
        if (feedbackMessage != null) {
            delay(2_600L)
            feedbackMessage = null
        }
    }

    // Sync address bar & nav buttons when switching active tab
    LaunchedEffect(selectedTab?.id) {
        val tab = selectedTab
        if (tab == null) {
            if (!isUrlFocused) urlInput = ""
            activePageTitle = ""
            canGoBack = false
            canGoForward = false
            isLoading = false
            loadProgress = 0
        } else {
            val existingWebView = webViewPool.getExisting(tab.id)
            val currentUrl = existingWebView?.url?.takeIf { it.startsWith("http", ignoreCase = true) }
                ?: tab.url
            val currentTitle = existingWebView?.title?.takeIf { it.isNotBlank() } ?: tab.title
            if (!isUrlFocused) {
                urlInput = currentUrl
            }
            activePageTitle = currentTitle
            canGoBack = existingWebView?.canGoBack() == true
            canGoForward = existingWebView?.canGoForward() == true
            val progress = existingWebView?.progress ?: 100
            loadProgress = progress
            isLoading = existingWebView != null && progress in 1..99
        }
    }

    val latestSelectedTabId by rememberUpdatedState(selectedTab?.id)
    val latestIsUrlFocused by rememberUpdatedState(isUrlFocused)
    val latestDeviceId by rememberUpdatedState(deviceId.ifBlank { "android" })
    val latestTabs by rememberUpdatedState(tabs)

    val scheduleLiveNavSync: (tabId: String, url: String?, title: String?) -> Unit = remember(islandId) {
        { tabId, rawUrl, rawTitle ->
            val candidateUrl = rawUrl?.trim().orEmpty()
            if (candidateUrl.startsWith("http://", ignoreCase = true) ||
                candidateUrl.startsWith("https://", ignoreCase = true)
            ) {
                val candidateTitle = rawTitle?.trim().orEmpty()
                val previous = lastSyncedNav[tabId]
                val roomTab = latestTabs.firstOrNull { it.id == tabId }
                val sameAsLast = previous != null &&
                    previous.first == candidateUrl &&
                    (candidateTitle.isEmpty() || previous.second == candidateTitle)
                val sameAsRoom = roomTab != null &&
                    roomTab.url == candidateUrl &&
                    (candidateTitle.isEmpty() || roomTab.title == candidateTitle)

                if (!sameAsLast && !sameAsRoom) {
                    navSyncJobs[tabId]?.cancel()
                    navSyncJobs[tabId] = scope.launch {
                        delay(350L)
                        val updated = withContext(Dispatchers.IO) {
                            container.islandsUseCases.updateTabNavigation(
                                tabId = tabId,
                                url = candidateUrl,
                                title = candidateTitle.ifBlank { null },
                                sourceDevice = latestDeviceId,
                            )
                        }
                        if (updated != null) {
                            lastSyncedNav[tabId] = updated.url to updated.title
                        }
                    }
                }
            }
        }
    }

    // Helper that binds live WebViewClient + WebChromeClient callbacks for a given tabId
    val bindWebViewClients: (WebView, String) -> Unit = remember(islandId) {
        { webView, tabId ->
            webView.webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?,
                ): Boolean {
                    val target = request?.url?.toString().orEmpty()
                    if (target.startsWith("http://", ignoreCase = true) ||
                        target.startsWith("https://", ignoreCase = true)
                    ) {
                        return false
                    }
                    return false
                }

                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                    super.onPageStarted(view, url, favicon)
                    if (tabId == latestSelectedTabId) {
                        isLoading = true
                        if (loadProgress == 0 || loadProgress >= 100) {
                            loadProgress = 12
                        }
                        if (!latestIsUrlFocused && !url.isNullOrBlank()) {
                            urlInput = url
                        }
                        canGoBack = view?.canGoBack() == true
                        canGoForward = view?.canGoForward() == true
                    }
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    val resolvedUrl = url ?: view?.url
                    val resolvedTitle = view?.title
                    if (tabId == latestSelectedTabId) {
                        isLoading = false
                        loadProgress = 100
                        if (!latestIsUrlFocused && !resolvedUrl.isNullOrBlank()) {
                            urlInput = resolvedUrl
                        }
                        if (!resolvedTitle.isNullOrBlank()) {
                            activePageTitle = resolvedTitle
                        }
                        canGoBack = view?.canGoBack() == true
                        canGoForward = view?.canGoForward() == true
                    }
                    scheduleLiveNavSync(tabId, resolvedUrl, resolvedTitle)
                }

                override fun doUpdateVisitedHistory(
                    view: WebView?,
                    url: String?,
                    isReload: Boolean,
                ) {
                    super.doUpdateVisitedHistory(view, url, isReload)
                    val resolvedUrl = url ?: view?.url
                    val resolvedTitle = view?.title
                    if (tabId == latestSelectedTabId) {
                        if (!latestIsUrlFocused && !resolvedUrl.isNullOrBlank()) {
                            urlInput = resolvedUrl
                        }
                        canGoBack = view?.canGoBack() == true
                        canGoForward = view?.canGoForward() == true
                    }
                    if (!isReload) {
                        scheduleLiveNavSync(tabId, resolvedUrl, resolvedTitle)
                    }
                }
            }

            webView.webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    super.onProgressChanged(view, newProgress)
                    if (tabId == latestSelectedTabId) {
                        loadProgress = newProgress.coerceIn(0, 100)
                        isLoading = newProgress in 1..99
                        canGoBack = view?.canGoBack() == true
                        canGoForward = view?.canGoForward() == true
                    }
                }

                override fun onReceivedTitle(view: WebView?, title: String?) {
                    super.onReceivedTitle(view, title)
                    if (tabId == latestSelectedTabId && !title.isNullOrBlank()) {
                        activePageTitle = title
                    }
                    scheduleLiveNavSync(tabId, view?.url, title)
                }
            }
        }
    }

    // Detach pooled WebViews from this screen's FrameLayout on dispose (minimize),
    // cancelling pending debounce jobs without destroying pooled WebViews until parked or Activity finishes.
    DisposableEffect(islandId) {
        onDispose {
            navSyncJobs.values.forEach { it.cancel() }
            navSyncJobs.clear()
            containerFrameRef?.removeAllViews()
            containerFrameRef = null
        }
    }

    // Intercept system back button: navigate back inside active WebView, else return to Islands
    BackHandler(enabled = true) {
        if (showNewTabDialog) {
            showNewTabDialog = false
            return@BackHandler
        }
        val activeWebView = selectedTab?.let { webViewPool.getExisting(it.id) }
        if (activeWebView != null && activeWebView.canGoBack()) {
            activeWebView.goBack()
        } else {
            onMinimize()
        }
    }

    val accentColor: Color = island?.let {
        tokens.islandColors[it.colorToken.wireValue]
    } ?: tokens.primary

    val navigateFromAddressBar: (String) -> Unit = { rawQuery ->
        val resolvedUrl = resolveBrowserInputToUrl(rawQuery)
        if (resolvedUrl.isNotEmpty()) {
            focusManager.clearFocus()
            keyboardController?.hide()
            val tab = selectedTab
            if (tab != null) {
                val activeWebView = webViewPool.getExisting(tab.id)
                urlInput = resolvedUrl
                if (activeWebView != null) {
                    activeWebView.loadUrl(resolvedUrl)
                } else {
                    scheduleLiveNavSync(tab.id, resolvedUrl, null)
                }
            } else {
                // Empty island: create first tab right away
                scope.launch {
                    runCatching {
                        withContext(Dispatchers.IO) {
                            container.islandsUseCases.addTabToIsland(
                                islandId = islandId,
                                url = resolvedUrl,
                                title = null,
                                sourceDevice = latestDeviceId,
                            )
                        }
                    }.onSuccess { result ->
                        selectedTabId = result.tab.id
                    }.onFailure { err ->
                        feedbackMessage = err.message ?: "Não foi possível abrir a URL."
                    }
                }
            }
        }
    }

    val closeTab: (IslandTab) -> Unit = { tabToClose ->
        val currentIndex = tabs.indexOfFirst { it.id == tabToClose.id }
        val neighbor = when {
            tabs.size <= 1 -> null
            currentIndex < tabs.lastIndex -> tabs[currentIndex + 1]
            currentIndex > 0 -> tabs[currentIndex - 1]
            else -> null
        }
        navSyncJobs.remove(tabToClose.id)?.cancel()
        lastSyncedNav.remove(tabToClose.id)
        webViewPool.destroyTab(tabToClose.id)
        if (neighbor != null) {
            selectedTabId = neighbor.id
        }
        scope.launch {
            withContext(Dispatchers.IO) {
                container.islandsUseCases.removeTabFromIsland(tabToClose.id)
            }
            if (neighbor == null) {
                onMinimize()
            }
        }
    }

    val parkCurrentIsland: () -> Unit = {
        val currentName = island?.name ?: "Ilha"
        navSyncJobs.values.forEach { it.cancel() }
        navSyncJobs.clear()
        containerFrameRef?.removeAllViews()
        webViewPool.destroyAll()
        scope.launch {
            withContext(Dispatchers.IO) {
                container.islandsUseCases.updateIsland(
                    islandId = islandId,
                    status = IslandStatus.PARKED.wireValue,
                )
            }
            onParked(currentName)
        }
    }

    val saveCurrentPageToBookmarks: () -> Unit = {
        val activeWebView = selectedTab?.let { webViewPool.getExisting(it.id) }
        val currentUrl = activeWebView?.url?.takeIf { it.startsWith("http", ignoreCase = true) }
            ?: selectedTab?.url
            ?: urlInput.trim()
        val currentTitle = activeWebView?.title?.takeIf { it.isNotBlank() }
            ?: activePageTitle.takeIf { it.isNotBlank() }
            ?: selectedTab?.title

        if (currentUrl.startsWith("http", ignoreCase = true)) {
            scope.launch {
                runCatching {
                    withContext(Dispatchers.IO) {
                        container.saveBookmarkUseCase(
                            input = SaveBookmarkInput(
                                url = currentUrl,
                                title = currentTitle,
                            ),
                        )
                    }
                }.onSuccess { result ->
                    feedbackMessage = when (result.status) {
                        SaveBookmarkStatus.CREATED ->
                            "Salvo nos Favoritos (${result.bookmark.folderPath})"
                        SaveBookmarkStatus.MERGED ->
                            "Atualizado nos Favoritos (${result.bookmark.folderPath})"
                    }
                }.onFailure { err ->
                    feedbackMessage = err.message ?: "Não foi possível salvar nos Favoritos."
                }
            }
        }
    }

    Surface(
        modifier = modifier
            .fillMaxSize()
            .testTag("island_browser_screen"),
        color = tokens.bg,
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top Chrome (Status bar safe area + Address bar + Controls + 2dp Progress)
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = tokens.surface,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding(),
                ) {
                    // Row 1: Minimize + Editable URL Bar + Highlighted "Estacionar" button
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        IconButton(
                            onClick = onMinimize,
                            modifier = Modifier.testTag("browser_minimize_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.KeyboardArrowDown,
                                contentDescription = stringResource(R.string.browser_cd_minimize),
                                tint = tokens.textPrimary,
                                modifier = Modifier.size(24.dp),
                            )
                        }

                        // Editable URL / Search bar
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .heightIn(min = 42.dp),
                            shape = tokens.inputShape,
                            color = tokens.surfaceElevated,
                            border = BorderStroke(
                                width = tokens.borderWidth,
                                color = if (isUrlFocused) tokens.borderFocus else tokens.border,
                            ),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Public,
                                    contentDescription = null,
                                    tint = accentColor,
                                    modifier = Modifier.size(16.dp),
                                )
                                Box(
                                    modifier = Modifier.weight(1f),
                                    contentAlignment = Alignment.CenterStart,
                                ) {
                                    val displayedValue = if (isUrlFocused) {
                                        urlInput
                                    } else {
                                        extractCompactHost(urlInput).ifBlank { urlInput }
                                    }
                                    if (displayedValue.isEmpty()) {
                                        Text(
                                            text = stringResource(R.string.browser_url_placeholder),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = tokens.textMuted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    BasicTextField(
                                        value = displayedValue,
                                        onValueChange = { urlInput = it },
                                        singleLine = true,
                                        textStyle = MaterialTheme.typography.bodySmall.copy(
                                            color = tokens.textPrimary,
                                        ),
                                        cursorBrush = SolidColor(tokens.primary),
                                        keyboardOptions = KeyboardOptions(
                                            imeAction = ImeAction.Go,
                                            keyboardType = KeyboardType.Uri,
                                        ),
                                        keyboardActions = KeyboardActions(
                                            onGo = { navigateFromAddressBar(urlInput) },
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .onFocusChanged { focusState ->
                                                isUrlFocused = focusState.isFocused
                                                if (!focusState.isFocused) {
                                                    val active = selectedTab?.let {
                                                        webViewPool.getExisting(it.id)?.url
                                                    } ?: selectedTab?.url
                                                    if (!active.isNullOrBlank()) {
                                                        urlInput = active
                                                    }
                                                }
                                            }
                                            .testTag("browser_url_input"),
                                    )
                                }
                            }
                        }

                        // Highlighted "Estacionar" button
                        Surface(
                            modifier = Modifier
                                .clip(tokens.buttonShape)
                                .clickable(
                                    role = Role.Button,
                                    onClick = parkCurrentIsland,
                                )
                                .testTag("browser_park_button"),
                            shape = tokens.buttonShape,
                            color = tokens.primary,
                        ) {
                            Row(
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .padding(horizontal = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.PauseCircleOutline,
                                    contentDescription = null,
                                    tint = tokens.onPrimary,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = tokens.formatLabel(stringResource(R.string.island_action_park)),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = tokens.onPrimary,
                                )
                            }
                        }
                    }

                    // Row 2: Compact navigation & quick action icons (all full 48dp touch targets)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = {
                                    selectedTab?.let { webViewPool.getExisting(it.id)?.goBack() }
                                },
                                enabled = canGoBack,
                                modifier = Modifier.testTag("browser_nav_back"),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = stringResource(R.string.browser_cd_back),
                                    tint = if (canGoBack) tokens.textPrimary else tokens.border,
                                    modifier = Modifier.size(20.dp),
                                )
                            }

                            IconButton(
                                onClick = {
                                    selectedTab?.let { webViewPool.getExisting(it.id)?.goForward() }
                                },
                                enabled = canGoForward,
                                modifier = Modifier.testTag("browser_nav_forward"),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                    contentDescription = stringResource(R.string.browser_cd_forward),
                                    tint = if (canGoForward) tokens.textPrimary else tokens.border,
                                    modifier = Modifier.size(20.dp),
                                )
                            }

                            IconButton(
                                onClick = {
                                    val wv = selectedTab?.let { webViewPool.getExisting(it.id) }
                                    if (wv != null) {
                                        if (isLoading) {
                                            wv.stopLoading()
                                            isLoading = false
                                        } else {
                                            wv.reload()
                                        }
                                    }
                                },
                                enabled = selectedTab != null,
                                modifier = Modifier.testTag("browser_nav_reload"),
                            ) {
                                Icon(
                                    imageVector = if (isLoading) Icons.Filled.Close else Icons.Filled.Refresh,
                                    contentDescription = stringResource(
                                        if (isLoading) R.string.browser_cd_stop else R.string.browser_cd_reload,
                                    ),
                                    tint = if (selectedTab != null) tokens.textPrimary else tokens.border,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = saveCurrentPageToBookmarks,
                                enabled = selectedTab != null,
                                modifier = Modifier.testTag("browser_save_bookmark"),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.BookmarkAdd,
                                    contentDescription = stringResource(R.string.browser_cd_save_bookmark),
                                    tint = if (selectedTab != null) tokens.tertiary else tokens.border,
                                    modifier = Modifier.size(20.dp),
                                )
                            }

                            IconButton(
                                onClick = {
                                    val activeUrl = selectedTab?.let {
                                        webViewPool.getExisting(it.id)?.url
                                    }?.takeIf { it.startsWith("http", ignoreCase = true) }
                                        ?: selectedTab?.url
                                    if (!activeUrl.isNullOrBlank()) {
                                        openUrlInCustomTab(
                                            context = context,
                                            url = activeUrl,
                                            toolbarColorArgb = tokens.surface.toArgb(),
                                        )
                                    }
                                },
                                enabled = selectedTab != null,
                                modifier = Modifier.testTag("browser_open_chrome"),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                    contentDescription = stringResource(R.string.browser_cd_open_chrome),
                                    tint = if (selectedTab != null) tokens.primary else tokens.border,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }

                    // Thin 2dp loading progress indicator right beneath the top bar
                    if (isLoading && loadProgress in 1..99) {
                        LinearProgressIndicator(
                            progress = { loadProgress / 100f },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(2.dp)
                                .testTag("browser_progress_indicator"),
                            color = accentColor,
                            trackColor = tokens.border,
                        )
                    } else {
                        HorizontalDivider(thickness = tokens.borderWidth, color = tokens.border)
                    }

                    // Quick inline feedback (e.g., bookmark saved)
                    AnimatedVisibility(visible = feedbackMessage != null) {
                        feedbackMessage?.let { msg ->
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                color = tokens.surfaceElevated,
                            ) {
                                Text(
                                    text = if (tokens.terminalChrome && tokens.statusPrefix.isNotEmpty()) {
                                        "${tokens.statusPrefix}$msg"
                                    } else {
                                        msg
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = tokens.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 6.dp)
                                        .testTag("browser_feedback_banner"),
                                )
                            }
                        }
                    }
                }
            }

            // Central WebView Container (FrameLayout swapping pooled WebViews without recreating)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .background(tokens.bg),
            ) {
                if (selectedTab == null) {
                    EmptyIslandBrowserPlaceholder(
                        islandName = island?.name.orEmpty(),
                        accentColor = accentColor,
                        onAddFirstTab = { showNewTabDialog = true },
                    )
                } else {
                    AndroidView(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("browser_webview_container"),
                        factory = { ctx ->
                            FrameLayout(ctx).also { frame ->
                                containerFrameRef = frame
                            }
                        },
                        update = { frame ->
                            containerFrameRef = frame
                            val tab = selectedTab
                            val (webView, wasCreated) = webViewPool.getOrCreate(
                                tabId = tab.id,
                                context = frame.context,
                            )
                            bindWebViewClients(webView, tab.id)

                            // Detach any child views that were evicted from the LRU pool
                            for (i in frame.childCount - 1 downTo 0) {
                                val child = frame.getChildAt(i)
                                if (child is WebView && child !== webView && !webViewPool.containsWebView(child)) {
                                    frame.removeViewAt(i)
                                }
                            }

                            // Attach active WebView to this FrameLayout if not already attached
                            if (webView.parent !== frame) {
                                (webView.parent as? ViewGroup)?.removeView(webView)
                                frame.addView(
                                    webView,
                                    FrameLayout.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                    ),
                                )
                            }

                            // Toggle visibility across pooled children without recreating
                            for (i in 0 until frame.childCount) {
                                val child = frame.getChildAt(i)
                                child.visibility = if (child === webView) View.VISIBLE else View.GONE
                            }

                            if (wasCreated) {
                                webView.loadUrl(tab.url)
                            }
                        },
                    )
                }
            }

            // Bottom Island Tab Strip (colored island indicator + scrollable tab pills + "+" button)
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("browser_bottom_tab_bar"),
                color = tokens.surface,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .imePadding(),
                ) {
                    HorizontalDivider(thickness = tokens.borderWidth, color = tokens.border)

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        // Colored Island indicator badge
                        IslandIndicatorPill(
                            island = island,
                            accentColor = accentColor,
                            tabCount = tabs.size,
                        )

                        // Scrollable tab pills
                        LazyRow(
                            state = tabStripState,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("browser_tabs_lazy_row"),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            contentPadding = PaddingValues(end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            items(
                                items = tabs,
                                key = { it.id },
                            ) { tab ->
                                val isActive = tab.id == selectedTab?.id
                                BrowserTabChip(
                                    tab = tab,
                                    isActive = isActive,
                                    accentColor = accentColor,
                                    onSelect = {
                                        focusManager.clearFocus()
                                        selectedTabId = tab.id
                                    },
                                    onClose = { closeTab(tab) },
                                )
                            }
                        }

                        // "+" New Tab button at end of tab strip
                        IconButton(
                            onClick = { showNewTabDialog = true },
                            modifier = Modifier.testTag("browser_new_tab_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Add,
                                contentDescription = stringResource(R.string.browser_cd_new_tab),
                                tint = tokens.primary,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                }
            }
        }
    }

    if (showNewTabDialog) {
        NewBrowserTabDialog(
            islandName = island?.name.orEmpty(),
            onDismiss = { showNewTabDialog = false },
            onSubmit = { rawInput ->
                val resolvedUrl = resolveBrowserInputToUrl(rawInput)
                if (resolvedUrl.isNotEmpty()) {
                    showNewTabDialog = false
                    scope.launch {
                        runCatching {
                            withContext(Dispatchers.IO) {
                                container.islandsUseCases.addTabToIsland(
                                    islandId = islandId,
                                    url = resolvedUrl,
                                    title = null,
                                    sourceDevice = latestDeviceId,
                                )
                            }
                        }.onSuccess { result ->
                            selectedTabId = result.tab.id
                            // If the tab already existed in the pool with an older URL, load the resolved URL
                            webViewPool.getExisting(result.tab.id)?.loadUrl(resolvedUrl)
                        }.onFailure { err ->
                            feedbackMessage = err.message ?: "URL inválida."
                        }
                    }
                }
            },
        )
    }
}

@Composable
private fun IslandIndicatorPill(
    island: Island?,
    accentColor: Color,
    tabCount: Int,
) {
    val tokens = LocalAtollTokens.current
    Surface(
        shape = tokens.chipShape,
        color = tokens.surfaceElevated,
        border = BorderStroke(tokens.borderWidth, accentColor),
        modifier = Modifier.testTag("browser_island_indicator"),
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = 36.dp)
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(accentColor),
            )
            Text(
                text = island?.name?.take(12) ?: "$tabCount",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = tokens.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 80.dp),
            )
        }
    }
}

@Composable
private fun BrowserTabChip(
    tab: IslandTab,
    isActive: Boolean,
    accentColor: Color,
    onSelect: () -> Unit,
    onClose: () -> Unit,
) {
    val tokens = LocalAtollTokens.current
    val chipLabel = remember(tab.title, tab.domain) {
        tab.title.trim().ifEmpty { tab.domain }
    }

    Surface(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .widthIn(min = 88.dp, max = 188.dp)
            .clip(tokens.buttonShape)
            .clickable(
                role = Role.Tab,
                onClick = onSelect,
            )
            .testTag("browser_tab_chip_${tab.id}"),
        shape = tokens.buttonShape,
        color = if (isActive) tokens.surfaceElevated else tokens.bg,
        border = BorderStroke(
            width = if (isActive) 2.dp else tokens.borderWidth,
            color = if (isActive) tokens.primary else tokens.border,
        ),
    ) {
        Row(
            modifier = Modifier.padding(
                start = 10.dp,
                end = if (isActive) 2.dp else 10.dp,
                top = 4.dp,
                bottom = 4.dp,
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(if (isActive) accentColor else tokens.textMuted),
            )

            Column(
                modifier = Modifier.weight(1f, fill = false),
                verticalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                Text(
                    text = chipLabel,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (isActive) tokens.textPrimary else tokens.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = tab.domain,
                    style = MaterialTheme.typography.labelSmall,
                    color = tokens.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (isActive) {
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.testTag("browser_close_tab_${tab.id}"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = stringResource(R.string.browser_cd_close_tab, chipLabel),
                        tint = tokens.textMuted,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyIslandBrowserPlaceholder(
    islandName: String,
    accentColor: Color,
    onAddFirstTab: () -> Unit,
) {
    val tokens = LocalAtollTokens.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 400.dp),
            shape = tokens.cardShape,
            color = tokens.surface,
            border = BorderStroke(tokens.borderWidth, tokens.border),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Public,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(36.dp),
                )
                Text(
                    text = tokens.formatLabel(
                        islandName.ifBlank { stringResource(R.string.browser_empty_title) },
                    ),
                    style = MaterialTheme.typography.titleMedium,
                    color = tokens.textPrimary,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = stringResource(R.string.browser_empty_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = tokens.textMuted,
                    textAlign = TextAlign.Center,
                )
                Button(
                    onClick = onAddFirstTab,
                    shape = tokens.buttonShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = tokens.primary,
                        contentColor = tokens.onPrimary,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("browser_empty_add_tab_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(tokens.formatLabel(stringResource(R.string.browser_new_tab_open_button)))
                }
            }
        }
    }
}

@Composable
private fun NewBrowserTabDialog(
    islandName: String,
    onDismiss: () -> Unit,
    onSubmit: (String) -> Unit,
) {
    val tokens = LocalAtollTokens.current
    var input by remember { mutableStateOf("") }
    val isValid = input.trim().isNotEmpty()

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("browser_new_tab_dialog"),
            shape = tokens.cardShape,
            color = tokens.surface,
            border = BorderStroke(tokens.borderWidth, tokens.border),
            shadowElevation = if (tokens.surfaceStyle == "elevated") tokens.elevation else 0.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = tokens.formatLabel(stringResource(R.string.browser_new_tab_dialog_title)),
                    style = MaterialTheme.typography.titleMedium,
                    color = tokens.textPrimary,
                )
                if (islandName.isNotBlank()) {
                    Text(
                        text = islandName,
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.textMuted,
                    )
                }

                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("browser_new_tab_input"),
                    label = { Text(stringResource(R.string.browser_new_tab_input_label)) },
                    placeholder = { Text(stringResource(R.string.browser_new_tab_input_placeholder)) },
                    singleLine = true,
                    shape = tokens.inputShape,
                    colors = atollTextFieldColors(),
                    keyboardOptions = KeyboardOptions(
                        imeAction = ImeAction.Go,
                        keyboardType = KeyboardType.Uri,
                    ),
                    keyboardActions = KeyboardActions(
                        onGo = { if (isValid) onSubmit(input) },
                    ),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        shape = tokens.buttonShape,
                        border = BorderStroke(tokens.borderWidth, tokens.border),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = tokens.textMuted),
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(tokens.formatLabel("Cancelar"))
                    }
                    Button(
                        onClick = { if (isValid) onSubmit(input) },
                        enabled = isValid,
                        shape = tokens.buttonShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = tokens.primary,
                            contentColor = tokens.onPrimary,
                        ),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("browser_new_tab_confirm"),
                    ) {
                        Text(tokens.formatLabel(stringResource(R.string.browser_new_tab_open_button)))
                    }
                }
            }
        }
    }
}
