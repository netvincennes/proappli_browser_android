package com.proappli.browser

import com.proappli.browser.data.SharedLink
import com.proappli.browser.data.SharedLinks
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LinksTest {
    @get:Rule
    val tmp = TemporaryFolder()
    private val h = "0123456789abcdef".repeat(4)

    @Test
    fun liste() {
        val f = tmp.newFile("blossom.json")
        val s = SharedLinks(f)
        assertTrue(s.all().isEmpty())
        val a = SharedLink("https://b.org/$h.jpg", "photo.jpg", 12, 100, "pk")
        val b = SharedLink("https://b.org/${h.reversed()}", "", 0, 200, "pk")
        assertEquals(2, s.add(listOf(a, b, a)))
        assertEquals(0, s.add(listOf(a)))
        assertEquals(listOf(b.url, a.url), s.all().map { it.url })
        assertEquals(setOf("url", "name", "size", "ts", "pk"), JSONArray(f.readText()).getJSONObject(0).keys().asSequence().toSet())      // lu aussi par l'ordinateur
        s.forget(b.url)
        assertEquals("photo.jpg", s.all().single().label)
    }

    @Test
    fun adresses() {
        assertEquals(h, SharedLinks.sha("https://b.org/$h.webp?x=1"))
        assertEquals("", SharedLinks.sha("https://b.org/photo.jpg"))
        val l = SharedLinks.parse("""[{"url":"https://b.org/$h","size":5,"uploaded":9},{"url":"javascript:1"},{"url":"https://b.org/x"},3]""", "pk")
        assertEquals("https://b.org/$h|5|9|b.org", l.single().let { "${it.url}|${it.size}|${it.time}|${it.host}" })
    }
}
