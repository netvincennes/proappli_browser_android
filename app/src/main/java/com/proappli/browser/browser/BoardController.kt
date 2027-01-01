package com.proappli.browser.browser

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.proappli.browser.data.Blossom
import com.proappli.browser.data.BlossomResult
import com.proappli.browser.data.Forum
import com.proappli.browser.data.GeoPlace
import com.proappli.browser.data.Listing
import com.proappli.browser.data.Listings
import com.proappli.browser.data.NostrEvents
import com.proappli.browser.data.NostrRelayClient
import com.proappli.browser.data.Weather
import com.proappli.browser.data.t
import com.proappli.browser.nostr.NostrCrypto
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Ce dont les annonces et les forums ont besoin du navigateur. */
class NostrAccess(
    val relays: () -> List<String>,
    /** (clé privée, clé publique) du profil actif ; null après avoir dit pourquoi à l'utilisateur. */
    val keys: () -> Pair<String, String>?,
    val profiles: suspend (Collection<String>) -> Unit,
    val image: suspend (Uri) -> ByteArray?,
    val server: () -> String,
    val isPrivate: () -> Boolean,
)

/** Petites annonces (pb://ads) et forums (pb://forums) Nostr. Rien ne part sans un appui sur « Publier ». Appelé sur le fil principal. */
class BoardController(private val scope: CoroutineScope, profile: File, private val relay: NostrRelayClient, private val access: NostrAccess, private val toast: (String) -> Unit) {
    private val adsFile = File(profile, "ads.json")
    private val adsCache = File(profile, "ads_cache.json")
    private val forumsFile = File(profile, "forum_prefs.json")

    private fun json(f: File): JSONObject = try { JSONObject(f.readText()) } catch (_: Exception) { JSONObject() }

    private fun save(f: File, d: JSONObject) {
        if (access.isPrivate()) return
        val tmp = File(f.path + ".tmp")
        try { tmp.writeText(d.toString(1)); tmp.renameTo(f) } catch (_: Exception) { }
    }

    /** Signe et envoie ; null : pas de profil, ou refusé partout. */
    private suspend fun publish(kind: Int, content: String, tags: List<List<String>>, keys: Pair<String, String>, after: Long = 0): JSONObject? {
        val ev = LinkedHashMap<String, Any?>()
        ev["content"] = content
        ev["tags"] = tags
        ev["kind"] = kind
        ev["created_at"] = maxOf(System.currentTimeMillis() / 1000, after + 1)
        val signed = withContext(Dispatchers.Default) { NostrEvents.toJson(NostrCrypto.signEvent(ev, keys.first, keys.second)) }
        val r = relay.publish(access.relays(), signed, 9000)
        val ok = r.count { it.ok }
        sent = if (ok > 0) t("Publié sur {0} relais sur {1}.", ok, r.size) else t("Refusé par les relais, ou pas d’Internet.") + (r.firstOrNull { it.reason.isNotEmpty() }?.let { " (" + it.reason.take(120) + ")" } ?: "")
        return if (ok > 0) signed else null
    }

    private var sent = ""
    var sending by mutableStateOf(false)
        private set

    /** Envoie une image choisie sur le serveur Blossom de l'utilisateur ; elle devient publique. */
    fun sendImage(uri: Uri, done: (String) -> Unit) {
        val keys = access.keys() ?: return
        sending = true
        scope.launch {
            val r = withContext(Dispatchers.IO) {
                val b = access.image(uri) ?: return@withContext BlossomResult(false, message = t("Image illisible."))
                Blossom.upload(access.server(), b, "image.png", "image/png", keys.first, keys.second)
            }
            sending = false
            if (r.ok) done(r.url) else toast(t("Envoi de l’image impossible : ") + r.message.take(160))
        }
    }

    // ---- petites annonces ----

    private var events: List<JSONObject> = emptyList()
    var ads by mutableStateOf<List<Listing>>(emptyList())
        private set
    var adsBusy by mutableStateOf(false)
        private set
    var adsStatus by mutableStateOf("")
        private set
    var words by mutableStateOf("")
    var category by mutableStateOf("")
    var sort by mutableStateOf("recent")
    var mine by mutableStateOf(false)
    var place by mutableStateOf<GeoPlace?>(null)
        private set
    var radius by mutableStateOf(25)
        private set
    var places by mutableStateOf<List<GeoPlace>>(emptyList())
        private set
    /** Annonce affichée en entier. */
    var opened by mutableStateOf("")
    private var loaded = false

    fun openAds() {
        if (loaded) return
        loaded = true
        val p = json(adsFile)
        if (p.has("my_lat") && p.has("my_lon")) place = GeoPlace(p.optString("my_place"), latitude = p.optDouble("my_lat"), longitude = p.optDouble("my_lon"))
        radius = p.optInt("radius_km", 25).takeIf { it in Listings.RADIUS } ?: 25
        scope.launch {
            val old = withContext(Dispatchers.IO) { runCatching { JSONArray(adsCache.readText()).let { a -> (0 until a.length()).map { a.getJSONObject(it) } } }.getOrDefault(emptyList()) }
            show(events + old)
            sync()
        }
    }

    private fun show(l: List<JSONObject>, deletions: List<JSONObject> = emptyList()) {
        events = Listings.latest(l, deletions).sortedByDescending { it.optLong("created_at") }.take(1500)
        ads = events.mapNotNull { Listings.parse(it) }.filter { it.title.isNotBlank() || it.content.isNotBlank() }
    }

    fun query(me: String) = Listings.Query(words, category, if (mine) me else "", sort, place?.latitude, place?.longitude, if (place != null) radius else 0)

    fun sync() {
        if (adsBusy) return
        adsBusy = true
        adsStatus = t("Lecture des relais…")
        val p = place
        scope.launch {
            val got = relay.query(access.relays(), Listings.filters(p?.latitude, p?.longitude, radius), 10_000)
            val del = if (got.isEmpty()) emptyList() else relay.query(access.relays(), listOf(JSONObject().put("kinds", JSONArray().put(5)).put("authors", JSONArray(got.map { it.optString("pubkey") }.distinct().take(200))).put("#k", JSONArray().put("${Listings.KIND}")).put("limit", 500)), 6000)
            show(events + got, del)
            adsStatus = if (got.isEmpty()) t("Aucune annonce reçue des relais. Réessayez plus tard.") else ""
            adsBusy = false
            keep()
            access.profiles(ads.take(60).map { it.pubkey }.distinct())
        }
    }

    private fun keep() {
        if (access.isPrivate()) return
        val l = events.take(500)
        scope.launch(Dispatchers.IO) { runCatching { val t = File(adsCache.path + ".tmp"); t.writeText(JSONArray(l).toString()); t.renameTo(adsCache) } }
    }

    fun findPlace(q: String) {
        scope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { Weather.geocode(q) } }
            places = r.getOrDefault(emptyList())
            if (places.isEmpty()) toast(if (r.isFailure) t("Recherche impossible. Vérifiez Internet.") else t("Ville introuvable."))
        }
    }

    fun clearPlaces() { places = emptyList() }

    fun near(p: GeoPlace?, km: Int = radius) {
        place = p
        radius = km
        places = emptyList()
        if (p == null && sort == "distance") sort = "recent"
        val d = json(adsFile).put("radius_km", km)
        if (p == null) listOf("my_lat", "my_lon", "my_place").forEach { d.remove(it) } else d.put("my_lat", p.latitude).put("my_lon", p.longitude).put("my_place", p.label).put("my_mode", "city")
        save(adsFile, d)
        sync()
    }

    /** d : identifiant d'une annonce déjà publiée, à remplacer. */
    fun publishAd(x: Listings.Draft, old: Listing? = null, done: () -> Unit) {
        val keys = access.keys() ?: return
        if (sending) return
        sending = true
        scope.launch {
            val now = System.currentTimeMillis() / 1000
            val d = old?.d ?: "$now-${java.util.UUID.randomUUID().toString().take(8)}"
            val ev = publish(Listings.KIND, x.content.trim(), Listings.tags(x, d, now), keys, old?.createdAt ?: 0)
            sending = false
            toast(sent)
            if (ev != null) { show(events + ev); keep(); done() }
        }
    }

    fun deleteAd(l: Listing) {
        val keys = access.keys() ?: return
        sending = true
        scope.launch {
            val ev = publish(5, "", Listings.deletion(l), keys, l.createdAt)
            sending = false
            toast(if (ev != null) t("Suppression demandée aux relais.") else sent)
            if (ev != null) { opened = ""; show(events, listOf(ev)); keep() }
        }
    }

    // ---- forums ----

    var channels by mutableStateOf(listOf(Forum.DEFAULT))
        private set
    var channel by mutableStateOf(Forum.DEFAULT)
        private set
    var posts by mutableStateOf<List<JSONObject>>(emptyList())
        private set
    var forumBusy by mutableStateOf(false)
        private set
    var forumStatus by mutableStateOf("")
        private set
    var replyTo by mutableStateOf<JSONObject?>(null)
    /** Premier message de la discussion affichée ; vide : tout le forum. */
    var thread by mutableStateOf("")
        private set
    val likes = mutableStateMapOf<String, Int>()
    private var forumJob: Job? = null
    private var forumsLoaded = false

    fun openForums(wanted: String = "") {
        if (!forumsLoaded) {
            forumsLoaded = true
            val a = json(forumsFile).optJSONArray("channels")
            channels = (0 until (a?.length() ?: 0)).map { Forum.clean(a!!.optString(it)) }.filter { it.isNotEmpty() }.distinct().take(100).ifEmpty { listOf(Forum.DEFAULT) }
            channel = channels.first()
        }
        val c = Forum.clean(wanted)
        if (c.isNotEmpty() || posts.isEmpty()) showChannel(c.ifEmpty { channel })
    }

    fun showChannel(c: String) { channel = c; thread = ""; replyTo = null; posts = emptyList(); refreshForum() }

    private fun keepChannels(l: List<String>) { channels = l; save(forumsFile, json(forumsFile).put("channels", JSONArray(l))) }

    fun addChannel(name: String) {
        val c = Forum.clean(name)
        if (c.isEmpty()) return
        if (c !in channels) keepChannels(channels + c)
        showChannel(c)
    }

    fun removeChannel(c: String) { keepChannels((channels - c).ifEmpty { listOf(Forum.DEFAULT) }); showChannel(channels.first()) }

    fun openThread(ev: JSONObject) { thread = Forum.parents(ev).second.ifEmpty { ev.optString("id") }; refreshForum() }

    fun forumBack(): Boolean {
        if (replyTo != null) replyTo = null else if (thread.isNotEmpty()) { thread = ""; refreshForum() } else return false
        return true
    }

    /** Messages à montrer : le forum du plus récent au plus ancien ; une discussion dans l'ordre. */
    fun visiblePosts(): List<JSONObject> = if (thread.isEmpty()) posts.sortedByDescending { it.optLong("created_at") }
    else posts.filter { it.optString("id") == thread || Forum.parents(it).second == thread }.sortedBy { it.optLong("created_at") }

    fun refreshForum() {
        forumJob?.cancel()
        forumBusy = true
        forumStatus = t("Lecture des relais…")
        val c = channel
        val root = thread
        forumJob = scope.launch {
            fun notes(limit: Int) = JSONObject().put("kinds", JSONArray().put(1)).put("limit", limit)
            val f = if (root.isEmpty()) listOf(notes(100).put("#t", JSONArray().put(c))) else listOf(JSONObject().put("ids", JSONArray().put(root)), notes(200).put("#e", JSONArray().put(root)))
            val got = relay.query(access.relays(), f, 9000).filter { it.optInt("kind") == 1 && it.optString("content").isNotBlank() }
            posts = (posts + got).distinctBy { it.optString("id") }
            forumBusy = false
            forumStatus = if (posts.isEmpty()) t("Aucun message reçu. Réessayez plus tard, ou écrivez le premier.") else ""
            if (posts.isEmpty()) return@launch
            access.profiles(posts.map { it.optString("pubkey") }.distinct().take(60))
            val ids = visiblePosts().take(100).map { it.optString("id") }
            val r = relay.query(access.relays(), listOf(JSONObject().put("kinds", JSONArray().put(7)).put("#e", JSONArray(ids)).put("limit", 500)), 6000)
            r.filter { it.optString("content") != "-" }.groupBy { NostrEvents.tagValues(it, "e").lastOrNull() ?: "" }.forEach { (id, l) -> if (id in ids) likes[id] = l.distinctBy { it.optString("pubkey") }.size }
        }
    }

    fun post(text: String, done: () -> Unit) {
        val keys = access.keys() ?: return
        if (sending || text.isBlank()) return
        sending = true
        val to = replyTo
        scope.launch {
            val ev = publish(1, text.trim().take(5000), Forum.tags(channel, to), keys)
            sending = false
            toast(sent)
            if (ev != null) { posts = posts + ev; replyTo = null; done() }
        }
    }
}
