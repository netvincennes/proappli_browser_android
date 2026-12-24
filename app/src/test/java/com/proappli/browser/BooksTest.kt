package com.proappli.browser

import com.proappli.browser.data.BookException
import com.proappli.browser.data.BookReader
import com.proappli.browser.data.BookResult
import com.proappli.browser.data.BookSearch
import com.proappli.browser.data.BooksStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class BooksTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private fun epub(vararg extra: Pair<String, String>): ByteArray {
        val files = linkedMapOf(
            "META-INF/container.xml" to "<?xml version='1.0'?><container><rootfiles><rootfile full-path='OPS/book.opf'/></rootfiles></container>",
            "OPS/book.opf" to """<package xmlns:dc="x"><metadata><dc:title>Été &amp; hiver</dc:title><dc:creator>A. Uteur</dc:creator><dc:language>fr-FR</dc:language></metadata>
                <manifest><item id="a" href="un%20deux.xhtml" media-type="application/xhtml+xml"/><item id="n" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>
                <item id="b" href="b.xhtml" media-type="application/xhtml+xml"/></manifest><spine><itemref idref="n"/><itemref idref="a"/><itemref idref="b"/></spine></package>""",
            "OPS/un deux.xhtml" to "<html><head><title>x</title></head><body><h1>Chapitre I</h1><p>Il &eacute;tait <i>une</i>\n fois.<br/>Fin.</p><script>alert(1)</script></body></html>",
            "OPS/b.xhtml" to "<html><body><h2>Chapitre II</h2><div>Un > deux</div><p title='a>b'>Suite</p></body></html>",
            "OPS/nav.xhtml" to "<html><body><p>nav</p></body></html>",
        )
        files.putAll(extra)
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z -> files.forEach { (n, t) -> z.putNextEntry(ZipEntry(n)); z.write(t.toByteArray()); z.closeEntry() } }
        return out.toByteArray()
    }

    private fun file(data: ByteArray): File = tmp.newFile().apply { writeBytes(data) }

    @Test
    fun readsEpub() {
        val b = BookReader.open(file(epub()))
        assertEquals("Été & hiver", b.title)
        assertEquals("A. Uteur", b.author)
        assertEquals("fr", b.lang)
        assertEquals(2, b.chapters.size)
        assertEquals("1. Chapitre I", b.chapters[0].title)
        assertEquals(listOf("Chapitre I", "Il était une fois.\nFin."), b.chapters[0].paras.map { it.text })
        assertTrue(b.chapters[0].paras[0].heading)
        assertFalse(b.chapters[0].paras[1].heading)
        assertEquals(listOf("Chapitre II", "Un > deux", "Suite"), b.chapters[1].paras.map { it.text })
    }

    @Test
    fun refusesDrmButNotFontObfuscation() {
        val drm = "META-INF/encryption.xml" to "<encryption><enc:EncryptedData><enc:EncryptionMethod Algorithm='http://www.w3.org/2001/04/xmlenc#aes128-cbc'/></enc:EncryptedData></encryption>"
        assertThrows(BookException::class.java) { BookReader.open(file(epub(drm))) }
        val font = "META-INF/encryption.xml" to "<encryption><enc:EncryptionMethod Algorithm='http://www.idpf.org/2008/embedding'/></encryption>"
        assertEquals(2, BookReader.open(file(epub(font))).chapters.size)
    }

    @Test
    fun skipsGutenbergNoticeAndSurvivesHugeMarkup() {
        val p = BookReader.htmlToParas("<body><section id='pg-header'><section><p>Legal</p></section></section><p>Texte</p><section id='pg-footer'>x</section></body>")
        assertEquals(listOf("Texte"), p.map { it.text })
        val big = "<p class=\"" + "x ".repeat(200_000) + "\">ok</p>" + "<!-- " + "y".repeat(200_000) + " -->" + "<b>z</b> ".repeat(50_000)
        assertEquals("ok", BookReader.htmlToParas(big).first().text)
        assertTrue(BookReader.htmlToParas("<p " + "a='1' ".repeat(50_000)).size <= 1)      // balise jamais fermée
    }

    @Test
    fun readsPlainText() {
        val b = BookReader.open(file("Été\r\n\r\nDeux\r\nlignes".toByteArray(charset("windows-1252"))), "t")
        assertEquals(listOf("Été", "Deux\nlignes"), b.chapters[0].paras.map { it.text })
        assertThrows(BookException::class.java) { BookReader.open(file(byteArrayOf(1, 0, 0, 5))) }
    }

    @Test
    fun libraryKeepsDesktopFormat() {
        val dir = tmp.newFolder()
        val id = "0123456789abcdef0123456789abcdef"
        File(dir, "library.json").writeText("""{"schema_version":1,"folders":[{"id":"f1","name":"Romans"}],"prefs":{"size":24,"font":"dys"},
            "items":[{"id":"$id","title":"Ancien","folder":"f1","favorite":true,"file":"../../x","pos":[2,5]}]}""")
        val s = BooksStore(dir).apply { load() }
        assertEquals(24, s.textSize)
        assertNull(s.file(s.items[0]))                    // chemin hors du dossier refusé
        assertEquals(2 to 5, s.items[0].chapter to s.items[0].para)
        val r = BookResult("gutenberg:1", "T", "A", "fr", "Projet Gutenberg", "https://x/")
        s.toggleFavorite(r)
        val a = s.addFile(epub(), "nom", r)
        assertEquals(a.id, s.addFile(epub(), "nom").id.also { assertEquals(2, s.items.size) })
        assertTrue(a.favorite)
        s.setPos(a, 1, 2)
        val t = BooksStore(dir).apply { load() }
        assertEquals("Été & hiver", t.findRef("gutenberg:1")!!.title)
        assertEquals(1, t.findRef("gutenberg:1")!!.chapter)
        val raw = File(dir, "library.json").readText()
        assertTrue("Romans" in raw && "dys" in raw)
        val f = t.file(t.findRef("gutenberg:1")!!)!!
        assertTrue(f.exists())
        t.remove(t.findRef("gutenberg:1")!!)
        assertFalse(f.exists())
        s.toggleFavorite(BookResult("x:2", "Z", "", "", "", "")); s.toggleFavorite(s.findRef("x:2")!!)
        assertNull(s.findRef("x:2"))
    }

    @Test
    fun damagedLibraryIsKept() {
        val dir = tmp.newFolder()
        File(dir, "library.json").writeText("{abîmé")
        assertEquals(0, BooksStore(dir).apply { load(); save() }.items.size)
        assertTrue(dir.list()!!.any { it.startsWith("library.abime-") })
    }

    @Test
    fun parsesCatalogues() {
        val g = BookSearch.parseGutenberg("<feed><entry>\n<title>Candide (French)</title><content type=\"text\">Voltaire</content><id>https://www.gutenberg.org/ebooks/4650.opds</id></entry><entry><id>x</id></entry></feed>", "fr")
        assertEquals(listOf("gutenberg:4650" to "Candide"), g.map { it.ref to it.title })
        val a = BookSearch.parseArchive("""{"response":{"docs":[{"identifier":"ab-1","title":["T1","T2"],"year":1900},{"identifier":"../x"}]}}""", "fr")
        assertEquals(listOf("T1, T2 (1900)"), a.map { it.title })
        val w = BookSearch.parseWikisource("""{"query":{"search":[{"title":"Candide/1"},{"title":"L’Été noir"}]}}""", "fr")
        assertEquals("https://fr.wikisource.org/wiki/L%E2%80%99%C3%89t%C3%A9_noir", w.single().page)
        assertTrue(BookSearch.shops("a & b").all { "a%20%26%20b" in it.second || "Gallica" in it.first })
    }
}
