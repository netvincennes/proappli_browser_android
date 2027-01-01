package com.proappli.browser.ui

import com.proappli.browser.data.t
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.proappli.browser.browser.BrowserController
import com.proappli.browser.data.Support

/** Demande discrète sur l'accueil : jamais les 3 premiers jours, ni en navigation privée. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SupportCard(controller: BrowserController) {
    val isPrivate = controller.settings.private_mode || controller.activeTab()?.isPrivate == true
    val next = controller.settings.support_next
    LaunchedEffect(next, isPrivate) { if (next == 0L && !isPrivate) controller.postponeSupport(Support.FIRST) }
    if (!Support.isDue(next, System.currentTimeMillis() / 1000, isPrivate)) return
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(t("Private Browser est gratuit et sans publicité."), fontWeight = FontWeight.Bold)
            Text(t("S’il vous est utile, un petit don nous aide à continuer."), style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = { controller.openInternal(controller.activeTabId, "pb://donate") },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(t("Soutenir le projet")) }
            FlowRow {
                TextButton(onClick = { controller.postponeSupport(Support.LATER) }) { Text(t("Plus tard")) }
                TextButton(onClick = { controller.postponeSupport(Support.DONE) }) { Text(t("J’ai déjà donné")) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DonateScreen(controller: BrowserController) {
    val open: (String) -> Unit = { controller.loadUrl(controller.activeTabId, it) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text(t("Soutenir le projet"), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(
            t("Private Browser est gratuit et sans publicité. Votre soutien paie l’hébergement et le développement."),
            style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(Modifier.height(16.dp))
        Text(t("Par carte, une fois"), style = MaterialTheme.typography.titleMedium)
        Button(onClick = { open(Support.CARD_URL) }, modifier = Modifier.fillMaxWidth()) { Text(t("Faire un don (montant libre)")) }
        Spacer(Modifier.height(16.dp))
        Text(t("Par carte, chaque mois"), style = MaterialTheme.typography.titleMedium)
        FlowRow {
            Support.MONTHLY.forEach { (euros, url) ->
                OutlinedButton(onClick = { open(url) }, modifier = Modifier.padding(end = 8.dp)) { Text(t("{0} € par mois", euros)) }
            }
        }
        TextButton(onClick = { open(Support.PORTAL_URL) }) { Text(t("Gérer ou arrêter mon soutien")) }
        Text(
            t("Le paiement se fait sur la page sécurisée de Stripe : Private Browser n’enregistre pas votre carte."),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(16.dp))
        Text(t("En bitcoin (Lightning)"), style = MaterialTheme.typography.titleMedium)
        Text(controller.settings.donation_lud16)
        FlowRow {
            OutlinedButton(
                onClick = { controller.copyToClipboard(t("adresse Lightning"), controller.settings.donation_lud16) },
                modifier = Modifier.padding(end = 8.dp),
            ) { Text(t("Copier l’adresse")) }
            OutlinedButton(onClick = { controller.openInternal(controller.activeTabId, "pb://zaps") }) { Text(t("Envoyer un zap")) }
        }
        Spacer(Modifier.height(16.dp))
        CompanyBox(controller)
        Spacer(Modifier.height(24.dp))
    }
}
