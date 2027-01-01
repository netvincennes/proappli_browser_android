package com.proappli.browser.ui

import com.proappli.browser.data.t
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import com.proappli.browser.browser.BrowserController
import com.proappli.browser.data.I18n

private val SERVICES = listOf(
    "Assistance informatique dans notre centre, dans votre entreprise ou à distance.",
    "Aide à domicile : dépannage et cours chez vous, avec 50 % de crédit d’impôt selon les conditions en vigueur.",
    "Réparation, entretien et rénovation d’ordinateurs.",
    "Centre de formation certifié Qualiopi.",
    "Création sur mesure et gestion de sites web et d’applications.",
)
/** L'entreprise qui crée le navigateur (texte local, sans suivi). */
@Composable
fun CompanyBox(controller: BrowserController) {
    val uri = LocalUriHandler.current
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(t("Qui crée ce navigateur ?"), style = MaterialTheme.typography.titleMedium)
            Text(
                t("L’Espace Informatique de Vincennes. Faire appel à nous, c’est aussi soutenir Private Browser."),
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(6.dp))
            SERVICES.forEach { Text("• " + I18n.text(it), style = MaterialTheme.typography.bodyMedium) }
            Spacer(Modifier.height(6.dp))
            Text("26 rue de l’Église, 94300 Vincennes", style = MaterialTheme.typography.bodySmall)
            OutlinedButton(
                onClick = { runCatching { uri.openUri("tel:+33143286778") } },
                modifier = Modifier.fillMaxWidth(),
            ) { Text((t("Appeler le ")) + "01 43 28 67 78") }
            OutlinedButton(
                onClick = { controller.loadUrl(controller.activeTabId, "https://netvincennes.fr/site/") },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(t("Voir le site")) }
        }
    }
}
