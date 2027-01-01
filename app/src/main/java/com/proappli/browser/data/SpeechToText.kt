package com.proappli.browser.data

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.util.Log
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineNemoEncDecCtcModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.SileroVadModelConfig
import com.k2fsa.sherpa.onnx.Vad
import com.k2fsa.sherpa.onnx.VadModelConfig
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Transcription d'un son ou d'une vidéo, entièrement sur l'appareil. À appeler hors du fil principal. */
class SpeechToText(private val context: Context, private val files: SpeechModel) {

    fun run(uri: Uri, tell: (Int) -> Unit, stop: () -> Boolean): List<SpeechLine> {
        val rows = ArrayList<SpeechLine>()
        val begin = System.nanoTime()
        var heard = 0L
        var watch = 0L
        var write = 0L
        val vad = Vad(config = VadModelConfig(
            // Longs morceaux : réglages mesurés sur l'ordinateur (98 % de mots justes, contre 85 % avec ceux d'origine).
            sileroVadModelConfig = SileroVadModelConfig(model = files.voice.path, threshold = .5f, minSilenceDuration = 2.5f, minSpeechDuration = .1f, windowSize = WINDOW, maxSpeechDuration = 30f),
            sampleRate = RATE, numThreads = 1,
        ))
        try {
            val ear = OfflineRecognizer(config = OfflineRecognizerConfig(
                featConfig = FeatureConfig(sampleRate = RATE, featureDim = 80),
                modelConfig = OfflineModelConfig(
                    nemo = OfflineNemoEncDecCtcModelConfig(model = files.model.path), tokens = files.tokens.path,
                    numThreads = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, 4),
                ),
            ))
            try {
                fun listen() {
                    while (!vad.empty()) {
                        if (stop()) throw InterruptedException()
                        val part = vad.front()
                        vad.pop()
                        val s = ear.createStream()
                        try {
                            val t = System.nanoTime()
                            s.acceptWaveform(part.samples, RATE)
                            ear.decode(s)
                            write += System.nanoTime() - t
                            val text = ear.getResult(s).text.trim()
                            if (text.isNotEmpty()) rows.add(SpeechLine((part.start.toDouble() / RATE - LEAD).coerceAtLeast(0.0), text))
                        } finally {
                            s.release()
                        }
                    }
                }
                val win = FloatArray(WINDOW)
                var filled = 0
                fun hear(x: FloatArray) {
                    var i = 0
                    while (i < x.size) {
                        val n = minOf(WINDOW - filled, x.size - i)
                        System.arraycopy(x, i, win, filled, n)
                        filled += n
                        i += n
                        if (filled == WINDOW) {
                            val t = System.nanoTime()
                            vad.acceptWaveform(win.copyOf())
                            watch += System.nanoTime() - t
                            heard += WINDOW
                            filled = 0
                            listen()
                        }
                    }
                }
                // Silence ajouté avant et après : sans lui, le premier mot est perdu quand on parle tout de suite.
                val quiet = FloatArray((LEAD * RATE).toInt())
                hear(quiet)
                decode(uri, tell, stop, ::hear)
                hear(quiet)
                vad.flush()
                listen()
                Log.i("transcription", "son ${heard / RATE} s, durée ${(System.nanoTime() - begin) / 1_000_000_000} s, repérage de la voix ${watch / 1_000_000_000} s, écriture ${write / 1_000_000_000} s")
            } finally {
                ear.release()
            }
        } finally {
            vad.release()
        }
        return rows
    }

    /** Lit la piste son avec les décodeurs d'Android et la donne en mono, 16 000 Hz. */
    private fun decode(uri: Uri, tell: (Int) -> Unit, stop: () -> Boolean, hear: (FloatArray) -> Unit) {
        val ex = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            try { ex.setDataSource(context, uri, null) } catch (_: Exception) { throw IOException(t("Ce fichier ne peut pas être lu par ce téléphone.")) }
            val track = (0 until ex.trackCount).firstOrNull { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true }
                ?: throw IOException(t("Ce fichier n’a pas de son."))
            ex.selectTrack(track)
            val format = ex.getTrackFormat(track)
            val length = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else 0L
            val c = try {
                MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!).also { codec = it; it.configure(format, null, null, 0); it.start() }
            } catch (_: Exception) {
                throw IOException(t("Ce format de son n’est pas lu par ce téléphone."))
            }
            var rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            var float = false
            var res = Resampler(rate)
            val info = MediaCodec.BufferInfo()
            var ended = false
            var shown = -1
            while (true) {
                if (stop()) throw InterruptedException()
                var fed = false
                if (!ended) {
                    val i = c.dequeueInputBuffer(0)
                    if (i >= 0) {
                        fed = true
                        val n = ex.readSampleData(c.getInputBuffer(i)!!, 0)
                        if (n < 0) { c.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); ended = true }
                        else { c.queueInputBuffer(i, 0, n, ex.sampleTime, 0); ex.advance() }
                    }
                }
                val o = c.dequeueOutputBuffer(info, if (fed) 0 else 5000)       // attendre seulement s'il n'y a rien d'autre à faire
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val f = c.outputFormat
                    channels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    float = f.containsKey(MediaFormat.KEY_PCM_ENCODING) && f.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
                    val r = f.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    if (r != rate) { rate = r; res = Resampler(r) }
                } else if (o >= 0) {
                    val x = if (info.size > 0) mono(c.getOutputBuffer(o)!!.apply { position(info.offset); limit(info.offset + info.size) }, channels, float) else null
                    c.releaseOutputBuffer(o, false)
                    if (x != null) hear(res.push(x))
                    if (length > 0) (100 * info.presentationTimeUs / length).toInt().coerceIn(0, 99).let { if (it > shown) { shown = it; tell(it) } }
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                }
            }
        } finally {
            try { codec?.stop() } catch (_: Exception) { }
            codec?.release()
            ex.release()
        }
    }

    companion object {
        private const val RATE = 16000
        private const val WINDOW = 512
        private const val LEAD = 1.0

        /** Le moteur n'est fourni que pour les téléphones 64 bits. */
        fun supported(context: Context) = File(context.applicationInfo.nativeLibraryDir, "libsherpa-onnx-jni.so").isFile

        fun mono(b: ByteBuffer, channels: Int, float: Boolean): FloatArray {
            b.order(ByteOrder.nativeOrder())
            val n = b.remaining() / (if (float) 4 else 2) / channels
            return FloatArray(n) { var s = 0f; repeat(channels) { s += if (float) b.getFloat() else b.getShort() / 32768f }; s / channels }
        }
    }
}
