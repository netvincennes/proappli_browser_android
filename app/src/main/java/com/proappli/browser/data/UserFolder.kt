package com.proappli.browser.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import org.json.JSONArray
import java.io.IOException
import java.nio.charset.CodingErrorAction
import java.nio.charset.CharacterCodingException
import java.text.Normalizer

data class FileEntry(val name: String, val path: String, val dir: Boolean, val size: Long = 0, val modified: Long = 0)

/** Dossier de fichiers, chemins relatifs avec « / ». Le vrai passe par Android (SafTree), celui des tests par le disque. */
interface FileTree {
    /** null : dossier absent ou injoignable, à ne jamais confondre avec un dossier vide. */
    fun list(path: String): List<FileEntry>?
    fun read(path: String, max: Int): ByteArray?
    /** Début puis fin du fichier : de quoi le reconnaître sans tout lire. */
    fun ends(path: String, head: Int, tail: Int): ByteArray? =
        read(path, 200_000_000)?.let { it.copyOf(minOf(head, it.size)) + it.copyOfRange(maxOf(0, it.size - tail), it.size) }
    /** Comme create, sans garder tout le fichier en mémoire. */
    fun copy(dir: String, name: String, from: java.io.InputStream): String? = create(dir, name, from.readBytes())
    fun mkdir(path: String): Boolean
    /** Crée un nouveau fichier et renvoie son nom réel ; ne remplace jamais un fichier existant. */
    fun create(dir: String, name: String, data: ByteArray): String?
    /** Remplace le contenu d'un fichier. */
    fun replace(path: String, data: ByteArray): Boolean
    fun rename(path: String, name: String): Boolean
    fun delete(path: String): Boolean
}

/** Dossier choisi par l'utilisateur dans Android, le même que Proappli Talk. */
class SafTree(context: Context, private val tree: Uri) : FileTree {
    private val resolver = context.applicationContext.contentResolver
    private val ids = HashMap<String, String>()       // chemin -> identifiant Android

    private fun uri(id: String) = DocumentsContract.buildDocumentUriUsingTree(tree, id)

    private fun children(id: String): List<Pair<String, FileEntry>>? = try {
        resolver.query(
            DocumentsContract.buildChildDocumentsUriUsingTree(tree, id),
            arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED),
            null, null, null,
        )?.use { c ->
            val out = ArrayList<Pair<String, FileEntry>>()
            while (c.moveToNext()) {
                val name = c.getString(1) ?: continue
                out.add(c.getString(0) to FileEntry(name, "", c.getString(2) == Document.MIME_TYPE_DIR, c.getLong(3), c.getLong(4)))
            }
            out
        }
    } catch (_: Exception) {
        null
    }

    /** « monapp » dans le dossier choisi, comme Talk ; reconnaît aussi « monapp » ou le parent de « proappli » choisi directement. */
    fun open(create: Boolean): Boolean {
        val root = try { DocumentsContract.getTreeDocumentId(tree) } catch (_: Exception) { return false }
        val kids = children(root) ?: return false
        fun child(l: List<Pair<String, FileEntry>>, name: String) = l.firstOrNull { it.second.dir && it.second.name.equals(name, true) }?.first
        var app = child(kids, UserFolder.APP)
        if (app == null && root.substringAfterLast('/').substringAfterLast(':') == UserFolder.APP) app = root
        if (app == null) app = child(kids, "proappli")?.let { p -> children(p)?.let { child(it, UserFolder.APP) } }
        if (app == null && create) app = make(root, Document.MIME_TYPE_DIR, UserFolder.APP)
        ids.clear()
        ids[""] = app ?: return false
        return true
    }

    private fun make(parent: String, mime: String, name: String): String? = try {
        DocumentsContract.createDocument(resolver, uri(parent), mime, name)?.let { DocumentsContract.getDocumentId(it) }
    } catch (_: Exception) {
        null
    }

    private fun id(path: String): String? {
        ids[path]?.let { return it }
        val parent = path.substringBeforeLast('/', "")
        if (path.isEmpty()) return null
        list(parent)
        return ids[path]
    }

    fun document(path: String): Uri? = id(path)?.let { uri(it) }

    @Synchronized
    override fun list(path: String): List<FileEntry>? {
        val kids = children(id(path) ?: return null) ?: return null
        val prefix = if (path.isEmpty()) "" else "$path/"
        ids.keys.filter { it.startsWith(prefix) && it.isNotEmpty() && it != path }.forEach { ids.remove(it) }
        return kids.map { (id, e) -> e.copy(path = prefix + e.name).also { ids[it.path] = id } }
    }

    @Synchronized
    override fun read(path: String, max: Int): ByteArray? {
        return try {
            resolver.openInputStream(document(path) ?: return null)?.use { s ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(16384)
                while (true) {
                    val n = s.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    if (out.size() > max) return null
                }
                out.toByteArray()
            }
        } catch (_: Exception) {
            null
        }
    }

    @Synchronized
    override fun mkdir(path: String): Boolean {
        if (path.isEmpty() || id(path) != null) return true
        val parent = path.substringBeforeLast('/', "")
        if (!mkdir(parent)) return false
        ids[path] = make(id(parent) ?: return false, Document.MIME_TYPE_DIR, path.substringAfterLast('/')) ?: return false
        return true
    }

    @Synchronized
    override fun ends(path: String, head: Int, tail: Int): ByteArray? {
        return try {
        resolver.openFileDescriptor(document(path) ?: return null, "r")?.use { d ->
            java.io.FileInputStream(d.fileDescriptor).use { s ->
                val c = s.channel
                fun part(from: Long, n: Int): ByteArray {
                    val b = java.nio.ByteBuffer.allocate(minOf(n.toLong(), c.size() - from).toInt())
                    c.position(from)
                    while (b.hasRemaining() && c.read(b) >= 0) { }
                    return b.array().copyOf(b.position())
                }
                part(0, head) + part(maxOf(0, c.size() - tail), tail)
            }
        }
        } catch (_: Exception) {
            null
        }
    }

    @Synchronized
    override fun create(dir: String, name: String, data: ByteArray): String? = copy(dir, name, data.inputStream())

    @Synchronized
    override fun copy(dir: String, name: String, from: java.io.InputStream): String? {
        if (!mkdir(dir)) return null
        // Type neutre : Android n'ajoute alors pas d'extension au nom demandé.
        val doc = make(id(dir) ?: return null, "application/octet-stream", name) ?: return null
        val real = try {
            resolver.openOutputStream(uri(doc), "w")?.use { from.copyTo(it, 256 * 1024) } ?: throw IOException()
            resolver.query(uri(doc), arrayOf(Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
        } catch (_: Exception) {
            try { DocumentsContract.deleteDocument(resolver, uri(doc)) } catch (_: Exception) { }
            null
        } ?: return null
        ids[if (dir.isEmpty()) real else "$dir/$real"] = doc
        return real
    }

    @Synchronized
    override fun replace(path: String, data: ByteArray): Boolean {
        return try {
            resolver.openOutputStream(document(path) ?: return false, "wt")?.use { it.write(data) } != null
        } catch (_: Exception) {
            false
        }
    }

    @Synchronized
    override fun rename(path: String, name: String): Boolean {
        return try {
            val ok = DocumentsContract.renameDocument(resolver, document(path) ?: return false, name) != null
            ids.keys.filter { it == path || it.startsWith("$path/") }.forEach { ids.remove(it) }
            ok
        } catch (_: Exception) {
            false
        }
    }

    @Synchronized
    override fun delete(path: String): Boolean {
        return try {
            val ok = DocumentsContract.deleteDocument(resolver, document(path) ?: return false)
            ids.keys.filter { it == path || it.startsWith("$path/") }.forEach { ids.remove(it) }
            ok
        } catch (_: Exception) {
            false
        }
    }
}

/** Contenu de proappli/monapp : même rangement et mêmes fichiers que core/userfiles.py et core/bookmarks.py (bureau). */
class UserFolder(val tree: FileTree) {

    fun ensure(): Boolean = DIRS.all { tree.mkdir(it) } && tree.mkdir("bookmarks/$DAILY")

    // ---- marque-pages : un fichier .url par lien ----

    /** Dernier état lu ou écrit ; null tant que le dossier n'a pas été lu. */
    private var known: List<Bookmark>? = null
    /** Adresses que l'utilisateur a sous les yeux : les seules qu'il peut avoir retirées. */
    private var shown: Set<String> = emptySet()

    fun shown(l: List<Bookmark>) {
        shown = l.map { normUrl(it.url) }.toSet()
    }

    /** Fichiers d'un dossier et de ses sous-dossiers ; null : injoignable. */
    fun walk(path: String, depth: Int = 0): List<FileEntry>? {
        val out = ArrayList<FileEntry>()
        for (e in tree.list(path) ?: return null) {
            if (e.name.startsWith(".")) continue
            if (!e.dir) out.add(e) else if (depth < 6) out.addAll(walk(e.path, depth + 1) ?: return null)
            if (out.size > 20000) break
        }
        return out
    }

    /** Lit les marque-pages ; null si le dossier est injoignable. */
    fun loadBookmarks(): List<Bookmark>? {
        val files = walk("bookmarks") ?: return null
        val order = HashMap<String, Int>()
        try {
            tree.read("bookmarks/$ORDER", 4_000_000)?.let { d ->
                val a = JSONArray(d.toString(Charsets.UTF_8))
                for (i in 0 until a.length()) order[a.getString(i)] = i
            }
        } catch (_: Exception) {
        }
        val rows = files.filter { it.name.endsWith(".url", true) }.mapNotNull { e ->
            val b = readUrl(tree.read(e.path, 64 * 1024) ?: return@mapNotNull null, e.name.dropLast(4)) ?: return@mapNotNull null
            val rel = e.path.removePrefix("bookmarks/")
            Triple(order[rel] ?: -1, -e.modified, b.copy(folder = rel.substringBeforeLast('/', ""), path = rel))
        }.sortedWith(compareBy({ it.first }, { it.second }))
        return rows.map { it.third }.distinctBy { normUrl(it.url) }.also { known = it }
    }

    /**
     * Met les fichiers dans l'état voulu. Seuls les liens connus de l'application et retirés par l'utilisateur sont effacés,
     * et jamais un fichier modifié entre-temps (par Talk ou un autre appareil) : il est gardé.
     */
    fun saveBookmarks(wanted: List<Bookmark>): List<Bookmark>? {
        val old = known ?: loadBookmarks() ?: return null
        val byUrl = old.associateBy { normUrl(it.url) }
        val keep = HashSet<String>()
        val out = ArrayList<Bookmark>()
        for (w in wanted.distinctBy { normUrl(it.url) }) {
            if (REFUSED.containsMatchIn(w.url)) continue
            val b = w.copy(url = normUrl(w.url), folder = cleanFolder(w.folder), added_at = w.added_at.ifEmpty { BookmarksStore.nowIso() })
            val o = byUrl[b.url]
            if (o != null && o.title == b.title && o.folder == b.folder) {
                keep.add(o.path)
                out.add(o)
                continue
            }
            val dir = if (b.folder.isEmpty()) "bookmarks" else "bookmarks/${b.folder}"
            val name = freeName(dir, cleanName(b.title, "lien") + ".url")
            val made = tree.create(dir, name, urlFile(b)) ?: return null.also { known = null }
            out.add(b.copy(path = if (b.folder.isEmpty()) made else "${b.folder}/$made"))
        }
        val mine = out.toList()
        val urls = mine.map { it.url }.toSet()
        for (o in old) {
            if (o.path in keep) continue
            val u = normUrl(o.url)
            if (u !in urls && u !in shown) {        // ajouté ailleurs, encore jamais affiché ici : gardé
                out.add(0, o)
                continue
            }
            val now = tree.read("bookmarks/${o.path}", 64 * 1024)?.let { readUrl(it, o.path.substringAfterLast('/').dropLast(4)) } ?: continue
            if (normUrl(now.url) == normUrl(o.url) && now.title == o.title) tree.delete("bookmarks/${o.path}")
        }
        val order = JSONArray(out.map { it.path }).toString(1).toByteArray()
        if (!tree.replace("bookmarks/$ORDER", order)) tree.create("bookmarks", ORDER, order)
        known = out
        shown(mine)
        return out
    }

    /** Premier rangement, ou retour d'un dossier absent : les liens des deux côtés sont gardés. */
    fun mergeBookmarks(mine: List<Bookmark>): List<Bookmark>? {
        val there = loadBookmarks() ?: return null
        val urls = there.map { normUrl(it.url) }.toSet()
        return saveBookmarks(mine.filter { normUrl(it.url) !in urls } + there)
    }

    // ---- livres ----

    fun books(): List<FileEntry>? = walk("books")?.filter { it.name.endsWith(".epub", true) || it.name.endsWith(".txt", true) }

    fun addBook(title: String, extension: String, data: ByteArray): String? =
        tree.create("books", freeName("books", cleanName(title, "livre") + extension), data)

    // ---- projets et fichiers ----

    fun newProject(name: String): String {
        val n = cleanName(name, "")
        if (n.isEmpty()) throw IOException(t("Donnez un nom au projet."))
        val there = tree.list("documents") ?: throw IOException(t("Votre dossier est introuvable."))
        if (there.any { it.name.equals(n, true) }) throw IOException(t("« {0} » existe déjà.", n))
        tree.mkdir("documents/$n")
        tree.create("documents/$n", "projet.md", TEMPLATE.replace("{name}", n).toByteArray()) ?: throw IOException(t("Création impossible."))
        return "documents/$n"
    }

    fun freeName(dir: String, name: String): String {
        val used = tree.list(dir)?.map { it.name.lowercase() }?.toSet() ?: emptySet()
        val stem = name.substringBeforeLast('.', name)
        val ext = name.removePrefix(stem)
        var n = name
        var i = 2
        while (n.lowercase() in used) n = "$stem (${i++})$ext"
        return n
    }

    /** Fichiers dont le nom, ou le texte pour .md et .txt, contient tous les mots. */
    fun search(words: String, cancelled: () -> Boolean): List<FileEntry> {
        val want = Iptv.plain(words).split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (want.isEmpty()) return emptyList()
        return (walk("") ?: return emptyList()).filter { e ->
            if (cancelled()) return emptyList()
            val name = Iptv.plain(Normalizer.normalize(e.path, Normalizer.Form.NFC))
            if (want.all { it in name }) return@filter true
            if (!isText(e.name) || e.size > 1_000_000) return@filter false
            val t = name + " " + Iptv.plain(tree.read(e.path, 1_000_000)?.toString(Charsets.UTF_8) ?: "")
            want.all { it in t }
        }.take(200)
    }

    companion object {
        const val APP = "monapp"
        const val DAILY = "daily"
        const val ORDER = ".ordre.json"
        val DIRS = listOf("documents", "books", "images", "videos", "music", "webpages", "bookmarks", "databases")
        private val RESERVED = Regex("(con|prn|aux|nul|com\\d|lpt\\d)(\\..*)?", RegexOption.IGNORE_CASE)
        private val REFUSED = Regex("^\\s*((javascript|data|vbscript|blob):|pb:/*action)", RegexOption.IGNORE_CASE)
        private const val TEMPLATE = "# {name}\n\n## Description\n\n## Objectifs\n- \n\n## Tâches\n\n### Todo\n- [ ] \n\n### Doing\n- [ ] \n\n### Done\n- [x] \n\n## Notes"

        fun isText(name: String) = name.substringAfterLast('.', "").lowercase() in setOf("md", "txt", "csv", "json", "log")

        fun cleanName(name: String, default: String, limit: Int = 120): String {
            var n = name.replace(Regex("[\\x00-\\x1f\\x7f<>:\"/\\\\|?*]+"), " ").replace(Regex("\\s+"), " ").trim(' ', '.')
            while (n.toByteArray().size > limit) n = n.dropLast(if (n.length > 1 && n.last().isLowSurrogate()) 2 else 1)
            n = n.trim(' ', '.').ifEmpty { default }
            return if (RESERVED.matches(n)) n + "_" else n
        }

        fun cleanFolder(folder: String) = folder.replace('\\', '/').split('/').map { cleanName(it, "") }.filter { it.isNotEmpty() }.joinToString("/")

        /** Adresse sur une ligne, lettres accentuées encodées : même écriture que le bureau, donc pas de doublon. */
        fun normUrl(url: String): String {
            val u = url.replace(Regex("[\\x00-\\x1f\\x7f]+"), "").trim()
            val out = StringBuilder()
            var i = 0
            while (i < u.length) {
                val cp = u.codePointAt(i)
                i += Character.charCount(cp)
                if (cp == 32) out.append("%20") else if (cp < 128) out.append(cp.toChar())
                else String(Character.toChars(cp)).toByteArray().forEach { out.append("%%%02X".format(it)) }
            }
            return out.toString()
        }

        fun urlFile(b: Bookmark): ByteArray {
            fun flat(s: String) = s.replace(Regex("[\\x00-\\x1f\\x7f]+"), " ").trim()
            return ("[InternetShortcut]\r\nURL=${normUrl(b.url)}\r\n\r\n[ProAppli]\r\nTitle=${flat(b.title)}\r\n" +
                "Added=${flat(b.added_at.ifEmpty { BookmarksStore.nowIso() })}\r\n").toByteArray()
        }

        /** Contenu d'un fichier .url, ou null. Les adresses qui lancent du code sont refusées. */
        fun readUrl(data: ByteArray, stem: String): Bookmark? {
            val text = when {
                data.size > 1 && data[0] == 0xFF.toByte() && data[1] == 0xFE.toByte() || data.size > 1 && data[0] == 0xFE.toByte() && data[1] == 0xFF.toByte() -> data.toString(Charsets.UTF_16)
                else -> try {
                    Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).decode(java.nio.ByteBuffer.wrap(data)).toString().removePrefix("\uFEFF")
                } catch (_: CharacterCodingException) {
                    data.toString(charset("windows-1252"))
                }
            }
            var section = ""
            val found = HashMap<String, String>()
            for (raw in text.lineSequence()) {
                val l = raw.trim()
                if (l.startsWith("[") && l.endsWith("]")) section = l.substring(1, l.length - 1).lowercase()
                else if ('=' in l) found.putIfAbsent(section + "/" + l.substringBefore('=').trim().lowercase(), l.substringAfter('=').trim())
            }
            val url = found["internetshortcut/url"] ?: return null
            if (url.isEmpty() || REFUSED.containsMatchIn(url)) return null
            var title = found["proappli/title"] ?: ""
            // Fichier renommé à la main : c'est son nom qui compte.
            if (title.isEmpty() || stem.replace(Regex(" \\(\\d+\\)$"), "") != cleanName(title, "lien")) title = stem
            return Bookmark(title, url, found["proappli/added"] ?: "")
        }
    }
}
