package com.proappli.browser.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.security.MessageDigest

class Picture(val path: String, val key: String, val title: String, val album: String, val tags: List<String>, val text: String, val source: String, val time: Long)

/**
 * Images du dossier : albums (vrais dossiers), étiquettes et descriptions. Même fichier databases/images.json que core/pictures.py (bureau) :
 * étiquettes et descriptions suivent le contenu de l'image, même renommée ou déplacée. cache : empreintes déjà calculées, propres à ce téléphone.
 */
class Pictures(private val folder: UserFolder, private val cache: File) {
    private fun read(): JSONObject {
        val data = folder.tree.read(DB, 20_000_000)
        if (data == null) {
            // Absent, ou injoignable : on ne doit jamais repartir de zéro par-dessus un fichier illisible.
            val there = folder.tree.list("databases") ?: throw IOException(t("Votre dossier est introuvable."))
            if (there.any { it.name == "images.json" }) throw IOException(t("Les étiquettes des images sont illisibles pour le moment."))
        }
        val d = if (data == null) JSONObject() else try { JSONObject(String(data)) } catch (_: Exception) { throw IOException(t("Le fichier des étiquettes (databases/images.json) est abîmé.")) }
        if (d.optJSONObject("items") == null) d.put("items", JSONObject())
        if (d.optJSONObject("files") == null) d.put("files", JSONObject())
        return d
    }

    private fun write(d: JSONObject) {
        val b = d.toString(1).toByteArray()
        if (!folder.tree.replace(DB, b)) folder.tree.create("databases", "images.json", b) ?: throw IOException(t("Écriture impossible dans votre dossier."))
    }

    /** Les plus récentes d'abord. */
    fun all(cancelled: () -> Boolean = { false }): List<Picture> {
        val files = folder.walk(ROOT) ?: throw IOException(t("Votre dossier est introuvable."))
        val items = try { read().getJSONObject("items") } catch (_: IOException) { JSONObject() }
        val old = try { JSONObject(cache.readText()) } catch (_: Exception) { JSONObject() }
        val now = JSONObject()
        val out = ArrayList<Picture>()
        for (f in files) {
            if (cancelled() || out.size >= MAX) break
            if (MediaLibrary.ext(f.name) !in MediaLibrary.IMAGE) continue
            val mark = "${f.size}-${f.modified}-"
            val was = old.optString(f.path)
            val key = if (was.startsWith(mark)) was.removePrefix(mark) else key(folder.tree.ends(f.path, HEAD, TAIL) ?: continue, f.size)
            now.put(f.path, mark + key)
            val it = items.optJSONObject(key)
            out += Picture(f.path, key, f.name.substringBeforeLast('.'), f.path.removePrefix("$ROOT/").substringBeforeLast('/', ""), list(it?.optJSONArray("tags")), it?.optString("text") ?: "", it?.optString("source") ?: "", f.modified)
        }
        if (!cancelled()) try { cache.writeText(now.toString()) } catch (_: IOException) { }
        return out.sortedWith(compareBy({ -it.time }, { it.path }))
    }

    fun albums(): List<String> {
        val out = ArrayList<String>()
        fun go(p: String, depth: Int) {
            for (e in folder.tree.list(p) ?: return) if (e.dir && !e.name.startsWith(".")) { out += e.path.removePrefix("$ROOT/"); if (depth < 6) go(e.path, depth + 1) }
        }
        go(ROOT, 0)
        return out.sortedBy { Iptv.plain(it) }
    }

    /** tags, text, source : remplacent ; add : étiquettes ajoutées. null : inchangé. */
    fun edit(keys: List<String>, tags: List<String>? = null, text: String? = null, add: List<String> = emptyList(), source: String? = null) {
        val d = read()
        val items = d.getJSONObject("items")
        for (k in keys) {
            val it = items.optJSONObject(k) ?: JSONObject()
            if (tags != null) it.put("tags", JSONArray(tags))
            if (add.isNotEmpty()) it.put("tags", JSONArray(splitTags((list(it.optJSONArray("tags")) + add).joinToString(","))))
            if (text != null) it.put("text", text.trim().take(2000))
            if (source != null) it.put("source", source.trim().take(600))
            if ((it.optJSONArray("tags")?.length() ?: 0) == 0 && it.optString("text").isEmpty() && it.optString("source").isEmpty()) items.remove(k) else items.put(k, it)
        }
        write(d)
    }

    /** Enregistre une image reçue du web, avec sa source. Une image déjà présente n'est pas copiée deux fois : renvoie alors son chemin. */
    fun add(data: ByteArray, name: String, album: String, text: String, source: String): String {
        val key = key(data.copyOf(minOf(HEAD, data.size)) + data.copyOfRange(maxOf(0, data.size - TAIL), data.size), data.size.toLong())
        all().firstOrNull { it.key == key }?.let { return it.path }
        val dir = "$ROOT/$album".trimEnd('/')
        val made = folder.tree.create(dir, folder.freeName(dir, UserFolder.cleanName(name.substringBeforeLast('.'), "image") + "." + MediaLibrary.ext(name)), data) ?: throw IOException(t("Écriture impossible dans votre dossier."))
        edit(listOf(key), text = text, source = source)
        return "$dir/$made"
    }

    /** Copie, vérifie, puis efface l'original : Android ne sait pas toujours déplacer un fichier. */
    fun move(p: Picture, album: String) {
        val dir = "$ROOT/$album".trimEnd('/')
        if (p.path.substringBeforeLast('/') == dir) return
        val data = folder.tree.read(p.path, MAX_BYTES) ?: throw IOException(t("Image illisible ou trop grosse."))
        val made = folder.tree.create(dir, folder.freeName(dir, p.path.substringAfterLast('/')), data) ?: throw IOException(t("Écriture impossible dans votre dossier."))
        if (folder.tree.read("$dir/$made", MAX_BYTES)?.contentEquals(data) != true) throw IOException(t("La copie a échoué. L’original est gardé."))
        folder.tree.delete(p.path)
    }

    fun newAlbum(parent: String, name: String): String {
        val n = UserFolder.cleanName(name, "")
        if (n.isEmpty() || n.startsWith(".")) throw IOException(t("Donnez un nom à l’album."))
        val dir = "$ROOT/$parent".trimEnd('/')
        if (folder.tree.list(dir)?.any { it.name.equals(n, true) } == true) throw IOException(t("« {0} » existe déjà.", n))
        if (!folder.tree.mkdir("$dir/$n")) throw IOException(t("Création impossible."))
        return "$parent/$n".trim('/')
    }

    companion object {
        const val ROOT = "images"
        private const val DB = "databases/images.json"
        const val HEAD = 65536
        const val TAIL = 4096
        const val MAX = 5000
        const val MAX_BYTES = 60 * 1024 * 1024

        /** ends : début (64 Ko) puis fin (4 Ko) du fichier. Même calcul que le bureau. */
        fun key(ends: ByteArray, size: Long): String =
            MessageDigest.getInstance("SHA-1").digest(ends + size.toString().toByteArray()).joinToString("") { "%02x".format(it) }.take(20)

        private fun list(a: JSONArray?) = if (a == null) emptyList() else (0 until a.length()).map { a.optString(it) }

        fun splitTags(text: String): List<String> {
            val out = LinkedHashMap<String, String>()
            for (t in text.split(Regex("[,;#\n]+")).map { it.replace(Regex("\\s+"), " ").trim().take(40) }) if (t.isNotEmpty()) out.putIfAbsent(Iptv.plain(t), t)
            return out.values.take(30)
        }

        fun matches(p: Picture, words: String): Boolean {
            val t = Iptv.plain((listOf(p.title, p.album, p.text) + p.tags).joinToString(" "))
            return Iptv.plain(words).split(' ').all { it in t }
        }
    }
}
