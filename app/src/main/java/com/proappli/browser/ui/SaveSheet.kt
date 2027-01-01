package com.proappli.browser.ui

import com.proappli.browser.data.I18n
import com.proappli.browser.data.t
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.proappli.browser.browser.BrowserController
import com.proappli.browser.browser.SaveKind
import com.proappli.browser.browser.TabState
import java.text.DateFormat
import java.util.Date

/** Menu ⋮ → Enregistrer : ce qu'on peut garder de la page, et les fichiers récents. Sur une page pb://, les fichiers seulement. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SaveSheet(controller: BrowserController, active: TabState?) {
    val save = controller.save
    val webMode = active != null && active.internal == null
    ModalBottomSheet(onDismissRequest = { save.hide() }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).navigationBarsPadding().padding(bottom = 12.dp)) {
            if (save.status.isNotEmpty()) {
                Text(save.status, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.titleMedium)
                if (save.running) {
                    Spacer(Modifier.height(8.dp))
                    if (save.percent >= 0) LinearProgressIndicator({ save.percent / 100f }, Modifier.fillMaxWidth()) else LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text(t("Vous pouvez fermer ce volet : l’enregistrement continue."), style = MaterialTheme.typography.bodySmall)
                    OutlinedButton({ save.stop() }) { Text(t("Arrêter")) }
                }
                Spacer(Modifier.height(12.dp))
            }
            if (webMode && !save.running) {
                Section(t("Enregistrer"))
                Choice(NavIcons.TV, t("Vidéo"), t("Fichier .mp4")) { save.save(SaveKind.VIDEO) }
                Choice(NavIcons.MUSIC, t("Musique ou son"), t("Le son seul, fichier .m4a")) { save.save(SaveKind.MUSIC) }
                Choice(NavIcons.IMAGE, t("Images"), t("Les grandes images de la publication ou de la page")) { save.save(SaveKind.IMAGES) }
                Choice(NavIcons.NEWS, t("Texte"), t("Le texte choisi, sinon celui de la publication ou de l’article")) { save.save(SaveKind.TEXT) }
                Choice(NavIcons.WEB, t("Toute la page"), t("Fichier .mhtml, à relire sans Internet")) { save.save(SaveKind.PAGE) }
                Choice(NavIcons.PRINT, t("PDF ou imprimer"), t("Choisissez ensuite une imprimante ou « Enregistrer au format PDF »")) { save.hide(); controller.printCurrentPage() }
                Spacer(Modifier.height(12.dp))
            }
            Section(t("Téléchargements récents"))
            if (save.recent.isEmpty()) Text(t("Aucun fichier pour l’instant."), color = MaterialTheme.colorScheme.onSurfaceVariant)
            save.recent.forEach { f ->
                val icon = when (f.mime.substringBefore('/')) { "video" -> NavIcons.TV; "audio" -> NavIcons.MUSIC; "image" -> NavIcons.IMAGE; "text" -> NavIcons.NEWS; else -> NavIcons.FILES }
                Choice(icon, f.name, DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, I18n.locale).format(Date(f.time))) { save.openFile(f, controller::toast) }
            }
            OutlinedButton({ save.openAll(controller::toast) }, Modifier.fillMaxWidth().padding(top = 8.dp)) { Text(t("Tous les téléchargements")) }
        }
    }
}

@Composable
internal fun Choice(icon: ImageVector, label: String, detail: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(role = Role.Button, onClick = onClick).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(26.dp), MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (detail.isNotEmpty()) Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
