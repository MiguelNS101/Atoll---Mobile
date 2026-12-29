package com.example.ui.browser

import android.annotation.SuppressLint
import android.content.Context
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebView

/**
 * Memory-bounded LRU pool of Android [WebView] instances keyed by `IslandTab.id`.
 *
 * - **Lazy loading:** a [WebView] is instantiated only when its tab is selected.
 * - **Bounded RAM:** when alive instances exceed [maxAlive], the least-recently-used
 *   [WebView] is stopped, cleared (`about:blank`), detached, and destroyed while its
 *   tab record stays persisted in Room for on-demand reload later.
 */
class IslandWebViewPool(
    private val maxAlive: Int = 5,
) {
    init {
        require(maxAlive >= 1) { "maxAlive must be at least 1" }
    }

    // accessOrder = true keeps the least-recently-used entry at the head of iteration order
    private val pool = LinkedHashMap<String, WebView>(maxAlive + 1, 0.75f, true)

    val aliveCount: Int
        get() = pool.size

    fun contains(tabId: String): Boolean = pool.containsKey(tabId)

    /**
     * Checks whether [webView] is currently tracked by this pool without altering LRU order.
     */
    fun containsWebView(webView: WebView): Boolean = pool.values.any { it === webView }

    /**
     * Returns an existing [WebView] for [tabId] (marking it most-recently-used), or `null`.
     */
    fun getExisting(tabId: String): WebView? = pool[tabId]

    /**
     * Returns the pooled [WebView] for [tabId], lazily creating and configuring a new
     * instance if needed. Returns `(webView, wasCreated)`.
     */
    fun getOrCreate(
        tabId: String,
        context: Context,
        onConfigure: (WebView) -> Unit = {},
    ): Pair<WebView, Boolean> {
        val existing = pool[tabId]
        if (existing != null) {
            return existing to false
        }

        val webView = createConfiguredWebView(context).also(onConfigure)
        pool[tabId] = webView
        evictIfNeeded(protectedTabId = tabId)
        return webView to true
    }

    /**
     * Removes and destroys the [WebView] associated with [tabId], if alive.
     */
    fun destroyTab(tabId: String) {
        val removed = pool.remove(tabId) ?: return
        teardownWebView(removed)
    }

    /**
     * Destroys all pooled [WebView] instances belonging to [tabIds].
     */
    fun destroyTabs(tabIds: Collection<String>) {
        for (id in tabIds) {
            destroyTab(id)
        }
    }

    /**
     * Stops, clears, detaches, and destroys every alive [WebView] in the pool.
     */
    fun destroyAll() {
        val all = pool.values.toList()
        pool.clear()
        for (webView in all) {
            teardownWebView(webView)
        }
    }

    private fun evictIfNeeded(protectedTabId: String) {
        while (pool.size > maxAlive) {
            val eldestKey = pool.keys.firstOrNull { it != protectedTabId } ?: break
            val evicted = pool.remove(eldestKey) ?: continue
            teardownWebView(evicted)
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    @Suppress("DEPRECATION")
    private fun createConfiguredWebView(context: Context): WebView {
        val webView = WebView(context)
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            setSupportMultipleWindows(false)
            useWideViewPort = true
            loadWithOverviewMode = true
            builtInZoomControls = true
            displayZoomControls = false
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        }
        runCatching {
            val cookieManager = CookieManager.getInstance()
            cookieManager.setAcceptCookie(true)
            cookieManager.setAcceptThirdPartyCookies(webView, true)
        }
        return webView
    }

    private fun teardownWebView(webView: WebView) {
        runCatching {
            (webView.parent as? ViewGroup)?.removeView(webView)
        }
        runCatching { webView.stopLoading() }
        runCatching { webView.loadUrl("about:blank") }
        runCatching { webView.removeAllViews() }
        runCatching { webView.destroy() }
    }
}
