package com.proappli.browser.ui

import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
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
            (active.internal == null && active.canGoBack)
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

    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .then(if (fullscreen) Modifier else Modifier.statusBarsPadding())
        ) {
            if (!fullscreen) {
                TabsBar(controller) { profileSheetOpen = true }
                AddressBar(controller, active)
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
                    InternalPage.TV -> TvScreen(controller)
                    InternalPage.FILES -> FilesScreen(controller)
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
    if (profileSheetOpen) {
        ProfileSheet(
            controller = controller,
            onDismiss = { profileSheetOpen = false },
            onOpenNostr = { controller.openInternal(controller.activeTabId, "pb://nostr") },
        )
    }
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
            "✕ Quitter le plein écran",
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
                            text = tab.title.ifBlank { "Onglet" },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            fontSize = 12.sp,
                            modifier = Modifier.widthIn(max = 132.dp),
                        )
                        IconButton(
                            onClick = { controller.closeTab(tab.id) },
                            modifier = Modifier.size(28.dp),
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Fermer l'onglet", modifier = Modifier.size(14.dp))
                        }
                    }
                }
            }
            IconButton(
                onClick = { controller.newTab() },
                modifier = Modifier.size(34.dp),
            ) {
                Icon(Icons.Default.Add, contentDescription = "Nouvel onglet")
            }
        }
        // Avatar de profil fixe à droite de la rangée d'onglets (hors défilement).
        ProfileButton(controller, onClick = onProfileClick)
    }
}

@Composable
private fun AddressBar(controller: BrowserController, active: TabState?) {
    val focusManager = LocalFocusManager.current
    var text by remember { mutableStateOf("") }
    var menuOpen by remember { mutableStateOf(false) }
    val mhtmlLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("multipart/related")) { uri ->
        if (uri != null) controller.exportCurrentPageMhtml(uri)
    }

    fun displayUrl(tab: TabState?): String = when {
        tab == null -> ""
        tab.internal == InternalPage.HOME -> ""
        else -> tab.url
    }

    LaunchedEffect(active?.id, active?.url, active?.internal) { text = displayUrl(active) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val webMode = active?.internal == null
        IconButton(
            enabled = webMode && active?.canGoBack == true,
            onClick = { controller.uiBack() },
        ) { Icon(Icons.Default.ArrowBack, contentDescription = "Précédent") }
        IconButton(
            enabled = webMode && active?.canGoForward == true,
            onClick = { controller.goForward() },
        ) { Icon(Icons.Default.ArrowForward, contentDescription = "Suivant") }
        IconButton(
            onClick = {
                if (active == null || active.internal == InternalPage.HOME) controller.goHome()
                else controller.reloadOrStop()
            },
        ) {
            when {
                active?.isLoading == true -> Icon(Icons.Default.Close, contentDescription = "Arrêter")
                active?.internal == InternalPage.HOME -> Icon(Icons.Default.Home, contentDescription = "Accueil")
                else -> Icon(Icons.Default.Refresh, contentDescription = "Recharger")
            }
        }
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            modifier = Modifier.weight(1f).heightIn(min = 46.dp),
            singleLine = true,
            placeholder = { Text("Rechercher ou saisir une adresse", fontSize = 13.sp, maxLines = 1) },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = {
                focusManager.clearFocus()
                controller.navigate(controller.activeTabId, text)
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
        Box {
            IconButton(onClick = { menuOpen = true }) {
                Icon(Icons.Default.MoreVert, contentDescription = "Menu")
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text("Nouvel onglet") },
                    onClick = { menuOpen = false; controller.newTab() },
                )
                DropdownMenuItem(
                    text = { Text("Onglet privé") },
                    onClick = { menuOpen = false; controller.newTab(isPrivate = true) },
                )
                HorizontalDivider()
                if (webMode) {
                    val bookmarked = controller.isCurrentBookmarked()
                    DropdownMenuItem(
                        text = { Text(if (bookmarked) "Retirer des favoris" else "Ajouter aux favoris") },
                        onClick = { menuOpen = false; controller.toggleBookmarkCurrent() },
                    )
                    DropdownMenuItem(
                        text = { Text("Partager…") },
                        onClick = { menuOpen = false; controller.shareCurrentPage() },
                    )
                    DropdownMenuItem(
                        text = { Text("Copier le lien") },
                        onClick = { menuOpen = false; controller.copyCurrentLink() },
                    )
                    DropdownMenuItem(
                        text = { Text("Partager sur Nostr") },
                        onClick = { menuOpen = false; controller.shareCurrentPageOnNostr() },
                    )
                    DropdownMenuItem(
                        text = { Text("Imprimer / Enregistrer en PDF…") },
                        onClick = { menuOpen = false; controller.printCurrentPage() },
                    )
                    DropdownMenuItem(
                        text = { Text("Enregistrer la page (.mhtml)…") },
                        onClick = {
                            menuOpen = false
                            val base = (active?.title ?: "page")
                                .replace(Regex("[^A-Za-z0-9._-]+"), "_")
                                .trim('_')
                                .take(40)
                                .ifEmpty { "page" }
                            mhtmlLauncher.launch("$base.mhtml")
                        },
                    )
                    HorizontalDivider()
                }
                DropdownMenuItem(
                    text = { Text("Plein écran") },
                    onClick = { menuOpen = false; controller.enterImmersive() },
                )
                DropdownMenuItem(
                    text = { Text("Jeux (pb://play)") },
                    onClick = { menuOpen = false; controller.openInternal(controller.activeTabId, "pb://play") },
                )
                DropdownMenuItem(
                    text = { Text("Zaps (pb://zaps)") },
                    onClick = { menuOpen = false; controller.openInternal(controller.activeTabId, "pb://zaps") },
                )
                DropdownMenuItem(
                    text = { Text("Fil public (pb://feed)") },
                    onClick = { menuOpen = false; controller.openInternal(controller.activeTabId, "pb://feed") },
                )
                DropdownMenuItem(
                    text = { Text("Messages privés (pb://dm)") },
                    onClick = { menuOpen = false; controller.openInternal(controller.activeTabId, "pb://dm") },
                )
                DropdownMenuItem(
                    text = { Text("Contacts (pb://contacts)") },
                    onClick = { menuOpen = false; controller.openInternal(controller.activeTabId, "pb://contacts") },
                )
                DropdownMenuItem(
                    text = { Text("Mots de passe (pb://passwords)") },
                    onClick = { menuOpen = false; controller.openInternal(controller.activeTabId, "pb://passwords") },
                )
                DropdownMenuItem(
                    text = { Text("Météo (pb://weather)") },
                    onClick = { menuOpen = false; controller.openInternal(controller.activeTabId, "pb://weather") },
                )
                DropdownMenuItem(
                    text = { Text("Radios (pb://music)") },
                    onClick = { menuOpen = false; controller.openInternal(controller.activeTabId, "pb://music") },
                )
                DropdownMenuItem(
                    text = { Text("Actualités (pb://news)") },
                    onClick = { menuOpen = false; controller.openInternal(controller.activeTabId, "pb://news") },
                )
                DropdownMenuItem(
                    text = { Text("Mes fichiers (pb://files)") },
                    onClick = { menuOpen = false; controller.openInternal(controller.activeTabId, "pb://files") },
                )
                DropdownMenuItem(
                    text = { Text("TV en direct (pb://tv)") },
                    onClick = { menuOpen = false; controller.openInternal(controller.activeTabId, "pb://tv") },
                )
                DropdownMenuItem(
                    text = { Text("Livres (pb://books)") },
                    onClick = { menuOpen = false; controller.openInternal(controller.activeTabId, "pb://books") },
                )
                DropdownMenuItem(
                    text = { Text("Favoris") },
                    onClick = { menuOpen = false; controller.openInternal(controller.activeTabId, "pb://bookmarks") },
                )
                DropdownMenuItem(
                    text = { Text("Historique") },
                    onClick = { menuOpen = false; controller.openInternal(controller.activeTabId, "pb://history") },
                )
                DropdownMenuItem(
                    text = { Text("Identité Nostr") },
                    onClick = { menuOpen = false; controller.openInternal(controller.activeTabId, "pb://nostr") },
                )
                DropdownMenuItem(
                    text = { Text("Paramètres") },
                    onClick = { menuOpen = false; controller.openInternal(controller.activeTabId, "pb://settings") },
                )
                DropdownMenuItem(
                    text = { Text("Mises à jour") },
                    onClick = { menuOpen = false; controller.openInternal(controller.activeTabId, "pb://update") },
                )
                DropdownMenuItem(
                    text = { Text("Soutenir le projet") },
                    onClick = { menuOpen = false; controller.openInternal(controller.activeTabId, "pb://donate") },
                )
                DropdownMenuItem(
                    text = { Text("Signaler un bug / une idée") },
                    onClick = { menuOpen = false; controller.openFeedback() },
                )
                DropdownMenuItem(
                    text = { Text("À propos") },
                    onClick = { menuOpen = false; controller.openInternal(controller.activeTabId, "pb://about") },
                )
                HorizontalDivider()
                DropdownMenuItem(
                    text = { Text("Quitter") },
                    onClick = { menuOpen = false; controller.quit() },
                )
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
