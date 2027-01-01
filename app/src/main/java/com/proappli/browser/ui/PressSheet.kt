package com.proappli.browser.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.proappli.browser.browser.BrowserController
import com.proappli.browser.browser.SaveKind
import com.proappli.browser.data.t

/** Appui long sur une image, une vidéo ou un lien d'un site : l'équivalent du clic droit sur ordinateur. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PressSheet(controller: BrowserController) {
    val p = controller.press ?: return
    val clip = LocalClipboardManager.current
    val close = { controller.press = null }
    val private = controller.tabs.firstOrNull { it.id == controller.activeTabId }?.isPrivate == true
    fun save(kind: SaveKind) { close(); controller.save.show(); controller.save.save(kind, p) }
    ModalBottomSheet(onDismissRequest = close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).navigationBarsPadding().padding(bottom = 12.dp)) {
            if (p.video || p.image.isNotEmpty()) Section(t("Enregistrer"))
            if (p.video) {
                Choice(NavIcons.VIDEO, t("Cette vidéo"), t("Fichier .mp4")) { save(SaveKind.VIDEO) }
                Choice(NavIcons.MUSIC, t("Le son seul"), t("Fichier .m4a")) { save(SaveKind.MUSIC) }
            }
            if (p.image.isNotEmpty()) Choice(NavIcons.IMAGE, t("Cette image"), t("Dans sa plus grande taille")) { save(SaveKind.IMAGE) }
            if (p.post) {
                Choice(NavIcons.IMAGE, t("Toutes les images"), t("Celles de cette publication")) { save(SaveKind.IMAGES) }
                Choice(NavIcons.NEWS, t("Le texte"), t("Celui de cette publication")) { save(SaveKind.TEXT) }
            }
            if (p.link.isNotEmpty()) {
                Section(t("Lien"))
                Text(p.link, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Choice(Icons.Default.Add, t("Ouvrir dans un nouvel onglet"), "") { close(); controller.newTab(isPrivate = private, url = p.link) }
                Choice(Icons.Default.Lock, t("Ouvrir dans un onglet privé"), "") { close(); controller.newTab(isPrivate = true, url = p.link) }
                Choice(NavIcons.COPY, t("Copier le lien"), "") { close(); clip.setText(AnnotatedString(p.link)); controller.say(t("Lien copié.")) }
            }
        }
    }
}
