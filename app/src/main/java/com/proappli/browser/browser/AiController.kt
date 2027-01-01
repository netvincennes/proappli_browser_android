package com.proappli.browser.browser

import com.proappli.browser.data.t
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.proappli.browser.data.AiAccount
import com.proappli.browser.data.AiClient
import com.proappli.browser.data.AiException
import com.proappli.browser.data.AiModel
import com.proappli.browser.data.AiSettings
import com.proappli.browser.data.AiStop
import com.proappli.browser.data.AiTurn
import com.proappli.browser.data.BookAi
import com.proappli.browser.data.BookException
import com.proappli.browser.data.BookIndex
import com.proappli.browser.data.BookItem
import com.proappli.browser.data.BookTalks
import com.proappli.browser.nostr.SecretCipher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** IA choisie (OpenRouter ou serveur de l'utilisateur) et discussion sur un livre entier. Appelé sur le fil principal. */
class AiController(private val scope: CoroutineScope, dir: File, private val books: BooksController, private val toast: (String) -> Unit) {
    private val cipher = SecretCipher()
    private val settings = AiSettings(File(dir, "ia.json"), { cipher.encrypt(it, AAD) }, { cipher.decrypt(it, AAD) })
    private val talks = BookTalks(File(dir, "livres-ia.json"))

    var account by mutableStateOf<AiAccount?>(null)
        private set
    private var loaded = false

    // ---- choix de l'IA ----

    /** Compte ou serveur vérifié, en attente du choix d'un modèle. */
    var pending by mutableStateOf<AiAccount?>(null)
        private set
    val models = mutableStateListOf<AiModel>()
    var setup by mutableStateOf(false)
        private set
    var status by mutableStateOf("")
        private set
    var checking by mutableStateOf(false)
        private set

    fun load() {
        if (loaded) return
        loaded = true
        scope.launch { withContext(Dispatchers.IO) { settings.load() }?.let { if (account == null) account = it } }
    }

    fun showSetup(on: Boolean) {
        setup = on
        status = ""
        pending = null
        models.clear()
    }

    private fun check(label: String, job: () -> Unit) {
        if (checking) return
        checking = true
        status = label
        scope.launch {
            val e = withContext(Dispatchers.IO) { runCatching(job).exceptionOrNull() }
            checking = false
            status = if (e == null) t("Choisissez maintenant un modèle.") else message(e)
        }
    }

    private fun message(e: Throwable) = if (e is AiException || e is BookException) e.message ?: "" else t("Échec : {0}", e.javaClass.simpleName)

    private fun offer(a: AiAccount, list: List<AiModel>) {
        scope.launch {
            pending = a
            models.clear()
            models.addAll(list)
        }
    }

    fun openRouter(key: String) = check(t("Vérification de la clé…")) {
        val k = key.trim()
        AiClient.checkKey(k)
        offer(AiAccount(AiAccount.OPENROUTER, k), AiClient.remoteModels())
    }

    fun server(address: String, key: String) = check(t("Recherche du serveur…")) {
        val s = AiClient.address(address)
        val (kind, list) = AiClient.look(s, key.trim())
        if (list.isEmpty()) throw AiException(t("Ce serveur répond, mais il n’a aucun modèle de discussion."))
        offer(AiAccount(kind, key.trim(), s), list)
    }

    /** Autre modèle du même compte, sans redonner la clé. */
    fun otherModel() {
        val a = account ?: return
        if (a.remote) openRouter(a.key) else server(a.server, a.key)
    }

    fun choose(m: AiModel) {
        val a = pending ?: return
        if (checking) return
        checking = true
        status = t("Préparation du modèle…")
        scope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching {
                    val full = a.copy(model = m.id, label = m.name, ctx = m.ctx, effort = m.effort, free = a.remote && m.free, priceIn = m.priceIn, priceOut = m.priceOut)
                    (if (a.remote) full else AiClient.details(full)).also { settings.save(it) }
                }
            }
            checking = false
            r.onSuccess {
                account = it
                showSetup(false)
                toast(t("IA choisie : {0}.", it.label))
            }.onFailure { status = t("Le choix n’a pas pu être enregistré. {0}", message(it)) }
        }
    }

    fun forget() {
        settings.forget()
        account = null
        showSetup(false)
        toast(t("IA retirée de cet appareil."))
    }

    // ---- discussion sur un livre ----

    var book by mutableStateOf<BookItem?>(null)
        private set
    var index by mutableStateOf<BookIndex?>(null)
        private set
    val talk = mutableStateListOf<AiTurn>()
    var asked by mutableStateOf("")
        private set
    var partial by mutableStateOf("")
        private set
    var busy by mutableStateOf("")
        private set
    var note by mutableStateOf("")
        private set
    private var stop = AiStop()

    fun open(it: BookItem) {
        load()
        if (book?.id == it.id && index != null) return
        halt()
        book = it
        index = null
        talk.clear()
        note = t("Lecture du livre entier…")
        scope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { BookIndex(books.read(it)).also { i -> if (i.size < 200) throw AiException(t("Ce livre ne contient pas de texte lisible : ce sont peut-être des images.")) } to talks.load(it.id) } }
            if (book?.id != it.id) return@launch
            r.onSuccess { (i, old) ->
                index = i
                talk.addAll(old)
                note = ""
            }.onFailure { e -> note = message(e) }
        }
    }

    fun ask(question: String) {
        val q = question.trim().take(1000)
        if (q.isNotEmpty()) run(q, t("L’IA lit… cela peut prendre une minute.")) { a, i, s -> BookAi.ask(a, book?.title ?: "", i, q, talk.toList(), s, ::show) }
    }

    fun cost(): Pair<Int, Double>? {
        return BookAi.cost(account ?: return null, index ?: return null)
    }

    fun summarise() = run(t("Résumé du livre"), t("L’IA lit le livre…")) { a, i, s ->
        BookAi.summary(a, book?.title ?: "", i, s, { n, of -> scope.launch { if (stop === s) busy = if (of == 1) t("L’IA lit le livre…") else t("Lecture du livre : étape {0} sur {1}…", n, of) } }, ::show)
    }

    private fun show(text: String) {
        scope.launch { if (busy.isNotEmpty()) partial = text }
    }

    private fun run(question: String, label: String, job: (AiAccount, BookIndex, AiStop) -> AiTurn) {
        val a = account ?: return
        val i = index ?: return
        val b = book ?: return
        if (busy.isNotEmpty()) return
        val mine = AiStop()
        stop = mine
        asked = question
        partial = ""
        note = ""
        busy = label
        scope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { job(a, i, mine) } }
            if (stop !== mine) return@launch          // autre livre ouvert entre-temps
            busy = ""
            partial = ""
            r.onSuccess {
                talk.add(it)
                asked = ""
                store(b)
            }.onFailure { note = message(it) }
        }
    }

    private fun store(b: BookItem) {
        val turns = talk.toList()
        val known = books.library.map { it.id }.toSet() + b.id
        scope.launch(Dispatchers.IO) { runCatching { talks.save(b.id, turns, known) }.onFailure { scope.launch { toast(t("La discussion n’a pas pu être enregistrée.")) } } }
    }

    fun clear() {
        val b = book ?: return
        talk.clear()
        store(b)
    }

    fun halt() {
        if (busy.isEmpty()) return
        stop.stop()
        stop = AiStop()
        busy = ""
        partial = ""
        note = t("Arrêté.")
    }

    /** Bouton Retour : du choix de l'IA au livre, puis du livre à la bibliothèque. */
    fun back() {
        if (setup) {
            showSetup(false)
            return
        }
        halt()
        book = null
        index = null
        talk.clear()
        asked = ""
        note = ""
    }

    fun shutdown() = stop.stop()

    private companion object {
        const val AAD = "ia"
    }
}
