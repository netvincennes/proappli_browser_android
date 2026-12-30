package com.proappli.browser.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.URLEncoder
import java.nio.charset.Charset
import java.text.Normalizer
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resumeWithException

/** Article complet d'un flux. [time] en secondes depuis 1970, 0 si le flux ne donne pas de date. */
data class FeedItem(val title: String, val url: String, val text: String, val time: Long)

/** Article trouvé. [rank] : 0 titre, 2 résumé, 5 une partie des mots (mêmes valeurs que la version ordinateur). */
data class NewsHit(val title: String, val url: String, val source: String, val time: Long, val excerpt: String, val rank: Int)

/** Avancement d'une recherche : sources lues, articles déjà classés, sources qui ne répondent pas. */
data class NewsProgress(val done: Int, val hits: List<NewsHit>, val bad: List<String>)

/** Choix gardés : abonnements décochés ([off]) et sources du catalogue cochées sans abonnement ([on]). */
data class NewsChoices(val off: Set<String> = emptySet(), val on: Set<String> = emptySet())

/**
 * Recherche par mots dans les flux choisis, d'après core/newssearch.py de la version ordinateur.
 * Tout se passe sur l'appareil : les flux sont lus comme d'habitude et les mots cherchés ne partent nulle part.
 */
object NewsSearch {
    const val PARALLEL = 12
    private const val FRESH_MS = 600_000L           // un flux lu il y a moins de dix minutes n'est pas relu
    private const val MAX_BYTES = 3 * 1024 * 1024
    private const val MAX_FIELD = 30_000
    private const val CACHE_FEEDS = 200
    private const val CACHE_CHARS = 8_000_000L

    // ---- lecture des flux ----

    private val NAMED: Map<String, String> = HashMap<String, String>().apply {
        val latin = "nbsp iexcl cent pound curren yen brvbar sect uml copy ordf laquo not shy reg macr deg plusmn sup2 sup3 acute micro para middot cedil sup1 ordm raquo frac14 frac12 frac34 iquest " +
            "Agrave Aacute Acirc Atilde Auml Aring AElig Ccedil Egrave Eacute Ecirc Euml Igrave Iacute Icirc Iuml ETH Ntilde Ograve Oacute Ocirc Otilde Ouml times Oslash Ugrave Uacute Ucirc Uuml Yacute THORN szlig " +
            "agrave aacute acirc atilde auml aring aelig ccedil egrave eacute ecirc euml igrave iacute icirc iuml eth ntilde ograve oacute ocirc otilde ouml divide oslash ugrave uacute ucirc uuml yacute thorn yuml"
        latin.split(' ').forEachIndexed { i, n -> put(n, (160 + i).toChar().toString()) }
        putAll(
            mapOf(
                "amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "OElig" to "Œ", "oelig" to "œ", "Yuml" to "Ÿ",
                "Scaron" to "Š", "scaron" to "š", "ndash" to "–", "mdash" to "—", "lsquo" to "‘", "rsquo" to "’", "sbquo" to "‚",
                "ldquo" to "“", "rdquo" to "”", "bdquo" to "„", "hellip" to "…", "bull" to "•", "euro" to "€", "trade" to "™",
                "lsaquo" to "‹", "rsaquo" to "›", "thinsp" to "\u2009", "ensp" to "\u2002", "emsp" to "\u2003",
                "zwnj" to "", "zwj" to "", "rarr" to "→", "larr" to "←", "minus" to "−",
            )
        )
    }
    private val ENTITY = Regex("&(?:#([xX][0-9a-fA-F]{1,6}|[0-9]{1,7})|([A-Za-z][A-Za-z0-9]{1,9}));")
    private val TAG = Regex("<[^>]*>")
    private val SPACES = Regex("[\\s\\u00A0\\u2002\\u2003\\u2009\\u202F]+")

    /** Remplace les entités connues ; un « & » seul reste tel quel. */
    internal fun unescape(s: String): String {
        if (s.indexOf('&') < 0) return s
        return ENTITY.replace(s) { m ->
            val num = m.groupValues[1]
            if (num.isEmpty()) return@replace NAMED[m.groupValues[2]] ?: m.value
            val code = (if (num[0] == 'x' || num[0] == 'X') num.substring(1).toIntOrNull(16) else num.toIntOrNull()) ?: 0
            when {
                // Numéros Windows-1252 employés à tort par certains sites (&#146; pour l'apostrophe).
                code in 128..159 -> String(byteArrayOf(code.toByte()), Charset.forName("windows-1252"))
                code <= 0 || code > 0x10FFFF || code in 0xD800..0xDFFF -> " "
                else -> String(Character.toChars(code))
            }
        }
    }

    internal fun plain(s: String, limit: Int): String =
        SPACES.replace(unescape(TAG.replace(unescape(s), " ")), " ").trim().take(limit)

    private val MONTHS = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")
    private val ZONES = mapOf("EST" to -5, "EDT" to -4, "CST" to -6, "CDT" to -5, "MST" to -7, "MDT" to -6, "PST" to -8, "PDT" to -7)
    private val MAIL_DATE = Regex("(\\d{1,2})\\s+([A-Za-z]{3})[a-z]*\\.?\\s+(\\d{4}|\\d{2})(?:\\s+(\\d{1,2}):(\\d{2})(?::(\\d{2}))?)?\\s*([+-]\\d{2}:?\\d{2}|[A-Za-z]+)?")
    private val ISO_DATE = Regex("^(\\d{4})-(\\d{2})-(\\d{2})(?:[T ](\\d{2}):(\\d{2})(?::(\\d{2})(?:[.,]\\d+)?)?)?\\s*(Z|[+-]\\d{2}:?\\d{2})?")

    /** Date RSS ou Atom en secondes, 0 si elle est absente ou illisible. Sans fuseau, UTC. */
    internal fun parseTime(raw: String): Long {
        val s = raw.trim()
        val iso = ISO_DATE.find(s)
        val m = iso ?: MAIL_DATE.find(s) ?: return 0
        val g = m.groupValues
        return try {
            val year: Int
            val month: Int
            val day: Int
            if (iso != null) {
                year = g[1].toInt(); month = g[2].toInt(); day = g[3].toInt()
            } else {
                day = g[1].toInt()
                month = MONTHS.indexOf(g[2].lowercase()) + 1
                year = g[3].toInt().let { if (g[3].length > 2) it else if (it < 69) 2000 + it else 1900 + it }
            }
            val local = LocalDateTime.of(year, month, day, g[4].toIntOrNull() ?: 0, g[5].toIntOrNull() ?: 0, minOf(g[6].toIntOrNull() ?: 0, 59))
            val zone = g[7]
            val offset = if (zone.startsWith("+") || zone.startsWith("-")) {
                val d = zone.filter { it.isDigit() }
                (d.take(2).toInt() * 3600 + d.drop(2).toInt() * 60) * (if (zone[0] == '-') -1 else 1)
            } else (ZONES[zone.uppercase()] ?: 0) * 3600
            maxOf(0L, local.toEpochSecond(ZoneOffset.UTC) - offset)
        } catch (_: RuntimeException) {
            0
        }
    }

    private val XML_CHARSET = Regex("^\\s*<\\?xml[^>]*encoding\\s*=\\s*[\"']([A-Za-z0-9._-]+)[\"']")

    internal fun decode(data: ByteArray): String {
        fun starts(vararg b: Int) = data.size >= b.size && b.indices.all { data[it] == b[it].toByte() }
        val charset = when {
            starts(0xEF, 0xBB, 0xBF) -> Charsets.UTF_8
            starts(0xFE, 0xFF) || starts(0xFF, 0xFE) -> Charsets.UTF_16
            else -> XML_CHARSET.find(String(data, 0, minOf(data.size, 200), Charsets.ISO_8859_1))?.groupValues?.get(1)
                ?.let { runCatching { Charset.forName(it) }.getOrNull() } ?: Charsets.UTF_8
        }
        return String(data, charset).removePrefix("\uFEFF")
    }

    /** Fin d'une balise ouverte en [from], sans s'arrêter sur un « > » entre guillemets. */
    internal fun tagEnd(s: String, from: Int): Int {
        var quote = ' '
        for (i in from until minOf(s.length, from + 20_000)) {
            val c = s[i]
            when {
                quote != ' ' -> if (c == quote) quote = ' '
                c == '"' || c == '\'' -> quote = c
                c == '>' -> return i
            }
        }
        return s.indexOf('>', from)
    }

    private val ATTRIBUTE = Regex("([A-Za-z_:][\\w:.-]*)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)')")

    internal fun attribute(tag: String, name: String): String =
        ATTRIBUTE.findAll(tag).firstOrNull { it.groupValues[1].equals(name, true) }
            ?.let { unescape(it.groupValues[2] + it.groupValues[3]).trim() } ?: ""

    /**
     * Tous les articles d'un flux RSS ou Atom. Lecture tolérante : un « & » non échappé, une balise mal fermée
     * ou une fin de fichier coupée ne font pas perdre les autres articles.
     */
    fun parse(xml: String): List<FeedItem> {
        val rows = ArrayList<FeedItem>()
        var isFeed = false
        var item = ""                       // « item » ou « entry » quand on est dedans
        var field = ""                      // champ en cours de lecture
        var fieldTag = ""
        var depth = 0                       // balises de même nom imbriquées dans le champ
        val value = StringBuilder()
        var title = ""
        var url = ""
        var time = 0L
        val text = StringBuilder()

        fun endField() {
            val t = value.toString().trim()
            when (field) {
                "title" -> if (title.isEmpty()) title = plain(t, 400)
                "link" -> {
                    val rel = attribute(fieldTag, "rel")
                    val u = t.ifEmpty { attribute(fieldTag, "href") }
                    if (u.isNotEmpty() && (rel == "alternate" || (rel.isEmpty() && url.isEmpty()))) url = u
                }
                "description", "summary", "encoded", "content", "category" ->
                    text.append(' ').append(plain(t.ifEmpty { attribute(fieldTag, "term") }, MAX_FIELD))
                "pubdate", "date", "published", "updated" -> if (time == 0L) time = parseTime(t)
            }
            field = ""
            value.setLength(0)
        }

        fun endItem() {
            if (field.isNotEmpty()) endField()
            if (title.isNotEmpty() && (url.startsWith("http://") || url.startsWith("https://"))) {
                rows.add(FeedItem(title, url, text.toString().trim(), time))
            }
            item = ""
        }

        var i = 0
        while (i < xml.length) {
            val lt = xml.indexOf('<', i).let { if (it < 0) xml.length else it }
            if (field.isNotEmpty() && lt > i) value.append(unescape(xml.substring(i, lt)))
            if (lt >= xml.length - 1) break
            if (xml.startsWith("<![CDATA[", lt)) {
                val end = xml.indexOf("]]>", lt).let { if (it < 0) xml.length else it }
                if (field.isNotEmpty()) value.append(xml, lt + 9, maxOf(lt + 9, end).coerceAtMost(xml.length))
                i = end + 3
                continue
            }
            if (xml.startsWith("<!--", lt)) {
                i = xml.indexOf("-->", lt).let { if (it < 0) xml.length else it + 3 }
                continue
            }
            val next = xml[lt + 1]
            if (next != '/' && next != '?' && next != '!' && !next.isLetter()) {
                if (field.isNotEmpty()) value.append('<')
                i = lt + 1
                continue
            }
            val gt = tagEnd(xml, lt + 1)
            if (gt < 0) break
            i = gt + 1
            if (next == '?' || next == '!') continue
            val closing = next == '/'
            var e = if (closing) lt + 2 else lt + 1
            val start = e
            while (e < gt && !xml[e].isWhitespace() && xml[e] != '/') e++
            val name = xml.substring(start, e).substringAfterLast(':').lowercase()
            val empty = !closing && xml[gt - 1] == '/'

            if (item.isEmpty()) {
                if (closing) continue
                if (name == "rss" || name == "feed" || name == "rdf" || name == "channel") isFeed = true
                if ((name == "item" || name == "entry") && !empty) {
                    item = name
                    title = ""
                    url = ""
                    time = 0L
                    text.setLength(0)
                }
                continue
            }
            when {
                closing && name == item -> endItem()
                field.isEmpty() -> if (!closing) {
                    field = name
                    fieldTag = xml.substring(lt, gt + 1)
                    depth = 0
                    if (empty) endField()
                }
                name == field -> if (closing) { if (depth == 0) endField() else depth-- } else if (!empty) depth++
                else -> value.append(' ')
            }
        }
        if (!isFeed) throw IOException("pas un flux RSS ou Atom")
        return rows
    }

    // ---- comparaison des mots ----

    private const val W = "[\\p{L}\\p{N}_]"
    private val WORD = Regex("$W+")
    private val MARKS = Regex("\\p{M}+")
    private const val ENDS = "(?:ien|ienne|ais|aise|ois|oise|al|ale|aux|ique|ier|iere|aire|ain|aine)s?"
    private val STOP = ("le la les l un une des de du d au aux et ou en a dans sur pour par avec sans ce cet cette ces se s sa son ses qui que qu quoi dont est sont " +
        "the a an of to in on for and or with by at from is are").split(' ').toSet()

    /** Minuscules, sans accents ni ligatures. */
    fun fold(s: String): String {
        val low = s.lowercase(java.util.Locale.ROOT)
        if (low.all { it.code < 128 }) return low
        return MARKS.replace(Normalizer.normalize(low.replace("œ", "oe").replace("æ", "ae").replace("ß", "ss"), Normalizer.Form.NFKD), "")
    }

    fun words(s: String): List<String> {
        val all = WORD.findAll(fold(s)).map { it.value }.distinct().toList()
        return all.filter { it !in STOP }.ifEmpty { all }
    }

    /** Le mot, son pluriel et ses formes proches : « ukraine » trouve « ukrainien », mais « santé » ne trouve pas « Santa ». */
    private fun pattern(word: String): Regex {
        val body = if (word.length < 4 || word.all { it.isDigit() }) "${word}s?" else {
            val one = if (word.length > 4 && word.last() in "sx") word.dropLast(1) else word
            val root = if (one.length > 4) one.removeSuffix("e") else one
            "(?:$one$W{0,3}|$root$ENDS)"
        }
        return Regex("(?<!$W)$body(?!$W)")
    }

    /** Mots cherchés, préparés une seule fois pour tous les articles. */
    class Query(raw: String) {
        private val patterns = words(raw).map(::pattern)
        val isEmpty: Boolean get() = patterns.isEmpty()

        /** 0 : tout est dans le titre ; 2 : dans le titre et le résumé ; 5 : une partie des mots ; null : rien. */
        internal fun rank(item: FeedItem): Int? {
            val title = fold(item.title)
            val left = patterns.filterNot { it.containsMatchIn(title) }
            if (left.isEmpty()) return 0
            val text = fold(item.text)
            val missing = left.count { !it.containsMatchIn(text) }
            return if (missing == 0) 2 else if (missing < patterns.size) 5 else null
        }

        /** Passage du résumé autour du premier mot trouvé. */
        internal fun excerpt(text: String, size: Int = 230): String {
            val flat = fold(text)
            val at = if (flat.length != text.length) 0 else patterns.mapNotNull { it.find(flat)?.range?.first }.minOrNull() ?: 0
            var a = maxOf(0, at - 70)
            if (a > 0) a = text.indexOf(' ', a).let { if (it < 0) a else it + 1 }
            var cut = text.substring(a, minOf(text.length, a + size))
            if (a + size < text.length) cut = cut.substringBeforeLast(' ') + "…"
            return (if (a > 0) "…" else "") + cut
        }
    }

    /** Articles d'une source qui répondent à la recherche. */
    fun match(items: List<FeedItem>, source: String, query: Query): List<NewsHit> {
        if (query.isEmpty) return emptyList()
        return items.mapNotNull { r ->
            query.rank(r)?.let { NewsHit(r.title, r.url, source, r.time, query.excerpt(r.text), it) }
        }
    }

    /** Ordre de la version ordinateur : le titre d'abord, puis le résumé, du plus récent au plus ancien ; sans doublon. */
    fun order(hits: List<NewsHit>): List<NewsHit> {
        val seen = HashSet<Any>()
        val out = hits.sortedWith(compareBy<NewsHit> { it.rank }.thenByDescending { it.time }).filter {
            val same = it.source to fold(it.title)
            if (it.url in seen || same in seen) false else { seen.add(it.url); seen.add(same); true }
        }
        // Les réponses partielles ne servent que si aucun article ne contient tous les mots.
        return if (out.any { it.rank < 5 }) out.filter { it.rank < 5 } else out
    }

    // ---- recherche ----

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder().connectTimeout(12, TimeUnit.SECONDS).readTimeout(12, TimeUnit.SECONDS).callTimeout(25, TimeUnit.SECONDS).build()
    }

    /** Télécharge un flux ; annuler la recherche coupe la connexion. */
    internal suspend fun download(url: String): ByteArray = suspendCancellableCoroutine { c ->
        val call = client.newCall(
            Request.Builder().url(url).header("User-Agent", "PrivateBrowser/0.1")
                .header("Accept", "application/rss+xml, application/atom+xml, application/xml, text/xml, */*").build()
        )
        c.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = c.resumeWithException(e)
            override fun onResponse(call: Call, response: Response) = c.resumeWith(runCatching {
                response.use { r ->
                    if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
                    val out = ByteArrayOutputStream()
                    val buf = ByteArray(16_384)
                    val input = r.body?.byteStream() ?: throw IOException("réponse vide")
                    while (out.size() < MAX_BYTES) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                    }
                    out.toByteArray()
                }
            })
        })
    }

    private class Cached(val at: Long, val items: List<FeedItem>) {
        val chars = items.sumOf { (it.title.length + it.text.length).toLong() }
    }

    /** Lit les flux et garde leurs articles dix minutes, en mémoire seulement. */
    class Reader(
        private val now: () -> Long = System::currentTimeMillis,
        private val get: suspend (String) -> ByteArray = ::download,
    ) {
        private val cache = LinkedHashMap<String, Cached>()

        suspend fun items(url: String): List<FeedItem> {
            synchronized(cache) { cache[url]?.takeIf { now() - it.at in 0 until FRESH_MS } }?.let { return it.items }
            val fresh = Cached(now(), parse(decode(get(url))))
            synchronized(cache) {
                cache.remove(url)
                cache[url] = fresh
                var chars = cache.values.sumOf { it.chars }
                val old = cache.entries.iterator()
                while (cache.size > 1 && (cache.size > CACHE_FEEDS || chars > CACHE_CHARS)) {
                    chars -= old.next().value.chars
                    old.remove()
                }
            }
            return fresh.items
        }

        /** Lit les sources, 12 à la fois, et donne les résultats classés au fur et à mesure. */
        suspend fun search(query: Query, feeds: List<FeedSource>, onProgress: suspend (NewsProgress) -> Unit) = withContext(Dispatchers.IO) {
            coroutineScope {
                val answers = Channel<Pair<FeedSource, List<NewsHit>?>>(Channel.UNLIMITED)
                val slots = Semaphore(PARALLEL)
                for (f in feeds) launch {
                    slots.withPermit {
                        val hits = try {
                            match(items(f.url), f.name.ifBlank { f.url }, query)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {        // flux fermé, abîmé ou injoignable : les autres continuent
                            null
                        }
                        answers.send(f to hits)
                    }
                }
                val found = HashMap<FeedSource, List<NewsHit>>()
                val bad = ArrayList<String>()
                var done = 0
                while (done < feeds.size) {
                    var answer: Pair<FeedSource, List<NewsHit>?>? = answers.receive()
                    while (answer != null) {
                        done++
                        val hits = answer.second
                        if (hits == null) bad.add(answer.first.name.ifBlank { answer.first.url }) else found[answer.first] = hits
                        answer = answers.tryReceive().getOrNull()
                    }
                    onProgress(NewsProgress(done, order(feeds.flatMap { found[it].orEmpty() }), bad.sorted()))
                    if (done < feeds.size) delay(200)       // l'écran n'est pas redessiné à chaque flux
                }
            }
        }
    }

    /** Recherche plus large, ouverte seulement si l'utilisateur touche le lien. */
    fun pressUrl(query: String): String =
        "https://proappli.com/websearch.php?type=actualite&lang=fr&format=html&q=" + URLEncoder.encode(query.trim(), "UTF-8").replace("+", "%20")

    // ---- choix gardés (news_search.json, même format que sur ordinateur) ----

    private fun readJson(file: File): JSONObject = try {
        JSONObject(file.readText(Charsets.UTF_8))
    } catch (_: Exception) {
        JSONObject()
    }

    fun loadChoices(file: File): NewsChoices {
        val o = readJson(file)
        fun urls(key: String): Set<String> {
            val a = o.optJSONArray(key) ?: return emptySet()
            return (0 until a.length()).mapNotNull { a.optString(it).takeIf(String::isNotBlank) }.toCollection(LinkedHashSet())
        }
        return NewsChoices(urls("off"), urls("on"))
    }

    /** Les autres réglages du fichier (ai, deeper…) sont conservés. */
    fun saveChoices(file: File, c: NewsChoices) {
        val o = readJson(file).put("off", JSONArray(c.off.toList())).put("on", JSONArray(c.on.toList()))
        if (!o.has("ai")) o.put("ai", false)
        if (!o.has("deeper")) o.put("deeper", false)
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, "news_search.tmp")
        tmp.writeText(o.toString(1), Charsets.UTF_8)
        if (!tmp.renameTo(file)) throw IOException("choix non enregistrés")
    }
}
