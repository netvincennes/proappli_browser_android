package com.proappli.browser.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.ZipFile

class BookException(message: String) : Exception(message)

/** Un paragraphe de livre ; heading = titre de partie (annoncé comme titre par TalkBack). */
data class BookPara(val text: String, val heading: Boolean = false)

data class BookChapter(val title: String, val paras: List<BookPara>)

data class BookContent(val title: String, val author: String, val lang: String, val chapters: List<BookChapter>)

/** Résultat de recherche. ref : même identifiant que le bureau (gutenberg:…, archive:…, wikisource:…). */
data class BookResult(
    val ref: String,
    val title: String,
    val author: String,
    val lang: String,
    val source: String,
    val page: String,
    val direct: Boolean = false,
    val epubUrl: String = "",
)

/** Livre de la bibliothèque : l'objet JSON du bureau est gardé tel quel (champs inconnus compris). */
class BookItem(val json: JSONObject) {
    val id: String get() = json.optString("id")
    val title: String get() = json.optString("title").ifEmpty { "?" }
    val author: String get() = json.optString("author")
    val lang: String get() = json.optString("lang")
    val source: String get() = json.optString("source")
    val page: String get() = json.optString("page")
    val ref: String get() = json.optString("ref")
    val file: String get() = json.optString("file")
    val favorite: Boolean get() = json.optBoolean("favorite", false)
    val chapters: Int get() = json.optInt("chapters", 1)
    val chapter: Int get() = json.optJSONArray("pos")?.optInt(0, 0) ?: 0
    val para: Int get() = json.optJSONArray("pos")?.optInt(1, 0) ?: 0
}

/** Lecture des EPUB (sans DRM) et des fichiers texte : texte seul, sans script, image ni lien externe. */
object BookReader {
    const val MAX_BOOK = 60 * 1024 * 1024
    private const val MAX_PART = 8 * 1024 * 1024
    private const val MAX_TOTAL = 80L * 1024 * 1024
    private const val TEXT_CHAPTER = 30_000

    private val TAG = Regex("<!--.*?-->|<!\\[CDATA\\[(.*?)\\]\\]>|<(/?)([A-Za-z][\\w:.-]*)([^>\"']*+(?:(?:\"[^\"]*+\"|'[^']*+')[^>\"']*+)*+)>|<[?!][^>]*>", RegexOption.DOT_MATCHES_ALL)
    private val ATTR = Regex("([\\w:.-]+)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)')")
    private val ENTITY = Regex("&(#[xX][0-9a-fA-F]{1,6}|#[0-9]{1,7}|\\w{2,8});")
    private val NAMED = mapOf(
        "amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to "\u00a0", "laquo" to "«", "raquo" to "»",
        "eacute" to "é", "egrave" to "è", "ecirc" to "ê", "euml" to "ë", "agrave" to "à", "acirc" to "â", "ccedil" to "ç", "ocirc" to "ô",
        "ucirc" to "û", "ugrave" to "ù", "icirc" to "î", "iuml" to "ï", "oelig" to "œ", "Eacute" to "É", "Egrave" to "È", "Agrave" to "À",
        "Ccedil" to "Ç", "rsquo" to "’", "lsquo" to "‘", "ldquo" to "“", "rdquo" to "”", "hellip" to "…", "mdash" to "—", "ndash" to "–", "shy" to "",
    )
    private val BLOCK = setOf(
        "p", "div", "li", "blockquote", "h1", "h2", "h3", "h4", "h5", "h6", "tr", "dt", "dd", "section", "article", "pre", "ul", "ol", "table",
        "header", "footer", "figure", "figcaption", "hr", "body", "aside", "nav", "center",
    )
    private val SKIP = setOf("script", "style", "head", "svg", "math", "template", "noscript", "iframe", "object")
    private val VOID = setOf("br", "hr", "img", "input", "meta", "link", "col", "wbr", "area", "source")

    fun unescape(s: String): String = ENTITY.replace(s) { m ->
        val e = m.groupValues[1]
        val code = when {
            e.startsWith("#x") || e.startsWith("#X") -> e.drop(2).toIntOrNull(16)
            e.startsWith("#") -> e.drop(1).toIntOrNull()
            else -> return@replace NAMED[e] ?: m.value
        }
        if (code != null && code in 1..0x10FFFF && code !in 0xD800..0xDFFF) String(Character.toChars(code)) else ""
    }

    private fun attrs(s: String): Map<String, String> =
        ATTR.findAll(s).associate { it.groupValues[1].lowercase() to unescape(it.groupValues[2].ifEmpty { it.groupValues[3] }) }

    /** (nom sans préfixe, attributs, texte jusqu'à la balise suivante) pour les petits fichiers XML de l'EPUB. */
    private fun xmlTags(xml: String): List<Triple<String, Map<String, String>, String>> {
        val found = TAG.findAll(xml).toList()
        return found.mapIndexedNotNull { i, m ->
            if (m.groupValues[3].isEmpty() || m.groupValues[2] == "/") return@mapIndexedNotNull null
            val end = found.getOrNull(i + 1)?.range?.first ?: xml.length
            Triple(m.groupValues[3].substringAfter(':').lowercase(), attrs(m.groupValues[4]), unescape(xml.substring(m.range.last + 1, end)).trim())
        }
    }

    /** XHTML → paragraphes. Les mentions légales de Gutenberg (pg-header, pg-footer) sont sautées, comme sur le bureau. */
    fun htmlToParas(html: String): List<BookPara> {
        val out = ArrayList<BookPara>()
        val buf = StringBuilder()
        var heading = false
        var skipTag = ""
        var skipDepth = 0
        fun flush() {
            val t = buf.toString().replace(Regex("[ \\t\\r\\u000B]+"), " ").replace(Regex(" ?\\n ?"), "\n").trim()
            buf.setLength(0)
            if (t.isNotEmpty()) out.add(BookPara(t, heading))
        }
        fun text(raw: String) {
            if (skipDepth == 0) buf.append(unescape(raw).replace(Regex("\\s+"), " "))
        }
        var last = 0
        for (m in TAG.findAll(html)) {
            text(html.substring(last, m.range.first))
            last = m.range.last + 1
            val name = m.groupValues[3].substringAfter(':').lowercase()
            if (name.isEmpty()) {
                if (m.value.startsWith("<![CDATA[")) text(m.groupValues[1])
                continue
            }
            val closing = m.groupValues[2] == "/"
            val single = m.groupValues[4].trimEnd().endsWith("/") || name in VOID
            if (skipDepth > 0) {
                if (name == skipTag && !single) skipDepth += if (closing) -1 else 1
                continue
            }
            if (!closing && !single) {
                val id = attrs(m.groupValues[4])["id"] ?: ""
                if (name in SKIP || id == "pg-header" || id == "pg-footer") {
                    flush()
                    skipTag = name
                    skipDepth = 1
                    continue
                }
            }
            if (name == "br") buf.append('\n')
            if (name in BLOCK) {
                flush()
                heading = !closing && name.length == 2 && name[0] == 'h' && name[1].isDigit()
            }
        }
        text(html.substring(last))
        flush()
        return out
    }

    fun decode(data: ByteArray): String {
        if (data.size >= 2 && ((data[0] == 0xFF.toByte() && data[1] == 0xFE.toByte()) || (data[0] == 0xFE.toByte() && data[1] == 0xFF.toByte()))) {
            return String(data, Charsets.UTF_16)
        }
        val s = try {
            Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(data)).toString()
        } catch (_: java.nio.charset.CharacterCodingException) {
            String(data, charset("windows-1252"))
        }
        return s.removePrefix("\uFEFF")
    }

    fun readLimited(input: InputStream, limit: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val b = ByteArray(16384)
        while (true) {
            val n = input.read(b)
            if (n < 0) return out.toByteArray()
            if (out.size() + n > limit) throw BookException(t("Fichier trop gros."))
            out.write(b, 0, n)
        }
    }

    private fun resolve(folder: String, href: String): String {
        val raw = href.substringBefore('#')
        val clean = try {
            URLDecoder.decode(raw.replace("+", "%2B"), "UTF-8")
        } catch (_: IllegalArgumentException) {
            raw
        }
        val parts = ArrayList<String>()
        for (p in (if (clean.startsWith("/")) clean else "$folder/$clean").split('/')) {
            if (p == "..") parts.removeLastOrNullCompat() else if (p.isNotEmpty() && p != ".") parts.add(p)
        }
        return parts.joinToString("/")
    }

    // removeLast() de la JDK 21 n'existe pas sur les anciens Android.
    private fun ArrayList<String>.removeLastOrNullCompat() {
        if (isNotEmpty()) removeAt(size - 1)
    }

    fun isZip(file: File): Boolean = file.length() > 4 && file.inputStream().use { it.read() == 'P'.code && it.read() == 'K'.code }

    fun open(file: File, title: String = ""): BookContent {
        if (file.length() > MAX_BOOK) throw BookException(t("Fichier trop gros."))
        if (isZip(file)) return openEpub(file)
        val text = decode(file.readBytes())
        if (text.count { it == '\u0000' } > 0) throw BookException(t("Ce fichier n’est ni un EPUB ni un texte."))
        return plain(text, title)
    }

    fun plain(raw: String, title: String): BookContent {
        val text = raw.replace("\r\n", "\n").replace('\r', '\n')
        val blocks = text.split(Regex("\\n[ \\t]*\\n")).map { it.trim('\n') }.filter { it.isNotBlank() }
        if (blocks.isEmpty()) throw BookException(t("Ce fichier est vide."))
        val chapters = ArrayList<BookChapter>()
        var cur = ArrayList<BookPara>()
        var size = 0
        for (b in blocks) {
            cur.add(BookPara(b.trim()))
            size += b.length
            if (size > TEXT_CHAPTER) {
                chapters.add(BookChapter("Partie ${chapters.size + 1}", cur))
                cur = ArrayList()
                size = 0
            }
        }
        if (cur.isNotEmpty()) chapters.add(BookChapter("Partie ${chapters.size + 1}", cur))
        return BookContent(title, "", "", chapters)
    }

    private fun openEpub(file: File): BookContent = try {
        ZipFile(file).use { zip ->
            var total = 0L
            fun read(name: String): ByteArray? {
                val e = zip.getEntry(name) ?: return null
                val data = zip.getInputStream(e).use { readLimited(it, MAX_PART) }
                total += data.size
                if (total > MAX_TOTAL) throw BookException(t("Ce livre est trop gros."))
                return data
            }
            read("META-INF/encryption.xml")?.let { enc ->
                for ((name, a, _) in xmlTags(decode(enc))) {
                    val algo = a["algorithm"] ?: ""
                    if (name == "encryptionmethod" && "embedding" !in algo && "font" !in algo.lowercase() && "/RC" !in algo) {
                        throw BookException(t("Ce livre est protégé par un verrou numérique (DRM) : il ne peut pas être lu ici."))
                    }
                }
            }
            val opfPath = xmlTags(decode(read("META-INF/container.xml") ?: throw BookException(t("Ce fichier n’est pas un livre EPUB."))))
                .firstOrNull { it.first == "rootfile" }?.second?.get("full-path") ?: throw BookException(t("EPUB abîmé."))
            val opf = xmlTags(decode(read(opfPath) ?: throw BookException(t("EPUB abîmé."))))
            val folder = opfPath.substringBeforeLast('/', "")
            fun meta(n: String) = opf.firstOrNull { it.first == n && it.third.isNotEmpty() }?.third?.replace(Regex("\\s+"), " ") ?: ""
            val items = opf.filter { it.first == "item" }.associate { (it.second["id"] ?: "") to it.second }
            val chapters = ArrayList<BookChapter>()
            var small = ArrayList<BookPara>()
            for ((_, a, _) in opf.filter { it.first == "itemref" && it.second["linear"] != "no" }) {
                val it = items[a["idref"] ?: ""] ?: continue
                if ("html" !in (it["media-type"] ?: "") || (it["properties"] ?: "").split(' ').contains("nav")) continue
                val paras = htmlToParas(decode(read(resolve(folder, it["href"] ?: "")) ?: continue))
                if (paras.isEmpty()) continue
                // Livres scannés : une page par fichier. On regroupe les petites pages.
                small.addAll(paras)
                if (small.sumOf { p -> p.text.length } < 1500 && paras.none { p -> p.heading }) continue
                chapters.add(chapter(small, chapters.size))
                small = ArrayList()
            }
            if (small.isNotEmpty()) chapters.add(chapter(small, chapters.size))
            if (chapters.isEmpty()) throw BookException(t("Ce livre ne contient pas de texte lisible."))
            BookContent(meta("title"), meta("creator"), meta("language").take(2).lowercase(), chapters)
        }
    } catch (e: java.util.zip.ZipException) {
        throw BookException(t("Ce fichier EPUB est abîmé."))
    }

    private fun chapter(paras: List<BookPara>, n: Int): BookChapter {
        val t = paras.firstOrNull { it.heading }?.text ?: paras.first().text
        return BookChapter("${n + 1}. " + t.replace('\n', ' ').take(70), paras)
    }
}

/** profiles/default/books/library.json et un fichier par livre : même format que le bureau. */
class BooksStore(private val dir: File) {
    private val path = File(dir, "library.json")
    private var root = JSONObject()
    val items = ArrayList<BookItem>()

    fun load() {
        items.clear()
        root = JSONObject()
        if (!path.exists()) return
        try {
            root = JSONObject(path.readText(Charsets.UTF_8))
        } catch (_: Exception) {      // fichier abîmé : gardé de côté, jamais écrasé
            path.renameTo(File(dir, "library.abime-${System.currentTimeMillis() / 1000}.json"))
            return
        }
        val arr = root.optJSONArray("items") ?: return
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (ID.matches(o.optString("id"))) items.add(BookItem(o))
        }
    }

    @Synchronized
    fun snapshot(): List<BookItem> = items.toList()

    @Synchronized
    fun save() {
        dir.mkdirs()
        val arr = JSONArray()
        items.forEach { arr.put(it.json) }
        root.put("schema_version", 1).put("items", arr)
        if (!root.has("folders")) root.put("folders", JSONArray())
        if (!root.has("prefs")) root.put("prefs", JSONObject())
        val tmp = File(dir, "library.tmp")
        tmp.writeText(root.toString(1), Charsets.UTF_8)
        if (!tmp.renameTo(path)) throw java.io.IOException(t("Écriture de la bibliothèque impossible"))
    }

    var textSize: Int
        get() = (root.optJSONObject("prefs")?.optInt("size", 20) ?: 20).coerceIn(14, 40)
        set(v) {
            val p = root.optJSONObject("prefs") ?: JSONObject().also { root.put("prefs", it) }
            p.put("size", v.coerceIn(14, 40))
            save()
        }

    fun file(it: BookItem): File? = if (FILE.matches(it.file)) File(dir, it.file) else null

    fun findRef(ref: String): BookItem? = if (ref.isEmpty()) null else items.firstOrNull { it.ref == ref }

    @Synchronized
    fun addFile(data: ByteArray, name: String, info: BookResult? = null): BookItem {
        dir.mkdirs()
        val tmp = File(dir, "ajout-${UUID.randomUUID()}.tmp")
        try {
            tmp.writeBytes(data)
            val book = BookReader.open(tmp, name)
            val sha = MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }
            items.firstOrNull { it.json.optString("sha256") == sha && it.file.isNotEmpty() }?.let { return it }
            val item = findRef(info?.ref ?: "") ?: newItem().also { items.add(it) }
            val stored = item.id + if (BookReader.isZip(tmp)) ".epub" else ".txt"
            if (!tmp.renameTo(File(dir, stored))) throw java.io.IOException(t("Enregistrement du livre impossible"))
            item.json.put("file", stored).put("sha256", sha).put("size", data.size).put("chapters", book.chapters.size)
                .put("title", book.title.ifEmpty { info?.title ?: name }).put("author", book.author.ifEmpty { info?.author ?: "" })
                .put("lang", book.lang.ifEmpty { info?.lang ?: "" })
            if (info != null) item.json.put("ref", info.ref).put("source", info.source).put("page", info.page)
            save()
            return item
        } finally {
            tmp.delete()
        }
    }

    @Synchronized
    fun toggleFavorite(info: BookResult) {
        val old = findRef(info.ref)
        if (old == null) {
            val n = newItem()
            n.json.put("title", info.title).put("author", info.author).put("lang", info.lang).put("ref", info.ref)
                .put("source", info.source).put("page", info.page).put("file", "").put("favorite", true)
            items.add(n)
            save()
        } else {
            toggleFavorite(old)
        }
    }

    @Synchronized
    fun toggleFavorite(it: BookItem) {
        it.json.put("favorite", !it.favorite)
        if (!it.favorite && it.file.isEmpty()) items.remove(it)      // ni favori ni fichier : plus rien à garder
        save()
    }

    @Synchronized
    fun setPos(it: BookItem, chapter: Int, para: Int) {
        it.json.put("pos", JSONArray().put(chapter).put(para))
        save()
    }

    @Synchronized
    fun remove(it: BookItem) {
        val f = file(it)
        items.remove(it)
        save()
        f?.delete()
    }

    // ---- copie visible dans proappli/monapp/books ----

    /** Oublie l'ancien dossier : tous les livres seront recopiés dans le nouveau. */
    @Synchronized
    fun forgetPaths() {
        items.forEach { it.json.remove("path") }
        save()
    }

    /**
     * Livres d'ici et fichiers du dossier mis en accord. Un fichier effacé à la main retire le livre ;
     * un dossier injoignable (null) ne change rien. Renvoie vrai si la liste a changé.
     */
    fun sync(folder: UserFolder): Boolean {
        val files = folder.books() ?: return false
        var changed = false
        val there = files.map { it.path }.toSet()
        for (it in snapshot()) {
            val p = it.json.optString("path")
            if (p.isNotEmpty() && p !in there) {
                remove(it)
                changed = true
            }
        }
        val mine = snapshot().map { it.json.optString("path") }.toSet()
        for (f in files) {
            if (f.path in mine || f.path in refused) continue
            val data = if (f.size > BookReader.MAX_BOOK) null else folder.tree.read(f.path, BookReader.MAX_BOOK)
            try {
                val item = addFile(data ?: throw BookException(t("illisible")), f.name.substringBeforeLast('.'))
                if (item.json.optString("path").isEmpty()) {
                    item.json.put("path", f.path)
                    save()
                    changed = true
                } else {
                    refused.add(f.path)         // même livre en double dans le dossier
                }
            } catch (_: Exception) {
                refused.add(f.path)
            }
        }
        for (it in snapshot()) {
            val f = file(it) ?: continue
            if (it.json.optString("path").isNotEmpty() || !f.isFile) continue
            val name = folder.addBook(it.title, "." + f.extension, f.readBytes()) ?: continue
            it.json.put("path", "books/$name")
            save()
            changed = true
        }
        return changed
    }

    private val refused = HashSet<String>()

    private fun newItem() = BookItem(
        JSONObject().put("id", UUID.randomUUID().toString().replace("-", "")).put("added", System.currentTimeMillis() / 1000)
            .put("favorite", false).put("folder", "").put("pos", JSONArray().put(0).put(0))
    )

    companion object {
        private val ID = Regex("[0-9a-f]{32}")
        private val FILE = Regex("[0-9a-f]{32}\\.(epub|txt|html)")
    }
}

/** Recherche dans les catalogues libres : mêmes requêtes que core/books.py. */
object BookSearch {
    private const val UA = "Mozilla/5.0 PrivateBrowser"
    val LANGS = linkedMapOf(
        "fr" to Triple("Français", "fre", "French"), "en" to Triple("Anglais", "eng", "English"), "es" to Triple("Espagnol", "spa", "Spanish"),
        "de" to Triple("Allemand", "ger", "German"), "it" to Triple("Italien", "ita", "Italian"), "pt" to Triple("Portugais", "por", "Portuguese"),
    )

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

    fun get(address: String, limit: Int = 8 * 1024 * 1024, headers: Map<String, String> = emptyMap()): ByteArray {
        var url = address
        repeat(6) {
            if (!url.startsWith("https://")) throw BookException(t("Adresse refusée."))
            val c = URL(url).openConnection() as HttpURLConnection
            try {
                c.connectTimeout = 15_000
                c.readTimeout = 45_000
                c.instanceFollowRedirects = false
                c.setRequestProperty("User-Agent", UA)
                if (url == address) headers.forEach { (k, v) -> c.setRequestProperty(k, v) }      // cookies : jamais à un autre site
                val code = c.responseCode
                if (code in 300..399) {
                    // Gutenberg renvoie parfois vers http:// : on reste en https.
                    url = URL(URL(url), c.getHeaderField("Location") ?: throw BookException(t("Réponse invalide."))).toString()
                        .replaceFirst(Regex("^http://"), "https://")
                    return@repeat
                }
                if (code != 200) throw BookException(t("Le site a répondu {0}.", code))
                return c.inputStream.use { BookReader.readLimited(it, limit) }
            } finally {
                c.disconnect()
            }
        }
        throw BookException(t("Trop de redirections."))
    }

    fun parseGutenberg(xml: String, lang: String): List<BookResult> =
        Regex("<entry>(.*?)</entry>", RegexOption.DOT_MATCHES_ALL).findAll(xml).mapNotNull { m ->
            fun tag(n: String) = Regex("<$n[^>]*>(.*?)</$n>", RegexOption.DOT_MATCHES_ALL).find(m.groupValues[1])?.groupValues?.get(1)
                ?.let { BookReader.unescape(it).trim() } ?: ""
            val id = Regex("/ebooks/(\\d+)\\.opds").find(tag("id"))?.groupValues?.get(1) ?: return@mapNotNull null
            BookResult(
                "gutenberg:$id", tag("title").replace(Regex("\\s*\\((French|Spanish|German|Italian|Portuguese)\\)$"), ""), tag("content"),
                lang, t("Projet Gutenberg"), "https://www.gutenberg.org/ebooks/$id", direct = true,
            )
        }.toList()

    private fun flat(v: Any?): String = when (v) {
        null, JSONObject.NULL -> ""
        is JSONArray -> (0 until v.length()).joinToString(", ") { v.optString(it) }
        else -> v.toString()
    }

    fun parseArchive(json: String, lang: String): List<BookResult> {
        val docs = JSONObject(json).getJSONObject("response").getJSONArray("docs")
        return (0 until docs.length()).mapNotNull { i ->
            val d = docs.getJSONObject(i)
            val id = d.optString("identifier")
            if (!Regex("[\\w.-]{1,120}").matches(id)) return@mapNotNull null
            val year = flat(d.opt("year"))
            BookResult(
                "archive:$id", flat(d.opt("title")) + if (year.isEmpty()) "" else " ($year)", flat(d.opt("creator")),
                lang, "Internet Archive", "https://archive.org/details/$id", direct = true,
            )
        }
    }

    fun parseWikisource(json: String, lang: String): List<BookResult> {
        val rows = JSONObject(json).getJSONObject("query").getJSONArray("search")
        return (0 until rows.length()).map { rows.getJSONObject(it).getString("title") }.filter { '/' !in it }.take(10).map { t ->
            val page = enc(t.replace(' ', '_'))
            // Ce service refuse les programmes : le téléchargement passe par un onglet.
            BookResult(
                "wikisource:$lang:$t", t, "", lang, "Wikisource", "https://$lang.wikisource.org/wiki/$page",
                epubUrl = "https://ws-export.wmcloud.org/?format=epub-3&lang=$lang&page=$page",
            )
        }
    }

    fun gutenberg(q: String, lang: String) =
        parseGutenberg(BookReader.decode(get("https://www.gutenberg.org/ebooks/search.opds/?query=" + enc("l.$lang $q"))), lang)

    fun archive(q: String, lang: String): List<BookResult> {
        val words = Regex("[\\p{L}\\p{N}_]+").findAll(q).joinToString(" ") { it.value }
        if (words.isEmpty()) return emptyList()
        // Domaine public ou licence libre seulement : n'importe qui peut déposer un livre récent sur archive.org.
        var query = "(title:($words) OR creator:($words)) AND mediatype:texts AND format:EPUB " +
            "AND -access-restricted-item:true AND (licenseurl:* OR year:[1400 TO 1929])"
        LANGS[lang]?.let { query += " AND language:(${it.second} OR ${it.third})" }
        val fields = listOf("identifier", "title", "creator", "year").joinToString("") { "&fl%5B%5D=$it" }
        return parseArchive(BookReader.decode(get("https://archive.org/advancedsearch.php?q=" + enc(query) + "&rows=15&output=json$fields")), lang)
    }

    fun wikisource(q: String, lang: String) = parseWikisource(
        BookReader.decode(get("https://$lang.wikisource.org/w/api.php?action=query&list=search&srnamespace=0&srlimit=30&format=json&srsearch=" + enc(q))), lang,
    )

    fun download(r: BookResult): ByteArray {
        val id = r.ref.substringAfter(':')
        if (r.ref.startsWith("gutenberg:")) {
            for (form in listOf("epub3.images", "epub.images", "epub.noimages")) {
                try {
                    val data = get("https://www.gutenberg.org/ebooks/${id.toInt()}.$form", BookReader.MAX_BOOK)
                    if (data.size > 2 && data[0] == 'P'.code.toByte() && data[1] == 'K'.code.toByte()) return data
                } catch (_: BookException) {
                }
            }
            throw BookException(t("Pas de version EPUB pour ce livre (c’est peut-être un livre audio)."))
        }
        val d = JSONObject(BookReader.decode(get("https://archive.org/metadata/" + enc(id))))
        val files = d.optJSONArray("files") ?: JSONArray()
        val restricted = d.optJSONObject("metadata")?.optString("access-restricted-item").equals("true", true)
        val name = if (restricted) null else (0 until files.length()).mapNotNull { files.optJSONObject(it) }
            .filter { !it.optString("private").equals("true", true) }.map { it.optString("name") }
            .firstOrNull { n -> n.lowercase().let { it.endsWith(".epub") && "lcp" !in it && "_encrypted" !in it } }
        if (name == null) throw BookException(t("Pas de fichier EPUB libre pour ce livre."))
        return get("https://archive.org/download/${enc(id)}/${enc(name)}", BookReader.MAX_BOOK)
    }

    /** Simples liens de recherche : rien n'est contacté avant de toucher. Aucun lien rémunéré. */
    fun shops(q: String): List<Pair<String, String>> {
        val s = enc(q)
        return listOf(
            "Amazon" to "https://www.amazon.fr/s?i=stripbooks&k=$s",
            "Fnac" to "https://recherche.fnac.com/search/quick.do?category=ZONERECHERCHE&text=$s",
            "Kobo" to "https://www.kobo.com/fr/fr/search?query=$s",
            "Les Libraires" to "https://www.leslibraires.fr/recherche/?q=$s",
            "Gallica (BnF)" to "https://gallica.bnf.fr/services/engine/search/sru?operation=searchRetrieve&exactSearch=false&query=" +
                enc("(gallica all \"" + q.replace('"', ' ') + "\")"),
            "Google Livres" to "https://www.google.com/search?tbm=bks&q=$s",
            "WorldCat" to "https://search.worldcat.org/search?q=$s",
            "ProAppli" to "https://proappli.com/websearch.php?type=livres&q=$s",
        )
    }
}
