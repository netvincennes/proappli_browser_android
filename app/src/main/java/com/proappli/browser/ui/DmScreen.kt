package com.proappli.browser.ui

import com.proappli.browser.data.t
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.proappli.browser.browser.BrowserController

/** Messages privés Nostr (pb://dm) : NIP-17 (NIP-44) par défaut, repli NIP-04. */
@Composable
fun DmScreen(controller: BrowserController) {
    val active = controller.activeIdentityOrNull()
    val selected = controller.dmSelectedPeer
    var newPeer by remember { mutableStateOf("") }
    var text by remember { mutableStateOf("") }
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        val peer = controller.dmSelectedPeer
        if (uri != null && peer != null) {
            if (controller.attachImageToDm(peer, uri, text)) text = ""
        }
    }

    LaunchedEffect(Unit) {
        if (controller.dmPeers.isEmpty() && !controller.dmLoading) controller.loadDmPeers()
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        Text(t("Messages privés"), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(
            t("NIP-17 (chiffrement NIP-44) par défaut, repli NIP-04 avec les anciens clients. Les messages restent chiffrés de bout en bout ; synchronisation uniquement à la demande."),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))

        if (active == null) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(12.dp)) {
                    Text(t("Mode anonyme"), style = MaterialTheme.typography.titleMedium)
                    Text(
                        t("Choisissez un profil avec l'avatar en haut à droite pour lire et envoyer des messages privés."),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { controller.syncDms() },
                    enabled = !controller.dmLoading && controller.identityCanSign(active),
                    modifier = Modifier.weight(1f),
                ) { Text(if (controller.dmLoading) t("Synchronisation…") else t("Synchroniser")) }
                OutlinedButton(
                    onClick = { controller.openInternal(controller.activeTabId, "pb://contacts") },
                    modifier = Modifier.weight(1f),
                ) { Text(t("Contacts")) }
            }
            if (!controller.identityCanSign(active)) {
                Spacer(Modifier.height(4.dp))
                Text(
                    t("Profil « {0} » en lecture seule : lecture seule, envoi impossible.", active.label),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            controller.dmStatus?.let {
                Spacer(Modifier.height(4.dp))
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(12.dp))

            if (selected == null) {
                Text(t("Conversations"), style = MaterialTheme.typography.titleMedium)
                if (controller.dmPeers.isEmpty()) {
                    Text(
                        t("Aucune conversation. Touchez Synchroniser, ou écrivez à quelqu'un ci-dessous."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    controller.dmPeers.forEach { peer ->
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .clickable { controller.selectDmPeer(peer.peer) }
                                .padding(vertical = 8.dp)
                        ) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                NpubAvatar(peer.peer, controller.labelFor(peer.peer), 36.dp, Modifier.padding(end = 8.dp))
                                Text(
                                    controller.labelFor(peer.peer),
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    formatFeedTime(peer.lastAt),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text(
                                peer.lastContent.replace('\n', ' ').take(100),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                            )
                        }
                        HorizontalDivider()
                    }
                }
                Spacer(Modifier.height(16.dp))
                Text(t("Nouvelle conversation"), style = MaterialTheme.typography.titleMedium)
                AddressField(controller, newPeer) { newPeer = it }
                Spacer(Modifier.height(6.dp))
                Button(
                    onClick = {
                        controller.openDmWith(newPeer)
                        newPeer = ""
                    },
                    enabled = newPeer.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(t("Ouvrir la conversation")) }
                Spacer(Modifier.height(16.dp))
                MyAddresses(controller)
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { controller.selectDmPeer(null) }) { Text(t("← Conversations")) }
                    NpubAvatar(selected, controller.labelFor(selected), 36.dp, Modifier.padding(end = 8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(controller.labelFor(selected), fontWeight = FontWeight.SemiBold)
                        Text(
                            selected.let { if (it.length > 20) it.take(12) + "…" + it.takeLast(6) else it },
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                if (controller.dmMessages.isEmpty()) {
                    Text(
                        t("Aucun message enregistré avec ce contact. Touchez Synchroniser pour récupérer les messages des relais."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    controller.dmMessages.forEach { msg ->
                        val out = msg.direction == "out"
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 3.dp),
                            horizontalArrangement = if (out) Arrangement.End else Arrangement.Start,
                        ) {
                            Surface(
                                color = if (out) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth(0.86f),
                            ) {
                                Column(Modifier.padding(8.dp)) {
                                    SelectionContainer { Text(msg.content, style = MaterialTheme.typography.bodyMedium) }
                                    Text(
                                        formatFeedTime(msg.createdAt) + " · " + msg.kind +
                                            (if (msg.ok) "" else t(" · non envoyé")),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.take(4000) },
                    placeholder = { Text(t("Votre message…")) },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                    maxLines = 5,
                )
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { imagePicker.launch("image/*") },
                        enabled = !controller.dmSending && controller.identityCanSign(active),
                        modifier = Modifier.weight(1f),
                    ) { Text(t("📷 Image")) }
                    Button(
                        onClick = {
                            if (controller.sendDm(selected, text)) text = ""
                        },
                        enabled = text.isNotBlank() && !controller.dmSending && controller.identityCanSign(active),
                        modifier = Modifier.weight(1f),
                    ) { Text(if (controller.dmSending) t("Envoi…") else t("Envoyer")) }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    t("Image : réduite à 300 px max et envoyée sur Blossom ({0}) avec votre clé Nostr ; le lien public est ajouté au message.", controller.settings.blossom_server_url),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Spacer(Modifier.height(16.dp))
        OutlinedButton(onClick = { controller.goHome() }, modifier = Modifier.fillMaxWidth()) {
            Text(t("Retour à l'accueil"))
        }
    }
}
