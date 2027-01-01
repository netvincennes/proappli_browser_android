package com.proappli.browser.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.proappli.browser.browser.BrowserController
import com.proappli.browser.data.RadioStation
import com.proappli.browser.data.t

/** Radios web (pb://music) : presets du bureau + radios personnelles dans profiles/default/radios.json. */
@Composable
fun MusicScreen(controller: BrowserController) {
    var tab by rememberSaveable { mutableStateOf(0) }
    val podcasts = tab == 1
    LaunchedEffect(Unit) { controller.loadRadios() }
    if (tab == 2) {
        LibraryScreen(controller, controller.music) { MusicTabs(tab) { tab = it } }
        return
    }

    var query by rememberSaveable { mutableStateOf("") }
    val q = query.trim().lowercase()
    val list = if (podcasts) emptyList() else controller.radios.filter { q.isEmpty() || it.name.lowercase().contains(q) || it.country.lowercase().contains(q) }

    // Seules les radios visibles sont dessinées : les fabriquer toutes d'un coup bloquait les téléphones lents.
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp)) {
        item { Column {
        Text(t("Musique, radios et podcasts"), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        MusicTabs(tab) { tab = it }
        Spacer(Modifier.height(8.dp))
        if (!podcasts) Text(
            t("Webradios publiques (presets du bureau). Lecture en avant-plan dans l'application ; ★ pour épingler, radios personnelles enregistrées dans radios.json."),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        controller.radioPlayingName?.let { name ->
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("▶ $name", fontWeight = FontWeight.Medium)
                        controller.radioStatus?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                    Button(onClick = { controller.stopRadio() }) { Text(t("Arrêter")) }
                }
                EpisodeControls(controller)
                }
            }
            Spacer(Modifier.height(8.dp))
        } ?: controller.radioStatus?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(4.dp))
        }

        if (podcasts) PodcastsPanel(controller) else RadioForm(controller, query, list.size) { query = it }
        } }
        items(list) { RadioRow(controller, it) }
        item { Spacer(Modifier.height(16.dp)); OutlinedButton(onClick = { controller.goHome() }, modifier = Modifier.fillMaxWidth()) {
            Text(t("Retour à l'accueil"))
        } }
    }
}

@Composable
private fun MusicTabs(tab: Int, choose: (Int) -> Unit) = TabRow(selectedTabIndex = tab) {
    Tab(selected = tab == 0, onClick = { choose(0) }, text = { Text(t("Radios")) })
    Tab(selected = tab == 1, onClick = { choose(1) }, text = { Text(t("Podcasts")) })
    Tab(selected = tab == 2, onClick = { choose(2) }, text = { Text(t("Ma musique")) })
}

@Composable
private fun RadioForm(controller: BrowserController, query: String, count: Int, onQuery: (String) -> Unit) {
    var newName by remember { mutableStateOf("") }
    var newUrl by remember { mutableStateOf("") }
    OutlinedTextField(
        value = query,
        onValueChange = onQuery,
        placeholder = { Text(t("Filtrer (nom, pays…)")) },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
    )
    Spacer(Modifier.height(10.dp))
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(t("Ajouter une radio"), style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(
                value = newName, onValueChange = { newName = it },
                label = { Text(t("Nom")) }, modifier = Modifier.fillMaxWidth(), singleLine = true,
            )
            OutlinedTextField(
                value = newUrl, onValueChange = { newUrl = it },
                label = { Text(t("Flux (https://…mp3 ou .m3u8)")) }, modifier = Modifier.fillMaxWidth(), singleLine = true,
            )
            Spacer(Modifier.height(6.dp))
            Button(
                onClick = { if (controller.addCustomRadio(newName, newUrl)) { newName = ""; newUrl = "" } },
                enabled = newUrl.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
            ) { Text(t("Ajouter")) }
        }
    }
    Spacer(Modifier.height(12.dp))

    Text(t("{0} radio(s)", count), style = MaterialTheme.typography.labelLarge)
}

@Composable
private fun RadioRow(controller: BrowserController, station: RadioStation) {
    val playing = station.url == controller.radioPlayingUrl
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = { controller.toggleRadioPlay(station) }) { Text(if (playing) "⏹" else "▶") }
        Column(Modifier.weight(1f)) {
            Text(station.name + if (station.custom) t(" (perso)") else "", maxLines = 1)
            val sub = buildString {
                if (station.country.isNotEmpty()) append(station.country)
                if (playing) {
                    if (isNotEmpty()) append(" · ")
                    append(t("En lecture"))
                }
            }
            if (sub.isNotEmpty()) Text(sub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        TextButton(onClick = { controller.toggleRadioFavorite(station) }) { Text(if (station.favorite) "★" else "☆") }
        if (station.custom) TextButton(onClick = { controller.removeCustomRadio(station.url) }) { Text("✕") }
    }
    HorizontalDivider()
}
