package com.proappli.browser

import com.proappli.browser.data.Iptv
import com.proappli.browser.data.TvShow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.ZoneId
import java.time.ZonedDateTime

class IptvTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val m3u = """#EXTM3U
#EXTINF:-1 tvg-id="France2.fr@SD" tvg-logo="https://ex.org/a.png" group-title="General;News",France 2 (1080p) [Geo-blocked]
https://a.example.org/f2.m3u8
#EXTINF:-1 tvg-id="France2.fr@HD" group-title="A, B",France 2 HD
http://81.2.3.4/f2.m3u8
#EXTINF:-1 tvg-id="" http-referrer="x",Spéciale
https://a.example.org/s.m3u8
#EXTINF:-1 tvg-id="",Maison
http://192.168.1.1/x.m3u8
#EXTINF:-1,Arte
https://b.example.org/arte.m3u8
"""

    @Test
    fun listes() {
        val e = Iptv.parseM3u(m3u)
        assertEquals(listOf("France 2", "France 2 HD", "Arte"), e.map { it.name })
        assertEquals("France2.fr", e[0].id)
        assertTrue(e[0].geo)
        assertEquals(4, Iptv.parseM3u(m3u, true).size)
        val c = Iptv.merge(e)
        assertEquals(2, c.size)
        assertEquals(listOf("https://a.example.org/f2.m3u8", "http://81.2.3.4/f2.m3u8"), c[0].urls)
        assertEquals(listOf("Arte"), Iptv.search(c, "ARTÉ").map { it.name })
        assertEquals("france2", Iptv.keyOf("France 2 HD (1080p)"))
        assertEquals("cherie25", Iptv.keyOf("Chérie 25"))
    }

    @Test
    fun adressesInternesRefusees() {
        listOf("http://127.0.0.1/a", "http://10.1.2.3/", "http://172.20.0.1/", "http://box.local/", "http://box/", "file:///etc/passwd", "http://[::1]/", "http://a@192.168.0.1/", "http://0x7f000001/", "http://2130706433/")
            .forEach { assertFalse(it, Iptv.publicUrl(it)) }
        listOf("https://a.fr/x", "http://81.2.3.4:8080/x", "http://172.32.0.1/").forEach { assertTrue(it, Iptv.publicUrl(it)) }
    }

    @Test
    fun programme() {
        val now = ZonedDateTime.of(2026, 12, 25, 20, 0, 0, 0, ZoneId.of("Europe/Paris"))
        val xml = """<?xml version="1.0"?><!DOCTYPE tv SYSTEM "xmltv.dtd"><tv><channel id="NT1.fr"><display-name>TFX</display-name><icon src="https://ex.org/l.png"/></channel>
            <programme start="20261225193000 +0100" stop="20261225204500 +0100" channel="NT1.fr"><title>Avant &amp; après</title><category>Magazine</category><icon src="https://ex.org/p.png"/></programme>
            <programme start="20261225210000 +0100" stop="20261225230000 +0100" channel="NT1.fr"><title>Le film</title></programme>
            <programme start="20270101210000 +0100" stop="20270101230000 +0100" channel="NT1.fr"><title>Trop loin</title></programme></tv>"""
        val g = Iptv.readGuide(xml.byteInputStream(), now.toEpochSecond())
        val c = g.getValue("NT1.fr")
        assertEquals("TFX", c.name)
        assertEquals("https://ex.org/l.png", c.logo)
        assertEquals(listOf("Avant & après", "Le film"), c.shows.map { it.title })
        assertEquals("Avant & après", Iptv.at(c.shows, now.toEpochSecond()).first?.title)
        assertEquals("Le film", Iptv.tonight(c.shows, now).first?.title)
        assertNull(Iptv.at(emptyList<TvShow>(), 0).first)
        val e = Iptv.parseM3u("#EXTM3U\n#EXTINF:-1 tvg-id=\"TFX.fr\",TFX (720p)\nhttps://a.example.org/t.m3u8\n#EXTINF:-1,Autre\nhttps://a.example.org/o.m3u8")
        val r = Iptv.withGuide(e, emptyList(), g)
        assertEquals(listOf("TFX", "Autre"), r.map { it.name })
        assertEquals(1, r[0].urls.size)
    }

    @Test
    fun enregistrement() {
        val s = Iptv.Store(tmp.root)
        s.load()
        val c = Iptv.merge(Iptv.parseM3u(m3u))[0]
        assertTrue(s.toggleFavMemory(c))
        s.mine.add("Moi" to "https://a.example.org/m.m3u8")
        s.country = "BE"
        s.save()
        s.mark(c.urls[0], false)
        val t = Iptv.Store(tmp.root)
        t.load()
        assertEquals("BE", t.country)
        assertEquals(c.urls, t.channels("favs")[0].urls)
        assertEquals("Moi", t.channels("mine")[0].name)
        assertNull(s.state(c))
        assertEquals(listOf(c.urls[1]), s.best(c))
        s.mark(c.urls[1], false)
        assertEquals(false, s.state(c))
    }

    @Test
    fun paysEtLangues() {
        fun e(id: String) = com.proappli.browser.data.TvEntry("x", id.substringBefore('@'), "", "", "https://a.example.org/x", false, id)
        assertTrue(Iptv.shown(e("Arte.fr@SD")))
        assertFalse(Iptv.shown(e("AajTak.in@SD")))
        assertFalse(Iptv.shown(e("")))
        assertFalse(Iptv.spoken(e(com.proappli.browser.data.IPTV_HIDDEN.first())))
    }
}
