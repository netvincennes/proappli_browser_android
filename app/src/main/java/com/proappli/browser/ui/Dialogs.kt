package com.proappli.browser.ui

import com.proappli.browser.data.I18n
import com.proappli.browser.data.t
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
        title = { Text(if (prompt.isUpdate) t("Mettre à jour le mot de passe ?") else t("Enregistrer le mot de passe ?")) },
        text = {
            Column {
                Text(prompt.host, fontWeight = FontWeight.Bold)
                Text(t("Identifiant : {0}", prompt.username.ifBlank { t("(aucun)") }))
                Spacer(Modifier.height(6.dp))
                Text(
                    t("Le mot de passe est chiffré sur l'appareil (Android Keystore) et rempli automatiquement sur ce site."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            Row {
                TextButton(onClick = { controller.answerPasswordPrompt(false, never = true) }) { Text(t("Ne plus proposer")) }
                TextButton(onClick = { controller.answerPasswordPrompt(true) }) {
                    Text(if (prompt.isUpdate) t("Mettre à jour") else t("Enregistrer"))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = { controller.answerPasswordPrompt(false) }) { Text(t("Pas maintenant")) }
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
        title = { Text(t("Signaler un bug / une idée")) },
        text = {
            Column {
                Text(
                    t("Écrivez à ProAppli ({0}). Votre application de messagerie s'ouvrira avec le message prérempli, que vous pourrez modifier avant de l'envoyer.", BrowserController.FEEDBACK_EMAIL),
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
                            Text(I18n.text(option), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                OutlinedTextField(
                    value = message,
                    onValueChange = { message = it },
                    label = { Text(t("Votre message")) },
                    placeholder = { Text(t("Décrivez le bug (étapes, page concernée) ou votre idée…")) },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 3,
                    maxLines = 6,
                )
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = includeDiag, onCheckedChange = { includeDiag = it })
                    Column {
                        Text(t("Joindre les informations techniques"), style = MaterialTheme.typography.bodySmall)
                        Text(
                            t("Version de l'application, version d'Android, modèle d'appareil et page en cours. Vous pouvez décocher pour ne rien joindre."),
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
            ) { Text(t("Envoyer par e-mail")) }
        },
        dismissButton = {
            Column {
                TextButton(onClick = { controller.copyToClipboard(t("Adresse ProAppli"), BrowserController.FEEDBACK_EMAIL) }) {
                    Text(t("Copier l'adresse"))
                }
                TextButton(onClick = { controller.openFeedbackGithub() }) {
                    Text(t("Ticket GitHub (compte requis)"))
                }
                TextButton(onClick = { controller.closeFeedback() }) { Text(t("Fermer")) }
            }
        },
    )
}

@Composable
fun UpdateAskDialog(controller: BrowserController) {
    AlertDialog(
        onDismissRequest = { controller.answerUpdateAsk(false) },
        title = { Text(t("Vérifier les mises à jour ?")) },
        text = {
            Text(
                t("Private Browser peut vérifier au plus une fois par jour sur proappli.com si une nouvelle version signée est disponible. Aucune donnée personnelle n'est envoyée. Vous pourrez changer ce choix dans Paramètres.")
            )
        },
        confirmButton = {
            TextButton(onClick = { controller.answerUpdateAsk(true) }) { Text(t("Oui, vérifier")) }
        },
        dismissButton = {
            TextButton(onClick = { controller.answerUpdateAsk(false) }) { Text(t("Non merci")) }
        },
    )
}

@Composable
fun UpdateAvailableDialog(controller: BrowserController) {
    val info = controller.updateInfo ?: return
    AlertDialog(
        onDismissRequest = { controller.dismissUpdateAvailable(false) },
        title = { Text(t("Mise à jour disponible : {0}", info.version)) },
        text = {
            Column {
                if (info.notesFr.isNotBlank()) Text(info.notesFr)
                Spacer(Modifier.height(8.dp))
                Text(
                    t("Signature Ed25519 et somme SHA-256 vérifiées avant installation."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { controller.dismissUpdateAvailable(true) }) { Text(t("Voir / installer")) }
        },
        dismissButton = {
            TextButton(onClick = { controller.dismissUpdateAvailable(false) }) { Text(t("Plus tard")) }
        },
    )
}

@Composable
fun Nip07Dialog(prompt: Nip07Prompt, controller: BrowserController) {
    AlertDialog(
        onDismissRequest = { controller.answerNip07(false) },
        title = { Text(t("Demande Nostr")) },
        text = {
            Column {
                Text(t("Le site « {0} » demande : {1}", prompt.site.ifBlank { t("inconnu") }, prompt.what))
                if (prompt.detail.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text(prompt.detail, style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    t("Votre clé privée ne quitte jamais Private Browser. Refusez si vous ne connaissez pas ce site."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            if (prompt.allowAlways) {
                TextButton(onClick = { controller.answerNip07(true, true) }) { Text(t("Toujours")) }
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { controller.answerNip07(false) }) { Text(t("Refuser")) }
                TextButton(onClick = { controller.answerNip07(true, false) }) { Text(t("Autoriser une fois")) }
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
                Text(t("Niveau de protection : {0}", dialog.protectionLevel))
                Text(t("Éléments bloqués sur cette page : {0}", dialog.blockedOnPage))
                Spacer(Modifier.height(8.dp))
                Text(
                    t("Les modifications s'appliquent à la liste blanche / noire des réglages (settings.json)."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { controller.closeSiteDialog() }) { Text(t("Fermer")) }
        },
        dismissButton = {
            Column {
                if (dialog.whitelisted) {
                    TextButton(onClick = { controller.setSiteWhitelisted(false) }) { Text(t("Ne plus autoriser ce site")) }
                } else {
                    TextButton(onClick = { controller.setSiteWhitelisted(true) }) { Text(t("Autoriser ce site (liste blanche)")) }
                }
                if (dialog.blacklisted) {
                    TextButton(onClick = { controller.setSiteBlacklisted(false) }) { Text(t("Retirer de la liste noire")) }
                } else {
                    TextButton(onClick = { controller.setSiteBlacklisted(true) }) { Text(t("Bloquer ce site (liste noire)")) }
                }
            }
        },
    )
}
