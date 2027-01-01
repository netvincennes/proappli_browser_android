package com.proappli.browser.browser

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.LruCache
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import com.proappli.browser.data.MediaFile
import com.proappli.browser.data.MediaLibrary
import com.proappli.browser.data.Picture
import com.proappli.browser.data.Pictures
import com.proappli.browser.data.UserFolder
import com.proappli.browser.data.WebImage
import com.proappli.browser.data.WebImages
import com.proappli.browser.data.t
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Ma musique (kind « music ») ou Mes vidéos (« videos ») : liste et lecteur. Appelé sur le fil principal. */
class LibraryController(
    private val context: Context, private val scope: CoroutineScope, val kind: String, private val files: FilesController,
    private val toast: (String) -> Unit, private val beforePlay: () -> Unit,
) {
    var items by mutableStateOf<List<MediaFile>>(emptyList())
        private set
    var busy by mutableStateOf(false)
        private set
    var status by mutableStateOf("")
        private set
    var query by mutableStateOf("")
    var shuffle by mutableStateOf(false)
    var loop by mutableStateOf(false)
    var now by mutableStateOf<MediaFile?>(null)
        private set
    var playing by mutableStateOf(false)
        private set
    var position by mutableStateOf(0L)
        private set
    var length by mutableStateOf(0L)
        private set
    var ratio by mutableStateOf(16f / 9f)
        private set
    var player: ExoPlayer? by mutableStateOf(null)
        private set
    private var job: Job? = null
    private var clock: Job? = null
    private var bad = 0

    fun load() {
        val f = files.folder
        if (f == null) { files.open(); return }
        job?.cancel()
        busy = items.isEmpty()
        job = scope.launch {
            val l = withContext(FilesController.IO) { MediaLibrary.list(f, kind) }
            busy = false
            status = if (l == null) t("Votre dossier est introuvable.") else ""
            items = l ?: emptyList()
        }
    }

    fun shown(): List<MediaFile> = query.trim().let { q ->
        if (q.isEmpty()) items else com.proappli.browser.data.Iptv.plain(q).split(' ').let { w -> items.filter { m -> com.proappli.browser.data.Iptv.plain(m.folder + " " + m.title).let { t -> w.all { it in t } } } }
    }

    fun playAll() { val l = shown(); if (l.isNotEmpty()) play(if (shuffle) l.random() else l[0]) }

    fun play(m: MediaFile) {
        beforePlay()
        val uri = files.uri(m.path) ?: run { toast(t("Ce fichier n’existe plus.")); load(); return }
        now = m
        status = ""
        val p = player ?: build().also { player = it }
        p.setMediaItem(MediaItem.fromUri(uri))
        p.prepare()
        p.play()
        clock?.cancel()
        clock = scope.launch {
            while (isActive) {
                position = p.currentPosition.coerceAtLeast(0)
                length = p.duration.takeIf { it != C.TIME_UNSET } ?: 0
                delay(500)
            }
        }
    }

    fun step(n: Int) {
        val l = shown().ifEmpty { items }
        val i = MediaLibrary.next(l.size, l.indexOfFirst { it.path == now?.path }, n, shuffle, loop) { (0 until it).random() }
        if (i >= 0) play(l[i]) else { player?.pause(); status = t("Fin de la liste.") }
    }

    fun toggle() { player?.let { if (it.isPlaying) it.pause() else { if (it.playbackState == Player.STATE_ENDED) it.seekTo(0); it.play() } } }

    fun seek(ms: Long) { player?.seekTo(ms); position = ms }

    private fun build(): ExoPlayer = ExoPlayer.Builder(context).build().apply {
        setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(if (kind == "music") C.AUDIO_CONTENT_TYPE_MUSIC else C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
        setHandleAudioBecomingNoisy(true)
        addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying; if (isPlaying) bad = 0 }
            override fun onPlaybackStateChanged(state: Int) { if (state == Player.STATE_ENDED && now != null) step(1) }
            override fun onPlayerError(error: PlaybackException) {
                val m = now ?: return
                status = t("Ce téléphone ne sait pas lire « {0} ». Essayez « Ouvrir avec… ».", m.title)
                if (++bad < 4 && shown().size > 1 && !loop) scope.launch { delay(1500); if (now === m) step(1) }
            }
            override fun onVideoSizeChanged(size: VideoSize) { if (size.width > 0 && size.height > 0) ratio = size.width * size.pixelWidthHeightRatio / size.height }
        })
    }

    fun stop() {
        clock?.cancel()
        now = null
        playing = false
        position = 0
        length = 0
        player?.release()
        player = null
    }

    /** Écran éteint ou autre application : la vidéo se met en pause. */
    fun pause() { player?.pause() }

    fun add(uris: List<Uri>) {
        if (uris.isEmpty()) return
        busy = true
        scope.launch {
            val types = if (kind == "music") MediaLibrary.AUDIO else MediaLibrary.VIDEO
            val n = files.copyIn(uris, kind) { MediaLibrary.ext(it) in types }
            busy = false
            toast(t("{0} fichier(s) ajouté(s). Les originaux restent à leur place.", n))
            load()
        }
    }

    fun delete(m: MediaFile) {
        if (now?.path == m.path) stop()
        val f = files.folder ?: return
        scope.launch {
            val ok = withContext(FilesController.IO) { f.tree.delete(m.path) }
            toast(if (ok) t("Effacé.") else t("Impossible d’effacer ce fichier."))
            load()
        }
    }

    fun rename(m: MediaFile, name: String) {
        if (now?.path == m.path) stop()
        val f = files.folder ?: return
        scope.launch {
            val dir = m.path.substringBeforeLast('/')
            val ok = withContext(FilesController.IO) { f.tree.rename(m.path, f.freeName(dir, UserFolder.cleanName(name, m.title) + "." + MediaLibrary.ext(m.path))) }
            toast(if (ok) t("Renommé.") else t("Impossible de renommer ce fichier."))
            load()
        }
    }
}

/** Mes images (pb://images) : albums, étiquettes, descriptions, visionneuse, images libres du web. Appelé sur le fil principal. */
class ImagesController(private val context: Context, private val scope: CoroutineScope, profile: File, private val files: FilesController, private val toast: (String) -> Unit) {
    private val cache = File(profile, "pictures_cache.json")
    private val http by lazy { OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(40, TimeUnit.SECONDS).build() }
    private val web by lazy { WebImages(http) }
    private val gate = Semaphore(4)
    private val thumbs = object : LruCache<String, Bitmap>(24 * 1024) { override fun sizeOf(key: String, value: Bitmap) = value.byteCount / 1024 }
    private var job: Job? = null

    var all by mutableStateOf<List<Picture>>(emptyList())
        private set
    var albums by mutableStateOf<List<String>>(emptyList())
        private set
    var album by mutableStateOf("")
        private set
    var tag by mutableStateOf("")
    var query by mutableStateOf("")
    var busy by mutableStateOf(false)
        private set
    var status by mutableStateOf("")
        private set
    var chosen by mutableStateOf<Set<String>>(emptySet())
    /** Image affichée en grand ; vide : la grille. */
    var viewed by mutableStateOf("")

    fun load() {
        val f = files.folder
        if (f == null) { files.open(); return }
        job?.cancel()
        busy = true
        job = scope.launch {
            val me = this
            val r = withContext(FilesController.IO) { runCatching { Pictures(f, cache).let { it.all { !me.isActive } to it.albums() } } }
            busy = false
            r.onSuccess { (l, a) ->
                all = l
                albums = a
                status = ""
                if (album !in a) album = ""
                chosen = chosen.intersect(l.map { it.path }.toSet())
                if (l.none { it.path == viewed }) viewed = ""
            }.onFailure { status = it.message ?: t("Lecture impossible.") }
        }
    }

    fun show(a: String) { album = a; tag = ""; chosen = emptySet() }

    fun tags(): List<String> = all.flatMap { it.tags }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }.take(40)

    /** Une recherche ou une étiquette porte sur tous les albums. */
    fun shown(): List<Picture> = when {
        query.isNotBlank() -> all.filter { Pictures.matches(it, query.trim()) }
        tag.isNotEmpty() -> all.filter { tag in it.tags }
        else -> all.filter { it.album == album }
    }

    fun back(): Boolean {
        when {
            viewed.isNotEmpty() -> viewed = ""
            found != null -> found = null
            chosen.isNotEmpty() -> chosen = emptySet()
            query.isNotEmpty() || tag.isNotEmpty() -> { query = ""; tag = "" }
            album.isNotEmpty() -> album = album.substringBeforeLast('/', "")
            else -> return false
        }
        return true
    }

    private fun change(ok: String, work: (Pictures, UserFolder) -> Unit) {
        val f = files.folder ?: return
        busy = true
        scope.launch {
            val e = withContext(FilesController.IO) { runCatching { work(Pictures(f, cache), f) }.exceptionOrNull() }
            toast(if (e == null) ok else e.message ?: t("Cela a échoué."))
            load()
        }
    }

    fun newAlbum(name: String) { val parent = album; change(t("Album créé.")) { p, _ -> p.newAlbum(parent, name) } }

    fun edit(p: Picture, tags: String, text: String) = change(t("Enregistré.")) { s, _ -> s.edit(listOf(p.key), tags = Pictures.splitTags(tags), text = text) }

    private fun picked(): List<Picture> = all.filter { it.path in chosen }

    fun addTags(tags: String) { val l = picked(); change(t("Étiquettes ajoutées à {0} image(s).", l.size)) { s, _ -> s.edit(l.map { it.key }, add = Pictures.splitTags(tags)) } }

    fun move(l: List<Picture>, to: String) = change(t("{0} image(s) déplacée(s).", l.size)) { s, _ -> l.forEach { s.move(it, to) } }

    fun moveChosen(to: String) = move(picked(), to)

    fun delete(l: List<Picture>) = change(t("{0} image(s) effacée(s).", l.size)) { _, f ->
        if (l.count { f.tree.delete(it.path) } < l.size) throw IOException(t("Certaines images n’ont pas pu être effacées."))
    }

    fun deleteChosen() = delete(picked())

    fun add(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val dir = "${Pictures.ROOT}/$album".trimEnd('/')
        busy = true
        scope.launch {
            val n = files.copyIn(uris, dir) { MediaLibrary.ext(it) in MediaLibrary.IMAGE }
            toast(t("{0} image(s) ajoutée(s). Les originaux restent à leur place.", n))
            load()
        }
    }

    fun shareChosen() = share(picked())

    fun share(l: List<Picture>) {
        val uris = ArrayList(l.mapNotNull { files.uri(it.path) })
        if (uris.isEmpty()) return
        val i = Intent(if (uris.size == 1) Intent.ACTION_SEND else Intent.ACTION_SEND_MULTIPLE).setType("image/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        if (uris.size == 1) i.putExtra(Intent.EXTRA_STREAM, uris[0]) else i.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
        i.clipData = ClipData.newRawUri("", uris[0]).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
        try { context.startActivity(Intent.createChooser(i, t("Partager")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) { toast(t("Partage impossible.")) }
    }

    // ---- affichage ----

    /** Image réduite à px ; null : format que ce téléphone ne sait pas lire. */
    suspend fun bitmap(path: String, px: Int, video: Boolean = false): Bitmap? {
        val id = "$px:$path"
        thumbs.get(id)?.let { return it }
        val uri = files.uri(path) ?: return null
        val b = gate.withPermit { withContext(Dispatchers.IO) { runCatching { if (video) frame(uri, px) else decode(uri, px) }.getOrNull() } } ?: return null
        if (px <= THUMB) thumbs.put(id, b)
        return b
    }

    private fun decode(uri: Uri, px: Int): Bitmap? {
        val cr = context.contentResolver
        if (Build.VERSION.SDK_INT >= 28) return ImageDecoder.decodeBitmap(ImageDecoder.createSource(cr, uri)) { d, info, _ ->
            val k = px.toFloat() / maxOf(info.size.width, info.size.height)
            if (k < 1) d.setTargetSize((info.size.width * k).toInt().coerceAtLeast(1), (info.size.height * k).toInt().coerceAtLeast(1))
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
        o.inSampleSize = Integer.highestOneBit(maxOf(1, maxOf(o.outWidth, o.outHeight) / px))
        o.inJustDecodeBounds = false
        return cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
    }

    private fun frame(uri: Uri, px: Int): Bitmap? {
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(context, uri)
            if (Build.VERSION.SDK_INT >= 27) r.getScaledFrameAtTime(1_000_000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, px, px) else r.getFrameAtTime(1_000_000)
        } finally { r.release() }
    }

    // ---- images libres du web ----

    /** Résultats ; null : pas de recherche ouverte. Les mots cherchés restent en mémoire. */
    var found by mutableStateOf<List<WebImage>?>(null)
        private set
    var more by mutableStateOf(false)
        private set
    var webBusy by mutableStateOf(false)
        private set
    var webStatus by mutableStateOf("")
        private set
    var saved by mutableStateOf<Set<String>>(emptySet())
        private set
    private var words = ""
    private var page = 1
    private var webJob: Job? = null

    fun searchWeb(q: String) { words = q.trim(); page = 1; found = emptyList(); more = false; saved = emptySet(); fetch() }

    fun nextPage() { page++; fetch() }

    private fun fetch() {
        webJob?.cancel()
        webBusy = true
        webStatus = t("Recherche…")
        webJob = scope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { web.search(words, page) } }
            webBusy = false
            r.onSuccess { (l, m) ->
                found = (found ?: return@onSuccess) + l
                more = m
                webStatus = if (found!!.isEmpty()) t("Aucune image libre trouvée.") else t("{0} image(s) affichée(s).", found!!.size)
            }.onFailure { webStatus = t("Recherche impossible. Vérifiez Internet, puis réessayez.") }
        }
    }

    suspend fun webThumb(w: WebImage): Bitmap? {
        thumbs.get(w.thumb)?.let { return it }
        val b = gate.withPermit { withContext(Dispatchers.IO) { runCatching { web.thumb(w.thumb).let { BitmapFactory.decodeByteArray(it, 0, it.size) } }.getOrNull() } } ?: return null
        thumbs.put(w.thumb, b)
        return b
    }

    private val refused = HashSet<String>()

    /** Image d'une annonce ou d'un message, réduite à px ; null : illisible. */
    suspend fun remote(url: String, px: Int): Bitmap? {
        val id = "$px:$url"
        thumbs.get(id)?.let { return it }
        if (!url.startsWith("https://") || url in refused) return null
        val b = gate.withPermit {
            withContext(Dispatchers.IO) {
                runCatching {
                    val d = web.image(url)
                    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(d, 0, d.size, o)
                    o.inSampleSize = Integer.highestOneBit(maxOf(1, maxOf(o.outWidth, o.outHeight) / px))
                    o.inJustDecodeBounds = false
                    BitmapFactory.decodeByteArray(d, 0, d.size, o)
                }.getOrNull()
            }
        }
        if (b == null) refused.add(url) else thumbs.put(id, b)
        return b
    }

    fun saveWeb(w: WebImage) {
        val f = files.folder ?: return
        val to = album
        webStatus = t("Enregistrement de « {0} »…", w.title)
        scope.launch {
            val r = runCatching {
                val (data, ext) = withContext(Dispatchers.IO) { web.download(w) }
                withContext(FilesController.IO) { Pictures(f, cache).add(data, w.title.replace('.', ' ') + "." + ext, to, w.title, w.credit()) }
            }
            r.onSuccess { saved = saved + w.url; webStatus = t("Enregistré : ") + it; load() }.onFailure { webStatus = it.message ?: t("Enregistrement impossible.") }
        }
    }

    companion object { const val THUMB = 360 }
}
