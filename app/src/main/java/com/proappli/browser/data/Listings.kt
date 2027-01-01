package com.proappli.browser.data

import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal
import kotlin.math.asin
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Position arrondie, publiable sans donner d'adresse exacte. Mêmes calculs que core/geohash.py. */
object Geohash {
    private const val B32 = "0123456789bcdefghjkmnpqrstuvwxyz"

    fun valid(g: String) = g.length in 1..12 && g.all { it in B32 }

    fun encode(lat: Double, lon: Double, precision: Int): String {
        var a0 = -90.0; var a1 = 90.0; var o0 = -180.0; var o1 = 180.0
        var even = true
        val out = StringBuilder()
        while (out.length < precision) {
            var c = 0
            repeat(5) {
                c = c shl 1
                if (even) { val m = (o0 + o1) / 2; if (lon >= m) { c = c or 1; o0 = m } else o1 = m }
                else { val m = (a0 + a1) / 2; if (lat >= m) { c = c or 1; a0 = m } else a1 = m }
                even = !even
            }
            out.append(B32[c])
        }
        return out.toString()
    }

    /** latitude min, max, longitude min, max. */
    fun bounds(g: String): DoubleArray {
        var a0 = -90.0; var a1 = 90.0; var o0 = -180.0; var o1 = 180.0
        var even = true
        for (ch in g) for (k in 4 downTo 0) {
            val on = B32.indexOf(ch) shr k and 1 == 1
            if (even) { val m = (o0 + o1) / 2; if (on) o0 = m else o1 = m } else { val m = (a0 + a1) / 2; if (on) a0 = m else a1 = m }
            even = !even
        }
        return doubleArrayOf(a0, a1, o0, o1)
    }

    /** Distance jusqu'au point le plus proche de la case : 0 si l'on est dedans. */
    fun distanceKm(g: String, lat: Double, lon: Double): Double {
        val b = bounds(g)
        return km(lat, lon, lat.coerceIn(b[0], b[1]), lon.coerceIn(b[2], b[3]))
    }

    fun km(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = Math.toRadians(1.0)
        val a = sin((lat2 - lat1) * r / 2).pow(2) + cos(lat1 * r) * cos(lat2 * r) * sin((lon2 - lon1) * r / 2).pow(2)
        return 2 * 6371.0088 * asin(min(1.0, sqrt(a)))
    }

    /** Cases couvrant le disque ; vide s'il en faudrait trop. Les relais ne savent chercher que des cases exactes. */
    fun cells(lat: Double, lon: Double, radiusKm: Double, precision: Int, max: Int): List<String> {
        val b = bounds(encode(lat, lon, precision))
        val h = b[1] - b[0]
        val w = b[3] - b[2]
        val n = ceil(radiusKm / 111.32 / h).toInt()
        val m = ceil(radiusKm / (111.32 * maxOf(0.02, cos(Math.toRadians(lat)))) / w).toInt()
        if ((2 * n + 1) * (2 * m + 1) > max) return emptyList()
        val out = LinkedHashSet<String>()
        for (i in -n..n) for (j in -m..m) {
            val la = lat + i * h
            if (la in -90.0..90.0) out += encode(la, (lon + j * w + 540) % 360 - 180, precision)
        }
        return out.toList()
    }
}

class Listing(
    val id: String, val pubkey: String, val d: String, val title: String, val summary: String, val content: String, val price: String, val currency: String,
    val frequency: String, val location: String, val sold: Boolean, val geohash: String, val categories: List<String>, val images: List<String>,
    val publishedAt: Long, val createdAt: Long,
) {
    val address get() = "${Listings.KIND}:$pubkey:$d"
    val date get() = if (publishedAt > 0) publishedAt else createdAt
}

/** Petites annonces Nostr (NIP-99, type 30402). Mêmes règles que core/nostr_listings.py. */
object Listings {
    const val KIND = 30402
    val CURRENCIES = listOf("EUR", "USD", "GBP", "CHF", "CAD", "BTC", "SAT")
    val FREQUENCIES = listOf("", "hour", "day", "week", "month", "year")
    val RADIUS = listOf(2, 5, 10, 25, 50, 100, 300)

    /** « 12,50 € » -> « 12.5 » ; vide si ce n'est pas un nombre positif. */
    fun number(v: String): String {
        val n = v.replace(Regex("[\\s\u00a0\u202f€$£₿]"), "").replace(',', '.').takeIf { it.matches(Regex("\\d{1,15}(\\.\\d*)?|\\.\\d+")) }?.toBigDecimalOrNull() ?: return ""
        return n.setScale(8, java.math.RoundingMode.HALF_UP).let { if (it.signum() == 0) BigDecimal.ZERO else it.stripTrailingZeros() }.toPlainString()
    }

    fun parse(ev: JSONObject): Listing? {
        val id = ev.optString("id")
        val pk = ev.optString("pubkey").lowercase()
        if (ev.optInt("kind") != KIND || id.isEmpty() || pk.length != 64) return null
        val price = NostrEvents.tags(ev).firstOrNull { it.firstOrNull() == "price" && it.size > 1 } ?: emptyList()
        fun v(n: String) = NostrEvents.tagValue(ev, n).trim()
        return Listing(
            id, pk, v("d").ifEmpty { id }, v("title"), v("summary"), ev.optString("content"), price.getOrElse(1) { "" }, price.getOrElse(2) { "" }.uppercase().take(8),
            price.getOrElse(3) { "" }.lowercase(), v("location"), v("status").equals("sold", true),
            NostrEvents.tagValues(ev, "g").map { it.trim().lowercase() }.filter(Geohash::valid).maxByOrNull { it.length } ?: "",
            NostrEvents.tagValues(ev, "t").map { it.trim().trimStart('#').lowercase() }.filter { it.isNotEmpty() }.distinct(),
            NostrEvents.tagValues(ev, "image").filter { it.startsWith("https://") || it.startsWith("http://") },
            v("published_at").toLongOrNull() ?: 0, ev.optLong("created_at"),
        )
    }

    /** La version la plus récente de chaque annonce, sans celles que leur auteur a supprimées. deletions : événements de type 5. */
    fun latest(events: List<JSONObject>, deletions: List<JSONObject> = emptyList()): List<JSONObject> {
        val best = LinkedHashMap<String, Pair<Listing, JSONObject>>()
        for (e in events) {
            val l = parse(e) ?: continue
            val was = best[l.address]
            if (was == null || l.createdAt > was.first.createdAt) best[l.address] = l to e
        }
        for (x in deletions) {
            val who = x.optString("pubkey").lowercase()
            val ids = NostrEvents.tagValues(x, "e").toSet()
            val addresses = NostrEvents.tagValues(x, "a").toSet()
            best.values.removeAll { (l, _) -> l.pubkey == who && (l.id in ids || l.address in addresses && l.createdAt <= x.optLong("created_at")) }
        }
        return best.values.map { it.second }
    }

    class Query(val words: String = "", val category: String = "", val author: String = "", val sort: String = "recent", val lat: Double? = null, val lon: Double? = null, val radiusKm: Int = 0)

    fun distance(l: Listing, q: Query): Double? = if (q.lat == null || q.lon == null || l.geohash.isEmpty()) null else Geohash.distanceKm(l.geohash, q.lat, q.lon)

    fun select(all: List<Listing>, q: Query): List<Listing> {
        val words = Iptv.plain(q.words.trim()).split(' ').filter { it.isNotEmpty() }
        val near = q.lat != null && q.radiusKm > 0
        val l = all.filter { x ->
            (q.author.isEmpty() || x.pubkey == q.author) && (q.category.isEmpty() || q.category in x.categories) &&
                (words.isEmpty() || Iptv.plain((listOf(x.title, x.summary, x.content, x.location) + x.categories).joinToString(" ")).let { s -> words.all { it in s } }) &&
                (!near || distance(x, q).let { it != null && it <= q.radiusKm })
        }
        val price = { x: Listing -> number(x.price).toDoubleOrNull() }
        return when (q.sort) {
            "price" -> l.sortedWith(compareBy<Listing> { price(it) ?: Double.MAX_VALUE }.thenByDescending { it.date })
            "price-desc" -> l.sortedWith(compareBy<Listing> { price(it)?.let { p -> -p } ?: Double.MAX_VALUE }.thenByDescending { it.date })
            "title" -> l.sortedBy { Iptv.plain(it.title) }
            "distance" -> l.sortedWith(compareBy<Listing> { distance(it, q) ?: Double.MAX_VALUE }.thenByDescending { it.date })
            else -> l.sortedByDescending { it.date }
        }
    }

    fun categories(all: List<Listing>): List<Pair<String, Int>> = all.flatMap { it.categories }.groupingBy { it }.eachCount().toList().sortedWith(compareBy({ -it.second }, { it.first })).take(40)

    /** Recherche sur les relais : les cases autour de la position, et toujours les plus récentes. */
    fun filters(lat: Double?, lon: Double?, radiusKm: Int): List<JSONObject> {
        val out = ArrayList<JSONObject>()
        fun base(limit: Int) = JSONObject().put("kinds", JSONArray().put(KIND)).put("limit", limit)
        if (lat != null && lon != null && radiusKm > 0) for (p in if (radiusKm <= 20) listOf(4, 5) else if (radiusKm <= 100) listOf(3, 4) else listOf(2, 3)) {
            val c = Geohash.cells(lat, lon, radiusKm.toDouble(), p, 200)
            if (c.isNotEmpty()) out += base(200).put("#g", JSONArray(c))
        }
        out += base(300)
        return out
    }

    class Draft(
        val title: String, val summary: String = "", val content: String = "", val price: String = "", val currency: String = "EUR", val frequency: String = "", val location: String = "",
        val categories: String = "", val images: List<String> = emptyList(), val lat: Double? = null, val lon: Double? = null, val precision: Int = 5, val sold: Boolean = false, val geohash: String = "", val publishedAt: Long = 0,
    )

    fun splitCategories(v: String) = v.replace('#', ' ').split(Regex("[\\s,;]+")).map { it.lowercase() }.filter { c -> c.isNotEmpty() && c.all { it.isLetterOrDigit() || it in "-_" } }.map { it.take(40) }.distinct().take(10)

    fun tags(x: Draft, d: String, now: Long): List<List<String>> {
        val out = arrayListOf(listOf("d", d))
        fun add(n: String, v: String) { if (v.isNotBlank()) out += listOf(n, v.trim()) }
        add("title", x.title)
        add("summary", x.summary)
        add("published_at", "${if (x.publishedAt > 0) x.publishedAt else now}")
        add("location", x.location)
        val g = x.geohash.ifEmpty { if (x.lat != null && x.lon != null) Geohash.encode(x.lat, x.lon, x.precision.coerceIn(2, 7)) else "" }.take(7)
        // Aussi les cases plus larges : les relais ne trouvent que des cases exactes.
        if (g.length >= 2) for (p in minOf(4, g.length)..g.length) out += listOf("g", g.take(p))
        val price = number(x.price)
        if (price.isNotEmpty()) out += listOf("price", price, x.currency) + (if (x.frequency in FREQUENCIES && x.frequency.isNotEmpty()) listOf(x.frequency) else emptyList())
        out += listOf("status", if (x.sold) "sold" else "active")
        splitCategories(x.categories).forEach { out += listOf("t", it) }
        x.images.filter { it.startsWith("https://") }.take(6).forEach { out += listOf("image", it) }
        return out
    }

    fun draft(l: Listing, sold: Boolean) = Draft(l.title, l.summary, l.content, l.price, l.currency, l.frequency, l.location, l.categories.joinToString(","), l.images, sold = sold, geohash = l.geohash, publishedAt = l.date)

    fun deletion(l: Listing) = listOf(listOf("e", l.id), listOf("a", l.address), listOf("k", "$KIND"))

    fun frequency(f: String) = when (f) {
        "hour" -> t("heure"); "day" -> t("jour"); "week" -> t("semaine"); "month" -> t("mois"); "year" -> t("an"); else -> ""
    }

    /** « 50 € », « 15 € / mois », « Gratuit » ; vide : pas de prix. */
    fun price(l: Listing): String {
        val n = number(l.price)
        if (n.isEmpty()) return ""
        if (n == "0") return t("Gratuit")
        val s = when (l.currency) { "USD" -> "$$n"; "GBP" -> "£$n"; "BTC" -> "₿ $n"; "SAT", "SATS" -> "$n sats"; "EUR" -> "$n €"; "" -> n; else -> "$n ${l.currency}" }
        return s + frequency(l.frequency).let { if (it.isEmpty()) "" else " / $it" }
    }

    fun distance(km: Double): String = if (km < 1) "${(km * 1000).toInt()} m" else if (km < 10) String.format(I18n.locale, "%.1f km", km) else "${km.toInt()} km"
}

/** Forums Nostr : messages publics (type 1) portant le mot-clé du forum, comme sur ordinateur. */
object Forum {
    const val DEFAULT = "nostrfr"

    fun clean(c: String) = c.trim().trimStart('#').lowercase().filter { it.isLetterOrDigit() || it in "-_" }.take(60)

    /** (message auquel celui-ci répond, premier message de la discussion), NIP-10. */
    fun parents(ev: JSONObject): Pair<String, String> {
        val e = NostrEvents.tags(ev).filter { it.size > 1 && it[0] == "e" && it.getOrNull(3) != "mention" }
        if (e.isEmpty()) return "" to ""
        val root = e.firstOrNull { it.getOrNull(3) == "root" }?.get(1)
        val reply = e.lastOrNull { it.getOrNull(3) == "reply" }?.get(1)
        return if (root != null || reply != null) (reply ?: root!!) to (root ?: reply!!) else e.last()[1] to e.first()[1]
    }

    fun tags(channel: String, to: JSONObject?): List<List<String>> {
        val out = ArrayList<List<String>>()
        if (channel.isNotEmpty()) out += listOf("t", channel)
        if (to != null) {
            val id = to.optString("id")
            val root = parents(to).second.ifEmpty { id }
            out += listOf("e", root, "", "root")
            if (root != id) out += listOf("e", id, "", "reply")
            out += listOf("p", to.optString("pubkey"))
        }
        return out
    }
}
