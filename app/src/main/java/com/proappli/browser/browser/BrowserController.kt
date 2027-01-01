package com.proappli.browser.browser

import android.annotation.SuppressLint
import android.app.Activity
import android.app.DownloadManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.print.PrintAttributes
import android.print.PrintManager
import android.provider.Settings as AndroidSettings
import android.view.View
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
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.proappli.browser.AppPaths
import com.proappli.browser.data.BLOCKLIST_CATALOG
import com.proappli.browser.data.Blocker
import com.proappli.browser.data.BlockDecision
import com.proappli.browser.data.BlockListDef
import com.proappli.browser.data.BlockListInfo
import com.proappli.browser.data.Blossom
import com.proappli.browser.data.BlossomResult
import com.proappli.browser.data.Bookmark
import com.proappli.browser.data.BookmarksStore
import com.proappli.browser.data.BrowserSettings
import com.proappli.browser.data.Contact
import com.proappli.browser.data.DmMessage
import com.proappli.browser.data.DmPeer
import com.proappli.browser.data.FeedSource
import com.proappli.browser.data.Feeds
import com.proappli.browser.data.FollowEntry
import com.proappli.browser.data.FollowsStore
import com.proappli.browser.data.GeoPlace
import com.proappli.browser.data.HistoryEntry
import com.proappli.browser.data.HistoryStore
import com.proappli.browser.data.ImportResult
import com.proappli.browser.data.Login
import com.proappli.browser.data.NostrEvents
import com.proappli.browser.data.NostrRelayClient
import com.proappli.browser.data.NostrStore
import com.proappli.browser.data.NewsArticle
import com.proappli.browser.data.PasswordStore
import com.proappli.browser.data.PasswordsScript
import com.proappli.browser.data.PreparedZap
import com.proappli.browser.data.Privacy
import com.proappli.browser.data.RadioStation
import com.proappli.browser.data.RadiosCatalog
import com.proappli.browser.data.SettingsStore
import com.proappli.browser.data.I18n
import com.proappli.browser.data.t
import com.proappli.browser.data.SocialEvents
import com.proappli.browser.data.Weather
import com.proappli.browser.data.UpdateException
import com.proappli.browser.data.UpdateFileInfo
import com.proappli.browser.data.UpdateInfo
import com.proappli.browser.data.UpdateManifest
import com.proappli.browser.data.Zaps
import com.proappli.browser.nostr.Bech32
import com.proappli.browser.nostr.IdentityStore
import com.proappli.browser.nostr.Nip07Perms
import com.proappli.browser.nostr.Nip07Script
import com.proappli.browser.nostr.Nip17
import com.proappli.browser.nostr.NostrCrypto
import com.proappli.browser.nostr.NostrIdentity
import com.proappli.browser.nostr.SecretCipher
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Collections
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

enum class InternalPage { HOME, PLAY, DONATE, ZAPS, FEED, DM, CONTACTS, PASSWORDS, WEATHER, MUSIC, NEWS, BOOKS, AI, TV, FILES, VIDEOS, IMAGES, ADS, FORUMS, LINKS, UPDATE, DNS, ABOUT, BOOKMARKS, HISTORY, SETTINGS, NOSTR, UNAVAILABLE }

data class PrivateDnsState(val supported: Boolean, val active: Boolean, val serverName: String?)

data class PasswordPrompt(
    val origin: String,
    val host: String,
    val username: String,
    val formAction: String,
    val password: String,
    val isUpdate: Boolean,
)

data class FeedNote(
    val id: String,
    val pubkey: String,
    val npub: String,
    val content: String,
    val createdAt: Long,
    val authorName: String = "",
    val rawJson: String = "",
)

data class TabState(
    val id: Long,
    val isPrivate: Boolean = false,
    val title: String = t("Nouvel onglet"),
    val url: String = "pb://home",
    val isLoading: Boolean = false,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val blockedOnPage: Int = 0,
    val internal: InternalPage? = InternalPage.HOME,
    val unavailableUri: String = "",
    /** Site resté ouvert derrière une page pb:// : « Précédent » depuis l'accueil y revient. */
    val behindUrl: String = "",
    val behindTitle: String = "",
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
    private val nostrStore = NostrStore(appContext, paths.nostrDbFile)
    private val relayClient = NostrRelayClient()
    private val identityStore = IdentityStore(paths.identitiesFile)
    private val nip07Perms = Nip07Perms(paths.nip07SitesFile)
    private val passwordStore: PasswordStore by lazy { PasswordStore.withAndroidKeystore(paths.profileDir, SecretCipher()) }
    private var passwordStoreLoaded = false

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val ioExecutor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    /** Livres (pb://books). */
    val books = BooksController(appContext, scope, File(paths.profileDir, "books"), ::toast)

    /** IA choisie par l'utilisateur (pb://ai) et analyse d'un livre entier. */
    val ai = AiController(scope, paths.profileDir, books, ::toast)

    /** Dossier proappli/monapp de l'utilisateur (pb://files). */
    val files = FilesController(appContext, scope, paths.profileDir, books, ::toast, { bookmarks.toList() }) { l ->
        bookmarks.clear()
        bookmarks.addAll(l)
        bookmarksStore.save(l)
    }

    /** Son ou vidéo en texte, sur le téléphone (pb://files). */
    val transcribe = TranscribeController(appContext, scope, ::toast) { name, text -> files.saveDocument(name, text) }

    /** Menu ⋮ → Enregistrer : page, vidéo, musique, images, texte. */
    val save = SaveController(appContext, scope, paths.profileDir, files) { whole, at -> pageSnapshot(whole, at) }
    private val webFiles = WebFiles(activity as androidx.activity.ComponentActivity, { f, n, private -> save.keep(f, n, private).second }, ::toast)
    /** Appui long : ce qui est sous le doigt. */
    var press by mutableStateOf<PressTarget?>(null)


    /** Recherche par mots dans les actualités (pb://news). */
    val newsSearch = NewsSearchController(scope, File(paths.profileDir, "news_search.json"), ::toast)
    val podcasts = PodcastsController(scope, File(paths.profileDir, "podcasts.json"), appContext.assets, ::toast)

    /** Télévision en direct (pb://tv). */
    val tv = TvController(appContext, scope, paths.profileDir, ::toast) { stopRadio() }

    /** Fichiers du dossier de l'utilisateur : musique, vidéos, images. */
    val music: LibraryController by lazy { LibraryController(appContext, scope, "music", files, ::toast) { stopRadio(); videos.stop() } }
    val videos: LibraryController by lazy { LibraryController(appContext, scope, "videos", files, ::toast) { stopRadio(); music.stop() } }
    private val nostrAccess by lazy {
        NostrAccess(
        relays = { nostrStore.enabledRelays() },
        keys = {
            val ident = activeIdentityOrNull()
            val priv = ident?.let { identityStore.privateKeyHex(it.id) }
            if (ident == null || priv == null) { toast(t("Pour publier, choisissez d’abord un profil Nostr.")); null } else priv to ident.pubkeyHex
        },
        profiles = { profileLabels.putAll(ensureProfiles(it)) },
        image = { prepareDmImage(it) },
        server = { settings.blossom_server_url },
        isPrivate = { activeTab()?.isPrivate == true },
        )
    }

    /** Petites annonces et forums Nostr. */
    val board by lazy { BoardController(scope, paths.profileDir, relayClient, nostrAccess, ::toast) }

    /** Envoyer un fichier : lien Blossom ou PairDrop. */
    val links by lazy { LinksController(appContext, scope, paths.profileDir, nostrAccess, ::toast) }

    fun shareByLink(uri: Uri?, name: String) {
        if (uri == null) return
        links.choose(uri, name)
        openInternal(activeTabId, "pb://links")
    }

    fun noteOf(ev: JSONObject): FeedNote? = feedNoteFromEvent(ev)

    val images by lazy { ImagesController(appContext, scope, paths.profileDir, files, ::toast) }
    private val recordedHosts: MutableSet<String> = Collections.synchronizedSet(HashSet())

    private val webViews = HashMap<Long, WebView>()
    private var container: FrameLayout? = null
    private var nextTabId = 1L
    private var documentStartSupported = false

    private val builtinAds: List<String> = loadAssetList("lists/ads-trackers.txt")
    private val listFilesDir: File get() = paths.listsDir
    private val updateStateFile: File get() = File(paths.profileDir, "update_state.json")

    @Volatile
    private var blocker: Blocker = Blocker()

    // ---- plein écran (HTML5 + mode immersif) ----
    var htmlFullscreen by mutableStateOf(false)
        private set
    var immersive by mutableStateOf(false)
        private set
    private var customView: View? = null
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null
    private var fullscreenContainer: FrameLayout? = null

    // ---- mises à jour ----
    var updateInfo by mutableStateOf<UpdateInfo?>(null)
        private set
    var updateChecking by mutableStateOf(false)
        private set
    var updateError by mutableStateOf<String?>(null)
        private set
    var updateAskVisible by mutableStateOf(false)
        private set
    var updateAvailableVisible by mutableStateOf(false)
        private set
    var updateDownloadProgress by mutableStateOf<Int?>(null)
        private set
    var lastUpdateCheckAt by mutableStateOf(0L)
        private set
    private var updateAskShown = false
    private var pendingInstallAfterPermission = false

    // ---- listes de blocage ----
    var blockListUpdating by mutableStateOf(false)
        private set
    var blockListRefresh by mutableStateOf(0)
        private set

    // ---- zaps ----
    var zapWorking by mutableStateOf(false)
        private set
    var zapResult by mutableStateOf<PreparedZap?>(null)
        private set
    var zapError by mutableStateOf<String?>(null)
        private set

    // ---- signalement de bug / suggestion ----
    var feedbackVisible by mutableStateOf(false)
        private set

    // ---- Nostr réseau : fil public, messages privés, contacts ----
    val feedNotes = mutableStateListOf<FeedNote>()
    var feedLoading by mutableStateOf(false)
        private set
    var feedStatus by mutableStateOf<String?>(null)
        private set
    var feedPublishing by mutableStateOf(false)
        private set
    var feedMode by mutableStateOf("discover")
        private set
    val follows = mutableStateListOf<FollowEntry>()
    val reactionCounts = mutableStateMapOf<String, Int>()
    val reactedByMe = mutableStateMapOf<String, Boolean>()
    val profileLabels = mutableStateMapOf<String, String>()
    val contacts = mutableStateListOf<Contact>()
    val dmPeers = mutableStateListOf<DmPeer>()
    val dmMessages = mutableStateListOf<DmMessage>()
    var dmSelectedPeer by mutableStateOf<String?>(null)
        private set
    var dmLoading by mutableStateOf(false)
        private set
    var dmSending by mutableStateOf(false)
        private set
    var dmStatus by mutableStateOf<String?>(null)
        private set
    var nostrRelays by mutableStateOf<List<String>>(emptyList())
        private set
    var profilePublishing by mutableStateOf(false)
        private set
    var profileStatus by mutableStateOf<String?>(null)
        private set
    var feedDraftPrefill by mutableStateOf<String?>(null)
        private set

    // ---- gestionnaire de mots de passe ----
    val passwordLogins = mutableStateListOf<Login>()
    var passwordError by mutableStateOf<String?>(null)
        private set
    var passwordPrompt by mutableStateOf<PasswordPrompt?>(null)
        private set

    // ---- pages de contenu : météo, radios, actualités ----
    /** Villes gardées en mémoire (clé « saved » de weather.json, comme sur le bureau). */
    val weatherSaved = mutableStateListOf<GeoPlace>()
    private var weatherJob: kotlinx.coroutines.Job? = null
    val weatherPlaces = mutableStateListOf<GeoPlace>()
    var weatherCityLabel by mutableStateOf("")
        private set
    var weatherSnapshot by mutableStateOf<JSONObject?>(null)
        private set
    var weatherLoading by mutableStateOf(false)
        private set
    var weatherError by mutableStateOf<String?>(null)
        private set
    private var weatherLat: Double? = null
    private var weatherLon: Double? = null

    val radios = mutableStateListOf<RadioStation>()
    var radioPlayingUrl by mutableStateOf<String?>(null)
        private set
    var radioPlayingName by mutableStateOf<String?>(null)
        private set
    var radioStatus by mutableStateOf<String?>(null)
        private set
    var audioPaused by mutableStateOf(false)
        private set
    private var exoPlayer: ExoPlayer? = null

    val newsCatalog = mutableStateListOf<FeedSource>()
    val newsFeeds = mutableStateListOf<FeedSource>()
    val newsArticles = mutableStateListOf<NewsArticle>()
    var newsLoading by mutableStateOf(false)
        private set
    var newsStatus by mutableStateOf<String?>(null)
        private set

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
        I18n.load(appContext)
        I18n.choice = settings.language
        bookmarks.addAll(bookmarksStore.load())
        files.start()
        refreshBlocker()
        refreshIdentities()
        loadFollows()
        onboardingVisible = !settings.onboarding_done && identities.isEmpty()
        loadUpdateState()
        reloadNostrRelays()
        newTab(select = true)
        scope.launch {
            delay(2000)
            autoUpdateCheckIfNeeded()
        }
    }

    private fun loadAssetList(name: String): List<String> = try {
        appContext.assets.open(name).bufferedReader(Charsets.UTF_8).use { Blocker.parseListText(it.readText()) }
    } catch (_: Exception) {
        emptyList()
    }

    private fun loadListDomains(id: String): List<String> {
        val f = File(listFilesDir, "$id.txt")
        if (f.exists()) {
            return try {
                Blocker.parseListText(f.readText(Charsets.UTF_8))
            } catch (_: Exception) {
                emptyList()
            }
        }
        return when (id) {
            "ads-trackers" -> builtinAds
            else -> emptyList()
        }
    }

    private fun refreshBlocker() {
        val lists = ArrayList<String>()
        for (id in settings.enabled_blocklists) lists.addAll(loadListDomains(id))
        lists.addAll(settings.blacklist)
        blocker = if (settings.blockingActive) Blocker(lists, settings.whitelist) else Blocker()
    }

    private fun updateTab(tabId: Long, transform: (TabState) -> TabState) {
        val idx = tabs.indexOfFirst { it.id == tabId }
        if (idx >= 0) tabs[idx] = transform(tabs[idx])
    }

    fun activeTab(): TabState? = tabs.firstOrNull { it.id == activeTabId }

    private fun titleFor(page: InternalPage): String = when (page) {
        InternalPage.HOME -> t("Accueil")
        InternalPage.PLAY -> t("Jeux")
        InternalPage.PASSWORDS -> t("Mots de passe")
        InternalPage.WEATHER -> t("Météo")
        InternalPage.MUSIC -> t("Radios")
        InternalPage.NEWS -> t("Actualités")
        InternalPage.BOOKS -> t("Livres")
        InternalPage.AI -> t("Intelligence artificielle")
        InternalPage.TV -> t("TV en direct")
        InternalPage.FILES -> t("Mes fichiers")
        InternalPage.VIDEOS -> t("Mes vidéos")
        InternalPage.IMAGES -> t("Mes images")
        InternalPage.ADS -> t("Petites annonces")
        InternalPage.FORUMS -> t("Forums")
        InternalPage.LINKS -> t("Envoyer un fichier")
        InternalPage.DONATE -> t("Soutenir le projet")
        InternalPage.ZAPS -> "Zaps"
        InternalPage.FEED -> "Fil public"
        InternalPage.DM -> t("Messages privés")
        InternalPage.CONTACTS -> t("Contacts")
        InternalPage.UPDATE -> t("Mises à jour")
        InternalPage.DNS -> t("DNS sécurisé")
        InternalPage.ABOUT -> t("À propos")
        InternalPage.BOOKMARKS -> t("Favoris")
        InternalPage.HISTORY -> t("Historique")
        InternalPage.SETTINGS -> t("Paramètres")
        InternalPage.NOSTR -> t("Identité Nostr")
        InternalPage.UNAVAILABLE -> t("Page indisponible")
    }

    // ------------------------------------------------------------------ onglets

    fun newTab(isPrivate: Boolean = false, url: String? = null, loadHome: Boolean = true, select: Boolean = true): Long {
        val id = nextTabId++
        val initial = TabState(
            id = id,
            isPrivate = isPrivate,
            title = if (isPrivate) t("Onglet privé") else t("Nouvel onglet"),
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

    // -------------------------------------------------------------- plein écran

    private fun attachCustomView(frame: FrameLayout) {
        val view = customView ?: return
        if (view.parent === frame && frame.childCount == 1) return
        (view.parent as? ViewGroup)?.removeView(view)
        frame.removeAllViews()
        frame.addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        view.requestFocus()
    }

    fun showFullscreenIn(frame: FrameLayout) {
        fullscreenContainer = frame
        attachCustomView(frame)
    }

    fun detachFullscreenContainer(frame: FrameLayout) {
        if (fullscreenContainer === frame) {
            frame.removeAllViews()
            fullscreenContainer = null
        }
    }

    /** Quitte le plein écran HTML5 (bouton, bouton Retour ou Échap). */
    fun exitHtmlFullscreen() = exitHtmlFullscreenInternal(notifyWebView = true)

    private fun exitHtmlFullscreenInternal(notifyWebView: Boolean) {
        val view = customView
        if (view == null && !htmlFullscreen) return
        (view?.parent as? ViewGroup)?.removeView(view)
        customView = null
        fullscreenContainer?.removeAllViews()
        htmlFullscreen = false
        val cb = customViewCallback
        customViewCallback = null
        if (notifyWebView) {
            try {
                cb?.onCustomViewHidden()
            } catch (_: Exception) {
            }
        }
    }

    /** Mode immersif manuel : masque la barre d'onglets, la barre d'adresse et les barres système. */
    fun enterImmersive() {
        immersive = true
    }

    fun exitImmersive() {
        immersive = false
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
                else -> toast(t("Adresse non prise en charge"))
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
                behindUrl = "",
                behindTitle = "",
                isLoading = true,
                blockedOnPage = 0,
                unavailableUri = "",
                title = it.title.takeUnless { x -> listOf(t("Nouvel onglet"), t("Accueil"), t("Onglet privé")).any { x == it || x == I18n.text(it) } }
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
            clean == "pb://passwords" || clean.startsWith("pb://passwords?") -> page = InternalPage.PASSWORDS
            clean == "pb://weather" || clean.startsWith("pb://weather?") -> page = InternalPage.WEATHER
            clean == "pb://music" || clean.startsWith("pb://music?") -> page = InternalPage.MUSIC
            clean == "pb://news" || clean.startsWith("pb://news?") -> page = InternalPage.NEWS
            clean == "pb://books" || clean.startsWith("pb://books?") -> page = InternalPage.BOOKS
            clean == "pb://ai" -> page = InternalPage.AI
            clean == "pb://links" || clean.startsWith("pb://links?") || clean.startsWith("pb://files?links=1") -> page = InternalPage.LINKS
            clean == "pb://files" || clean.startsWith("pb://files?") -> page = InternalPage.FILES
            clean == "pb://videos" || clean.startsWith("pb://videos?") -> page = InternalPage.VIDEOS
            clean == "pb://images" || clean.startsWith("pb://images?") -> page = InternalPage.IMAGES
            clean == "pb://ads" || clean.startsWith("pb://ads?") -> page = InternalPage.ADS
            clean == "pb://forums" || clean.startsWith("pb://forums?") -> page = InternalPage.FORUMS
            clean == "pb://tv" || clean.startsWith("pb://tv?") -> page = InternalPage.TV
            clean == "pb://donate" || clean.startsWith("pb://donate?") -> page = InternalPage.DONATE
            clean == "pb://zaps" || clean.startsWith("pb://zaps?") || clean == "pb:zaps" || clean.startsWith("pb:zaps?") -> page = InternalPage.ZAPS
            clean == "pb://feed" || clean.startsWith("pb://feed?") -> page = InternalPage.FEED
            clean == "pb://dm" || clean.startsWith("pb://dm?") -> page = InternalPage.DM
            clean == "pb://contacts" || clean.startsWith("pb://contacts?") -> page = InternalPage.CONTACTS
            clean == "pb://update" || clean.startsWith("pb://update?") -> page = InternalPage.UPDATE
            clean == "pb://dns" || clean.startsWith("pb://dns?") -> page = InternalPage.DNS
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
                behindUrl = if (it.internal == null) it.url else it.behindUrl,
                behindTitle = if (it.internal == null) it.title else it.behindTitle,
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
        if (page == InternalPage.UPDATE) checkForUpdates(force = false, userInitiated = false)
        if (page == InternalPage.FEED) openFeed()
        if (page == InternalPage.DM) loadDmPeers()
        if (page == InternalPage.CONTACTS) loadContacts()
        if (page == InternalPage.PASSWORDS) refreshPasswords()
        if (page == InternalPage.WEATHER) openWeather()
        if (page == InternalPage.MUSIC) loadRadios()
        if (page == InternalPage.NEWS) openNews()
        if (page == InternalPage.BOOKS) books.load()
        if (page == InternalPage.TV) tv.open() else tv.stop()
        if (page == InternalPage.VIDEOS) videos.load() else videos.stop()
        if (page == InternalPage.IMAGES) images.load()
        if (page == InternalPage.ADS) board.openAds()
        if (page == InternalPage.FORUMS) board.openForums(clean.substringAfter("channel=", "").substringBefore('&'))
        if (page == InternalPage.BOOKS) books.sync()
        if (page == InternalPage.BOOKMARKS) files.reloadBookmarks()
        if (page == InternalPage.FILES) files.open()
    }

    /** Livre entier dans l'IA. La discussion est gardée, donc jamais depuis un onglet privé. */
    fun analyseBook(book: com.proappli.browser.data.BookItem) {
        if (activeTab()?.isPrivate == true) {
            toast(t("En navigation privée, rien n’est enregistré : utilisez un onglet normal pour analyser un livre."))
            return
        }
        books.close()
        ai.open(book)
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
        if (tab.internal == InternalPage.BOOKS && books.reading != null) {
            books.close()       // du livre à la bibliothèque
            return true
        }
        if (tab.internal == InternalPage.BOOKS && ai.book != null) {
            ai.back()
            return true
        }
        if (tab.internal == InternalPage.FILES && files.up()) return true
        if (tab.internal == InternalPage.IMAGES && images.back()) return true
        if (tab.internal == InternalPage.ADS && board.opened.isNotEmpty()) { board.opened = ""; return true }
        if (tab.internal == InternalPage.FORUMS && board.forumBack()) return true
        if (tab.internal == InternalPage.VIDEOS && videos.now != null) { videos.stop(); return true }
        if (tab.internal != null && tab.internal != InternalPage.HOME) {
            openInternal(tab.id, "pb://home")
            return true
        }
        val wv = webViews[tab.id] ?: return false
        if (tab.internal == InternalPage.HOME) {
            if (tab.behindUrl.isEmpty()) return false
            updateTab(tab.id) {
                it.copy(
                    internal = null, url = wv.url ?: it.behindUrl, title = it.behindTitle,
                    behindUrl = "", behindTitle = "", isLoading = false,
                    canGoBack = wv.canGoBack(), canGoForward = wv.canGoForward(),
                )
            }
            showActiveWebView()
            return true
        }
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
            toast(t("Aucune application ne peut ouvrir ce lien"))
        }
    }

    // ---- échanger une adresse Nostr ----

    var sharedAddress by mutableStateOf("")
        private set

    /** Adresse reçue d'une autre application : proposée une fois dans « Ajouter un contact ». */
    fun takeSharedAddress(): String = sharedAddress.also { sharedAddress = "" }

    private fun openSharedAddress(text: String): Boolean {
        val address = Bech32.findAddress(text)
        if (address.isEmpty()) return false
        sharedAddress = address
        newTab(url = "pb://contacts", select = true)
        return true
    }

    private fun addressMessage(npub: String): String =
        t("Bonjour, voici mon adresse pour m'écrire en privé avec Private Browser :\n\n{0}\n\nCopiez ce message, puis dans Private Browser ouvrez « Contacts » et touchez « Coller ».\nPour installer Private Browser : https://proappli.com", npub)

    fun shareAddress(npub: String) {
        try {
            val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_SUBJECT, t("Mon adresse Private Browser"))
                .putExtra(Intent.EXTRA_TEXT, addressMessage(npub))
            activity.startActivity(Intent.createChooser(send, t("Partager mon adresse")))
        } catch (_: Exception) {
            toast(t("Partage indisponible"))
        }
    }

    /** scheme : "smsto:" ou "mailto:". L'utilisateur choisit le destinataire et envoie lui-même. */
    fun sendAddressBy(scheme: String, npub: String) {
        val message = addressMessage(npub)
        try {
            activity.startActivity(
                Intent(Intent.ACTION_SENDTO, Uri.parse(scheme))
                    .putExtra("sms_body", message)
                    .putExtra(Intent.EXTRA_SUBJECT, t("Mon adresse Private Browser"))
                    .putExtra(Intent.EXTRA_TEXT, message)
            )
        } catch (_: Exception) {
            copyToClipboard(t("Adresse"), message)
            toast(t("Aucune application trouvée : le message est copié"))
        }
    }

    fun renameIdentity(id: String, name: String) {
        identityStore.rename(id, name)
        refreshIdentities()
        toast(t("Nom enregistré"))
    }

    fun openFromIntent(intent: Intent?) {
        if (intent == null) return
        // Lien ou texte partagé depuis une autre application (feuille de partage Android).
        if (intent.action == Intent.ACTION_SEND && intent.type?.startsWith("text/") == true) {
            val text = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim().orEmpty()
            if (text.isEmpty()) return
            if (openSharedAddress(text)) {
                intent.action = null
                return
            }
            val m = Regex("https?://[^\\s<>\"']+").find(text)
            val target = m?.value ?: text
            val cur = activeTab()
            if (tabs.size == 1 && cur != null && cur.internal == InternalPage.HOME && cur.url == "pb://home") {
                navigate(cur.id, target)
            } else {
                newTab(url = target, select = true)
            }
            intent.action = null
            return
        }
        val data = intent.data ?: return
        if (intent.action != Intent.ACTION_VIEW) return
        val scheme = data.scheme?.lowercase() ?: return
        if (scheme == "nostr") {
            openSharedAddress(data.toString())
            intent.data = null
            return
        }
        if (scheme == "content") {
            // Livre EPUB : jamais un fichier de nos propres fournisseurs, qu'une autre application n'a pas à désigner.
            if (intent.type == "application/epub+zip" && data.authority?.startsWith(activity.packageName) != true) {
                val tab = activeTab()
                if (tab != null && tab.internal == InternalPage.HOME) openInternal(tab.id, "pb://books") else newTab(url = "pb://books", select = true)
                books.import(data)
            }
            intent.data = null
            return
        }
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
        val suffix = if (rule != null) t(" (règle : {0})", escapeHtml(rule)) else ""
        return "<!doctype html><html lang=\"${I18n.current}\"><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"><title>" + t("Site bloqué") +
            "</title><style>body{font-family:system-ui,sans-serif;background:#0f172a;color:#e2e8f0;padding:24px;line-height:1.5}h2{margin-top:0}</style></head><body><h2>" + t("Site bloqué par Private Browser") +
            "</h2><p>" + t("{0} figure dans la liste de blocage{1}.", "<b>$host</b>", suffix) + "</p><p>" + t("Utilisez le bouclier 🛡 dans la barre d'adresse pour autoriser ce site.") + "</p></body></html>"
    }

    private fun escapeHtml(s: String): String =
        s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    private fun clearPrivateData() {
        newsSearch.forgetPrivate()
        podcasts.forgetPrivate()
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
        wv.addJavascriptInterface(webFiles.Bridge(), "PBFiles")
        watchPress(wv)
        wv.addJavascriptInterface(PbAndroidBridge(tabId), "PBAndroid")
        if (documentStartSupported) {
            try {
                WebViewCompat.addDocumentStartJavaScript(wv, Nip07Script.STUB_JS, setOf("*"))
            } catch (_: Exception) {
            }
            try {
                WebViewCompat.addDocumentStartJavaScript(wv, PasswordsScript.JS, setOf("*"))
            } catch (_: Exception) {
            }
            try {
                WebViewCompat.addDocumentStartJavaScript(wv, WebFiles.KEEP_JS, setOf("*"))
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
                    view.evaluateJavascript(PasswordsScript.JS, null)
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

            override fun onShowFileChooser(view: WebView, callback: android.webkit.ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean = webFiles.choose(callback, params)

            override fun onPermissionRequest(request: PermissionRequest?) {
                request?.deny()
            }

            // Plein écran HTML5 (requestFullscreen, jeux, vidéos).
            override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                if (view == null || customView != null) {
                    callback?.onCustomViewHidden()
                    return
                }
                customView = view
                customViewCallback = callback
                htmlFullscreen = true
                fullscreenContainer?.let { frame -> attachCustomView(frame) }
            }

            override fun onHideCustomView() {
                exitHtmlFullscreenInternal(notifyWebView = false)
            }
        }

        wv.setDownloadListener(DownloadListener { url, userAgent, contentDisposition, mimetype, _ ->
            if (url.startsWith("blob:") || url.startsWith("data:")) {
                webFiles.saveBlob(wv, url, "fichier", tabs.firstOrNull { it.id == tabId }?.isPrivate != true)
                return@DownloadListener
            }
            enqueueDownload(url, userAgent, contentDisposition, mimetype)
            addDownloadedBook(tabId, url, contentDisposition, mimetype)
        })
        return wv
    }

    /** EPUB téléchargé sur un site : aussi ajouté à « Mes livres » (jamais depuis un onglet privé). */
    private fun addDownloadedBook(tabId: Long, url: String, contentDisposition: String?, mimetype: String?) {
        if (tabs.firstOrNull { it.id == tabId }?.isPrivate != false || !url.startsWith("https://")) return
        val name = URLUtil.guessFileName(url, contentDisposition, mimetype)
        if (mimetype?.startsWith("application/epub") != true && !name.endsWith(".epub", true)) return
        val cookie = CookieManager.getInstance().getCookie(url)
        books.addFromWeb(url, name, if (cookie == null) emptyMap() else mapOf("Cookie" to cookie))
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
            toast(t("Téléchargement : {0}", filename))
        } catch (_: Exception) {
            toast(t("Téléchargement impossible"))
        }
    }

    // ------------------------------------------------------- favoris/historique

    private fun setBookmarks(l: List<Bookmark>) {
        bookmarks.clear()
        bookmarks.addAll(l)
        files.bookmarksChanged()
    }

    /** En navigation privée, rien n'est enregistré. */
    private fun refusedInPrivate(): Boolean {
        if (activeTab()?.isPrivate != true) return false
        toast(t("En navigation privée, rien n’est enregistré."))
        return true
    }

    fun isCurrentBookmarked(): Boolean {
        val tab = activeTab() ?: return false
        if (tab.internal != null) return false
        return bookmarks.any { it.url == tab.url }
    }

    fun toggleBookmarkCurrent() {
        val tab = activeTab() ?: return
        if (tab.internal != null || refusedInPrivate()) return
        val url = tab.url
        if (bookmarks.any { it.url == url }) {
            val updated = bookmarksStore.remove(bookmarks, url)
            setBookmarks(updated)
            toast(t("Favori retiré"))
        } else {
            val title = tab.title.ifBlank { Blocker.hostOf(url) }.ifBlank { url }
            val updated = bookmarksStore.add(bookmarks, title, url)
            setBookmarks(updated)
            toast(t("Favori ajouté"))
        }
    }

    fun addBookmark(title: String, url: String, folder: String = "") {
        if (refusedInPrivate()) return
        val updated = bookmarksStore.add(bookmarks, title, url, folder)
        setBookmarks(updated)
    }

    fun removeBookmark(url: String) {
        if (refusedInPrivate()) return
        val updated = bookmarksStore.remove(bookmarks, url)
        setBookmarks(updated)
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
        toast(t("Données de navigation effacées"))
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

    // ------------------------------------------- Nostr réseau : fil, DM, contacts

    private fun shortNpubFor(pubkey: String): String = try {
        shortNpub(Bech32.npubFromHex(pubkey.lowercase()))
    } catch (_: Exception) {
        pubkey.take(10) + "…"
    }

    fun labelFor(pubkey: String): String {
        val pk = pubkey.lowercase()
        profileLabels[pk]?.takeIf { it.isNotBlank() }?.let { return it }
        nostrStore.getProfile(pk)?.label?.takeIf { it.isNotBlank() }?.let { return it }
        historyStore.getContact(pk)?.takeIf { it.isContact }?.label?.takeIf { it.isNotBlank() }?.let { return it }
        return shortNpubFor(pk)
    }

    /** Complète les profils kind 0 manquants (relais de profils) et met à jour les libellés. */
    private suspend fun ensureProfiles(pubkeys: Collection<String>, timeoutMs: Long = 7000): Map<String, String> {
        val clean = pubkeys.map { it.lowercase() }.filter { it.length == 64 }.distinct()
        if (clean.isEmpty()) return emptyMap()
        val labels = HashMap<String, String>()
        val missing = clean.filter { nostrStore.getProfile(it) == null }
        if (missing.isNotEmpty()) {
            try {
                val authors = JSONArray()
                for (pk in missing.take(50)) authors.put(pk)
                val filter = JSONObject().put("kinds", JSONArray().put(0)).put("authors", authors).put("limit", authors.length())
                val evs = relayClient.query(NostrStore.PROFILE_RELAYS, listOf(filter), timeoutMs)
                for (ev in evs) if (ev.optInt("kind", 0) == 0) nostrStore.upsertProfile(ev)
            } catch (_: Exception) {
            }
        }
        val profiles = nostrStore.getProfiles(clean)
        for (pk in clean) {
            val p = profiles[pk]
            if (p != null) {
                val label = p.label
                if (label.isNotBlank()) labels[pk] = label
                val npub = try {
                    Bech32.npubFromHex(pk)
                } catch (_: Exception) {
                    ""
                }
                historyStore.upsertContactNostr(
                    pk, npub = npub, displayName = p.displayName, name = p.name,
                    pictureUrl = p.picture, nip05 = p.nip05, about = p.about, source = "nostr",
                )
            } else if (pk !in labels) {
                labels[pk] = profileLabels[pk] ?: shortNpubFor(pk)
            }
        }
        return labels
    }

    private fun feedNoteFromEvent(ev: JSONObject): FeedNote? {
        if (ev.optInt("kind", 0) != 1) return null
        val id = ev.optString("id", "")
        val pub = ev.optString("pubkey", "").lowercase()
        val content = ev.optString("content", "").trim()
        if (id.isEmpty() || pub.length != 64 || content.isEmpty()) return null
        val npub = try {
            Bech32.npubFromHex(pub)
        } catch (_: Exception) {
            ""
        }
        return FeedNote(id, pub, npub, content, ev.optLong("created_at", 0), rawJson = ev.toString())
    }

    /** Ouvre pb://feed : affiche le cache local (filtré selon Découvrir/Suivis) puis rafraîchit. */
    fun openFeed() {
        if (follows.isEmpty()) loadFollows()
        scope.launch {
            val cached = withContext(Dispatchers.IO) { nostrStore.listCachedFeed(60) }
            val followSet = follows.map { it.pubkey }.toSet()
            val cachedNotes = cached.mapNotNull { feedNoteFromEvent(it) }
                .filter { feedMode != "following" || it.pubkey in followSet }
                .map { it.copy(authorName = profileLabels[it.pubkey] ?: it.npub.take(12) + "…") }
            feedNotes.clear()
            feedNotes.addAll(cachedNotes)
            refreshFeed(manual = false)
        }
    }

    fun switchFeedMode(mode: String) {
        if (mode !in setOf("discover", "following") || mode == feedMode) return
        feedMode = mode
        feedNotes.clear()
        openFeed()
    }

    fun refreshFeed(manual: Boolean = true) {
        if (feedLoading) return
        if (feedMode == "following" && follows.isEmpty()) {
            feedNotes.clear()
            feedStatus = t("Aucun compte suivi : ajoutez des comptes avec « ＋ Suivre » sur une note de l'onglet Découvrir.")
            return
        }
        feedLoading = true
        feedStatus = t("Connexion aux relais…")
        val mode = feedMode
        val followedNow = follows.map { it.pubkey }
        val myPub = activeIdentityOrNull()?.pubkeyHex.orEmpty()
        scope.launch {
            try {
                val (notes, labels, reactCounts, mine) = withContext(Dispatchers.IO) {
                    val filter = JSONObject()
                        .put("kinds", JSONArray().put(1))
                        .put("limit", if (mode == "following") 100 else 60)
                    if (mode == "following") {
                        val authors = JSONArray()
                        for (pk in followedNow.take(400)) authors.put(pk)
                        filter.put("authors", authors)
                    }
                    val events = relayClient.query(nostrStore.enabledRelays(), listOf(filter), 9000)
                    val valid = events.filter { it.optInt("kind", 0) == 1 }
                    nostrStore.cacheFeedEvents(valid)
                    val parsed = valid.mapNotNull { feedNoteFromEvent(it) }
                        .distinctBy { it.id }
                        .sortedByDescending { it.createdAt }
                    val labels = ensureProfiles(parsed.map { it.pubkey }.distinct().take(40))
                    val counts = HashMap<String, Int>()
                    val mineMap = HashMap<String, Boolean>()
                    if (parsed.isNotEmpty()) {
                        try {
                            val ids = JSONArray()
                            for (n in parsed.take(50)) ids.put(n.id)
                            val rFilter = JSONObject().put("kinds", JSONArray().put(7)).put("#e", ids).put("limit", 500)
                            val rEvents = relayClient.query(nostrStore.enabledRelays(), listOf(rFilter), 7000)
                            for (rev in rEvents) {
                                if (rev.optInt("kind", 0) != 7) continue
                                val target = NostrEvents.tagValue(rev, "e")
                                if (target.isEmpty()) continue
                                counts[target] = (counts[target] ?: 0) + 1
                                if (myPub.isNotEmpty() && rev.optString("pubkey").equals(myPub, true)) mineMap[target] = true
                            }
                        } catch (_: Exception) {
                        }
                    }
                    Quad(parsed, labels, counts, mineMap)
                }
                profileLabels.putAll(labels)
                reactionCounts.clear()
                reactionCounts.putAll(reactCounts)
                reactedByMe.clear()
                reactedByMe.putAll(mine)
                if (notes.isNotEmpty() || mode == "following" || manual) {
                    feedNotes.clear()
                    feedNotes.addAll(notes.map {
                        it.copy(authorName = labels[it.pubkey] ?: labelFor(it.pubkey))
                    })
                }
                feedStatus = when {
                    notes.isNotEmpty() -> t("{0} note(s) reçue(s)", notes.size)
                    mode == "following" -> t("Aucune note récente des comptes suivis.")
                    feedNotes.isEmpty() -> t("Aucune note reçue des relais (réessayez plus tard).")
                    else -> t("Relais injoignables — affichage du cache local.")
                }
            } catch (e: Exception) {
                feedStatus = t("Relais injoignables : {0}", e.message ?: t("erreur réseau"))
            } finally {
                feedLoading = false
            }
            if (manual && feedStatus?.contains(t("Relais injoignables")) == true) toast(feedStatus!!)
        }
    }

    private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

    // ---- abonnements locaux (follows.json) ----

    private val followsFile: File get() = File(paths.profileDir, "follows.json")

    fun loadFollows() {
        val list = FollowsStore.load(followsFile)
        follows.clear()
        follows.addAll(list)
    }

    fun isFollowing(pubkey: String): Boolean = follows.any { it.pubkey == pubkey.lowercase() }

    fun toggleFollow(pubkey: String, label: String = ""): Boolean {
        val pk = pubkey.trim().lowercase()
        if (pk.length != 64) {
            toast(t("Clé publique invalide"))
            return false
        }
        val existing = follows.indexOfFirst { it.pubkey == pk }
        if (existing >= 0) {
            follows.removeAt(existing)
            FollowsStore.save(followsFile, follows)
            toast(t("Compte retiré des suivis"))
            return true
        }
        follows.add(FollowEntry(pk, label.trim().take(80), (System.currentTimeMillis() / 1000).toString()))
        FollowsStore.save(followsFile, follows)
        toast(t("Compte suivi"))
        return true
    }

    // ---- réactions (kind 7) et republications (kind 6) ----

    fun reactToNote(note: FeedNote): Boolean {
        val ident = activeIdentityOrNull() ?: run {
            toast(t("Mode anonyme : choisissez un profil pour réagir"))
            return false
        }
        val priv = identityStore.privateKeyHex(ident.id) ?: run {
            toast(t("Clé privée indisponible (lecture seule)"))
            return false
        }
        if (reactedByMe[note.id] == true) {
            toast(t("Vous avez déjà réagi à cette note"))
            return false
        }
        scope.launch {
            try {
                val signed = SocialEvents.buildReaction(priv, ident.pubkeyHex, note.id, note.pubkey, "+")
                val event = NostrEvents.toJson(signed)
                val results = withContext(Dispatchers.IO) {
                    relayClient.publish(nostrStore.enabledRelays(), event, 9000)
                }
                if (results.any { it.ok }) {
                    reactionCounts[note.id] = (reactionCounts[note.id] ?: 0) + 1
                    reactedByMe[note.id] = true
                    toast(t("Réaction publiée ❤️"))
                } else {
                    toast(t("Réaction refusée par les relais"))
                }
            } catch (e: Exception) {
                toast(t("Réaction impossible : {0}", e.message ?: t("erreur")))
            }
        }
        return true
    }

    fun repostNote(note: FeedNote): Boolean {
        val ident = activeIdentityOrNull() ?: run {
            toast(t("Mode anonyme : choisissez un profil pour republier"))
            return false
        }
        val priv = identityStore.privateKeyHex(ident.id) ?: run {
            toast(t("Clé privée indisponible (lecture seule)"))
            return false
        }
        scope.launch {
            try {
                val signed = SocialEvents.buildRepost(priv, ident.pubkeyHex, note.id, note.pubkey, note.rawJson)
                val event = NostrEvents.toJson(signed)
                val results = withContext(Dispatchers.IO) {
                    relayClient.publish(nostrStore.enabledRelays(), event, 9000)
                }
                val ok = results.count { it.ok }
                feedStatus = if (ok > 0) t("Note republiée sur {0}/{1} relais", ok, results.size) else t("Republication refusée par les relais")
                toast(if (ok > 0) t("Note republiée") else t("Republication impossible"))
            } catch (e: Exception) {
                toast(t("Republication impossible : {0}", e.message ?: t("erreur")))
            }
        }
        return true
    }

    /** Publie une note publique kind 1 avec le profil actif. Renvoie true si la publication est lancée. */
    fun publishNote(content: String): Boolean {
        val text = content.trim()
        if (text.isEmpty()) return false
        if (text.length > 5000) {
            toast(t("Note trop longue (5000 caractères max)"))
            return false
        }
        val ident = activeIdentityOrNull() ?: run {
            toast(t("Mode anonyme : choisissez un profil pour publier"))
            return false
        }
        val priv = identityStore.privateKeyHex(ident.id) ?: run {
            toast(t("Clé privée indisponible (lecture seule)"))
            return false
        }
        if (feedPublishing) return false
        feedPublishing = true
        scope.launch {
            try {
                val evMap = LinkedHashMap<String, Any?>()
                evMap["content"] = text
                evMap["tags"] = emptyList<List<String>>()
                evMap["kind"] = 1
                evMap["created_at"] = System.currentTimeMillis() / 1000
                val signed = NostrCrypto.signEvent(evMap, priv, ident.pubkeyHex)
                val event = NostrEvents.toJson(signed)
                val results = withContext(Dispatchers.IO) {
                    relayClient.publish(nostrStore.enabledRelays(), event, 9000)
                }
                val ok = results.count { it.ok }
                if (ok > 0) {
                    withContext(Dispatchers.IO) { nostrStore.cacheFeedEvents(listOf(event)) }
                    profileLabels[ident.pubkeyHex] = ident.label
                    val note = feedNoteFromEvent(event)
                    if (note != null) feedNotes.add(0, note.copy(authorName = ident.label))
                    feedStatus = t("Note publiée sur {0}/{1} relais", ok, results.size)
                    toast(t("Note publiée"))
                } else {
                    val reason = results.firstOrNull { !it.ok }?.reason.orEmpty()
                    feedStatus = t("Publication refusée par les relais") + if (reason.isNotEmpty()) " : $reason" else ""
                    toast(t("Publication impossible"))
                }
            } catch (e: Exception) {
                feedStatus = t("Publication impossible : {0}", e.message ?: t("erreur"))
                toast(t("Publication impossible"))
            } finally {
                feedPublishing = false
            }
        }
        return true
    }

    // ---- relais, profil public, zaps sur les notes ----

    fun reloadNostrRelays() {
        nostrRelays = nostrStore.listRelayUrls()
    }

    fun addNostrRelay(input: String): Boolean {
        var url = input.trim()
        if (url.isEmpty()) return false
        if (!url.startsWith("ws://") && !url.startsWith("wss://")) {
            if (url.contains("://")) {
                toast(t("Un relais Nostr commence par wss://"))
                return false
            }
            url = "wss://$url"
        }
        val hostPart = url.substringAfter("://").substringBefore("/")
        if (hostPart.isBlank() || !hostPart.contains(".")) {
            toast(t("Adresse de relais invalide"))
            return false
        }
        val current = nostrStore.listRelayUrls().toMutableList()
        if (url in current) {
            toast(t("Ce relais est déjà dans la liste"))
            return false
        }
        current.add(url)
        nostrStore.setRelays(current)
        reloadNostrRelays()
        toast(t("Relais ajouté"))
        return true
    }

    fun removeNostrRelay(url: String) {
        val current = nostrStore.listRelayUrls()
        if (current.size <= 1) {
            toast(t("Gardez au moins un relais"))
            return
        }
        nostrStore.setRelays(current.filterNot { it == url })
        reloadNostrRelays()
        toast(t("Relais retiré"))
    }

    fun cachedProfileAbout(pubkey: String): String = nostrStore.getProfile(pubkey.lowercase())?.about ?: ""

    /** Publie le profil public Nostr (kind 0) : nom, présentation et adresse Lightning (lud16). */
    fun publishProfile(nameInput: String, aboutInput: String, lud16Input: String): Boolean {
        val ident = activeIdentityOrNull() ?: run {
            toast(t("Mode anonyme : choisissez un profil"))
            return false
        }
        val priv = identityStore.privateKeyHex(ident.id) ?: run {
            toast(t("Clé privée indisponible (lecture seule)"))
            return false
        }
        if (profilePublishing) return false
        val name = nameInput.trim().ifEmpty { ident.name }
        val about = aboutInput.trim()
        val lud16 = lud16Input.trim()
        if (lud16.isNotEmpty()) {
            val parts = lud16.split("@")
            if (parts.size != 2 || parts[0].isBlank() || !parts[1].contains(".")) {
                toast(t("Adresse Lightning invalide (format nom@domaine)"))
                return false
            }
        }
        profilePublishing = true
        profileStatus = t("Publication du profil…")
        scope.launch {
            try {
                val meta = JSONObject()
                meta.put("name", name)
                meta.put("display_name", name)
                if (about.isNotEmpty()) meta.put("about", about)
                if (lud16.isNotEmpty()) meta.put("lud16", lud16)
                val evMap = LinkedHashMap<String, Any?>()
                evMap["content"] = meta.toString()
                evMap["tags"] = emptyList<List<String>>()
                evMap["kind"] = 0
                evMap["created_at"] = System.currentTimeMillis() / 1000
                val signed = NostrCrypto.signEvent(evMap, priv, ident.pubkeyHex)
                val event = NostrEvents.toJson(signed)
                val relays = (NostrStore.PROFILE_RELAYS + nostrStore.enabledRelays()).distinct()
                val results = withContext(Dispatchers.IO) {
                    relayClient.publish(relays, event, 9000)
                }
                val ok = results.count { it.ok }
                if (ok > 0) {
                    withContext(Dispatchers.IO) {
                        nostrStore.upsertProfile(event)
                        if (lud16 != ident.lud16) identityStore.setLud16(ident.id, lud16)
                    }
                    refreshIdentities()
                    profileLabels[ident.pubkeyHex] = name
                    profileStatus = t("Profil publié sur {0}/{1} relais", ok, results.size)
                    toast(t("Profil publié"))
                } else {
                    val reason = results.firstOrNull { !it.ok }?.reason.orEmpty()
                    profileStatus = t("Publication refusée par les relais") + if (reason.isNotEmpty()) " : $reason" else ""
                    toast(t("Publication impossible"))
                }
            } catch (e: Exception) {
                profileStatus = t("Publication impossible : {0}", e.message ?: t("erreur"))
                toast(t("Publication impossible"))
            } finally {
                profilePublishing = false
            }
        }
        return true
    }

    /** Prépare un zap NIP-57 sur une note du fil (l'adresse lud16 vient du profil kind 0 de l'auteur). */
    fun prepareZapForNote(note: FeedNote, amountSats: Int, comment: String) {
        if (zapWorking) return
        zapResult = null
        zapError = null
        val ident = activeIdentityOrNull() ?: run {
            zapError = t("Mode anonyme : choisissez un profil pour signer le zap.")
            return
        }
        val priv = identityStore.privateKeyHex(ident.id) ?: run {
            zapError = t("Clé privée indisponible pour ce profil (lecture seule).")
            return
        }
        if (amountSats <= 0) {
            zapError = t("Montant invalide.")
            return
        }
        zapWorking = true
        scope.launch {
            try {
                var labels: Map<String, String> = emptyMap()
                val target: String = withContext(Dispatchers.IO) {
                    var p = nostrStore.getProfile(note.pubkey)
                    if (p == null || p.lud16.isBlank()) {
                        labels = ensureProfiles(listOf(note.pubkey), 6000)
                        p = nostrStore.getProfile(note.pubkey)
                    }
                    p?.lud16?.trim().orEmpty()
                }
                if (labels.isNotEmpty()) profileLabels.putAll(labels)
                if (target.isEmpty()) {
                    zapError = t("Cet auteur n'a pas publié d'adresse Lightning (lud16) dans son profil Nostr.")
                    return@launch
                }
                val res = withContext(Dispatchers.IO) {
                    Zaps.prepareZap(target, priv, ident.pubkeyHex, amountSats, comment, eventId = note.id)
                }
                zapResult = res
                zapError = null
            } catch (e: Exception) {
                zapError = e.message ?: t("Zap impossible")
                zapResult = null
            } finally {
                zapWorking = false
            }
        }
    }

    // ---- contacts ----

    fun loadContacts() {
        scope.launch {
            val list = withContext(Dispatchers.IO) { historyStore.listContacts(onlyReal = true) }
            contacts.clear()
            contacts.addAll(list)
        }
    }

    fun addContact(name: String, value: String, notes: String = ""): Boolean {
        val pk = try {
            Bech32.pubhexFromAny(Bech32.findAddress(value).ifEmpty { value })
        } catch (_: Exception) {
            toast(t("Adresse invalide : elle commence par npub1"))
            return false
        }
        val npub = try {
            Bech32.npubFromHex(pk)
        } catch (_: Exception) {
            ""
        }
        val ok = historyStore.addContact(name, pk, npub, notes)
        if (ok) {
            loadContacts()
            toast(t("Contact ajouté"))
        } else {
            toast(t("Ajout impossible"))
        }
        return ok
    }

    fun deleteContact(pubkey: String) {
        historyStore.deleteContact(pubkey)
        loadContacts()
        toast(t("Contact supprimé"))
    }

    // ---- messages privés (NIP-17 / NIP-44, repli NIP-04) ----

    fun loadDmPeers() {
        scope.launch {
            val peers = withContext(Dispatchers.IO) { nostrStore.listDmPeers() }
            dmPeers.clear()
            dmPeers.addAll(peers)
        }
    }

    fun openDmWith(pubkey: String) {
        val pk = try {
            Bech32.pubhexFromAny(Bech32.findAddress(pubkey).ifEmpty { pubkey })
        } catch (_: Exception) {
            toast(t("Destinataire invalide"))
            return
        }
        dmSelectedPeer = pk
        openInternal(activeTabId, "pb://dm")
        loadDmMessages(pk)
    }

    fun selectDmPeer(peer: String?) {
        dmSelectedPeer = peer
        dmMessages.clear()
        if (peer != null) loadDmMessages(peer)
    }

    private fun loadDmMessages(peer: String) {
        scope.launch {
            val msgs = withContext(Dispatchers.IO) { nostrStore.listDms(peer) }
            if (dmSelectedPeer == peer) {
                dmMessages.clear()
                dmMessages.addAll(msgs)
            }
        }
    }

    fun syncDms() {
        if (dmLoading) return
        val ident = activeIdentityOrNull()
        if (ident == null) {
            dmStatus = t("Mode anonyme : choisissez un profil pour synchroniser vos messages.")
            return
        }
        val priv = identityStore.privateKeyHex(ident.id)
        if (priv == null) {
            dmStatus = t("Clé privée indisponible pour ce profil (lecture seule).")
            return
        }
        dmLoading = true
        dmStatus = t("Synchronisation…")
        scope.launch {
            try {
                val (status, labels, peers) = withContext(Dispatchers.IO) { syncDmsBlocking(ident, priv) }
                profileLabels.putAll(labels)
                dmStatus = status
                dmPeers.clear()
                dmPeers.addAll(peers)
                dmSelectedPeer?.let { p ->
                    val msgs = withContext(Dispatchers.IO) { nostrStore.listDms(p) }
                    if (dmSelectedPeer == p) {
                        dmMessages.clear()
                        dmMessages.addAll(msgs)
                    }
                }
            } catch (e: Exception) {
                dmStatus = t("Synchronisation impossible : {0}", e.message ?: t("erreur réseau"))
            } finally {
                dmLoading = false
            }
        }
    }

    private data class SyncDmResult(
        val status: String,
        val labels: Map<String, String>,
        val peers: List<DmPeer>,
    )

    private suspend fun syncDmsBlocking(ident: NostrIdentity, priv: String): SyncDmResult {
        val myPub = ident.pubkeyHex
        val filters = listOf(
            JSONObject().put("kinds", JSONArray().put(4)).put("#p", JSONArray().put(myPub)).put("limit", 100),
            JSONObject().put("kinds", JSONArray().put(4)).put("authors", JSONArray().put(myPub)).put("limit", 100),
            JSONObject().put("kinds", JSONArray().put(1059)).put("#p", JSONArray().put(myPub)).put("limit", 100),
        )
        val events = relayClient.query(nostrStore.enabledRelays(), filters, 10000)
        var stored = 0
        val peersSeen = LinkedHashSet<String>()
        for (ev in events) {
            try {
                when (ev.optInt("kind", 0)) {
                    4 -> {
                        val sender = ev.optString("pubkey", "").lowercase()
                        val pTags = NostrEvents.pTags(ev)
                        val peer = if (sender == myPub) (pTags.firstOrNull() ?: "") else sender
                        if (peer.length != 64) continue
                        val plain = if (sender == myPub) {
                            NostrCrypto.nip04Decrypt(priv, peer, ev.optString("content", ""))
                        } else {
                            NostrCrypto.nip04Decrypt(priv, sender, ev.optString("content", ""))
                        }
                        val direction = if (sender == myPub) "out" else "in"
                        if (nostrStore.cacheDm(ev.optString("id"), sender, peer, direction, ev.optLong("created_at", 0), plain, 4, true)) {
                            stored++
                        }
                        peersSeen.add(peer)
                    }
                    1059 -> {
                        val un = try {
                            Nip17.unwrap(ev, priv, myPub)
                        } catch (_: Exception) {
                            continue
                        }
                        if (un.peer.length != 64) continue
                        val direction = if (un.sender == myPub) "out" else "in"
                        val id = un.wrapId.ifEmpty { ev.optString("id") }
                        if (nostrStore.cacheDm(id, un.sender, un.peer, direction, un.createdAt, un.content, un.kind, true)) {
                            stored++
                        }
                        peersSeen.add(un.peer)
                    }
                }
            } catch (_: Exception) {
            }
        }
        val labels = ensureProfiles(peersSeen, 6000)
        for (peer in peersSeen) {
            val npub = try {
                Bech32.npubFromHex(peer)
            } catch (_: Exception) {
                ""
            }
            historyStore.upsertContactNostr(peer, npub = npub, source = "dm")
        }
        val peers = nostrStore.listDmPeers()
        return SyncDmResult(
            status = t("{0} événement(s) reçu(s), {1} nouveau(x) message(s)", events.size, stored),
            labels = labels,
            peers = peers,
        )
    }

    /** Envoie un message privé (NIP-17 par défaut, repli NIP-04). Renvoie true si l'envoi est lancé. */
    fun sendDm(peerInput: String, text: String): Boolean {
        val msg = text.trim()
        if (msg.isEmpty()) return false
        if (msg.length > 4000) {
            toast(t("Message trop long (4000 caractères max)"))
            return false
        }
        val peerPub = try {
            Bech32.pubhexFromAny(peerInput)
        } catch (_: Exception) {
            toast(t("Destinataire invalide (npub, nprofile ou clé hex)"))
            return false
        }
        val ident = activeIdentityOrNull() ?: run {
            toast(t("Mode anonyme : choisissez un profil pour envoyer"))
            return false
        }
        val priv = identityStore.privateKeyHex(ident.id) ?: run {
            toast(t("Clé privée indisponible (lecture seule)"))
            return false
        }
        if (dmSending) return false
        dmSending = true
        dmStatus = t("Envoi…")
        scope.launch {
            try {
                val (status, ok, labels) = withContext(Dispatchers.IO) { sendDmBlocking(ident, priv, peerPub, msg) }
                profileLabels.putAll(labels)
                dmStatus = status
                if (ok) {
                    dmSelectedPeer = peerPub
                    dmPeers.clear()
                    dmPeers.addAll(withContext(Dispatchers.IO) { nostrStore.listDmPeers() })
                    val msgs = withContext(Dispatchers.IO) { nostrStore.listDms(peerPub) }
                    dmMessages.clear()
                    dmMessages.addAll(msgs)
                    toast(t("Message envoyé"))
                } else {
                    toast(t("Envoi impossible"))
                }
            } catch (e: Exception) {
                dmStatus = t("Envoi impossible : {0}", e.message ?: t("erreur"))
                toast(t("Envoi impossible"))
            } finally {
                dmSending = false
            }
        }
        return true
    }

    private data class SendDmResult(val status: String, val ok: Boolean, val labels: Map<String, String>)

    private suspend fun sendDmBlocking(
        ident: NostrIdentity,
        priv: String,
        peerPub: String,
        text: String,
    ): SendDmResult {
        val myPub = ident.pubkeyHex
        val relays = nostrStore.enabledRelays()
        var mode = "NIP-17"
        var event: JSONObject? = null
        var results: List<NostrRelayClient.PublishResult> = emptyList()
        try {
            val wrap = Nip17.buildDm(priv, myPub, peerPub, text)
            val ev = NostrEvents.toJson(wrap)
            results = relayClient.publish(relays, ev, 9000)
            event = ev
            try {
                val copy = NostrEvents.toJson(Nip17.buildDmForSenderCopy(priv, myPub, peerPub, text))
                relayClient.publish(relays, copy, 6000)
            } catch (_: Exception) {
            }
        } catch (_: Exception) {
            mode = "NIP-04"
            try {
                val content = NostrCrypto.nip04Encrypt(priv, peerPub, text)
                val map = LinkedHashMap<String, Any?>()
                map["content"] = content
                map["tags"] = listOf(listOf("p", peerPub))
                map["kind"] = 4
                map["created_at"] = System.currentTimeMillis() / 1000
                val signed = NostrCrypto.signEvent(map, priv, myPub)
                val ev = NostrEvents.toJson(signed)
                results = relayClient.publish(relays, ev, 9000)
                event = ev
            } catch (e: Exception) {
                return SendDmResult(t("Envoi impossible : {0}", e.message ?: t("erreur")), false, emptyMap())
            }
        }
        val ok = results.any { it.ok }
        val nowSec = System.currentTimeMillis() / 1000
        val ev = event
        if (ev != null) {
            nostrStore.cacheDm(
                ev.optString("id"), myPub, peerPub, "out", nowSec, text, ev.optInt("kind", 0), ok,
            )
            val npub = try {
                Bech32.npubFromHex(peerPub)
            } catch (_: Exception) {
                ""
            }
            historyStore.upsertContactNostr(peerPub, npub = npub, source = "dm")
        }
        val okCount = results.count { it.ok }
        val status = if (ok) {
            t("Envoyé ({0}) sur {1}/{2} relais", mode, okCount, results.size)
        } else {
            t("Envoi refusé par les relais") + (results.firstOrNull { !it.ok }?.reason?.takeIf { it.isNotEmpty() }?.let { " : $it" } ?: "")
        }
        return SendDmResult(status, ok, emptyMap())
    }

    // ------------------------------------------------------- thèmes / favores

    fun selectTheme(themeId: String) {
        updateSettings(settings.copy(theme_id = themeId))
    }

    fun updateBookmark(oldUrl: String, title: String, url: String, folder: String) {
        if (refusedInPrivate()) return
        val updated = bookmarksStore.update(bookmarks, oldUrl, title, url, folder)
        setBookmarks(updated)
    }

    fun moveBookmark(url: String, direction: Int) {
        val updated = bookmarksStore.move(bookmarks, url, direction)
        setBookmarks(updated)
    }

    fun exportBookmarksJson(): String = bookmarksStore.exportJson(bookmarks)

    fun importBookmarksJson(text: String): Int {
        val (updated, count) = bookmarksStore.importJson(bookmarks, text)
        if (count > 0) {
            setBookmarks(updated)
            toast(t("{0} favori(s) importé(s)", count))
        } else {
            toast(t("Aucun favori importé (fichier JSON invalide ?)"))
        }
        return count
    }

    // ----------------------------------------------- listes de blocage (maj)

    fun blockListInfos(): List<BlockListInfo> {
        return BLOCKLIST_CATALOG.map { def ->
            val f = File(listFilesDir, "${def.id}.txt")
            val updated = if (f.exists()) {
                try {
                    SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(f.lastModified()))
                } catch (_: Exception) {
                    null
                }
            } else null
            BlockListInfo(
                id = def.id,
                title = def.title,
                description = def.description,
                url = def.url,
                builtin = def.builtin,
                enabled = settings.enabled_blocklists.contains(def.id),
                count = loadListDomains(def.id).size,
                updated = updated,
            )
        }
    }

    fun setBlockListEnabled(id: String, enabled: Boolean) {
        val current = settings.enabled_blocklists.toMutableList()
        if (enabled) {
            if (id !in current) current.add(id)
        } else {
            current.removeAll { it == id }
        }
        updateSettings(settings.copy(enabled_blocklists = current))
        blockListRefresh++
    }

    fun updateAllBlockLists() {
        if (blockListUpdating) return
        val defs = BLOCKLIST_CATALOG.filter { it.url != null && settings.enabled_blocklists.contains(it.id) }
        if (defs.isEmpty()) {
            toast(t("Aucune liste téléchargeable activée"))
            return
        }
        blockListUpdating = true
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                var ok = 0
                var fail = 0
                var lastError = ""
                for (def in defs) {
                    try {
                        downloadBlockList(def)
                        ok++
                    } catch (e: Exception) {
                        fail++
                        lastError = e.message ?: t("erreur")
                    }
                }
                Triple(ok, fail, lastError)
            }
            blockListUpdating = false
            refreshBlocker()
            blockListRefresh++
            val (ok, fail, err) = res
            toast(
                when {
                    fail == 0 -> t("{0} liste(s) mise(s) à jour", ok)
                    ok == 0 -> t("Mise à jour impossible : {0}", err)
                    else -> t("{0} liste(s) mise(s) à jour, {1} échec(s)", ok, fail)
                }
            )
        }
    }

    private fun downloadBlockList(def: BlockListDef) {
        val url = def.url ?: return
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20000
            readTimeout = 30000
            requestMethod = "GET"
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "PrivateBrowser/0.2-Android")
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) throw UpdateException("HTTP $code")
            val text = conn.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                val sb = StringBuilder()
                val buf = CharArray(8192)
                while (true) {
                    val n = reader.read(buf)
                    if (n < 0) break
                    sb.append(buf, 0, n)
                    if (sb.length > 12 * 1024 * 1024) throw UpdateException(t("Liste trop volumineuse"))
                }
                sb.toString()
            }
            val domains = Blocker.parseListText(text)
                .filter { '.' in it && it != "localhost" && !it.startsWith("localhost.") && it != "local" }
            if (domains.isEmpty()) throw UpdateException(t("liste vide"))
            val header = "# source: ${def.url}\n# updated: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())}\n"
            val target = File(listFilesDir, "${def.id}.txt")
            target.parentFile?.mkdirs()
            target.writeText(header + domains.joinToString("\n") + "\n", Charsets.UTF_8)
        } finally {
            conn.disconnect()
        }
    }

    // ------------------------------------------ pages de contenu : météo, radios, news

    private val weatherPrefsFile: File get() = File(paths.profileDir, "weather.json")
    private val radiosFile: File get() = File(paths.profileDir, "radios.json")
    private val feedsFile: File get() = File(paths.profileDir, "feeds.json")

    private fun loadWeatherPrefs() {
        try {
            if (weatherPrefsFile.exists()) {
                val o = JSONObject(weatherPrefsFile.readText(Charsets.UTF_8))
                weatherLat = if (o.has("latitude") && !o.isNull("latitude")) o.optDouble("latitude").takeUnless { it.isNaN() } else null
                weatherLon = if (o.has("longitude") && !o.isNull("longitude")) o.optDouble("longitude").takeUnless { it.isNaN() } else null
                val savedLabel = o.optString("label", "")
                if (savedLabel.isNotEmpty()) weatherCityLabel = savedLabel
                weatherSaved.clear()
                weatherSaved.addAll(Weather.parseSaved(o.optJSONArray("saved")))
                // Ancienne version sans liste : la ville affichée devient la première ville gardée.
                val lat = weatherLat
                val lon = weatherLon
                if (!o.has("saved") && lat != null && lon != null && savedLabel.isNotEmpty()) {
                    weatherSaved.add(GeoPlace(name = savedLabel, latitude = lat, longitude = lon))
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun saveWeatherPrefs(query: String, label: String, lat: Double, lon: Double) {
        try {
            val o = JSONObject()
                .put("query", query)
                .put("label", label)
                .put("latitude", lat)
                .put("longitude", lon)
                .put("resolved_query", query)
                .put("saved", Weather.savedToJson(weatherSaved))
            weatherPrefsFile.writeText(o.toString(2) + "\n", Charsets.UTF_8)
        } catch (_: Exception) {
        }
    }

    fun openWeather() {
        loadWeatherPrefs()
        if (weatherLat != null && weatherLon != null) refreshWeather()
    }

    fun searchWeather(query: String) {
        val q = query.trim()
        if (q.isEmpty()) return
        weatherPlaces.clear()
        weatherError = null
        scope.launch {
            weatherLoading = true
            try {
                val res = withContext(Dispatchers.IO) { Weather.geocode(q) }
                weatherPlaces.clear()
                weatherPlaces.addAll(res)
                if (res.isEmpty()) weatherError = t("Aucune ville trouvée pour « {0} ».", q)
            } catch (e: Exception) {
                weatherError = e.message ?: t("Recherche impossible")
            } finally {
                weatherLoading = false
            }
        }
    }

    fun chooseWeatherPlace(place: GeoPlace) {
        weatherLat = place.latitude
        weatherLon = place.longitude
        weatherCityLabel = place.label
        weatherPlaces.clear()
        weatherSnapshot = null // ne pas montrer la météo de l'ancienne ville sous le nouveau nom
        if (weatherSaved.none { Weather.samePlace(it, place) } && weatherSaved.size < Weather.MAX_SAVED) {
            weatherSaved.add(GeoPlace(name = place.label, latitude = place.latitude, longitude = place.longitude))
        }
        saveWeatherPrefs(place.name, place.label, place.latitude, place.longitude)
        refreshWeather(force = true)
    }

    fun isCurrentWeatherPlace(place: GeoPlace): Boolean {
        val lat = weatherLat ?: return false
        val lon = weatherLon ?: return false
        return Weather.samePlace(place, GeoPlace(name = "", latitude = lat, longitude = lon))
    }

    fun removeWeatherPlace(place: GeoPlace) {
        weatherSaved.removeAll { Weather.samePlace(it, place) }
        try {
            val o = if (weatherPrefsFile.exists()) JSONObject(weatherPrefsFile.readText(Charsets.UTF_8)) else JSONObject()
            o.put("saved", Weather.savedToJson(weatherSaved))
            weatherPrefsFile.writeText(o.toString(2) + "\n", Charsets.UTF_8)
        } catch (_: Exception) {
        }
    }

    fun refreshWeather(force: Boolean = false) {
        val lat = weatherLat ?: run {
            weatherError = t("Choisissez une ville.")
            return
        }
        val lon = weatherLon ?: return
        if (weatherLoading && !force) return
        weatherJob?.cancel()
        weatherLoading = true
        weatherError = null
        val label = weatherCityLabel
        weatherJob = scope.launch {
            try {
                val snap = withContext(Dispatchers.IO) { Weather.fetchSnapshot(lat, lon, label) }
                weatherSnapshot = snap
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                weatherError = e.message ?: t("Météo indisponible (Open-Meteo injoignable)")
            } finally {
                // Une demande remplacée par une autre ne doit pas éteindre « Chargement… ».
                if (weatherJob === coroutineContext[kotlinx.coroutines.Job]) weatherLoading = false
            }
        }
    }

    // ---- radios web (presets du bureau + radios personnelles) ----

    fun loadRadios() {
        val presets = RadiosCatalog.loadPresets(appContext)
        val stored = RadiosCatalog.loadStored(radiosFile)
        val favoriteUrls = stored.filter { it.favorite }.map { it.url }.toSet()
        val result = ArrayList<RadioStation>()
        for (p in presets) result.add(p.copy(favorite = p.url in favoriteUrls))
        for (s in stored) {
            if (result.none { it.url == s.url }) result.add(s.copy(custom = true, favorite = true))
        }
        result.sortWith(compareByDescending<RadioStation> { it.favorite }.thenBy { it.name.lowercase() })
        radios.clear()
        radios.addAll(result)
    }

    private fun persistRadios() {
        RadiosCatalog.saveStored(radiosFile, radios.filter { it.favorite || it.custom })
    }

    fun toggleRadioFavorite(station: RadioStation) {
        val idx = radios.indexOfFirst { it.url == station.url }
        if (idx < 0) return
        radios[idx] = radios[idx].copy(favorite = !radios[idx].favorite)
        persistRadios()
    }

    fun addCustomRadio(name: String, url: String): Boolean {
        val u = url.trim()
        if (!u.startsWith("http://") && !u.startsWith("https://")) {
            toast(t("Adresse de flux invalide (http:// ou https://)"))
            return false
        }
        if (radios.any { it.url == u }) {
            toast(t("Cette radio est déjà dans la liste"))
            return false
        }
        val label = name.trim().ifEmpty { u.substringAfter("://").substringBefore("/") }
        radios.add(0, RadioStation(label, u, "", favorite = true, custom = true))
        persistRadios()
        toast(t("Radio ajoutée"))
        return true
    }

    fun removeCustomRadio(url: String) {
        if (radioPlayingUrl == url) stopRadio()
        radios.removeAll { it.url == url && it.custom }
        persistRadios()
        toast(t("Radio retirée"))
    }

    fun toggleRadioPlay(station: RadioStation) {
        if (radioPlayingUrl == station.url) stopRadio() else playRadio(station)
    }

    fun playRadio(station: RadioStation) {
        tv.stop()
        music.stop()
        videos.stop()
        try {
            val player = exoPlayer ?: ExoPlayer.Builder(appContext).build().also { p ->
                exoPlayer = p
                p.addListener(object : Player.Listener {
                    override fun onPlaybackStateChanged(state: Int) {
                        when (state) {
                            Player.STATE_BUFFERING -> radioStatus = t("Mise en mémoire…")
                            Player.STATE_READY -> radioStatus = null
                            Player.STATE_ENDED -> stopRadio()
                        }
                    }

                    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                        audioPaused = !playWhenReady
                    }

                    override fun onPlayerError(error: PlaybackException) {
                        radioStatus = t("Lecture impossible : {0}", error.errorCodeName)
                        radioPlayingUrl = null
                        radioPlayingName = null
                    }
                })
            }
            player.setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
                true,
            )
            player.setMediaItem(MediaItem.fromUri(station.url))
            player.prepare()
            player.play()
            radioPlayingUrl = station.url
            radioPlayingName = station.name
            radioStatus = t("Mise en mémoire…")
        } catch (e: Exception) {
            radioStatus = t("Lecture impossible : {0}", e.message ?: t("erreur"))
            toast(radioStatus!!)
        }
    }

    /** Position et durée du son en cours, en millisecondes ; null pour un direct. */
    fun audioTime(): Pair<Long, Long>? = exoPlayer?.let { p ->
        if (p.isCurrentMediaItemLive || p.duration <= 0) null else p.currentPosition to p.duration
    }

    fun seekAudio(ms: Long) {
        val end = audioTime()?.second ?: return
        exoPlayer?.seekTo(ms.coerceIn(0, end))
    }

    fun toggleAudioPause() {
        exoPlayer?.let { if (it.playWhenReady) it.pause() else it.play() }
    }

    fun stopRadio() {
        try {
            exoPlayer?.stop()
            exoPlayer?.clearMediaItems()
        } catch (_: Exception) {
        }
        radioPlayingUrl = null
        radioPlayingName = null
        radioStatus = null
    }

    // ---- actualités RSS / Atom ----

    fun openNews() {
        if (newsCatalog.isEmpty()) newsCatalog.addAll(Feeds.loadCatalog(appContext))
        val defaults = Feeds.defaultFeeds(appContext)
        val list = Feeds.loadSubscribed(feedsFile, defaults)
        if (!feedsFile.exists()) Feeds.saveSubscribed(feedsFile, list)
        newsFeeds.clear()
        newsFeeds.addAll(list)
        refreshNews()
    }

    fun refreshNews() {
        if (newsLoading) return
        if (newsFeeds.isEmpty()) {
            newsStatus = t("Aucun flux RSS abonné.")
            return
        }
        newsLoading = true
        newsStatus = t("Chargement des flux…")
        val feeds = newsFeeds.toList()
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                val out = ArrayList<NewsArticle>()
                var errors = 0
                for (f in feeds) {
                    try {
                        for ((t, u) in Feeds.fetchFeed(f.url, 8)) {
                            out.add(NewsArticle(t, u, f.name.ifBlank { f.url }))
                        }
                    } catch (_: Exception) {
                        errors++
                    }
                }
                out to errors
            }
            newsArticles.clear()
            newsArticles.addAll(res.first)
            newsLoading = false
            newsStatus = when {
                res.first.isEmpty() -> t("Aucun article reçu ({0} flux en échec)", res.second)
                res.second > 0 -> t("{0} article(s) — {1} flux injoignable(s)", res.first.size, res.second)
                else -> t("{0} article(s) depuis {1} flux", res.first.size, feeds.size)
            }
        }
    }

    fun addNewsFeed(name: String, url: String): Boolean {
        val u = url.trim()
        if (!u.startsWith("http://") && !u.startsWith("https://")) {
            toast(t("Adresse de flux invalide (http:// ou https://)"))
            return false
        }
        if (newsFeeds.any { it.url.equals(u, true) }) {
            toast(t("Flux déjà abonné"))
            return false
        }
        newsFeeds.add(FeedSource(name.trim().ifEmpty { u }, u))
        Feeds.saveSubscribed(feedsFile, newsFeeds)
        toast(t("Flux ajouté"))
        refreshNews()
        return true
    }

    fun removeNewsFeed(url: String) {
        val defaults = Feeds.defaultFeeds(appContext)
        val remaining = newsFeeds.filterNot { it.url == url }
        newsFeeds.clear()
        newsFeeds.addAll(remaining.ifEmpty { defaults })
        Feeds.saveSubscribed(feedsFile, newsFeeds)
        refreshNews()
    }

    // ------------------------------------------------------------- DNS privé

    fun privateDnsState(): PrivateDnsState {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return PrivateDnsState(false, false, null)
        return try {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val network = cm.activeNetwork ?: return PrivateDnsState(true, false, null)
            val lp = cm.getLinkProperties(network) ?: return PrivateDnsState(true, false, null)
            PrivateDnsState(true, lp.isPrivateDnsActive, lp.privateDnsServerName)
        } catch (_: Exception) {
            PrivateDnsState(true, false, null)
        }
    }

    fun openNetworkSettings() {
        try {
            activity.startActivity(Intent(AndroidSettings.ACTION_WIRELESS_SETTINGS))
        } catch (_: Exception) {
            try {
                activity.startActivity(Intent(AndroidSettings.ACTION_SETTINGS))
            } catch (_: Exception) {
                toast(t("Réglages réseau indisponibles"))
            }
        }
    }

    // ------------------------------------------------------------ mises à jour

    private fun currentVersionInfo(): Pair<Int, String> {
        return try {
            val pi = appContext.packageManager.getPackageInfo(appContext.packageName, 0)
            @Suppress("DEPRECATION")
            val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) pi.longVersionCode.toInt() else pi.versionCode
            code to (pi.versionName ?: "0")
        } catch (_: Exception) {
            0 to "0"
        }
    }

    fun currentVersionName(): String = currentVersionInfo().second

    private fun loadUpdateState() {
        try {
            if (!updateStateFile.exists()) return
            val o = JSONObject(updateStateFile.readText(Charsets.UTF_8))
            lastUpdateCheckAt = o.optLong("last_check", 0)
            val latest = UpdateInfo.fromJson(o.optJSONObject("latest")) ?: return
            val (code, name) = currentVersionInfo()
            if (UpdateManifest.isNewer(latest, code, name)) updateInfo = latest
        } catch (_: Exception) {
        }
    }

    private fun saveUpdateState(info: UpdateInfo) {
        try {
            val o = JSONObject()
                .put("last_check", System.currentTimeMillis() / 1000)
                .put("latest", info.toJson())
            updateStateFile.writeText(o.toString(2) + "\n", Charsets.UTF_8)
        } catch (_: Exception) {
        }
    }

    private fun autoUpdateCheckIfNeeded() {
        if (onboardingVisible) return
        when (settings.update_check) {
            "off" -> Unit
            "ask" -> if (!updateAskShown) {
                updateAskShown = true
                updateAskVisible = true
            }
            "on" -> {
                val now = System.currentTimeMillis() / 1000
                if (lastUpdateCheckAt <= 0 || now - lastUpdateCheckAt >= UpdateManifest.CHECK_INTERVAL_SECONDS) {
                    checkForUpdates(force = false, userInitiated = false)
                }
            }
        }
    }

    fun answerUpdateAsk(accept: Boolean) {
        updateAskVisible = false
        if (accept) {
            updateSettings(settings.copy(update_check = "on"))
            checkForUpdates(force = true, userInitiated = true)
        } else {
            updateSettings(settings.copy(update_check = "off"))
        }
    }

    fun setUpdateCheckMode(mode: String) {
        if (mode !in setOf("ask", "on", "off")) return
        updateSettings(settings.copy(update_check = mode))
        if (mode == "on") checkForUpdates(force = false, userInitiated = false)
    }

    /** Reporte la demande de soutien de l'accueil. */
    fun postponeSupport(seconds: Long) {
        updateSettings(settings.copy(support_next = System.currentTimeMillis() / 1000 + seconds))
    }

    fun dismissUpdateAvailable(openPage: Boolean) {
        updateAvailableVisible = false
        val info = updateInfo ?: return
        if (settings.update_dismissed != info.version) {
            updateSettings(settings.copy(update_dismissed = info.version))
        }
        if (openPage) openInternal(activeTabId, "pb://update")
    }

    fun checkForUpdates(force: Boolean = false, userInitiated: Boolean = false) {
        if (updateChecking) return
        if (!force && settings.update_check == "off" && !userInitiated) return
        val now = System.currentTimeMillis() / 1000
        if (!force && lastUpdateCheckAt > 0 && now - lastUpdateCheckAt < UpdateManifest.CHECK_INTERVAL_SECONDS) return
        updateChecking = true
        updateError = null
        scope.launch {
            val result = withContext(Dispatchers.IO) { fetchAndVerifyManifest() }
            updateChecking = false
            lastUpdateCheckAt = System.currentTimeMillis() / 1000
            result.onSuccess { info ->
                saveUpdateState(info)
                val (code, name) = currentVersionInfo()
                if (UpdateManifest.isNewer(info, code, name)) {
                    updateInfo = info
                    if (!userInitiated && settings.update_check == "on" && settings.update_dismissed != info.version) {
                        updateAvailableVisible = true
                    }
                    if (userInitiated) toast(t("Mise à jour disponible : {0}", info.version))
                } else {
                    updateInfo = null
                    if (userInitiated) toast(t("Private Browser est à jour ({0})", name))
                }
            }.onFailure { e ->
                updateError = e.message ?: t("Vérification impossible")
                if (userInitiated) toast(updateError!!)
            }
        }
    }

    private fun fetchAndVerifyManifest(): Result<UpdateInfo> {
        return try {
            val conn = (URL(UpdateManifest.MANIFEST_URL).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15000
                readTimeout = 15000
                requestMethod = "GET"
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", UpdateManifest.USER_AGENT)
            }
            try {
                val code = conn.responseCode
                if (code !in 200..299) throw UpdateException(t("Le serveur de mise à jour a répondu {0}.", code))
                val bytes = conn.inputStream.use { input ->
                    val out = ByteArrayOutputStream()
                    val buf = ByteArray(8192)
                    var total = 0
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        total += n
                        if (total > UpdateManifest.MAX_MANIFEST) throw UpdateException(t("Fichier de mise à jour trop volumineux."))
                        out.write(buf, 0, n)
                    }
                    out.toByteArray()
                }
                Result.success(UpdateManifest.verifyManifest(bytes))
            } finally {
                conn.disconnect()
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun downloadAndInstallUpdate() {
        val info = updateInfo ?: return
        val fileInfo = info.apk ?: run {
            toast(t("Aucun APK dans la mise à jour"))
            return
        }
        if (updateDownloadProgress != null) return
        updateDownloadProgress = 0
        scope.launch {
            val file = withContext(Dispatchers.IO) { downloadApk(info, fileInfo) }
            updateDownloadProgress = null
            if (file != null) installApk(file)
        }
    }

    private fun downloadApk(info: UpdateInfo, f: UpdateFileInfo): File? {
        val dir = File(appContext.filesDir, "updates").apply { mkdirs() }
        val target = File(dir, "private-browser-${info.version}.apk")
        val tmp = File(dir, "download.tmp")
        try {
            val conn = (URL(f.url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15000
                readTimeout = 30000
                requestMethod = "GET"
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", UpdateManifest.USER_AGENT)
            }
            try {
                val code = conn.responseCode
                if (code !in 200..299) {
                    toastMain(t("Téléchargement impossible (HTTP {0})", code))
                    return null
                }
                val total = conn.contentLengthLong.takeIf { it > 0 } ?: f.size
                if (total > UpdateManifest.MAX_FILE) {
                    toastMain(t("Fichier de mise à jour trop volumineux"))
                    return null
                }
                val md = MessageDigest.getInstance("SHA-256")
                var read = 0L
                var lastPct = -1
                conn.inputStream.use { input ->
                    tmp.outputStream().use { out ->
                        val buf = ByteArray(16384)
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            read += n
                            if (read > UpdateManifest.MAX_FILE) throw UpdateException(t("Fichier trop volumineux"))
                            md.update(buf, 0, n)
                            out.write(buf, 0, n)
                            if (total > 0) {
                                val pct = ((read * 100) / total).toInt().coerceIn(0, 100)
                                if (pct != lastPct) {
                                    lastPct = pct
                                    mainHandler.post { updateDownloadProgress = pct }
                                }
                            }
                        }
                    }
                }
                val sha = md.digest().joinToString("") { "%02x".format(it) }
                if (f.size > 0 && read != f.size) {
                    tmp.delete()
                    toastMain(t("Taille du fichier incorrecte : téléchargement refusé"))
                    return null
                }
                if (sha != f.sha256.lowercase()) {
                    tmp.delete()
                    toastMain(t("Somme SHA-256 incorrecte : fichier refusé"))
                    return null
                }
                if (target.exists()) target.delete()
                if (!tmp.renameTo(target)) {
                    tmp.copyTo(target, overwrite = true)
                    tmp.delete()
                }
                return target
            } finally {
                conn.disconnect()
            }
        } catch (e: Exception) {
            tmp.delete()
            toastMain(t("Téléchargement impossible : {0}", e.message ?: t("erreur")))
            return null
        }
    }

    private fun toastMain(msg: String) {
        mainHandler.post { toast(msg) }
    }

    private fun installApk(file: File) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !appContext.packageManager.canRequestPackageInstalls()) {
                pendingInstallAfterPermission = true
                toast(t("Autorisez l'installation depuis Private Browser, puis revenez sur Mises à jour"))
                activity.startActivity(
                    Intent(AndroidSettings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${appContext.packageName}"))
                )
                return
            }
            val uri = FileProvider.getUriForFile(appContext, appContext.packageName + ".updates", file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            activity.startActivity(intent)
            toast(t("Confirmez l'installation de la mise à jour"))
        } catch (e: Exception) {
            toast(t("Installation impossible : {0}", e.message ?: t("erreur")))
        }
    }

    // ------------------------------------------------------------------ zaps

    fun setActiveLud16(lud16: String): Boolean {
        val ident = activeIdentityOrNull() ?: return false
        val value = lud16.trim()
        if (value.isNotEmpty()) {
            val parts = value.split("@")
            if (parts.size != 2 || parts[0].isBlank() || !parts[1].contains(".")) {
                toast(t("Adresse Lightning invalide (format nom@domaine)"))
                return false
            }
        }
        identityStore.setLud16(ident.id, value)
        refreshIdentities()
        toast(if (value.isEmpty()) t("Adresse Lightning effacée") else t("Adresse Lightning enregistrée"))
        return true
    }

    fun prepareZap(lud16: String, amountSats: Int, comment: String) {
        if (zapWorking) return
        zapResult = null
        zapError = null
        val ident = activeIdentityOrNull()
        if (ident == null) {
            zapError = t("Mode anonyme : aucun profil Nostr. Choisissez un profil pour signer le zap.")
            return
        }
        val priv = identityStore.privateKeyHex(ident.id)
        if (priv == null) {
            zapError = t("Clé privée indisponible pour ce profil (lecture seule).")
            return
        }
        if (amountSats <= 0) {
            zapError = t("Montant invalide.")
            return
        }
        zapWorking = true
        scope.launch {
            try {
                val res = withContext(Dispatchers.IO) {
                    Zaps.prepareZap(lud16, priv, ident.pubkeyHex, amountSats, comment)
                }
                zapResult = res
                zapError = null
            } catch (e: Exception) {
                zapError = e.message ?: t("Zap impossible")
                zapResult = null
            } finally {
                zapWorking = false
            }
        }
    }

    fun clearZap() {
        zapResult = null
        zapError = null
    }

    fun openLightningUri(invoice: String) {
        try {
            activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("lightning:$invoice")))
        } catch (_: Exception) {
            toast(t("Aucun portefeuille Lightning installé — scannez le QR"))
        }
    }

    // ---------------------------------------------------------------- réglages

    fun updateSettings(newSettings: BrowserSettings) {
        settings = newSettings
        I18n.choice = newSettings.language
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
                        toast(t("Private Browser est déjà le navigateur par défaut"))
                    } else {
                        activity.startActivity(rm.createRequestRoleIntent(android.app.role.RoleManager.ROLE_BROWSER))
                    }
                } else {
                    toast(t("Rôle de navigateur indisponible sur cet appareil"))
                }
            } else {
                activity.startActivity(
                    Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + activity.packageName))
                )
            }
        } catch (e: Exception) {
            toast(t("Réglage indisponible : {0}", e.message))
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
        scope.launch {
            delay(1000)
            autoUpdateCheckIfNeeded()
        }
    }

    fun createIdentity(name: String): Boolean {
        return try {
            val ident = identityStore.createIdentity(name)
            refreshIdentities()
            onProfileChanged()
            toast(t("Identité créée ({0})", shortNpub(ident.npub)))
            true
        } catch (e: Exception) {
            toast(t("Création impossible : {0}", e.message ?: t("erreur")))
            false
        }
    }

    fun importIdentity(value: String, name: String): Boolean {
        return try {
            val ident = identityStore.importIdentity(value, name)
            refreshIdentities()
            onProfileChanged()
            toast(t("Identité importée ({0})", shortNpub(ident.npub)))
            true
        } catch (e: Exception) {
            toast(t("Import impossible : {0}", e.message ?: t("clé invalide")))
            false
        }
    }

    fun setActiveIdentity(id: String) {
        identityStore.setActive(id)
        refreshIdentities()
        onProfileChanged()
        val label = activeIdentityOrNull()?.label ?: t("Anonyme")
        toast(t("Profil Nostr : {0}", label))
    }

    /** Mode anonyme : aucun profil utilisé, aucune clé exposée (active_id = "anon"). */
    fun setAnonymousProfile() {
        identityStore.setAnonymous()
        refreshIdentities()
        onProfileChanged()
        toast(t("Mode anonyme : aucune clé exposée"))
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
        toast(t("Autorisation retirée pour {0}", site))
    }

    // ---------------------------------------- partage, impression, MHTML, Blossom

    fun consumeFeedDraftPrefill(): String? {
        val v = feedDraftPrefill
        feedDraftPrefill = null
        return v
    }

    fun shareCurrentPage() {
        val tab = activeTab() ?: return
        if (tab.internal != null) return
        val url = tab.url
        val title = tab.title.takeIf { it.isNotBlank() && it != url } ?: ""
        val text = if (title.isNotEmpty()) "$title\n$url" else url
        try {
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, title)
                putExtra(Intent.EXTRA_TEXT, text)
            }
            activity.startActivity(Intent.createChooser(send, t("Partager la page")))
        } catch (_: Exception) {
            toast(t("Partage indisponible"))
        }
    }

    fun copyCurrentLink() {
        val tab = activeTab() ?: return
        if (tab.internal != null) return
        copyToClipboard(t("Lien"), tab.url)
    }

    fun shareCurrentPageOnNostr() {
        val tab = activeTab() ?: return
        if (tab.internal != null) return
        val url = tab.url
        val title = tab.title.takeIf { it.isNotBlank() && it != url } ?: ""
        feedDraftPrefill = if (title.isNotEmpty()) "$title\n$url" else url
        openInternal(activeTabId, "pb://feed")
    }

    /** Ouvre la boîte d'impression Android (qui propose aussi « Enregistrer au format PDF »). */
    fun printCurrentPage() {
        val tab = activeTab() ?: return
        if (tab.internal != null) return
        val wv = webViews[tab.id] ?: return
        try {
            val pm = activity.getSystemService(Context.PRINT_SERVICE) as PrintManager
            val job = (wv.title?.takeIf { it.isNotBlank() } ?: tab.title.ifBlank { "page" }).take(60)
            pm.print(job, wv.createPrintDocumentAdapter(job), PrintAttributes.Builder().build())
        } catch (e: Exception) {
            toast(t("Impression indisponible : {0}", e.message ?: t("erreur")))
        }
    }

    /** Page affichée pour « Enregistrer » ; null sur une page pb://. */
    fun say(m: String) = toast(m)

    /** Cherche une image, une vidéo ou un lien sous le doigt ; found : ce qu'il faut faire s'il y en a. */
    private fun probePress(wv: WebView, fx: Float, fy: Float, found: () -> Unit) {
        val js = "(function(){var v=window.visualViewport||{width:innerWidth,height:innerHeight,offsetLeft:0,offsetTop:0},x=$fx*v.width+v.offsetLeft,y=$fy*v.height+v.offsetTop," +
            "l=document.elementsFromPoint(x,y),V=0,I='',A='';l.forEach(function(e){if(e.shadowRoot)e.shadowRoot.elementsFromPoint(x,y).forEach(function(z){l.push(z)})});" +
            "l.forEach(function(e){if(e.tagName==='VIDEO'||(e.hasAttribute&&(e.hasAttribute('data-video-id')||e.getAttribute('data-testid')==='videoPlayer')))V=1;" +
            "if(!I&&e.tagName==='IMG'&&e.getBoundingClientRect().width>=48){var b=e.currentSrc||e.src,m=0;(e.srcset||'').split(/,\\s+/).forEach(function(s){var p=s.trim().split(/\\s+/),n=parseFloat(p[1])||0;if(n>m){m=n;b=p[0]}});I=new URL(b,location.href).href}" +
            "var a=e.closest&&e.closest('a[href]');if(!A&&a&&/^https?:/.test(a.href))A=a.href});" +
            "if(!I)l.some(function(e){var m=(getComputedStyle(e).backgroundImage||'').match(/url\\([\"']?(https:[^\"')]+)/);if(m&&e.getBoundingClientRect().width>=100&&e.getBoundingClientRect().width<=innerWidth*1.1&&e!==document.body)I=m[1];return I});" +
            "return JSON.stringify({x:Math.round(x),y:Math.round(y),v:V,i:/^https:/.test(I)?I:'',a:A})})()"
        wv.evaluateJavascript(js) { r ->
            val d = try { JSONObject(JSONArray("[$r]").getString(0)) } catch (_: Exception) { return@evaluateJavascript }
            val p = PressTarget(d.optInt("x"), d.optInt("y"), d.optInt("v") == 1, d.optString("i"), d.optString("a"), save.isPost(wv.url ?: "") && (d.optInt("v") == 1 || d.optString("i").isNotEmpty()))
            if (p.video || p.image.isNotEmpty() || p.link.isNotEmpty()) { found(); press = p }
        }
    }

    /** Détecté ici et non par la page : beaucoup de réseaux sociaux bloquent leur propre menu d'appui long. */
    private fun watchPress(wv: WebView) {
        var taken = false
        val g = android.view.GestureDetector(activity, object : android.view.GestureDetector.SimpleOnGestureListener() {
            override fun onLongPress(e: android.view.MotionEvent) {
                if (wv.width > 0 && wv.height > 0) probePress(wv, e.x / wv.width, e.y / wv.height) {
                    taken = true
                    wv.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
                }
            }
        })
        @SuppressLint("ClickableViewAccessibility")
        fun listen() = wv.setOnTouchListener { _, e ->
            if (e.actionMasked == android.view.MotionEvent.ACTION_DOWN) taken = false
            g.onTouchEvent(e)
            if (taken) e.action = android.view.MotionEvent.ACTION_CANCEL         // le site ne reçoit pas de clic
            false
        }
        listen()
    }

    private suspend fun pageSnapshot(whole: Boolean, at: PressTarget?): PageSnapshot? {
        val tab = activeTab() ?: return null
        val wv = webViews[tab.id]
        if (tab.internal != null || wv == null) return null
        suspend fun js(code: String): String = suspendCancellableCoroutine { c ->
            wv.evaluateJavascript(code) { r -> if (c.isActive) c.resume(try { JSONArray("[$r]").optString(0) } catch (_: Exception) { "" }) }
        }
        val grab = js(if (at == null) save.grabScript else save.grabScript.replaceFirst("P=null;", "P=[${at.x},${at.y}];"))
        val article = js("(function(){var s=String(getSelection()||'').trim();if(s)return s;var e=document.querySelector('article')||document.querySelector('main,[role=main]')||document.body;return e?e.innerText:''})()")
        val file: File? = if (!whole) null else suspendCancellableCoroutine<File?> { c ->
            val to = File(appContext.cacheDir, "page-snapshot.mhtml")
            to.delete()
            wv.saveWebArchive(to.absolutePath, false) { if (c.isActive) c.resume(to.takeIf { it.length() > 0 }) }
        }
        return PageSnapshot(wv.url ?: tab.url, wv.title?.takeIf { it.isNotBlank() } ?: tab.title, tab.isPrivate, grab, article, file)
    }

    private fun prepareDmImage(uri: Uri): ByteArray? {
        return try {
            val resolver = appContext.contentResolver
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            val maxSrc = maxOf(bounds.outWidth, bounds.outHeight)
            while (maxSrc / sample > 600) sample *= 2
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            val bmp = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) } ?: return null
            val maxDim = 300
            val scale = minOf(1f, maxDim.toFloat() / maxOf(bmp.width, bmp.height))
            val outBmp = if (scale < 1f && bmp.width > 0 && bmp.height > 0) {
                Bitmap.createScaledBitmap(
                    bmp,
                    (bmp.width * scale).toInt().coerceAtLeast(1),
                    (bmp.height * scale).toInt().coerceAtLeast(1),
                    true,
                )
            } else bmp
            val bos = ByteArrayOutputStream()
            outBmp.compress(Bitmap.CompressFormat.PNG, 100, bos)
            bos.toByteArray()
        } catch (_: Exception) {
            null
        }
    }

    private data class ImageDmOutcome(val status: String, val ok: Boolean, val labels: Map<String, String>)

    /**
     * Envoie une image réduite (max 300 px, PNG) sur Blossom (auth NIP-24242 avec la clé du
     * profil actif) puis envoie un message privé contenant le lien Blossom (+ légende éventuelle).
     */
    fun attachImageToDm(peerInput: String, imageUri: Uri, caption: String): Boolean {
        if (dmSending) return false
        val peerPub = try {
            Bech32.pubhexFromAny(peerInput)
        } catch (_: Exception) {
            toast(t("Destinataire invalide"))
            return false
        }
        val ident = activeIdentityOrNull() ?: run {
            toast(t("Mode anonyme : choisissez un profil pour envoyer"))
            return false
        }
        val priv = identityStore.privateKeyHex(ident.id) ?: run {
            toast(t("Clé privée indisponible (lecture seule)"))
            return false
        }
        dmSending = true
        dmStatus = t("Préparation de l'image…")
        scope.launch {
            try {
                val outcome = withContext(Dispatchers.IO) {
                    val bytes = prepareDmImage(imageUri)
                        ?: return@withContext ImageDmOutcome(t("Image illisible ou format non supporté"), false, emptyMap())
                    val up = Blossom.upload(
                        settings.blossom_server_url, bytes, "private-browser-dm.png", "image/png",
                        priv, ident.pubkeyHex,
                    )
                    if (!up.ok) {
                        return@withContext ImageDmOutcome("Blossom : ${up.message}", false, emptyMap())
                    }
                    val msg = caption.trim().let { if (it.isEmpty()) up.url else it + "\n\n" + up.url }
                    val res = sendDmBlocking(ident, priv, peerPub, msg)
                    ImageDmOutcome(
                        if (res.ok) t("Image envoyée (Blossom) — {0}", res.status) else t("Image sur Blossom mais {0}", res.status),
                        res.ok,
                        res.labels,
                    )
                }
                profileLabels.putAll(outcome.labels)
                dmStatus = outcome.status
                if (outcome.ok) {
                    dmSelectedPeer = peerPub
                    dmPeers.clear()
                    dmPeers.addAll(withContext(Dispatchers.IO) { nostrStore.listDmPeers() })
                    val msgs = withContext(Dispatchers.IO) { nostrStore.listDms(peerPub) }
                    dmMessages.clear()
                    dmMessages.addAll(msgs)
                    toast(t("Image envoyée"))
                } else {
                    toast(outcome.status.take(140))
                }
            } catch (e: Exception) {
                dmStatus = t("Envoi de l'image impossible : {0}", e.message ?: t("erreur"))
                toast(t("Envoi de l'image impossible"))
            } finally {
                dmSending = false
            }
        }
        return true
    }

    // -------------------------------------------------- écrire à ProAppli

    fun openFeedback() {
        feedbackVisible = true
    }

    fun closeFeedback() {
        feedbackVisible = false
    }

    fun feedbackDiagnostics(): String {
        val (code, name) = currentVersionInfo()
        val tab = activeTab()
        val page = tab?.url?.takeIf { it.isNotBlank() } ?: "—"
        return "Private Browser Android $name (code $code)\n" +
            "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})\n" +
            "Appareil : ${Build.MANUFACTURER} ${Build.MODEL}\n" +
            "Page : $page"
    }

    /** Ouvre l'application de messagerie avec un e-mail prérempli vers contact@proappli.com. */
    fun sendFeedback(kind: String, message: String, includeDiagnostics: Boolean): Boolean {
        val parts = ArrayList<String>()
        parts.add(message.trim())
        if (includeDiagnostics) {
            parts.add("---- Informations techniques ----\n" + feedbackDiagnostics())
        }
        parts.add(t("— Envoyé depuis Private Browser Android"))
        val body = parts.joinToString("\n\n")
        val subject = "[Private Browser Android] $kind"
        return try {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_EMAIL, arrayOf(FEEDBACK_EMAIL))
                putExtra(Intent.EXTRA_SUBJECT, subject)
                putExtra(Intent.EXTRA_TEXT, body)
            }
            activity.startActivity(Intent.createChooser(intent, t("Envoyer le message à ProAppli")))
            true
        } catch (_: Exception) {
            try {
                copyToClipboard(t("Adresse ProAppli"), FEEDBACK_EMAIL)
            } catch (_: Exception) {
            }
            toast(t("Aucune application e-mail : adresse {0} copiée", FEEDBACK_EMAIL))
            false
        }
    }

    fun openFeedbackGithub() {
        closeFeedback()
        navigate(activeTabId, "https://github.com/netvincennes/proappli_browser_android/issues")
    }

    fun copyToClipboard(label: String, text: String) {
        try {
            val cm = activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText(label, text))
            toast(t("Copié"))
        } catch (_: Exception) {
            toast(t("Copie impossible"))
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
            scope.launch { handleBridgeMessage(tabId, msg) }
        }
    }

    private suspend fun handleBridgeMessage(tabId: Long, msg: String) {
        val t = try {
            JSONObject(msg).optString("t", "")
        } catch (_: Exception) {
            ""
        }
        if (t == "query" || t == "save") {
            handlePasswordBridge(tabId, msg)
            return
        }
        handleNostrBridge(tabId, msg)
    }

    // ------------------------------------------------------ mots de passe : page

    private fun ensurePasswordsLoaded() {
        if (!passwordStoreLoaded) {
            passwordStore.load()
            passwordStoreLoaded = true
        }
    }

    fun refreshPasswords() {
        ensurePasswordsLoaded()
        passwordError = passwordStore.lastError
        passwordLogins.clear()
        passwordLogins.addAll(passwordStore.search())
    }

    fun togglePasswordsEnabled() {
        updateSettings(settings.copy(passwords_enabled = !settings.passwords_enabled))
        toast(if (settings.passwords_enabled) t("Enregistrement et remplissage activés") else t("Enregistrement et remplissage désactivés"))
    }

    fun addPasswordManually(url: String, username: String, password: String): Boolean {
        val o = PasswordStore.originOf(url)
        if (o.isEmpty()) {
            toast(t("Adresse de site invalide (http:// ou https://)"))
            return false
        }
        if (password.isEmpty()) {
            toast(t("Mot de passe vide"))
            return false
        }
        ensurePasswordsLoaded()
        passwordStore.upsert(o, username.trim(), password, title = o.substringAfter("://").substringBefore("/"))
        passwordStore.save()
        refreshPasswords()
        toast(t("Identifiant enregistré"))
        return true
    }

    fun deletePassword(guid: String) {
        ensurePasswordsLoaded()
        passwordStore.delete(guid)
        passwordStore.save()
        refreshPasswords()
        toast(t("Identifiant supprimé"))
    }

    fun deleteAllPasswords() {
        ensurePasswordsLoaded()
        passwordStore.deleteAll()
        passwordStore.save()
        refreshPasswords()
        toast(t("Mots de passe supprimés"))
    }

    fun copyPasswordUsername(guid: String) {
        ensurePasswordsLoaded()
        val x = passwordStore.get(guid) ?: return
        copyToClipboard(t("Identifiant"), x.username)
    }

    fun copyPasswordValue(guid: String) {
        ensurePasswordsLoaded()
        val x = passwordStore.get(guid) ?: return
        copyToClipboard(t("Mot de passe"), x.password)
        passwordStore.markUsed(guid)
        passwordStore.save()
    }

    fun importPasswordsCsv(text: String): ImportResult? {
        return try {
            ensurePasswordsLoaded()
            val res = passwordStore.importCsvText(text)
            passwordStore.save()
            refreshPasswords()
            toast(res.summaryFr())
            res
        } catch (e: Exception) {
            toast(t("Import impossible : {0}", e.message ?: t("CSV invalide")))
            null
        }
    }

    fun exportPasswordsCsv(format: String): String {
        ensurePasswordsLoaded()
        return passwordStore.exportCsvText(format)
    }

    fun neverSavedOrigins(): List<String> {
        ensurePasswordsLoaded()
        return passwordStore.neverSave.sorted()
    }

    fun removeNeverSaved(origin: String) {
        ensurePasswordsLoaded()
        passwordStore.removeNever(origin)
        passwordStore.save()
        refreshPasswords()
    }

    // ---- pont mots de passe (injecté dans les pages) ----

    private fun passwordPageAllowed(url: String): Boolean {
        val o = PasswordStore.originOf(url)
        return o.startsWith("https://") || o.startsWith("http://localhost") || o.startsWith("http://127.0.0.1")
    }

    private fun handlePasswordBridge(tabId: Long, msg: String) {
        try {
            val tab = tabs.firstOrNull { it.id == tabId } ?: return
            if (tab.internal != null) return
            val url = tab.url
            if (!passwordPageAllowed(url)) return
            ensurePasswordsLoaded()
            val origin = PasswordStore.originOf(url)
            if (origin.isEmpty() || !settings.passwords_enabled || passwordStore.isNever(origin)) return
            val req = JSONObject(msg)
            val wv = webViews[tabId] ?: return
            when (req.optString("t")) {
                "query" -> {
                    val rows = passwordStore.forOrigin(origin)
                    if (rows.isEmpty()) return
                    val arr = JSONArray()
                    for (x in rows) arr.put(JSONObject().put("u", x.username).put("p", x.password))
                    val js = "window.__pbPwFill && window.__pbPwFill(${JSONObject.quote(origin)}, $arr);"
                    mainHandler.post { wv.evaluateJavascript(js, null) }
                }
                "save" -> {
                    if (passwordPrompt != null) return
                    val p = req.optString("p", "")
                    if (p.isEmpty()) return
                    var u = req.optString("u", "").trim()
                    val old = req.optString("o", "")
                    if (u.isEmpty()) {
                        val rows = passwordStore.forOrigin(origin)
                        var match = if (old.isNotEmpty()) rows.filter { it.password == p || it.password == old } else rows.filter { it.password == p }
                        if (match.isEmpty() && old.isNotEmpty() && rows.size == 1) match = rows
                        u = match.firstOrNull()?.username ?: ""
                    }
                    val existing = passwordStore.forOrigin(origin).firstOrNull { it.username == u }
                    if (existing != null && existing.password == p) {
                        passwordStore.markUsed(existing.guid)
                        passwordStore.save()
                        return
                    }
                    passwordPrompt = PasswordPrompt(
                        origin = origin,
                        host = origin.substringAfter("://"),
                        username = u,
                        formAction = req.optString("a", ""),
                        password = p,
                        isUpdate = existing != null,
                    )
                }
            }
        } catch (_: Exception) {
        }
    }

    fun answerPasswordPrompt(save: Boolean, never: Boolean = false) {
        val prompt = passwordPrompt ?: return
        passwordPrompt = null
        ensurePasswordsLoaded()
        if (never) {
            passwordStore.addNever(prompt.origin)
            passwordStore.save()
            toast(t("Site ajouté aux sites jamais enregistrés"))
            return
        }
        if (!save) return
        passwordStore.upsert(
            prompt.origin, prompt.username.trim(), prompt.password,
            formAction = prompt.formAction, title = prompt.host,
        )
        passwordStore.save()
        refreshPasswords()
        toast(if (prompt.isUpdate) t("Mot de passe mis à jour") else t("Mot de passe enregistré"))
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
                throw IllegalStateException(t("Mode anonyme : aucun profil Nostr partagé"))
            }
            val payload: String = when (method) {
                "getPublicKey" -> {
                    val ident = identityStore.activeIdentity()
                    if (ident == null || ident.pubkeyHex.isEmpty()) {
                        throw IllegalStateException(t("Aucune identité Nostr configurée"))
                    }
                    val canRemember = Nip07Script.canRemember(site, null, "", emptyList())
                    val ok = site == "pb" || askNip07(
                        site,
                        t("connaître votre identité Nostr (clé publique)"),
                        t("Le site pourra reconnaître votre profil Nostr d'une visite à l'autre."),
                        allowAlways = canRemember,
                    )
                    if (!ok) throw IllegalStateException(t("Refusé par l’utilisateur"))
                    JSONObject.quote(ident.pubkeyHex)
                }

                "signEvent" -> {
                    val evJson = params.optJSONObject("event")
                        ?: throw IllegalArgumentException(t("Événement Nostr invalide"))
                    val kind = if (evJson.has("kind")) evJson.optInt("kind", -1) else -1
                    if (kind < 0) throw IllegalArgumentException(t("Événement Nostr invalide (kind)"))
                    val content = evJson.optString("content", "")
                    val tags = parseTags(evJson.optJSONArray("tags"))
                    val sensitive = kind in Nip07Script.ALWAYS_CONFIRM_KINDS
                    val canRemember = Nip07Script.canRemember(site, kind, content, tags)
                    val excerpt = if (content.length > 400) content.take(400) + "…" else content
                    val what = t("signer en votre nom : ") +
                        (Nip07Script.KIND_LABELS[kind] ?: t("un événement de type {0}", kind))
                    val detail = if (excerpt.isNotEmpty()) t("Contenu : {0}", excerpt) else ""
                    val ok = if (site == "pb" && !sensitive) true
                    else askNip07(site, what, detail, allowAlways = !sensitive && canRemember)
                    if (!ok) throw IllegalStateException(t("Refusé par l’utilisateur"))
                    val ident = identityStore.activeIdentity()
                        ?: throw IllegalStateException(t("Aucune identité Nostr configurée"))
                    val privHex = identityStore.privateKeyHex(ident.id)
                        ?: throw IllegalStateException(t("Clé privée indisponible (identité en lecture seule)"))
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
                        site, t("chiffrer un message privé (NIP-04)"), "",
                        allowAlways = Nip07Script.canRemember(site, null, "", emptyList()),
                    )
                    if (!ok) throw IllegalStateException(t("Refusé par l’utilisateur"))
                    val ident = identityStore.activeIdentity()
                        ?: throw IllegalStateException(t("Aucune identité Nostr configurée"))
                    val priv = identityStore.privateKeyHex(ident.id)
                        ?: throw IllegalStateException(t("Clé privée indisponible"))
                    JSONObject.quote(NostrCrypto.nip04Encrypt(priv, pubHex, plaintext))
                }

                "nip04.decrypt" -> {
                    val pubHex = Bech32.pubhexFromAny(params.optString("pubkey", ""))
                    val ciphertext = params.optString("ciphertext", "")
                    val ok = site == "pb" || askNip07(
                        site, t("déchiffrer un message privé (NIP-04)"), "",
                        allowAlways = Nip07Script.canRemember(site, null, "", emptyList()),
                    )
                    if (!ok) throw IllegalStateException(t("Refusé par l’utilisateur"))
                    val ident = identityStore.activeIdentity()
                        ?: throw IllegalStateException(t("Aucune identité Nostr configurée"))
                    val priv = identityStore.privateKeyHex(ident.id)
                        ?: throw IllegalStateException(t("Clé privée indisponible"))
                    JSONObject.quote(NostrCrypto.nip04Decrypt(priv, pubHex, ciphertext))
                }

                else -> throw IllegalArgumentException(t("Méthode Nostr non supportée : {0}", method))
            }
            resolveNostr(tabId, id, ok = true, data = payload)
        } catch (e: Exception) {
            if (id.isNotEmpty()) resolveNostr(tabId, id, ok = false, error = e.message ?: t("Erreur Nostr"))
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
        tv.pause()
        videos.pause()
        webViews.values.forEach { runCatching { it.onPause() } }
    }

    fun onResume() {
        tv.resume()
        webViews.values.forEach { runCatching { it.onResume() } }
        if (pendingInstallAfterPermission) {
            pendingInstallAfterPermission = false
            val info = updateInfo
            val file = File(File(appContext.filesDir, "updates"), "private-browser-${info?.version ?: ""}.apk")
            if (info != null && file.exists() && appContext.packageManager.canRequestPackageInstalls()) {
                installApk(file)
            }
        }
    }

    fun destroy() {
        try {
            if (settings.clean_on_exit) doClearBrowsingData()
        } catch (_: Exception) {
        }
        try {
            ai.shutdown()
            books.shutdown()
            tv.shutdown()
            webFiles.close()
            videos.stop()
            music.stop()
            exoPlayer?.release()
            exoPlayer = null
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
        const val FEEDBACK_EMAIL = "contact@proappli.com"
        private val EXTERNAL_SCHEMES = setOf("mailto", "tel", "sms", "geo", "market", "magnet", "lightning")
        private val KNOWN_SCHEMES = EXTERNAL_SCHEMES + setOf(
            "http", "https", "pb", "javascript", "file", "content", "data", "about", "intent", "blob"
        )
    }
}
