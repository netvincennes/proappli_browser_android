package com.proappli.browser.ui

import android.app.Activity
import android.content.pm.ActivityInfo
import android.view.SurfaceView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.proappli.browser.browser.BrowserController
import com.proappli.browser.browser.TvController
import com.proappli.browser.data.Iptv
import com.proappli.browser.data.TvChannel
import com.proappli.browser.data.TvShow
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val HOUR = DateTimeFormatter.ofPattern("HH:mm")
private fun hour(t: Long) = Instant.ofEpochSecond(t).atZone(ZoneId.systemDefault()).format(HOUR)
private fun Modifier.named(label: String) = this.semantics { contentDescription = label }

/** Télévision en direct (pb://tv) : chaînes par pays, langue ou thème, programme, favoris, flux ajoutés. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TvScreen(controller: BrowserController) {
    val tv = controller.tv
    val private = controller.tabs.firstOrNull { it.id == controller.activeTabId }?.isPrivate == true
    if (tv.playing != null && controller.immersive) {
        FullscreenTv(controller, tv)
        return
    }
    var choose by remember { mutableStateOf(false) }
    val list = tv.visible()
    Column(Modifier.fillMaxSize()) {
        if (tv.playing != null) SmallPlayer(controller, tv)
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
            item(key = "tete") {
                Column {
                    Text("TV en direct", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp).semantics { heading() })
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { choose = true }, modifier = Modifier.named("Pays ou liste : ${tv.sourceLabel()}. Changer")) { Text(tv.sourceLabel()) }
                        OutlinedButton(onClick = { tv.tonight = !tv.tonight }) { Text(if (tv.tonight) "Voir maintenant" else "Voir ce soir") }
                    }
                    OutlinedTextField(
                        value = tv.query, onValueChange = { tv.search(it.take(60)) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                        label = { Text("Chercher : chaîne, émission, thème") },
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = tv.showDead, onCheckedChange = { tv.showDead = it }, modifier = Modifier.named("Montrer aussi les chaînes qui ne répondent pas"))
                        Text("Montrer aussi celles qui ne répondent pas", style = MaterialTheme.typography.bodySmall)
                    }
                    Text(tv.status, style = MaterialTheme.typography.bodySmall)
                    if (tv.busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 8.dp))
                    if (list.isEmpty() && tv.query.isNotBlank() && !tv.busy) Text("Aucune chaîne trouvée.", Modifier.padding(vertical = 12.dp))
                }
            }
            items(list, key = { it.key }) { c -> ChannelRow(tv, c, private) }
            item(key = "pied") { TvFooter(controller, tv, private) }
        }
    }
    if (choose) SourceDialog(tv, private) { choose = false }
}

@Composable
private fun ChannelRow(tv: TvController, c: TvChannel, private: Boolean) {
    val now = System.currentTimeMillis() / 1000
    val (cur, next) = remember(c, tv.tonight, now / 60) { if (tv.tonight) Iptv.tonight(c.shows) else Iptv.at(c.shows, now) }
    val fav = tv.favorites[c.key] == true
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Logo(tv, c)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(c.name, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (cur != null) {
                Text(listOf("${hour(cur.start)} – ${hour(cur.end)}", cur.genre).filter { it.isNotEmpty() }.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                Text(cur.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (!tv.tonight) Progress(cur, now)
            } else if (c.group.isNotEmpty() && c.group != "TNT") {
                Text(c.group.replace(";", ", "), style = MaterialTheme.typography.bodySmall)
            }
            if (next != null) Text("Puis ${hour(next.start)} · ${next.title}", style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (c.geo) Text("réservée à certains pays", style = MaterialTheme.typography.bodySmall)
            if (tv.works[c.key] == false) Text("ne répond pas", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
        TextButton(onClick = { tv.toggleFavorite(c, private) }, modifier = Modifier.named((if (fav) "Retirer des favoris : " else "Ajouter aux favoris : ") + c.name)) {
            Text(if (fav) "★" else "☆", fontSize = 20.sp)
        }
        Button(onClick = { tv.play(c) }, modifier = Modifier.named("Regarder ${c.name}")) { Text("▶") }
    }
    if (tv.source == "mine" && !private) TextButton(onClick = { tv.remove(c) }, modifier = Modifier.named("Retirer ${c.name}")) { Text("Retirer") }
    HorizontalDivider()
}

@Composable
private fun Progress(s: TvShow, now: Long) = LinearProgressIndicator(
    progress = { ((now - s.start).toFloat() / maxOf(1, s.end - s.start)).coerceIn(0f, 1f) },
    modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp).height(4.dp).clearAndSetSemantics { },
)

@Composable
private fun Logo(tv: TvController, c: TvChannel) {
    val img by produceState<android.graphics.Bitmap?>(null, c.logo) { value = tv.logo(c.logo) }
    Box(Modifier.size(58.dp, 42.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFFE9EDF3)).clearAndSetSemantics { }, contentAlignment = Alignment.Center) {
        val b = img
        if (b != null) Image(b.asImageBitmap(), null, Modifier.padding(3.dp)) else Text(c.name.take(6), fontSize = 10.sp, color = Color(0xFF333333), maxLines = 1)
    }
}

@Composable
private fun Video(tv: TvController, modifier: Modifier) {
    val p = tv.player
    key(p) {
        if (p != null) AndroidView(
            factory = { SurfaceView(it).apply { keepScreenOn = true; contentDescription = "Image de la télévision" } },
            update = { p.setVideoSurfaceView(it) },
            onRelease = { p.clearVideoSurfaceView(it) },
            modifier = modifier,
        ) else Box(modifier.background(Color.Black))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SmallPlayer(controller: BrowserController, tv: TvController) {
    val c = tv.playing ?: return
    Column(Modifier.background(Color.Black)) {
        Box(Modifier.fillMaxWidth().heightIn(max = 300.dp), contentAlignment = Alignment.Center) { Video(tv, Modifier.aspectRatio(tv.ratio.coerceIn(1f, 2.5f))) }
        val show = Iptv.at(c.shows, System.currentTimeMillis() / 1000).first?.title
        Text(
            c.name + (if (show != null) " — $show" else ""), color = Color.White, fontWeight = FontWeight.Bold,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 12.dp),
        )
        Text(tv.playStatus, color = Color.White, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 12.dp).semantics { liveRegion = LiveRegionMode.Polite })
        FlowRow(Modifier.padding(horizontal = 6.dp)) {
            TextButton(onClick = { controller.enterImmersive() }) { Text("Plein écran", color = Color.White) }
            TextButton(onClick = { tv.zap(-1) }, modifier = Modifier.named("Chaîne précédente")) { Text("◀ Chaîne", color = Color.White) }
            TextButton(onClick = { tv.zap(1) }, modifier = Modifier.named("Chaîne suivante")) { Text("Chaîne ▶", color = Color.White) }
            TextButton(onClick = { tv.toggleMute() }) { Text(if (tv.muted) "Remettre le son" else "Couper le son", color = Color.White) }
            TextButton(onClick = { tv.stop() }) { Text("Fermer", color = Color.White) }
        }
    }
}

@Composable
private fun FullscreenTv(controller: BrowserController, tv: TvController) {
    val activity = LocalContext.current as? Activity
    DisposableEffect(Unit) {
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        onDispose { activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
    }
    var bar by remember { mutableStateOf(1) }        // boutons : cachés au bout de 5 s, un toucher les ramène
    LaunchedEffect(bar) { if (bar > 0) { delay(5000); bar = 0 } }
    Box(
        Modifier.fillMaxSize().background(Color.Black).clickable(onClickLabel = "Afficher les boutons") { bar++ }, contentAlignment = Alignment.Center,
    ) {
        Video(tv, Modifier.aspectRatio(tv.ratio.coerceIn(0.5f, 3f)))
        if (bar > 0) Row(Modifier.align(Alignment.TopEnd).padding(12.dp).background(Color(0xB0000000), RoundedCornerShape(12.dp))) {
            TextButton(onClick = { bar++; tv.zap(-1) }, modifier = Modifier.named("Chaîne précédente")) { Text("◀ Chaîne", color = Color.White) }
            TextButton(onClick = { bar++; tv.zap(1) }, modifier = Modifier.named("Chaîne suivante")) { Text("Chaîne ▶", color = Color.White) }
            TextButton(onClick = { controller.exitImmersive() }) { Text("Quitter le plein écran", color = Color.White) }
        }
        if (tv.playStatus != "En direct") Text(
            tv.playStatus, color = Color.White, modifier = Modifier.align(Alignment.BottomCenter).padding(24.dp).semantics { liveRegion = LiveRegionMode.Polite },
        )
    }
}

@Composable
private fun SourceDialog(tv: TvController, private: Boolean, close: () -> Unit) {
    var q by remember { mutableStateOf("") }
    val want = Iptv.plain(q.trim())
    val found = tv.sources.filter { want.isEmpty() || want in Iptv.plain(it.label) }
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Pays ou liste") },
        text = {
            Column {
                OutlinedTextField(value = q, onValueChange = { q = it }, label = { Text("Chercher un pays, une langue…") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    found.groupBy { it.section }.forEach { (section, rows) ->
                        item { Text(section, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 10.dp).semantics { heading() }) }
                        items(rows, key = { it.code }) { s ->
                            TextButton(onClick = { close(); tv.show(s.code, private) }, modifier = Modifier.fillMaxWidth()) {
                                Text(s.label, Modifier.fillMaxWidth(), fontWeight = if (s.code == tv.source) FontWeight.Bold else FontWeight.Normal)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = close) { Text("Fermer") } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TvFooter(controller: BrowserController, tv: TvController, private: Boolean) {
    var name by rememberSaveable { mutableStateOf("") }
    var url by rememberSaveable { mutableStateOf("") }
    Column(Modifier.padding(vertical = 16.dp)) {
        if (tv.source.startsWith("l:") && !private) OutlinedButton(onClick = { tv.remove(null) }) { Text("Retirer cette liste") }
        Text("Ajouter un flux ou une liste IPTV", style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
        OutlinedTextField(value = url, onValueChange = { url = it }, label = { Text("Adresse (.m3u ou .m3u8)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Nom (facultatif)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Button(onClick = { tv.add(name, url, private) { name = ""; url = "" } }, enabled = url.isNotBlank(), modifier = Modifier.padding(vertical = 6.dp)) { Text("Ajouter") }
        Text("Autres sites", style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Famelack" to "https://famelack.com/", "m3u-ip.tv" to "https://m3u-ip.tv/browser/", "Tunarr" to "https://tunarr.com/", "ErsatzTV" to "https://ersatztv.org/")
                .forEach { (n, u) -> OutlinedButton(onClick = { controller.newTab(isPrivate = private, url = u) }) { Text(n) } }
        }
        Text(
            "La télévision consomme beaucoup de données : préférez le Wi-Fi. Chaînes : listes publiques iptv-org, Free-TV et TVradioZap. " +
                "Programme (France) : xmltvfr.fr. ProAppli n’héberge aucune chaîne.",
            style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 10.dp),
        )
        OutlinedButton(onClick = { controller.goHome() }, modifier = Modifier.fillMaxWidth()) { Text("Retour à l'accueil") }
    }
}
