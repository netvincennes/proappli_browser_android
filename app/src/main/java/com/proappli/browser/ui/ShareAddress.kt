package com.proappli.browser.ui

import com.proappli.browser.data.t
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import com.proappli.browser.nostr.Bech32

/** Une adresse Nostr en grand : QR code, texte à copier, et envoi par SMS, e-mail ou toute autre application. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddressCard(controller: BrowserController, npub: String, mine: Boolean) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        QrImage("nostr:$npub", Modifier.size(220.dp))
        Spacer(Modifier.height(6.dp))
        SelectionContainer { Text(npub, fontFamily = FontFamily.Monospace, fontSize = 12.sp) }
        Spacer(Modifier.height(6.dp))
        if (mine) {
            Button(onClick = { controller.shareAddress(npub) }, modifier = Modifier.fillMaxWidth()) { Text(t("Partager mon adresse")) }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (mine) {
                OutlinedButton(onClick = { controller.sendAddressBy("smsto:", npub) }) { Text("SMS") }
                OutlinedButton(onClick = { controller.sendAddressBy("mailto:", npub) }) { Text(t("E-mail")) }
            }
            OutlinedButton(onClick = { controller.copyToClipboard(t("Adresse"), npub) }) { Text(t("Copier")) }
        }
    }
}

/** Mes comptes, avec leur nom ou pseudo (facultatif). La clé privée n'est jamais montrée ici. */
@Composable
fun MyAddresses(controller: BrowserController) {
    val active = controller.activeIdentityOrNull()
    var opened by remember { mutableStateOf<String?>(null) }
    Text(t("Mes adresses"), style = MaterialTheme.typography.titleMedium)
    if (controller.identities.isEmpty()) {
        Text(t("Vous n'avez pas encore de compte. Créez-en un avec l'avatar, en haut à droite."), style = MaterialTheme.typography.bodyMedium)
        return
    }
    Text(
        t("Donnez votre adresse aux personnes qui veulent vous écrire. Elle est publique, sans danger."),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    controller.identities.forEach { ident ->
        val open = opened == ident.id
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        ) {
            Column(Modifier.padding(12.dp)) {
                Text(ident.label + if (ident.id == active?.id) t(" (compte utilisé)") else "", fontWeight = FontWeight.Medium)
                OutlinedButton(onClick = { opened = if (open) null else ident.id }, modifier = Modifier.fillMaxWidth()) {
                    Text(if (open) t("Fermer") else t("Donner mon adresse (QR code, SMS, e-mail…)"))
                }
                if (open) {
                    AddressCard(controller, ident.npub, mine = true)
                    var name by remember(ident.id, ident.name) { mutableStateOf(ident.name) }
                    OutlinedTextField(
                        value = name, onValueChange = { name = it.take(60) },
                        label = { Text(t("Nom ou pseudo (facultatif)")) }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                    )
                    OutlinedButton(onClick = { controller.renameIdentity(ident.id, name) }, enabled = name.trim() != ident.name) { Text(t("Enregistrer le nom")) }
                }
            }
        }
    }
}

/** Champ « adresse de la personne » : on colle le message reçu en entier, ou on scanne son QR code. */
@Composable
fun AddressField(controller: BrowserController, value: String, onValue: (String) -> Unit) {
    val context = LocalContext.current
    val found: (String) -> Unit = { text ->
        val address = Bech32.findAddress(text)
        when {
            address.isNotEmpty() -> onValue(address)
            text.contains("nsec1", ignoreCase = true) -> controller.toast(t("Attention : c'est une clé secrète (nsec). Ne la donnez à personne !"))
            else -> controller.toast(t("Pas d'adresse trouvée. Copiez d'abord le message reçu (npub1…)."))
        }
    }
    val scan = rememberQrScanner(found)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { found(readClipboard(context).orEmpty()) }, modifier = Modifier.weight(1f)) { Text(t("Coller")) }
        Button(onClick = scan, modifier = Modifier.weight(1f)) { Text(t("Scanner")) }
    }
    OutlinedTextField(
        value = value,
        onValueChange = onValue,
        label = { Text(t("Adresse de la personne (npub1…)")) },
        modifier = Modifier.fillMaxWidth(),
        maxLines = 3,
    )
}
