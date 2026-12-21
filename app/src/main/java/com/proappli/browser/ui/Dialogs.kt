package com.proappli.browser.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.proappli.browser.browser.BrowserController
import com.proappli.browser.browser.Nip07Prompt
import com.proappli.browser.browser.SiteDialogState

@Composable
fun Nip07Dialog(prompt: Nip07Prompt, controller: BrowserController) {
    AlertDialog(
        onDismissRequest = { controller.answerNip07(false) },
        title = { Text("Demande Nostr") },
        text = {
            Column {
                Text("Le site « ${prompt.site.ifBlank { "inconnu" }} » demande : ${prompt.what}")
                if (prompt.detail.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text(prompt.detail, style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "Votre clé privée ne quitte jamais Private Browser. Refusez si vous ne connaissez pas ce site.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            if (prompt.allowAlways) {
                TextButton(onClick = { controller.answerNip07(true, true) }) { Text("Toujours") }
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { controller.answerNip07(false) }) { Text("Refuser") }
                TextButton(onClick = { controller.answerNip07(true, false) }) { Text("Autoriser une fois") }
            }
        },
    )
}

@Composable
fun SiteDialog(dialog: SiteDialogState, controller: BrowserController) {
    AlertDialog(
        onDismissRequest = { controller.closeSiteDialog() },
        title = { Text(dialog.host) },
        text = {
            Column {
                Text("Niveau de protection : ${dialog.protectionLevel}")
                Text("Éléments bloqués sur cette page : ${dialog.blockedOnPage}")
                Spacer(Modifier.height(8.dp))
                Text(
                    "Les modifications s'appliquent à la liste blanche / noire des réglages (settings.json).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { controller.closeSiteDialog() }) { Text("Fermer") }
        },
        dismissButton = {
            Column {
                if (dialog.whitelisted) {
                    TextButton(onClick = { controller.setSiteWhitelisted(false) }) { Text("Ne plus autoriser ce site") }
                } else {
                    TextButton(onClick = { controller.setSiteWhitelisted(true) }) { Text("Autoriser ce site (liste blanche)") }
                }
                if (dialog.blacklisted) {
                    TextButton(onClick = { controller.setSiteBlacklisted(false) }) { Text("Retirer de la liste noire") }
                } else {
                    TextButton(onClick = { controller.setSiteBlacklisted(true) }) { Text("Bloquer ce site (liste noire)") }
                }
            }
        },
    )
}
