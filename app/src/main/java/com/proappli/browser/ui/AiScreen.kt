package com.proappli.browser.ui

import com.proappli.browser.data.I18n
import com.proappli.browser.data.t
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.proappli.browser.browser.AiController
import com.proappli.browser.browser.BrowserController
import com.proappli.browser.data.AiModel
import com.proappli.browser.data.AiClient
import com.proappli.browser.data.AiTurn
import com.proappli.browser.data.isCloud
import java.util.Locale

private val GAP = Arrangement.spacedBy(8.dp)

@Composable
private fun Title(text: String, large: Boolean = false) = Text(
    text, style = if (large) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleLarge,
    fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = if (large) 0.dp else 14.dp).semantics { heading() },
)

@Composable
private fun Small(text: String) = Text(text, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 4.dp))

/** Message lu tout de suite par TalkBack. */
@Composable
private fun Live(text: String) = Text(text, fontWeight = FontWeight.Medium, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })

/** Choix de l'IA (pb://ai). */
@Composable
fun AiScreen(controller: BrowserController) {
    val ai = controller.ai
    LaunchedEffect(Unit) { ai.load() }
    Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp)) {
        AiSetup(controller, ai)
        Spacer(Modifier.height(16.dp))
        OutlinedButton(onClick = { controller.openInternal(controller.activeTabId, "pb://books") }, modifier = Modifier.fillMaxWidth()) { Text(t("Aller à mes livres")) }
    }
}

private fun money(v: Double) = String.format(I18n.locale, if (v < 0.1) "%.3f" else "%.2f", v)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColumnScope.AiSetup(controller: BrowserController, ai: AiController) {
    var key by remember { mutableStateOf("") }       // jamais dans l'état gardé par Android
    var address by remember { mutableStateOf("") }
    var serverKey by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("") }
    var warn by remember { mutableStateOf<AiModel?>(null) }
    val pending = ai.pending

    Title(t("Choisir l’IA"), large = true)
    Live(ai.status)
    if (pending != null) {
        @Composable
        fun row(m: AiModel, best: Boolean = false) {
            Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                Text((if (best) "★ " else "") + m.name, fontWeight = FontWeight.Medium)
                if (!pending.remote && m.cloud) Small(t("🌐 Tourne chez Ollama, par Internet : pas sur votre serveur."))
                if (pending.remote) Small(if (m.free) "Gratuit" else t("Lu : {0} dollar(s), écrit : {1} dollar(s), par million de mots-morceaux", money(m.priceIn), money(m.priceOut)))
                OutlinedButton(
                    onClick = { if ((pending.remote && m.free) || (!pending.remote && m.cloud)) warn = m else ai.choose(m) }, enabled = !ai.checking,
                    modifier = Modifier.semantics { contentDescription = t("Utiliser {0}", m.name) },
                ) { Text(t("Utiliser")) }
            }
            HorizontalDivider()
        }
        if (pending.remote) {
            val best = remember(ai.models.size) { AiClient.advised(ai.models) }
            if (best.isNotEmpty()) {
                Title(t("Conseillés : récents et peu chers"))
                best.forEach { row(it, true) }
            }
            Title(t("Tous les modèles"))
            OutlinedTextField(filter, { filter = it }, label = { Text(t("Chercher un modèle")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        }
        val shown = ai.models.filter { filter.isBlank() || it.name.contains(filter.trim(), true) || it.id.contains(filter.trim(), true) }
        shown.take(25).forEach { row(it) }
        if (shown.size > 25) Small(t("{0} autres modèles : écrivez un nom pour les trouver.", shown.size - 25))
        TextButton(onClick = { ai.showSetup(ai.setup) }) { Text(t("Annuler")) }
    } else {
        ai.account?.let { a ->
            Text(t("IA choisie : {0}", a.label), fontWeight = FontWeight.Medium)
            Small(if (a.remote) t("Par Internet, avec votre compte OpenRouter.") else if (isCloud(a.model)) t("Chez Ollama, par Internet, en passant par {0}", a.server) else t("Sur votre serveur : {0}", a.server))
            FlowRow(horizontalArrangement = GAP) {
                OutlinedButton(onClick = { ai.otherModel() }, enabled = !ai.checking) { Text(t("Changer de modèle")) }
                TextButton(onClick = { ai.forget() }, enabled = !ai.checking) { Text(t("Retirer")) }
            }
        }
        Title("Compte OpenRouter")
        Small(t("Des IA fortes par Internet, payées à l’usage sur votre compte. Les passages utiles de vos livres leur sont envoyés."))
        OutlinedTextField(
            key, { key = it }, label = { Text(t("Votre clé (sk-or-…)")) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        )
        FlowRow(horizontalArrangement = GAP) {
            Button(onClick = { ai.openRouter(key) }, enabled = key.isNotBlank() && !ai.checking) { Text(t("Continuer")) }
            TextButton(onClick = { controller.newTab(url = "https://openrouter.ai/settings/keys") }) { Text(t("Créer une clé")) }
        }
        Title("Mon serveur")
        Small(t("Ollama ou un serveur compatible, chez vous. Vos livres ne vont que sur ce serveur, sauf avec un modèle « cloud »."))
        OutlinedTextField(
            address, { address = it }, label = { Text(t("Adresse, par exemple 192.168.1.20")) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
        )
        OutlinedTextField(
            serverKey, { serverKey = it }, label = { Text(t("Clé d’accès (facultative)")) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        )
        Button(onClick = { ai.server(address, serverKey) }, enabled = address.isNotBlank() && !ai.checking) { Text(t("Chercher ce serveur")) }
        Small(t("Les clés sont chiffrées sur cet appareil."))
        if (ai.setup) TextButton(onClick = { ai.showSetup(false) }) { Text(t("Retour au livre")) }
    }
    warn?.let { m ->
        AlertDialog(
            onDismissRequest = { warn = null },
            title = { Text(if (m.cloud) t("Utiliser un modèle par Internet ?") else t("Utiliser un modèle gratuit ?")) },
            text = { Text(if (m.cloud) t("Ce modèle « cloud » ne tourne pas sur votre serveur : vos questions et les passages de vos livres seront envoyés à Ollama, par Internet.") else t("Les services gratuits peuvent garder vos questions et vos textes, et s’en servir pour entraîner leurs IA. Évitez-les pour des documents privés.")) },
            confirmButton = { TextButton(onClick = { warn = null; ai.choose(m) }) { Text(t("Utiliser")) } },
            dismissButton = { TextButton(onClick = { warn = null }) { Text(t("Annuler")) } },
        )
    }
}

/** Gras et puces du Markdown ; le reste est montré tel quel. */
private fun pretty(text: String): AnnotatedString = buildAnnotatedString {
    text.lines().forEachIndexed { n, raw ->
        if (n > 0) append('\n')
        val head = Regex("^#{1,6}\\s+(.*)").find(raw)
        val line = head?.groupValues?.get(1) ?: raw.replace(Regex("^(\\s*)[-*]\\s+"), "$1• ")
        line.split("**").forEachIndexed { i, s -> if (i % 2 == 1 || head != null) withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(s) } else append(s) }
    }
}

/** Questions et résumé sur un livre entier. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BookAiScreen(controller: BrowserController) {
    val ai = controller.ai
    val book = ai.book ?: return
    val context = LocalContext.current
    val scroll = rememberScrollState()
    var q by remember(book.id) { mutableStateOf("") }
    var plan by remember { mutableStateOf<Pair<Int, Double>?>(null) }
    val account = ai.account

    LaunchedEffect(ai.talk.size) { if (ai.talk.isNotEmpty()) scroll.animateScrollTo(0) }
    Column(Modifier.fillMaxSize().imePadding().verticalScroll(scroll).padding(16.dp)) {
        if (account == null) {
            AiSetup(controller, ai)
            TextButton(onClick = { ai.back() }) { Text(t("Mes livres")) }
            return@Column
        }
        if (ai.setup) {
            AiSetup(controller, ai)
            return@Column
        }
        Title(book.title, large = true)
        FlowRow(horizontalArrangement = GAP) {
            OutlinedButton(onClick = { ai.showSetup(true) }, enabled = ai.busy.isEmpty(), modifier = Modifier.semantics { contentDescription = t("IA : {0}. Changer", account.label) }) { Text("IA : ${account.label}") }
            TextButton(onClick = { ai.back() }) { Text(t("Mes livres")) }
        }
        Live(ai.busy.ifEmpty { ai.note })
        if (ai.busy.isNotEmpty()) {
            Title(ai.asked)
            if (ai.partial.isNotEmpty()) Text(pretty(ai.partial))
            Button(onClick = { ai.halt() }) { Text(t("Arrêter")) }
        } else if (ai.index != null) {
            OutlinedTextField(q, { q = it.take(1000) }, label = { Text(t("Votre question sur tout le livre")) }, modifier = Modifier.fillMaxWidth(), minLines = 2)
            FlowRow(horizontalArrangement = GAP) {
                Button(onClick = { ai.ask(q); q = "" }, enabled = q.isNotBlank()) { Text(t("Demander")) }
                OutlinedButton(onClick = { plan = ai.cost() }) { Text(t("Résumer le livre")) }
                if (ai.talk.isNotEmpty()) TextButton(onClick = { ai.clear() }) { Text(t("Effacer la discussion")) }
            }
            if (ai.asked.isNotEmpty()) TextButton(onClick = { q = ai.asked }) { Text(t("Reprendre ma question")) }
        }
        ai.talk.asReversed().forEach { t ->
            Turn(t, onOpen = { controller.books.openAt(book, it.chapter, it.para) }) {
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, book.title).putExtra(Intent.EXTRA_TEXT, "${book.title}\n${t.question}\n\n${t.answer}")
                runCatching { context.startActivity(Intent.createChooser(send, t("Partager la réponse"))) }
            }
        }
        Spacer(Modifier.height(12.dp))
        Small(
            (if (account.remote) t("Votre question et les passages utiles du livre sont envoyés à OpenRouter. ") else if (isCloud(account.model)) t("Ce modèle « cloud » envoie votre question et les passages utiles à Ollama, par Internet. ") else t("Votre question et les passages utiles ne vont que sur votre serveur. ")) +
                t("L’IA peut se tromper : ouvrez les passages pour vérifier."),
        )
    }
    plan?.let { (steps, price) ->
        AlertDialog(
            onDismissRequest = { plan = null },
            title = { Text(t("Résumer tout le livre ?")) },
            text = {
                Text(
                    (if (steps > 1) t("L’IA va lire le livre en {0} étapes. Cela peut prendre plusieurs minutes : gardez l’application ouverte.", steps) else t("L’IA va lire tout le livre.")) +
                        if (account?.remote == true && price > 0) "\n\n" + (if (price < 0.01) t("Prix : moins de 0,01 dollar sur votre compte OpenRouter.") else t("Prix approximatif : {0} dollar(s) sur votre compte OpenRouter.", String.format(I18n.locale, "%.2f", price))) else "",
                )
            },
            confirmButton = { TextButton(onClick = { plan = null; ai.summarise() }) { Text(t("Résumer")) } },
            dismissButton = { TextButton(onClick = { plan = null }) { Text(t("Annuler")) } },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Turn(t: AiTurn, onOpen: (com.proappli.browser.data.BookPassage) -> Unit, onShare: () -> Unit) {
    Title(t.question)
    SelectionContainer { Text(pretty(t.answer), Modifier.padding(vertical = 6.dp)) }
    if (t.sources.isEmpty() && t.question != "Résumé du livre" && t.question != I18n.text(t("Résumé du livre"))) Small(t("⚠ L’IA n’a cité aucun passage : vérifiez sa réponse."))
    t.sources.forEachIndexed { i, p ->
        var open by remember(t, i) { mutableStateOf(false) }
        TextButton(onClick = { open = !open }, modifier = Modifier.semantics { contentDescription = t("Passage {0}, {1}.", i + 1, p.title) + " " + (if (open) t("Refermer") else t("Montrer")) }) {
            Text("[${i + 1}] ${p.title}", maxLines = 1)
        }
        if (open) {
            Text(p.text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 12.dp))
            TextButton(onClick = { onOpen(p) }) { Text(t("Lire dans le livre")) }
        }
    }
    TextButton(onClick = onShare) { Text(t("Partager")) }
    HorizontalDivider()
}
