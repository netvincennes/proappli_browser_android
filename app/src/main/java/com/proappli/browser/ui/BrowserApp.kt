package com.proappli.browser.ui

import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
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
    val canConsumeBack = active != null && (
        (active.internal != null && active.internal != InternalPage.HOME) ||
            (active.internal == null && active.canGoBack)
        )
    BackHandler(enabled = canConsumeBack) { controller.uiBack() }
    var profileSheetOpen by remember { mutableStateOf(false) }

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
    ) {
        TabsBar(controller) { profileSheetOpen = true }
        AddressBar(controller, active)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (active == null) return@Box
            when (active.internal) {
                InternalPage.HOME -> HomeScreen(controller)
                InternalPage.PLAY -> PlayScreen(controller)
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

    controller.nip07Prompt?.let { prompt -> Nip07Dialog(prompt, controller) }
    controller.siteDialog?.let { dialog -> SiteDialog(dialog, controller) }
    if (profileSheetOpen) {
        ProfileSheet(
            controller = controller,
            onDismiss = { profileSheetOpen = false },
            onOpenNostr = { controller.openInternal(controller.activeTabId, "pb://nostr") },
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

    fun displayUrl(tab: TabState?): String = when {
        tab == null -> ""
        tab.internal == InternalPage.HOME -> ""
        tab.internal != null -> tab.url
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
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp),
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
                val bookmarked = controller.isCurrentBookmarked()
                if (active?.internal == null) {
                    DropdownMenuItem(
                        text = { Text(if (bookmarked) "Retirer des favoris" else "Ajouter aux favoris") },
                        onClick = { menuOpen = false; controller.toggleBookmarkCurrent() },
                    )
                }
                DropdownMenuItem(
                    text = { Text("Favoris") },
                    onClick = { menuOpen = false; controller.openInternal(controller.activeTabId, "pb://bookmarks") },
                )
                DropdownMenuItem(
                    text = { Text("Jeux (pb://play)") },
                    onClick = { menuOpen = false; controller.openInternal(controller.activeTabId, "pb://play") },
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
