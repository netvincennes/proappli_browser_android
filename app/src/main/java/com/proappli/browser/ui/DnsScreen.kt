package com.proappli.browser.ui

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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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

private data class DnsEntry(val name: String, val host: String, val note: String)

private val DNS_LIST = listOf(
    DnsEntry("AdGuard DNS", "dns.adguard-dns.com", "Bloque publicités et traqueurs (recommandé)"),
    DnsEntry("AdGuard Family", "family.adguard-dns.com", "Bloque publicités, traqueurs et contenus pour adultes"),
    DnsEntry("AdGuard Unfiltered", "unfiltered.adguard-dns.com", "DNS chiffré sans filtrage"),
    DnsEntry("Cloudflare", "one.one.one.one", "Rapide, sans filtrage"),
    DnsEntry("Quad9", "dns.quad9.net", "Bloque les domaines malveillants"),
    DnsEntry("Mullvad DNS", "dns.mullvad.net", "Bloque publicités et traqueurs (Mullvad)"),
    DnsEntry("UncensoredDNS", "anycast.uncensoreddns.org", "Sans filtrage"),
)

/**
 * DNS sécurisé : WebView utilise le résolveur du système. Cette page explique comment activer
 * le DNS privé Android 9+ (chiffré, éventuellement filtrant) et propose une liste de serveurs
 * à copier, avec détection du DNS privé actif.
 */
@Composable
fun DnsScreen(controller: BrowserController) {
    var refresh by remember { mutableStateOf(0) }
    val state = remember(refresh) { controller.privateDnsState() }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        Text("DNS sécurisé", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        Text(
            "Les pages sont chargées par Android System WebView, qui utilise le DNS du système : " +
                "Private Browser ne peut pas imposer son propre DNS site par site. Pour chiffrer et " +
                "filtrer vos requêtes DNS, activez le DNS privé d'Android 9 ou plus.",
            style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(Modifier.height(12.dp))

        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(12.dp)) {
                Text("État actuel", style = MaterialTheme.typography.titleMedium)
                when {
                    !state.supported -> Text(
                        "DNS privé indisponible : Android 9 (API 28) ou plus est requis ; le DNS du réseau est utilisé.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    state.active -> {
                        val name = state.serverName
                        Text(
                            "DNS privé actif : ${name ?: "fournisseur automatique"}",
                            color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        val known = name != null && DNS_LIST.any { it.host.equals(name, true) }
                        Text(
                            if (known) "Ce serveur figure dans la liste ci-dessous."
                            else if (name == null) "Mode automatique : Android choisit un résolveur du réseau."
                            else "Vérifiez qu'il s'agit bien d'un DNS de confiance.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    else -> Text(
                        "DNS privé non détecté : les requêtes utilisent le DNS de votre opérateur ou de votre Wi-Fi (souvent en clair).",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { refresh++ }, modifier = Modifier.weight(1f)) { Text("Actualiser") }
                    Button(onClick = { controller.openNetworkSettings() }, modifier = Modifier.weight(1f)) {
                        Text("Réglages réseau")
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        Text("Comment activer", style = MaterialTheme.typography.titleMedium)
        Text(
            "1. Ouvrez Paramètres Android › Réseau et Internet › DNS privé " +
                "(certains fabricants : Connexion et partage, ou Plus).\n" +
                "2. Choisissez « Nom d'hôte du fournisseur DNS ».\n" +
                "3. Copiez-collez un nom d'hôte de la liste ci-dessous, puis enregistrez.\n" +
                "4. Revenez ici et touchez Actualiser : le DNS actif doit s'afficher.",
            style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(Modifier.height(12.dp))
        Text("DNS possibles", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        DNS_LIST.forEach { entry ->
            Surface(
                onClick = { controller.copyToClipboard(entry.name, entry.host) },
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 3.dp),
            ) {
                Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(entry.name, fontWeight = FontWeight.Medium)
                        Text(entry.host, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                        Text(
                            entry.note,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.padding(horizontal = 4.dp))
                    Text("Copier", color = MaterialTheme.colorScheme.primary, fontSize = 12.sp)
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "Touchez une entrée pour copier le nom d'hôte. AdGuard, Cloudflare et Quad9 chiffrent le DNS " +
                "(DoT/DoH) ; le filtrage dépend du serveur choisi.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(16.dp))
        OutlinedButton(onClick = { controller.goHome() }, modifier = Modifier.fillMaxWidth()) {
            Text("Retour à l'accueil")
        }
    }
}
