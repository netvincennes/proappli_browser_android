package com.proappli.browser.browser

import android.annotation.SuppressLint
import android.app.Activity
import android.app.DownloadManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.provider.Settings as AndroidSettings
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.DownloadListener
import android.webkit.GeolocationPermissions
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.URLUtil
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebViewDatabase
import android.widget.FrameLayout
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.proappli.browser.AppPaths
import com.proappli.browser.data.Blocker
import com.proappli.browser.data.BlockDecision
import com.proappli.browser.data.Bookmark
import com.proappli.browser.data.BookmarksStore
import com.proappli.browser.data.BrowserSettings
import com.proappli.browser.data.HistoryEntry
import com.proappli.browser.data.HistoryStore
import com.proappli.browser.data.Privacy
import com.proappli.browser.data.SettingsStore
import com.proappli.browser.nostr.Bech32
import com.proappli.browser.nostr.IdentityStore
import com.proappli.browser.nostr.Nip07Perms
import com.proappli.browser.nostr.Nip07Script
import com.proappli.browser.nostr.NostrCrypto
import com.proappli.browser.nostr.NostrIdentity
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.net.URLEncoder
import java.util.Collections
import java.util.concurrent.Executors

enum class InternalPage { HOME, PLAY, ABOUT, BOOKMARKS, HISTORY, SETTINGS, NOSTR, UNAVAILABLE }

data class TabState(
    val id: Long,
    val isPrivate: Boolean = false,
    val title: String = "Nouvel onglet",
    val url: String = "pb://home",
    val isLoading: Boolean = false,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val blockedOnPage: Int = 0,
    val internal: InternalPage? = InternalPage.HOME,
    val unavailableUri: String = "",
)

data class Nip07Prompt(
    val site: String,
    val what: String,
    val detail: String,
    val allowAlways: Boolean,
    val onAnswer: (allow: Boolean, always: Boolean) -> Unit,
)

data class SiteDialogState(
    val host: String,
    val url: String,
    val whitelisted: Boolean,
    val blacklisted: Boolean,
    val blockedOnPage: Int,
    val protectionLevel: String,
)

/**
 * Contrôleur unique de la V1 : onglets/WebView, réglages et formats du bureau,
 * blocage, favoris, historique, identité Nostr et pont NIP-07.
 */
@SuppressLint("SetJavaScriptEnabled")
class BrowserController(val activity: Activity) {
    private val appContext: Context = activity.applicationContext
    private val paths = AppPaths(appContext)
    private val settingsStore = SettingsStore(paths.settingsFile)
    private val bookmarksStore = BookmarksStore(paths.bookmarksFile)
    private val historyStore = HistoryStore(appContext, paths.dbFile)
    private val identityStore = IdentityStore(paths.identitiesFile)
    private val nip07Perms = Nip07Perms(paths.nip07SitesFile)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val ioExecutor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val recordedHosts: MutableSet<String> = Collections.synchronizedSet(HashSet())

    private val webViews = HashMap<Long, WebView>()
    private var container: FrameLayout? = null
    private var nextTabId = 1L
    private var documentStartSupported = false

    private val builtinAds: List<String> = loadAssetList("lists/ads-trackers.txt")

    @Volatile
    private var blocker: Blocker = Blocker()

    // ---- état Compose ----
    val tabs = mutableStateListOf<TabState>()
    var activeTabId by mutableStateOf(-1L)
        private set
    var settings by mutableStateOf(BrowserSettings())
        private set
    val bookmarks = mutableStateListOf<Bookmark>()
    var historyItems by mutableStateOf<List<HistoryEntry>>(emptyList())
        private set
    var historyLoading by mutableStateOf(false)
        private set
    val identities = mutableStateListOf<NostrIdentity>()
    var activeIdentityId by mutableStateOf("")
        private set
    var nip07Prompt by mutableStateOf<Nip07Prompt?>(null)
        private set
    var siteDialog by mutableStateOf<SiteDialogState?>(null)
        private set
    var sessionBlocked by mutableStateOf(0)
        private set
    /** Premier lancement : créer ou importer un compte Nostr avant d'utiliser le navigateur. */
    var onboardingVisible by mutableStateOf(false)
        private set

    init {
        documentStartSupported = WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)
        CookieManager.getInstance().setAcceptCookie(true)
        settings = settingsStore.load()
        bookmarks.addAll(bookmarksStore.load())
        refreshBlocker()
        refreshIdentities()
        onboardingVisible = !settings.onboarding_done && identities.isEmpty()
        newTab(select = true)
    }

    private fun loadAssetList(name: String): List<String> = try {
        appContext.assets.open(name).bufferedReader(Charsets.UTF_8).use { Blocker.parseListText(it.readText()) }
    } catch (_: Exception) {
        emptyList()
    }

    private fun refreshBlocker() {
        val lists = ArrayList<String>()
        if (settings.enabled_blocklists.contains("ads-trackers")) lists.addAll(builtinAds)
        lists.addAll(settings.blacklist)
        blocker = if (settings.blockingActive) Blocker(lists, settings.whitelist) else Blocker()
    }

    private fun updateTab(tabId: Long, transform: (TabState) -> TabState) {
        val idx = tabs.indexOfFirst { it.id == tabId }
        if (idx >= 0) tabs[idx] = transform(tabs[idx])
    }

    fun activeTab(): TabState? = tabs.firstOrNull { it.id == activeTabId }

    private fun titleFor(page: InternalPage): String = when (page) {
        InternalPage.HOME -> "Accueil"
        InternalPage.PLAY -> "Jeux"
        InternalPage.ABOUT -> "À propos"
        InternalPage.BOOKMARKS -> "Favoris"
        InternalPage.HISTORY -> "Historique"
        InternalPage.SETTINGS -> "Paramètres"
        InternalPage.NOSTR -> "Identité Nostr"
        InternalPage.UNAVAILABLE -> "Page indisponible"
    }

    // ------------------------------------------------------------------ onglets

    fun newTab(isPrivate: Boolean = false, url: String? = null, loadHome: Boolean = true, select: Boolean = true): Long {
        val id = nextTabId++
        val initial = TabState(
            id = id,
            isPrivate = isPrivate,
            title = if (isPrivate) "Onglet privé" else "Nouvel onglet",
            url = url ?: if (loadHome) "pb://home" else "",
            internal = if (url == null && loadHome) InternalPage.HOME else null,
        )
        tabs.add(initial)
        webViews[id] = createWebView(id)
        if (select) selectTab(id)
        if (url != null) loadUrl(id, url)
        return id
    }

    fun selectTab(id: Long) {
        if (tabs.none { it.id == id }) return
        activeTabId = id
        showActiveWebView()
    }

    private fun cycleTab(delta: Int) {
        if (tabs.isEmpty()) return
        val idx = tabs.indexOfFirst { it.id == activeTabId }
        if (idx < 0) return
        val n = (idx + delta + tabs.size) % tabs.size
        selectTab(tabs[n].id)
    }

    fun closeTab(id: Long) {
        val idx = tabs.indexOfFirst { it.id == id }
        if (idx < 0) return
        val tab = tabs[idx]
        val wv = webViews.remove(id)
        (wv?.parent as? ViewGroup)?.removeView(wv)
        if (wv != null) {
            try {
                wv.stopLoading()
                wv.loadUrl("about:blank")
                wv.destroy()
            } catch (_: Exception) {
            }
        }
        tabs.removeAt(idx)
        val hadOtherPrivate = tabs.any { it.isPrivate }
        if (tab.isPrivate && !hadOtherPrivate) clearPrivateData()
        if (tabs.isEmpty()) {
            newTab(select = true)
            return
        }
        if (activeTabId == id) {
            val newIdx = idx.coerceAtMost(tabs.size - 1)
            activeTabId = tabs[newIdx].id
        }
        showActiveWebView()
    }

    fun closeActiveTab() = closeTab(activeTabId)

    fun nextTab() = cycleTab(+1)
    fun previousTab() = cycleTab(-1)

    // ------------------------------------------------------------- WebView hôte

    fun showTabIn(frame: FrameLayout, tabId: Long) {
        container = frame
        renderActiveWebView(frame, tabId)
    }

    fun detachContainer(frame: FrameLayout) {
        if (container === frame) {
            frame.removeAllViews()
            container = null
        }
    }

    private fun showActiveWebView() {
        val frame = container ?: return
        renderActiveWebView(frame, activeTabId)
    }

    private fun renderActiveWebView(frame: FrameLayout, tabId: Long) {
        val tab = tabs.firstOrNull { it.id == tabId }
        if (tab == null || tab.internal != null) {
            frame.removeAllViews()
            return
        }
        val wv = webViews[tab.id] ?: run {
            frame.removeAllViews()
            return
        }
        if (frame.childCount == 1 && frame.getChildAt(0) === wv) return
        frame.removeAllViews()
        (wv.parent as? ViewGroup)?.removeView(wv)
        frame.addView(wv, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        wv.requestFocus()
    }

    // ---------------------------------------------------------------- navigation

    fun navigate(tabId: Long, rawInput: String) {
        val input = rawInput.trim()
        if (input.isEmpty()) return
        val m = Regex("^([a-zA-Z][a-zA-Z0-9+.-]*):").find(input)
        val scheme = m?.groupValues?.get(1)?.lowercase()
        if (input.startsWith("pb://", ignoreCase = true)) {
            openInternal(tabId, input)
            return
        }
        if (scheme != null && scheme in KNOWN_SCHEMES) {
            when (scheme) {
                "http", "https" -> loadUrl(tabId, input)
                "pb" -> openInternal(tabId, input)
                in EXTERNAL_SCHEMES -> openExternal(input)
                else -> toast("Adresse non prise en charge")
            }
            return
        }
        val looksLikeHost = !input.contains(' ') &&
            (input.contains('.') || input.equals("localhost", true) || input.startsWith("["))
        if (looksLikeHost) {
            loadUrl(tabId, "https://$input")
            return
        }
        val query = URLEncoder.encode(input, "UTF-8").replace("+", "%20")
        loadUrl(tabId, settings.search_url.replace("{query}", query))
    }

    private fun applyPolicies(rawUrl: String): String {
        var u = rawUrl
        if (settings.protection_level != "off") u = Privacy.cleanUrl(u)
        if (settings.strict && settings.https_only) u = Privacy.upgradeToHttps(u)
        return u
    }

    fun loadUrl(tabId: Long, rawUrl: String) {
        val tab = tabs.firstOrNull { it.id == tabId } ?: return
        var url = applyPolicies(rawUrl)
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            if (url.startsWith("pb://")) openInternal(tabId, url)
            return
        }
        val wv = webViews[tabId] ?: return
        updateTab(tabId) {
            it.copy(
                url = url,
                internal = null,
                isLoading = true,
                blockedOnPage = 0,
                unavailableUri = "",
                title = it.title.takeUnless { t -> t == "Nouvel onglet" || t == "Accueil" || t == "Onglet privé" }
                    ?: Blocker.hostOf(url).ifEmpty { url },
            )
        }
        showActiveWebView()
        wv.loadUrl(url)
    }

    fun openInternal(tabId: Long, pbUrl: String) {
        val clean = pbUrl.trim().lowercase()
        val page: InternalPage
        var unavailable = ""
        if (clean.startsWith("pb://play/")) {
            val game = clean.removePrefix("pb://play/").trim('/')
            if (game == "chess" || game == "echecs") {
                // Même raccourci que le bureau : pb://play/chess ouvre les échecs en ligne.
                loadUrl(tabId, "https://proappli.com/_play/chess/")
                return
            }
        }
        when {
            clean == "pb://home" || clean.startsWith("pb://home?") -> page = InternalPage.HOME
            clean == "pb://play" || clean.startsWith("pb://play?") || clean.startsWith("pb://play/") -> page = InternalPage.PLAY
            clean == "pb://about" || clean.startsWith("pb://about?") -> page = InternalPage.ABOUT
            clean == "pb://bookmarks" -> page = InternalPage.BOOKMARKS
            clean == "pb://history" -> page = InternalPage.HISTORY
            clean == "pb://settings" -> page = InternalPage.SETTINGS
            clean == "pb://nostr" || clean == "pb://identity" || clean == "pb://identities" || clean == "pb://backup" -> page = InternalPage.NOSTR
            else -> {
                page = InternalPage.UNAVAILABLE
                unavailable = pbUrl
            }
        }
        updateTab(tabId) {
            it.copy(
                internal = page,
                url = pbUrl,
                title = titleFor(page),
                isLoading = false,
                canGoBack = false,
                canGoForward = false,
                blockedOnPage = 0,
                unavailableUri = unavailable,
            )
        }
        showActiveWebView()
        if (page == InternalPage.HISTORY) loadHistory()
    }

    fun goHome() = openInternal(activeTabId, "pb://home")

    fun goBack(): Boolean {
        val tab = activeTab() ?: return false
        if (tab.internal != null) {
            if (tab.internal != InternalPage.HOME) {
                openInternal(tab.id, "pb://home")
                return true
            }
            return false
        }
        val wv = webViews[tab.id] ?: return false
        if (wv.canGoBack()) {
            wv.goBack()
            return true
        }
        return false
    }

    fun canGoBackActive(): Boolean {
        val tab = activeTab() ?: return false
        if (tab.internal != null) return tab.internal != InternalPage.HOME
        return tab.canGoBack
    }

    fun uiBack(): Boolean {
        val tab = activeTab() ?: return false
        if (tab.internal != null && tab.internal != InternalPage.HOME) {
            openInternal(tab.id, "pb://home")
            return true
        }
        val wv = webViews[tab.id] ?: return false
        if (wv.canGoBack()) {
            wv.goBack()
            return true
        }
        return false
    }

    fun goForward() {
        val tab = activeTab() ?: return
        if (tab.internal != null) return
        webViews[tab.id]?.takeIf { it.canGoForward() }?.goForward()
    }

    fun reloadOrStop() {
        val tab = activeTab() ?: return
        if (tab.internal != null) return
        val wv = webViews[tab.id] ?: return
        if (tab.isLoading) {
            wv.stopLoading()
            updateTab(tab.id) { it.copy(isLoading = false) }
        } else {
            wv.reload()
        }
    }

    private fun openExternal(url: String) {
        try {
            activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Exception) {
            toast("Aucune application ne peut ouvrir ce lien")
        }
    }

    fun openFromIntent(intent: Intent?) {
        val data = intent?.data ?: return
        if (intent.action != Intent.ACTION_VIEW) return
        val scheme = data.scheme?.lowercase() ?: return
        if (scheme != "http" && scheme != "https") return
        val url = data.toString()
        val cur = activeTab()
        if (tabs.size == 1 && cur != null && cur.internal == InternalPage.HOME && cur.url == "pb://home") {
            loadUrl(cur.id, url)
        } else {
            newTab(url = url, select = true)
        }
        intent.data = null
    }

    // ------------------------------------------------------------- blocage/privé

    private fun blockedPageHtml(url: String, rule: String?): String {
        val host = escapeHtml(Blocker.hostOf(url))
        val suffix = if (rule != null) " (règle : ${escapeHtml(rule)})" else ""
        return "<!doctype html><html lang=\"fr\"><head><meta charset=\"utf-8\">" +
            "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"><title>Site bloqué</title>" +
            "<style>body{font-family:system-ui,sans-serif;background:#0f172a;color:#e2e8f0;padding:24px;line-height:1.5}" +
            "h2{margin-top:0}</style></head><body><h2>Site bloqué par Private Browser</h2>" +
            "<p><b>$host</b> figure dans la liste de blocage$suffix.</p>" +
            "<p>Utilisez le bouclier 🛡 dans la barre d'adresse pour autoriser ce site.</p></body></html>"
    }

    private fun escapeHtml(s: String): String =
        s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    private fun clearPrivateData() {
        try {
            CookieManager.getInstance().removeAllCookies(null)
            CookieManager.getInstance().flush()
            WebStorage.getInstance().deleteAllData()
            val db = WebViewDatabase.getInstance(appContext)
            db.clearFormData()
            db.clearHttpAuthUsernamePassword()
            webViews.values.forEach { it.clearCache(true) }
        } catch (_: Exception) {
        }
    }

    // --------------------------------------------------------------- WebView

    private fun createWebView(tabId: Long): WebView {
        val wv = WebView(activity)
        wv.layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        val ws = wv.settings
        ws.javaScriptEnabled = true
        ws.domStorageEnabled = true
        @Suppress("DEPRECATION")
        ws.databaseEnabled = true
        ws.allowFileAccess = false
        ws.allowContentAccess = false
        ws.javaScriptCanOpenWindowsAutomatically = true
        ws.setSupportMultipleWindows(true)
        ws.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        ws.safeBrowsingEnabled = true
        ws.mediaPlaybackRequiresUserGesture = true
        ws.setGeolocationEnabled(false)
        ws.builtInZoomControls = true
        ws.displayZoomControls = false
        ws.textZoom = (settings.default_zoom * 100).toInt().coerceIn(50, 300)

        wv.addJavascriptInterface(PbIdentityBridge(), "PBIdentity")
        wv.addJavascriptInterface(PbAndroidBridge(tabId), "PBAndroid")
        if (documentStartSupported) {
            try {
                WebViewCompat.addDocumentStartJavaScript(wv, Nip07Script.STUB_JS, setOf("*"))
            } catch (_: Exception) {
            }
        }

        wv.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val uri = request.url
                val scheme = uri.scheme?.lowercase() ?: return false
                if (scheme == "pb") {
                    // Un site web ne peut pas naviguer vers pb:// (même règle que le bureau).
                    return true
                }
                if (scheme == "http" || scheme == "https") {
                    val original = uri.toString()
                    val cleaned = applyPolicies(original)
                    if (cleaned != original) {
                        loadUrl(tabId, cleaned)
                        return true
                    }
                    return false
                }
                openExternal(uri.toString())
                return true
            }

            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                val url = request.url.toString()
                if (!url.startsWith("http://") && !url.startsWith("https://")) return null
                val decision: BlockDecision = blocker.checkUrl(url)
                if (!decision.blocked) return null
                val host = Blocker.hostOf(url)
                if (recordedHosts.add(host)) {
                    val reason = decision.reason
                    val rule = decision.matchedRule
                    ioExecutor.execute {
                        historyStore.addBlockedEvent(host, url, if (rule != null) "$reason:$rule" else reason)
                    }
                }
                mainHandler.post {
                    updateTab(tabId) { it.copy(blockedOnPage = it.blockedOnPage + 1) }
                    sessionBlocked += 1
                }
                return if (request.isForMainFrame) {
                    val html = blockedPageHtml(url, decision.matchedRule)
                    WebResourceResponse(
                        "text/html", "utf-8", 403, "Blocked",
                        mapOf("Cache-Control" to "no-store"),
                        ByteArrayInputStream(html.toByteArray(Charsets.UTF_8))
                    )
                } else {
                    WebResourceResponse(
                        "text/plain", "utf-8", 403, "Blocked", emptyMap(),
                        ByteArrayInputStream(ByteArray(0))
                    )
                }
            }

            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                val u = url ?: return
                recordedHosts.clear()
                if (u.startsWith("http://") || u.startsWith("https://")) {
                    updateTab(tabId) { tab ->
                        if (tab.internal != null) tab
                        else tab.copy(
                            url = u,
                            isLoading = true,
                            canGoBack = view.canGoBack(),
                            canGoForward = view.canGoForward(),
                        )
                    }
                }
                if (!documentStartSupported) {
                    view.evaluateJavascript(Nip07Script.STUB_JS, null)
                }
            }

            override fun onPageFinished(view: WebView, url: String?) {
                val finalUrl = view.url ?: url ?: return
                val title = view.title?.trim().orEmpty()
                updateTab(tabId) { tab ->
                    if (tab.internal != null) return@updateTab tab.copy(isLoading = false)
                    tab.copy(
                        url = finalUrl,
                        title = title.ifEmpty { Blocker.hostOf(finalUrl) }.ifEmpty { tab.title },
                        isLoading = false,
                        canGoBack = view.canGoBack(),
                        canGoForward = view.canGoForward(),
                    )
                }
                val tab = tabs.firstOrNull { it.id == tabId }
                if (tab != null && tab.internal == null && !tab.isPrivate &&
                    (finalUrl.startsWith("http://") || finalUrl.startsWith("https://"))
                ) {
                    val t = title.ifEmpty { Blocker.hostOf(finalUrl) }
                    ioExecutor.execute { historyStore.addHistory(finalUrl, t) }
                }
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame) {
                    updateTab(tabId) { it.copy(isLoading = false) }
                }
            }

            override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
                val u = url ?: view.url ?: return
                updateTab(tabId) { tab ->
                    if (tab.internal != null) tab
                    else tab.copy(
                        url = u,
                        canGoBack = view.canGoBack(),
                        canGoForward = view.canGoForward(),
                    )
                }
            }
        }

        wv.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, newProgress: Int) {
                if (newProgress >= 100) updateTab(tabId) { it.copy(isLoading = false) }
            }

            override fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message): Boolean {
                val opener = tabs.firstOrNull { it.id == tabId }
                val newId = newTab(isPrivate = opener?.isPrivate ?: false, url = null, loadHome = false, select = true)
                val newWv = webViews[newId] ?: return false
                val transport = resultMsg.obj as? WebView.WebViewTransport ?: return false
                transport.webView = newWv
                resultMsg.sendToTarget()
                return true
            }

            override fun onGeolocationPermissionsShowPrompt(origin: String?, callback: GeolocationPermissions.Callback?) {
                callback?.invoke(origin, false, false)
            }

            override fun onPermissionRequest(request: PermissionRequest?) {
                request?.deny()
            }
        }

        wv.setDownloadListener(DownloadListener { url, userAgent, contentDisposition, mimetype, _ ->
            enqueueDownload(url, userAgent, contentDisposition, mimetype)
        })
        return wv
    }

    private fun enqueueDownload(url: String, userAgent: String, contentDisposition: String?, mimetype: String?) {
        try {
            val request = DownloadManager.Request(Uri.parse(url))
            if (!mimetype.isNullOrEmpty()) request.setMimeType(mimetype)
            CookieManager.getInstance().getCookie(url)?.let { request.addRequestHeader("cookie", it) }
            request.addRequestHeader("User-Agent", userAgent)
            val filename = URLUtil.guessFileName(url, contentDisposition, mimetype)
            request.setTitle(filename)
            request.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, filename)
            } else {
                request.setDestinationInExternalFilesDir(activity, Environment.DIRECTORY_DOWNLOADS, filename)
            }
            val dm = activity.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            dm.enqueue(request)
            toast("Téléchargement : $filename")
        } catch (_: Exception) {
            toast("Téléchargement impossible")
        }
    }

    // ------------------------------------------------------- favoris/historique

    fun isCurrentBookmarked(): Boolean {
        val tab = activeTab() ?: return false
        if (tab.internal != null) return false
        return bookmarks.any { it.url == tab.url }
    }

    fun toggleBookmarkCurrent() {
        val tab = activeTab() ?: return
        if (tab.internal != null) return
        val url = tab.url
        if (bookmarks.any { it.url == url }) {
            val updated = bookmarksStore.remove(bookmarks, url)
            bookmarks.clear(); bookmarks.addAll(updated)
            toast("Favori retiré")
        } else {
            val title = tab.title.ifBlank { Blocker.hostOf(url) }.ifBlank { url }
            val updated = bookmarksStore.add(bookmarks, title, url)
            bookmarks.clear(); bookmarks.addAll(updated)
            toast("Favori ajouté")
        }
    }

    fun addBookmark(title: String, url: String) {
        val updated = bookmarksStore.add(bookmarks, title, url)
        bookmarks.clear(); bookmarks.addAll(updated)
    }

    fun removeBookmark(url: String) {
        val updated = bookmarksStore.remove(bookmarks, url)
        bookmarks.clear(); bookmarks.addAll(updated)
    }

    fun loadHistory() {
        historyLoading = true
        scope.launch {
            val list = withContext(Dispatchers.IO) { historyStore.listHistory(200) }
            historyItems = list
            historyLoading = false
        }
    }

    fun openHistoryEntry(entry: HistoryEntry) = navigate(activeTabId, entry.url)

    fun clearBrowsingData() {
        doClearBrowsingData()
        toast("Données de navigation effacées")
    }

    private fun doClearBrowsingData() {
        historyItems = emptyList()
        ioExecutor.execute {
            historyStore.clearHistory()
            historyStore.clearBlockedEvents()
        }
        try {
            CookieManager.getInstance().removeAllCookies(null)
            CookieManager.getInstance().flush()
            WebStorage.getInstance().deleteAllData()
            val db = WebViewDatabase.getInstance(appContext)
            db.clearFormData()
            db.clearHttpAuthUsernamePassword()
            webViews.values.forEach {
                it.clearCache(true)
                it.clearHistory()
            }
        } catch (_: Exception) {
        }
        sessionBlocked = 0
    }

    // ---------------------------------------------------------------- réglages

    fun updateSettings(newSettings: BrowserSettings) {
        settings = newSettings
        settingsStore.save(newSettings)
        refreshBlocker()
        applySettingsToWebViews()
    }

    private fun applySettingsToWebViews() {
        val zoom = (settings.default_zoom * 100).toInt().coerceIn(50, 300)
        webViews.values.forEach { it.settings.textZoom = zoom }
    }

    fun addListEntry(domain: String, toBlacklist: Boolean) {
        val d = Blocker.normalizeDomain(domain)
        if (d.isEmpty()) return
        if (toBlacklist) {
            val bl = (settings.blacklist + d).distinct()
            updateSettings(settings.copy(blacklist = bl, whitelist = settings.whitelist.filterNot { it == d }))
        } else {
            val wl = (settings.whitelist + d).distinct()
            updateSettings(settings.copy(whitelist = wl, blacklist = settings.blacklist.filterNot { it == d }))
        }
    }

    fun removeListEntry(domain: String, fromBlacklist: Boolean) {
        if (fromBlacklist) updateSettings(settings.copy(blacklist = settings.blacklist.filterNot { it == domain }))
        else updateSettings(settings.copy(whitelist = settings.whitelist.filterNot { it == domain }))
    }

    fun requestDefaultBrowser() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val rm = activity.getSystemService(Context.ROLE_SERVICE) as android.app.role.RoleManager
                if (rm.isRoleAvailable(android.app.role.RoleManager.ROLE_BROWSER)) {
                    if (rm.isRoleHeld(android.app.role.RoleManager.ROLE_BROWSER)) {
                        toast("Private Browser est déjà le navigateur par défaut")
                    } else {
                        activity.startActivity(rm.createRequestRoleIntent(android.app.role.RoleManager.ROLE_BROWSER))
                    }
                } else {
                    toast("Rôle de navigateur indisponible sur cet appareil")
                }
            } else {
                activity.startActivity(
                    Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + activity.packageName))
                )
            }
        } catch (e: Exception) {
            toast("Réglage indisponible : ${e.message}")
        }
    }

    // -------------------------------------------------------------- bouclier site

    fun openSiteDialog() {
        val tab = activeTab() ?: return
        if (tab.internal != null) return
        val host = Blocker.hostOf(tab.url).lowercase()
        if (host.isEmpty()) return
        siteDialog = SiteDialogState(
            host = host,
            url = tab.url,
            whitelisted = settings.whitelist.any { Blocker.normalizeDomain(it) == host },
            blacklisted = settings.blacklist.any { Blocker.normalizeDomain(it) == host },
            blockedOnPage = tab.blockedOnPage,
            protectionLevel = settings.protection_level,
        )
    }

    fun closeSiteDialog() {
        siteDialog = null
    }

    fun setSiteWhitelisted(allow: Boolean) {
        val d = siteDialog ?: return
        val host = d.host
        val wl = settings.whitelist.toMutableList()
        val bl = settings.blacklist.toMutableList()
        if (allow) {
            if (host !in wl) wl.add(host)
            bl.removeAll { Blocker.normalizeDomain(it) == host }
        } else {
            wl.removeAll { Blocker.normalizeDomain(it) == host }
        }
        updateSettings(settings.copy(whitelist = wl, blacklist = bl))
        closeSiteDialog()
        val tab = activeTab()
        if (tab != null && tab.internal == null) webViews[tab.id]?.reload()
    }

    fun setSiteBlacklisted(block: Boolean) {
        val d = siteDialog ?: return
        val host = d.host
        val wl = settings.whitelist.toMutableList()
        val bl = settings.blacklist.toMutableList()
        if (block) {
            if (bl.none { Blocker.normalizeDomain(it) == host }) bl.add(host)
            wl.removeAll { Blocker.normalizeDomain(it) == host }
        } else {
            bl.removeAll { Blocker.normalizeDomain(it) == host }
        }
        updateSettings(settings.copy(whitelist = wl, blacklist = bl))
        closeSiteDialog()
        val tab = activeTab()
        if (tab != null && tab.internal == null) webViews[tab.id]?.reload()
    }

    // ------------------------------------------------------------------ Nostr

    fun refreshIdentities() {
        val d = identityStore.load()
        identities.clear()
        identities.addAll(d.identities)
        activeIdentityId = d.activeId
        if (onboardingVisible && identities.isNotEmpty()) completeOnboarding()
    }

    /** Profil Nostr actif, ou null en mode anonyme (aucune clé exposée). */
    fun activeIdentityOrNull(): NostrIdentity? {
        if (activeIdentityId == IdentityStore.ANON_ID) return null
        return identities.firstOrNull { it.id == activeIdentityId } ?: identities.firstOrNull()
    }

    /**
     * Comme _nostr_profile_changed sur le bureau : les scripts des onglets sont dynamiques ici,
     * seules les pages de jeux ProAppli (qui reçoivent l'identité dans les variables globales
     * au démarrage du document) doivent être rechargées.
     */
    private fun onProfileChanged() {
        tabs.forEach { tab ->
            if (tab.internal != null) return@forEach
            val url = tab.url
            if (url.startsWith("https://proappli.com/_play/") || url.startsWith("https://www.proappli.com/_play/")) {
                webViews[tab.id]?.reload()
            }
        }
    }

    /** Clôture l'assistant de premier lancement (onboarding_done dans settings.json). */
    fun completeOnboarding() {
        onboardingVisible = false
        if (!settings.onboarding_done) {
            updateSettings(settings.copy(onboarding_done = true))
        }
    }

    fun createIdentity(name: String): Boolean {
        return try {
            val ident = identityStore.createIdentity(name)
            refreshIdentities()
            onProfileChanged()
            toast("Identité créée (${shortNpub(ident.npub)})")
            true
        } catch (e: Exception) {
            toast("Création impossible : ${e.message ?: "erreur"}")
            false
        }
    }

    fun importIdentity(value: String, name: String): Boolean {
        return try {
            val ident = identityStore.importIdentity(value, name)
            refreshIdentities()
            onProfileChanged()
            toast("Identité importée (${shortNpub(ident.npub)})")
            true
        } catch (e: Exception) {
            toast("Import impossible : ${e.message ?: "clé invalide"}")
            false
        }
    }

    fun setActiveIdentity(id: String) {
        identityStore.setActive(id)
        refreshIdentities()
        onProfileChanged()
        val label = activeIdentityOrNull()?.label ?: "Anonyme"
        toast("Profil Nostr : $label")
    }

    /** Mode anonyme : aucun profil utilisé, aucune clé exposée (active_id = "anon"). */
    fun setAnonymousProfile() {
        identityStore.setAnonymous()
        refreshIdentities()
        onProfileChanged()
        toast("Mode anonyme : aucune clé exposée")
    }

    fun removeIdentity(id: String) {
        identityStore.remove(id)
        refreshIdentities()
        onProfileChanged()
    }

    fun exportNsec(id: String): String? = identityStore.exportNsec(id)

    fun identityCanSign(ident: NostrIdentity): Boolean = identityStore.privateKeyHex(ident.id) != null

    fun nip07AllowedSites(): List<String> = nip07Perms.load().keys.sorted()

    fun revokeNip07Site(site: String) {
        nip07Perms.remove(site)
        toast("Autorisation retirée pour $site")
    }

    fun copyToClipboard(label: String, text: String) {
        try {
            val cm = activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText(label, text))
            toast("Copié")
        } catch (_: Exception) {
            toast("Copie impossible")
        }
    }

    private fun shortNpub(npub: String): String =
        if (npub.length > 18) npub.take(10) + "…" + npub.takeLast(4) else npub

    // ---- pont NIP-07 ----

    private inner class PbIdentityBridge {
        @JavascriptInterface
        fun pubkeyHex(): String = identityStore.activeIdentity()?.pubkeyHex ?: ""

        @JavascriptInterface
        fun canSign(): Boolean = identityStore.canSign()

        @JavascriptInterface
        fun identityName(): String = identityStore.activeIdentity()?.label ?: ""

        @JavascriptInterface
        fun profileJson(): String {
            val ident = identityStore.activeIdentity() ?: return "null"
            return JSONObject()
                .put("pubkey", ident.pubkeyHex)
                .put("npub", ident.npub)
                .put("name", ident.label)
                .put("picture", "")
                .put("avatar", "")
                .put("seal", "")
                .toString()
        }
    }

    private inner class PbAndroidBridge(private val tabId: Long) {
        @JavascriptInterface
        fun postMessage(msg: String) {
            scope.launch { handleNostrBridge(tabId, msg) }
        }
    }

    private fun siteForTab(tabId: Long): String {
        val tab = tabs.firstOrNull { it.id == tabId } ?: return ""
        if (tab.internal != null) return "pb"
        return Blocker.hostOf(tab.url).lowercase()
    }

    private suspend fun askNip07(site: String, what: String, detail: String, allowAlways: Boolean): Boolean {
        if (allowAlways && site.isNotEmpty() && nip07Perms.isAlways(site)) return true
        val deferred = CompletableDeferred<Boolean>()
        val prompt = Nip07Prompt(site, what, detail, allowAlways) { allow, always ->
            if (always && allow && site.isNotEmpty()) nip07Perms.setAlways(site)
            if (!deferred.isCompleted) deferred.complete(allow)
        }
        nip07Prompt = prompt
        return try {
            deferred.await()
        } finally {
            if (nip07Prompt === prompt) nip07Prompt = null
        }
    }

    fun answerNip07(allow: Boolean, always: Boolean = false) {
        nip07Prompt?.onAnswer?.invoke(allow, always)
    }

    private suspend fun handleNostrBridge(tabId: Long, msg: String) {
        var id = ""
        try {
            val req = JSONObject(msg)
            id = req.optString("id", "")
            val method = req.optString("method", "").trim()
            val params = req.optJSONObject("params") ?: JSONObject()
            val site = siteForTab(tabId)
            // Mode anonyme : refus immédiat, sans même demander (comme sur Linux / Windows).
            if (identityStore.activeIdentity() == null &&
                method in setOf("getPublicKey", "signEvent", "nip04.encrypt", "nip04.decrypt")
            ) {
                throw IllegalStateException("Mode anonyme : aucun profil Nostr partagé")
            }
            val payload: String = when (method) {
                "getPublicKey" -> {
                    val ident = identityStore.activeIdentity()
                    if (ident == null || ident.pubkeyHex.isEmpty()) {
                        throw IllegalStateException("Aucune identité Nostr configurée")
                    }
                    val canRemember = Nip07Script.canRemember(site, null, "", emptyList())
                    val ok = site == "pb" || askNip07(
                        site,
                        "connaître votre identité Nostr (clé publique)",
                        "Le site pourra reconnaître votre profil Nostr d'une visite à l'autre.",
                        allowAlways = canRemember,
                    )
                    if (!ok) throw IllegalStateException("Refusé par l’utilisateur")
                    JSONObject.quote(ident.pubkeyHex)
                }

                "signEvent" -> {
                    val evJson = params.optJSONObject("event")
                        ?: throw IllegalArgumentException("Événement Nostr invalide")
                    val kind = if (evJson.has("kind")) evJson.optInt("kind", -1) else -1
                    if (kind < 0) throw IllegalArgumentException("Événement Nostr invalide (kind)")
                    val content = evJson.optString("content", "")
                    val tags = parseTags(evJson.optJSONArray("tags"))
                    val sensitive = kind in Nip07Script.ALWAYS_CONFIRM_KINDS
                    val canRemember = Nip07Script.canRemember(site, kind, content, tags)
                    val excerpt = if (content.length > 400) content.take(400) + "…" else content
                    val what = "signer en votre nom : " +
                        (Nip07Script.KIND_LABELS[kind] ?: "un événement de type $kind")
                    val detail = if (excerpt.isNotEmpty()) "Contenu : $excerpt" else ""
                    val ok = if (site == "pb" && !sensitive) true
                    else askNip07(site, what, detail, allowAlways = !sensitive && canRemember)
                    if (!ok) throw IllegalStateException("Refusé par l’utilisateur")
                    val ident = identityStore.activeIdentity()
                        ?: throw IllegalStateException("Aucune identité Nostr configurée")
                    val privHex = identityStore.privateKeyHex(ident.id)
                        ?: throw IllegalStateException("Clé privée indisponible (identité en lecture seule)")
                    val evMap = LinkedHashMap<String, Any?>()
                    evMap["content"] = content
                    evMap["created_at"] = if (evJson.has("created_at")) evJson.optLong("created_at")
                    else (System.currentTimeMillis() / 1000)
                    evMap["kind"] = kind
                    evMap["tags"] = tags
                    val signed = NostrCrypto.signEvent(evMap, privHex, ident.pubkeyHex)
                    val out = JSONObject()
                    out.put("pubkey", signed["pubkey"])
                    out.put("created_at", signed["created_at"])
                    out.put("kind", signed["kind"])
                    val tagsOut = JSONArray()
                    for (t in tags) tagsOut.put(JSONArray(t))
                    out.put("tags", tagsOut)
                    out.put("content", signed["content"])
                    out.put("id", signed["id"])
                    out.put("sig", signed["sig"])
                    out.toString()
                }

                "nip04.encrypt" -> {
                    val pubHex = Bech32.pubhexFromAny(params.optString("pubkey", ""))
                    val plaintext = params.optString("plaintext", "")
                    val ok = site == "pb" || askNip07(
                        site, "chiffrer un message privé (NIP-04)", "",
                        allowAlways = Nip07Script.canRemember(site, null, "", emptyList()),
                    )
                    if (!ok) throw IllegalStateException("Refusé par l’utilisateur")
                    val ident = identityStore.activeIdentity()
                        ?: throw IllegalStateException("Aucune identité Nostr configurée")
                    val priv = identityStore.privateKeyHex(ident.id)
                        ?: throw IllegalStateException("Clé privée indisponible")
                    JSONObject.quote(NostrCrypto.nip04Encrypt(priv, pubHex, plaintext))
                }

                "nip04.decrypt" -> {
                    val pubHex = Bech32.pubhexFromAny(params.optString("pubkey", ""))
                    val ciphertext = params.optString("ciphertext", "")
                    val ok = site == "pb" || askNip07(
                        site, "déchiffrer un message privé (NIP-04)", "",
                        allowAlways = Nip07Script.canRemember(site, null, "", emptyList()),
                    )
                    if (!ok) throw IllegalStateException("Refusé par l’utilisateur")
                    val ident = identityStore.activeIdentity()
                        ?: throw IllegalStateException("Aucune identité Nostr configurée")
                    val priv = identityStore.privateKeyHex(ident.id)
                        ?: throw IllegalStateException("Clé privée indisponible")
                    JSONObject.quote(NostrCrypto.nip04Decrypt(priv, pubHex, ciphertext))
                }

                else -> throw IllegalArgumentException("Méthode Nostr non supportée : $method")
            }
            resolveNostr(tabId, id, ok = true, data = payload)
        } catch (e: Exception) {
            if (id.isNotEmpty()) resolveNostr(tabId, id, ok = false, error = e.message ?: "Erreur Nostr")
        }
    }

    private fun parseTags(arr: JSONArray?): List<List<String>> {
        if (arr == null) return emptyList()
        val out = ArrayList<List<String>>()
        for (i in 0 until arr.length()) {
            val t = arr.optJSONArray(i) ?: continue
            val row = ArrayList<String>(t.length())
            for (j in 0 until t.length()) row.add(t.optString(j, ""))
            out.add(row)
        }
        return out
    }

    private fun resolveNostr(tabId: Long, id: String, ok: Boolean, data: String = "", error: String = "") {
        val wv = webViews[tabId] ?: return
        val js = if (ok) {
            "window.__pb_nostr_resolve && window.__pb_nostr_resolve(${JSONObject.quote(id)}, ${JSONObject.quote(data)})"
        } else {
            "window.__pb_nostr_reject && window.__pb_nostr_reject(${JSONObject.quote(id)}, ${JSONObject.quote(error)})"
        }
        mainHandler.post { wv.evaluateJavascript(js, null) }
    }

    // ------------------------------------------------------------------ divers

    fun toast(msg: String) {
        try {
            Toast.makeText(activity, msg, Toast.LENGTH_SHORT).show()
        } catch (_: Exception) {
        }
    }

    fun quit() {
        activity.finish()
    }

    fun onPause() {
        webViews.values.forEach { runCatching { it.onPause() } }
    }

    fun onResume() {
        webViews.values.forEach { runCatching { it.onResume() } }
    }

    fun destroy() {
        try {
            if (settings.clean_on_exit) doClearBrowsingData()
        } catch (_: Exception) {
        }
        scope.cancel()
        webViews.values.forEach { runCatching { it.destroy() } }
        webViews.clear()
        ioExecutor.shutdown()
        try {
            historyStore.close()
        } catch (_: Exception) {
        }
    }

    companion object {
        private val EXTERNAL_SCHEMES = setOf("mailto", "tel", "sms", "geo", "market", "magnet")
        private val KNOWN_SCHEMES = EXTERNAL_SCHEMES + setOf(
            "http", "https", "pb", "javascript", "file", "content", "data", "about", "intent", "blob"
        )
    }
}
