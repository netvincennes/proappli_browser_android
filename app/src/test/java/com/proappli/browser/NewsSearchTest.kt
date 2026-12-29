package com.proappli.browser

import com.proappli.browser.data.FeedItem
import com.proappli.browser.data.FeedSource
import com.proappli.browser.data.NewsChoices
import com.proappli.browser.data.NewsHit
import com.proappli.browser.data.NewsProgress
import com.proappli.browser.data.NewsSearch
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

class NewsSearchTest {
    private fun item(title: String, text: String = "", time: Long = 0, url: String = "https://x.fr/" + title.hashCode()) = FeedItem(title, url, text, time)
    private fun find(q: String, vararg items: FeedItem, source: String = "S"): List<NewsHit> =
        NewsSearch.order(NewsSearch.match(items.toList(), source, NewsSearch.Query(q)))
    private fun finds(q: String, title: String) = find(q, item(title)).isNotEmpty()
    private fun rss(vararg titles: String) =
        ("<rss><channel>" + titles.joinToString("") { "<item><title>$it</title><link>https://x.fr/${it.hashCode()}</link></item>" } + "</channel></rss>").toByteArray()

    @Test
    fun accentsMajusculesEtLigatures() {
        assertTrue(finds("ELECTION", "Les élections à Évreux"))
        assertTrue(finds("évreux", "EVREUX en fête"))
        assertTrue(finds("coeur", "Un cœur artificiel"))
        assertEquals("ca coute cher", NewsSearch.fold("Ça coûte cher"))
    }

    @Test
    fun plurielsEtFormesProches() {
        assertTrue(finds("retraite", "Réforme des retraites"))
        assertTrue(finds("retraites", "Départ en retraite"))
        assertTrue(finds("ukraine", "Le président ukrainien"))
        assertFalse(finds("santé", "Santa Claus"))
        assertFalse(finds("ue", "La rue est bloquée"))
        assertFalse(finds("2026", "Le code 20261"))
    }

    @Test
    fun plusieursMotsTitrePuisResumePuisDate() {
        val got = find(
            "budget de la france",
            item("Le budget", "voté en France", 900), item("Budget : la France attend", time = 100),
            item("France, le budget", time = 200), item("Budget seul", time = 999), item("Rien à voir"),
        )
        assertEquals(listOf("France, le budget", "Budget : la France attend", "Le budget"), got.map { it.title })
        assertEquals(listOf(0, 0, 2), got.map { it.rank })
        // Aucun article ne contient tout : les réponses partielles sont gardées.
        assertEquals(listOf(5), find("budget mars", item("Budget seul"), item("Autre")).map { it.rank })
        assertTrue(find("  ?! ", item("Titre")).isEmpty())
        assertEquals(listOf("le", "la"), NewsSearch.words("le la"))
    }

    @Test
    fun doublonsRetires() {
        val a = item("Même titre", time = 1, url = "https://x.fr/a")
        assertEquals(1, find("titre", a, a.copy(title = "Autre titre")).size)              // même adresse
        assertEquals(1, find("titre", a, a.copy(url = "https://x.fr/b")).size)             // même titre, même source
        val q = NewsSearch.Query("titre")
        val two = NewsSearch.match(listOf(a), "A", q) + NewsSearch.match(listOf(a.copy(url = "https://y.fr/")), "B", q)
        assertEquals(2, NewsSearch.order(two).size)                                       // même titre, deux journaux
    }

    @Test
    fun litRss() {
        val got = NewsSearch.parse(
            """<?xml version="1.0"?><rss xmlns:media="m" xmlns:atom="a"><channel><title>Journal</title><link>https://x.fr</link>
            <item><title><![CDATA[L'été &amp; <b>la</b> mer]]></title><link>https://x.fr/1</link><atom:link rel="self" href="https://x.fr/self"/>
            <description>&lt;p&gt;R&amp;eacute;sum&amp;eacute; &#8217;un&lt;/p&gt;</description><category>Climat</category>
            <media:group><media:title>Photo</media:title></media:group><pubDate>Tue, 29 Dec 2026 10:00:00 +0100</pubDate></item>
            <item><title>Sans lien</title></item><item><title>Adresse refusée</title><link>javascript:alert(1)</link></item></channel></rss>"""
        )
        assertEquals(1, got.size)
        assertEquals("L'été & la mer", got[0].title)
        assertEquals("https://x.fr/1", got[0].url)
        assertEquals("Résumé ’un Climat", got[0].text)
        assertEquals(1798534800L, got[0].time)
    }

    @Test
    fun litAtomEtTousLesArticles() {
        val got = NewsSearch.parse(
            """<feed xmlns="http://www.w3.org/2005/Atom"><entry><title type="html">Un</title><link rel="edit" href="https://x.fr/edit"/>
            <link rel="alternate" href="https://x.fr/1?a=1&amp;b=2"/><updated>2026-12-29T09:00:00.123Z</updated><content type="xhtml"><div>Texte <p>long</p></div></content></entry></feed>"""
        )
        assertEquals(FeedItem("Un", "https://x.fr/1?a=1&b=2", "Texte long", 1798534800L), got.single())
        assertEquals(40, NewsSearch.parse(String(rss(*Array(40) { "Titre $it" }))).size)
    }

    @Test
    fun fluxMalFormesLusQuandMeme() {
        val got = NewsSearch.parse(
            """<rss><channel><item><title>Foot & rugby < tennis</title><link>https://x.fr/1?a=1&b=2</link><description>a<br>b</description></item>
            <item><title>Deux</title><link>https://x.fr/2</link><description>non fermé</item><item><title>Trois</title><link>https://x.fr/3</link></item><item><title>Coupé"""
        )
        assertEquals(listOf("Foot & rugby < tennis", "Deux", "Trois"), got.map { it.title })
        assertEquals("https://x.fr/1?a=1&b=2", got[0].url)
        assertEquals("a b", got[0].text)
        assertThrows(IOException::class.java) { NewsSearch.parse("<!DOCTYPE html><html><body>Erreur</body></html>") }
        assertThrows(IOException::class.java) { NewsSearch.parse("") }
    }

    @Test
    fun encodages() {
        val xml = "<?xml version=\"1.0\" encoding=\"ISO-8859-1\"?><rss><item><title>Été</title><link>https://x.fr/1</link></item></rss>"
        assertEquals("Été", NewsSearch.parse(NewsSearch.decode(xml.toByteArray(Charsets.ISO_8859_1))).single().title)
        assertEquals("Été", NewsSearch.decode("\uFEFFÉté".toByteArray()))
    }

    @Test
    fun dates() {
        val t = 1798534800L
        assertEquals(t, NewsSearch.parseTime("29 Dec 26 09:00 GMT"))
        assertEquals(t, NewsSearch.parseTime("Tue, 29 Dec 2026 04:00:00 EST"))
        assertEquals(t, NewsSearch.parseTime("2026-12-29T10:00:00+01:00"))
        assertEquals(t, NewsSearch.parseTime("2026-12-29 09:00:00"))
        for (bad in listOf("", "hier", "2026-13-45T00:00:00Z", "32 Foo 2026 10:00:00 GMT")) assertEquals(bad, 0L, NewsSearch.parseTime(bad))
        // Sans date : gardé, après les articles datés de même rang.
        assertEquals(listOf("Mot B", "Mot A"), find("mot", item("Mot A"), item("Mot B", time = 5)).map { it.title })
    }

    @Test
    fun extraitAutourDuMot() {
        val text = "début ".repeat(60) + "la grève commence " + "fin ".repeat(100)
        val e = find("grève", item("Titre", text)).single().excerpt
        assertTrue(e, e.startsWith("…") && e.endsWith("…") && "la grève commence" in e && e.length <= 233)
        assertEquals("court : grève", find("grève", item("Titre", "court : grève")).single().excerpt)
    }

    @Test
    fun fluxEnPanneCacheEtLimite() = runBlocking {
        var clock = 1_000_000L
        val calls = AtomicInteger()
        val now = AtomicInteger()
        val most = AtomicInteger()
        val reader = NewsSearch.Reader({ clock }) { url ->
            calls.incrementAndGet()
            most.accumulateAndGet(now.incrementAndGet(), ::maxOf)
            delay(20)
            now.decrementAndGet()
            when {
                url.endsWith("/0") -> throw IOException("panne")
                url.endsWith("/1") -> "<html></html>".toByteArray()
                else -> rss("Mot $url")
            }
        }
        val feeds = List(30) { FeedSource("F$it", "https://f.fr/$it") }
        val steps = ArrayList<NewsProgress>()
        reader.search(NewsSearch.Query("mot"), feeds) { steps.add(it) }
        assertEquals(30, steps.last().done)
        assertEquals(28, steps.last().hits.size)
        assertEquals(listOf("F0", "F1"), steps.last().bad)
        assertTrue("au fur et à mesure", steps.size > 1)
        assertEquals(NewsSearch.PARALLEL, most.get())
        assertEquals(30, calls.get())
        clock += 599_000                                    // moins de dix minutes : seules les deux pannes sont réessayées
        reader.search(NewsSearch.Query("mot"), feeds) { }
        assertEquals(32, calls.get())
        clock += 2_000
        reader.search(NewsSearch.Query("mot"), feeds) { }
        assertEquals(62, calls.get())
    }

    @Test
    fun rechercheAnnulee() = runBlocking {
        val started = CompletableDeferred<Unit>()
        var shown = 0
        val reader = NewsSearch.Reader { started.complete(Unit); delay(60_000); rss("Mot") }
        val job = launch { reader.search(NewsSearch.Query("mot"), listOf(FeedSource("F", "https://f.fr"))) { shown++ } }
        started.await()
        job.cancelAndJoin()
        assertEquals(0, shown)
    }

    @Test
    fun choixGardesAuFormatOrdinateur() {
        val dir = File.createTempFile("pbnews", "").apply { delete(); mkdirs() }
        try {
            val f = File(dir, "default/news_search.json")
            assertEquals(NewsChoices(), NewsSearch.loadChoices(f))
            NewsSearch.saveChoices(f, NewsChoices(setOf("https://a.fr/é"), setOf("https://b.fr")))
            assertEquals(setOf("off", "on", "ai", "deeper"), JSONObject(f.readText()).keySet())
            f.writeText("""{"off":["https://a.fr"],"on":[],"ai":true,"deeper":true,"futur":7}""")
            NewsSearch.saveChoices(f, NewsSearch.loadChoices(f).copy(on = setOf("https://c.fr")))
            val o = JSONObject(f.readText())
            assertTrue(o.getBoolean("ai") && o.getBoolean("deeper") && o.getInt("futur") == 7)
            assertEquals(NewsChoices(setOf("https://a.fr"), setOf("https://c.fr")), NewsSearch.loadChoices(f))
            assertEquals(1, f.parentFile!!.list()!!.size)
            f.writeText("abîmé")
            assertEquals(NewsChoices(), NewsSearch.loadChoices(f))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun lienTouteLaPresse() {
        assertEquals(
            "https://proappli.com/websearch.php?type=actualite&lang=fr&format=html&q=%C3%A9t%C3%A9%20%26%20mer",
            NewsSearch.pressUrl(" été & mer "),
        )
    }
}
