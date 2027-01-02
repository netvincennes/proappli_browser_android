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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.proappli.browser.browser.BrowserController
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Fil public Nostr (pb://feed) : notes kind 1 lues sur les relais, publication avec le profil actif. */
@Composable
fun FeedScreen(controller: BrowserController) {
    var draft by remember { mutableStateOf("") }
    var zapTarget by remember { mutableStateOf<com.proappli.browser.browser.FeedNote?>(null) }
    val active = controller.activeIdentityOrNull()

    LaunchedEffect(Unit) {
        controller.consumeFeedDraftPrefill()?.let { draft = it }
        if (controller.feedNotes.isEmpty() && !controller.feedLoading) controller.openFeed()
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        Text(t("Fil public Nostr"), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(
            t("Notes publiques (kind 1) lues sur les relais. Rien n'est chargé en arrière-plan : la synchronisation se fait à l'ouverture ou avec Rafraîchir."),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { controller.refreshFeed(manual = true) },
                enabled = !controller.feedLoading,
                modifier = Modifier.weight(1f),
            ) { Text(if (controller.feedLoading) t("Chargement…") else t("Rafraîchir")) }
            OutlinedButton(
                onClick = { controller.openInternal(controller.activeTabId, "pb://contacts") },
                modifier = Modifier.weight(1f),
            ) { Text(t("Contacts")) }
        }
        controller.feedStatus?.let {
            Spacer(Modifier.height(6.dp))
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (controller.feedMode == "discover") {
                Button(onClick = { controller.switchFeedMode("discover") }, modifier = Modifier.weight(1f)) { Text(t("Découvrir")) }
            } else {
                OutlinedButton(onClick = { controller.switchFeedMode("discover") }, modifier = Modifier.weight(1f)) { Text(t("Découvrir")) }
            }
            if (controller.feedMode == "following") {
                Button(onClick = { controller.switchFeedMode("following") }, modifier = Modifier.weight(1f)) { Text(t("Suivis ({0})", controller.follows.size)) }
            } else {
                OutlinedButton(onClick = { controller.switchFeedMode("following") }, modifier = Modifier.weight(1f)) { Text(t("Suivis ({0})", controller.follows.size)) }
            }
        }
        Spacer(Modifier.height(12.dp))

        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(12.dp)) {
                Text(t("Écrire une note publique"), style = MaterialTheme.typography.titleMedium)
                if (active == null) {
                    Text(
                        t("Mode anonyme : lecture seule. Choisissez un profil avec l'avatar en haut à droite pour publier."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else if (!controller.identityCanSign(active)) {
                    Text(
                        t("Profil « {0} » en lecture seule (clé privée indisponible) : publication impossible.", active.label),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                } else {
                    Text(
                        t("Publié en tant que {0}", active.label),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it.take(5000) },
                        placeholder = { Text(t("Quoi de neuf ?")) },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 2,
                        maxLines = 6,
                    )
                    Spacer(Modifier.height(6.dp))
                    Button(
                        onClick = {
                            if (controller.publishNote(draft)) draft = ""
                        },
                        enabled = draft.isNotBlank() && !controller.feedPublishing,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(if (controller.feedPublishing) t("Publication…") else t("Publier")) }
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        Text(t("Notes"), style = MaterialTheme.typography.titleMedium)
        if (controller.feedNotes.isEmpty()) {
            Text(
                if (controller.feedLoading) t("Chargement des notes…") else t("Aucune note pour l'instant."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            controller.feedNotes.forEach { note ->
                Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        NpubAvatar(note.pubkey, controller.labelFor(note.pubkey).ifBlank { note.authorName }, 36.dp, Modifier.padding(end = 8.dp))
                        Text(
                            controller.labelFor(note.pubkey).ifBlank { note.authorName },
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            formatFeedTime(note.createdAt),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        note.npub.let { if (it.length > 20) it.take(12) + "…" + it.takeLast(4) else it },
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(4.dp))
                    SelectionContainer {
                        Text(note.content, style = MaterialTheme.typography.bodyMedium)
                    }
                    Row {
                        TextButton(onClick = { zapTarget = note }) { Text(t("⚡ Zapper")) }
                        val reacted = controller.reactedByMe[note.id] == true
                        val reactCount = controller.reactionCounts[note.id] ?: 0
                        TextButton(onClick = { controller.reactToNote(note) }) {
                            Text((if (reacted) "❤️" else "🤍") + if (reactCount > 0) " $reactCount" else t(" Réagir"))
                        }
                        TextButton(onClick = { controller.repostNote(note) }) { Text(t("🔁 Republier")) }
                    }
                    Row {
                        val following = controller.isFollowing(note.pubkey)
                        TextButton(onClick = {
                            controller.toggleFollow(note.pubkey, controller.labelFor(note.pubkey))
                        }) { Text(if (following) t("✓ Suivi") else t("＋ Suivre")) }
                        TextButton(onClick = {
                            controller.addContact(controller.labelFor(note.pubkey), note.pubkey)
                        }) { Text(t("＋ Contact")) }
                    }
                }
                HorizontalDivider()
            }
        }

        Spacer(Modifier.height(16.dp))
        OutlinedButton(onClick = { controller.goHome() }, modifier = Modifier.fillMaxWidth()) {
            Text(t("Retour à l'accueil"))
        }
    }

    zapTarget?.let { note ->
        var zapAmount by remember(note.id) { mutableStateOf("1000") }
        var zapComment by remember(note.id) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { zapTarget = null },
            title = { Text(t("Zapper {0}", controller.labelFor(note.pubkey))) },
            text = {
                Column {
                    Text(
                        t("Zap NIP-57 sur cette note : une demande signée par votre profil et une facture Lightning seront préparées. L'adresse Lightning (lud16) vient du profil public de l'auteur."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = zapAmount,
                        onValueChange = { zapAmount = it.filter { c -> c.isDigit() }.take(9) },
                        label = { Text(t("Montant (sats)")) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = zapComment,
                        onValueChange = { zapComment = it.take(280) },
                        label = { Text(t("Message (facultatif)")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = (zapAmount.toIntOrNull() ?: 0) > 0,
                    onClick = {
                        controller.prepareZapForNote(note, zapAmount.toIntOrNull() ?: 0, zapComment)
                        zapTarget = null
                        controller.openInternal(controller.activeTabId, "pb://zaps")
                    },
                ) { Text(t("Préparer le zap")) }
            },
            dismissButton = {
                TextButton(onClick = { zapTarget = null }) { Text(t("Annuler")) }
            },
        )
    }
}

fun formatFeedTime(epochSec: Long): String {
    if (epochSec <= 0) return ""
    val now = System.currentTimeMillis() / 1000
    val diff = now - epochSec
    return when {
        diff in 0..59 -> t("à l'instant")
        diff in 60..3599 -> "${diff / 60} min"
        diff in 3600..86399 -> "${diff / 3600} h"
        else -> SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date(epochSec * 1000))
    }
}
