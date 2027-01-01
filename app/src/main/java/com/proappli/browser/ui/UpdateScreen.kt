package com.proappli.browser.ui

import com.proappli.browser.data.t
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.proappli.browser.browser.BrowserController
import java.util.Locale

@Composable
fun UpdateScreen(controller: BrowserController) {
    val info = controller.updateInfo
    val installed = controller.currentVersionName()
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        Text(t("Mises à jour"), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(t("Version installée : {0}", installed), style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { controller.checkForUpdates(force = true, userInitiated = true) },
                enabled = !controller.updateChecking,
                modifier = Modifier.weight(1f),
            ) { Text(if (controller.updateChecking) t("Vérification…") else t("Vérifier maintenant")) }
            OutlinedButton(
                onClick = { controller.openInternal(controller.activeTabId, "pb://settings") },
                modifier = Modifier.weight(1f),
            ) { Text(t("Réglages")) }
        }
        controller.updateError?.let {
            Spacer(Modifier.height(8.dp))
            Text(t("Erreur : {0}", it), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.height(16.dp))
        if (info == null) {
            Text(
                t("Aucune mise à jour disponible. La vérification est une simple requête vers proappli.com, au plus une fois par jour et seulement si le réglage l'autorise."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(12.dp)) {
                    Text(t("Nouvelle version : {0}", info.version), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    if (info.date.isNotBlank()) {
                        Text(t("Date : {0}", info.date), style = MaterialTheme.typography.bodySmall)
                    }
                    if (info.notesFr.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(info.notesFr, style = MaterialTheme.typography.bodyMedium)
                    }
                    Spacer(Modifier.height(8.dp))
                    val apk = info.apk
                    if (apk != null) {
                        Text(
                            t("APK : {0} — signature Ed25519 puis somme SHA-256 vérifiées avant installation.", formatSize(apk.size)),
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Spacer(Modifier.height(8.dp))
                        val progress = controller.updateDownloadProgress
                        if (progress != null) {
                            LinearProgressIndicator(
                                progress = { progress / 100f },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(t("Téléchargement… {0} %", progress), style = MaterialTheme.typography.bodySmall)
                        } else {
                            Button(
                                onClick = { controller.downloadAndInstallUpdate() },
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text(t("Télécharger et installer")) }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            t("Android demandera de confirmer l'installation. La mise à jour est signée avec la même clé Proappli : elle s'installe par-dessus sans perdre vos données."),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Text(t("Aucun fichier APK dans le manifeste."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        OutlinedButton(onClick = { controller.goHome() }, modifier = Modifier.fillMaxWidth()) {
            Text(t("Retour à l'accueil"))
        }
    }
}

private fun formatSize(bytes: Long): String {
    if (bytes <= 0) return t("taille inconnue")
    return if (bytes >= 1024 * 1024) String.format(Locale.getDefault(), t("%.1f Mo"), bytes / 1048576.0)
    else String.format(Locale.getDefault(), t("%.0f Ko"), bytes / 1024.0)
}
