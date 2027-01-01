package com.proappli.browser.ui

import com.proappli.browser.data.I18n
import com.proappli.browser.data.t
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.proappli.browser.browser.BrowserController
import com.proappli.browser.browser.NewsSearchState
import com.proappli.browser.data.NewsHit
import com.proappli.browser.data.NewsSearch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private const val SHOWN = 150
private val DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")

/** Recherche par mots dans les sources cochées, en haut de pb://news. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NewsSearchPanel(controller: BrowserController) {
    val search = controller.newsSearch
    val isPrivate = controller.activeTab()?.isPrivate == true
    val result = search.result(isPrivate)
    var words by remember(isPrivate) { mutableStateOf(result?.query ?: "") }
    val focus = LocalFocusManager.current
    val go = {
        focus.clearFocus()
        search.search(words, isPrivate, search.picked(isPrivate, controller.newsFeeds, controller.newsCatalog))
    }

    Column(Modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = words,
            onValueChange = { words = it.take(200) },
            label = { Text(t("Rechercher dans mes actualités")) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { go() }),
            modifier = Modifier.fillMaxWidth(),
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = go, enabled = words.isNotBlank()) { Text(t("Rechercher")) }
            if (result != null) {
                OutlinedButton(onClick = { search.clear(); words = "" }) { Text(t("Effacer la recherche")) }
            }
        }
        NewsSources(controller, isPrivate)
        result?.let { NewsResults(controller, it) }
    }
}

@Composable
private fun Fold(title: String, open: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { stateDescription = if (open) t("Déplié") else t("Replié") },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text((if (open) "▾ " else "▸ ") + title, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun Tick(name: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(value = checked, role = Role.Checkbox, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = null, modifier = Modifier.padding(horizontal = 8.dp))
        Text(name, Modifier.weight(1f))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NewsSources(controller: BrowserController, isPrivate: Boolean) {
    val search = controller.newsSearch
    var open by remember { mutableStateOf(false) }
    var openCategories by remember { mutableStateOf(emptySet<String>()) }
    val mine = controller.newsFeeds
    val choices = search.choices(isPrivate)
    val n = search.picked(isPrivate, mine, controller.newsCatalog).size

    Fold(t("Choisir les sources ({0} cochée(s))", n), open) { open = !open }
    if (!open) return
    Column(Modifier.padding(start = 8.dp)) {
        Text(t("Mes abonnements"), style = MaterialTheme.typography.titleSmall, modifier = Modifier.semantics { heading() })
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = { search.tickMine(isPrivate, mine.map { it.url }, true) }) { Text(t("Tout cocher")) }
            TextButton(onClick = { search.tickMine(isPrivate, mine.map { it.url }, false) }) { Text(t("Tout décocher")) }
        }
        mine.forEach { f -> Tick(f.name, f.url !in choices.off) { search.tickMine(isPrivate, listOf(f.url), it) } }
        Text(
            t("Autres sources, sans s'abonner"), style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.padding(top = 8.dp).semantics { heading() },
        )
        search.others(mine, controller.newsCatalog).groupBy { it.category.ifBlank { t("Autres") } }.forEach { (category, feeds) ->
            val ticked = feeds.count { it.url in choices.on }
            val isOpen = category in openCategories
            Fold(I18n.text(category) + " (" + feeds.size + (if (ticked > 0) ", " + t("{0} cochée(s)", ticked) else "") + ")", isOpen) {
                openCategories = if (isOpen) openCategories - category else openCategories + category
            }
            if (isOpen) feeds.forEach { f -> Tick(f.name, f.url in choices.on) { search.tickOther(isPrivate, f.url, it) } }
        }
        HorizontalDivider()
    }
}

private fun summary(s: NewsSearchState): String {
    val n = s.hits.size
    return when {
        s.note.isNotEmpty() -> s.note
        s.busy -> t("Recherche en cours…")
        n == 0 -> t("Aucun article trouvé.")
        s.hits[0].rank == 5 -> t("Aucun article ne contient tous vos mots. {0} en contiennent une partie.", n)
        else -> t("{0} article(s) dans {1} source(s).", n, s.total)
    }
}

@Composable
private fun NewsResults(controller: BrowserController, s: NewsSearchState) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Text(t("Résultats : {0}", s.query), style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
    // Annoncé par TalkBack au début et à la fin seulement ; l'avancement s'affiche à part.
    Text(summary(s), fontWeight = FontWeight.Medium, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
    if (s.busy) Text(t("{0} sur {1} sources lues", s.done, s.total), style = MaterialTheme.typography.bodySmall, color = muted)
    s.hits.take(SHOWN).forEach { hit ->
        Hit(hit) { controller.navigate(controller.activeTabId, hit.url) }
        HorizontalDivider()
    }
    if (s.hits.size > SHOWN) {
        Text(t("Les {0} premiers sont affichés. Ajoutez un mot pour préciser.", SHOWN), style = MaterialTheme.typography.bodySmall, color = muted)
    }
    if (s.bad.isNotEmpty()) {
        Text(t("Sources qui ne répondent pas : {0}", s.bad.joinToString(", ")), style = MaterialTheme.typography.bodySmall, color = muted)
    }
    if (s.query.isNotBlank()) {
        TextButton(onClick = { controller.navigate(controller.activeTabId, NewsSearch.pressUrl(s.query)) }) {
            Text(t("Chercher dans toute la presse"))
        }
        Text(
            t("Ce lien envoie vos mots à proappli.com. La recherche ci-dessus reste sur votre appareil."),
            style = MaterialTheme.typography.bodySmall, color = muted,
        )
    }
    HorizontalDivider(Modifier.padding(vertical = 8.dp))
}

@Composable
private fun Hit(hit: NewsHit, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = onClick).padding(vertical = 8.dp)) {
        Text(hit.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
        val day = if (hit.time > 0) DAY.format(Instant.ofEpochSecond(hit.time).atZone(ZoneId.systemDefault())) else t("sans date")
        Text("${hit.source} · $day", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        if (hit.excerpt.isNotEmpty()) Text(hit.excerpt, style = MaterialTheme.typography.bodySmall)
    }
}
