package com.proappli.browser.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.font.FontWeight
import com.proappli.browser.browser.BrowserController
import com.proappli.browser.browser.Nip07Prompt
import com.proappli.browser.browser.PasswordPrompt
import com.proappli.browser.browser.SiteDialogState

@Composable
fun PasswordPromptDialog(prompt: PasswordPrompt, controller: BrowserController) {
    AlertDialog(
        onDismissRequest = { controller.answerPasswordPrompt(false) },
        title = { Text(if (prompt.isUpdate) "Mettre à jour le mot de passe ?" else "Enregistrer le mot de passe ?") },
        text = {
            Column {
                Text(prompt.host, fontWeight = FontWeight.Bold)
                Text("Identifiant : ${prompt.username.ifBlank { "(aucun)" }}")
                Spacer(Modifier.height(6.dp))
                Text(
                    "Le mot de passe est chiffré sur l'appareil (Android Keystore) et rempli automatiquement sur ce site.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            Row {
                TextButton(onClick = { controller.answerPasswordPrompt(false, never = true) }) { Text("Ne plus proposer") }
                TextButton(onClick = { controller.answerPasswordPrompt(true) }) {
                    Text(if (prompt.isUpdate) "Mettre à jour" else "Enregistrer")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = { controller.answerPasswordPrompt(false) }) { Text("Pas maintenant") }
        },
    )
}

@Composable
fun FeedbackDialog(controller: BrowserController) {
    var kind by remember { mutableStateOf("Bug") }
    var message by remember { mutableStateOf("") }
    var includeDiag by remember { mutableStateOf(true) }
    AlertDialog(
        onDismissRequest = { controller.closeFeedback() },
        title = { Text("Signaler un bug / une idée") },
        text = {
            Column {
                Text(
                    "Écrivez à ProAppli (${BrowserController.FEEDBACK_EMAIL}). Votre application de messagerie " +
                        "s'ouvrira avec le message prérempli, que vous pourrez modifier avant de l'envoyer.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    listOf("Bug", "Suggestion", "Autre").forEach { option ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(end = 8.dp),
                        ) {
                            androidx.compose.material3.RadioButton(
                                selected = kind == option,
                                onClick = { kind = option },
                            )
                            Text(option, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                OutlinedTextField(
                    value = message,
                    onValueChange = { message = it },
                    label = { Text("Votre message") },
                    placeholder = { Text("Décrivez le bug (étapes, page concernée) ou votre idée…") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 3,
                    maxLines = 6,
                )
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = includeDiag, onCheckedChange = { includeDiag = it })
                    Column {
                        Text("Joindre les informations techniques", style = MaterialTheme.typography.bodySmall)
                        Text(
                            "Version de l'application, version d'Android, modèle d'appareil et page en cours. " +
                                "Vous pouvez décocher pour ne rien joindre.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = message.isNotBlank(),
                onClick = { controller.sendFeedback(kind, message, includeDiag) },
            ) { Text("Envoyer par e-mail") }
        },
        dismissButton = {
            Column {
                TextButton(onClick = { controller.copyToClipboard("Adresse ProAppli", BrowserController.FEEDBACK_EMAIL) }) {
                    Text("Copier l'adresse")
                }
                TextButton(onClick = { controller.openFeedbackGithub() }) {
                    Text("Ticket GitHub (compte requis)")
                }
                TextButton(onClick = { controller.closeFeedback() }) { Text("Fermer") }
            }
        },
    )
}

@Composable
fun UpdateAskDialog(controller: BrowserController) {
    AlertDialog(
        onDismissRequest = { controller.answerUpdateAsk(false) },
        title = { Text("Vérifier les mises à jour ?") },
        text = {
            Text(
                "Private Browser peut vérifier au plus une fois par jour sur proappli.com si une nouvelle " +
                    "version signée est disponible. Aucune donnée personnelle n'est envoyée. " +
                    "Vous pourrez changer ce choix dans Paramètres."
            )
        },
        confirmButton = {
            TextButton(onClick = { controller.answerUpdateAsk(true) }) { Text("Oui, vérifier") }
        },
        dismissButton = {
            TextButton(onClick = { controller.answerUpdateAsk(false) }) { Text("Non merci") }
        },
    )
}

@Composable
fun UpdateAvailableDialog(controller: BrowserController) {
    val info = controller.updateInfo ?: return
    AlertDialog(
        onDismissRequest = { controller.dismissUpdateAvailable(false) },
        title = { Text("Mise à jour disponible : ${info.version}") },
        text = {
            Column {
                if (info.notesFr.isNotBlank()) Text(info.notesFr)
                Spacer(Modifier.height(8.dp))
                Text(
                    "Signature Ed25519 et somme SHA-256 vérifiées avant installation.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { controller.dismissUpdateAvailable(true) }) { Text("Voir / installer") }
        },
        dismissButton = {
            TextButton(onClick = { controller.dismissUpdateAvailable(false) }) { Text("Plus tard") }
        },
    )
}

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
