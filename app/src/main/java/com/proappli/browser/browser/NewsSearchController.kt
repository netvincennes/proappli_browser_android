package com.proappli.browser.browser

import com.proappli.browser.data.t
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.proappli.browser.data.FeedSource
import com.proappli.browser.data.NewsChoices
import com.proappli.browser.data.NewsHit
import com.proappli.browser.data.NewsSearch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

data class NewsSearchState(
    val query: String,
    val isPrivate: Boolean,
    val total: Int,
    val done: Int = 0,
    val hits: List<NewsHit> = emptyList(),
    val bad: List<String> = emptyList(),
    val busy: Boolean = false,
    val note: String = "",
)

/** Recherche dans les actualités (pb://news). Les mots et les résultats restent en mémoire, jamais sur le disque. */
class NewsSearchController(
    private val scope: CoroutineScope,
    private val file: File,
    private val toast: (String) -> Unit,
) {
    private val reader = NewsSearch.Reader()
    private var job: Job? = null
    private var state by mutableStateOf<NewsSearchState?>(null)
    private var saved by mutableStateOf(NewsSearch.loadChoices(file))
    private var privateChoices by mutableStateOf<NewsChoices?>(null)

    /** Une recherche faite en navigation privée n'apparaît pas dans un onglet normal, et inversement. */
    fun result(isPrivate: Boolean): NewsSearchState? = state?.takeIf { it.isPrivate == isPrivate }

    fun choices(isPrivate: Boolean): NewsChoices = if (isPrivate) privateChoices ?: saved else saved

    /** Sources du catalogue auxquelles l'utilisateur n'est pas abonné. */
    fun others(mine: List<FeedSource>, catalog: List<FeedSource>): List<FeedSource> {
        val have = mine.map { it.url.lowercase() }.toSet()
        return catalog.filter { it.url.lowercase() !in have }
    }

    fun picked(isPrivate: Boolean, mine: List<FeedSource>, catalog: List<FeedSource>): List<FeedSource> {
        val c = choices(isPrivate)
        return (mine.filter { it.url !in c.off } + others(mine, catalog).filter { it.url in c.on }).distinctBy { it.url.lowercase() }
    }

    fun tickMine(isPrivate: Boolean, urls: Collection<String>, ticked: Boolean) {
        val c = choices(isPrivate)
        change(isPrivate, c.copy(off = if (ticked) c.off - urls.toSet() else c.off + urls))
    }

    fun tickOther(isPrivate: Boolean, url: String, ticked: Boolean) {
        val c = choices(isPrivate)
        change(isPrivate, c.copy(on = if (ticked) c.on + url else c.on - url))
    }

    private fun change(isPrivate: Boolean, c: NewsChoices) {
        if (isPrivate) {
            privateChoices = c
            return
        }
        saved = c
        try {
            NewsSearch.saveChoices(file, c)
        } catch (_: IOException) {
            toast(t("Choix des sources non enregistré"))
        }
    }

    /** Une seule recherche à la fois : la nouvelle annule la précédente. */
    fun search(words: String, isPrivate: Boolean, feeds: List<FeedSource>) {
        job?.cancel()
        val query = NewsSearch.Query(words)
        val start = NewsSearchState(words.trim(), isPrivate, feeds.size)
        state = when {
            query.isEmpty -> start.copy(note = t("Écrivez au moins un mot."))
            feeds.isEmpty() -> start.copy(note = t("Aucune source n'est cochée. Ouvrez « Choisir les sources »."))
            else -> start.copy(busy = true)
        }
        if (state?.busy != true) return
        job = scope.launch {
            reader.search(query, feeds) { p ->
                withContext(Dispatchers.Main) {
                    state = start.copy(done = p.done, hits = p.hits, bad = p.bad, busy = p.done < feeds.size)
                }
            }
        }
    }

    fun clear() {
        job?.cancel()
        state = null
    }

    /** Dernier onglet privé fermé : il ne reste rien de ses recherches ni de ses choix. */
    fun forgetPrivate() {
        privateChoices = null
        if (state?.isPrivate == true) clear()
    }
}
