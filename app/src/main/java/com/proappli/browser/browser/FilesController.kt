package com.proappli.browser.browser

import com.proappli.browser.data.t
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.proappli.browser.data.Bookmark
import com.proappli.browser.data.FileEntry
import com.proappli.browser.data.SafTree
import com.proappli.browser.data.UserFolder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException

/** Mes fichiers (pb://files) : dossier proappli/monapp, partagé avec Proappli Talk. Appelé sur le fil principal. */
class FilesController(
    private val context: Context, private val scope: CoroutineScope, profile: File, private val books: BooksController,
    private val toast: (String) -> Unit, private val bookmarks: () -> List<Bookmark>, private val showBookmarks: (List<Bookmark>) -> Unit,
) {
    private val config = File(profile, "files.json")
    private var root = ""
    /** Liens changés ici sans avoir pu être écrits dans le dossier : fusion au prochain accès. */
    private var pending = false
    private var changes = 0
    private var job: Job? = null

    var folder by mutableStateOf<UserFolder?>(null)
        private set
    var chosen by mutableStateOf(false)
        private set
    var path by mutableStateOf("")
        private set
    val entries = mutableStateListOf<FileEntry>()
    var busy by mutableStateOf(false)
        private set
    var status by mutableStateOf("")
        private set
    var found by mutableStateOf("")
        private set
    /** Fichier texte affiché : (chemin, contenu). */
    var text by mutableStateOf<Pair<String, String>?>(null)
        private set

    fun start() {
        val o = try { JSONObject(config.readText()) } catch (_: Exception) { return }
        root = o.optString("tree")
        pending = o.optBoolean("pending")
        chosen = root.isNotEmpty()
        if (chosen) connect(create = false)
    }

    private fun saveConfig() {
        val text = JSONObject().put("tree", root).put("pending", pending).toString()
        try {
            val tmp = File(config.parentFile, "files.json.tmp")
            tmp.writeText(text)
            tmp.renameTo(config)
        } catch (_: IOException) {
        }
    }

    /** Dossier choisi dans la fenêtre d'Android. Les livres et favoris actuels y sont copiés ; rien n'est retiré d'ici. */
    fun choose(uri: Uri) {
        try {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        } catch (_: SecurityException) {
            toast(t("Android n’a pas donné l’accès à ce dossier."))
            return
        }
        root = uri.toString()
        pending = true
        chosen = true
        saveConfig()
        books.forgetPaths()
        connect(create = true)
    }

    private fun connect(create: Boolean) {
        busy = true
        scope.launch {
            val f = withContext(IO) {
                val t = SafTree(context, Uri.parse(root))
                if (t.open(create)) UserFolder(t).takeIf { !create || it.ensure() } else null
            }
            busy = false
            folder = f
            books.folder = f
            if (f == null) {
                status = t("Votre dossier est introuvable. Rebranchez la carte mémoire, ou choisissez un autre dossier.")
                return@launch
            }
            status = ""
            reloadBookmarks()
            books.sync()
            if (create) toast(t("Votre dossier est prêt."))
            show("")
        }
    }

    // ---- marque-pages ----

    fun reloadBookmarks() {
        val f = folder ?: return
        val mark = changes
        val mine = bookmarks()
        val merge = pending
        scope.launch {
            val l = withContext(IO) { runCatching { if (merge) f.mergeBookmarks(mine) else f.loadBookmarks() }.getOrNull() }
            if (mark != changes) {              // l'utilisateur a changé un lien entre-temps : on écrit son choix
                bookmarksChanged()
            } else if (l != null) {
                pending = false
                saveConfig()
                show(f, l)
            }
        }
    }

    private fun show(f: UserFolder, l: List<Bookmark>) {
        showBookmarks(l)
        scope.launch(IO) { f.shown(l) }
    }

    fun bookmarksChanged() {
        if (!chosen) return
        val mark = ++changes
        val mine = bookmarks()
        val f = folder
        if (!pending) {
            pending = true
            saveConfig()
        }
        if (f == null) return
        scope.launch {
            val l = withContext(IO) { runCatching { f.saveBookmarks(mine) }.getOrNull() }
            if (mark != changes) return@launch      // un changement plus récent suit
            if (l == null) {
                toast(t("Dossier introuvable : ce changement y sera écrit plus tard."))
            } else {
                pending = false
                saveConfig()
                show(f, l)
            }
        }
    }

    // ---- navigation ----

    fun open() {
        text = null
        if (folder != null) show(path) else if (chosen) connect(create = false)
    }

    fun show(p: String) {
        val f = folder ?: return
        path = p
        found = ""
        job?.cancel()
        busy = true
        job = scope.launch {
            val l = withContext(IO) { f.tree.list(p) }
            busy = false
            entries.clear()
            if (l == null) {
                status = t("Dossier introuvable.")
                if (p.isNotEmpty()) show("")
                return@launch
            }
            status = ""
            entries.addAll(l.filter { !it.name.startsWith(".") }.sortedWith(compareBy({ !it.dir }, { it.name.lowercase() })))
        }
    }

    /** Remonte d'un niveau ; faux si l'on est déjà en haut. */
    fun up(): Boolean {
        when {
            text != null -> text = null
            found.isNotEmpty() -> show(path)
            path.isNotEmpty() -> show(path.substringBeforeLast('/', ""))
            else -> return false
        }
        return true
    }

    fun search(words: String) {
        val f = folder ?: return
        if (words.isBlank()) { show(path); return }
        found = words.trim()
        job?.cancel()
        busy = true
        status = t("Recherche…")
        entries.clear()
        job = scope.launch {
            val me = this
            val l = withContext(IO) { f.search(words) { !me.isActive } }
            busy = false
            status = t("{0} fichier(s) trouvé(s).", l.size)
            entries.addAll(l)
        }
    }

    /** Ouvre un fichier. openUrl : adresse d'un marque-page ; openBook : livre de la bibliothèque. */
    fun openFile(e: FileEntry, openUrl: (String) -> Unit, openBook: () -> Unit) {
        val f = folder ?: return
        val name = e.name.lowercase()
        when {
            e.dir -> show(e.path)
            e.path.startsWith("books/") && books.byPath(e.path) != null -> { books.open(books.byPath(e.path)!!); openBook() }
            name.endsWith(".url") -> scope.launch {
                val b = withContext(IO) { f.tree.read(e.path, 64 * 1024)?.let { UserFolder.readUrl(it, "x") } }
                if (b != null && Regex("https?://.*", RegexOption.IGNORE_CASE).matches(b.url)) openUrl(b.url) else toast(t("Ce lien ne peut pas être ouvert."))
            }
            UserFolder.isText(name) && e.size <= MAX_TEXT -> scope.launch {
                val t = withContext(IO) { f.tree.read(e.path, MAX_TEXT) }
                if (t == null) toast(t("Fichier illisible.")) else text = e.path to t.toString(Charsets.UTF_8)
            }
            else -> openWith(e.path)
        }
    }

    /** Ouvre le fichier avec une autre application, en lecture seule. */
    fun openWith(p: String) {
        val uri = (folder?.tree as? SafTree)?.document(p) ?: return
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(p.substringAfterLast('.', "").lowercase()) ?: if (UserFolder.isText(p)) "text/plain" else "*/*"
        try {
            context.startActivity(
                Intent.createChooser(Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), t("Ouvrir avec"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            )
        } catch (_: Exception) {
            toast(t("Aucune application ne peut ouvrir ce fichier."))
        }
    }

    // ---- changements ----

    private fun change(ok: String, after: String = path, f: (UserFolder) -> Unit) {
        val dir = folder ?: return
        scope.launch {
            withContext(IO) { runCatching { f(dir) } }.onSuccess { toast(ok) }.onFailure { toast(it.message ?: t("Action impossible.")) }
            show(after)
            if (after.startsWith("books")) books.sync()
            if (after.startsWith("bookmarks")) reloadBookmarks()
        }
    }

    fun newProject(name: String) = change(t("Projet créé"), "documents") { it.newProject(name) }

    /** Écrit un texte dans Projets et documents, sans rien remplacer. Renvoie son chemin, ou null. */
    suspend fun saveDocument(name: String, text: String): String? {
        val f = folder ?: return null
        val made = withContext(IO) {
            f.tree.create("documents", f.freeName("documents", UserFolder.cleanName(name.removeSuffix(".md"), "transcription") + ".md"), text.toByteArray())
        } ?: return null
        if (this.text == null && path == "documents" && found.isEmpty()) show(path)
        return "documents/$made"
    }

    /** Affiche un texte de l'application. */
    fun read(p: String) {
        val f = folder ?: return
        scope.launch { val t = withContext(IO) { f.tree.read(p, MAX_TEXT) }; if (t == null) toast(t("Fichier illisible.")) else text = p to t.toString(Charsets.UTF_8) }
    }

    /** Adresse Android d'un fichier du dossier, pour le lire sans le copier. */
    fun uri(p: String): Uri? = (folder?.tree as? SafTree)?.document(p)

    /** Nom d'un fichier choisi ailleurs dans le téléphone. */
    fun nameOf(uri: Uri): String = try {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
    } catch (_: Exception) {
        null
    } ?: "fichier"

    fun rename(e: FileEntry, name: String) = change(t("Renommé")) { f ->
        var n = UserFolder.cleanName(name, "")
        if (n.isEmpty()) throw IOException(t("Donnez un nom."))
        val ext = if (e.dir || '.' !in e.name) "" else "." + e.name.substringAfterLast('.')
        if (!n.endsWith(ext, true)) n += ext
        val dir = e.path.substringBeforeLast('/', "")
        if (f.tree.list(dir)?.any { it.name.equals(n, true) && it.name != e.name } == true) throw IOException(t("« {0} » existe déjà.", n))
        if (!f.tree.rename(e.path, n)) throw IOException(t("Impossible de renommer."))
    }

    fun delete(e: FileEntry) = change(t("Effacé")) { if (!it.tree.delete(e.path)) throw IOException(t("Impossible d’effacer.")) }

    fun import(uri: Uri) {
        val name = nameOf(uri)
        val dir = path
        change(t("Fichier ajouté")) { f ->
            val data = context.contentResolver.openInputStream(uri)?.use { com.proappli.browser.data.BookReader.readLimited(it, MAX_IMPORT) } ?: throw IOException(t("Fichier illisible."))
            f.tree.create(dir, f.freeName(dir, UserFolder.cleanName(name, "fichier")), data) ?: throw IOException(t("Copie impossible."))
        }
    }

    /** Copie des fichiers choisis dans le dossier dir ; renvoie combien l'ont été. Les originaux restent à leur place. */
    suspend fun copyIn(uris: List<Uri>, dir: String, accept: (String) -> Boolean): Int = withContext(IO) {
        val f = folder ?: return@withContext 0
        uris.count { u ->
            val name = nameOf(u)
            accept(name) && runCatching {
                context.contentResolver.openInputStream(u)?.use { f.tree.copy(dir, f.freeName(dir, UserFolder.cleanName(name.substringBeforeLast('.'), "fichier") + "." + name.substringAfterLast('.')), it) }
            }.getOrNull() != null
        }
    }

    companion object {
        /** Une seule opération à la fois sur le dossier. */
        @OptIn(ExperimentalCoroutinesApi::class)
        val IO = Dispatchers.IO.limitedParallelism(1)
        private const val MAX_TEXT = 2_000_000
        private const val MAX_IMPORT = 60 * 1024 * 1024
        /** Dossiers créés par l'application : ni renommés ni effacés ici. */
        fun fixed(e: FileEntry) = e.path in UserFolder.DIRS || e.path == "bookmarks/" + UserFolder.DAILY
    }
}
