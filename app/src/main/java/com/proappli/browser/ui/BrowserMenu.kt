package com.proappli.browser.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExitToApp
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.proappli.browser.browser.BrowserController
import com.proappli.browser.browser.TabState

private enum class MenuPart { MAIN, PAGE, HELP }

/** Menu ⋮ : ce qui concerne le navigateur et la page. Les applications pb:// sont sur l'accueil. */
@Composable
fun BrowserMenu(controller: BrowserController, active: TabState?, expanded: Boolean, close: () -> Unit, savePage: () -> Unit) {
    var part by remember { mutableStateOf(MenuPart.MAIN) }
    LaunchedEffect(expanded) { if (expanded) part = MenuPart.MAIN }
    val webMode = active != null && active.internal == null
    val go: (String) -> Unit = { controller.openInternal(controller.activeTabId, it) }

    @Composable
    fun item(label: String, icon: ImageVector? = null, action: () -> Unit) = DropdownMenuItem(
        text = { Text(label) },
        leadingIcon = icon?.let { { Icon(it, contentDescription = null, modifier = Modifier.size(22.dp)) } },
        onClick = { close(); action() },
    )

    @Composable
    fun more(label: String, icon: ImageVector, target: MenuPart) = DropdownMenuItem(
        text = { Text(label) },
        leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp)) },
        trailingIcon = { Icon(Icons.Default.KeyboardArrowRight, contentDescription = "Ouvrir la suite") },
        onClick = { part = target },
    )

    @Composable
    fun back(label: String) {
        DropdownMenuItem(
            text = { Text(label, style = MaterialTheme.typography.titleSmall) },
            leadingIcon = { Icon(Icons.Default.ArrowBack, contentDescription = "Retour au menu") },
            onClick = { part = MenuPart.MAIN },
        )
        HorizontalDivider()
    }

    DropdownMenu(expanded = expanded, onDismissRequest = close, modifier = Modifier.widthIn(min = 230.dp)) {
        when (part) {
            MenuPart.MAIN -> {
                if (webMode) {
                    val saved = controller.isCurrentBookmarked()
                    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                        IconButton(enabled = active?.canGoForward == true, onClick = { close(); controller.goForward() }) {
                            Icon(Icons.Default.ArrowForward, contentDescription = "Suivant")
                        }
                        IconButton(onClick = { close(); controller.toggleBookmarkCurrent() }) {
                            Icon(
                                if (saved) Icons.Default.Star else NavIcons.STAR,
                                contentDescription = if (saved) "Retirer des favoris" else "Ajouter aux favoris",
                                tint = if (saved) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        IconButton(onClick = { close(); controller.shareCurrentPage() }) {
                            Icon(Icons.Default.Share, contentDescription = "Partager")
                        }
                        IconButton(onClick = { close(); controller.reloadOrStop() }) {
                            if (active?.isLoading == true) Icon(Icons.Default.Close, contentDescription = "Arrêter")
                            else Icon(Icons.Default.Refresh, contentDescription = "Recharger")
                        }
                    }
                    HorizontalDivider()
                }
                item("Nouvel onglet", Icons.Default.Add) { controller.newTab() }
                item("Onglet privé", Icons.Default.Lock) { controller.newTab(isPrivate = true) }
                HorizontalDivider()
                item("Favoris", NavIcons.STAR) { go("pb://bookmarks") }
                item("Historique", NavIcons.HISTORY) { go("pb://history") }
                item("Mots de passe", NavIcons.PASSWORDS) { go("pb://passwords") }
                HorizontalDivider()
                if (webMode) more("Cette page", NavIcons.NEWS, MenuPart.PAGE)
                item("Paramètres", Icons.Default.Settings) { go("pb://settings") }
                more("Aide et soutien", NavIcons.HEART, MenuPart.HELP)
                item("Quitter", Icons.Default.ExitToApp) { controller.quit() }
            }
            MenuPart.PAGE -> {
                back("Cette page")
                item("Plein écran") { controller.enterImmersive() }
                item("Copier le lien") { controller.copyCurrentLink() }
                item("Partager sur Nostr") { controller.shareCurrentPageOnNostr() }
                item("Imprimer ou créer un PDF") { controller.printCurrentPage() }
                item("Enregistrer la page", action = savePage)
            }
            MenuPart.HELP -> {
                back("Aide et soutien")
                item("Soutenir le projet") { go("pb://donate") }
                item("Mises à jour") { go("pb://update") }
                item("Signaler un bug ou une idée") { controller.openFeedback() }
                item("À propos") { go("pb://about") }
            }
        }
    }
}
