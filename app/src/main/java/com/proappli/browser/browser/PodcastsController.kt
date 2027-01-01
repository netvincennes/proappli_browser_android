package com.proappli.browser.browser

import com.proappli.browser.data.t
import android.content.res.AssetManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.proappli.browser.data.Podcast
import com.proappli.browser.data.PodcastException
import com.proappli.browser.data.PodcastFeed
import com.proappli.browser.data.PodcastFinds
import com.proappli.browser.data.Podcasts
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException

/** Podcasts de pb://music : abonnements, recherche et podcast ouvert. Seuls les abonnements sont enregistrés. */
class PodcastsController(
    private val scope: CoroutineScope,
    private val file: File,
    private val assets: AssetManager,
    private val toast: (String) -> Unit,
) {
    private val reader = Podcasts.Reader()
    private var job: Job? = null
    private var privateUse = false

    val catalog: List<Podcast> by lazy {
        try {
            Podcasts.read(assets.open("podcasts_presets.json").bufferedReader(Charsets.UTF_8).use { it.readText() })
        } catch (_: IOException) {
            emptyList()
        }
    }
    var mine by mutableStateOf(Podcasts.load(file))
        private set
    var opened by mutableStateOf<Podcast?>(null)
        private set
    var feed by mutableStateOf<PodcastFeed?>(null)
        private set
    var query by mutableStateOf("")
        private set
    var finds by mutableStateOf<PodcastFinds?>(null)
        private set
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf("")
        private set

    /** Un seul travail à la fois : le nouveau annule le précédent. */
    private fun work(isPrivate: Boolean, block: suspend () -> Unit) {
        job?.cancel()
        privateUse = isPrivate
        busy = true
        error = ""
        job = scope.launch {
            try {
                block()
            } catch (e: PodcastException) {
                error = when (e.reason) {
                    PodcastException.Reason.NET -> t("Pas de réponse. Vérifiez votre connexion, ou réessayez plus tard.")
                    PodcastException.Reason.PRIVATE -> t("Ce podcast n'a pas de flux public : il ne s'écoute que sur le site ou l'application de son éditeur.")
                    PodcastException.Reason.FEED -> t("Aucun épisode à écouter à cette adresse. Collez le flux RSS du podcast, ou sa page Apple Podcasts.")
                }
            }
            busy = false
        }
    }

    fun open(p: Podcast, isPrivate: Boolean) {
        opened = p
        feed = null
        work(isPrivate) { feed = reader.fetch(p.url) }
    }

    fun search(words: String, isPrivate: Boolean) {
        if (words.isBlank()) return
        query = words.trim()
        finds = null
        work(isPrivate) { finds = reader.search(query) }
    }

    fun addAddress(address: String, done: () -> Unit) {
        if (address.isBlank()) return
        work(false) {
            val p = reader.resolve(address)
            subscribe(p)
            done()
            opened = p
            feed = reader.fetch(p.url)
        }
    }

    fun subscribe(p: Podcast) {
        if (mine.any { it.url == p.url }) toast(t("Vous êtes déjà abonné à ce podcast")) else if (store(mine + p)) toast(t("Podcast ajouté"))
    }

    fun unsubscribe(p: Podcast) {
        if (store(mine.filter { it.url != p.url })) toast(t("Podcast retiré"))
    }

    private fun store(rows: List<Podcast>): Boolean = try {
        Podcasts.save(file, rows)
        mine = rows
        true
    } catch (_: IOException) {
        toast(t("Abonnements non enregistrés"))
        false
    }

    /** Retour à la liste ; les résultats de la recherche restent affichés. */
    fun close() {
        job?.cancel()
        busy = false
        error = ""
        opened = null
        feed = null
    }

    fun clearSearch() {
        close()
        query = ""
        finds = null
    }

    fun forgetPrivate() {
        if (privateUse) clearSearch()
    }
}
