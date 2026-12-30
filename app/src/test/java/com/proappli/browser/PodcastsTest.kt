package com.proappli.browser

import com.proappli.browser.data.Episode
import com.proappli.browser.data.Podcast
import com.proappli.browser.data.PodcastException
import com.proappli.browser.data.Podcasts
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException

class PodcastsTest {
    private fun item(title: String = "Un", url: String = "https://x.fr/1.mp3", kind: String = "audio/mpeg", extra: String = "") =
        "<item><title>$title</title><enclosure url=\"$url\" type=\"$kind\" length=\"1\"/>$extra</item>"

    private fun feed(vararg items: String) = "<?xml version=\"1.0\"?><rss><channel><title>Mon podcast</title><itunes:author>Moi</itunes:author>${items.joinToString("")}</channel></rss>"
    private fun one(xml: String): Episode = Podcasts.parse(xml).episodes.single()
    private fun reader(vararg pages: Pair<String, String>) = mapOf(*pages).let { m -> Podcasts.Reader(get = { u -> m[u]?.toByteArray() ?: throw IOException("404 $u") }) }
    private fun reason(block: suspend () -> Unit) = assertThrows(PodcastException::class.java) { runBlocking { block() } }.reason

    @Test
    fun flux() {
        val got = Podcasts.parse(feed(item(extra = "<pubDate>Wed, 30 Dec 2026 10:00:00 +0100</pubDate><itunes:duration>1:02:03</itunes:duration><description><![CDATA[<p>Bon</p> jour]]></description>")))
        assertEquals("Mon podcast" to "Moi", got.name to got.by)
        assertEquals(Episode("Un", "https://x.fr/1.mp3", 1798621200, 3723, "Bon jour"), got.episodes.single())
    }

    @Test
    fun fluxMalFormeOuCoupe() {
        assertEquals("https://x.fr/1.mp3?a=1&b=2", one(feed(item("Foot & rugby", "https://x.fr/1.mp3?a=1&b=2"))).url)
        assertEquals("Titre R&D", one(feed("<item>\n<title/><itunes:title>Titre R&amp;D</itunes:title><enclosure type='audio/mpeg' url='https://x.fr/1'/></item>")).title)
        assertEquals(2, Podcasts.parse(feed(item("a"), item("b"), item("c")).substringBeforeLast("</item>")).episodes.size)
        assertTrue(Podcasts.parse("<!doctype html><p>items").episodes.isEmpty())
        assertTrue(Podcasts.parse("").episodes.isEmpty())
    }

    @Test
    fun seulementDuSon() {
        for ((u, k) in listOf("https://x.fr/1.jpg" to "image/jpeg", "file:///etc/passwd" to "audio/mpeg", "javascript:alert(1)" to "audio/mpeg", "https://x.fr/1.mp4" to "video/mp4"))
            assertTrue(u, Podcasts.parse(feed(item(url = u, kind = k))).episodes.isEmpty())
        assertEquals("https://x.fr/1.m4a", one(feed(item(url = "https://x.fr/1.m4a", kind = ""))).url)
    }

    @Test
    fun plusRecentDAbord() {
        val d = { day: String -> "<pubDate>$day Dec 2026 10:00:00 +0000</pubDate>" }
        assertEquals(listOf("neuf", "vieux"), Podcasts.parse(feed(item("vieux", extra = d("01")), item("neuf", extra = d("20")))).episodes.map { it.title })
    }

    @Test
    fun durees() {
        for ((s, n) in listOf("90" to 90, "02:05" to 125, "1:00:00" to 3600, "90.5" to 90, "" to 0, "bientôt" to 0, "1:2:3:4" to 0)) assertEquals(s, n, Podcasts.seconds(s))
    }

    @Test
    fun compteursRetires() {
        val end = "https://cdn.x.fr/a/1.mp3?k=1"
        for (pre in listOf("https://pdst.fm/e/", "https://podtrac.com/pts/redirect.mp3/pscrb.fm/rss/p/", "https://chrt.fm/track/ABC/", "https://prfx.byspotify.com/e/play.podtrac.com/npr-510318/", "https://op3.dev/e/https://"))
            assertEquals(pre, end, Podcasts.direct(pre + "cdn.x.fr/a/1.mp3?k=1"))
        for (u in listOf(end, "https://pdst.fm/e/", "https://media.x.fr/pdst.fm/e/cdn.x.fr/1.mp3")) assertEquals(u, Podcasts.direct(u))
    }

    @Test
    fun abonnements() {
        val dir = File.createTempFile("pod", "").apply { delete(); mkdirs() }
        try {
            val f = File(dir, "p/podcasts.json")
            assertTrue(Podcasts.load(f).isEmpty())
            val p = Podcast("A", "B", "https://x.fr/f")
            Podcasts.save(f, listOf(p))
            assertEquals(listOf(p), Podcasts.load(f))
            f.writeText("[{\"url\":\"file:///x\"},3,{\"url\":\"https://y.fr/f\"},{\"url\":\"https://y.fr/f\"}]")
            assertEquals(listOf("https://y.fr/f"), Podcasts.load(f).map { it.name })
            f.writeText("cassé")
            assertTrue(Podcasts.load(f).isEmpty())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun adresses() = runBlocking {
        val r = reader("https://x.fr/f" to feed(item()))
        for (a in listOf("https://x.fr/f", " x.fr/f ", "feed://x.fr/f", "feed:https://x.fr/f")) assertEquals(a, Podcast("Mon podcast", "Moi", "https://x.fr/f"), r.resolve(a))
        assertEquals(PodcastException.Reason.NET, reason { r.resolve("https://rien.fr/") })
        assertEquals(PodcastException.Reason.FEED, reason { r.resolve("https://") })
    }

    @Test
    fun pageApple() = runBlocking {
        val q = "https://itunes.apple.com/lookup?id=42&country=fr"
        val page = "https://podcasts.apple.com/fr/podcast/truc/id42?i=1"
        assertEquals("https://x.fr/f", reader(q to "{\"results\":[{\"collectionName\":\"A\",\"feedUrl\":\"https://x.fr/f\"}]}", "https://x.fr/f" to feed(item())).resolve(page).url)
        assertEquals(PodcastException.Reason.PRIVATE, reason { reader(q to "{\"results\":[{\"collectionName\":\"A\"}]}").resolve(page) })
    }

    @Test
    fun pageDeSite() = runBlocking {
        val r = reader(
            "https://x.fr/" to "<!doctype html><link rel=\"alternate\" type=\"application/rss+xml\" href=\"/actu\"><link href=\"/f?a=1&amp;b=2\" type=\"application/rss+xml\"><p>x",
            "https://x.fr/actu" to "<rss><channel><item><title>Texte</title></item></channel></rss>",
            "https://x.fr/f?a=1&b=2" to feed(item()),
        )
        assertEquals("https://x.fr/f?a=1&b=2", r.resolve("https://x.fr/").url)
        assertEquals(PodcastException.Reason.FEED, reason { r.resolve("https://x.fr/actu") })
    }

    @Test
    fun recherche() = runBlocking {
        val q = "https://itunes.apple.com/search?term=a%20b&media=podcast&country=FR&limit=40"
        val got = reader(q to "{\"results\":[{\"collectionName\":\"A\",\"artistName\":\"B\",\"feedUrl\":\"https://x.fr/f\"},{\"collectionName\":\"Sans flux\"}]}").search("a b")
        assertEquals(listOf(Podcast("A", "B", "https://x.fr/f")), got.found)
        assertEquals(1, got.hidden)
        assertEquals(PodcastException.Reason.NET, reason { reader(q to "<html>").search("a b") })
    }

    @Test
    fun listePrete() {
        val rows = Podcasts.read(File("src/main/assets/podcasts_presets.json").readText())
        assertTrue(rows.size > 100)
        assertFalse(rows.any { it.name.isEmpty() || it.by.isEmpty() || it.category.isEmpty() })
    }
}
