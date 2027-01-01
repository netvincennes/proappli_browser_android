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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.proappli.browser.browser.BrowserController

/**
 * Zaps Nostr simplifiés (NIP-57) : profil et adresse Lightning (lud16), préparation d'une
 * demande de zap signée + facture Lightning à payer avec son propre portefeuille (QR ou
 * ouverture du portefeuille via lightning:). Aucun secret de portefeuille n'est stocké.
 */
@Composable
fun ZapsScreen(controller: BrowserController) {
    val active = controller.activeIdentityOrNull()
    var lud16Input by remember(active?.id, active?.lud16) { mutableStateOf(active?.lud16 ?: "") }
    var recipient by remember(active?.id) { mutableStateOf(active?.lud16 ?: "") }
    var amount by remember { mutableStateOf("1000") }
    var comment by remember { mutableStateOf("") }
    val zap = controller.zapResult
    val err = controller.zapError

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        Text(t("Zaps (Lightning)"), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(
            t("Private Browser prépare la demande de zap signée et la facture Lightning ; vous payez avec votre propre portefeuille. Aucun secret de portefeuille n'est conservé."),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))

        if (active == null) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(12.dp)) {
                    Text(t("Mode anonyme"), style = MaterialTheme.typography.titleMedium)
                    Text(
                        t("Aucun profil Nostr n'est utilisé : impossible de signer un zap. Choisissez un profil avec l'avatar en haut à droite, ou créez-en un."),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        } else {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(12.dp)) {
                    Text(t("Mon profil : {0}", active.label), style = MaterialTheme.typography.titleMedium)
                    Text(
                        active.npub,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(t("Adresse Lightning pour recevoir des zaps (lud16)"), style = MaterialTheme.typography.labelLarge)
                    OutlinedTextField(
                        value = lud16Input,
                        onValueChange = { lud16Input = it },
                        placeholder = { Text(t("nom@domaine (ex. proappli@blink.sv)")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(4.dp))
                    Button(onClick = { controller.setActiveLud16(lud16Input) }) {
                        Text(t("Enregistrer l'adresse"))
                    }
                    if (!active.lud16.isNullOrBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            t("Adresse enregistrée : {0}", active.lud16),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))

            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(12.dp)) {
                    Text(t("Envoyer un zap"), style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(
                        value = recipient,
                        onValueChange = { recipient = it },
                        label = { Text(t("Adresse Lightning du destinataire (lud16)")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    TextButton(onClick = { recipient = controller.settings.donation_lud16 }) {
                        Text(t("Soutenir ProAppli ({0})", controller.settings.donation_lud16))
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = amount,
                            onValueChange = { amount = it.filter { c -> c.isDigit() }.take(9) },
                            label = { Text(t("Montant (sats)")) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f),
                        )
                        if (!active.lud16.isNullOrBlank()) {
                            Spacer(Modifier.padding(horizontal = 4.dp))
                            OutlinedButton(onClick = { recipient = active.lud16 }) { Text(t("Moi-même")) }
                        }
                    }
                    OutlinedTextField(
                        value = comment,
                        onValueChange = { comment = it.take(280) },
                        label = { Text(t("Message (facultatif)")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(6.dp))
                    Button(
                        onClick = { controller.prepareZap(recipient.trim(), amount.toIntOrNull() ?: 0, comment) },
                        enabled = !controller.zapWorking && recipient.isNotBlank(),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(if (controller.zapWorking) t("Préparation de la facture…") else t("Préparer le zap"))
                    }
                }
            }
        }

        if (controller.zapWorking && zap == null && err == null) {
            Spacer(Modifier.height(8.dp))
            Text(t("Préparation de la facture Lightning…"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        err?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }

        zap?.let { z ->
            Spacer(Modifier.height(12.dp))
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    Modifier.padding(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(t("Facture Lightning — {0} sats", z.amountSats), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(t("Destinataire : {0}", z.lud16), style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(8.dp))
                    QrImage(z.invoice, modifier = Modifier.size(240.dp))
                    Spacer(Modifier.height(8.dp))
                    SelectionContainer {
                        Text(z.invoice, fontFamily = FontFamily.Monospace, fontSize = 10.sp, maxLines = 4)
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { controller.openLightningUri(z.invoice) },
                            modifier = Modifier.weight(1f),
                        ) { Text(t("Ouvrir le portefeuille")) }
                        OutlinedButton(
                            onClick = { controller.copyToClipboard(t("facture Lightning"), z.invoice) },
                            modifier = Modifier.weight(1f),
                        ) { Text(t("Copier")) }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        t("Scannez le QR ou ouvrez votre portefeuille Lightning pour payer. Private Browser ne paie pas à votre place."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(onClick = { controller.clearZap() }) { Text(t("Nouveau zap")) }
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        OutlinedButton(onClick = { controller.goHome() }, modifier = Modifier.fillMaxWidth()) {
            Text(t("Retour à l'accueil"))
        }
    }
}
