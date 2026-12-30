package com.proappli.browser.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException

data class Podcast(val name: String, val by: String, val url: String, val category: String = "")

/** [time] en secondes depuis 1970 et [seconds] (durée) valent 0 si le flux ne les donne pas. */
data class Episode(val title: String, val url: String, val time: Long, val seconds: Int, val text: String)

data class PodcastFeed(val name: String, val by: String, val episodes: List<Episode>)

/** [found] : podcasts trouvés ; [hidden] : nombre de ceux qui n'ont pas de flux public. */
data class PodcastFinds(val found: List<Podcast>, val hidden: Int)

class PodcastException(val reason: Reason) : IOException(reason.name) {
    enum class Reason { NET, FEED, PRIVATE }
}

/**
 * Podcasts, d'après core/podcasts.py de la version ordinateur : même liste prête, même fichier podcasts.json.
 * Les mots cherchés sont envoyés à l'annuaire Apple Podcasts, sans compte ni identifiant.
 */
object Podcasts {
    private const val MAX_EPISODES = 300
    private const val FRESH_MS = 600_000L
    private val AUDIO = setOf("mp3", "m4a", "aac", "ogg", "oga", "opus", "wav", "flac")

    // ---- abonnements ----

    private fun clean(arr: JSONArray?): List<Podcast> {
        val out = LinkedHashMap<String, Podcast>()
        for (i in 0 until (arr?.length() ?: 0)) {
            val o = arr?.optJSONObject(i) ?: continue
            val url = o.optString("url").trim()
            if (url.toHttpUrlOrNull() == null || url in out) continue
            out[url] = Podcast(o.optString("name").trim().take(200).ifEmpty { url }, o.optString("by").trim().take(200), url, o.optString("category"))
        }
        return out.values.toList()
    }

    fun read(json: String): List<Podcast> = try {
        clean(JSONArray(json))
    } catch (_: JSONException) {
        emptyList()
    }

    fun load(file: File): List<Podcast> = try {
        read(file.readText(Charsets.UTF_8))
    } catch (_: IOException) {
        emptyList()
    }

    @Throws(IOException::class)
    fun save(file: File, rows: List<Podcast>) {
        val arr = JSONArray()
        for (p in rows) arr.put(JSONObject().put("name", p.name).put("by", p.by).put("url", p.url))
        file.parentFile?.mkdirs()
        val tmp = File(file.path + ".tmp")
        tmp.writeText(arr.toString(2) + "\n", Charsets.UTF_8)
        if (!tmp.renameTo(file)) throw IOException("podcasts.json")
    }

    // ---- lecture des flux ----

    /** Compteurs d'écoute placés devant l'adresse du son : retirés, car ils pistent l'auditeur. */
    private val COUNTERS = Regex(
        "^https?://(?:(?:(?:www|dts)\\.)?podtrac\\.com/(?:pts/)?redirect\\.(?:mp3|mp4|mp|m4a|aac)|play\\.podtrac\\.com/[^/.]+|prefix\\.up\\.audio/s|" +
            "(?:chrt\\.fm|chtbl\\.com|(?:tracking\\.)?swap\\.fm)/track/[^/]+|pdst\\.fm/e|op3\\.dev/e(?:,[^/]*)?|mgln\\.ai/e/[^/]+|prfx\\.byspotify\\.com/e|" +
            "(?:pscrb\\.fm|verifi\\.podscribe\\.com)/rss/p|(?:claritaspod\\.com/measure|clrtpod\\.com/m)|arttrk\\.com/p/[^/]+|pfx\\.vpixl\\.com/[^/]+)/" +
            "(?=(?:https?://)?[a-z0-9.-]+\\.[a-z]{2,}/)",
        RegexOption.IGNORE_CASE,
    )

    fun direct(url: String): String {
        var u = url
        repeat(12) {
            val m = COUNTERS.find(u) ?: return u
            val rest = u.substring(m.range.last + 1)
            u = if (rest.startsWith("http://", true) || rest.startsWith("https://", true)) rest else "https://$rest"
        }
        return u
    }

    private val DURATION = Regex("\\d{1,6}(?:\\.\\d+)?|\\d{1,3}(?::\\d{1,2}){1,2}")

    internal fun seconds(raw: String): Int {
        val s = raw.trim()
        if (!DURATION.matches(s)) return 0
        return s.substringBefore('.').split(':').fold(0) { n, part -> n * 60 + part.toInt() }
    }

    /** Position de la prochaine balise ouvrante [name] (avec ou sans préfixe), ou -1. */
    private fun open(s: String, name: String, from: Int): Int {
        var i = from
        while (true) {
            i = s.indexOf(name, i, ignoreCase = true)
            if (i < 0) return -1
            val after = s.getOrNull(i + name.length)
            if (after != null && (after.isWhitespace() || after == '>' || after == '/')) {
                val lt = s.lastIndexOf('<', i)
                if (lt >= from && (lt + 1 == i || (s[i - 1] == ':' && s.substring(lt + 1, i - 1).all { it.isLetterOrDigit() }))) return lt
            }
            i += name.length
        }
    }

    /** Texte de la première balise [name], CDATA compris ; vide si elle manque. */
    private fun field(s: String, name: String): String {
        var from = 0
        while (true) {
            val lt = open(s, name, from)
            if (lt < 0) return ""
            val gt = NewsSearch.tagEnd(s, lt + 1)
            if (gt < 0) return ""
            from = gt + 1
            if (s[gt - 1] == '/') continue
            val tag = s.substring(lt + 1, gt).takeWhile { !it.isWhitespace() }
            val end = s.indexOf("</$tag", from, ignoreCase = true)
            if (end < 0) return ""
            val body = s.substring(from, end).replace("<![CDATA[", "").replace("]]>", "")
            if (body.isNotBlank()) return body
            from = end
        }
    }

    fun parse(xml: String): PodcastFeed {
        val first = open(xml, "item", 0)
        val head = xml.substring(0, if (first < 0) minOf(xml.length, 20_000) else first)
        val name = NewsSearch.plain(field(head, "title"), 200)
        val by = NewsSearch.plain(field(head, "author"), 200)
        val out = ArrayList<Episode>()
        var i = first
        while (i >= 0) {
            val end = xml.indexOf("</item>", i, ignoreCase = true)
            if (end < 0) break                          // épisode coupé : ignoré
            val item = xml.substring(i, end)
            i = open(xml, "item", end + 7)
            val at = open(item, "enclosure", 0)
            if (at < 0) continue
            val gt = NewsSearch.tagEnd(item, at + 1)
            if (gt < 0) continue
            val tag = item.substring(at, gt + 1)
            val url = NewsSearch.attribute(tag, "url")
            val path = url.toHttpUrlOrNull()?.encodedPath ?: continue
            if (!NewsSearch.attribute(tag, "type").startsWith("audio/", true) && path.substringAfterLast('.').lowercase() !in AUDIO) continue
            val text = field(item, "description").ifEmpty { field(item, "summary") }.take(4000)
            out.add(
                Episode(
                    NewsSearch.plain(field(item, "title"), 300).ifEmpty { name }, direct(url),
                    NewsSearch.parseTime(field(item, "pubDate")), seconds(field(item, "duration")), NewsSearch.plain(text, 300),
                )
            )
        }
        return PodcastFeed(name, by, out.sortedByDescending { it.time }.take(MAX_EPISODES))
    }

    /** [get] : télécharge une adresse ; remplacé dans les tests. */
    class Reader(
        private val now: () -> Long = System::currentTimeMillis,
        private val get: suspend (String) -> ByteArray = NewsSearch::download,
    ) {
        private val cache = object : LinkedHashMap<String, Pair<Long, PodcastFeed>>() {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<Long, PodcastFeed>>?) = size > 10
        }

        private suspend fun load(url: String): ByteArray = try {
            get(url)
        } catch (e: IOException) {
            throw PodcastException(PodcastException.Reason.NET)
        }

        suspend fun fetch(url: String): PodcastFeed = withContext(Dispatchers.IO) {
            synchronized(cache) { cache[url] }?.takeIf { now() - it.first < FRESH_MS }?.let { return@withContext it.second }
            val got = parse(NewsSearch.decode(load(url)))
            if (got.episodes.isEmpty()) throw PodcastException(PodcastException.Reason.FEED)
            synchronized(cache) { cache[url] = now() to got }
            got
        }

        private suspend fun apple(where: String, vararg args: Pair<String, String>): List<JSONObject> {
            val url = "https://itunes.apple.com/$where".toHttpUrl().newBuilder().apply { for ((k, v) in args) addQueryParameter(k, v) }.build()
            val rows = try {
                JSONObject(String(load(url.toString()), Charsets.UTF_8)).optJSONArray("results")
            } catch (_: JSONException) {
                throw PodcastException(PodcastException.Reason.NET)
            }
            return (0 until (rows?.length() ?: 0)).mapNotNull { rows?.optJSONObject(it) }.filter { it.optString("collectionName").isNotEmpty() }
        }

        suspend fun search(words: String): PodcastFinds = withContext(Dispatchers.IO) {
            val rows = apple("search", "term" to words.take(200), "media" to "podcast", "country" to "FR", "limit" to "40")
            val arr = JSONArray()
            for (r in rows) arr.put(JSONObject().put("name", r.optString("collectionName")).put("by", r.optString("artistName")).put("url", r.optString("feedUrl")))
            PodcastFinds(clean(arr), rows.count { it.optString("feedUrl").isEmpty() })
        }

        /** Podcast d'une adresse donnée : flux, page Apple Podcasts, ou page d'un site qui annonce son flux. */
        suspend fun resolve(address: String): Podcast = withContext(Dispatchers.IO) {
            var url = address.trim().replace(Regex("^(?:feed|itpc|podcast|pcast):(?://)?", RegexOption.IGNORE_CASE), "")
            if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) url = "https://$url"
            val page = url.toHttpUrlOrNull() ?: throw PodcastException(PodcastException.Reason.FEED)
            val id = Regex("/id(\\d+)").find(page.encodedPath)?.groupValues?.get(1)
            if (id != null && (page.host == "podcasts.apple.com" || page.host == "itunes.apple.com")) {
                val country = page.pathSegments.first().takeIf { Regex("[a-z]{2}").matches(it) } ?: "fr"
                val row = apple("lookup", "id" to id, "country" to country).firstOrNull() ?: throw PodcastException(PodcastException.Reason.FEED)
                url = row.optString("feedUrl")
                if (url.toHttpUrlOrNull() == null) throw PodcastException(PodcastException.Reason.PRIVATE)
            }
            val (where, feed) = try {
                url to fetch(url)
            } catch (e: PodcastException) {
                if (e.reason != PodcastException.Reason.FEED) throw e
                announced(url) ?: throw e
            }
            Podcast(feed.name.ifEmpty { page.host }, feed.by, where)
        }

        /** Flux de podcast annoncé dans l'en-tête d'une page web, avec son adresse. */
        private suspend fun announced(url: String): Pair<String, PodcastFeed>? {
            val html = NewsSearch.decode(load(url)).take(500_000)
            for (tag in Regex("<link\\b[^>]*>", RegexOption.IGNORE_CASE).findAll(html).map { it.value }.take(80)) {
                val type = NewsSearch.attribute(tag, "type")
                if (!type.equals("application/rss+xml", true) && !type.equals("application/atom+xml", true)) continue
                val other = url.toHttpUrl().resolve(NewsSearch.attribute(tag, "href"))?.toString() ?: continue
                try {
                    return other to fetch(other)
                } catch (_: PodcastException) {
                }
            }
            return null
        }
    }
}
