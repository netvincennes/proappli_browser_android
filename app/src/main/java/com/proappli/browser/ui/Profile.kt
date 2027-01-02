package com.proappli.browser.ui

import com.proappli.browser.data.Avatars
import com.proappli.browser.data.t
import com.proappli.browser.nostr.Bech32
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.proappli.browser.browser.BrowserController
import com.proappli.browser.nostr.NostrIdentity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.absoluteValue

private val AVATAR_COLORS = listOf(
    Color(0xFF1D4ED8),
    Color(0xFF0F766E),
    Color(0xFFB45309),
    Color(0xFFBE185D),
    Color(0xFF6D28D9),
    Color(0xFF15803D),
    Color(0xFF4338CA),
    Color(0xFF9A3412),
)

/** Visage calculé depuis le npub, le même que sur ordinateur ; initiale colorée le temps du calcul. */
@Composable
fun NpubAvatar(pubkey: String, label: String, size: Dp, modifier: Modifier = Modifier) {
    val context = LocalContext.current.applicationContext
    val seed = remember(pubkey) {
        if (pubkey.length == 64) runCatching { Bech32.npubFromHex(pubkey) }.getOrDefault(pubkey) else pubkey
    }
    val face by produceState(Avatars.cached(seed), seed) {
        value = Avatars.cached(seed)
            ?: withContext(Dispatchers.Default) { runCatching { Avatars.bitmap(context, seed) }.getOrNull() }
    }
    val bg = AVATAR_COLORS[(seed.hashCode().absoluteValue) % AVATAR_COLORS.size]
    Box(modifier.size(size).clip(CircleShape).background(bg), contentAlignment = Alignment.Center) {
        val drawn = face
        if (drawn != null) {
            Image(drawn.asImageBitmap(), contentDescription = null, modifier = Modifier.size(size))
        } else {
            val initial = label.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
            Text(initial, color = Color.White, fontWeight = FontWeight.Bold, fontSize = (size.value * 0.46f).sp)
        }
    }
}

/** Avatar du profil : visage calculé depuis le npub, ou 🕶 en mode anonyme. */
@Composable
fun ProfileAvatar(
    identity: NostrIdentity?,
    size: Dp = 32.dp,
    modifier: Modifier = Modifier,
) {
    val desc = if (identity == null) t("Anonyme (aucune clé)") else t("Profil {0}", identity.label)
    if (identity == null) {
        Box(
            modifier = modifier
                .size(size)
                .clip(CircleShape)
                .background(Color(0xFF475569))
                .semantics { contentDescription = desc },
            contentAlignment = Alignment.Center,
        ) {
            Text("🕶", fontSize = (size.value * 0.46f).sp)
        }
    } else {
        NpubAvatar(
            identity.npub.ifEmpty { identity.pubkeyHex.ifEmpty { identity.id } },
            identity.label,
            size,
            modifier.semantics { contentDescription = desc },
        )
    }
}

/** Bouton de profil de la barre d'onglets : ouvre la feuille de choix du profil Nostr. */
@Composable
fun ProfileButton(controller: BrowserController, onClick: () -> Unit) {
    val active = controller.activeIdentityOrNull()
    IconButton(onClick = onClick, modifier = Modifier.size(38.dp)) {
        ProfileAvatar(active, size = 28.dp)
    }
}

/** Feuille du bas : profils Nostr, mode anonyme, accès à la gestion des identités. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileSheet(
    controller: BrowserController,
    onDismiss: () -> Unit,
    onOpenNostr: () -> Unit,
) {
    val active = controller.activeIdentityOrNull()
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp)
        ) {
            Text(t("Profil Nostr"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(
                t("Utilisé par les sites compatibles NIP-07 (window.nostr) et les jeux ProAppli."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))

            controller.identities.forEach { ident ->
                val selected = active?.id == ident.id
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable {
                            controller.setActiveIdentity(ident.id)
                            onDismiss()
                        }
                        .padding(vertical = 8.dp, horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ProfileAvatar(ident, size = 34.dp)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            ident.label,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        )
                        Text(
                            shortNpub(ident.npub),
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (selected) {
                        Icon(
                            Icons.Default.Check,
                            contentDescription = t("Profil actif"),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }

            val anonymous = active == null
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable {
                        controller.setAnonymousProfile()
                        onDismiss()
                    }
                    .padding(vertical = 8.dp, horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ProfileAvatar(null, size = 34.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        t("Anonyme"),
                        fontWeight = if (anonymous) FontWeight.SemiBold else FontWeight.Normal,
                    )
                    Text(
                        t("Aucun profil, aucune clé exposée : les sites reçoivent un refus, les jeux sans clé."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (anonymous) {
                    Icon(
                        Icons.Default.Check,
                        contentDescription = t("Mode anonyme actif"),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            if (controller.identities.isEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    t("Aucun compte pour l'instant. Créez-en un ou importez une clé (saisie ou QR code)."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            OutlinedButton(
                onClick = {
                    onDismiss()
                    onOpenNostr()
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    if (controller.identities.isEmpty()) t("Créer ou importer un compte (clé ou QR)")
                    else t("Gérer les identités / en créer une")
                )
            }
        }
    }
}

fun shortNpub(npub: String): String =
    if (npub.length > 20) npub.take(12) + "…" + npub.takeLast(4) else npub
