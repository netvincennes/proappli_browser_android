package com.proappli.browser.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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

/** Radios web (pb://music) : presets du bureau + radios personnelles dans profiles/default/radios.json. */
@Composable
fun MusicScreen(controller: BrowserController) {
    var podcasts by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { controller.loadRadios() }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        Text("Radios et podcasts", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        TabRow(selectedTabIndex = if (podcasts) 1 else 0) {
            Tab(selected = !podcasts, onClick = { podcasts = false }, text = { Text("Radios") })
            Tab(selected = podcasts, onClick = { podcasts = true }, text = { Text("Podcasts") })
        }
        Spacer(Modifier.height(8.dp))
        if (!podcasts) Text(
            "Webradios publiques (presets du bureau). Lecture en avant-plan dans l'application ; ★ pour épingler, " +
                "radios personnelles enregistrées dans radios.json.",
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
                    Button(onClick = { controller.stopRadio() }) { Text("Arrêter") }
                }
                EpisodeControls(controller)
                }
            }
            Spacer(Modifier.height(8.dp))
        } ?: controller.radioStatus?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(4.dp))
        }

        if (podcasts) PodcastsPanel(controller) else RadioList(controller)
        Spacer(Modifier.height(16.dp))
        OutlinedButton(onClick = { controller.goHome() }, modifier = Modifier.fillMaxWidth()) {
            Text("Retour à l'accueil")
        }
    }
}

@Composable
private fun RadioList(controller: BrowserController) {
    var query by remember { mutableStateOf("") }
    var newName by remember { mutableStateOf("") }
    var newUrl by remember { mutableStateOf("") }
    val playingUrl = controller.radioPlayingUrl
    OutlinedTextField(
        value = query,
        onValueChange = { query = it },
        placeholder = { Text("Filtrer (nom, pays…)") },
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
            Text("Ajouter une radio", style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(
                value = newName, onValueChange = { newName = it },
                label = { Text("Nom") }, modifier = Modifier.fillMaxWidth(), singleLine = true,
            )
            OutlinedTextField(
                value = newUrl, onValueChange = { newUrl = it },
                label = { Text("Flux (https://…mp3 ou .m3u8)") }, modifier = Modifier.fillMaxWidth(), singleLine = true,
            )
            Spacer(Modifier.height(6.dp))
            Button(
                onClick = { if (controller.addCustomRadio(newName, newUrl)) { newName = ""; newUrl = "" } },
                enabled = newUrl.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Ajouter") }
        }
    }
    Spacer(Modifier.height(12.dp))

    val q = query.trim().lowercase()
    val list = controller.radios.filter {
        q.isEmpty() || it.name.lowercase().contains(q) || it.country.lowercase().contains(q)
    }
    Text("${list.size} radio(s)", style = MaterialTheme.typography.labelLarge)
    list.forEach { station ->
        val playing = station.url == playingUrl
        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { controller.toggleRadioPlay(station) }) { Text(if (playing) "⏹" else "▶") }
            Column(Modifier.weight(1f)) {
                Text(station.name + if (station.custom) " (perso)" else "", maxLines = 1)
                val sub = buildString {
                    if (station.country.isNotEmpty()) append(station.country)
                    if (playing) {
                        if (isNotEmpty()) append(" · ")
                        append("En lecture")
                    }
                }
                if (sub.isNotEmpty()) Text(sub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TextButton(onClick = { controller.toggleRadioFavorite(station) }) { Text(if (station.favorite) "★" else "☆") }
            if (station.custom) TextButton(onClick = { controller.removeCustomRadio(station.url) }) { Text("✕") }
        }
        HorizontalDivider()
    }
}
