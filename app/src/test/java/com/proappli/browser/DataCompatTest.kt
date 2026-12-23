package com.proappli.browser

import com.proappli.browser.data.Blocker
import com.proappli.browser.data.BookmarksStore
import com.proappli.browser.data.BrowserSettings
import com.proappli.browser.data.Privacy
import com.proappli.browser.data.SettingsStore
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Compatibilité des formats et règles avec core/blocker.py, core/privacy.py, core/bookmarks.py, core/config.py. */
class DataCompatTest {

    @Test
    fun blockerNormalizeAndMatch() {
        assertEquals("ads.example.com", Blocker.normalizeDomain("||Ads.Example.com^"))
        assertEquals("example.com", Blocker.normalizeDomain("https://Example.com:8080/path"))
        assertEquals("", Blocker.normalizeDomain("!commentaire"))
        val b = Blocker(listOf("doubleclick.net", "tracker.org"), listOf("safe.doubleclick.net"))
        val blocked = b.checkUrl("https://ad.doubleclick.net/x")
        assertTrue(blocked.blocked)
        assertEquals("blacklisted", blocked.reason)
        assertEquals("doubleclick.net", blocked.matchedRule)
        val allowed = b.checkUrl("https://safe.doubleclick.net/x")
        assertFalse(allowed.blocked)
        assertEquals("whitelisted", allowed.reason)
        assertFalse(b.checkUrl("https://example.com/").blocked)
    }

    @Test
    fun blockerParsesListFormats() {
        val parsed = Blocker.parseListText(
            "# commentaire\n0.0.0.0 ads.test\n||track.example^\nplain.org\n!ignore\n"
        )
        assertEquals(listOf("ads.test", "plain.org", "track.example"), parsed)
    }

    @Test
    fun privacyCleanUrlMatchesDesktop() {
        assertEquals(
            "https://example.com/page?id=42#top",
            Privacy.cleanUrl("https://example.com/page?utm_source=x&id=42&fbclid=abc&si=1#top")
        )
        assertEquals(
            "https://example.com/page",
            Privacy.cleanUrl("https://example.com/page")
        )
        assertEquals(
            "https://example.com/page",
            Privacy.cleanUrl("https://example.com/page?utm_campaign=y&gclid=1")
        )
        assertEquals("http://localhost:8080/", Privacy.upgradeToHttps("http://localhost:8080/"))
        assertEquals("https://example.com/a", Privacy.upgradeToHttps("http://example.com/a"))
    }

    @Test
    fun bookmarksFileKeepsDesktopShape() {
        val tmp = File.createTempFile("bookmarks", ".json")
        tmp.delete()
        val store = BookmarksStore(tmp)
        assertTrue(store.load().isEmpty())
        var list = store.add(emptyList(), "ProAppli", "https://proappli.com/")
        list = store.add(list, "Jeux", "https://proappli.com/_play/")
        // même URL : mise à jour sans doublon
        list = store.add(list, "ProAppli (modifié)", "https://proappli.com/")
        assertEquals(2, list.size)
        assertEquals("ProAppli (modifié)", list.first { it.url == "https://proappli.com/" }.title)
        val arr = org.json.JSONArray(tmp.readText())
        assertEquals(2, arr.length())
        assertEquals("https://proappli.com/_play/", arr.getJSONObject(0).getString("url"))
        assertEquals("", arr.getJSONObject(0).getString("folder"))
        val reloaded = store.load()
        assertEquals(2, reloaded.size)
        assertTrue(reloaded[0].added_at.isNotEmpty())
        val afterRemove = store.remove(reloaded, "https://proappli.com/_play/")
        assertEquals(1, afterRemove.size)
        assertEquals(1, store.load().size)
        tmp.delete()
    }

    @Test
    fun bookmarksUpdateMoveAndImportExport() {
        val tmp = File.createTempFile("bookmarks2", ".json")
        tmp.delete()
        val store = BookmarksStore(tmp)
        var list = store.add(emptyList(), "Un", "https://un.test/", "Travail")
        list = store.add(list, "Deux", "https://deux.test/")
        list = store.add(list, "Trois", "https://trois.test/")
        list = store.update(list, "https://deux.test/", "Deux modifié", "https://deux2.test/", "Perso")
        assertEquals("Deux modifié", list.first { it.url == "https://deux2.test/" }.title)
        assertEquals("Perso", list.first { it.url == "https://deux2.test/" }.folder)
        // move : +1 descend l'élément dans la liste
        val before = list.indexOfFirst { it.url == "https://trois.test/" }
        list = store.move(list, "https://trois.test/", +1)
        assertEquals(before + 1, list.indexOfFirst { it.url == "https://trois.test/" })
        // export → import dans une base vide
        val exported = store.exportJson(list)
        val tmp2 = File.createTempFile("bookmarks3", ".json")
        tmp2.delete()
        val store2 = BookmarksStore(tmp2)
        val (imported, count) = store2.importJson(emptyList(), exported)
        assertEquals(3, count)
        assertEquals(list.map { it.url }, imported.map { it.url })
        // import en double : mise à jour sans doublon
        val (again, count2) = store2.importJson(imported, exported)
        assertEquals(3, count2)
        assertEquals(3, again.size)
        // JSON invalide : rien d'importé
        val (same, bad) = store2.importJson(again, "pas du json")
        assertEquals(0, bad)
        assertEquals(3, same.size)
        tmp.delete()
        tmp2.delete()
    }

    @Test
    fun settingsRoundTripAndPreservesUnknownKeys() {
        val tmp = File.createTempFile("settings", ".json")
        tmp.writeText(
            """{"search_name":"DuckDuckGo","donation_lud16":"proappli@blink.sv","custom_key":123}"""
        )
        val store = SettingsStore(tmp)
        val loaded = store.load()
        assertEquals("DuckDuckGo", loaded.search_name)
        assertEquals("standard", loaded.protection_level)
        assertTrue(loaded.adblock_enabled)
        val updated = loaded.copy(
            protection_level = "strict",
            whitelist = listOf("exemple.fr"),
            blacklist = listOf("pub.test"),
            clean_on_exit = true,
        )
        store.save(updated)
        val reloaded = store.load()
        assertEquals(updated, reloaded)
        val raw = JSONObject(tmp.readText())
        assertEquals("proappli@blink.sv", raw.getString("donation_lud16"))
        assertEquals(123, raw.getInt("custom_key"))
        assertEquals("strict", raw.getString("protection_level"))
        tmp.delete()
    }

    @Test
    fun settingsDefaultsMatchDesktop() {
        val d = BrowserSettings()
        assertEquals("pb://home", d.home_url)
        assertEquals("ProAppli Search", d.search_name)
        assertEquals("https://proappli.com/websearch.php?q={query}&type=web&lang=fr&format=html", d.search_url)
        assertEquals(listOf("ads-trackers", "phishing-local"), d.enabled_blocklists)
        assertEquals("standard", d.protection_level)
    }
}
