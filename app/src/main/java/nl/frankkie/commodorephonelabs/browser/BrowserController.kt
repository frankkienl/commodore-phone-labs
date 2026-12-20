package nl.frankkie.commodorephonelabs.browser

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

class BrowserController(
    private val context: Context
) {
    private val favoritesStorage = FavoritesStorage(context)
    private val webViews = mutableMapOf<String, WebView>()
    val downloadManager = BrowserDownloadManager(context)

    val tabs = mutableStateListOf(BrowserTabState())
    var activeTabIndex by mutableIntStateOf(0)
        private set

    val activeTab: BrowserTabState
        get() = tabs[activeTabIndex.coerceIn(tabs.indices)]

    val favorites = mutableStateListOf<Favorite>().apply {
        addAll(favoritesStorage.loadFavorites())
    }

    var isBarVisible by mutableStateOf(true)
    var isImmersive by mutableStateOf(false)
    var pendingImageDownloadUrl by mutableStateOf<String?>(null)

    fun getOrCreateWebView(tabId: String): WebView {
        return webViews.getOrPut(tabId) { createWebView(tabId) }
    }

    fun getExistingWebView(tabId: String): WebView? = webViews[tabId]

    @SuppressLint("SetJavaScriptEnabled")
    private fun createWebView(tabId: String): WebView {
        return WebView(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                useWideViewPort = true
                loadWithOverviewMode = true
                setSupportZoom(true)
                builtInZoomControls = true
                displayZoomControls = false
                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                mediaPlaybackRequiresUserGesture = true
            }

            val createdWebView = this
            CookieManager.getInstance().apply {
                setAcceptCookie(true)
                setAcceptThirdPartyCookies(createdWebView, true)
            }

            downloadManager.attachToWebView(createdWebView)
            setDownloadListener { url, userAgent, contentDisposition, mimetype, contentLength ->
                updateTab(tabId) { current ->
                    current.copy(isLoading = false, progress = 100)
                }
                downloadManager.startDownload(
                    webView = createdWebView,
                    url = url,
                    userAgent = userAgent,
                    contentDisposition = contentDisposition,
                    mimeType = mimetype,
                    contentLength = contentLength,
                    referer = createdWebView.url
                )
            }

            setOnLongClickListener {
                val hitResult = createdWebView.hitTestResult
                val extra = hitResult.extra?.trim()
                val isImage = hitResult.type == WebView.HitTestResult.IMAGE_TYPE ||
                        hitResult.type == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE
                if (isImage && !extra.isNullOrBlank() && (
                            extra.startsWith("http://", ignoreCase = true) ||
                                    extra.startsWith("https://", ignoreCase = true) ||
                                    extra.startsWith("data:", ignoreCase = true)
                            )
                ) {
                    pendingImageDownloadUrl = extra
                    true
                } else {
                    false
                }
            }

            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?
                ): Boolean {
                    val uri = request?.url ?: return false
                    val scheme = uri.scheme?.lowercase().orEmpty()
                    if (scheme == "http" || scheme == "https" || scheme == "about" || scheme == "data" || scheme == "blob") {
                        return false
                    }
                    return try {
                        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        context.startActivity(intent)
                        true
                    } catch (_: Exception) {
                        true
                    }
                }

                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                    updateTab(tabId) { current ->
                        current.copy(
                            url = url ?: current.url,
                            isHome = false,
                            isLoading = true,
                            progress = 10,
                            canGoBack = view?.canGoBack() ?: current.canGoBack,
                            canGoForward = view?.canGoForward() ?: current.canGoForward
                        )
                    }
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    updateTab(tabId) { current ->
                        val resolvedUrl = url ?: current.url
                        val pageTitle = view?.title?.takeIf { it.isNotBlank() && it != "about:blank" }
                            ?: UrlUtils.shortLabelFromUrl(resolvedUrl)
                        current.copy(
                            url = resolvedUrl,
                            title = pageTitle,
                            isLoading = false,
                            progress = 100,
                            canGoBack = view?.canGoBack() ?: false,
                            canGoForward = view?.canGoForward() ?: false
                        )
                    }
                }

                override fun doUpdateVisitedHistory(
                    view: WebView?,
                    url: String?,
                    isReload: Boolean
                ) {
                    updateTab(tabId) { current ->
                        if (current.isHome) current
                        else current.copy(
                            url = url ?: current.url,
                            canGoBack = view?.canGoBack() ?: current.canGoBack,
                            canGoForward = view?.canGoForward() ?: current.canGoForward
                        )
                    }
                }
            }

            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    updateTab(tabId) { current ->
                        current.copy(
                            progress = newProgress,
                            isLoading = newProgress < 100
                        )
                    }
                }

                override fun onReceivedTitle(view: WebView?, title: String?) {
                    if (!title.isNullOrBlank() && title != "about:blank") {
                        updateTab(tabId) { current ->
                            if (current.isHome) current else current.copy(title = title)
                        }
                    }
                }
            }

            var accumulatedDelta = 0
            setOnScrollChangeListener { _, _, scrollY, _, oldScrollY ->
                if (activeTab.id != tabId || activeTab.isHome) return@setOnScrollChangeListener
                val dy = scrollY - oldScrollY
                if (scrollY <= 12) {
                    accumulatedDelta = 0
                    if (!isBarVisible) isBarVisible = true
                    return@setOnScrollChangeListener
                }
                if ((dy > 0 && accumulatedDelta < 0) || (dy < 0 && accumulatedDelta > 0)) {
                    accumulatedDelta = 0
                }
                accumulatedDelta += dy
                if (accumulatedDelta > 36 && scrollY > 48) {
                    if (isBarVisible) isBarVisible = false
                    accumulatedDelta = 0
                } else if (accumulatedDelta < -28) {
                    if (!isBarVisible) isBarVisible = true
                    accumulatedDelta = 0
                }
            }
        }
    }

    private fun updateTab(tabId: String, transform: (BrowserTabState) -> BrowserTabState) {
        val index = tabs.indexOfFirst { it.id == tabId }
        if (index >= 0) {
            tabs[index] = transform(tabs[index])
        }
    }

    fun openUrl(rawInput: String) {
        val url = UrlUtils.normalizeUrlOrSearch(rawInput) ?: return
        val tab = activeTab
        val webView = getOrCreateWebView(tab.id)
        updateTab(tab.id) { current ->
            current.copy(
                url = url,
                title = UrlUtils.shortLabelFromUrl(url),
                isHome = false,
                isLoading = true,
                progress = 5
            )
        }
        isBarVisible = true
        webView.loadUrl(url)
    }

    fun goHome() {
        val tab = activeTab
        updateTab(tab.id) { current ->
            current.copy(
                isHome = true,
                title = "Start"
            )
        }
        isBarVisible = true
    }

    fun goBack(): Boolean {
        val tab = activeTab
        if (tab.isHome) return false
        val webView = webViews[tab.id]
        if (webView != null && webView.canGoBack()) {
            webView.goBack()
            isBarVisible = true
            return true
        }
        goHome()
        return true
    }

    fun goForward() {
        val tab = activeTab
        val webView = webViews[tab.id] ?: return
        if (tab.isHome && tab.url.isNotBlank()) {
            updateTab(tab.id) { it.copy(isHome = false) }
            return
        }
        if (webView.canGoForward()) {
            webView.goForward()
        }
    }

    fun reloadOrStop() {
        val tab = activeTab
        if (tab.isHome) return
        val webView = webViews[tab.id] ?: return
        if (tab.isLoading) {
            webView.stopLoading()
            updateTab(tab.id) { it.copy(isLoading = false) }
        } else {
            webView.reload()
        }
    }

    fun newTab() {
        webViews[activeTab.id]?.onPause()
        tabs.add(BrowserTabState())
        activeTabIndex = tabs.lastIndex
        isBarVisible = true
    }

    fun selectTab(index: Int) {
        if (index !in tabs.indices) return
        if (index != activeTabIndex) {
            webViews[activeTab.id]?.onPause()
            activeTabIndex = index
            webViews[activeTab.id]?.onResume()
        }
        if (activeTab.isHome) {
            isBarVisible = true
        }
    }

    fun closeTab(index: Int) {
        if (index !in tabs.indices) return
        val removed = tabs.removeAt(index)
        destroyWebView(removed.id)

        if (tabs.isEmpty()) {
            tabs.add(BrowserTabState())
            activeTabIndex = 0
            isBarVisible = true
        } else {
            activeTabIndex = when {
                index < activeTabIndex -> activeTabIndex - 1
                activeTabIndex >= tabs.size -> tabs.lastIndex
                else -> activeTabIndex
            }
            webViews[activeTab.id]?.onResume()
            if (activeTab.isHome) {
                isBarVisible = true
            }
        }
    }

    fun isCurrentPageFavorite(): Boolean {
        val currentUrl = activeTab.url
        if (activeTab.isHome || currentUrl.isBlank()) return false
        return favorites.any { urlsMatch(it.url, currentUrl) }
    }

    fun toggleCurrentPageFavorite() {
        val tab = activeTab
        if (tab.isHome || tab.url.isBlank()) return
        val existingIndex = favorites.indexOfFirst { urlsMatch(it.url, tab.url) }
        if (existingIndex >= 0) {
            favorites.removeAt(existingIndex)
        } else {
            val title = tab.title.takeIf { it.isNotBlank() && it != "Start" }
                ?: UrlUtils.shortLabelFromUrl(tab.url)
            favorites.add(Favorite(title = title, url = tab.url))
        }
        favoritesStorage.saveFavorites(favorites)
    }

    fun addFavorite(title: String, rawUrl: String): Boolean {
        val normalized = UrlUtils.normalizeUrlOrSearch(rawUrl) ?: return false
        val cleanTitle = title.trim().ifBlank { UrlUtils.shortLabelFromUrl(normalized) }
        favorites.add(Favorite(title = cleanTitle, url = normalized))
        favoritesStorage.saveFavorites(favorites)
        return true
    }

    fun updateFavorite(id: String, title: String, rawUrl: String): Boolean {
        val normalized = UrlUtils.normalizeUrlOrSearch(rawUrl) ?: return false
        val index = favorites.indexOfFirst { it.id == id }
        if (index < 0) return false
        val cleanTitle = title.trim().ifBlank { UrlUtils.shortLabelFromUrl(normalized) }
        favorites[index] = favorites[index].copy(title = cleanTitle, url = normalized)
        favoritesStorage.saveFavorites(favorites)
        return true
    }

    fun removeFavorite(id: String) {
        val removed = favorites.removeAll { it.id == id }
        if (removed) {
            favoritesStorage.saveFavorites(favorites)
        }
    }

    private fun urlsMatch(a: String, b: String): Boolean {
        return a.trimEnd('/').equals(b.trimEnd('/'), ignoreCase = true)
    }

    fun downloadImage(imageUrl: String) {
        pendingImageDownloadUrl = null
        val activeWebView = webViews[activeTab.id]
        downloadManager.startDownload(
            webView = activeWebView,
            url = imageUrl,
            userAgent = activeWebView?.settings?.userAgentString,
            contentDisposition = null,
            mimeType = null,
            contentLength = -1L,
            referer = activeWebView?.url
        )
    }

    fun dismissImageDownloadPrompt() {
        pendingImageDownloadUrl = null
    }

    fun onPause() {
        webViews[activeTab.id]?.onPause()
    }

    fun onResume() {
        webViews[activeTab.id]?.onResume()
    }

    fun destroy() {
        webViews.keys.toList().forEach { destroyWebView(it) }
        downloadManager.destroy()
    }

    private fun destroyWebView(tabId: String) {
        val webView = webViews.remove(tabId) ?: return
        (webView.parent as? ViewGroup)?.removeView(webView)
        webView.stopLoading()
        downloadManager.detachFromWebView(webView)
        webView.webChromeClient = null
        webView.destroy()
    }
}
