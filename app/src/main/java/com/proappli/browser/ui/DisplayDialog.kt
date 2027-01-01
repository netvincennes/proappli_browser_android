package com.proappli.browser.ui

import com.proappli.browser.data.I18n
import com.proappli.browser.data.t
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.proappli.browser.browser.BrowserController
import com.proappli.browser.data.ThemeCatalog
import kotlin.math.roundToInt

/** Taille du texte des sites, en pour cent, par pas de 10. */
object TextZoom {
    const val MIN = 50
    const val MAX = 200
    fun percent(zoom: Float) = (zoom * 100).roundToInt()
    fun step(zoom: Float, up: Boolean): Float = ((percent(zoom) / 10.0).roundToInt() * 10 + if (up) 10 else -10).coerceIn(MIN, MAX) / 100f
}

/** Menu ⋮ → Affichage : taille du texte des sites et thème, appliqués tout de suite. */
@Composable
fun DisplayDialog(controller: BrowserController, onDismiss: () -> Unit) {
    val s = controller.settings
    val context = LocalContext.current
    val themes = remember { ThemeCatalog.load(context) }
    val percent = TextZoom.percent(s.default_zoom)
    val zoom: (Float) -> Unit = { controller.updateSettings(s.copy(default_zoom = it)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t("Affichage")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(t("Taille du texte des sites"), style = MaterialTheme.typography.titleMedium)
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                    OutlinedButton({ zoom(TextZoom.step(s.default_zoom, false)) }, Modifier.semantics { contentDescription = t("Réduire le texte") }, enabled = percent > TextZoom.MIN) { Text("A−") }
                    Text("$percent %", Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                    OutlinedButton({ zoom(TextZoom.step(s.default_zoom, true)) }, Modifier.semantics { contentDescription = t("Agrandir le texte") }, enabled = percent < TextZoom.MAX) { Text("A+") }
                }
                if (percent != 100) TextButton({ zoom(1f) }) { Text(t("Revenir à 100 %")) }
                Spacer(Modifier.height(12.dp))
                Text(t("Thème"), style = MaterialTheme.typography.titleMedium)
                ThemeOption(controller, "auto", t("Système (clair / sombre)"), null)
                themes.forEach { ThemeOption(controller, it.id, I18n.text(it.name), it.accent) }
            }
        },
        confirmButton = { TextButton(onDismiss) { Text(t("Fermer")) } },
    )
}
