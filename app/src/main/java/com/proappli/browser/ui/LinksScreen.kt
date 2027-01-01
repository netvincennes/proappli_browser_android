package com.proappli.browser.ui

import android.content.Intent
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.proappli.browser.browser.BrowserController
import com.proappli.browser.browser.LinksController
import com.proappli.browser.data.I18n
import com.proappli.browser.data.MediaLibrary
import com.proappli.browser.data.SharedLink
import com.proappli.browser.data.t
import java.text.DateFormat
import java.util.Date

/** Envoyer un fichier (pb://links) : lien Blossom ou envoi direct PairDrop. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LinksScreen(controller: BrowserController) {
    val l = controller.links
    val context = LocalContext.current
    val clip = LocalClipboardManager.current
    val private = controller.tabs.firstOrNull { it.id == controller.activeTabId }?.isPrivate == true
    LaunchedEffect(Unit) { l.load() }
    var deleting by remember { mutableStateOf<SharedLink?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { if (it != null) l.choose(it) }

    @Composable
    fun title(s: String) = Text(s, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 16.dp).semantics { heading() })

    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        item {
            Column {
                Text(t("Envoyer un fichier"), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp).semantics { heading() })
                title(t("Gros fichiers : d’un appareil à l’autre"))
                Text(t("Ouvrez PairDrop sur les deux appareils. Sur le même Wi-Fi, ils se voient tout de suite. À distance, entrez dans la même salle publique avec le code affiché. Gardez la page ouverte jusqu’à la fin. Rien ne reste en ligne."), Modifier.padding(vertical = 6.dp))
                Button(onClick = { controller.newTab(isPrivate = private, url = LinksController.DIRECT) }) { Text(t("Ouvrir PairDrop")) }
                title(t("Petits fichiers : par un lien"))
                Text(t("Jusqu’à 20 Mo, avec Blossom. Ces fichiers restent en ligne : toute personne qui a le lien peut les lire. Serveur utilisé : {0}", l.host), Modifier.padding(vertical = 6.dp))
                if (!private) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { pick.launch(arrayOf("*/*")) }, enabled = !l.busy) { Text(t("Partager un fichier…")) }
                    OutlinedButton(onClick = { l.find() }, enabled = !l.busy) { Text(t("Retrouver mes anciens liens")) }
                }
                if (l.busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 8.dp))
                if (l.status.isNotEmpty()) Text(l.status, Modifier.padding(vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Polite })
                if (l.links.isEmpty()) Text(t("Aucun lien pour le moment."), Modifier.padding(vertical = 8.dp))
            }
        }
        items(l.links, key = { it.url }) { x ->
            Column(Modifier.padding(vertical = 8.dp)) {
                Text(x.label, fontWeight = FontWeight.Bold)
                Text(listOf(if (x.time > 0) DateFormat.getDateInstance(DateFormat.MEDIUM, I18n.locale).format(Date(x.time * 1000)) else "", if (x.size > 0) Formatter.formatShortFileSize(context, x.size) else "", x.host).filter { it.isNotEmpty() }.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                FlowRow {
                    TextButton(onClick = { clip.setText(AnnotatedString(x.url)); controller.say(t("Lien copié.")) }) { Text(t("Copier le lien")) }
                    TextButton(onClick = { runCatching { context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, x.url), null)) } }) { Text(t("Partager")) }
                    TextButton(onClick = { controller.newTab(isPrivate = private, url = x.url) }) { Text(t("Ouvrir")) }
                    if (!private) TextButton(onClick = { deleting = x }, enabled = !l.busy) { Text(t("Supprimer")) }
                }
            }
            HorizontalDivider()
        }
        item { OutlinedButton(onClick = { controller.goHome() }, modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp)) { Text(t("Retour à l'accueil")) } }
    }

    l.pending?.let { x ->
        AlertDialog(
            onDismissRequest = { l.pending = null }, title = { Text(t("Partager par un lien public ?")) },
            text = {
                Text(t("« {0} » sera envoyé sur {1}. Il n’est pas chiffré : toute personne qui a le lien peut le lire, et il est rattaché publiquement à votre profil Nostr. N’envoyez rien de confidentiel.", x.name, l.host) +
                    if (MediaLibrary.ext(x.name) in setOf("jpg", "jpeg", "heic", "tif", "tiff")) "\n\n" + t("Une photo peut contenir le lieu où elle a été prise.") else "")
            },
            confirmButton = { TextButton(onClick = { l.pending = null; l.send(x) }) { Text(t("Envoyer")) } },
            dismissButton = { TextButton(onClick = { l.pending = null }) { Text(t("Annuler")) } },
        )
    }
    deleting?.let { x ->
        AlertDialog(
            onDismissRequest = { deleting = null }, title = { Text(t("Supprimer ce fichier du serveur ?")) },
            text = { Text(x.label + "\n\n" + t("Le lien ne marchera plus. Une personne qui a déjà téléchargé le fichier garde sa copie, et d’autres serveurs peuvent en avoir une.")) },
            confirmButton = { TextButton(onClick = { deleting = null; l.delete(x) }) { Text(t("Supprimer")) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(t("Annuler")) } },
        )
    }
    l.refused?.let { (x, why) ->
        AlertDialog(
            onDismissRequest = { l.refused = null }, title = { Text(t("Le serveur a refusé")) },
            text = { Text(t("Raison : {0}. Le fichier est peut-être lié à un autre profil. Retirer seulement le lien de cette liste ? Le fichier restera en ligne.", why)) },
            confirmButton = { TextButton(onClick = { l.refused = null; l.forget(x) }) { Text(t("Retirer le lien")) } },
            dismissButton = { TextButton(onClick = { l.refused = null }) { Text(t("Annuler")) } },
        )
    }
}
