package com.proappli.browser.ui

import kotlinx.coroutines.delay
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.proappli.browser.data.t
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.proappli.browser.browser.BrowserController
import com.proappli.browser.browser.InternalPage
import com.proappli.browser.browser.TabState

@Composable
fun BrowserApp(controller: BrowserController) {
    if (controller.onboardingVisible) {
        OnboardingScreen(controller)
        return
    }
    val active = controller.tabs.firstOrNull { it.id == controller.activeTabId }
    val fullscreen = controller.htmlFullscreen || controller.immersive
    val canConsumeBack = active != null && (
        (active.internal != null && active.internal != InternalPage.HOME) ||
            (active.internal == null && active.canGoBack) ||
            (active.internal == InternalPage.HOME && active.behindUrl.isNotEmpty())
        )
    BackHandler(enabled = fullscreen || canConsumeBack) {
        when {
            controller.htmlFullscreen -> controller.exitHtmlFullscreen()
            controller.immersive -> controller.exitImmersive()
            else -> controller.uiBack()
        }
    }
    SystemBarsForFullscreen(controller, fullscreen)
    var profileSheetOpen by remember { mutableStateOf(false) }
    var tabsOpen by remember { mutableStateOf(false) }
    val bottomBar = controller.settings.bar_position != "top"

    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .then(if (fullscreen) Modifier else Modifier.statusBarsPadding())
        ) {
            if (!fullscreen) {
                if (!bottomBar) TabsBar(controller) { profileSheetOpen = true }
                AddressBar(controller, active, canConsumeBack, bottomBar) { profileSheetOpen = true }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (active == null) return@Box
                when (active.internal) {
                    InternalPage.HOME -> HomeScreen(controller)
                    InternalPage.PLAY -> PlayScreen(controller)
                    InternalPage.DONATE -> DonateScreen(controller)
                    InternalPage.ZAPS -> ZapsScreen(controller)
                    InternalPage.FEED -> FeedScreen(controller)
                    InternalPage.DM -> DmScreen(controller)
                    InternalPage.CONTACTS -> ContactsScreen(controller)
                    InternalPage.PASSWORDS -> PasswordsScreen(controller)
                    InternalPage.WEATHER -> WeatherScreen(controller)
                    InternalPage.MUSIC -> MusicScreen(controller)
                    InternalPage.NEWS -> NewsScreen(controller)
                    InternalPage.BOOKS -> BooksScreen(controller)
                    InternalPage.AI -> AiScreen(controller)
                    InternalPage.TV -> TvScreen(controller)
                    InternalPage.FILES -> FilesScreen(controller)
                    InternalPage.VIDEOS -> VideosScreen(controller)
                    InternalPage.IMAGES -> ImagesScreen(controller)
                    InternalPage.LINKS -> LinksScreen(controller)
                    InternalPage.ADS -> AdsScreen(controller)
                    InternalPage.FORUMS -> ForumsScreen(controller)
                    InternalPage.UPDATE -> UpdateScreen(controller)
                    InternalPage.DNS -> DnsScreen(controller)
                    InternalPage.ABOUT -> AboutScreen(controller)
                    InternalPage.BOOKMARKS -> BookmarksScreen(controller)
                    InternalPage.HISTORY -> HistoryScreen(controller)
                    InternalPage.SETTINGS -> SettingsScreen(controller)
                    InternalPage.NOSTR -> NostrScreen(controller)
                    InternalPage.UNAVAILABLE -> UnavailableScreen(controller, active.unavailableUri)
                    null -> WebViewHost(controller, active.id)
                }
            }
            // Cachée pendant la saisie : le clavier prend sa place.
            if (bottomBar && !fullscreen && !keyboardOpen()) {
                var menuOpen by remember { mutableStateOf(false) }
                BottomBar(
                    canBack = canConsumeBack,
                    tabCount = controller.tabs.size,
                    onBack = { controller.uiBack() },
                    onHome = { controller.goHome() },
                    onTabs = { tabsOpen = true },
                    onMenu = { menuOpen = true },
                ) { BrowserMenu(controller, active, menuOpen) { menuOpen = false } }
            }
        }
        if (fullscreen) {
            if (controller.htmlFullscreen) HtmlFullscreenOverlay(controller)
            if (controller.tv.playing == null || controller.htmlFullscreen) ExitFullscreenButton {
                if (controller.htmlFullscreen) controller.exitHtmlFullscreen() else controller.exitImmersive()
            }
        }
    }

    controller.nip07Prompt?.let { prompt -> Nip07Dialog(prompt, controller) }
    controller.siteDialog?.let { dialog -> SiteDialog(dialog, controller) }
    controller.passwordPrompt?.let { prompt -> PasswordPromptDialog(prompt, controller) }
    if (controller.updateAskVisible) UpdateAskDialog(controller)
    if (controller.updateAvailableVisible) UpdateAvailableDialog(controller)
    if (controller.feedbackVisible) FeedbackDialog(controller)
    if (controller.save.open) SaveSheet(controller, active)
    PressSheet(controller)
    if (tabsOpen) {
        TabsSheet(
            tabs = controller.tabs,
            activeId = controller.activeTabId,
            onSelect = { controller.selectTab(it); tabsOpen = false },
            onClose = { controller.closeTab(it) },
            onNew = { controller.newTab(isPrivate = it); tabsOpen = false },
            onDismiss = { tabsOpen = false },
        )
    }
    if (profileSheetOpen) {
        ProfileSheet(
            controller = controller,
            onDismiss = { profileSheetOpen = false },
            onOpenNostr = { controller.openInternal(controller.activeTabId, "pb://nostr") },
        )
    }
}

/** Clavier affiché ? Non tant qu'on ne le sait pas : WindowInsets.isImeVisible répond oui par défaut, et la barre du bas n'apparaîtrait pas. */
@Composable
private fun keyboardOpen(): Boolean {
    val view = LocalView.current
    var open by remember { mutableStateOf(false) }
    DisposableEffect(view) {
        val listener = ViewTreeObserver.OnGlobalLayoutListener {
            open = ViewCompat.getRootWindowInsets(view)?.isVisible(WindowInsetsCompat.Type.ime()) == true
        }
        view.viewTreeObserver.addOnGlobalLayoutListener(listener)
        onDispose { view.viewTreeObserver.removeOnGlobalLayoutListener(listener) }
    }
    return open || WindowInsets.ime.getBottom(LocalDensity.current) > 0
}

@Composable
private fun SystemBarsForFullscreen(controller: BrowserController, fullscreen: Boolean) {
    val activity = controller.activity
    DisposableEffect(fullscreen) {
        val window = activity.window
        val ctrl = WindowCompat.getInsetsController(window, window.decorView)
        if (fullscreen) {
            ctrl.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            ctrl.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            ctrl.show(WindowInsetsCompat.Type.systemBars())
        }
        onDispose { }
    }
    DisposableEffect(Unit) {
        onDispose {
            val window = activity.window
            WindowCompat.getInsetsController(window, window.decorView).show(WindowInsetsCompat.Type.systemBars())
        }
    }
}

@Composable
private fun HtmlFullscreenOverlay(controller: BrowserController) {
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { context -> FrameLayout(context) },
            update = { frame -> controller.showFullscreenIn(frame) },
            onRelease = { frame -> controller.detachFullscreenContainer(frame) },
        )
    }
}

@Composable
private fun BoxScope.ExitFullscreenButton(onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = Color(0xCC0F172A),
        modifier = Modifier
            .align(Alignment.TopEnd)
            .padding(12.dp),
    ) {
        Text(
            t("✕ Quitter le plein écran"),
            color = Color.White,
            fontSize = 12.sp,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun TabsBar(controller: BrowserController, onProfileClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            controller.tabs.forEach { tab ->
                val selected = tab.id == controller.activeTabId
                Surface(
                    selected = selected,
                    onClick = { controller.selectTab(tab.id) },
                    shape = RoundedCornerShape(8.dp),
                    color = if (selected) MaterialTheme.colorScheme.secondaryContainer
                    else MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.height(34.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(start = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (tab.isPrivate) {
                            Text("🕶 ", fontSize = 12.sp)
                        }
                        Text(
                            text = tab.title.ifBlank { t("Onglet") },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            fontSize = 12.sp,
                            modifier = Modifier.widthIn(max = 132.dp),
                        )
                        IconButton(
                            onClick = { controller.closeTab(tab.id) },
                            modifier = Modifier.size(28.dp),
                        ) {
                            Icon(Icons.Default.Close, contentDescription = t("Fermer l'onglet"), modifier = Modifier.size(14.dp))
                        }
                    }
                }
            }
            IconButton(
                onClick = { controller.newTab() },
                modifier = Modifier.size(34.dp),
            ) {
                Icon(Icons.Default.Add, contentDescription = t("Nouvel onglet"))
            }
            IconButton(
                onClick = { controller.newTab(isPrivate = true) },
                modifier = Modifier.size(34.dp),
            ) {
                Icon(Icons.Default.Lock, contentDescription = t("Onglet privé"), modifier = Modifier.size(18.dp))
            }
        }
        // Avatar de profil fixe à droite de la rangée d'onglets (hors défilement).
        ProfileButton(controller, onClick = onProfileClick)
    }
}

@Composable
private fun AddressBar(controller: BrowserController, active: TabState?, canBack: Boolean, bottomBar: Boolean, onProfileClick: () -> Unit) {
    val focusManager = LocalFocusManager.current
    var text by remember { mutableStateOf(TextFieldValue("")) }
    var focused by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    fun displayUrl(tab: TabState?): String = when {
        tab == null -> ""
        tab.internal == InternalPage.HOME -> ""
        else -> tab.url
    }

    LaunchedEffect(active?.id, active?.url, active?.internal) { text = TextFieldValue(displayUrl(active)) }
    // Toucher l’adresse la sélectionne en entier : on tape la suivante sans rien effacer. Le court délai laisse passer le curseur posé par le doigt ; si la frappe a déjà commencé, on n’y touche plus.
    LaunchedEffect(focused) { if (focused) { val before = text.text; delay(80); if (text.text == before) text = text.copy(selection = TextRange(0, before.length)) } }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val webMode = active?.internal == null
        if (bottomBar && active?.isPrivate == true) {
            Icon(Icons.Default.Lock, contentDescription = t("Onglet privé"), modifier = Modifier.padding(horizontal = 6.dp).size(20.dp))
        }
        if (canBack && !bottomBar) {
            IconButton(onClick = { controller.uiBack() }) { Icon(Icons.Default.ArrowBack, contentDescription = t("Précédent")) }
        }
        if (active?.internal != InternalPage.HOME && !bottomBar) {
            IconButton(onClick = { controller.goHome() }) { Icon(Icons.Default.Home, contentDescription = t("Accueil")) }
        }
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            modifier = Modifier.weight(1f).heightIn(min = 46.dp).onFocusChanged { focused = it.isFocused },
            singleLine = true,
            placeholder = { Text(t("Rechercher ou saisir une adresse"), fontSize = 13.sp, maxLines = 1) },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = {
                focusManager.clearFocus()
                controller.navigate(controller.activeTabId, text.text)
            }),
            textStyle = TextStyle(fontSize = 14.sp),
            shape = RoundedCornerShape(22.dp),
        )
        if (webMode) {
            val blocked = active?.blockedOnPage ?: 0
            TextButton(
                onClick = { controller.openSiteDialog() },
                contentPadding = PaddingValues(horizontal = 6.dp),
            ) {
                Text(if (blocked > 0) "🛡$blocked" else "🛡", fontSize = 16.sp)
            }
        }
        if (bottomBar) {
            ProfileButton(controller, onClick = onProfileClick)
        } else {
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(Icons.Default.MoreVert, contentDescription = t("Menu"))
                }
                BrowserMenu(controller, active, menuOpen) { menuOpen = false }
            }
        }
    }
}

@Composable
private fun WebViewHost(controller: BrowserController, tabId: Long) {
    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { context -> FrameLayout(context) },
        update = { frame -> controller.showTabIn(frame, tabId) },
        onRelease = { frame -> controller.detachContainer(frame) },
    )
}
