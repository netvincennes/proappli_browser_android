package com.proappli.browser.data

import okhttp3.OkHttpClient
import okhttp3.Request
import org.itadaki.bzip2.BZip2InputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest

/** Modèle de reconnaissance (français, anglais, allemand, espagnol), installé à la première demande. Mêmes fichiers que core/transcribe.py. */
class SpeechModel(private val dir: File) {
    val model = File(dir, "model.int8.onnx")
    val tokens = File(dir, "tokens.txt")
    val voice = File(dir, "silero_vad.onnx")

    val ready get() = model.isFile && tokens.isFile && voice.isFile
    val installedBytes get() = dir.listFiles()?.sumOf { it.length() } ?: 0L

    fun remove() { dir.deleteRecursively() }

    /** Télécharge et vérifie. tell(pourcentage) ; 100 = préparation des fichiers. stop : vrai pour abandonner, ce qui est reçu est gardé. */
    fun install(http: OkHttpClient, tell: (Int) -> Unit, stop: () -> Boolean) {
        dir.mkdirs()
        if (dir.usableSpace < NEEDED) throw IOException(t("Il faut 400 Mo libres sur le téléphone."))
        if (!voice.isFile) fetch(http, VOICE, voice, {}, stop)
        if (!model.isFile || !tokens.isFile) {
            val pack = File(dir, "modele.tar.bz2")
            fetch(http, PACK, pack, { tell(min99(it)) }, stop)
            tell(100)
            try {
                pack.inputStream().buffered(1 shl 16).use { unpack(BZip2InputStream(it, false), dir, setOf(model.name, tokens.name), stop) }
            } finally {
                if (!stop()) pack.delete()
            }
        }
        if (!ready) throw IOException(t("L’installation n’est pas complète. Réessayez."))
    }

    private fun min99(n: Long) = (100 * n / PACK.size).toInt().coerceIn(0, 99)

    private fun fetch(http: OkHttpClient, f: Remote, to: File, tell: (Long) -> Unit, stop: () -> Boolean) {
        val part = File(to.path + ".part")
        if (part.length() > f.size) part.delete()
        var have = part.length()
        if (have < f.size) {
            val req = Request.Builder().url(BASE + f.path).apply { if (have > 0) header("Range", "bytes=$have-") }.build()
            http.newCall(req).execute().use { r ->
                if (!r.isSuccessful) throw IOException(t("Téléchargement impossible ({0}).", r.code))
                val more = r.code == 206
                if (!more) have = 0
                java.io.FileOutputStream(part, more).use { out ->
                    val input = r.body!!.byteStream()
                    val b = ByteArray(1 shl 16)
                    while (true) {
                        if (stop()) throw InterruptedException()
                        val n = input.read(b)
                        if (n < 0) break
                        out.write(b, 0, n)
                        have += n
                        if (have > f.size) throw IOException(t("Fichier inattendu."))
                        tell(have)
                    }
                }
            }
        }
        if (sha256(part) != f.sha) {
            if (part.length() >= f.size) part.delete()
            throw IOException(t("Le téléchargement est incomplet. Réessayez."))
        }
        if (!part.renameTo(to)) throw IOException(t("Écriture impossible."))
    }

    class Remote(val path: String, val size: Long, val sha: String)

    companion object {
        private const val BASE = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/"
        private const val NEEDED = 400_000_000L
        const val MEGABYTES = 104
        private val PACK = Remote("sherpa-onnx-nemo-fast-conformer-ctc-en-de-es-fr-14288-int8.tar.bz2", 102875642, "ea7434ecff117272a70b8a60b70cfc2f04b9b07553aa0ecb91065b69c7b91ec5")
        private val VOICE = Remote("silero_vad.onnx", 643854, "9e2449e1087496d8d4caba907f23e0bd3f78d91fa552479bb9c23ac09cbb1fd6")

        fun sha256(f: File): String {
            val d = MessageDigest.getInstance("SHA-256")
            if (f.isFile) f.inputStream().use { s -> val b = ByteArray(1 shl 16); while (true) { val n = s.read(b); if (n < 0) break; d.update(b, 0, n) } }
            return d.digest().joinToString("") { "%02x".format(it) }
        }

        /** Sort d'une archive tar les seuls fichiers voulus, d'après leur nom court (jamais leur chemin). */
        fun unpack(tar: InputStream, dir: File, wanted: Set<String>, stop: () -> Boolean = { false }) {
            val head = ByteArray(512)
            val b = ByteArray(1 shl 16)
            fun fill(a: ByteArray, len: Int): Boolean { var n = 0; while (n < len) { val k = tar.read(a, n, len - n); if (k < 0) return false; n += k }; return true }
            while (fill(head, 512) && head[0] != 0.toByte()) {
                val path = String(head, 0, 100, Charsets.UTF_8).substringBefore('\u0000')
                var left = String(head, 124, 12, Charsets.US_ASCII).trim(' ', '\u0000').ifEmpty { "0" }.toLongOrNull(8) ?: throw IOException(t("Archive illisible."))
                val pad = (512 - left % 512) % 512
                val file = head[156].toInt().let { it == 0 || it == '0'.code }
                val name = path.substringAfterLast('/')
                val out = if (file && name in wanted && "test_wavs" !in path) File(dir, "$name.tmp") else null
                val stream = out?.outputStream()
                try {
                    while (left > 0) {
                        if (stop()) throw InterruptedException()
                        val n = tar.read(b, 0, minOf(left, b.size.toLong()).toInt())
                        if (n < 0) throw IOException(t("Archive incomplète."))
                        stream?.write(b, 0, n)
                        left -= n
                    }
                } catch (e: Exception) {
                    stream?.close()
                    out?.delete()
                    throw e
                }
                stream?.close()
                if (out != null && !out.renameTo(File(dir, name))) throw IOException(t("Écriture impossible."))
                if (!fill(b, pad.toInt())) break
            }
        }
    }
}
