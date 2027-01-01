package com.proappli.browser.ui

import com.proappli.browser.data.I18n
import android.Manifest
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.proappli.browser.browser.BrowserController
import com.proappli.browser.browser.FilesController
import com.proappli.browser.data.FileEntry
import com.proappli.browser.data.SpeechModel
import com.proappli.browser.data.Transcript
import com.proappli.browser.data.UserFolder
import com.proappli.browser.data.t

private val LABELS = mapOf(
    "documents" to "Projets et documents", "books" to "Livres", "images" to "Images", "videos" to "Vidéos", "music" to "Musique",
    "webpages" to "Pages web", "bookmarks" to "Marque-pages", "databases" to "Bases de données", "bookmarks/daily" to "Tous les jours (daily)",
)

private fun label(e: FileEntry) = LABELS[e.path]?.let { I18n.text(it) } ?: e.name.removeSuffix(".url")

private fun icon(e: FileEntry) = when {
    e.dir -> "📁"
    e.name.endsWith(".url", true) -> "🔗"
    e.name.endsWith(".epub", true) -> "📖"
    UserFolder.isText(e.name) -> "📄"
    e.name.substringAfterLast('.').lowercase() in setOf("jpg", "jpeg", "png", "webp", "gif", "svg") -> "🖼"
    e.name.substringAfterLast('.').lowercase() in setOf("mp4", "mkv", "webm", "avi", "mov") -> "🎬"
    e.name.substringAfterLast('.').lowercase() in setOf("mp3", "ogg", "flac", "wav", "m4a", "opus") -> "🎵"
    else -> "📎"
}

/** Mes fichiers (pb://files) : le dossier proappli/monapp, commun avec Proappli Talk. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FilesScreen(controller: BrowserController) {
    val files = controller.files
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { if (it != null) files.choose(it) }
    if (files.folder == null) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
            Title(t("Mes fichiers"))
            if (files.busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 12.dp))
            if (files.status.isNotEmpty()) Text(files.status, color = MaterialTheme.colorScheme.error)
            Text(
                t("Choisissez le dossier où ranger vos livres, liens, projets et images. Vous pourrez l’ouvrir avec n’importe quel gestionnaire de fichiers, et il reste là si vous désinstallez l’application.\n\n• Vous utilisez Proappli Talk ? Choisissez le même dossier que dans Talk.\n• Sinon : ouvrez « Documents », créez un dossier « proappli », puis touchez « Utiliser ce dossier ».\n\nVos livres et favoris actuels y seront copiés. Vos clés et mots de passe n’y vont jamais."),
                Modifier.padding(vertical = 10.dp),
            )
            Button(onClick = { pick.launch(null) }, modifier = Modifier.fillMaxWidth()) { Text(if (files.chosen) t("Choisir un autre dossier") else t("Choisir mon dossier")) }
            if (files.chosen) OutlinedButton(onClick = { files.open() }, modifier = Modifier.fillMaxWidth()) { Text(t("Réessayer")) }
            OutlinedButton(onClick = { controller.goHome() }, modifier = Modifier.fillMaxWidth()) { Text(t("Retour à l'accueil")) }
        }
        return
    }
    files.text?.let { (path, text) ->
        Column(Modifier.fillMaxSize().padding(12.dp)) {
            Title(path.substringAfterLast('/'))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { files.up() }) { Text(t("Retour aux fichiers")) }
                OutlinedButton(onClick = { files.openWith(path) }) { Text(t("Ouvrir avec…")) }
            }
            SelectionContainer(Modifier.verticalScroll(rememberScrollState())) { Text(if (Transcript.isTranscript(path)) Transcript.readable(text) else text, Modifier.padding(vertical = 10.dp)) }
        }
        return
    }

    val private = controller.tabs.firstOrNull { it.id == controller.activeTabId }?.isPrivate == true
    var q by rememberSaveable { mutableStateOf("") }
    var naming by remember { mutableStateOf<Pair<String, FileEntry?>?>(null) }
    var deleting by remember { mutableStateOf<FileEntry?>(null) }
    val tr = controller.transcribe
    var toText by remember { mutableStateOf<Pair<Uri, String>?>(null) }
    var forget by remember { mutableStateOf(false) }
    val notify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    fun transcribe(uri: Uri, name: String) {
        if (Build.VERSION.SDK_INT >= 33) notify.launch(Manifest.permission.POST_NOTIFICATIONS)
        tr.start(uri, name)
    }
    fun wanted(uri: Uri?, name: String) { if (uri != null) { if (tr.installed) transcribe(uri, name) else toText = uri to name } }
    val media = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { if (it != null) wanted(it, files.nameOf(it)) }
    val add = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { if (it != null) files.import(it) }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        item {
            Column {
                Title(if (files.path.isEmpty()) t("Mes fichiers") else LABELS[files.path]?.let { I18n.text(it) } ?: files.path.substringAfterLast('/'))
                if (files.path.isNotEmpty()) Text(files.path.replace("/", " › "), style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    value = q, onValueChange = { q = it }, label = { Text(t("Chercher dans tous mes fichiers")) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { files.search(q) }),
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { files.search(q) }, enabled = q.isNotBlank()) { Text(t("Chercher")) }
                    if (!private && tr.supported && !tr.running) OutlinedButton(onClick = { media.launch(arrayOf("audio/*", "video/*")) }) { Text(t("📝 Son ou vidéo en texte")) }
                    if (files.path.isNotEmpty() || files.found.isNotEmpty()) OutlinedButton(onClick = { q = ""; files.up() }) { Text(t("↑ Remonter")) }
                    if (!private) {
                        OutlinedButton(onClick = { naming = "" to null }) { Text(t("Nouveau projet")) }
                        if (files.path.isNotEmpty() && files.found.isEmpty()) OutlinedButton(onClick = { add.launch(arrayOf("*/*")) }) { Text(t("Ajouter un fichier")) }
                    }
                }
                if (tr.status.isNotEmpty() && !private) Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                    Text(tr.status, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { if (!tr.running) liveRegion = LiveRegionMode.Polite })
                    if (tr.running) {
                        if (tr.percent >= 0) LinearProgressIndicator(progress = { tr.percent / 100f }, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp))
                        else LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 6.dp))
                        Text(t("Vous pouvez éteindre l’écran ou changer d’application."), style = MaterialTheme.typography.bodySmall)
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (tr.running) OutlinedButton(onClick = { tr.stop() }) { Text(t("Arrêter")) }
                        else {
                            tr.done?.let { p -> Button(onClick = { files.read(p) }) { Text(t("Ouvrir le texte")) } }
                            OutlinedButton(onClick = { tr.close() }) { Text(t("Fermer")) }
                        }
                    }
                }
                if (files.busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 6.dp))
                if (files.status.isNotEmpty()) Text(files.status)
                if (files.entries.isEmpty() && !files.busy && files.found.isEmpty()) Text(t("Ce dossier est vide."), Modifier.padding(vertical = 12.dp))
            }
        }
        items(files.entries, key = { it.path }) { e ->
            var menu by remember { mutableStateOf(false) }
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(
                    Modifier.weight(1f).clickable {
                        files.openFile(e, { controller.newTab(isPrivate = private, url = it) }) { controller.openInternal(controller.activeTabId, "pb://books") }
                    }.padding(vertical = 10.dp)
                ) {
                    Text("${icon(e)}  ${label(e)}")
                    if (files.found.isNotEmpty()) Text(e.path, style = MaterialTheme.typography.bodySmall)
                }
                if (!e.dir && !private && tr.supported && Transcript.isMedia(e.name)) TextButton(
                    onClick = { wanted(files.uri(e.path), e.name) }, enabled = !tr.running, modifier = Modifier.semantics { contentDescription = t("Transcrire {0} en texte", label(e)) },
                ) { Text("📝") }
                if (!FilesController.fixed(e) && !private) TextButton(
                    onClick = { menu = true }, modifier = Modifier.semantics { contentDescription = t("Actions pour {0}", label(e)) },
                ) {
                    Text("⋮")
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        if (!e.dir) DropdownMenuItem(text = { Text(t("Ouvrir avec…")) }, onClick = { menu = false; files.openWith(e.path) })
                        if (!e.dir) DropdownMenuItem(text = { Text(t("Partager par un lien…")) }, onClick = { menu = false; controller.shareByLink(files.uri(e.path), e.name) })
                        DropdownMenuItem(text = { Text(t("Renommer")) }, onClick = { menu = false; naming = e.name.let { if (e.dir) it else it.substringBeforeLast('.') } to e })
                        DropdownMenuItem(text = { Text(t("Effacer")) }, onClick = { menu = false; deleting = e })
                    }
                }
            }
            HorizontalDivider()
        }
        item {
            Column(Modifier.padding(vertical = 14.dp)) {
                Text(t("Dossier commun avec Proappli Talk si vous y avez choisi le même."), style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(6.dp))
                if (tr.installed && !tr.running) OutlinedButton(onClick = { forget = true }, modifier = Modifier.fillMaxWidth()) { Text(t("Effacer le modèle de transcription ({0} Mo)", tr.installedMb)) }
                OutlinedButton(onClick = { pick.launch(null) }, modifier = Modifier.fillMaxWidth()) { Text(t("Choisir un autre dossier")) }
                OutlinedButton(onClick = { controller.goHome() }, modifier = Modifier.fillMaxWidth()) { Text(t("Retour à l'accueil")) }
            }
        }
    }
    toText?.let { (uri, name) ->
        AlertDialog(
            onDismissRequest = { toText = null },
            title = { Text(t("Installer la transcription ?")) },
            text = {
                Text(t("Pour écrire ce qui est dit dans vos sons et vidéos, l’application télécharge une seule fois {0} Mo (de préférence en Wi-Fi). Ensuite tout se fait sur ce téléphone : rien n’est envoyé sur Internet.\n\nLangues : français, anglais, allemand, espagnol. Le modèle vient de NVIDIA et suit ses conditions d’utilisation (NGC).", SpeechModel.MEGABYTES))
            },
            confirmButton = { TextButton(onClick = { toText = null; transcribe(uri, name) }) { Text(t("Installer et transcrire")) } },
            dismissButton = { TextButton(onClick = { toText = null }) { Text(t("Annuler")) } },
        )
    }
    if (forget) AlertDialog(
        onDismissRequest = { forget = false },
        title = { Text(t("Effacer le modèle de transcription ?")) },
        text = { Text(t("Vos textes sont gardés. Il faudra télécharger le modèle de nouveau pour transcrire.")) },
        confirmButton = { TextButton(onClick = { forget = false; tr.remove() }) { Text(t("Effacer")) } },
        dismissButton = { TextButton(onClick = { forget = false }) { Text(t("Annuler")) } },
    )
    naming?.let { (start, e) ->
        var name by remember(e) { mutableStateOf(start) }
        AlertDialog(
            onDismissRequest = { naming = null },
            title = { Text(if (e == null) t("Nouveau projet") else t("Renommer")) },
            text = { OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text(t("Nom")) }, singleLine = true) },
            confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { naming = null; if (e == null) files.newProject(name) else files.rename(e, name) }) { Text(t("Valider")) } },
            dismissButton = { TextButton(onClick = { naming = null }) { Text(t("Annuler")) } },
        )
    }
    deleting?.let { e ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(if (e.dir) t("Effacer ce dossier ?") else t("Effacer ce fichier ?")) },
            text = { Text("« ${label(e)} »" + (if (e.dir) t(" et tout ce qu’il contient") else "") + t(" sera effacé pour toujours. Proappli Talk ne le verra plus non plus.")) },
            confirmButton = { TextButton(onClick = { deleting = null; files.delete(e) }) { Text(t("Effacer")) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(t("Annuler")) } },
        )
    }
}

@Composable
private fun Title(text: String) = Text(
    text, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp).semantics { heading() },
)
