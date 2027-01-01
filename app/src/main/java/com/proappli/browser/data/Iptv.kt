package com.proappli.browser.data

import org.json.JSONArray
import org.json.JSONObject
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.StringReader
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.security.MessageDigest
import java.text.Normalizer
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipInputStream
import javax.xml.parsers.SAXParserFactory

class TvException(message: String) : Exception(message)

/** Émission : début et fin en secondes. */
data class TvShow(val start: Long, val end: Long, val title: String, val genre: String)

data class TvEntry(val name: String, val id: String, val group: String, val logo: String, val url: String, val geo: Boolean, val feed: String = "")

data class TvChannel(
    val key: String, val name: String, val id: String, val logo: String, val group: String,
    val urls: List<String>, val geo: Boolean, val shows: List<TvShow> = emptyList(),
)

data class TvSource(val code: String, val label: String, val section: String)

/** Télévision en direct (pb://tv) : mêmes sources et même tv.json que core/iptv.py (bureau). */
object Iptv {
    const val AGENT = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36"
    private const val ORG = "https://iptv-org.github.io/iptv/"
    private const val COUNTRIES = "https://iptv-org.github.io/api/countries.json"
    /** Pays proposés : Europe, États-Unis, Israël et Philippines. */
    val SHOWN = ("AL AD AT BA BE BG BY CH CY CZ DE DK EE ES FI FR GR HR HU IE IS IT LI LT LU LV MC MD ME MK MT NL NO PL PT RO RS RU SE SI SK SM UA UK VA XK IL PH US").split(' ').toSet()
    private const val EXTRA_FR = "https://tvradiozap.eu/index.php/d/tvrztv.m3u"
    private const val GUIDE_FR = "https://xmltvfr.fr/xmltv/xmltv_tnt.zip"
    private val PAID = setOf("CanalPlus.fr", "CanalPlusSport.fr", "CanalPlusCinema.fr", "PlanetePlus.fr", "ParisPremiere.fr")
    const val KEEP = 6 * 3600L
    private const val MAX_LIST = 25_000_000

    /** code -> (libellé, section, adresse). */
    val PACKS: Map<String, Triple<String, String, String>> = linkedMapOf<String, Triple<String, String, String>>().apply {
        listOf("fra" to "Français", "eng" to "Anglais", "spa" to "Espagnol", "ita" to "Italien", "heb" to "Hébreu", "fil" to "Filipino")
            .forEach { (c, n) -> put("w:$c", Triple(n, "Langues", "${ORG}languages/$c.m3u")) }
        listOf("news" to "Actualités", "documentary" to "Documentaires", "movies" to "Films", "series" to "Séries", "kids" to "Enfants (kids)", "sports" to "Sport")
            .forEach { (c, n) -> put("w:$c", Triple(n, "Thèmes", "${ORG}categories/$c.m3u")) }
        put("w:free", Triple("Sélection Free-TV", "Monde", "https://raw.githubusercontent.com/Free-TV/IPTV/master/playlist.m3u8"))
        put("w:all", Triple("Toutes les chaînes de ces pays", "Monde", "${ORG}index.m3u"))
    }

    private val MARKS = Regex("\\p{M}+")
    private val BRACKETS = Regex("\\(.*?\\)|\\[.*?]")
    private val SUFFIX = Regex("\\b(hd|fhd|uhd|sd|4k|fr|france tv|tv)$")
    private val OTHER = Regex("[^a-z0-9]")
    private val TAGS = Regex("\\s*(\\[[^]]*]|\\(\\d{3,4}[pi]\\))")
    private val WEB = Regex("https?://[^\\s/].*", RegexOption.IGNORE_CASE)
    private val NUMBERS = Regex("[0-9.]+")

    fun plain(t: String): String = Normalizer.normalize(t.lowercase(), Normalizer.Form.NFD).replace(MARKS, "")

    /** « France 2 HD (1080p) » -> « france2 ». */
    fun keyOf(name: String): String =
        plain(name).replace(BRACKETS, "").trim().replace(SUFFIX, "").replace(OTHER, "")

    fun webUrl(url: String) = url.length < 4000 && WEB.matches(url)

    /** Adresse d'Internet : une liste publique ne doit pas faire appeler un appareil de la maison. */
    fun publicUrl(url: String): Boolean {
        if (!webUrl(url)) return false
        val host = hostOf(url).trimEnd('.').lowercase()
        if (host.isEmpty()) return false
        if (host.startsWith("[")) return Regex("\\[[23][0-9a-f]{3}:.*").matches(host)      // IPv6 publiques
        if ('.' !in host || listOf(".local", ".lan", ".home", ".internal").any { host.endsWith(it) }) return false
        if (!NUMBERS.matches(host)) return host.substringAfterLast('.').any { it in 'a'..'z' }
        val p = host.split('.').map { it.toIntOrNull() ?: return false }
        if (p.size != 4 || p.any { it > 255 }) return false
        val (a, b) = p
        return !(a == 0 || a == 10 || a == 127 || a >= 224 || (a == 100 && b in 64..127) || (a == 169 && b == 254) ||
            (a == 172 && b in 16..31) || (a == 192 && (b == 168 || b == 0)) || (a == 198 && b in 18..19))
    }

    private fun hostOf(url: String): String = url.substringAfter("://").takeWhile { it != '/' && it != '?' && it != '#' && it != '\\' }
        .substringAfterLast('@').let { if (it.startsWith("[")) it.substringBefore(']') + "]" else it.substringBefore(':') }

    private val ATTR = Regex("([\\w-]+)=\"([^\"]*)\"")

    /** Chaînes d'un fichier M3U. Les flux qui exigent un réglage spécial du lecteur sont laissés de côté. */
    fun parseM3u(text: String, trusted: Boolean = false): List<TvEntry> {
        val out = ArrayList<TvEntry>()
        var info: String? = null
        var special = false
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (line.startsWith("#EXTINF")) {
                info = line
                special = "http-user-agent" in line || "http-referrer" in line
            } else if (line.startsWith("#EXTVLCOPT") || line.startsWith("#KODIPROP")) {
                special = true
            } else if (line.isNotEmpty() && !line.startsWith("#") && info != null) {
                val attr = ATTR.findAll(info).associate { it.groupValues[1] to it.groupValues[2] }
                val label = ATTR.replace(info, "").substringAfter(',', "").trim().ifEmpty { attr["tvg-name"] ?: "" }
                val name = label.replace(TAGS, "").trim()
                val logo = attr["tvg-logo"] ?: ""
                if (name.isNotEmpty() && !special && (if (trusted) webUrl(line) else publicUrl(line))) {
                    out.add(
                        TvEntry(
                            name.take(120), (attr["tvg-id"] ?: "").substringBefore('@'), (attr["group-title"] ?: "").take(60),
                            if (publicUrl(logo)) logo else "", line, "geo-blocked" in label.lowercase(), attr["tvg-id"] ?: "",
                        )
                    )
                }
                info = null
            }
        }
        return out
    }

    /** Langue d'Europe, hébreu, langue des Philippines, ou langue inconnue. */
    fun spoken(e: TvEntry) = e.id.lowercase() !in IPTV_HIDDEN && e.feed.lowercase() !in IPTV_HIDDEN

    /** Chaîne d'un pays proposé, d'après son identifiant (« Arte.fr »), et d'une langue principale. Sans pays connu : non. */
    fun shown(e: TvEntry) = '.' in e.id && e.id.substringAfterLast('.').uppercase() in SHOWN && spoken(e) &&
        e.id.lowercase() !in IPTV_MINOR && e.feed.lowercase() !in IPTV_MINOR

    /** Lien à clé temporaire ou serveur de particulier : essayé en dernier. */
    private fun weak(url: String): Boolean {
        val h = hostOf(url)
        return NUMBERS.matches(h) || h.endsWith("githubusercontent.com") || "pages-perso" in h
    }

    fun channel(name: String, id: String, logo: String, group: String, urls: List<String>, geo: Boolean, shows: List<TvShow> = emptyList()): TvChannel {
        val seed = id.lowercase().ifEmpty { name + "|" + (urls.firstOrNull() ?: "") }
        return TvChannel(sha(seed).take(12), name, id, logo, group, urls, geo, shows)
    }

    fun sha(s: String) = MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

    /** Une fiche par chaîne, avec tous ses flux, les plus sûrs d'abord. */
    fun merge(entries: List<TvEntry>): List<TvChannel> =
        entries.groupBy { e -> e.id.lowercase().ifEmpty { keyOf(e.name).ifEmpty { e.url } } }.values.map { g ->
            val f = g.first()
            channel(f.name, f.id, g.firstOrNull { it.logo.isNotEmpty() }?.logo ?: "", f.group, g.map { it.url }.distinct().sortedBy { weak(it) }, f.geo)
        }

    /** Chaînes dont le nom, le thème ou une émission contient tous les mots, sans tenir compte des accents. */
    fun search(chans: List<TvChannel>, words: String): List<TvChannel> {
        val want = plain(words).split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (want.isEmpty()) return chans
        return chans.filter { c ->
            val t = plain(c.name + " " + c.group + " " + c.shows.joinToString(" ") { it.title })
            want.all { it in t }
        }
    }

    /** (émission en cours, émission suivante). */
    fun at(shows: List<TvShow>, moment: Long): Pair<TvShow?, TvShow?> {
        val i = shows.indexOfFirst { it.end > moment }
        if (i < 0) return null to null
        return if (shows[i].start <= moment) shows[i] to shows.getOrNull(i + 1) else null to shows[i]
    }

    /** La première émission d'au moins 40 minutes entre 20 h 45 et 22 h, sinon celle de 21 h 05. */
    fun tonight(shows: List<TvShow>, now: ZonedDateTime = ZonedDateTime.now(ZoneId.systemDefault())): Pair<TvShow?, TvShow?> {
        val d = if (now.hour < 4) now.minusDays(1) else now
        val a = d.withHour(20).withMinute(45).withSecond(0).toEpochSecond()
        val b = d.withHour(22).withMinute(0).withSecond(0).toEpochSecond()
        val i = shows.indexOfFirst { it.start in a..b && it.end - it.start >= 2400 }
        return if (i >= 0) shows[i] to shows.getOrNull(i + 1) else at(shows, d.withHour(21).withMinute(5).withSecond(0).toEpochSecond())
    }

    data class GuideChannel(val id: String, var name: String, var logo: String, val shows: MutableList<TvShow> = ArrayList())

    /** Programme XMLTV des 36 heures à venir. */
    fun readGuide(input: InputStream, now: Long = System.currentTimeMillis() / 1000): Map<String, GuideChannel> {
        val out = LinkedHashMap<String, GuideChannel>()
        val handler = object : DefaultHandler() {
            val text = StringBuilder()
            var cur: GuideChannel? = null
            var a = 0L
            var b = 0L
            var title = ""
            var genre = ""

            override fun resolveEntity(publicId: String?, systemId: String?) = InputSource(StringReader(""))      // jamais de fichier extérieur

            /** « 20261225193000 +0100 » en secondes ; sans réglage de date, trop lent sur un petit téléphone. */
            fun stamp(s: String?): Long {
                val t = (s ?: "").trim()
                if (t.length < 14) return 0
                fun n(i: Int, l: Int) = t.substring(i, i + l).toInt()
                return try {
                    val z = t.substring(14).trim()
                    val shift = if (z.length == 5) (z.substring(1, 3).toInt() * 3600 + z.substring(3, 5).toInt() * 60) * (if (z[0] == '-') -1 else 1) else 0
                    LocalDate.of(n(0, 4), n(4, 2), n(6, 2)).toEpochDay() * 86400 + n(8, 2) * 3600 + n(10, 2) * 60 + n(12, 2) - shift
                } catch (_: Exception) {
                    0
                }
            }

            override fun startElement(uri: String?, local: String?, q: String, at: Attributes) {
                text.setLength(0)
                when (q) {
                    "channel" -> cur = GuideChannel(at.getValue("id") ?: "", "", "").also { out[it.id] = it }
                    "icon" -> cur?.let { c -> if (title.isEmpty() && a == 0L && c.logo.isEmpty()) c.logo = (at.getValue("src") ?: "").takeIf { publicUrl(it) } ?: "" }
                    "programme" -> {
                        a = stamp(at.getValue("start"))
                        b = stamp(at.getValue("stop"))
                        cur = if (b > now - 3600 && a < now + 36 * 3600) out[at.getValue("channel") ?: ""] else null
                        title = ""
                        genre = ""
                    }
                }
            }

            override fun characters(ch: CharArray, start: Int, length: Int) {
                if (cur != null && text.length < 2000) text.append(ch, start, length)
            }

            override fun endElement(uri: String?, local: String?, q: String) {
                val t = text.toString().trim()
                when (q) {
                    "display-name" -> cur?.let { if (it.name.isEmpty()) it.name = t }
                    "title" -> if (title.isEmpty()) title = t.take(200)
                    "category" -> if (genre.isEmpty()) genre = t.take(60)
                    "channel" -> { cur?.let { if (it.name.isEmpty()) it.name = it.id }; cur = null }
                    "programme" -> {
                        cur?.shows?.add(TvShow(a, b, title, genre))
                        cur = null
                        a = 0
                        title = ""
                    }
                }
            }
        }
        SAXParserFactory.newInstance().newSAXParser().parse(input, handler)
        out.values.forEach { c -> c.shows.sortBy { it.start } }
        return out
    }

    // ---- réseau ----

    /** Suit les redirections, y compris entre http et https, ce que HttpURLConnection ne fait pas seul. */
    fun connect(url: String, timeout: Int): HttpURLConnection {
        var u = url
        repeat(8) {
            if (!webUrl(u)) throw IOException(t("adresse refusée"))
            val c = URL(u).openConnection() as HttpURLConnection
            c.connectTimeout = timeout
            c.readTimeout = timeout
            c.instanceFollowRedirects = false
            c.setRequestProperty("User-Agent", AGENT)
            val code = c.responseCode
            if (code in 300..399) {
                val next = c.getHeaderField("Location") ?: throw IOException(t("redirection vide"))
                u = URL(URL(u), next).toString()
                c.disconnect()
            } else {
                if (code !in 200..299) { c.disconnect(); throw IOException(t("réponse {0}", code)) }
                return c
            }
        }
        throw IOException(t("trop de redirections"))
    }

    fun read(c: HttpURLConnection, max: Int, cut: Boolean): ByteArray = try {
        c.inputStream.use { s ->
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(16384)
            while (out.size() < max) {
                val n = s.read(buf, 0, minOf(buf.size, max - out.size()))
                if (n < 0) return@use out.toByteArray()
                out.write(buf, 0, n)
            }
            if (!cut && s.read() >= 0) throw TvException(t("Cette liste est trop grosse."))
            out.toByteArray()
        }
    } finally {
        c.disconnect()
    }

    /** Suit la playlist jusqu'à un morceau de vidéo et vérifie qu'il arrive. */
    fun alive(start: String): Boolean {
        var url = start
        try {
            repeat(4) {
                val c = connect(url, 8000)
                url = c.url.toString()
                val kind = (c.contentType ?: "").lowercase()
                val data = read(c, 65536, true)
                val text = data.toString(Charsets.UTF_8)
                if ("#EXTM3U" !in text.take(200)) return kind.startsWith("video/") || (data.size > 188 && data[0] == 'G'.code.toByte() && data[188] == 'G'.code.toByte())
                val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }
                if (lines.isEmpty() || ("#EXT-X-KEY" in text && "METHOD=SAMPLE-AES" in text)) return false
                if ("#EXT-X-STREAM-INF" in text) {
                    url = URL(URL(url), lines[0]).toString()
                } else {
                    return read(connect(URL(URL(url), lines.last()).toString(), 10000), 20000, true).size > 10000
                }
            }
        } catch (_: Exception) {        // réseau, adresse ou réponse invalide : flux inutilisable
        }
        return false
    }

    /** Listes, vérifications et choix de l'utilisateur. À appeler hors du fil principal, sauf les lectures simples. */
    class Store(profile: File) {
        private val cache = File(profile, "tv")
        private val path = File(profile, "tv.json")
        private val checkedFile = File(cache, "verifies.json")
        val checked = ConcurrentHashMap<String, Pair<Long, Boolean>>()
        var country = "FR"
        val mine = ArrayList<Pair<String, String>>()                    // (nom, adresse)
        val lists = ArrayList<Triple<String, String, String>>()         // (identifiant, nom, adresse)
        val favs = ArrayList<TvChannel>()

        fun load() {
            mine.clear(); lists.clear(); favs.clear()
            val o = try { JSONObject(path.readText()) } catch (_: Exception) { JSONObject() }
            country = o.optString("country", "FR").takeIf { it in SHOWN } ?: "FR"
            each(o, "mine") { if (webUrl(it.optString("url"))) mine.add(it.optString("name") to it.optString("url")) }
            each(o, "lists") { if (webUrl(it.optString("url"))) lists.add(Triple(it.optString("id"), it.optString("name"), it.optString("url"))) }
            each(o, "favs") { c ->
                val u = c.optJSONArray("urls") ?: JSONArray()
                val urls = (0 until u.length()).map { u.optString(it) }.filter { webUrl(it) }
                if (c.optString("name").isNotEmpty()) favs.add(TvChannel(c.optString("key"), c.optString("name"), c.optString("id"), c.optString("logo"), c.optString("group"), urls, c.optBoolean("geo")))
            }
            try {
                val v = JSONObject(checkedFile.readText())
                v.keys().forEach { k -> v.optJSONArray(k)?.let { checked[k] = it.optLong(0) to it.optBoolean(1) } }
            } catch (_: Exception) {
            }
        }

        private fun each(o: JSONObject, name: String, f: (JSONObject) -> Unit) {
            val a = o.optJSONArray(name) ?: return
            for (i in 0 until a.length()) a.optJSONObject(i)?.let(f)
        }

        @Synchronized
        fun save() {
            val o = JSONObject().put("country", country)
            o.put("mine", JSONArray().apply { mine.forEach { put(JSONObject().put("name", it.first).put("url", it.second)) } })
            o.put("lists", JSONArray().apply { lists.forEach { put(JSONObject().put("id", it.first).put("name", it.second).put("url", it.third)) } })
            o.put("favs", JSONArray().apply {
                favs.forEach { c ->
                    put(JSONObject().put("key", c.key).put("name", c.name).put("id", c.id).put("logo", c.logo).put("group", c.group)
                        .put("urls", JSONArray(c.urls)).put("geo", c.geo))
                }
            })
            write(path, o.toString(1))
        }

        private fun write(f: File, text: String) {
            f.parentFile?.mkdirs()
            val tmp = File(f.parentFile, f.name + ".tmp")
            tmp.writeText(text)
            if (!tmp.renameTo(f)) throw IOException(t("Écriture impossible"))
        }

        fun saveChecked() {
            val old = now() - KEEP
            val o = JSONObject()
            checked.forEach { (u, v) -> if (v.first > old) o.put(u, JSONArray().put(v.first).put(v.second)) }
            try { write(checkedFile, o.toString()) } catch (_: IOException) { }
        }

        private fun now() = System.currentTimeMillis() / 1000

        private fun fetch(url: String, keep: Long = KEEP): File {
            cache.mkdirs()
            val f = File(cache, sha(url).take(24))
            if (f.exists() && now() - f.lastModified() / 1000 < keep) return f
            try {
                val tmp = File(cache, f.name + ".tmp")
                tmp.writeBytes(read(connect(url, 30000), MAX_LIST, false))
                if (!tmp.renameTo(f)) throw IOException(t("écriture"))
            } catch (e: IOException) {
                if (!f.exists()) throw TvException(t("Liste inaccessible. Vérifiez votre connexion."))      // sinon : l'ancienne copie sert encore
            }
            return f
        }

        fun countries(): List<TvSource> = try {
            val a = JSONArray(fetch(COUNTRIES, 30 * 86400L).readText())
            (0 until a.length()).map { a.getJSONObject(it) }.filter { it.getString("code") in SHOWN }.map {
                val code = it.getString("code")
                val fr = java.util.Locale("", if (code == "UK") "GB" else code).getDisplayCountry(I18n.locale)
                TvSource(code, (it.optString("flag") + " " + if (fr.isEmpty() || fr == code) it.optString("name") else fr).trim(), t("Pays"))
            }.sortedBy { plain(it.label.substringAfter(' ')) }
        } catch (_: Exception) {
            listOf(TvSource("FR", "🇫🇷 France", t("Pays")))
        }

        fun channels(src: String): List<TvChannel> = when {
            src == "mine" -> mine.map { channel(it.first, "", "", "", listOf(it.second), false) }
            src == "favs" -> favs.toList()
            src.startsWith("l:") -> {
                val row = lists.firstOrNull { it.first == src.drop(2) } ?: throw TvException(t("Liste inconnue."))
                merge(parseM3u(fetch(row.third).readText(), true))
            }
            src.startsWith("w:") -> merge(parseM3u(fetch((PACKS[src] ?: throw TvException(t("Liste inconnue."))).third).readText()).filter { shown(it) })
            src == "FR" -> france()
            Regex("[A-Z]{2}").matches(src) -> merge(parseM3u(fetch("${ORG}countries/${src.lowercase()}.m3u").readText()).filter { spoken(it) })
            else -> throw TvException(t("Pays inconnu."))
        }

        private fun france(): List<TvChannel> {
            val entries = parseM3u(fetch("${ORG}countries/fr.m3u").readText()).filter { spoken(it) }
            val guide = try {
                ZipInputStream(fetch(GUIDE_FR).inputStream().buffered()).use { z ->
                    generateSequence { z.nextEntry }.firstOrNull { it.name.endsWith(".xml") }
                    readGuide(z)
                }
            } catch (_: Exception) {
                emptyMap()
            }
            val extra = try { parseM3u(fetch(EXTRA_FR).readText()) } catch (_: Exception) { emptyList() }
            return withGuide(entries, extra, guide)
        }

        fun state(c: TvChannel): Boolean? {
            var unknown = false
            for (u in c.urls) {
                val v = checked[u]
                if (v == null || now() - v.first > KEEP) unknown = true else if (v.second) return true
            }
            return if (unknown) null else false
        }

        /** Flux à essayer, les vérifiés d'abord, sans ceux qui viennent d'échouer. */
        fun best(c: TvChannel): List<String> {
            val good = c.urls.filter { checked[it]?.second == true }
            return good + c.urls.filter { it !in good && (checked[it].let { v -> v == null || now() - v.first > KEEP }) }
        }

        fun mark(url: String, ok: Boolean) { checked[url] = now() to ok }

        fun check(c: TvChannel): Boolean {
            for (u in c.urls.take(6)) {
                val v = checked[u]
                val ok = if (v == null || now() - v.first > KEEP) alive(u).also { mark(u, it) } else v.second
                if (ok) return true
            }
            return false
        }

        /** Ajoute une chaîne ou une liste entière : (où la voir, nombre de chaînes). */
        fun add(name0: String, url0: String): Pair<String, Int> {
            val url = url0.trim()
            val name = name0.replace(Regex("\\s+"), " ").trim().take(80)
            if (!webUrl(url)) throw TvException(t("L’adresse doit commencer par http:// ou https://."))
            val (data, kind) = try {
                val c = connect(url, 20000)
                val k = (c.contentType ?: "").lowercase()
                read(c, 300_000, true) to k
            } catch (e: Exception) {
                throw TvException(t("Cette adresse ne répond pas ({0}).", e.message ?: t("erreur")))
            }
            val text = data.toString(Charsets.UTF_8)
            val label = name.ifEmpty { hostOf(url) }
            if ("#EXTINF" in text && "#EXT-X-TARGETDURATION" !in text) {
                val n = merge(parseM3u(text, true)).size
                if (n == 0) throw TvException(t("Cette liste ne contient aucune chaîne lisible."))
                val id = sha(url).take(10)
                lists.removeAll { it.first == id }
                lists.add(Triple(id, label, url))
                save()
                return "l:$id" to n
            }
            if ("#EXTM3U" !in text.take(200) && !kind.startsWith("video/") && data.firstOrNull() != 'G'.code.toByte()) {
                throw TvException(t("Ce n’est ni un flux de télévision ni une liste M3U."))
            }
            if (mine.none { it.second == url }) { mine.add(label to url); save() }
            return "mine" to 1
        }

        fun toggleFavMemory(c: TvChannel): Boolean {
            val had = favs.removeAll { it.key == c.key }
            if (!had) favs.add(c.copy(shows = emptyList()))
            return !had
        }
    }

    /** Chaînes du programme d'abord (TNT), puis les autres. */
    fun withGuide(entries: List<TvEntry>, extra: List<TvEntry>, guide: Map<String, GuideChannel>): List<TvChannel> {
        val used = HashSet<String>()
        val all = (entries + extra).map { Triple(it, it.id.lowercase(), keyOf(it.name)) }
        val first = guide.values.filter { it.id !in PAID }.map { g ->
            val alias = ALIAS[g.id] ?: emptyList()
            val names = (listOf(g.name, g.id.substringBefore('.')) + alias).map { keyOf(it) }.toSet()
            val ids = (listOf(g.id.lowercase()) + alias.map { keyOf(it) + ".fr" }).toSet()
            val found = all.filter { it.second in ids || it.third in names }.map { it.first }
            val urls = found.map { it.url }.distinct().sortedBy { weak(it) }
            used.addAll(urls)
            channel(g.name, g.id, g.logo.ifEmpty { found.firstOrNull { it.logo.isNotEmpty() }?.logo ?: "" }, "TNT", urls, found.isNotEmpty() && found.all { it.geo }, g.shows)
        }
        return first + merge(entries.filter { it.url !in used })
    }

    private val ALIAS = mapOf(
        "NT1.fr" to listOf("TFX"), "LaChaineParlementaire.fr" to listOf("LCP", "LCP Assemblée nationale"), "Numero23.fr" to listOf("RMC Story"),
        "LEquipe21.fr" to listOf("L'Équipe", "La chaîne L'Équipe"), "FranceInfo.fr" to listOf("franceinfo"), "NOVO19.fr" to listOf("Novo19"),
        "T18.fr" to listOf("T18"), "CStar.fr" to listOf("CStar"), "Cherie25.fr" to listOf("Chérie 25"),
    )
}
