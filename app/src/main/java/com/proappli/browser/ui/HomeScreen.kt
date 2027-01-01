package com.proappli.browser.ui

import com.proappli.browser.data.I18n
import com.proappli.browser.data.t
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.proappli.browser.browser.BrowserController
import com.proappli.browser.data.Bookmark

class HomeTile(val label: String, val icon: ImageVector, val url: String = "", val action: MenuAction? = null)

/** Ce que l'accueil propose. Le menu ⋮ propose tout cela, et le reste. */
object HomeTiles {
    val DISCOVER by lazy {
        listOf(
            HomeTile("Actualités", NavIcons.NEWS, "pb://news"),
            HomeTile("Météo", NavIcons.WEATHER, "pb://weather"),
            HomeTile("TV", NavIcons.TV, "pb://tv"),
            HomeTile("Radios", NavIcons.MUSIC, "pb://music"),
            HomeTile("Vidéos", NavIcons.VIDEO, "pb://videos"),
            HomeTile("Images", NavIcons.IMAGE, "pb://images"),
            HomeTile("Livres", NavIcons.BOOKS, "pb://books"),
            HomeTile("Jeux", NavIcons.PLAY, "pb://play"),
            HomeTile("Fichiers", NavIcons.FILES, "pb://files"),
            HomeTile("Envoyer", NavIcons.SEND, "pb://links"),
            HomeTile("ProAppli", NavIcons.WEB, "https://proappli.com/"),
        )
    }
    val TALK by lazy {
        listOf(
            HomeTile("Messages", NavIcons.DM, "pb://dm"),
            HomeTile("Fil public", NavIcons.FEED, "pb://feed"),
            HomeTile("Forums", NavIcons.FORUMS, "pb://forums"),
            HomeTile("Annonces", NavIcons.ADS, "pb://ads"),
            HomeTile("Contacts", NavIcons.CONTACTS, "pb://contacts"),
            HomeTile("Zaps", NavIcons.ZAPS, "pb://zaps"),
        )
    }
    const val MAX_BOOKMARKS = 8
}

@Composable
fun HomeScreen(controller: BrowserController) {
    val open: (String) -> Unit = {
        if (it.startsWith("pb://")) controller.openInternal(controller.activeTabId, it)
        else controller.navigate(controller.activeTabId, it)
    }
    HomeContent(controller.bookmarks, open) { SupportCard(controller) }
}

@Composable
fun HomeContent(bookmarks: List<Bookmark>, open: (String) -> Unit, support: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Section(t("Découvrir"))
        TileGrid(HomeTiles.DISCOVER) { open(it.url) }
        Spacer(Modifier.height(16.dp))
        Section(t("Communiquer"))
        TileGrid(HomeTiles.TALK) { open(it.url) }
        Spacer(Modifier.height(16.dp))
        support()
        Section(t("Favoris"))
        if (bookmarks.isEmpty()) {
            Text(
                t("Aucun favori. Sur un site : menu ⋮, puis l’étoile."),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        bookmarks.take(HomeTiles.MAX_BOOKMARKS).forEach { BookmarkRow(it) { open(it.url) } }
        if (bookmarks.size > HomeTiles.MAX_BOOKMARKS) {
            TextButton(onClick = { open("pb://bookmarks") }) { Text(t("Tous les favoris ({0})", bookmarks.size)) }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
internal fun Section(title: String) {
    Text(
        title,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.padding(bottom = 8.dp).semantics { heading() },
    )
}

/** Quatre colonnes sur un téléphone ; moins si les caractères sont agrandis, plus sur une tablette. */
@Composable
internal fun TileGrid(tiles: List<HomeTile>, maxLines: Int = 1, onOpen: (HomeTile) -> Unit) {
    val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = (maxWidth / (78.dp * scale)).toInt().coerceIn(2, 8)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            tiles.chunked(columns).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { Tile(it, Modifier.weight(1f), maxLines) { onOpen(it) } }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun Tile(tile: HomeTile, modifier: Modifier, maxLines: Int, onClick: () -> Unit) {
    Column(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(52.dp).background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(16.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(tile.icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
        }
        Spacer(Modifier.height(4.dp))
        Text(
            I18n.text(tile.label),
            style = MaterialTheme.typography.labelMedium.copy(hyphens = Hyphens.Auto),
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun BookmarkRow(bookmark: Bookmark, onClick: () -> Unit) {
    val host = bookmark.url.substringAfter("://").substringBefore('/').removePrefix("www.")
    val title = bookmark.title.ifBlank { host }
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(34.dp).background(MaterialTheme.colorScheme.surfaceVariant, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                (title.firstOrNull { it.isLetterOrDigit() } ?: '•').uppercase(),
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.clearAndSetSemantics { },
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onBackground)
            if (host != title) Text(host, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
