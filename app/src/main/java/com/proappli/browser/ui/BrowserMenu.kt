package com.proappli.browser.ui

import com.proappli.browser.data.t
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExitToApp
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.proappli.browser.browser.BrowserController
import com.proappli.browser.browser.TabState

/** Ce que fait une case du menu : ouvrir une page (pb:// ou site) ou lancer une action. */
enum class MenuAction { FULLSCREEN, DISPLAY, COPY_LINK, SHARE_NOSTR, SAVE, DOWNLOADS, FEEDBACK, QUIT }

/** Contenu du menu ⋮. Toute page pb:// doit y figurer : MenuTest le vérifie. */
object MenuTiles {
    val BROWSER by lazy {
        listOf(
            HomeTile("Favoris", NavIcons.STAR, "pb://bookmarks"),
            HomeTile("Historique", NavIcons.HISTORY, "pb://history"),
            HomeTile("Télécharge\u00adments", NavIcons.SAVE, action = MenuAction.DOWNLOADS),
            HomeTile("Mots de passe", NavIcons.PASSWORDS, "pb://passwords"),
            HomeTile("Plein écran", NavIcons.FULLSCREEN, action = MenuAction.FULLSCREEN),
            HomeTile("Affichage", NavIcons.DISPLAY, action = MenuAction.DISPLAY),
            HomeTile("Paramètres", Icons.Default.Settings, "pb://settings"),
        )
    }
    val PAGE by lazy {
        listOf(
            HomeTile("Enregistrer…", NavIcons.SAVE, action = MenuAction.SAVE),
            HomeTile("Copier le lien", NavIcons.COPY, action = MenuAction.COPY_LINK),
            HomeTile("Partager sur Nostr", NavIcons.FEED, action = MenuAction.SHARE_NOSTR),
        )
    }
    val TALK by lazy { HomeTiles.TALK + HomeTile("Identité Nostr", NavIcons.IDENTITY, "pb://nostr") }
    val HELP by lazy {
        listOf(
            HomeTile("Choix de l’IA", NavIcons.AI, "pb://ai"),
            HomeTile("DNS", NavIcons.DNS, "pb://dns"),
            HomeTile("Mises à jour", Icons.Default.Refresh, "pb://update"),
            HomeTile("Soutenir le projet", NavIcons.HEART, "pb://donate"),
            HomeTile("Bug ou idée", NavIcons.DM, action = MenuAction.FEEDBACK),
            HomeTile("À propos", Icons.Default.Info, "pb://about"),
            HomeTile("Quitter", Icons.Default.ExitToApp, action = MenuAction.QUIT),
        )
    }
    val ALL by lazy { BROWSER + PAGE + HomeTiles.DISCOVER + TALK + HELP }
}

/** Menu ⋮ : un volet en bas de l'écran, à portée du pouce, le plus utile visible, le reste dans trois sections à déplier. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowserMenu(controller: BrowserController, active: TabState?, expanded: Boolean, close: () -> Unit) {
    var display by remember { mutableStateOf(false) }
    if (display) DisplayDialog(controller) { display = false }
    if (!expanded) return
    val webMode = active != null && active.internal == null
    val open: (HomeTile) -> Unit = { tile ->
        close()
        when (tile.action) {
            null -> if (tile.url.startsWith("pb://")) controller.openInternal(controller.activeTabId, tile.url)
            else controller.navigate(controller.activeTabId, tile.url)
            MenuAction.FULLSCREEN -> controller.enterImmersive()
            MenuAction.DISPLAY -> display = true
            MenuAction.COPY_LINK -> controller.copyCurrentLink()
            MenuAction.SHARE_NOSTR -> controller.shareCurrentPageOnNostr()
            MenuAction.SAVE, MenuAction.DOWNLOADS -> controller.save.show()
            MenuAction.FEEDBACK -> controller.openFeedback()
            MenuAction.QUIT -> controller.quit()
        }
    }

    @Composable
    fun section(title: String, tiles: List<HomeTile>) {
        Section(title)
        TileGrid(tiles, maxLines = 2, onOpen = open)
        Spacer(Modifier.height(12.dp))
    }

    // Une seule section ouverte à la fois : le menu reste court.
    var unfolded by remember { mutableStateOf("") }

    @Composable
    fun folding(title: String, tiles: List<HomeTile>) {
        val shown = unfolded == title
        val state = if (shown) t("Ouvert") else t("Fermé")
        Row(
            Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(role = Role.Button) { unfolded = if (shown) "" else title }
                .semantics { heading(); stateDescription = state },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Icon(if (shown) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown, contentDescription = null)
        }
        if (shown) {
            TileGrid(tiles, maxLines = 2, onOpen = open)
            Spacer(Modifier.height(12.dp))
        }
    }

    ModalBottomSheet(onDismissRequest = close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).navigationBarsPadding()) {
            if (webMode) {
                PageButtons(controller, active, close)
                Spacer(Modifier.height(8.dp))
                section(t("Cette page"), MenuTiles.PAGE)
            }
            // Sur un site, « Enregistrer… » ouvre déjà le volet des téléchargements.
            section(t("Navigateur"), if (webMode) MenuTiles.BROWSER.filter { it.action != MenuAction.DOWNLOADS } else MenuTiles.BROWSER)
            folding(t("Découvrir"), HomeTiles.DISCOVER)
            folding(t("Communiquer"), MenuTiles.TALK)
            folding(t("Réglages et aide"), MenuTiles.HELP)
        }
    }
}

/** Suivant, favori, partager, recharger : sur une ligne, en haut du menu. */
@Composable
private fun PageButtons(controller: BrowserController, active: TabState?, close: () -> Unit) {
    val saved = controller.isCurrentBookmarked()
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceAround, Alignment.CenterVertically) {
        IconButton(enabled = active?.canGoForward == true, onClick = { close(); controller.goForward() }) {
            Icon(Icons.Default.ArrowForward, contentDescription = t("Suivant"))
        }
        IconButton(onClick = { close(); controller.toggleBookmarkCurrent() }) {
            Icon(
                if (saved) Icons.Default.Star else NavIcons.STAR,
                contentDescription = if (saved) t("Retirer des favoris") else t("Ajouter aux favoris"),
                tint = if (saved) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            )
        }
        IconButton(onClick = { close(); controller.shareCurrentPage() }) {
            Icon(Icons.Default.Share, contentDescription = t("Partager"))
        }
        IconButton(onClick = { close(); controller.reloadOrStop() }) {
            if (active?.isLoading == true) Icon(Icons.Default.Close, contentDescription = t("Arrêter"))
            else Icon(Icons.Default.Refresh, contentDescription = t("Recharger"))
        }
    }
}
