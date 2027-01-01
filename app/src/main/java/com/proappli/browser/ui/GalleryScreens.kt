package com.proappli.browser.ui

import android.Manifest
import android.app.Activity
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.view.SurfaceView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.proappli.browser.browser.BrowserController
import com.proappli.browser.browser.ImagesController
import com.proappli.browser.browser.LibraryController
import com.proappli.browser.data.MediaFile
import com.proappli.browser.data.Picture
import com.proappli.browser.data.SpeechModel
import com.proappli.browser.data.WebImage
import com.proappli.browser.data.t
import kotlinx.coroutines.delay

private fun Modifier.named(label: String) = semantics { contentDescription = label }
private fun clock(ms: Long): String { val s = ms / 1000; return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60) }

@Composable
private fun Head(text: String) = Text(text, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp).semantics { heading() })

@Composable
private fun Status(text: String) { if (text.isNotEmpty()) Text(text, Modifier.padding(vertical = 4.dp).semantics { liveRegion = LiveRegionMode.Polite }) }

/** Le dossier n'est pas encore choisi, ou il est absent. */
@Composable
private fun NeedFolder(controller: BrowserController, title: String) = Column(Modifier.fillMaxSize().padding(16.dp)) {
    Head(title)
    if (controller.files.busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 12.dp))
    Text(t("Choisissez d’abord votre dossier dans « Mes fichiers »."), Modifier.padding(vertical = 12.dp))
    Button(onClick = { controller.openInternal(controller.activeTabId, "pb://files") }, modifier = Modifier.fillMaxWidth()) { Text(t("Ouvrir Mes fichiers")) }
}

@Composable
private fun NameDialog(title: String, label: String, start: String, hint: String = "", close: () -> Unit, ok: (String) -> Unit) {
    var v by remember { mutableStateOf(start) }
    AlertDialog(
        onDismissRequest = close, title = { Text(title) },
        text = { Column { if (hint.isNotEmpty()) Text(hint); OutlinedTextField(v, { v = it }, label = { Text(label) }, singleLine = true, modifier = Modifier.fillMaxWidth()) } },
        confirmButton = { TextButton(enabled = v.isNotBlank(), onClick = { close(); ok(v) }) { Text(t("Valider")) } },
        dismissButton = { TextButton(onClick = close) { Text(t("Annuler")) } },
    )
}

@Composable
private fun DeleteDialog(what: String, close: () -> Unit, ok: () -> Unit) = AlertDialog(
    onDismissRequest = close, title = { Text(t("Effacer ?")) },
    text = { Text(t("{0} : effacé pour toujours de votre dossier, ici et dans Proappli Talk.", what)) },
    confirmButton = { TextButton(onClick = { close(); ok() }) { Text(t("Effacer")) } },
    dismissButton = { TextButton(onClick = close) { Text(t("Annuler")) } },
)

/** Lance la transcription d'un fichier ; demande d'abord l'accord pour télécharger le modèle. */
@Composable
fun rememberTranscribe(controller: BrowserController): (Uri?, String) -> Unit {
    var ask by remember { mutableStateOf<Pair<Uri, String>?>(null) }
    val notify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    fun go(uri: Uri, name: String) {
        if (Build.VERSION.SDK_INT >= 33) notify.launch(Manifest.permission.POST_NOTIFICATIONS)
        controller.transcribe.start(uri, name)
    }
    ask?.let { (uri, name) ->
        AlertDialog(
            onDismissRequest = { ask = null },
            title = { Text(t("Installer la transcription ?")) },
            text = {
                Text(t("Une seule fois, {0} Mo sont téléchargés (de préférence en Wi-Fi). Ensuite tout se fait sur ce téléphone : rien n’est envoyé sur Internet.\n\nLangues reconnues : français, anglais, allemand, espagnol. Le modèle vient de NVIDIA et suit ses conditions d’utilisation (NGC).", SpeechModel.MEGABYTES))
            },
            confirmButton = { TextButton(onClick = { ask = null; go(uri, name) }) { Text(t("Installer et transcrire")) } },
            dismissButton = { TextButton(onClick = { ask = null }) { Text(t("Annuler")) } },
        )
    }
    return { uri, name -> if (uri != null) { if (controller.transcribe.installed) go(uri, name) else ask = uri to name } }
}

@Composable
private fun TranscribeLine(controller: BrowserController) {
    val job = controller.transcribe
    if (job.status.isEmpty()) return
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(job.status, Modifier.weight(1f).semantics { if (!job.running) liveRegion = LiveRegionMode.Polite })
        if (job.running) OutlinedButton(onClick = { job.stop() }) { Text(t("Arrêter")) }
        else {
            job.done?.let { p -> Button(onClick = { controller.files.read(p); controller.openInternal(controller.activeTabId, "pb://files") }) { Text(t("Ouvrir le texte")) } }
            TextButton(onClick = { job.close() }) { Text(t("Fermer")) }
        }
    }
}

@Composable
private fun Thumb(images: ImagesController, path: String, video: Boolean, modifier: Modifier, label: String) {
    val b by produceState<Bitmap?>(null, path) { value = images.bitmap(path, ImagesController.THUMB, video) }
    Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
        b?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            ?: Text(if (label.isEmpty()) "🎬" else label, Modifier.padding(4.dp), style = MaterialTheme.typography.labelSmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
    }
}

// ---- Mes vidéos, Ma musique ----

@Composable
fun VideosScreen(controller: BrowserController) {
    val lib = controller.videos
    if (lib.now != null && controller.immersive) FullVideo(controller, lib) else LibraryScreen(controller, lib) { Head(t("Mes vidéos")) }
}

/** Liste et lecteur de music/ ou videos/. head : titre, ou onglets de la page Radios. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LibraryScreen(controller: BrowserController, lib: LibraryController, head: @Composable () -> Unit) {
    val music = lib.kind == "music"
    if (controller.files.folder == null) { NeedFolder(controller, if (music) t("Ma musique") else t("Mes vidéos")); return }
    LaunchedEffect(controller.files.folder) { lib.load() }
    val private = controller.tabs.firstOrNull { it.id == controller.activeTabId }?.isPrivate == true
    var naming by remember { mutableStateOf<MediaFile?>(null) }
    var deleting by remember { mutableStateOf<MediaFile?>(null) }
    val transcribe = rememberTranscribe(controller)
    val add = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { lib.add(it) }
    val list = lib.shown()
    Column(Modifier.fillMaxSize()) {
        if (lib.now != null) Player(controller, lib)
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
            item {
                Column {
                    head()
                    if (lib.items.isNotEmpty()) {
                        OutlinedTextField(lib.query, { lib.query = it }, label = { Text(t("Chercher dans cette liste")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { lib.playAll() }, enabled = list.isNotEmpty()) { Text(t("▶ Tout lire")) }
                            FilterChip(lib.shuffle, { lib.shuffle = !lib.shuffle }, { Text(t("Au hasard")) })
                            FilterChip(lib.loop, { lib.loop = !lib.loop }, { Text(t("En boucle")) })
                        }
                    }
                    if (!private) OutlinedButton(onClick = { add.launch(arrayOf(if (music) "audio/*" else "video/*")) }) { Text(if (music) t("Ajouter de la musique…") else t("Ajouter des vidéos…")) }
                    if (!private) TranscribeLine(controller)
                    if (lib.busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 6.dp))
                    Status(lib.status)
                    if (lib.items.isEmpty() && !lib.busy) Text(t("Rien ici pour le moment. Ajoutez des fichiers, ou enregistrez une vidéo avec « Enregistrer… » dans le menu ⋮."), Modifier.padding(vertical = 12.dp))
                    else if (list.isEmpty() && !lib.busy) Text(t("Aucun résultat."), Modifier.padding(vertical = 12.dp))
                }
            }
            items(list, key = { it.path }) { m ->
                var menu by remember { mutableStateOf(false) }
                val on = lib.now?.path == m.path
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f).clickable(onClickLabel = t("Lire")) { lib.play(m) }.semantics { selected = on }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (!music) Thumb(controller.images, m.path, true, Modifier.size(96.dp, 54.dp).clip(RoundedCornerShape(8.dp)).clearAndSetSemantics { }, "")
                        Column(Modifier.padding(horizontal = 10.dp)) {
                            Text((if (on) "▶ " else "") + m.title, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal, maxLines = 3, overflow = TextOverflow.Ellipsis)
                            if (m.folder.isNotEmpty()) Text(m.folder, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    TextButton(onClick = { menu = true }, modifier = Modifier.named(t("Actions pour {0}", m.title))) {
                        Text("⋮")
                        DropdownMenu(menu, { menu = false }) {
                            DropdownMenuItem({ Text(t("Ouvrir avec…")) }, { menu = false; controller.files.openWith(m.path) })
                            if (!private) {
                                DropdownMenuItem({ Text(t("Partager par un lien…")) }, { menu = false; controller.shareByLink(controller.files.uri(m.path), m.path.substringAfterLast('/')) })
                                if (controller.transcribe.supported && !controller.transcribe.running) DropdownMenuItem({ Text(t("Transcrire en texte")) }, { menu = false; transcribe(controller.files.uri(m.path), m.path.substringAfterLast('/')) })
                                DropdownMenuItem({ Text(t("Renommer")) }, { menu = false; naming = m })
                                DropdownMenuItem({ Text(t("Effacer")) }, { menu = false; deleting = m })
                            }
                        }
                    }
                }
                HorizontalDivider()
            }
            item { OutlinedButton(onClick = { controller.goHome() }, modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp)) { Text(t("Retour à l'accueil")) } }
        }
    }
    naming?.let { m -> NameDialog(t("Renommer"), t("Nom"), m.title, close = { naming = null }) { lib.rename(m, it) } }
    deleting?.let { m -> DeleteDialog(m.title, { deleting = null }) { lib.delete(m) } }
}

@Composable
private fun Surface(lib: LibraryController, modifier: Modifier) {
    val p = lib.player
    key(p) {
        if (p != null) AndroidView(factory = { SurfaceView(it).apply { keepScreenOn = true } }, update = { p.setVideoSurfaceView(it) }, onRelease = { p.clearVideoSurfaceView(it) }, modifier = modifier)
        else Box(modifier.background(Color.Black))
    }
}

@Composable
private fun Controls(lib: LibraryController) = Row(verticalAlignment = Alignment.CenterVertically) {
    TextButton(onClick = { lib.step(-1) }, modifier = Modifier.named(t("Précédent"))) { Text("⏮", color = Color.White) }
    TextButton(onClick = { lib.toggle() }, modifier = Modifier.named(if (lib.playing) t("Pause") else t("Lire"))) { Text(if (lib.playing) "⏸" else "▶", color = Color.White) }
    TextButton(onClick = { lib.step(1) }, modifier = Modifier.named(t("Suivant"))) { Text("⏭", color = Color.White) }
}

@Composable
private fun Seek(lib: LibraryController) {
    var drag by remember { mutableStateOf<Float?>(null) }
    val max = lib.length.coerceAtLeast(1).toFloat()
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        val where = "${clock(drag?.toLong() ?: lib.position)} / ${clock(lib.length)}"
        Slider(
            value = (drag ?: lib.position.toFloat()).coerceIn(0f, max), onValueChange = { drag = it }, valueRange = 0f..max,
            onValueChangeFinished = { drag?.let { lib.seek(it.toLong()) }; drag = null }, modifier = Modifier.weight(1f).named(t("Position dans la lecture")),
        )
        Text(where, color = Color.White, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = 8.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Player(controller: BrowserController, lib: LibraryController) = Column(Modifier.background(Color.Black)) {
    if (lib.kind != "music") Box(Modifier.fillMaxWidth().heightIn(max = 300.dp).clickable(onClickLabel = t("Lire ou mettre en pause")) { lib.toggle() }, contentAlignment = Alignment.Center) { Surface(lib, Modifier.aspectRatio(lib.ratio.coerceIn(0.5f, 3f))) }
    Text(lib.now?.title ?: "", color = Color.White, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
    Seek(lib)
    FlowRow(Modifier.padding(horizontal = 6.dp)) {
        Controls(lib)
        if (lib.kind != "music") TextButton(onClick = { controller.enterImmersive() }) { Text(t("Plein écran"), color = Color.White) }
        TextButton(onClick = { lib.stop() }) { Text(t("✕ Fermer"), color = Color.White) }
    }
}

@Composable
private fun FullVideo(controller: BrowserController, lib: LibraryController) {
    val activity = LocalContext.current as? Activity
    val wide = lib.ratio >= 1f
    DisposableEffect(wide) {
        activity?.requestedOrientation = if (wide) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
        onDispose { activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
    }
    var bar by remember { mutableStateOf(1) }       // boutons : cachés au bout de 5 s, un toucher les ramène
    LaunchedEffect(bar) { if (bar > 0) { delay(5000); bar = 0 } }
    Box(Modifier.fillMaxSize().background(Color.Black).clickable(onClickLabel = t("Afficher les boutons")) { bar++ }, contentAlignment = Alignment.Center) {
        Surface(lib, Modifier.aspectRatio(lib.ratio.coerceIn(0.3f, 3.5f)))
        if (bar > 0) Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color(0xB0000000)).padding(8.dp)) {
            Seek(lib)
            Row { Controls(lib); TextButton(onClick = { controller.exitImmersive() }) { Text(t("Quitter le plein écran"), color = Color.White) } }
        }
    }
}

// ---- Mes images ----

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun ImagesScreen(controller: BrowserController) {
    val im = controller.images
    if (controller.files.folder == null) { NeedFolder(controller, t("Mes images")); return }
    LaunchedEffect(controller.files.folder) { im.load() }
    val private = controller.tabs.firstOrNull { it.id == controller.activeTabId }?.isPrivate == true
    val list = im.shown()
    im.all.firstOrNull { it.path == im.viewed }?.let { Viewer(controller, im, it, list, private); return }
    im.found?.let { WebResults(controller, im, it, private); return }

    var ask by remember { mutableStateOf("") }
    val add = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { im.add(it) }
    val filtered = im.query.isNotBlank() || im.tag.isNotEmpty()
    val below = im.albums.filter { it.substringBeforeLast('/', "") == im.album }
    LazyVerticalGrid(GridCells.Adaptive(104.dp), Modifier.fillMaxSize().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column {
                Head(if (im.album.isEmpty() || filtered) t("Mes images") else im.album.replace("/", " › "))
                OutlinedTextField(im.query, { im.query = it; im.tag = "" }, label = { Text(t("Chercher : nom, album, étiquette, description")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (im.query.isNotBlank()) Button(onClick = { im.searchWeb(im.query) }) { Text(t("Chercher des images libres sur le web")) }
                    if (im.album.isNotEmpty() || filtered) OutlinedButton(onClick = { im.back() }) { Text(t("↑ Remonter")) }
                    if (!private && !filtered) {
                        OutlinedButton(onClick = { add.launch(arrayOf("image/*")) }) { Text(t("Ajouter des images…")) }
                        OutlinedButton(onClick = { ask = "album" }) { Text(t("Nouvel album")) }
                    }
                }
                val tags = im.tags()
                if (tags.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { tags.forEach { x -> FilterChip(im.tag == x, { im.query = ""; im.tag = if (im.tag == x) "" else x }, { Text("#$x") }) } }
                if (!filtered) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    below.forEach { a -> OutlinedButton(onClick = { im.show(a) }) { Text("📁 ${a.substringAfterLast('/')} (${im.all.count { it.album == a || it.album.startsWith("$a/") }})") } }
                }
                if (im.chosen.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(t("{0} choisie(s)", im.chosen.size), Modifier.padding(vertical = 12.dp).semantics { liveRegion = LiveRegionMode.Polite }, fontWeight = FontWeight.Bold)
                    OutlinedButton(onClick = { im.chosen = list.map { it.path }.toSet() }) { Text(t("Tout choisir")) }
                    OutlinedButton(onClick = { im.shareChosen() }) { Text(t("Partager")) }
                    if (!private) {
                        OutlinedButton(onClick = { ask = "tags" }) { Text(t("Étiquettes…")) }
                        OutlinedButton(onClick = { ask = "move" }) { Text(t("Déplacer…")) }
                        OutlinedButton(onClick = { ask = "delete" }) { Text(t("Effacer")) }
                    }
                    OutlinedButton(onClick = { im.chosen = emptySet() }) { Text(t("Annuler")) }
                } else if (list.isNotEmpty()) Text(t("{0} image(s). Appui long pour en choisir plusieurs.", list.size), Modifier.padding(vertical = 6.dp), style = MaterialTheme.typography.bodySmall)
                if (im.busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 6.dp))
                Status(im.status)
                if (list.isEmpty() && !im.busy) Text(if (filtered) t("Aucune image trouvée ici.") else if (below.isEmpty()) t("Aucune image dans cet album.") else "", Modifier.padding(vertical = 8.dp))
            }
        }
        items(list, key = { it.path }) { p ->
            val on = p.path in im.chosen
            val pick = { im.chosen = if (on) im.chosen - p.path else im.chosen + p.path }
            Box(
                Modifier.aspectRatio(1f).clip(RoundedCornerShape(8.dp))
                    .combinedClickable(onLongClickLabel = t("Choisir"), onLongClick = pick, onClick = { if (im.chosen.isEmpty()) im.viewed = p.path else pick() })
                    .then(if (on) Modifier.border(4.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(8.dp)) else Modifier)
                    .clearAndSetSemantics { contentDescription = p.text.ifEmpty { p.title }; selected = on },
            ) {
                Thumb(im, p.path, false, Modifier.fillMaxSize(), p.title)
                if (on) Text("✓", Modifier.align(Alignment.TopEnd).background(MaterialTheme.colorScheme.primary).padding(horizontal = 6.dp), color = MaterialTheme.colorScheme.onPrimary)
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) { OutlinedButton(onClick = { controller.goHome() }, modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp)) { Text(t("Retour à l'accueil")) } }
    }
    when (ask) {
        "album" -> NameDialog(t("Nouvel album"), t("Nom"), "", close = { ask = "" }) { im.newAlbum(it) }
        "tags" -> NameDialog(t("Ajouter des étiquettes"), t("Étiquettes"), "", t("Séparez-les par des virgules."), { ask = "" }) { im.addTags(it) }
        "move" -> AlbumDialog(im, { ask = "" }) { im.moveChosen(it) }
        "delete" -> DeleteDialog(t("{0} image(s)", im.chosen.size), { ask = "" }) { im.deleteChosen() }
    }
}

@Composable
private fun AlbumDialog(im: ImagesController, close: () -> Unit, ok: (String) -> Unit) = AlertDialog(
    onDismissRequest = close, title = { Text(t("Déplacer vers…")) },
    text = {
        LazyColumn(Modifier.heightIn(max = 400.dp)) {
            items(listOf("") + im.albums) { a -> TextButton(onClick = { close(); ok(a) }, modifier = Modifier.fillMaxWidth()) { Text(if (a.isEmpty()) t("Mes images (sans album)") else a.replace("/", " › "), Modifier.fillMaxWidth()) } }
        }
    },
    confirmButton = { TextButton(onClick = close) { Text(t("Annuler")) } },
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Viewer(controller: BrowserController, im: ImagesController, p: Picture, list: List<Picture>, private: Boolean) {
    var ask by remember { mutableStateOf("") }
    var zoom by remember(p.path) { mutableStateOf(1f) }
    var x by remember(p.path) { mutableStateOf(0f) }
    var y by remember(p.path) { mutableStateOf(0f) }
    var turn by remember(p.path) { mutableStateOf(0f) }
    var failed by remember(p.path) { mutableStateOf(false) }
    val b by produceState<Bitmap?>(null, p.path) { value = im.bitmap(p.path, 2048); failed = value == null }
    val i = list.indexOfFirst { it.path == p.path }
    Column(Modifier.fillMaxSize()) {
        Box(
            Modifier.fillMaxWidth().weight(1f).background(Color.Black).clip(RoundedCornerShape(0.dp))
                .pointerInput(p.path) { detectTransformGestures { _, pan, z, _ -> zoom = (zoom * z).coerceIn(1f, 8f); if (zoom > 1f) { x += pan.x; y += pan.y } else { x = 0f; y = 0f } } },
            contentAlignment = Alignment.Center,
        ) {
            b?.let { Image(it.asImageBitmap(), p.text.ifEmpty { p.title }, Modifier.fillMaxSize().graphicsLayer { scaleX = zoom; scaleY = zoom; translationX = x; translationY = y; rotationZ = turn }, contentScale = ContentScale.Fit) }
                ?: Text(if (failed) t("Ce téléphone ne sait pas afficher cette image. Essayez « Ouvrir avec… ».") else t("Chargement…"), color = Color.White, modifier = Modifier.padding(16.dp))
        }
        Column(Modifier.heightIn(max = 280.dp).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
            Text(p.title, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp).semantics { heading() })
            if (p.text.isNotEmpty()) Text(p.text)
            if (p.tags.isNotEmpty()) Text(p.tags.joinToString("  ") { "#$it" }, style = MaterialTheme.typography.bodySmall)
            if (p.source.isNotEmpty()) Text(t("Source : {0}", p.source), style = MaterialTheme.typography.bodySmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { im.viewed = "" }) { Text(t("Retour")) }
                OutlinedButton(onClick = { im.viewed = list[i - 1].path }, enabled = i > 0, modifier = Modifier.named(t("Image précédente"))) { Text("◀") }
                OutlinedButton(onClick = { im.viewed = list[i + 1].path }, enabled = i in 0 until list.size - 1, modifier = Modifier.named(t("Image suivante"))) { Text("▶") }
                OutlinedButton(onClick = { turn += 90f }) { Text(t("Tourner")) }
                OutlinedButton(onClick = { im.share(listOf(p)) }) { Text(t("Partager")) }
                OutlinedButton(onClick = { controller.files.openWith(p.path) }) { Text(t("Ouvrir avec…")) }
                if (!private) {
                    OutlinedButton(onClick = { controller.shareByLink(controller.files.uri(p.path), p.path.substringAfterLast('/')) }) { Text(t("Partager par un lien…")) }
                    OutlinedButton(onClick = { ask = "edit" }) { Text(t("Description et étiquettes")) }
                    OutlinedButton(onClick = { ask = "move" }) { Text(t("Déplacer…")) }
                    OutlinedButton(onClick = { ask = "delete" }) { Text(t("Effacer")) }
                }
            }
        }
    }
    when (ask) {
        "move" -> AlbumDialog(im, { ask = "" }) { im.move(listOf(p), it) }
        "delete" -> DeleteDialog(p.title, { ask = "" }) { im.delete(listOf(p)) }
        "edit" -> {
            var text by remember { mutableStateOf(p.text) }
            var tags by remember { mutableStateOf(p.tags.joinToString(", ")) }
            AlertDialog(
                onDismissRequest = { ask = "" }, title = { Text(p.title) },
                text = {
                    Column {
                        OutlinedTextField(text, { text = it.take(2000) }, label = { Text(t("Description")) }, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(tags, { tags = it }, label = { Text(t("Étiquettes, séparées par des virgules")) }, modifier = Modifier.fillMaxWidth())
                    }
                },
                confirmButton = { TextButton(onClick = { ask = ""; im.edit(p, tags, text) }) { Text(t("Enregistrer")) } },
                dismissButton = { TextButton(onClick = { ask = "" }) { Text(t("Annuler")) } },
            )
        }
    }
}

@Composable
private fun WebResults(controller: BrowserController, im: ImagesController, found: List<WebImage>, private: Boolean) {
    LazyVerticalGrid(GridCells.Adaptive(150.dp), Modifier.fillMaxSize().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column {
                Head(t("Images libres du web"))
                Text(t("Trouvées par Openverse. Vérifiez la licence avant de les publier : l’auteur et la source sont gardés avec l’image."), style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = { im.back() }) { Text(t("Retour à mes images")) }
                if (im.webBusy) LinearProgressIndicator(Modifier.fillMaxWidth())
                Status(im.webStatus)
            }
        }
        items(found) { w ->
            Column {
                val b by produceState<Bitmap?>(null, w.thumb) { value = im.webThumb(w) }
                Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) { b?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } }
                Text(w.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
                Text(listOf(w.by, w.licence).filter { it.isNotEmpty() }.joinToString(" · "), maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                Row {
                    if (!private) TextButton(onClick = { im.saveWeb(w) }, enabled = w.url !in im.saved, modifier = Modifier.named(t("Enregistrer {0}", w.title))) { Text(if (w.url in im.saved) "✓" else t("Enregistrer")) }
                    if (w.page.isNotEmpty()) TextButton(onClick = { controller.newTab(isPrivate = private, url = w.page) }, modifier = Modifier.named(t("Page de {0}", w.title))) { Text("↗") }
                }
            }
        }
        if (im.more && !im.webBusy) item(span = { GridItemSpan(maxLineSpan) }) { Button(onClick = { im.nextPage() }) { Text(t("Plus d’images")) } }
    }
}
