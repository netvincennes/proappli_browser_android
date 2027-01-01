package com.proappli.browser

import com.proappli.browser.data.Forum
import com.proappli.browser.data.Geohash
import com.proappli.browser.data.I18n
import com.proappli.browser.data.Listing
import com.proappli.browser.data.Listings
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class BoardTest {
    private val a = "a".repeat(64)
    private val b = "b".repeat(64)

    @Before fun fr() { I18n.choice = "fr" }
    @After fun fin() { I18n.choice = I18n.AUTO }

    private fun ev(id: String, who: String, kind: Int, at: Long, tags: List<List<String>>, text: String = "") =
        JSONObject().put("id", id).put("pubkey", who).put("kind", kind).put("created_at", at).put("content", text).put("tags", JSONArray(tags.map { JSONArray(it) }))

    private fun ad(id: String, title: String, who: String = a, d: String = id, at: Long = 10, x: Listings.Draft = Listings.Draft(title)) = ev(id, who, 30402, at, Listings.tags(x, d, at))

    /** Valeurs calculées par core/geohash.py. */
    @Test
    fun geohash() {
        assertEquals("u09tz", Geohash.encode(48.8474, 2.4395, 5))
        assertEquals("r3gx2gg", Geohash.encode(-33.86, 151.21, 7))
        assertEquals("u09k,u09m,u09q,u09s,u09t,u09u,u09v,u09w,u09y", Geohash.cells(48.8474, 2.4395, 10.0, 4, 120).sorted().joinToString(","))
        assertEquals(387.5199927299253, Geohash.distanceKm("u09tv", 45.764, 4.8357), 0.01)
        assertEquals(0.0, Geohash.distanceKm(Geohash.encode(48.8474, 2.4395, 5), 48.8474, 2.4395), 0.0)
        assertTrue(Geohash.valid("u09t") && !Geohash.valid("") && !Geohash.valid("aé"))
        assertTrue(Geohash.cells(48.0, 2.0, 300.0, 5, 200).isEmpty())
    }

    @Test
    fun prix() {
        assertEquals(listOf("12.5", "0", "1200", "", "", "0.00001"), listOf("12,50 €", "0", "1 200", "-3", "à débattre", "0.00001").map { Listings.number(it) })
        fun p(v: String, c: String, f: String = "") = Listings.price(Listings.parse(ad("1", "T", x = Listings.Draft("T", price = v, currency = c, frequency = f)))!!)
        assertEquals(listOf("50 €", "15 € / mois", "Gratuit", "\$9.99", "21 sats", ""), listOf(p("50", "EUR"), p("15", "EUR", "month"), p("0", "EUR"), p("9,99", "USD"), p("21", "SAT"), p("", "EUR")))
    }

    @Test
    fun annoncePubliee() {
        val x = Listings.Draft("Vélo", "", "Bon état", "80", "EUR", "", "Vincennes", "#Vélo, sport sport <b>", listOf("https://x.org/a.jpg", "http://x.org/b.jpg"), 48.8474, 2.4395, 5)
        val l = Listings.parse(ad("1", "", x = x))!!
        assertEquals("u09tz", l.geohash)
        assertEquals(listOf("vélo", "sport"), l.categories)
        assertEquals(listOf("https://x.org/a.jpg"), l.images)
        assertEquals(listOf("u09tz".take(4), "u09tz"), Listings.tags(x, "d", 1).filter { it[0] == "g" }.map { it[1] })
        val s = Listings.parse(ad("2", "", x = Listings.draft(l, true)))!!
        assertTrue(s.sold && s.title == "Vélo" && s.geohash == l.geohash && s.categories == l.categories && s.date == l.date)
        assertNull(Listings.parse(ev("1", a, 1, 1, emptyList())))
    }

    @Test
    fun versionsEtSuppressions() {
        val old = ad("1", "Ancien", d = "x", at = 10)
        val new = ad("2", "Nouveau", d = "x", at = 20)
        val other = ad("3", "Autre", who = b, d = "x", at = 5)
        fun titles(l: List<JSONObject>) = l.map { Listings.parse(it)!!.title }.toSet()
        assertEquals(setOf("Nouveau", "Autre"), titles(Listings.latest(listOf(new, old, other))))
        val gone = Listings.deletion(Listings.parse(new)!!)
        assertEquals(setOf("Nouveau", "Autre"), titles(Listings.latest(listOf(new, other), listOf(ev("d", b, 5, 30, gone)))))     // pas l'auteur
        assertEquals(setOf("Autre"), titles(Listings.latest(listOf(new, old, other), listOf(ev("d", a, 5, 30, gone)))))
        val again = ad("4", "Revenu", d = "x", at = 40)
        assertEquals(setOf("Revenu", "Autre"), titles(Listings.latest(listOf(again, other), listOf(ev("d", a, 5, 30, gone)))))
    }

    @Test
    fun rechercheEtTri() {
        fun l(id: String, t: String, price: String, lat: Double?, lon: Double?): Listing = Listings.parse(ad(id, t, at = id.toLong(), x = Listings.Draft(t, price = price, lat = lat, lon = lon, categories = "sport")))!!
        val all = listOf(l("1", "Vélo d'été", "80", 48.85, 2.44), l("2", "Ballon", "", 45.76, 4.83), l("3", "Écharpe", "5", null, null))
        fun ids(q: Listings.Query) = Listings.select(all, q).joinToString("") { it.id }
        assertEquals("321", ids(Listings.Query()))
        assertEquals("1", ids(Listings.Query(words = "ETE velo")))
        assertEquals("312", ids(Listings.Query(sort = "price")))
        assertEquals("132", ids(Listings.Query(sort = "price-desc")))
        assertEquals("1", ids(Listings.Query(lat = 48.8474, lon = 2.4395, radiusKm = 10)))
        assertEquals("", ids(Listings.Query(category = "auto")))
        assertEquals(listOf("sport" to 3), Listings.categories(all))
        assertEquals(1, Listings.filters(null, null, 0).size)
        assertTrue(Listings.RADIUS.all { Listings.filters(48.8, 2.4, it).size >= 2 })
    }

    @Test
    fun forums() {
        val first = ev("r".repeat(64), a, 1, 1, listOf(listOf("t", "x")), "Bonjour")
        assertEquals("" to "", Forum.parents(first))
        val t1 = Forum.tags("nostrfr", first)
        assertEquals(listOf(listOf("t", "nostrfr"), listOf("e", "r".repeat(64), "", "root"), listOf("p", a)), t1)
        val second = ev("s".repeat(64), b, 1, 2, t1)
        val third = ev("u".repeat(64), a, 1, 3, Forum.tags("nostrfr", second))
        assertEquals("s".repeat(64) to "r".repeat(64), Forum.parents(third))
        assertEquals("z" to "y", Forum.parents(ev("1", a, 1, 1, listOf(listOf("e", "y"), listOf("e", "z")))))
        assertEquals("" to "", Forum.parents(ev("1", a, 1, 1, listOf(listOf("e", "y", "", "mention")))))
        assertEquals("nostrfr", Forum.clean(" #NostrFR "))
        assertFalse(Forum.clean("<a b>").contains("<"))
    }
}
