package com.proappli.browser

import com.proappli.browser.data.Resampler
import com.proappli.browser.data.SpeechLine
import com.proappli.browser.data.SpeechModel
import com.proappli.browser.data.SpeechToText
import com.proappli.browser.data.Transcript
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.time.LocalDate
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

class TranscriptTest {
    @Test fun paragraphsOfAboutOneMinute() {
        val md = Transcript.markdown(listOf(SpeechLine(0.0, "Bonjour."), SpeechLine(20.0, "Suite."), SpeechLine(45.0, "Nouveau."), SpeechLine(3700.0, "Fin")))
        assertEquals("**0:00** Bonjour. Suite.\n\n**0:45** Nouveau.\n\n**1:01:40** Fin", md)
        assertEquals("", Transcript.markdown(emptyList()))
    }

    @Test fun documentKeepsQuotesSafe() {
        val d = Transcript.document("Le \"mot\"", "a.mp3", listOf(SpeechLine(0.0, "Oui.")), LocalDate.of(2026, 12, 31))
        assertTrue(d.startsWith("---\ntitle: \"Le \\\"mot\\\"\"\nsource: \"a.mp3\"\ndate: 2026-12-31\n"))
        assertTrue(d.endsWith("# Le \"mot\"\n\n**0:00** Oui.\n"))
        assertEquals("0:00\nOui.\n", Transcript.readable(d))
        assertTrue(Transcript.isTranscript("documents/a - transcription.md") && Transcript.isTranscript("a - transcription (2).md") && !Transcript.isTranscript("a.md"))
    }

    @Test fun mediaNames() {
        assertTrue(Transcript.isMedia("Cours.MP3") && Transcript.isMedia("film.webm"))
        assertFalse(Transcript.isMedia("livre.epub") || Transcript.isMedia("mp3"))
    }

    private fun tone(rate: Int, hz: Double, n: Int) = FloatArray(n) { (sin(2 * PI * hz * it / rate) * .5).toFloat() }
    private fun level(x: FloatArray) = sqrt(x.sumOf { (it * it).toDouble() } / x.size)

    @Test fun resamplerKeepsSpeechAndDropsHigh() {
        for (rate in listOf(8000, 11025, 16000, 22050, 44100, 48000, 96000)) {
            val r = Resampler(rate)
            val out = tone(rate, 1000.0, rate * 2).toList().chunked(1153).flatMap { r.push(it.toFloatArray()).toList() }.toFloatArray()
            assertTrue("$rate : ${out.size}", abs(out.size - 32000) < 60)
            assertEquals("$rate", .3535, level(out.copyOfRange(2000, 30000)), .01)
            val same = tone(16000, 1000.0, out.size)            // ni décalage ni dérive
            assertTrue("$rate", (2000 until 30000).all { abs(out[it] - same[it]) < .02 })
        }
        val high = Resampler(48000).push(tone(48000, 11000.0, 48000))
        assertTrue(level(high.copyOfRange(1000, 15000)) < .005)
    }

    @Test fun stereoToMono() {
        val b = ByteBuffer.allocate(8).order(ByteOrder.nativeOrder()).putShort(16384).putShort(0).putShort(-16384).putShort(-16384)
        b.flip()
        assertEquals(listOf(.25f, -.5f), SpeechToText.mono(b, 2, false).toList())
    }

    private fun tar(vararg f: Pair<String, ByteArray>) = ByteArrayOutputStream().also { o ->
        for ((name, data) in f) {
            val h = ByteArray(512)
            name.toByteArray().copyInto(h)
            "%011o".format(data.size).toByteArray().copyInto(h, 124)
            h[156] = '0'.code.toByte()
            o.write(h); o.write(data); o.write(ByteArray((512 - data.size % 512) % 512))
        }
        o.write(ByteArray(1024))
    }.toByteArray()

    @Test fun unpackTakesOnlyWantedFiles() {
        val dir = Files.createTempDirectory("tar").toFile()
        val big = ByteArray(200_001) { (it % 251).toByte() }
        val a = tar("m/README.md" to ByteArray(700), "../../m/model.int8.onnx" to big, "m/test_wavs/tokens.txt" to ByteArray(3), "m/tokens.txt" to "a 1".toByteArray())
        SpeechModel.unpack(ByteArrayInputStream(a), dir, setOf("model.int8.onnx", "tokens.txt"))
        assertEquals(setOf("model.int8.onnx", "tokens.txt"), dir.list()!!.toSet())
        assertTrue(File(dir, "model.int8.onnx").readBytes().contentEquals(big))
        assertEquals("a 1", File(dir, "tokens.txt").readText())
        val cut = Files.createTempDirectory("tar").toFile()
        try { SpeechModel.unpack(ByteArrayInputStream(a.copyOf(100_000)), cut, setOf("model.int8.onnx")); throw AssertionError("archive coupée acceptée") } catch (_: IOException) { }
        assertEquals(0, cut.list()!!.size)
    }
}
