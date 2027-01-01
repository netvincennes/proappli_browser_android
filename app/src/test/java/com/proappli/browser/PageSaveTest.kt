package com.proappli.browser

import com.proappli.browser.data.PageSave
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PageSaveTest {
    private val s = PageSave(File("src/main/assets/social_networks.json").readText())

    @Test
    fun reseauxEtPublications() {
        assertEquals("Facebook", s.network("https://m.facebook.com/reel/29888?x=1"))
        assertEquals("X", s.network("https://x.com/a/status/12"))
        assertEquals("", s.network("https://notfacebook.com/reel/1"))
        assertEquals("", s.network("javascript:facebook.com"))
        assertTrue(s.isPost("https://www.tiktok.com/@a/video/123"))
        assertFalse(s.isPost("https://www.instagram.com/"))
    }

    @Test
    fun publicationControlee() {
        val g = JSONObject().put("url", "https://evil.example/p/1").put("by", " Ana \n B ").put("text", "Bonjour https://a.b #été\n\n\n\nsuite")
            .put("images", JSONArray().put(JSONObject().put("u", "https://i.example/a.jpg")).put(JSONObject().put("u", "https://i.example/a.jpg")).put(JSONObject().put("u", "javascript:1")))
        val p = s.read(g.toString(), "https://www.instagram.com/p/abc/", "titre", "article")
        assertEquals("https://www.instagram.com/p/abc/", p.url)
        assertEquals(listOf("https://i.example/a.jpg"), p.images)
        assertEquals("Bonjour https://a.b #été\n\nsuite", p.text)
        assertEquals("Instagram - Ana B - Bonjour  été".replace("  ", " "), s.name(p).replace(Regex(" +"), " "))
        assertTrue(s.document(p).startsWith("Instagram - Ana B\nhttps://www.instagram.com/p/abc/\n\nBonjour"))
    }

    @Test
    fun autreSiteEtReponseIllisible() {
        val p = s.read("null", "https://www.example.org/a?b=1", "Un titre / ici", "Texte de l’article")
        assertEquals("example.org", p.net)
        assertEquals("Texte de l’article", p.text)
        assertFalse(s.name(p).contains('/'))
        assertTrue(p.images.isEmpty())
    }

    @Test
    fun nomTikTokSansCompteurs() {
        val g = JSONObject().put("text", "35.6K likes, 5491 comments. “Scramble up”").put("by", "scout")
        assertEquals("TikTok - scout - “Scramble up”", s.name(s.read(g.toString(), "https://www.tiktok.com/@scout/video/12", "", "")))
    }

    @Test
    fun cookies() {
        assertEquals("", PageSave.cookieFile("https://www.facebook.com/x", null))
        val c = PageSave.cookieFile("https://www.facebook.com/x", "a=1; b=c=2; bad\tx=3")
        assertTrue(c.contains(".facebook.com\tTRUE\t/\tTRUE\t0\ta\t1\n") && c.contains("\tb\tc=2\n") && !c.contains("bad"))
    }

    @Test
    fun erreursEtImages() {
        assertTrue(PageSave.why("ERROR: [twitter] No video could be found in this tweet").startsWith("Aucune vidéo"))
        assertTrue(PageSave.why("Use --cookies for login required").contains("connecté"))
        assertEquals("jpg", PageSave.imageKind(byteArrayOf(-1, -40, -1, 0)))
        assertEquals("webp", PageSave.imageKind("RIFFxxxxWEBP".toByteArray()))
        assertEquals("", PageSave.imageKind("<html>".toByteArray()))
        assertEquals("", PageSave.imageKind(ByteArray(0)))
    }
}
