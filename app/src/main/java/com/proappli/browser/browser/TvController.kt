package com.proappli.browser.browser

import com.proappli.browser.data.I18n
import com.proappli.browser.data.t
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.proappli.browser.data.Iptv
import com.proappli.browser.data.TvChannel
import com.proappli.browser.data.TvException
import com.proappli.browser.data.TvSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File

/** Télévision en direct (pb://tv) : listes, vérification des flux et lecture. Appelé sur le fil principal. */
class TvController(
    private val context: Context, private val scope: CoroutineScope, profile: File,
    private val toast: (String) -> Unit, private val beforePlay: () -> Unit,
) {
    private val store = Iptv.Store(profile)
    private var loaded = false
    private var loading: Job? = null
    private var checking: Job? = null

    val sources = mutableStateListOf<TvSource>()
    val channels = mutableStateListOf<TvChannel>()
    /** Clé de chaîne -> le flux répond. Absente : pas encore vérifiée. */
    val works = mutableStateMapOf<String, Boolean>()
    val favorites = mutableStateMapOf<String, Boolean>()
    var source by mutableStateOf("FR")
        private set
    var busy by mutableStateOf(false)
        private set
    var status by mutableStateOf("")
        private set
    var tonight by mutableStateOf(false)
    var query by mutableStateOf("")
        private set

    var playing by mutableStateOf<TvChannel?>(null)
        private set
    var playStatus by mutableStateOf("")
        private set
    var ratio by mutableStateOf(16f / 9f)
        private set
    var muted by mutableStateOf(false)
        private set
    private var left: List<String> = emptyList()
    private var url = ""
    private var timer: Job? = null

    var player: ExoPlayer? by mutableStateOf(null)
        private set

    fun open() {
        if (loaded) return
        loaded = true
        busy = true
        scope.launch {
            withContext(Dispatchers.IO) { store.load() }
            source = store.country
            refreshSources(emptyList())
            show(source)
            val c = withContext(Dispatchers.IO) { store.countries() }
            refreshSources(c)
        }
    }

    private var countries: List<TvSource> = emptyList()

    private fun refreshSources(c: List<TvSource>) {
        if (c.isNotEmpty()) countries = c
        sources.clear()
        sources.add(TvSource("favs", t("★ Mes favoris"), t("Mes choix")))
        sources.add(TvSource("mine", t("Mes chaînes ajoutées"), t("Mes choix")))
        store.lists.forEach { sources.add(TvSource("l:" + it.first, it.second, t("Mes choix"))) }
        Iptv.PACKS.forEach { (code, p) -> sources.add(TvSource(code, I18n.text(p.first), I18n.text(p.second))) }
        sources.addAll(countries)
        favorites.clear()
        store.favs.forEach { favorites[it.key] = true }
    }

    fun sourceLabel() = sources.firstOrNull { it.code == source }?.label ?: source

    fun show(src: String, private: Boolean = false) {
        source = src
        query = ""
        if (Regex("[A-Z]{2}").matches(src) && store.country != src && !private) {
            store.country = src
            scope.launch(Dispatchers.IO) { runCatching { store.save() } }
        }
        loading?.cancel()
        checking?.cancel()
        channels.clear()
        busy = true
        status = t("Chargement des chaînes…")
        loading = scope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { store.channels(src) } }
            busy = false
            r.onSuccess { l ->
                channels.addAll(l)
                status = if (l.isEmpty()) t("Rien ici pour le moment. Ajoutez une chaîne en favori avec ★, ou un flux en bas de la page.") else ""
                check(l)
            }.onFailure { status = (it as? TvException)?.message ?: t("Aucune chaîne libre connue ici, ou liste inaccessible.") }
        }
    }

    fun search(q: String) {
        query = q
        checking?.cancel()
        checking = scope.launch {       // les chaînes trouvées sont vérifiées en premier
            delay(700)
            check(visible(true))
        }
    }

    /** Chaînes à afficher : filtrées, sans celles qui ne répondent pas. */
    fun visible(all: Boolean = false): List<TvChannel> =
        Iptv.search(channels, query).filter { all || works[it.key] != false || playing?.key == it.key }

    private fun check(list: List<TvChannel>) {
        checking?.cancel()
        val part = list.take(MAX_CHECK)
        works.putAll(part.mapNotNull { c -> store.state(c)?.let { c.key to it } })
        val todo = part.filter { store.state(it) == null }
        if (todo.isEmpty()) {
            count(part, 0)
            return
        }
        checking = scope.launch {
            val gate = Semaphore(8)
            var rest = todo.size
            count(part, rest)
            todo.map { c ->
                launch {
                    val ok = gate.withPermit { withContext(Dispatchers.IO) { store.check(c) } }
                    works[c.key] = ok
                    rest--
                    if (rest % 10 == 0) count(part, rest)
                }
            }.forEach { it.join() }
            count(part, 0)
            withContext(Dispatchers.IO) { store.saveChecked() }
        }
    }

    private fun count(list: List<TvChannel>, rest: Int) {
        if (list.isEmpty()) return
        val good = list.count { works[it.key] == true }
        status = t("{0} chaîne(s) en marche sur {1}", good, list.size) +
            (if (channels.size > list.size && query.isEmpty()) t(" vérifiées ({0} dans la liste ; cherchez un mot pour les autres)", channels.size) else "") +
            if (rest > 0) t(". Vérification : encore {0}.", rest) else "."
    }

    fun toggleFavorite(c: TvChannel, private: Boolean) {
        if (private) { toast(t("En navigation privée, rien n’est enregistré.")); return }
        val on = store.toggleFavMemory(c)
        if (on) favorites[c.key] = true else favorites.remove(c.key)
        if (source == "favs") { channels.clear(); channels.addAll(store.favs) }
        scope.launch(Dispatchers.IO) { runCatching { store.save() } }
        toast(if (on) t("{0} : ajoutée aux favoris", c.name) else t("{0} : retirée des favoris", c.name))
    }

    fun add(name: String, address: String, private: Boolean, done: () -> Unit) {
        if (private) { toast(t("En navigation privée, rien n’est enregistré.")); return }
        status = t("Vérification de l’adresse…")
        scope.launch {
            withContext(Dispatchers.IO) { runCatching { store.add(name, address) } }
                .onSuccess { (where, n) -> refreshSources(emptyList()); toast(t("Ajouté : {0} chaîne(s)", n)); done(); show(where) }
                .onFailure { status = it.message ?: t("Ajout impossible"); toast(status) }
        }
    }

    /** Retire une chaîne ajoutée, ou la liste affichée. */
    fun remove(c: TvChannel?) {
        if (c != null) store.mine.removeAll { it.second in c.urls } else store.lists.removeAll { "l:" + it.first == source }
        scope.launch(Dispatchers.IO) { runCatching { store.save() } }
        refreshSources(emptyList())
        show(if (c != null) "mine" else store.country)
    }

    // ---- lecture ----

    fun play(c: TvChannel) {
        beforePlay()
        playing = c
        left = store.best(c)
        next()
    }

    /** Chaîne suivante ou précédente de la liste affichée. */
    fun zap(step: Int) {
        val l = visible()
        val i = l.indexOfFirst { it.key == playing?.key }
        l.getOrNull(i + step)?.let { play(it) }
    }

    private fun next() {
        val c = playing ?: return
        timer?.cancel()
        url = left.firstOrNull() ?: run {
            works[c.key] = false
            player?.stop()
            playStatus = t("{0} ne répond pas en ce moment.", c.name)
            return
        }
        left = left.drop(1)
        playStatus = t("Connexion…")
        val p = player ?: build().also { player = it }
        p.setMediaItem(
            MediaItem.Builder().setUri(url).apply { if (".m3u8" in url || "." !in url.substringAfterLast('/')) setMimeType("application/x-mpegURL") }.build()
        )
        p.prepare()
        p.play()
        val mine = url
        timer = scope.launch {
            delay(20_000)
            if (mine == url && player?.playbackState != Player.STATE_READY) failed()
        }
    }

    private fun failed() {
        store.mark(url, false)
        next()
    }

    @OptIn(UnstableApi::class)
    private fun build(): ExoPlayer {
        val http = DefaultHttpDataSource.Factory().setUserAgent(Iptv.AGENT).setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(10_000).setReadTimeoutMs(12_000)
        val p = ExoPlayer.Builder(context).setMediaSourceFactory(DefaultMediaSourceFactory(DefaultDataSource.Factory(context, http))).build()
        p.setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
        p.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (playing == null) return
                when (state) {
                    Player.STATE_READY -> { timer?.cancel(); store.mark(url, true); playing?.let { works[it.key] = true }; playStatus = t("En direct") }
                    Player.STATE_BUFFERING -> if (playStatus == t("En direct")) playStatus = t("Chargement…")
                    Player.STATE_ENDED -> failed()
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                if (playing == null) return
                if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {      // trop de retard : revenir au direct
                    player?.seekToDefaultPosition()
                    player?.prepare()
                } else {
                    failed()
                }
            }

            override fun onVideoSizeChanged(size: VideoSize) {
                if (size.width > 0 && size.height > 0) ratio = size.width * size.pixelWidthHeightRatio / size.height
            }
        })
        p.volume = if (muted) 0f else 1f
        return p
    }

    fun toggleMute() {
        muted = !muted
        player?.volume = if (muted) 0f else 1f
    }

    fun stop() {
        timer?.cancel()
        playing = null
        playStatus = ""
        left = emptyList()
        player?.release()
        player = null
    }

    /** L'application passe en arrière-plan : la télévision s'arrête, elle ne consomme plus de données. */
    fun pause() { player?.stop() }

    fun resume() {
        if (playing != null) player?.run { seekToDefaultPosition(); prepare(); play() }
    }

    fun shutdown() {
        loading?.cancel()
        checking?.cancel()
        stop()
    }

    // ---- logos ----

    private val logos = LruCache<String, Bitmap>(300)
    private val noLogo = HashSet<String>()
    private val logoGate = Semaphore(4)

    suspend fun logo(address: String): Bitmap? {
        if (address.isEmpty() || address in noLogo) return null
        logos.get(address)?.let { return it }
        val b = logoGate.withPermit {
            withContext(Dispatchers.IO) {
                runCatching {
                    val data = Iptv.read(Iptv.connect(address, 8000), 800_000, false)
                    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(data, 0, data.size, o)
                    o.inSampleSize = maxOf(1, maxOf(o.outWidth, o.outHeight) / 200)
                    o.inJustDecodeBounds = false
                    BitmapFactory.decodeByteArray(data, 0, data.size, o)
                }.getOrNull()
            }
        }
        if (b == null) noLogo.add(address) else logos.put(address, b)
        return b
    }

    private companion object {
        const val MAX_CHECK = 300
    }
}
