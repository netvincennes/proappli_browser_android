package com.proappli.browser.browser

import com.proappli.browser.data.t
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.proappli.browser.data.BookContent
import com.proappli.browser.data.BookException
import com.proappli.browser.data.BookItem
import com.proappli.browser.data.BookReader
import com.proappli.browser.data.BookResult
import com.proappli.browser.data.BookSearch
import com.proappli.browser.data.BooksStore
import com.proappli.browser.data.UserFolder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/** Livres (pb://books) : recherche, bibliothèque, lecture et lecture vocale. Appelé sur le fil principal. */
class BooksController(private val context: Context, private val scope: CoroutineScope, dir: File, private val toast: (String) -> Unit) {
    private val store = BooksStore(dir)
    private var loaded = false
    private val main = Handler(Looper.getMainLooper())

    val library = mutableStateListOf<BookItem>()
    val results = mutableStateListOf<BookResult>()
    var query by mutableStateOf("")
        private set
    var status by mutableStateOf("")
        private set
    var searching by mutableStateOf(false)
        private set
    var busyRef by mutableStateOf("")
        private set

    var reading by mutableStateOf<BookItem?>(null)
        private set
    var content by mutableStateOf<BookContent?>(null)
        private set
    var chapter by mutableStateOf(0)
        private set
    /** Paragraphe où placer l'écran ; jump change à chaque demande. */
    var target by mutableStateOf(0)
        private set
    var jump by mutableStateOf(0)
        private set
    var textSize by mutableStateOf(20)
        private set

    var speaking by mutableStateOf(false)
        private set
    var spoken by mutableStateOf(-1)
        private set
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var run = 0

    /** Dossier proappli choisi par l'utilisateur, ou null. */
    var folder: UserFolder? = null

    fun forgetPaths() {
        load()
        store.forgetPaths()
    }

    /** Met la bibliothèque et le dossier visible en accord, hors du fil principal. */
    fun sync() {
        val f = folder ?: return
        load()
        scope.launch {
            val changed = withContext(FilesController.IO) { runCatching { store.sync(f) }.getOrDefault(false) }
            if (changed) refresh()
        }
    }

    /** Livre correspondant à un fichier du dossier. */
    fun byPath(path: String): BookItem? = library.firstOrNull { it.json.optString("path") == path }

    fun load() {
        if (!loaded) {
            store.load()
            loaded = true
            textSize = store.textSize
        }
        refresh()
    }

    private fun refresh() {
        library.clear()
        library.addAll(store.snapshot().sortedBy { it.title.lowercase() })
    }

    fun inLibrary(r: BookResult): BookItem? = library.firstOrNull { it.ref == r.ref && r.ref.isNotEmpty() }

    fun search(q: String, lang: String) {
        val text = q.trim()
        if (text.isEmpty() || searching) return
        query = text
        searching = true
        status = t("Recherche en cours…")
        results.clear()
        scope.launch {
            val sources = listOf<Pair<String, () -> List<BookResult>>>(
                t("Projet Gutenberg") to { BookSearch.gutenberg(text, lang) },
                "Wikisource" to { BookSearch.wikisource(text, lang) },
                "Internet Archive" to { BookSearch.archive(text, lang) },
            )
            val failed = ArrayList<String>()
            sources.map { (name, f) -> name to async(Dispatchers.IO) { runCatching(f) } }.forEach { (name, job) ->
                job.await().onSuccess { results.addAll(it) }.onFailure { failed.add(name) }
            }
            searching = false
            status = t("{0} résultat(s).", results.size) +
                if (failed.isEmpty()) "" else t(" Sans réponse : {0}.", failed.joinToString())
        }
    }

    private fun message(e: Throwable) = if (e is BookException) e.message ?: "" else t("Échec : {0}", e.message ?: e.javaClass.simpleName)

    private fun add(label: String, openAfter: Boolean, info: BookResult?, name: String, fetch: () -> ByteArray) {
        if (busyRef.isNotEmpty()) {
            toast(t("Un livre est déjà en cours d’ajout."))
            return
        }
        load()
        busyRef = info?.ref ?: "fichier"
        status = t("Ajout de {0}…", label)
        scope.launch {
            val r = withContext(Dispatchers.IO) { runCatching(fetch).mapCatching { store.addFile(it, name, info) } }
            busyRef = ""
            refresh()
            r.onSuccess {
                sync()
                status = t("{0} : prêt à lire.", it.title)
                if (openAfter) open(it)
            }.onFailure {
                status = message(it)
                toast(status)
            }
        }
    }

    fun download(r: BookResult) = add(r.title, true, r, r.title) { BookSearch.download(r) }

    fun fetch(it: BookItem) {
        val r = BookResult(it.ref, it.title, it.author, it.lang, it.source, it.page)
        add(it.title, true, r, it.title) { BookSearch.download(r) }
    }

    fun canFetch(it: BookItem) = it.file.isEmpty() && (it.ref.startsWith("gutenberg:") || it.ref.startsWith("archive:"))

    fun import(uri: Uri) {
        val name = try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        } catch (_: Exception) {
            null
        } ?: "livre"
        add(name, true, null, name.substringBeforeLast('.')) {
            (context.contentResolver.openInputStream(uri) ?: throw BookException(t("Fichier illisible."))).use { BookReader.readLimited(it, BookReader.MAX_BOOK) }
        }
    }

    /** EPUB touché sur un site : ajouté à la bibliothèque (le fichier va aussi dans Téléchargements). */
    fun addFromWeb(url: String, name: String, headers: Map<String, String>) {
        add(name, false, null, name.substringBeforeLast('.')) { BookSearch.get(url, BookReader.MAX_BOOK, headers) }
    }

    fun toggleFavorite(r: BookResult) = change { store.toggleFavorite(r) }
    fun toggleFavorite(it: BookItem) = change { store.toggleFavorite(it) }

    fun remove(it: BookItem) = change {
        if (reading?.id == it.id) close()
        val path = it.json.optString("path")
        store.remove(it)
        val f = folder
        if (f != null && path.isNotEmpty()) scope.launch(FilesController.IO) { f.tree.delete(path) }
        status = t("Livre supprimé.")
    }

    private fun change(f: () -> Unit) {
        try {
            f()
        } catch (e: Exception) {
            toast(message(e))
        }
        refresh()
    }

    /** Texte entier d'un livre, pour l'IA. Hors du fil principal. */
    fun read(it: BookItem): BookContent = BookReader.open(store.file(it) ?: throw BookException(t("Le fichier de ce livre est introuvable.")), it.title)

    // ---- lecture ----

    /** Ouvre le livre à un passage cité par l'IA. */
    fun openAt(it: BookItem, ch: Int, para: Int) {
        change { store.setPos(it, ch, para) }
        open(it)
    }

    fun open(it: BookItem) {
        val f = store.file(it) ?: return
        status = t("Ouverture…")
        scope.launch {
            withContext(Dispatchers.IO) { runCatching { BookReader.open(f, it.title) } }.onSuccess { c ->
                stop()
                content = c
                reading = it
                status = ""
                chapter = it.chapter.coerceIn(0, c.chapters.size - 1)
                go(it.para)
            }.onFailure { e -> status = message(e); toast(status) }
        }
    }

    private fun go(para: Int) {
        target = para.coerceIn(0, maxOf(0, paras().size - 1))
        jump++
    }

    private fun paras() = content?.chapters?.getOrNull(chapter)?.paras ?: emptyList()

    fun showChapter(n: Int) {
        val c = content ?: return
        val again = speaking
        stop()
        chapter = n.coerceIn(0, c.chapters.size - 1)
        go(0)
        savePos(0)
        if (again) speak(0)
    }

    fun savePos(para: Int) {
        val it = reading ?: return
        if (it.chapter == chapter && it.para == para) return
        try {
            store.setPos(it, chapter, para)
        } catch (_: Exception) {
        }
    }

    fun close() {
        stop()
        reading = null
        content = null
        refresh()
    }

    fun resize(delta: Int) {
        textSize = (textSize + delta).coerceIn(14, 40)
        change { store.textSize = textSize }
    }

    // ---- lecture vocale : voix installée sur l'appareil ----

    fun toggleSpeech(from: Int) {
        if (speaking) stop() else speak(from)
    }

    private fun speak(from: Int) {
        if (tts == null) {
            tts = TextToSpeech(context) { ok ->
                main.post {
                    ttsReady = ok == TextToSpeech.SUCCESS
                    if (ttsReady) speak(from) else noVoice()
                }
            }
            return
        }
        if (!ttsReady) {
            noVoice()
            return
        }
        val t = tts ?: return
        val lang = Locale.forLanguageTag((reading?.lang ?: "").ifEmpty { "fr" })
        if (t.isLanguageAvailable(lang) >= TextToSpeech.LANG_AVAILABLE) t.language = lang
        val me = ++run
        t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String) = Unit
            override fun onDone(id: String) = next(id)

            @Deprecated("Deprecated in Java")
            override fun onError(id: String) = next(id)

            private fun next(id: String) {
                val (r, n, last) = id.split(':')
                if (last == "1") main.post { if (r.toInt() == run && speaking) say(n.toInt() + 1, me) }
            }
        })
        speaking = true
        say(from.coerceIn(0, maxOf(0, paras().size - 1)), me)
    }

    private fun say(n: Int, me: Int) {
        val p = paras().getOrNull(n)
        if (p == null) {        // fin de la partie : on passe à la suivante
            val c = content
            if (c != null && chapter + 1 < c.chapters.size) {
                showChapter(chapter + 1)
            } else {
                stop()
                toast(t("Fin du livre."))
            }
            return
        }
        spoken = n
        savePos(n)
        val limit = minOf(TextToSpeech.getMaxSpeechInputLength() - 1, 3000)
        val parts = p.text.chunked(limit)
        parts.forEachIndexed { i, s ->
            val r = tts?.speak(s, if (i == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, Bundle(), "$me:$n:${if (i == parts.size - 1) 1 else 0}")
            if (r != TextToSpeech.SUCCESS) {
                stop()
                noVoice()
                return
            }
        }
    }

    private fun noVoice() {
        speaking = false
        tts?.shutdown()
        tts = null
        ttsReady = false
        toast(t("Aucune voix disponible. Installez une synthèse vocale dans les réglages Android."))
    }

    fun stop() {
        run++
        speaking = false
        spoken = -1
        tts?.stop()
    }

    fun shutdown() {
        stop()
        tts?.shutdown()
        tts = null
        ttsReady = false
    }
}
