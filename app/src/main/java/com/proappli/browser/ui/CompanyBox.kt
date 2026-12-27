package com.proappli.browser.ui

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

private val SERVICES_FR = listOf(
    "Assistance informatique dans notre centre, dans votre entreprise ou à distance.",
    "Aide à domicile : dépannage et cours chez vous, avec 50 % de crédit d’impôt selon les conditions en vigueur.",
    "Réparation, entretien et rénovation d’ordinateurs.",
    "Centre de formation certifié Qualiopi.",
    "Création sur mesure et gestion de sites web et d’applications.",
)
private val SERVICES_EN = listOf(
    "IT support at our centre, at your company or remotely.",
    "Help at home: support and lessons, with a 50% French tax credit subject to current conditions.",
    "Computer repair, maintenance and refurbishing.",
    "Qualiopi-certified training centre.",
    "Custom websites and apps, development and management.",
)

/** L'entreprise qui crée le navigateur (texte local, sans suivi). */
@Composable
fun CompanyBox(controller: BrowserController, fr: Boolean = true) {
    val uri = LocalUriHandler.current
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(if (fr) "Qui crée ce navigateur ?" else "Who makes this browser?", style = MaterialTheme.typography.titleMedium)
            Text(
                if (fr) "L’Espace Informatique de Vincennes. Faire appel à nous, c’est aussi soutenir Private Browser."
                else "Espace Informatique de Vincennes, near Paris. Hiring us also supports Private Browser.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(6.dp))
            (if (fr) SERVICES_FR else SERVICES_EN).forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
            Spacer(Modifier.height(6.dp))
            Text("26 rue de l’Église, 94300 Vincennes", style = MaterialTheme.typography.bodySmall)
            OutlinedButton(
                onClick = { runCatching { uri.openUri("tel:+33143286778") } },
                modifier = Modifier.fillMaxWidth(),
            ) { Text((if (fr) "Appeler le " else "Call ") + "01 43 28 67 78") }
            OutlinedButton(
                onClick = { controller.loadUrl(controller.activeTabId, "https://netvincennes.fr/site/") },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(if (fr) "Voir le site" else "Visit the website") }
        }
    }
}
