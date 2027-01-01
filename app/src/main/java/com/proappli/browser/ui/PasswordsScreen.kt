package com.proappli.browser.ui

import com.proappli.browser.data.t
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.proappli.browser.browser.BrowserController
import com.proappli.browser.data.Login

/**
 * Gestionnaire de mots de passe (pb://passwords) : coffre local chiffré (Android Keystore),
 * remplissage automatique et proposition d'enregistrement dans WebView, import/export CSV
 * compatibles Firefox / Chrome / Edge / Brave / Bitwarden / KeePassXC, QR pour téléphone.
 */
@Composable
fun PasswordsScreen(controller: BrowserController) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var shownGuid by remember { mutableStateOf<String?>(null) }
    var qrLogin by remember { mutableStateOf<Login?>(null) }
    var confirmDeleteAll by remember { mutableStateOf(false) }
    var addUrl by remember { mutableStateOf("") }
    var addUser by remember { mutableStateOf("") }
    var addPass by remember { mutableStateOf("") }
    var exportFormat by remember { mutableStateOf("firefox") }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try {
                val text = context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
                controller.importPasswordsCsv(text)
            } catch (_: Exception) {
                controller.toast(t("Lecture du fichier impossible"))
            }
        }
    }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) {
            try {
                val text = controller.exportPasswordsCsv(exportFormat)
                context.contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray(Charsets.UTF_8)) }
                controller.toast(t("Export terminé (fichier en clair : à supprimer après usage)"))
            } catch (_: Exception) {
                controller.toast(t("Export impossible"))
            }
        }
    }

    LaunchedEffect(Unit) { controller.refreshPasswords() }

    val all = controller.passwordLogins
    val q = query.trim().lowercase()
    val rows = if (q.isEmpty()) all else all.filter {
        it.origin.lowercase().contains(q) || it.username.lowercase().contains(q) || it.title.lowercase().contains(q)
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        Text(t("Mots de passe"), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(
            t("{0} identifiant(s). Chiffrés sur cet appareil (AES-256-GCM, clé Android Keystore), jamais envoyés sur Internet. Même format de coffre que le bureau.", all.size),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(t("Remplir et proposer d'enregistrer"), fontWeight = FontWeight.Medium)
                    Text(
                        t("Sur les sites https:// uniquement. Les mots de passe ne sont jamais remplis sur http:// (sauf localhost)."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = controller.settings.passwords_enabled, onCheckedChange = { controller.togglePasswordsEnabled() })
            }
        }
        controller.passwordError?.let {
            Spacer(Modifier.height(6.dp))
            Text(t("Coffre : {0}", it), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text(t("Rechercher un site ou un identifiant")) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
        )
        Spacer(Modifier.height(10.dp))
        if (rows.isEmpty()) {
            Text(
                if (all.isEmpty()) t("Aucun mot de passe enregistré. Importez un CSV ou connectez-vous à un site : Private Browser proposera de l'enregistrer.")
                else t("Aucun résultat."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            rows.forEach { login ->
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                ) {
                    Column(Modifier.padding(10.dp)) {
                        Text(login.host, fontWeight = FontWeight.Medium)
                        Text(
                            login.username.ifBlank { t("(sans identifiant)") },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(4.dp))
                        if (shownGuid == login.guid) {
                            SelectionContainer {
                                Text(login.password, fontFamily = FontFamily.Monospace, fontSize = 13.sp)
                            }
                        } else {
                            Text("••••••••", fontFamily = FontFamily.Monospace, fontSize = 13.sp)
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            TextButton(onClick = { shownGuid = if (shownGuid == login.guid) null else login.guid }) {
                                Text(if (shownGuid == login.guid) t("Masquer") else t("Afficher"))
                            }
                            TextButton(onClick = { controller.copyPasswordUsername(login.guid) }) { Text(t("Copier id")) }
                            TextButton(onClick = { controller.copyPasswordValue(login.guid) }) { Text(t("Copier mdp")) }
                            TextButton(onClick = { qrLogin = login }) { Text("QR") }
                            TextButton(onClick = { controller.deletePassword(login.guid) }) { Text("✕") }
                        }
                    }
                }
                HorizontalDivider(Modifier.padding(vertical = 1.dp))
            }
        }

        Spacer(Modifier.height(16.dp))
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(12.dp)) {
                Text(t("Ajouter un identifiant"), style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = addUrl, onValueChange = { addUrl = it },
                    label = { Text(t("Adresse du site (https://…)")) },
                    modifier = Modifier.fillMaxWidth(), singleLine = true,
                )
                OutlinedTextField(
                    value = addUser, onValueChange = { addUser = it },
                    label = { Text(t("Identifiant")) },
                    modifier = Modifier.fillMaxWidth(), singleLine = true,
                )
                OutlinedTextField(
                    value = addPass, onValueChange = { addPass = it },
                    label = { Text(t("Mot de passe")) },
                    modifier = Modifier.fillMaxWidth(), singleLine = true,
                )
                Spacer(Modifier.height(6.dp))
                Button(
                    onClick = {
                        if (controller.addPasswordManually(addUrl, addUser, addPass)) {
                            addUrl = ""; addUser = ""; addPass = ""
                        }
                    },
                    enabled = addUrl.isNotBlank() && addPass.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(t("Enregistrer")) }
            }
        }

        Spacer(Modifier.height(12.dp))
        Text(t("Importer / exporter (CSV)"), style = MaterialTheme.typography.titleMedium)
        Text(
            t("Firefox, Chrome, Edge, Brave, Bitwarden ou KeePassXC. Un identifiant déjà présent (même site, même nom) est mis à jour. Le fichier exporté contient les mots de passe EN CLAIR : gardez-le en lieu sûr et supprimez-le après usage."),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(6.dp))
        Button(
            onClick = { importLauncher.launch(arrayOf("text/csv", "text/comma-separated-values", "text/plain", "*/*")) },
            modifier = Modifier.fillMaxWidth(),
        ) { Text(t("Importer un fichier CSV…")) }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { exportFormat = "firefox"; exportLauncher.launch("passwords-firefox.csv") },
                enabled = all.isNotEmpty(),
                modifier = Modifier.weight(1f),
            ) { Text(t("Exporter Firefox")) }
            OutlinedButton(
                onClick = { exportFormat = "chrome"; exportLauncher.launch("passwords-chrome.csv") },
                enabled = all.isNotEmpty(),
                modifier = Modifier.weight(1f),
            ) { Text(t("Exporter Chrome")) }
        }

        val never = controller.neverSavedOrigins()
        if (never.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Text(t("Sites jamais enregistrés"), style = MaterialTheme.typography.titleMedium)
            never.forEach { origin ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(origin, modifier = Modifier.weight(1f), fontSize = 12.sp)
                    TextButton(onClick = { controller.removeNeverSaved(origin) }) { Text(t("Retirer")) }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        if (all.isNotEmpty()) {
            OutlinedButton(onClick = { confirmDeleteAll = true }, modifier = Modifier.fillMaxWidth()) {
                Text(t("Supprimer tous les mots de passe"))
            }
            Spacer(Modifier.height(8.dp))
        }
        OutlinedButton(onClick = { controller.goHome() }, modifier = Modifier.fillMaxWidth()) {
            Text(t("Retour à l'accueil"))
        }
    }

    qrLogin?.let { login ->
        AlertDialog(
            onDismissRequest = { qrLogin = null },
            title = { Text(t("QR mot de passe — {0}", login.host)) },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    QrImage(login.password, modifier = Modifier.size(240.dp))
                    Spacer(Modifier.height(8.dp))
                    Text(
                        t("Le code contient le mot de passe EN CLAIR : ne le montrez à personne. Scannez-le avec votre téléphone, puis collez le texte dans KeePassDX ou une autre application."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = { TextButton(onClick = { qrLogin = null }) { Text(t("Fermer")) } },
        )
    }

    if (confirmDeleteAll) {
        AlertDialog(
            onDismissRequest = { confirmDeleteAll = false },
            title = { Text(t("Supprimer TOUS les mots de passe ?")) },
            text = { Text(t("{0} identifiant(s) seront supprimés définitivement. Exportez-les avant si besoin.", all.size)) },
            confirmButton = {
                TextButton(onClick = {
                    controller.deleteAllPasswords()
                    confirmDeleteAll = false
                }) { Text(t("Supprimer")) }
            },
            dismissButton = { TextButton(onClick = { confirmDeleteAll = false }) { Text(t("Annuler")) } },
        )
    }
}
