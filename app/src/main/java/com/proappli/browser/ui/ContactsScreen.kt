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

/** Contacts Nostr (pb://contacts), stockés dans browser.db (_contacts), comme sur le bureau. */
@Composable
fun ContactsScreen(controller: BrowserController) {
    var name by remember { mutableStateOf("") }
    var value by remember { mutableStateOf("") }
    var shown by remember { mutableStateOf<String?>(null) }
    var notes by remember { mutableStateOf("") }

    LaunchedEffect(Unit) { controller.loadContacts() }
    // Adresse partagée depuis une autre application, même si cette page était déjà ouverte.
    LaunchedEffect(controller.sharedAddress) {
        if (controller.sharedAddress.isNotEmpty()) value = controller.takeSharedAddress()
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        Text(t("Contacts"), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(
            t("Votre carnet reste sur ce téléphone."),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))
        if (value.isNotEmpty()) {
            AddContact(controller, name, { name = it }, value, { value = it }, notes, { notes = it })
            Spacer(Modifier.height(16.dp))
        }
        MyAddresses(controller)
        Spacer(Modifier.height(16.dp))
        Text(t("Mes contacts"), style = MaterialTheme.typography.titleMedium)

        if (controller.contacts.isEmpty()) {
            Text(
                t("Aucun contact. Demandez son adresse à la personne, puis collez-la ou scannez son QR code ci-dessous."),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            controller.contacts.forEach { contact ->
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                ) {
                    Column(Modifier.padding(10.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            NpubAvatar(contact.npub.ifBlank { contact.pubkey }, contact.label, 36.dp, Modifier.padding(end = 8.dp))
                            Text(contact.label, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                            if (contact.nip05.isNotBlank()) {
                                Text(
                                    contact.nip05,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                        val npub = contact.npub
                        if (npub.isNotBlank()) {
                            Text(
                                if (npub.length > 20) npub.take(16) + "…" + npub.takeLast(6) else npub,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (contact.notes.isNotBlank()) {
                            Spacer(Modifier.height(2.dp))
                            Text(contact.notes, style = MaterialTheme.typography.bodySmall)
                        }
                        Spacer(Modifier.height(4.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { controller.openDmWith(contact.pubkey) },
                                enabled = controller.activeIdentityOrNull() != null,
                                modifier = Modifier.weight(1f),
                            ) { Text(t("Écrire")) }
                            OutlinedButton(
                                onClick = { shown = if (shown == contact.pubkey) null else contact.pubkey },
                                enabled = npub.isNotBlank(),
                                modifier = Modifier.weight(1f),
                            ) { Text(t("Adresse")) }
                            OutlinedButton(
                                onClick = { controller.deleteContact(contact.pubkey) },
                                modifier = Modifier.weight(1f),
                            ) { Text(t("Suppr.")) }
                        }
                        if (shown == contact.pubkey) AddressCard(controller, npub, mine = false)
                    }
                }
                HorizontalDivider(Modifier.padding(vertical = 2.dp))
            }
        }

        Spacer(Modifier.height(16.dp))
        if (value.isEmpty()) AddContact(controller, name, { name = it }, value, { value = it }, notes, { notes = it })
        Spacer(Modifier.height(8.dp))
        Text(
            t("Pour démarrer une conversation : bouton « Écrire » sur un contact, ou page Messages privés. Les messages privés nécessitent un profil Nostr actif (pas le mode anonyme)."),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(16.dp))
        OutlinedButton(onClick = { controller.goHome() }, modifier = Modifier.fillMaxWidth()) {
            Text(t("Retour à l'accueil"))
        }
    }
}

@Composable
private fun AddContact(
    controller: BrowserController,
    name: String, onName: (String) -> Unit,
    value: String, onValue: (String) -> Unit,
    notes: String, onNotes: (String) -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(t("Ajouter un contact"), style = MaterialTheme.typography.titleMedium)
            Text(t("Copiez le message reçu en entier puis touchez Coller, ou scannez le QR code de la personne."), style = MaterialTheme.typography.bodySmall)
            AddressField(controller, value, onValue)
            OutlinedTextField(name, onName, label = { Text(t("Nom (ex. David)")) }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            OutlinedTextField(notes, onNotes, label = { Text(t("Note (facultatif)")) }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            Spacer(Modifier.height(6.dp))
            Button(
                onClick = {
                    if (controller.addContact(name, value, notes)) {
                        onName(""); onValue(""); onNotes("")
                    }
                },
                enabled = value.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
            ) { Text(t("Ajouter le contact")) }
        }
    }
}
