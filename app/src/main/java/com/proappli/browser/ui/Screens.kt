package com.proappli.browser.ui

import com.proappli.browser.data.Credits
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.proappli.browser.browser.BrowserController
import com.proappli.browser.data.SEARCH_ENGINES
import com.proappli.browser.data.ThemeCatalog
import com.proappli.browser.nostr.NostrIdentity

// ---------------------------------------------------------------------- Accueil

@Composable
fun HomeScreen(controller: BrowserController) {
    var query by remember { mutableStateOf("") }
    val focusManager = LocalFocusManager.current
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        Text("Private Browser", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text(
            "Navigateur libre, vie privée par défaut — aucun compte, aucune télémétrie.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val activeIdent = controller.identities.firstOrNull { it.id == controller.activeIdentityId }
        Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            ProfileAvatar(activeIdent, size = 22.dp)
            Spacer(Modifier.width(6.dp))
            Text(
                "Profil Nostr : " + (activeIdent?.label ?: "anonyme (aucune clé)"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Spacer(Modifier.height(16.dp))
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            placeholder = { Text("Rechercher sur ${controller.settings.search_name}") },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = {
                if (query.isNotBlank()) {
                    focusManager.clearFocus()
                    controller.navigate(controller.activeTabId, query)
                    query = ""
                }
            }),
            trailingIcon = {
                IconButton(onClick = {
                    if (query.isNotBlank()) {
                        controller.navigate(controller.activeTabId, query)
                        query = ""
                    }
                }) { Icon(Icons.Default.Search, contentDescription = "Rechercher") }
            },
        )
        Spacer(Modifier.height(16.dp))
        SupportCard(controller)
        Text("Accès rapides", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { controller.navigate(controller.activeTabId, "https://proappli.com/") },
                modifier = Modifier.weight(1f),
            ) { Text("ProAppli") }
            OutlinedButton(
                onClick = { controller.openInternal(controller.activeTabId, "pb://play") },
                modifier = Modifier.weight(1f),
            ) { Text("Jeux ProAppli") }
        }
        Spacer(Modifier.height(6.dp))
        OutlinedButton(
            onClick = { controller.newTab(isPrivate = true) },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Ouvrir un onglet privé") }
        Spacer(Modifier.height(16.dp))
        Text("Favoris", style = MaterialTheme.typography.titleMedium)
        if (controller.bookmarks.isEmpty()) {
            Text(
                "Aucun favori. Menu ⋮ › Ajouter aux favoris depuis un site.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            controller.bookmarks.forEach { b ->
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clickable { controller.navigate(controller.activeTabId, b.url) }
                        .padding(vertical = 6.dp)
                ) {
                    Text(b.title, maxLines = 1, style = MaterialTheme.typography.bodyMedium)
                    Text(
                        b.url,
                        maxLines = 1,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Text("Pages internes", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { controller.openInternal(controller.activeTabId, "pb://feed") },
                modifier = Modifier.weight(1f),
            ) { Text("Fil public") }
            OutlinedButton(
                onClick = { controller.openInternal(controller.activeTabId, "pb://dm") },
                modifier = Modifier.weight(1f),
            ) { Text("Messages privés") }
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { controller.openInternal(controller.activeTabId, "pb://contacts") },
                modifier = Modifier.weight(1f),
            ) { Text("Contacts") }
            OutlinedButton(
                onClick = { controller.openInternal(controller.activeTabId, "pb://zaps") },
                modifier = Modifier.weight(1f),
            ) { Text("Zaps") }
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { controller.openInternal(controller.activeTabId, "pb://weather") },
                modifier = Modifier.weight(1f),
            ) { Text("Météo") }
            OutlinedButton(
                onClick = { controller.openInternal(controller.activeTabId, "pb://music") },
                modifier = Modifier.weight(1f),
            ) { Text("Radios") }
        }
        Spacer(Modifier.height(6.dp))
        OutlinedButton(
            onClick = { controller.openInternal(controller.activeTabId, "pb://books") },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Livres à lire ou à écouter") }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { controller.openInternal(controller.activeTabId, "pb://tv") },
                modifier = Modifier.weight(1f),
            ) { Text("TV en direct") }
            OutlinedButton(
                onClick = { controller.openInternal(controller.activeTabId, "pb://files") },
                modifier = Modifier.weight(1f),
            ) { Text("Mes fichiers") }
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { controller.openInternal(controller.activeTabId, "pb://news") },
                modifier = Modifier.weight(1f),
            ) { Text("Actualités") }
            OutlinedButton(
                onClick = { controller.openInternal(controller.activeTabId, "pb://passwords") },
                modifier = Modifier.weight(1f),
            ) { Text("Mots de passe") }
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { controller.openInternal(controller.activeTabId, "pb://history") },
                modifier = Modifier.weight(1f),
            ) { Text("Historique") }
            OutlinedButton(
                onClick = { controller.openInternal(controller.activeTabId, "pb://nostr") },
                modifier = Modifier.weight(1f),
            ) { Text("Nostr") }
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { controller.openInternal(controller.activeTabId, "pb://settings") },
                modifier = Modifier.weight(1f),
            ) { Text("Paramètres") }
            OutlinedButton(
                onClick = { controller.openInternal(controller.activeTabId, "pb://about") },
                modifier = Modifier.weight(1f),
            ) { Text("À propos") }
        }
        Spacer(Modifier.height(24.dp))
    }
}

// ------------------------------------------------------------------ À propos

@Composable
fun AboutScreen(controller: BrowserController) {
    val lang = aboutLang(controller.activeTab()?.url)
    val fr = lang == "fr"
    val scroll = rememberScrollState()
    val toCredits = controller.activeTab()?.url.orEmpty().contains("credits=1")
    var creditsY by remember { mutableStateOf(-1) }
    LaunchedEffect(toCredits, creditsY >= 0) { if (toCredits && creditsY >= 0) scroll.scrollTo(creditsY) }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(scroll)
            .padding(16.dp)
    ) {
        Text(
            if (fr) "À propos de Private Browser" else "About Private Browser",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (fr) Button(onClick = {}) { Text("Français") } else OutlinedButton(onClick = {
                controller.openInternal(controller.activeTabId, "pb://about?lang=fr")
            }) { Text("Français") }
            if (!fr) Button(onClick = {}) { Text("English") } else OutlinedButton(onClick = {
                controller.openInternal(controller.activeTabId, "pb://about?lang=en")
            }) { Text("English") }
        }
        Spacer(Modifier.height(12.dp))
        if (fr) {
            Text(
                "ProAppli Private Browser — version Android ${controller.currentVersionName()}.\n\n" +
                    "Navigateur web libre (GPL-3.0-or-later) orienté vie privée : pas de compte obligatoire " +
                    "(mode anonyme possible), pas de télémétrie, données stockées localement dans le profil " +
                    "de l'application.\n\n" +
                    "Formats de fichiers, adresses pb://, identités Nostr (NIP-19/NIP-04/NIP-07), favoris " +
                    "et réglages sont partagés avec les versions Linux et Windows. Moteur de rendu : " +
                    "Android System WebView (Chromium), avec blocage des publicités et pisteurs.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(12.dp))
            Text("Nostr (NIP-07) et Zaps", style = MaterialTheme.typography.titleMedium)
            Text(
                "Les clés Nostr restent sur l'appareil, chiffrées par Android Keystore. Les sites demandent " +
                    "votre accord pour connaître votre clé publique ou signer un événement ; en mode anonyme, " +
                    "aucune clé n'est exposée. Les zaps Lightning passent par votre propre portefeuille.",
                style = MaterialTheme.typography.bodySmall,
            )
            Spacer(Modifier.height(12.dp))
            Text("Vie privée : connexions réseau", style = MaterialTheme.typography.titleMedium)
            Text(
                "Aucune télémétrie. En dehors des sites visités, l'application contacte uniquement : la source " +
                    "des listes de blocage (à la demande), les services Lightning (zaps), et proappli.com pour " +
                    "vérifier les mises à jour (au plus une fois par jour, désactivable).",
                style = MaterialTheme.typography.bodySmall,
            )
        } else {
            Text(
                "ProAppli Private Browser — Android version ${controller.currentVersionName()}.\n\n" +
                    "Free, privacy-first web browser (GPL-3.0-or-later): no mandatory account (anonymous mode " +
                    "available), no telemetry, data stored locally in the app profile.\n\n" +
                    "File formats, pb:// pages, Nostr identities (NIP-19/NIP-04/NIP-07), bookmarks and settings " +
                    "are shared with the Linux and Windows versions. Rendering engine: Android System WebView " +
                    "(Chromium), with ad and tracker blocking.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(12.dp))
            Text("Nostr (NIP-07) and Zaps", style = MaterialTheme.typography.titleMedium)
            Text(
                "Nostr private keys stay on the device, encrypted with Android Keystore. Websites ask for your " +
                    "permission before reading your public key or signing an event; in anonymous mode no key is " +
                    "exposed. Lightning zaps are paid with your own wallet.",
                style = MaterialTheme.typography.bodySmall,
            )
            Spacer(Modifier.height(12.dp))
            Text("Privacy: network connections", style = MaterialTheme.typography.titleMedium)
            Text(
                "No telemetry. Besides the websites you visit, the app only contacts: blocklist sources (on " +
                    "demand), Lightning services (zaps), and proappli.com to check for updates (at most once a " +
                    "day, can be disabled).",
                style = MaterialTheme.typography.bodySmall,
            )
        }
        Spacer(Modifier.height(12.dp))
        Text(
            if (fr) "Licence : GPL-3.0-or-later (AGPL-3.0-or-later pour la partie serveur proappli.com)."
            else "License: GPL-3.0-or-later (AGPL-3.0-or-later for the proappli.com server part).",
            style = MaterialTheme.typography.bodySmall,
        )
        Spacer(Modifier.height(12.dp))
        Button(onClick = { controller.openFeedback() }, modifier = Modifier.fillMaxWidth()) {
            Text(if (fr) "Signaler un bug / une idée" else "Report a bug / share an idea")
        }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(
            onClick = { controller.navigate(controller.activeTabId, "https://proappli.com/") },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("proappli.com") }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = { controller.goHome() }, modifier = Modifier.fillMaxWidth()) {
            Text(if (fr) "Retour à l'accueil" else "Back to home")
        }
        Spacer(Modifier.height(20.dp))
        CompanyBox(controller, fr)
        Spacer(Modifier.height(20.dp))
        Column(Modifier.onGloballyPositioned { creditsY = it.positionInParent().y.toInt() }) {
            Text(if (fr) "Crédits" else "Credits", style = MaterialTheme.typography.titleLarge)
            Text(
                if (fr) "Les sources et logiciels sur lesquels ce navigateur s'appuie. Merci à leurs auteurs."
                else "The sources and software this browser relies on. Thank you to their authors.",
                style = MaterialTheme.typography.bodySmall,
            )
            listOf(
                (if (fr) "Données et services en ligne" else "Online data and services") to Credits.SERVICES,
                (if (fr) "Bibliothèques et logiciels" else "Libraries and software") to Credits.LIBRARIES,
            ).forEach { (title, items) ->
                Spacer(Modifier.height(10.dp))
                Text(title, style = MaterialTheme.typography.titleMedium)
                items.forEach { c ->
                    Column(
                        Modifier.fillMaxWidth()
                            .clickable { controller.navigate(controller.activeTabId, c.url) }
                            .padding(vertical = 6.dp)
                    ) {
                        Text(c.name, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            (if (fr) c.fr else c.en) + if (c.license.isNotEmpty()) " (${c.license})" else "",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

private fun aboutLang(url: String?): String {
    val query = url?.substringAfter('?', "") ?: ""
    val value = query.split('&').firstOrNull { it.startsWith("lang=") }?.substringAfter('=')?.lowercase()
    return if (value == "en") "en" else "fr"
}

@Composable
fun UnavailableScreen(controller: BrowserController, uri: String) {
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text("Page interne non disponible", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(8.dp))
        Text(
            "L'adresse ${uri.ifBlank { "pb://…" }} n'existe pas encore dans la version Android de Private Browser.",
            style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(Modifier.height(16.dp))
        Button(onClick = { controller.goHome() }) { Text("Retour à l'accueil") }
    }
}

// --------------------------------------------------------------------- Favoris

@Composable
fun BookmarksScreen(controller: BrowserController) {
    val context = LocalContext.current
    var title by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var folder by remember { mutableStateOf("") }
    var editingUrl by remember { mutableStateOf<String?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.openOutputStream(uri)?.use {
                    it.write(controller.exportBookmarksJson().toByteArray(Charsets.UTF_8))
                }
                controller.toast("Favoris exportés")
            } catch (_: Exception) {
                controller.toast("Export impossible")
            }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try {
                val text = context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
                controller.importBookmarksJson(text)
            } catch (_: Exception) {
                controller.toast("Lecture du fichier impossible")
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        Text("Favoris", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { exportLauncher.launch("bookmarks.json") },
                modifier = Modifier.weight(1f),
            ) { Text("Exporter (JSON)") }
            OutlinedButton(
                onClick = { importLauncher.launch(arrayOf("application/json", "text/plain", "text/*")) },
                modifier = Modifier.weight(1f),
            ) { Text("Importer (JSON)") }
        }
        Spacer(Modifier.height(8.dp))
        if (controller.bookmarks.isEmpty()) {
            Text("Aucun favori enregistré.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            controller.bookmarks.forEachIndexed { idx, b ->
                Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    if (editingUrl == b.url) {
                        var eTitle by remember(b.url) { mutableStateOf(b.title) }
                        var eUrl by remember(b.url) { mutableStateOf(b.url) }
                        var eFolder by remember(b.url) { mutableStateOf(b.folder) }
                        OutlinedTextField(
                            value = eTitle, onValueChange = { eTitle = it },
                            label = { Text("Titre") }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                        )
                        OutlinedTextField(
                            value = eUrl, onValueChange = { eUrl = it },
                            label = { Text("Adresse") }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                        )
                        OutlinedTextField(
                            value = eFolder, onValueChange = { eFolder = it },
                            label = { Text("Dossier (facultatif)") }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                        )
                        Row {
                            TextButton(onClick = {
                                if (eUrl.isNotBlank()) {
                                    controller.updateBookmark(b.url, eTitle, eUrl, eFolder)
                                    editingUrl = null
                                }
                            }) { Text("Enregistrer") }
                            TextButton(onClick = { editingUrl = null }) { Text("Annuler") }
                        }
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(
                                Modifier
                                    .weight(1f)
                                    .clickable { controller.navigate(controller.activeTabId, b.url) }
                            ) {
                                Text(b.title, maxLines = 1)
                                Text(b.url, maxLines = 1, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                if (b.folder.isNotBlank()) {
                                    Text("📁 ${b.folder}", fontSize = 10.sp, color = MaterialTheme.colorScheme.primary)
                                }
                            }
                            TextButton(onClick = { editingUrl = b.url }) { Text("Modifier") }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(enabled = idx > 0, onClick = { controller.moveBookmark(b.url, -1) }) { Text("↑ Monter") }
                            TextButton(
                                enabled = idx < controller.bookmarks.size - 1,
                                onClick = { controller.moveBookmark(b.url, +1) },
                            ) { Text("↓ Descendre") }
                            Spacer(Modifier.weight(1f))
                            TextButton(onClick = {
                                controller.removeBookmark(b.url)
                                if (editingUrl == b.url) editingUrl = null
                            }) { Text("Retirer") }
                        }
                    }
                }
                HorizontalDivider()
            }
        }
        Spacer(Modifier.height(16.dp))
        Text("Ajouter un favori", style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(
            value = title, onValueChange = { title = it },
            label = { Text("Titre") }, modifier = Modifier.fillMaxWidth(), singleLine = true,
        )
        OutlinedTextField(
            value = url, onValueChange = { url = it },
            label = { Text("Adresse (https://…)") }, modifier = Modifier.fillMaxWidth(), singleLine = true,
        )
        OutlinedTextField(
            value = folder, onValueChange = { folder = it },
            label = { Text("Dossier (facultatif)") }, modifier = Modifier.fillMaxWidth(), singleLine = true,
        )
        Spacer(Modifier.height(4.dp))
        Button(onClick = {
            if (url.isNotBlank()) {
                controller.addBookmark(title, url, folder)
                title = ""; url = ""; folder = ""
            }
        }) { Text("Ajouter") }
        Spacer(Modifier.height(16.dp))
        OutlinedButton(onClick = { controller.goHome() }, modifier = Modifier.fillMaxWidth()) { Text("Retour à l'accueil") }
    }
}

// ------------------------------------------------------------------ Historique

@Composable
fun HistoryScreen(controller: BrowserController) {
    LaunchedEffect(Unit) { controller.loadHistory() }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        Text("Historique", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        if (controller.historyItems.isEmpty()) {
            Text(
                if (controller.historyLoading) "Chargement…" else "Historique vide. Les onglets privés n'y figurent jamais.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            controller.historyItems.forEach { h ->
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clickable { controller.openHistoryEntry(h) }
                        .padding(vertical = 6.dp)
                ) {
                    Text(h.title.ifBlank { h.url }, maxLines = 1)
                    Text(
                        h.url,
                        maxLines = 1,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        h.visitedAt.take(19).replace('T', ' '),
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                HorizontalDivider()
            }
        }
        Spacer(Modifier.height(16.dp))
        OutlinedButton(onClick = { controller.clearBrowsingData() }, modifier = Modifier.fillMaxWidth()) {
            Text("Effacer l'historique et les données de navigation")
        }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = { controller.goHome() }, modifier = Modifier.fillMaxWidth()) { Text("Retour à l'accueil") }
    }
}

// ------------------------------------------------------------------ Paramètres

@Composable
fun SettingsScreen(controller: BrowserController) {
    val s = controller.settings
    val context = LocalContext.current
    val themes = remember { ThemeCatalog.load(context) }
    var relayInput by remember { mutableStateOf("") }
    // Lu pour recomposer après une mise à jour des listes ou un changement de réglage.
    val blockListRefresh = controller.blockListRefresh
    val listInfos = remember(s.enabled_blocklists, blockListRefresh) { controller.blockListInfos() }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        Text("Paramètres", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(12.dp))

        Text("Protection", style = MaterialTheme.typography.titleMedium)
        ProtectionOption(controller, "standard", "Standard", "Blocage des publicités et pisteurs, nettoyage des paramètres de suivi.")
        ProtectionOption(controller, "strict", "Strict", "Comme Standard + passage forcé en HTTPS des adresses saisies ou suivies.")
        ProtectionOption(controller, "off", "Désactivé", "Aucun blocage ni nettoyage d'URL.")
        Spacer(Modifier.height(6.dp))
        SwitchRow(
            "Bloquer publicités et traqueurs",
            "Listes activées ci-dessous + vos listes noire et blanche.",
            s.adblock_enabled,
        ) { controller.updateSettings(s.copy(adblock_enabled = it)) }
        SwitchRow(
            "Effacer les données à la fermeture",
            "Cookies, cache et stockage local supprimés quand l'application se termine.",
            s.clean_on_exit,
        ) { controller.updateSettings(s.copy(clean_on_exit = it)) }

        Spacer(Modifier.height(12.dp))
        Text("Thème", style = MaterialTheme.typography.titleMedium)
        ThemeOption(controller, "auto", "Système (clair / sombre)", null)
        themes.forEach { theme ->
            ThemeOption(controller, theme.id, theme.name, theme.accent)
        }

        Spacer(Modifier.height(12.dp))
        Text("Moteur de recherche", style = MaterialTheme.typography.titleMedium)
        SEARCH_ENGINES.forEach { (name, url) ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { controller.updateSettings(s.copy(search_name = name, search_url = url)) }
                    .padding(vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = s.search_name == name, onClick = null)
                Text(name)
            }
        }

        Spacer(Modifier.height(12.dp))
        Text("Listes de blocage", style = MaterialTheme.typography.titleMedium)
        listInfos.forEach { info ->
            Row(
                Modifier.fillMaxWidth().padding(vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(info.title)
                    Text(
                        info.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    val details = buildString {
                        append("${info.count} domaines")
                        if (info.updated != null) append(" · mis à jour le ${info.updated}")
                        else if (info.builtin) append(" · intégrée")
                    }
                    Text(details, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = info.enabled, onCheckedChange = { controller.setBlockListEnabled(info.id, it) })
            }
            HorizontalDivider()
        }
        Spacer(Modifier.height(6.dp))
        Button(
            onClick = { controller.updateAllBlockLists() },
            enabled = !controller.blockListUpdating,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(if (controller.blockListUpdating) "Mise à jour des listes…" else "Mettre à jour les listes téléchargeables")
        }
        Spacer(Modifier.height(8.dp))
        ListEditor(
            "Liste blanche (autorisés)", s.whitelist,
            onAdd = { controller.addListEntry(it, toBlacklist = false) },
            onRemove = { controller.removeListEntry(it, fromBlacklist = false) },
        )
        ListEditor(
            "Liste noire (bloqués)", s.blacklist,
            onAdd = { controller.addListEntry(it, toBlacklist = true) },
            onRemove = { controller.removeListEntry(it, fromBlacklist = true) },
        )

        Spacer(Modifier.height(12.dp))
        Text("Relais Nostr", style = MaterialTheme.typography.titleMedium)
        Text(
            "Utilisés pour le fil public (pb://feed) et les messages privés (pb://dm). Gardez au moins un relais.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        controller.nostrRelays.forEach { url ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(url, modifier = Modifier.weight(1f), fontSize = 12.sp)
                TextButton(onClick = { controller.removeNostrRelay(url) }) { Text("Retirer") }
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = relayInput,
                onValueChange = { relayInput = it },
                modifier = Modifier.weight(1f),
                singleLine = true,
                placeholder = { Text("wss://relais.example") },
            )
            Spacer(Modifier.width(6.dp))
            TextButton(onClick = {
                if (controller.addNostrRelay(relayInput)) relayInput = ""
            }) { Text("Ajouter") }
        }

        Spacer(Modifier.height(12.dp))
        Text("Réseau et mises à jour", style = MaterialTheme.typography.titleMedium)
        OutlinedButton(onClick = { controller.openInternal(controller.activeTabId, "pb://dns") }, modifier = Modifier.fillMaxWidth()) {
            Text("DNS sécurisé (DNS privé Android)")
        }
        Spacer(Modifier.height(6.dp))
        listOf(
            "ask" to "Mises à jour : me demander",
            "on" to "Mises à jour : vérifier automatiquement (1 fois/jour)",
            "off" to "Mises à jour : désactivé",
        ).forEach { (value, label) ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { controller.setUpdateCheckMode(value) }
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = s.update_check == value, onClick = null)
                Text(label, style = MaterialTheme.typography.bodyMedium)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { controller.checkForUpdates(force = true, userInitiated = true) },
                enabled = !controller.updateChecking,
                modifier = Modifier.weight(1f),
            ) { Text(if (controller.updateChecking) "Vérification…" else "Vérifier") }
            OutlinedButton(
                onClick = { controller.openInternal(controller.activeTabId, "pb://update") },
                modifier = Modifier.weight(1f),
            ) { Text("Page mises à jour") }
        }
        controller.updateInfo?.let {
            Spacer(Modifier.height(4.dp))
            Text("Mise à jour disponible : ${it.version}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        }

        Spacer(Modifier.height(12.dp))
        Text("Système et aide", style = MaterialTheme.typography.titleMedium)
        OutlinedButton(onClick = { controller.requestDefaultBrowser() }, modifier = Modifier.fillMaxWidth()) {
            Text("Définir Private Browser comme navigateur par défaut")
        }
        Spacer(Modifier.height(6.dp))
        OutlinedButton(onClick = { controller.openFeedback() }, modifier = Modifier.fillMaxWidth()) {
            Text("Signaler un bug / une idée (écrire à ProAppli)")
        }
        Spacer(Modifier.height(6.dp))
        OutlinedButton(onClick = { controller.clearBrowsingData() }, modifier = Modifier.fillMaxWidth()) {
            Text("Effacer les données de navigation")
        }
        Spacer(Modifier.height(12.dp))
        Text(
            "Version ${controller.currentVersionName()} — paquet com.proappli.browser — GPL-3.0-or-later.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(16.dp))
        OutlinedButton(onClick = { controller.goHome() }, modifier = Modifier.fillMaxWidth()) { Text("Retour à l'accueil") }
    }
}

@Composable
private fun ThemeOption(controller: BrowserController, id: String, name: String, accentHex: String?) {
    val selected = controller.settings.theme_id == id
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { controller.selectTheme(id) }
            .padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        if (accentHex != null) {
            Box(
                Modifier
                    .padding(end = 8.dp)
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(parseThemeColor(accentHex))
            )
        }
        Text(name)
    }
}

private fun parseThemeColor(hex: String): androidx.compose.ui.graphics.Color = try {
    androidx.compose.ui.graphics.Color(android.graphics.Color.parseColor(hex.trim()))
} catch (_: Exception) {
    androidx.compose.ui.graphics.Color(0xFF1D4ED8)
}

@Composable
private fun ProtectionOption(controller: BrowserController, value: String, title: String, desc: String) {
    val s = controller.settings
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { controller.updateSettings(s.copy(protection_level = value)) }
            .padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = s.protection_level == value, onClick = null)
        Column {
            Text(title)
            Text(desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SwitchRow(title: String, desc: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title)
            Text(desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun ListEditor(
    title: String,
    entries: List<String>,
    onAdd: (String) -> Unit,
    onRemove: (String) -> Unit,
) {
    var input by remember { mutableStateOf("") }
    Text(title, style = MaterialTheme.typography.labelLarge)
    if (entries.isEmpty()) {
        Text("Vide", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    } else {
        entries.forEach { d ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(d, modifier = Modifier.weight(1f))
                TextButton(onClick = { onRemove(d) }) { Text("Retirer") }
            }
        }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = input,
            onValueChange = { input = it },
            modifier = Modifier.weight(1f),
            singleLine = true,
            placeholder = { Text("exemple.com") },
        )
        Spacer(Modifier.width(6.dp))
        TextButton(onClick = {
            if (input.isNotBlank()) {
                onAdd(input)
                input = ""
            }
        }) { Text("Ajouter") }
    }
}

// ----------------------------------------------------------------------- Nostr

@Composable
fun NostrScreen(controller: BrowserController) {
    var newName by remember { mutableStateOf("") }
    var importValue by remember { mutableStateOf("") }
    var importName by remember { mutableStateOf("") }
    var reveal by remember { mutableStateOf<Pair<NostrIdentity, String>?>(null) }
    var deleteTarget by remember { mutableStateOf<NostrIdentity?>(null) }
    var qrNpub by remember { mutableStateOf<NostrIdentity?>(null) }
    var allowedSites by remember { mutableStateOf(controller.nip07AllowedSites()) }

    LaunchedEffect(Unit) { controller.refreshIdentities() }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        Text("Identité Nostr", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(
            "Clé privée chiffrée par Android Keystore, jamais envoyée sur Internet. " +
                "Les sites utilisent window.nostr (NIP-07) et vous demandent votre accord.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))
        val active = controller.identities.firstOrNull { it.id == controller.activeIdentityId }
        if (active == null) {
            if (controller.identities.isEmpty()) {
                Text("Aucune identité pour l'instant. Créez-en une ou importez votre clé.", style = MaterialTheme.typography.bodyMedium)
            } else {
                Text(
                    "Mode anonyme : aucun profil Nostr utilisé. Les sites compatibles NIP-07 reçoivent un refus " +
                        "sans demande et les jeux ProAppli ne reçoivent aucune clé.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "Choisissez un profil ci-dessous pour quitter le mode anonyme.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            Text("Identité active : ${active.label}", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            Text("npub", style = MaterialTheme.typography.labelMedium)
            SelectionContainer { Text(active.npub, fontFamily = FontFamily.Monospace, fontSize = 12.sp) }
            Spacer(Modifier.height(4.dp))
            Text("Clé publique (hex)", style = MaterialTheme.typography.labelMedium)
            SelectionContainer { Text(active.pubkeyHex, fontFamily = FontFamily.Monospace, fontSize = 11.sp) }
            Spacer(Modifier.height(4.dp))
            val canSign = controller.identityCanSign(active)
            Text(
                if (canSign) "Clé privée disponible : signature NIP-07 possible."
                else "Lecture seule : clé privée absente ou illisible (npub seul).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { controller.copyToClipboard("npub", active.npub) },
                    modifier = Modifier.weight(1f),
                ) { Text("Copier npub") }
                OutlinedButton(
                    onClick = { qrNpub = active },
                    modifier = Modifier.weight(1f),
                ) { Text("QR npub") }
            }
            Spacer(Modifier.height(6.dp))
            OutlinedButton(
                onClick = {
                    val nsec = controller.exportNsec(active.id)
                    if (nsec != null) reveal = active to nsec else controller.toast("Clé privée indisponible")
                },
                enabled = canSign,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Afficher / sauvegarder la clé privée (nsec)") }
            Spacer(Modifier.height(6.dp))
            OutlinedButton(
                onClick = { controller.setAnonymousProfile() },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Passer en mode anonyme (aucune clé)") }
        }
        active?.let { ident ->
            Spacer(Modifier.height(12.dp))
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(12.dp)) {
                    Text("Profil public Nostr (kind 0)", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Publié sur les relais de profils pour que les autres voient votre nom et votre adresse " +
                            "Lightning (utile pour recevoir des zaps).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    var pName by remember(ident.id, ident.name) { mutableStateOf(ident.name) }
                    var pAbout by remember(ident.id, ident.pubkeyHex) { mutableStateOf(controller.cachedProfileAbout(ident.pubkeyHex)) }
                    var pLud16 by remember(ident.id, ident.lud16) { mutableStateOf(ident.lud16) }
                    OutlinedTextField(
                        value = pName, onValueChange = { pName = it },
                        label = { Text("Nom affiché") }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                    )
                    OutlinedTextField(
                        value = pAbout, onValueChange = { pAbout = it },
                        label = { Text("Présentation (facultatif)") }, modifier = Modifier.fillMaxWidth(), maxLines = 3,
                    )
                    OutlinedTextField(
                        value = pLud16, onValueChange = { pLud16 = it },
                        label = { Text("Adresse Lightning lud16 (pour recevoir des zaps)") },
                        modifier = Modifier.fillMaxWidth(), singleLine = true,
                    )
                    Spacer(Modifier.height(6.dp))
                    Button(
                        onClick = { controller.publishProfile(pName, pAbout, pLud16) },
                        enabled = !controller.profilePublishing && controller.identityCanSign(ident),
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(if (controller.profilePublishing) "Publication…" else "Publier mon profil") }
                    controller.profileStatus?.let {
                        Spacer(Modifier.height(4.dp))
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Text("Toutes les identités", style = MaterialTheme.typography.titleMedium)
        if (controller.identities.isEmpty()) {
            Text("—", color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            controller.identities.forEach { ident ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(ident.label)
                        Text(
                            ident.npub.take(18) + "…" + ident.npub.takeLast(6),
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (ident.id != controller.activeIdentityId) {
                        TextButton(onClick = { controller.setActiveIdentity(ident.id) }) { Text("Activer") }
                    }
                    TextButton(onClick = { deleteTarget = ident }) { Text("Supprimer") }
                }
                HorizontalDivider()
            }
        }
        Spacer(Modifier.height(12.dp))
        Text("Créer une identité", style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(
            value = newName,
            onValueChange = { newName = it },
            label = { Text("Nom (ex. « Moi »)") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
        )
        Spacer(Modifier.height(4.dp))
        Button(onClick = {
            controller.createIdentity(newName)
            newName = ""
        }, modifier = Modifier.fillMaxWidth()) { Text("Créer une nouvelle identité Nostr") }
        Spacer(Modifier.height(12.dp))
        Text("Importer une clé", style = MaterialTheme.typography.titleMedium)
        NostrImportControls(
            importValue = importValue,
            onImportValueChange = { importValue = it },
            importName = importName,
            onImportNameChange = { importName = it },
            onImport = {
                if (importValue.isNotBlank() && controller.importIdentity(importValue, importName)) {
                    importValue = ""
                    importName = ""
                }
            },
        )
        Spacer(Modifier.height(16.dp))
        Text("Autorisations NIP-07 (« Toujours »)", style = MaterialTheme.typography.titleMedium)
        if (allowedSites.isEmpty()) {
            Text(
                "Aucun site autorisé automatiquement. Chaque demande réaffiche une confirmation.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            allowedSites.forEach { site ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(site, modifier = Modifier.weight(1f))
                    TextButton(onClick = {
                        controller.revokeNip07Site(site)
                        allowedSites = controller.nip07AllowedSites()
                    }) { Text("Retirer") }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        OutlinedButton(onClick = { controller.goHome() }, modifier = Modifier.fillMaxWidth()) { Text("Retour à l'accueil") }
    }

    reveal?.let { (ident, nsec) ->
        AlertDialog(
            onDismissRequest = { reveal = null },
            title = { Text("Clé privée (nsec)") },
            text = {
                Column {
                    Text(
                        "À garder secrète. Copiez-la dans un gestionnaire de mots de passe, sur papier, " +
                            "ou scannez ce QR depuis un autre appareil pour importer l'identité ${ident.label}.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Spacer(Modifier.height(8.dp))
                    QrImage(
                        nsec,
                        modifier = Modifier
                            .size(220.dp)
                            .align(Alignment.CenterHorizontally),
                    )
                    Spacer(Modifier.height(8.dp))
                    SelectionContainer { Text(nsec, fontFamily = FontFamily.Monospace, fontSize = 12.sp) }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    controller.copyToClipboard("nsec", nsec)
                    reveal = null
                }) { Text("Copier") }
            },
            dismissButton = { TextButton(onClick = { reveal = null }) { Text("Fermer") } },
        )
    }

    qrNpub?.let { ident ->
        AlertDialog(
            onDismissRequest = { qrNpub = null },
            title = { Text("QR npub") },
            text = {
                Column {
                    QrImage(
                        ident.npub,
                        modifier = Modifier
                            .size(240.dp)
                            .align(Alignment.CenterHorizontally),
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "QR de la clé publique (npub) : à scanner pour vous ajouter ou importer ce compte en lecture seule. Il ne donne pas accès à la clé privée.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    controller.copyToClipboard("npub", ident.npub)
                    qrNpub = null
                }) { Text("Copier npub") }
            },
            dismissButton = { TextButton(onClick = { qrNpub = null }) { Text("Fermer") } },
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Supprimer l'identité ?") },
            text = {
                Text("« ${target.label} » sera supprimée de cet appareil. Sans sauvegarde du nsec, l'identité est perdue.")
            },
            confirmButton = {
                TextButton(onClick = {
                    controller.removeIdentity(target.id)
                    deleteTarget = null
                }) { Text("Supprimer") }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Annuler") } },
        )
    }
}
