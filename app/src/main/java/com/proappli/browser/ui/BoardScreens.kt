package com.proappli.browser.ui

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.proappli.browser.browser.BoardController
import com.proappli.browser.browser.BrowserController
import com.proappli.browser.data.Forum
import com.proappli.browser.data.GeoPlace
import com.proappli.browser.data.Listing
import com.proappli.browser.data.Listings
import com.proappli.browser.data.t
import org.json.JSONObject

private fun Modifier.named(label: String) = semantics { contentDescription = label }
private val LINK = Regex("https?://[^\\s<>\"']+")
private val IMAGE = Regex("https://\\S+\\.(jpe?g|png|webp|gif)(\\?\\S*)?", RegexOption.IGNORE_CASE)

@Composable
private fun Title(text: String) = Text(text, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp).semantics { heading() })

@Composable
private fun Remote(controller: BrowserController, url: String, px: Int, modifier: Modifier, crop: Boolean) {
    val b by produceState<Bitmap?>(null, url) { value = controller.images.remote(url, px) }
    b?.let { Image(it.asImageBitmap(), null, modifier, contentScale = if (crop) ContentScale.Crop else ContentScale.Fit) } ?: if (crop) Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant)) else Unit
}

/** Adresses contenues dans un texte, à toucher. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Links(controller: BrowserController, text: String) {
    val l = remember(text) { LINK.findAll(text).map { it.value.trimEnd('.', ',', ')', ']', '!', '?', ';', ':') }.filter { !IMAGE.matches(it) }.distinct().take(5).toList() }
    val private = controller.tabs.firstOrNull { it.id == controller.activeTabId }?.isPrivate == true
    if (l.isNotEmpty()) FlowRow { l.forEach { u -> TextButton(onClick = { controller.newTab(isPrivate = private, url = u) }, modifier = Modifier.named(t("Ouvrir {0}", u))) { Text("🔗 " + u.substringAfter("://").take(40), maxLines = 1, overflow = TextOverflow.Ellipsis) } } }
}

/** Qui publie ; faux s'il faut d'abord choisir un profil. */
@Composable
private fun Signer(controller: BrowserController): Boolean {
    val me = controller.activeIdentityOrNull()
    val ok = me != null && controller.identityCanSign(me)
    if (ok) Text(t("Publié en tant que {0}. Tout le monde pourra le lire.", me!!.label), style = MaterialTheme.typography.bodySmall)
    else {
        Text(t("Pour publier, choisissez d’abord un profil Nostr."))
        OutlinedButton(onClick = { controller.openInternal(controller.activeTabId, "pb://nostr") }) { Text(t("Identité Nostr")) }
    }
    return ok
}

@Composable
private fun PickImage(board: BoardController, done: (String) -> Unit) {
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { if (it != null) board.sendImage(it, done) }
    OutlinedButton(onClick = { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, enabled = !board.sending) { Text(if (board.sending) t("Envoi…") else t("Ajouter une image")) }
}

// ---- petites annonces ----

private fun sortLabel(s: String) = when (s) {
    "price" -> t("Prix croissant"); "price-desc" -> t("Prix décroissant"); "title" -> t("Titre"); "distance" -> t("Distance"); else -> t("Plus récentes")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdsScreen(controller: BrowserController) {
    val b = controller.board
    LaunchedEffect(Unit) { b.openAds() }
    val me = controller.activeIdentityOrNull()?.pubkeyHex ?: ""
    var editing by remember { mutableStateOf<Pair<Listing?, Boolean>?>(null) }
    var ask by remember { mutableStateOf("") }
    editing?.let { (old, _) -> AdForm(controller, b, old) { editing = null }; return }
    b.ads.firstOrNull { it.address == b.opened }?.let { l -> AdView(controller, b, l, l.pubkey == me) { editing = l to true }; return }
    val q = b.query(me)
    val list = remember(b.ads, b.words, b.category, b.sort, b.mine, b.place, b.radius, me) { Listings.select(b.ads, q) }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        item {
            Column {
                Title(t("Petites annonces"))
                OutlinedTextField(b.words, { b.words = it }, label = { Text(t("Chercher dans les annonces")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { editing = null to true }) { Text(t("＋ Publier une annonce")) }
                    OutlinedButton(onClick = { ask = "place" }) { Text(b.place?.let { "📍 ${it.name} · ${b.radius} km" } ?: t("📍 Près de chez moi")) }
                    OutlinedButton(onClick = { ask = "sort" }) { Text("↕ " + sortLabel(b.sort)) }
                    OutlinedButton(onClick = { ask = "category" }) { Text(if (b.category.isEmpty()) t("Catégories") else "#${b.category}") }
                    if (me.isNotEmpty()) FilterChip(b.mine, { b.mine = !b.mine }, { Text(t("Mes annonces")) })
                    OutlinedButton(onClick = { b.sync() }, enabled = !b.adsBusy) { Text(t("Actualiser")) }
                }
                if (b.adsBusy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 6.dp))
                Text(b.adsStatus.ifEmpty { t("{0} annonce(s)", list.size) }, Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                Text(t("Annonces publiques du réseau Nostr, écrites par des inconnus. Ne payez jamais d’avance."), style = MaterialTheme.typography.bodySmall)
                if (list.isEmpty() && !b.adsBusy && b.place != null) OutlinedButton(onClick = { b.near(null) }) { Text(t("Chercher partout")) }
            }
        }
        items(list, key = { it.address }) { l ->
            Row(Modifier.fillMaxWidth().clickable { b.opened = l.address }.padding(vertical = 10.dp)) {
                if (l.images.isNotEmpty()) Remote(controller, l.images[0], 360, Modifier.size(96.dp).clip(RoundedCornerShape(8.dp)), true)
                Column(Modifier.padding(start = if (l.images.isEmpty()) 0.dp else 10.dp)) {
                    Text(l.title.ifEmpty { t("Sans titre") }, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(listOf(if (l.sold) t("Vendue") else "", Listings.price(l)).filter { it.isNotEmpty() }.joinToString(" · ").ifEmpty { t("Prix non indiqué") }, color = MaterialTheme.colorScheme.primary)
                    Text(listOf(Listings.distance(l, q)?.let { (if (l.geohash.length <= 3) "≈ " else "") + Listings.distance(it) } ?: "", l.location, formatFeedTime(l.date)).filter { it.isNotEmpty() }.joinToString(" · "), style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            HorizontalDivider()
        }
        item { OutlinedButton(onClick = { controller.goHome() }, modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp)) { Text(t("Retour à l'accueil")) } }
    }
    when (ask) {
        "sort" -> Choose(t("Trier par"), listOf("recent", "price", "price-desc", "title") + (if (b.place != null) listOf("distance") else emptyList()), ::sortLabel, { ask = "" }) { b.sort = it }
        "category" -> { val c = remember { Listings.categories(b.ads) }; Choose(t("Catégories"), listOf("") + c.map { it.first }, { x -> if (x.isEmpty()) t("Toutes") else "#$x (${c.first { it.first == x }.second})" }, { ask = "" }) { b.category = it } }
        "place" -> PlaceDialog(b) { ask = "" }
    }
}

@Composable
private fun Choose(title: String, values: List<String>, label: (String) -> String, close: () -> Unit, ok: (String) -> Unit) = AlertDialog(
    onDismissRequest = close, title = { Text(title) },
    text = { LazyColumn(Modifier.heightIn(max = 420.dp)) { items(values) { v -> TextButton(onClick = { close(); ok(v) }, modifier = Modifier.fillMaxWidth()) { Text(label(v), Modifier.fillMaxWidth()) } } } },
    confirmButton = { TextButton(onClick = close) { Text(t("Fermer")) } },
)

@Composable
private fun PlaceField(b: BoardController, choose: (GeoPlace) -> Unit) {
    var q by remember { mutableStateOf("") }
    OutlinedTextField(q, { q = it }, label = { Text(t("Ville")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
    OutlinedButton(onClick = { b.findPlace(q) }, enabled = q.isNotBlank()) { Text(t("Chercher cette ville")) }
    b.places.forEach { p -> TextButton(onClick = { b.clearPlaces(); choose(p) }) { Text(p.label) } }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlaceDialog(b: BoardController, close: () -> Unit) {
    var km by remember { mutableStateOf(b.radius) }
    AlertDialog(
        onDismissRequest = { b.clearPlaces(); close() }, title = { Text(t("Près de chez moi")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(t("La position du téléphone n’est pas utilisée : choisissez une ville. Les relais reçoivent une zone, pas une adresse."), style = MaterialTheme.typography.bodySmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { Listings.RADIUS.forEach { r -> FilterChip(km == r, { km = r }, { Text("$r km") }) } }
                PlaceField(b) { b.near(it, km); close() }
                b.place?.let { p ->
                    Button(onClick = { b.near(p, km); close() }) { Text(t("Garder {0}", p.name)) }
                    OutlinedButton(onClick = { b.near(null); close() }) { Text(t("Oublier ma ville")) }
                }
            }
        },
        confirmButton = { TextButton(onClick = { b.clearPlaces(); close() }) { Text(t("Fermer")) } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AdView(controller: BrowserController, b: BoardController, l: Listing, own: Boolean, edit: () -> Unit) {
    var sure by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
        Title(l.title.ifEmpty { t("Sans titre") })
        Text(listOf(if (l.sold) t("Vendue") else "", Listings.price(l)).filter { it.isNotEmpty() }.joinToString(" · "), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
        Row(verticalAlignment = Alignment.CenterVertically) {
            NpubAvatar(l.pubkey, controller.labelFor(l.pubkey), 28.dp, Modifier.padding(end = 8.dp))
            Text(listOf(l.location, formatFeedTime(l.date), controller.labelFor(l.pubkey)).filter { it.isNotEmpty() }.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
        }
        l.images.take(6).forEach { Remote(controller, it, 1280, Modifier.fillMaxWidth().padding(vertical = 6.dp).heightIn(max = 420.dp), false) }
        SelectionContainer { Text(l.content.ifBlank { l.summary }, Modifier.padding(vertical = 8.dp)) }
        Links(controller, l.content)
        if (l.categories.isNotEmpty()) FlowRow { l.categories.take(8).forEach { c -> TextButton(onClick = { b.opened = ""; b.category = c }) { Text("#$c") } } }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (own) {
                Button(onClick = edit) { Text(t("Modifier")) }
                OutlinedButton(onClick = { b.publishAd(Listings.draft(l, !l.sold), l) { } }, enabled = !b.sending) { Text(if (l.sold) t("Remettre en vente") else t("Marquer vendue")) }
                OutlinedButton(onClick = { sure = true }, enabled = !b.sending) { Text(t("Supprimer")) }
            } else {
                Button(onClick = { controller.openDmWith(l.pubkey) }) { Text(t("Contacter en privé")) }
                OutlinedButton(onClick = { controller.toggleFollow(l.pubkey, controller.labelFor(l.pubkey)) }) { Text(if (controller.isFollowing(l.pubkey)) t("✓ Suivi") else t("＋ Suivre")) }
                OutlinedButton(onClick = { controller.addContact(controller.labelFor(l.pubkey), l.pubkey) }) { Text(t("＋ Contact")) }
            }
            OutlinedButton(onClick = { b.opened = "" }) { Text(t("Retour aux annonces")) }
        }
    }
    if (sure) AlertDialog(
        onDismissRequest = { sure = false }, title = { Text(t("Supprimer cette annonce ?")) },
        text = { Text(t("La demande est envoyée aux relais. Certains peuvent garder une copie.")) },
        confirmButton = { TextButton(onClick = { sure = false; b.deleteAd(l) }) { Text(t("Supprimer")) } },
        dismissButton = { TextButton(onClick = { sure = false }) { Text(t("Annuler")) } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AdForm(controller: BrowserController, b: BoardController, old: Listing?, close: () -> Unit) {
    var title by rememberSaveable { mutableStateOf(old?.title ?: "") }
    var text by rememberSaveable { mutableStateOf(old?.content ?: "") }
    var price by rememberSaveable { mutableStateOf(old?.price ?: "") }
    var currency by rememberSaveable { mutableStateOf(old?.currency?.ifEmpty { null } ?: "EUR") }
    var every by rememberSaveable { mutableStateOf(old?.frequency ?: "") }
    var where by rememberSaveable { mutableStateOf(old?.location ?: "") }
    var tags by rememberSaveable { mutableStateOf(old?.categories?.joinToString(", ") ?: "") }
    var images by remember { mutableStateOf(old?.images ?: emptyList()) }
    var spot by remember { mutableStateOf<GeoPlace?>(null) }
    var ask by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
        Title(if (old == null) t("Publier une annonce") else t("Modifier l’annonce"))
        val can = Signer(controller)
        OutlinedTextField(title, { title = it.take(150) }, label = { Text(t("Titre")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(text, { text = it.take(8000) }, label = { Text(t("Description")) }, minLines = 4, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(price, { price = it.take(20) }, label = { Text(t("Prix (0 : gratuit)")) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), isError = price.isNotBlank() && Listings.number(price).isEmpty(), modifier = Modifier.fillMaxWidth())
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { ask = "currency" }) { Text(currency) }
            OutlinedButton(onClick = { ask = "every" }) { Text(if (every.isEmpty()) t("Prix unique") else t("par {0}", Listings.frequency(every))) }
        }
        OutlinedTextField(tags, { tags = it.take(200) }, label = { Text(t("Catégories, séparées par des virgules")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(where, { where = it.take(120) }, label = { Text(t("Lieu affiché (facultatif)")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Text(spot?.let { t("Zone publiée : environ 5 km autour de {0}.", it.name) } ?: t("Choisissez une ville pour être trouvé par les personnes proches. Seule une zone d’environ 5 km est publiée, jamais votre adresse."), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
        PlaceField(b) { spot = it; if (where.isBlank()) where = it.name }
        images.forEach { u -> Row(verticalAlignment = Alignment.CenterVertically) { Remote(controller, u, 360, Modifier.size(72.dp), true); TextButton(onClick = { images = images - u }) { Text(t("Retirer cette image")) } } }
        if (can && images.size < 6) PickImage(b) { images = images + it }
        Row(Modifier.padding(vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { b.publishAd(Listings.Draft(title, old?.summary ?: "", text, price, currency, every, where, tags, images, spot?.latitude, spot?.longitude, 5, old?.sold == true, if (spot == null) old?.geohash ?: "" else "", old?.date ?: 0), old) { close() } },
                enabled = can && title.isNotBlank() && !b.sending && (price.isBlank() || Listings.number(price).isNotEmpty()),
            ) { Text(if (b.sending) t("Envoi…") else t("Publier")) }
            OutlinedButton(onClick = close) { Text(t("Annuler")) }
        }
    }
    when (ask) {
        "currency" -> Choose(t("Monnaie"), Listings.CURRENCIES, { it }, { ask = "" }) { currency = it }
        "every" -> Choose(t("Prix"), Listings.FREQUENCIES, { if (it.isEmpty()) t("Prix unique") else t("par {0}", Listings.frequency(it)) }, { ask = "" }) { every = it }
    }
}

// ---- forums ----

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ForumsScreen(controller: BrowserController) {
    val b = controller.board
    LaunchedEffect(Unit) { b.openForums() }
    var draft by rememberSaveable { mutableStateOf("") }
    var writing by rememberSaveable { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    val list = b.visiblePosts()
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        item {
            Column {
                Title(if (b.thread.isEmpty()) t("Forums") else t("Discussion"))
                if (b.thread.isEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (if (b.channel in b.channels) b.channels else b.channels + b.channel).forEach { c -> FilterChip(c == b.channel, { b.showChannel(c) }, { Text("#$c") }) }
                    OutlinedButton(onClick = { adding = true }) { Text(t("＋ Forum")) }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (b.thread.isNotEmpty()) OutlinedButton(onClick = { b.forumBack() }) { Text(t("Retour au forum")) }
                    else Button(onClick = { b.replyTo = null; writing = true }) { Text(t("Écrire")) }
                    OutlinedButton(onClick = { b.refreshForum() }, enabled = !b.forumBusy) { Text(t("Actualiser")) }
                    if (b.thread.isEmpty() && b.channel in b.channels && b.channels.size > 1) TextButton(onClick = { b.removeChannel(b.channel) }) { Text(t("Retirer #{0}", b.channel)) }
                    if (b.channel !in b.channels) TextButton(onClick = { b.addChannel(b.channel) }) { Text(t("Garder #{0}", b.channel)) }
                }
                if (b.forumBusy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 6.dp))
                if (b.forumStatus.isNotEmpty()) Text(b.forumStatus, Modifier.padding(vertical = 6.dp).semantics { liveRegion = LiveRegionMode.Polite })
            }
        }
        items(list, key = { it.optString("id") }) { p -> Post(controller, b, p) { b.replyTo = p; writing = true }; HorizontalDivider() }
        item { OutlinedButton(onClick = { controller.goHome() }, modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp)) { Text(t("Retour à l'accueil")) } }
    }
    if (writing) AlertDialog(
        onDismissRequest = { writing = false },
        title = { Text(b.replyTo?.let { t("Répondre à {0}", controller.labelFor(it.optString("pubkey"))) } ?: t("Message dans #{0}", b.channel)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (Signer(controller)) {
                    OutlinedTextField(draft, { draft = it.take(5000) }, label = { Text(t("Votre message public")) }, minLines = 4, modifier = Modifier.fillMaxWidth())
                    PickImage(b) { draft = (draft.trimEnd() + "\n" + it).trim() }
                }
            }
        },
        confirmButton = { TextButton(onClick = { b.post(draft) { draft = ""; writing = false } }, enabled = draft.isNotBlank() && !b.sending) { Text(if (b.sending) t("Envoi…") else t("Publier")) } },
        dismissButton = { TextButton(onClick = { writing = false }) { Text(t("Annuler")) } },
    )
    if (adding) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { adding = false }, title = { Text(t("Ajouter un forum")) },
            text = {
                Column {
                    Text(t("Un forum Nostr rassemble les messages publics portant le même mot-clé."))
                    OutlinedTextField(name, { name = it }, label = { Text(t("Mot-clé, par exemple : jardinage")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    FlowRow { listOf("nostrfr", "france", "linux", "musique", "introductions", "asknostr").filter { it !in b.channels }.forEach { c -> TextButton(onClick = { adding = false; b.addChannel(c) }) { Text("#$c") } } }
                }
            },
            confirmButton = { TextButton(onClick = { adding = false; b.addChannel(name) }, enabled = Forum.clean(name).isNotEmpty()) { Text(t("Ajouter")) } },
            dismissButton = { TextButton(onClick = { adding = false }) { Text(t("Annuler")) } },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Post(controller: BrowserController, b: BoardController, p: JSONObject, reply: () -> Unit) {
    val id = p.optString("id")
    val pk = p.optString("pubkey")
    val text = p.optString("content")
    val image = remember(text) { IMAGE.find(text)?.value }
    val note = controller.noteOf(p)
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            NpubAvatar(pk, controller.labelFor(pk), 36.dp, Modifier.padding(end = 8.dp))
            Text(controller.labelFor(pk), Modifier.weight(1f), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            Text(formatFeedTime(p.optLong("created_at")), style = MaterialTheme.typography.bodySmall)
        }
        if (b.thread.isEmpty() && Forum.parents(p).first.isNotEmpty()) Text(t("↳ réponse"), style = MaterialTheme.typography.bodySmall)
        SelectionContainer { Text(if (image != null) text.replace(image, "").trim() else text, maxLines = if (b.thread.isEmpty()) 12 else Int.MAX_VALUE, overflow = TextOverflow.Ellipsis) }
        if (image != null) Remote(controller, image, 1024, Modifier.fillMaxWidth().padding(vertical = 6.dp).heightIn(max = 360.dp), false)
        Links(controller, text)
        FlowRow {
            TextButton(onClick = reply) { Text(t("Répondre")) }
            if (b.thread.isEmpty()) TextButton(onClick = { b.openThread(p) }) { Text(t("Discussion")) }
            if (note != null) {
                val mine = controller.reactedByMe[id] == true
                val n = maxOf(b.likes[id] ?: 0, controller.reactionCounts[id] ?: 0)
                TextButton(onClick = { controller.reactToNote(note) }, modifier = Modifier.named(t("J’aime, {0}", n))) { Text((if (mine) "❤️" else "🤍") + if (n > 0) " $n" else "") }
                TextButton(onClick = { controller.repostNote(note) }, modifier = Modifier.named(t("Republier"))) { Text("🔁") }
            }
            TextButton(onClick = { controller.toggleFollow(pk, controller.labelFor(pk)) }) { Text(if (controller.isFollowing(pk)) t("✓ Suivi") else t("＋ Suivre")) }
            TextButton(onClick = { controller.openDmWith(pk) }) { Text(t("Message privé")) }
        }
    }
}
