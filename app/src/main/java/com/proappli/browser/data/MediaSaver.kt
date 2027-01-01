package com.proappli.browser.data

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.security.MessageDigest

/** Vidéo (.mp4) ou son (.m4a) d'une page, avec yt-dlp. Sans ffmpeg : Android assemble lui-même l'image et le son. */
class MediaSaver(private val context: Context, private val http: OkHttpClient) {
    private val tool = File(context.noBackupFilesDir, "youtubedl-android/yt-dlp/yt-dlp")
    private val stamp = File(context.noBackupFilesDir, "yt-dlp-date")

    /** Les sites changent souvent : yt-dlp est mis à jour depuis sa page officielle, au plus une fois par semaine ; empreinte vérifiée. */
    private fun update(force: Boolean): Boolean {
        val age = System.currentTimeMillis() - stamp.lastModified()
        if (tool.exists() && stamp.exists() && age in 0..(if (force) HOUR else 7 * 24 * HOUR)) return false
        fun get(name: String): ByteArray = http.newCall(Request.Builder().url("https://github.com/yt-dlp/yt-dlp/releases/latest/download/$name").build()).execute().use { r ->
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
            r.body!!.bytes()
        }
        return try {
            val sum = String(get("SHA2-256SUMS")).lines().firstOrNull { it.endsWith("  yt-dlp") }?.substringBefore(' ') ?: return false
            val data = get("yt-dlp")
            if (MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) } != sum) return false
            val tmp = File(tool.parentFile!!.apply { mkdirs() }, "yt-dlp.new")
            tmp.writeBytes(data)
            if (!tmp.renameTo(tool)) return false
            stamp.writeText(sum)
            true
        } catch (_: IOException) {
            false       // on garde la version présente
        }
    }

    /** Fichiers préparés dans work. progress(-1..100). Lève IOException avec une phrase claire. */
    fun run(url: String, cookies: String, audio: Boolean, work: File, id: String, step: (String, Int) -> Unit, stopped: () -> Boolean): List<File> {
        step(t("Préparation…"), -1)
        try { YoutubeDL.getInstance().init(context) } catch (e: Exception) { android.util.Log.w("enregistrer", e); throw IOException(t("L’enregistrement des vidéos ne marche pas sur ce téléphone.")) }
        update(false)
        var error = attempt(url, cookies, audio, work, id, step, stopped)
        if (error != null && !stopped() && PageSave.why(error) != PageSave.why("no video") && update(true)) error = attempt(url, cookies, audio, work, id, step, stopped)
        if (stopped()) throw InterruptedException()
        if (error != null) throw IOException(PageSave.why(error))
        step(t("Assemblage…"), -1)
        return assemble(work, audio)
    }

    /** null : réussi ; sinon le message de yt-dlp. */
    private fun attempt(url: String, cookies: String, audio: Boolean, work: File, id: String, step: (String, Int) -> Unit, stopped: () -> Boolean): String? {
        if (stopped()) throw InterruptedException()
        work.listFiles()?.forEach { it.delete() }
        val jar = File(context.cacheDir, "$id.txt")
        try {
            val r = YoutubeDLRequest(url)
            for (o in listOf("--ignore-config", "--no-playlist", "--no-mtime", "--no-cache-dir")) r.addOption(o)
            r.addOption("--playlist-items", "1:20")
            r.addOption("--js-runtimes", "quickjs:" + context.applicationInfo.nativeLibraryDir + "/libqjs.so")
            r.addOption("-S", "vcodec:h264,res:1080,acodec:aac")
            r.addOption("-f", if (audio) "ba[acodec^=mp4a]/ba/b" else "bv*[vcodec^=avc1]+ba[acodec^=mp4a]/b[ext=mp4]/bv*+ba/b")
            // « numéro.piste.extension » : le nom lisible est donné ensuite par l'application.
            r.addOption("-o", work.path + "/%(playlist_index|1)s.%(format_id)s.%(ext)s")
            if (cookies.isNotEmpty()) { jar.writeText(cookies); r.addOption("--cookies", jar.path) }
            YoutubeDL.getInstance().execute(r, id) { p, _, _ -> step(t("Téléchargement"), if (p in 0f..100f) p.toInt() else -1) }
            return if (media(work).isEmpty()) "no video" else null
        } catch (e: YoutubeDL.CanceledException) {
            throw InterruptedException()
        } catch (e: InterruptedException) {
            throw e
        } catch (e: Exception) {
            if (stopped()) throw InterruptedException()
            android.util.Log.w("enregistrer", "yt-dlp : " + e.message?.takeLast(400))
            return e.message ?: "?"
        } finally {
            jar.delete()
        }
    }

    fun stop(id: String) { YoutubeDL.getInstance().destroyProcessById(id) }

    private fun media(work: File) = work.listFiles()?.filter { it.isFile && it.length() > 0 && it.extension !in setOf("part", "ytdl", "json", "txt") }?.sortedBy { it.name } ?: emptyList()

    /** Une vidéo complète reste telle quelle ; image et son séparés, ou flux MPEG-TS, sont réunis en MP4, sans perte. */
    private fun assemble(work: File, audio: Boolean): List<File> = media(work).groupBy { it.name.substringBefore('.') }.toSortedMap(compareBy { it.toIntOrNull() ?: 0 }).map { (n, parts) ->
        val out = File(work, "$n.fin." + if (audio) "m4a" else "mp4")
        val whole = parts.singleOrNull()
        val kinds = parts.map { tracks(it) }
        when {
            whole != null && !audio && !isTs(whole) -> whole
            whole != null && audio && "video" !in kinds[0] && !isTs(whole) -> whole
            else -> try {
                mux(parts, out, audio)
                parts.forEach { it.delete() }
                out
            } catch (e: Exception) {
                android.util.Log.w("enregistrer", e)
                whole ?: throw IOException(t("Image et son n’ont pas pu être réunis sur ce téléphone."))
            }
        }
    }

    private fun isTs(f: File) = f.inputStream().use { it.read() } == 0x47

    private fun tracks(f: File): Set<String> {
        val x = MediaExtractor()
        return try {
            x.setDataSource(f.path)
            (0 until x.trackCount).mapNotNull { x.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.substringBefore('/') }.toSet()
        } catch (_: Exception) { emptySet() } finally { x.release() }
    }

    private fun mux(parts: List<File>, out: File, audioOnly: Boolean) {
        val m = MediaMuxer(out.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        val xs = ArrayList<Pair<MediaExtractor, Int>>()
        var started = false
        try {
            var size = 1 shl 20
            val seen = HashSet<String>()
            for (f in parts) {
                val probe = MediaExtractor().apply { setDataSource(f.path) }
                val n = probe.trackCount
                val formats = (0 until n).map { probe.getTrackFormat(it) }
                probe.release()
                formats.forEachIndexed { i, fmt ->
                    val kind = fmt.getString(MediaFormat.KEY_MIME)!!.substringBefore('/')
                    if ((kind == "audio" || (kind == "video" && !audioOnly)) && seen.add(kind)) {
                        val x = MediaExtractor().apply { setDataSource(f.path); selectTrack(i) }
                        if (fmt.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) size = maxOf(size, fmt.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE))
                        if (kind == "video" && fmt.containsKey(MediaFormat.KEY_ROTATION)) m.setOrientationHint(fmt.getInteger(MediaFormat.KEY_ROTATION))
                        xs += x to m.addTrack(fmt)
                    }
                }
            }
            if (xs.isEmpty()) throw IOException(t("aucune piste"))
            m.start()
            started = true
            val buf = ByteBuffer.allocate(size)
            val info = MediaCodec.BufferInfo()
            val first = xs.minOf { it.first.sampleTime.coerceAtLeast(0) }
            // La piste la plus en retard d'abord : image et son restent entremêlés dans le fichier.
            while (true) {
                val (x, t) = xs.filter { it.first.sampleTime >= 0 }.minByOrNull { it.first.sampleTime } ?: break
                buf.clear()
                val n = x.readSampleData(buf, 0)
                if (n < 0) break
                info.set(0, n, x.sampleTime - first, if (x.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
                m.writeSampleData(t, buf, info)
                x.advance()
            }
        } finally {
            xs.forEach { it.first.release() }
            try { if (started) m.stop() } finally { m.release() }
        }
    }

    private companion object { const val HOUR = 3_600_000L }
}
