package com.proappli.browser

import com.proappli.browser.data.Bookmark
import com.proappli.browser.data.BooksStore
import com.proappli.browser.data.FileEntry
import com.proappli.browser.data.FileTree
import com.proappli.browser.data.UserFolder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DiskTree(private val root: File) : FileTree {
    var gone = false
    private fun f(p: String) = File(root, p)
    override fun list(path: String) = if (gone) null else f(path).listFiles()?.map { FileEntry(it.name, if (path.isEmpty()) it.name else "$path/${it.name}", it.isDirectory, it.length(), it.lastModified()) }
    override fun read(path: String, max: Int) = f(path).takeIf { !gone && it.isFile && it.length() <= max }?.readBytes()
    override fun mkdir(path: String) = !gone && (f(path).isDirectory || f(path).mkdirs())
    override fun create(dir: String, name: String, data: ByteArray): String? {
        if (!mkdir(dir) || f("$dir/$name").exists()) return null
        f("$dir/$name").writeBytes(data)
        return name
    }
    override fun replace(path: String, data: ByteArray) = (!gone && f(path).isFile).also { if (it) f(path).writeBytes(data) }
    override fun rename(path: String, name: String) = f(path).renameTo(File(f(path).parentFile, name))
    override fun delete(path: String) = f(path).deleteRecursively()
}

class UserFolderTest {
    @get:Rule
    val tmp = TemporaryFolder()
    private lateinit var app: File
    private lateinit var tree: DiskTree
    private lateinit var u: UserFolder

    @Before
    fun prepare() {
        app = tmp.newFolder("monapp")
        tree = DiskTree(app)
        u = UserFolder(tree)
        assertTrue(u.ensure())
    }

    private fun urls() = File(app, "bookmarks").walk().filter { it.name.endsWith(".url") }.map { it.relativeTo(File(app, "bookmarks")).path }.toSortedSet().toList()

    @Test
    fun marquePages() {
        assertTrue(File(app, "bookmarks/daily").isDirectory)
        var l = u.mergeBookmarks(listOf(Bookmark("Été : 1/2 ?", "https://ex.org/été", "", "daily"), Bookmark("B", "https://b.org/"), Bookmark("x", "javascript:alert(1)")))!!
        assertEquals(listOf("B.url", "daily/Été 1 2.url"), urls())
        assertTrue(File(app, "bookmarks/B.url").readText().startsWith("[InternetShortcut]\r\nURL=https://b.org/\r\n"))
        assertEquals("https://ex.org/%C3%A9t%C3%A9", l[0].url)
        assertEquals(l, UserFolder(tree).loadBookmarks())
        assertTrue(l.all { it.added_at.isNotEmpty() })
        l = u.saveBookmarks(l.reversed())!!                        // ordre
        assertEquals(listOf("B", "Été : 1/2 ?"), UserFolder(tree).loadBookmarks()!!.map { it.title })
        l = u.saveBookmarks(listOf(l[0].copy(title = "B2", folder = "Travail"), l[1]))!!
        assertEquals(listOf("Travail/B2.url", "daily/Été 1 2.url"), urls())
        u.saveBookmarks(listOf(l[0]))
        assertEquals(listOf("Travail/B2.url"), urls())
    }

    @Test
    fun rienPerdu() {
        val l = u.mergeBookmarks(listOf(Bookmark("A", "https://a.org/"), Bookmark("B", "https://b.org/")))!!
        // Talk, ou l'utilisateur, ajoute un lien et en modifie un autre pendant que l'application est ouverte.
        File(app, "bookmarks/C.url").writeText("[InternetShortcut]\nURL=https://c.org/\n")
        File(app, "bookmarks/A.url").writeText("[InternetShortcut]\nURL=https://autre.org/\n")
        u.saveBookmarks(l.drop(1))
        assertEquals(listOf("A.url", "B.url", "C.url"), urls())
        assertEquals(setOf("https://autre.org/", "https://b.org/", "https://c.org/"), u.loadBookmarks()!!.map { it.url }.toSet())
        tree.gone = true
        assertNull(u.loadBookmarks())
        assertNull(UserFolder(tree).saveBookmarks(emptyList()))
        tree.gone = false
        assertEquals(3, urls().size)
    }

    @Test
    fun lienAjouteAilleurs() {
        File(app, "bookmarks/Talk.url").writeText("[InternetShortcut]\nURL=https://talk.org/\n")
        val l = u.saveBookmarks(listOf(Bookmark("A", "https://a.org/")))!!     // Talk.url n'a jamais été affiché
        assertEquals(listOf("A.url", "Talk.url"), urls())
        u.saveBookmarks(listOf(Bookmark("A", "https://a.org/")))
        assertEquals(listOf("A.url", "Talk.url"), urls())
        u.shown(l)
        u.saveBookmarks(l.filter { it.title == "A" })
        assertEquals(listOf("A.url"), urls())
    }

    @Test
    fun fichiersWindows() {
        assertEquals("https://x.org/", UserFolder.readUrl("[InternetShortcut]\r\nURL=https://x.org/\r\n".toByteArray(Charsets.UTF_16), "Titre")?.url)
        assertEquals("Renommé", UserFolder.readUrl(UserFolder.urlFile(Bookmark("Ancien", "https://x.org/")), "Renommé")?.title)
        assertEquals("Ancien", UserFolder.readUrl(UserFolder.urlFile(Bookmark("Ancien", "https://x.org/")), "Ancien (2)")?.title)
        assertNull(UserFolder.readUrl("[InternetShortcut]\nURL= JavaScript:alert(1)".toByteArray(), "x"))
        assertEquals("con_", UserFolder.cleanName("con", "x"))
        assertEquals("a/b", UserFolder.cleanFolder("../a//b/.."))
    }

    @Test
    fun livres() {
        val dir = tmp.newFolder("prive")
        val s = BooksStore(dir)
        s.load()
        s.addFile("Bonjour tout le monde.\n\nSuite.".toByteArray(), "Mon livre")
        assertTrue(s.sync(u))
        assertTrue(File(app, "books/Mon livre.txt").isFile)
        File(app, "books/Autre.txt").writeText("Un autre texte.")
        assertTrue(s.sync(u))
        assertEquals(setOf("Mon livre", "Autre"), s.items.map { it.title }.toSet())
        assertFalse(s.sync(u))
        tree.gone = true
        assertFalse(s.sync(u))
        assertEquals(2, s.items.size)
        tree.gone = false
        File(app, "books/Autre.txt").delete()
        assertTrue(s.sync(u))
        assertEquals(listOf("Mon livre"), s.items.map { it.title })
        assertTrue(File(app, "books/Mon livre.txt").isFile)
    }

    @Test
    fun projetsEtRecherche() {
        assertEquals("documents/Jardin", u.newProject("Jardin"))
        assertTrue(File(app, "documents/Jardin/projet.md").readText().contains("Jardin"))
        assertTrue(runCatching { u.newProject("jardin") }.isFailure)
        File(app, "documents/Jardin/note.md").writeText("Planter des pommiers à l’automne")
        assertEquals(listOf("documents/Jardin/note.md"), u.search("POMMIERS planter") { false }.map { it.path })
    }
}
