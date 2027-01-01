package com.proappli.browser.browser

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.CookieManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.proappli.browser.data.Downloads
import com.proappli.browser.data.MediaLibrary
import com.proappli.browser.data.UserFolder
import com.proappli.browser.data.t
import com.proappli.browser.data.MediaSaver
import com.proappli.browser.data.PagePost
import com.proappli.browser.data.PageSave
import com.proappli.browser.data.SavedFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

enum class SaveKind { IMAGE, VIDEO, MUSIC, IMAGES, TEXT, PAGE }

/** Page affichée, telle que le navigateur la donne. grab : réponse de social_grab.js ; mhtml : copie complète, seulement si demandée. */
class PageSnapshot(val url: String, val title: String, val isPrivate: Boolean, val grab: String, val article: String, val mhtml: File?)

/** Ce qui se trouve sous le doigt lors d'un appui long. x, y : point dans la page. post : publication d'un réseau social. */
class PressTarget(val x: Int, val y: Int, val video: Boolean, val image: String, val link: String, val post: Boolean)

/**
 * Menu ⋮ → Enregistrer, et appui long. Les fichiers vont dans le bon dossier de « Mes fichiers » (images, videos, music…) ;
 * sans dossier choisi, ou en navigation privée, dans Téléchargements. Appelé sur le fil principal.
 */
class SaveController(private val context: Context, private val scope: CoroutineScope, profile: File, private val files: FilesController, private val snapshot: suspend (Boolean, PressTarget?) -> PageSnapshot?) {
    val downloads = Downloads(context, File(profile, "saved_files.json"))
    private val http by lazy { OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).build() }
    private val media by lazy { MediaSaver(context, http) }
    private val rules by lazy { PageSave(asset("social_networks.json")) }
    val grabScript by lazy { asset("social_grab.js") }
    @Volatile private var stopped = false
    @Volatile private var last = ""
    private var id = ""

    var open by mutableStateOf(false)
        private set
    var status by mutableStateOf("")
        private set
    var percent by mutableStateOf(-1)
        private set
    var running by mutableStateOf(false)
        private set
    var recent by mutableStateOf<List<SavedFile>>(emptyList())
        private set

    private fun asset(name: String) = context.assets.open(name).bufferedReader().use { it.readText() }

    fun show() { if (!running) status = ""; open = true; refresh() }

    fun hide() { open = false }

    private fun refresh() { scope.launch { recent = withContext(Dispatchers.IO) { downloads.recent(8) } } }

    fun isPost(url: String) = rules.network(url).isNotEmpty()

    /** Range f selon son type ; renvoie le fichier et l'endroit, à dire à l'utilisateur. Hors du fil principal. */
    suspend fun keep(f: File, name: String, isPrivate: Boolean): Pair<SavedFile, String> {
        val dir = MediaLibrary.folderFor(name)
        val folder = files.folder
        if (!isPrivate && folder != null && dir.isNotEmpty()) {
            val made = withContext(FilesController.IO) {
                val clean = UserFolder.cleanName(name.substringBeforeLast('.'), "fichier") + "." + name.substringAfterLast('.')
                f.inputStream().use { folder.tree.copy(dir, folder.freeName(dir, clean), it) }?.let { n -> files.uri("$dir/$n")?.let { SavedFile(n, it.toString(), Downloads.mime(n), System.currentTimeMillis()) } }
            }
            if (made != null) { downloads.record(made); return made to t("Mes fichiers") + " › " + place(dir) }
        }
        return downloads.add(f, name, !isPrivate) to t("Téléchargements")
    }

    private fun place(dir: String) = when (dir) {
        "images" -> t("Images"); "videos" -> t("Vidéos"); "music" -> t("Musique"); "books" -> t("Livres"); "webpages" -> t("Pages web"); else -> t("Documents")
    }

    /** at : enregistre ce qui est sous le doigt, au lieu de ce qui est au milieu de l'écran. */
    fun save(kind: SaveKind, at: PressTarget? = null) {
        if (running) return
        running = true
        stopped = false
        last = ""
        id = "pb-" + System.nanoTime()
        step(t("Lecture de la page…"), -1)
        val long = kind == SaveKind.VIDEO || kind == SaveKind.MUSIC
        if (long) { SaveService.cancel = { stop() }; SaveService.begin(context) }
        val work = File(context.cacheDir, id)
        scope.launch {
            try {
                val s = snapshot(kind == SaveKind.PAGE, at) ?: throw IOException(t("Ouvrez d’abord un site."))
                val p = rules.read(s.grab, s.url, s.title, s.article)
                val done = withContext(Dispatchers.IO) {
                    work.mkdirs()
                    val name = rules.name(p)
                    val made = when (kind) {
                        SaveKind.VIDEO, SaveKind.MUSIC -> media.run(p.url, PageSave.cookieFile(p.url, CookieManager.getInstance().getCookie(p.url)), kind == SaveKind.MUSIC, work, id, ::later) { stopped }
                        SaveKind.IMAGES -> images(p, work)
                        SaveKind.IMAGE -> images(PagePost(p.net, p.url, p.post, p.by, p.date, p.text, listOfNotNull(at?.image?.takeIf { it.isNotEmpty() })), work)
                        SaveKind.TEXT -> listOf(File(work, "texte.txt").apply { if (p.text.isEmpty()) throw IOException(t("Aucun texte trouvé sur cette page.")); writeText(rules.document(p)) })
                        SaveKind.PAGE -> listOf(s.mhtml ?: throw IOException(t("Cette page ne peut pas être enregistrée.")))
                    }
                    if (stopped) throw InterruptedException()
                    made.mapIndexed { i, f -> keep(f, name + (if (made.size > 1) " ${i + 1}" else "") + "." + f.extension, s.isPrivate) }
                }
                val where = done[0].second
                step(if (done.size == 1) t("Enregistré dans {0} : {1}", where, done[0].first.name) else t("{0} fichiers enregistrés dans {1}.", done.size, where), -1)
            } catch (_: InterruptedException) {
                step(t("Arrêté. Rien n’a été enregistré."), -1)
            } catch (e: CancellationException) {
                stop()
                throw e
            } catch (e: IOException) {
                step(e.message ?: "Enregistrement impossible.", -1)
            } catch (e: Throwable) {
                android.util.Log.w("enregistrer", e)
                step("Enregistrement impossible.", -1)
            } finally {
                work.deleteRecursively()
                File(context.cacheDir, "page-snapshot.mhtml").delete()
                running = false
                if (long) SaveService.end(context)
                refresh()
            }
        }
    }

    private suspend fun images(p: PagePost, work: File): List<File> {
        val gate = Semaphore(6)
        if (p.images.isEmpty()) throw IOException(t("Aucune image assez grande trouvée sur cette page."))
        val agent = android.webkit.WebSettings.getDefaultUserAgent(context)      // certains sites refusent un autre programme que le navigateur
        val got = withContext(Dispatchers.IO) {
            p.images.mapIndexed { i, u ->
                async {
                    gate.withPermit {
                        try {
                            http.newCall(Request.Builder().url(u).header("User-Agent", agent).header("Referer", p.url).header("Accept", "image/jpeg,image/png,image/webp,image/gif").build()).execute().use { r ->
                                val b = if (r.isSuccessful && r.body!!.contentLength() <= MAX_IMAGE) r.body!!.bytes() else ByteArray(0)
                                val ext = PageSave.imageKind(b)
                                if (ext.isEmpty()) null else File(work, "$i.$ext").apply { writeBytes(b) }
                            }
                        } catch (_: Exception) { null }
                    }
                }
            }.awaitAll().filterNotNull()
        }
        if (got.isEmpty()) throw IOException(t("Ce site n’a pas laissé enregistrer ses images."))
        return got
    }

    fun stop() {
        stopped = true
        val i = id
        scope.launch(Dispatchers.IO) { if (i.isNotEmpty()) media.stop(i) }
    }

    fun openFile(s: SavedFile, toast: (String) -> Unit) {
        try {
            context.startActivity(
                Intent.createChooser(Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(s.uri), s.mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), t("Ouvrir avec"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            )
        } catch (_: Exception) { toast(t("Aucune application ne peut ouvrir ce fichier.")) }
    }

    fun openAll(toast: (String) -> Unit) {
        try { context.startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) { toast(t("Ouvrez l’application Fichiers du téléphone, dossier Téléchargements.")) }
    }

    private fun step(text: String, p: Int) { status = text; percent = p }

    private fun later(text: String, p: Int) {
        val t = if (p >= 0) "$text : $p %" else text
        if (t == last) return
        last = t
        scope.launch { if (running && !stopped) { step(t, p); SaveService.show(context, t, p) } }
    }

    private companion object { const val MAX_IMAGE = 40L * 1024 * 1024 }
}
