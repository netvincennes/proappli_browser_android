package com.proappli.browser

import com.proappli.browser.data.MediaLibrary
import com.proappli.browser.data.Pictures
import com.proappli.browser.data.UserFolder
import com.proappli.browser.data.WebImages
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class GalleryTest {
    @get:Rule
    val tmp = TemporaryFolder()
    private lateinit var app: File
    private lateinit var tree: DiskTree
    private lateinit var u: UserFolder
    private lateinit var p: Pictures

    @Before
    fun prepare() {
        app = tmp.newFolder("monapp")
        tree = DiskTree(app)
        u = UserFolder(tree)
        u.ensure()
        p = Pictures(u, File(tmp.root, "cache.json"))
    }

    private fun put(path: String, data: ByteArray) = File(app, path).run { parentFile!!.mkdirs(); writeBytes(data) }

    @Test
    fun listeEtOrdre() {
        listOf("videos/Épisode 10.mp4", "videos/Épisode 2.MKV", "videos/Été/plage.webm", "videos/note.txt", "videos/.cache/x.mp4").forEach { put(it, ByteArray(3)) }
        assertEquals(listOf("Épisode 2", "Épisode 10", "plage"), MediaLibrary.list(u, "videos")!!.map { it.title })
        assertEquals("Été", MediaLibrary.list(u, "videos")!!.last().folder)
        assertTrue(MediaLibrary.list(u, "music")!!.isEmpty())
        tree.gone = true
        assertNull(MediaLibrary.list(u, "videos"))
        assertEquals(listOf("music", "videos", "images", "books", "webpages", "documents", ""), listOf("a.M4A", "a.mp4", "a.jpg", "a.epub", "a.mhtml", "a.pdf", "a.exe").map { MediaLibrary.folderFor(it) })
    }

    @Test
    fun elementSuivant() {
        assertEquals(1, MediaLibrary.next(3, 0, 1, false, false) { 0 })
        assertEquals(-1, MediaLibrary.next(3, 2, 1, false, false) { 0 })
        assertEquals(0, MediaLibrary.next(3, 2, 1, false, true) { 0 })
        assertEquals(2, MediaLibrary.next(3, 0, -1, false, true) { 0 })
        for (now in 0..2) for (r in 0..1) assertTrue(MediaLibrary.next(3, now, 1, true, false) { r } != now)
        assertEquals(-1, MediaLibrary.next(0, -1, 1, true, true) { 0 })
        assertEquals(-1, MediaLibrary.next(1, 0, 1, true, false) { 0 })
    }

    /** Valeurs calculées par core/pictures.py : les deux versions doivent reconnaître les mêmes images. */
    @Test
    fun memeEmpreinteQueLeBureau() {
        for ((n, want) in listOf(10 to "a7cc53e38d24f1db6b8c", 70000 to "35dfc640765e82eb356a")) {
            val b = ByteArray(n) { (it * 7 % 251).toByte() }
            put("images/x$n.jpg", b)
            assertEquals(want, p.all().first { it.title == "x$n" }.key)
        }
    }

    @Test
    fun etiquettesSuiventLImage() {
        put("images/Vacances/a.jpg", ByteArray(100) { 1 })
        put("images/b.png", ByteArray(100) { 2 })
        val a = p.all().first { it.title == "a" }
        p.edit(listOf(a.key), tags = Pictures.splitTags("Mer, mer ; Été"), text = " Une plage ")
        val files = JSONObject(File(app, "databases/images.json").readText()).put("files", JSONObject().put("images/b.png", 1))
        File(app, "databases/images.json").writeText(files.toString())
        p.move(p.all().first { it.title == "a" }, "")
        assertFalse(File(app, "images/Vacances/a.jpg").exists())
        val b = p.all().first { it.title == "a" }
        assertEquals("" to listOf("Mer", "Été"), b.album to b.tags)
        assertTrue(Pictures.matches(b, "ETE plage") && !Pictures.matches(b, "neige"))
        p.edit(listOf(b.key), add = listOf("été", "Sable"))
        assertEquals(listOf("Mer", "Été", "Sable"), p.all().first { it.title == "a" }.tags)
        assertTrue(JSONObject(File(app, "databases/images.json").readText()).getJSONObject("files").has("images/b.png"))      // écrit par le bureau : gardé
        assertEquals(listOf("Vacances"), p.albums())
    }

    @Test
    fun webEtFichierAbime() {
        val img = ByteArray(200) { 9 }
        val path = p.add(img, "Chat.jpg", "", "Un chat", "Ana — CC0")
        assertEquals(path, p.add(img, "Autre.jpg", "", "x", "y"))
        assertEquals("Ana — CC0", p.all().single().source)
        File(app, "databases/images.json").writeText("abîmé")
        try { p.edit(listOf("k"), text = "x"); fail() } catch (_: IOException) { }
        assertEquals("abîmé", File(app, "databases/images.json").readText())
        assertEquals("a", p.newAlbum("", "a"))
        try { p.newAlbum("", "A"); fail() } catch (_: IOException) { }
        val r = JSONObject("""{"results":[{"title":"T","creator":null,"license":"by-sa","license_version":"4.0","url":"http://x.org/a.jpg","thumbnail":"https://api.openverse.org/v1/images/1/thumb/","foreign_landing_url":"javascript:1"},
            {"title":"adulte","mature":true,"url":"https://x.org/b.jpg","thumbnail":"https://api.openverse.org/v1/images/2/thumb/"},{"title":"ailleurs","url":"https://x.org/c.jpg","thumbnail":"https://mal.org/t"}]}""")
        val w = WebImages.parse(r).single()
        assertEquals("https://x.org/a.jpg|CC BY-SA 4.0|", "${w.url}|${w.licence}|${w.page}")
        assertEquals("CC BY-SA 4.0", w.credit())
    }
}
