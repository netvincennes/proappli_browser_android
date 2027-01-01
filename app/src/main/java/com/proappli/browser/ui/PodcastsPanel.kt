package com.proappli.browser.ui

import com.proappli.browser.data.I18n
import com.proappli.browser.data.t
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.proappli.browser.browser.BrowserController
import com.proappli.browser.data.Podcast
import com.proappli.browser.data.RadioStation
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private const val PAGE = 40
private val DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy")

private fun clock(ms: Long): String {
    val s = ms / 1000
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}

/** Pause, avance et retour rapides pour un épisode ; rien pour un direct. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EpisodeControls(controller: BrowserController) {
    var time by remember { mutableStateOf<Pair<Long, Long>?>(null) }
    var drag by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(controller.radioPlayingUrl) {
        while (true) {
            time = controller.audioTime()
            delay(500)
        }
    }
    val (at, end) = time ?: return
    val shown = drag?.toLong() ?: at
    Slider(
        value = shown.toFloat().coerceIn(0f, end.toFloat()),
        onValueChange = { drag = it },
        onValueChangeFinished = { drag?.let { controller.seekAudio(it.toLong()) }; drag = null },
        valueRange = 0f..end.toFloat(),
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = t("Position dans l'épisode") },
    )
    Text("${clock(shown)} / ${clock(end)}", style = MaterialTheme.typography.bodySmall)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { controller.seekAudio(at - 15_000) }) { Text("− 15 s") }
        Button(onClick = { controller.toggleAudioPause() }) { Text(if (controller.audioPaused) t("Reprendre") else t("Pause")) }
        OutlinedButton(onClick = { controller.seekAudio(at + 30_000) }) { Text("+ 30 s") }
    }
}

/** Partie « Podcasts » de pb://music. */
@Composable
fun PodcastsPanel(controller: BrowserController) {
    val pods = controller.podcasts
    val isPrivate = controller.activeTab()?.isPrivate == true
    if (pods.opened != null) Episodes(controller, isPrivate) else Lists(controller, isPrivate)
}

@Composable
private fun Note(text: String) = Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun Title(text: String) = Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 14.dp).semantics { heading() })

@Composable
private fun Status(controller: BrowserController, wait: String) {
    val text = if (controller.podcasts.busy) wait else controller.podcasts.error
    if (text.isNotEmpty()) Text(text, modifier = Modifier.padding(vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Polite })
}

@Composable
private fun PodcastRow(controller: BrowserController, p: Podcast, isPrivate: Boolean) {
    val pods = controller.podcasts
    val subscribed = pods.mine.any { it.url == p.url }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = { pods.open(p, isPrivate) }, modifier = Modifier.weight(1f)) {
            Column(Modifier.fillMaxWidth()) {
                Text(p.name, fontWeight = FontWeight.Medium)
                if (p.by.isNotEmpty()) Note(p.by)
            }
        }
        if (subscribed || !isPrivate) TextButton(
            onClick = { if (subscribed) pods.unsubscribe(p) else pods.subscribe(p) },
            modifier = Modifier.semantics { contentDescription = (if (subscribed) t("Se désabonner de ") else t("S'abonner à ")) + p.name },
        ) { Text(if (subscribed) t("Retirer") else "S'abonner") }
    }
    HorizontalDivider()
}

@Composable
private fun Lists(controller: BrowserController, isPrivate: Boolean) {
    val pods = controller.podcasts
    val focus = LocalFocusManager.current
    var words by remember { mutableStateOf(pods.query) }
    var address by remember { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf("") }
    val go = { focus.clearFocus(); pods.search(words, isPrivate) }

    OutlinedTextField(
        value = words, onValueChange = { words = it.take(200) }, label = { Text(t("Chercher un podcast")) }, singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { go() }), modifier = Modifier.fillMaxWidth(),
    )
    Button(onClick = { go() }, enabled = words.isNotBlank(), modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) { Text(t("Rechercher")) }
    Note(t("Les mots cherchés sont envoyés à l'annuaire Apple Podcasts, sans compte."))
    Status(controller, t("Recherche…"))
    pods.finds?.let { f ->
        Title(if (f.found.isEmpty()) t("Aucun podcast trouvé") else t("{0} podcast(s) trouvé(s)", f.found.size))
        f.found.forEach { PodcastRow(controller, it, isPrivate) }
        if (f.hidden > 0) Note(t("{0} autre(s) sans flux public ne peuvent pas être lus ici.", f.hidden))
        OutlinedButton(onClick = { pods.clearSearch(); words = "" }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) { Text(t("Effacer la recherche")) }
    }

    Title(t("Mes podcasts"))
    if (pods.mine.isEmpty()) Note(t("Aucun abonnement. Touchez un podcast de la liste pour l'écouter, avec ou sans abonnement."))
    pods.mine.forEach { PodcastRow(controller, it, isPrivate) }

    Title(t("Podcasts connus"))
    pods.catalog.groupBy { it.category }.forEach { (name, rows) ->
        val open = category == name
        TextButton(onClick = { category = if (open) "" else name }, modifier = Modifier.fillMaxWidth()) {
            Text((if (open) "▼ " else "▶ ") + "${I18n.text(name)} (${rows.size})", modifier = Modifier.fillMaxWidth().semantics { contentDescription = "${I18n.text(name)}, ${rows.size} podcasts, " + if (open) t("ouvert") else t("fermé") })
        }
        if (open) rows.forEach { PodcastRow(controller, it, isPrivate) }
    }

    if (!isPrivate) {
        Title(t("Ajouter une adresse"))
        OutlinedTextField(
            value = address, onValueChange = { address = it.take(2000) }, label = { Text(t("Flux RSS ou page Apple Podcasts")) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
        )
        Button(onClick = { focus.clearFocus(); pods.addAddress(address) { address = "" } }, enabled = address.isNotBlank(), modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) { Text(t("Ajouter")) }
    }
}

@Composable
private fun Episodes(controller: BrowserController, isPrivate: Boolean) {
    val pods = controller.podcasts
    val p = pods.opened ?: return
    var shown by remember(p.url) { mutableStateOf(PAGE) }
    OutlinedButton(onClick = { pods.close() }) { Text(t("← Tous les podcasts")) }
    PodcastRow(controller, p, isPrivate)
    Status(controller, t("Lecture du flux…"))
    val rows = pods.feed?.episodes ?: return
    Title(t("{0} épisode(s)", rows.size))
    rows.take(shown).forEach { e ->
        val playing = controller.radioPlayingUrl == e.url
        TextButton(onClick = { controller.toggleRadioPlay(RadioStation(e.title, e.url)) }, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth()) {
                Text((if (playing) "⏹ " else "▶ ") + e.title, fontWeight = FontWeight.Medium)
                val day = if (e.time > 0) DAY.format(Instant.ofEpochSecond(e.time).atZone(ZoneId.systemDefault())) else ""
                val long = if (e.seconds > 0) "${maxOf(1, e.seconds / 60)} min" else ""
                Note(listOf(day, long).filter { it.isNotEmpty() }.joinToString(" · "))
                if (e.text.isNotEmpty()) Note(e.text)
            }
        }
        HorizontalDivider()
    }
    if (shown < rows.size) {
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = { shown += PAGE }, modifier = Modifier.fillMaxWidth()) { Text(t("Afficher plus d'épisodes")) }
    }
}
