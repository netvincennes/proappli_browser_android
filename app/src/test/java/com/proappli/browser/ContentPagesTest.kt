package com.proappli.browser

import com.proappli.browser.data.Feeds
import com.proappli.browser.data.Weather
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ContentPagesTest {

    @Test
    fun weatherLabelsAndAqi() {
        assertEquals("Dégagé" to "☀️", Weather.weatherLabel(0))
        assertEquals("Orage" to "⛈️", Weather.weatherLabel(95))
        assertEquals("Conditions inconnues" to "🌡️", Weather.weatherLabel(12345))
        assertEquals("Bon", Weather.aqiLabel(15))
        assertEquals("Très mauvais", Weather.aqiLabel(120))
        assertEquals("", Weather.aqiLabel(null))
    }

    @Test
    fun weatherDailyAndHourlyRows() {
        val forecast = JSONObject(
            """{"current":{"time":"2026-12-23T14:15"},"daily":{"time":["2026-12-23","2026-12-24"],"weather_code":[2,61],
               "temperature_2m_max":[10.5,8.0],"temperature_2m_min":[2.0,1.5],"precipitation_probability_max":[10,80]},
               "hourly":{"time":["2026-12-23T09:00","2026-12-23T14:00","2026-12-23T15:00"],
               "temperature_2m":[5.0,9.0,8.5],"precipitation_probability":[0,20,60]}}"""
        )
        val daily = Weather.dailyRows(forecast)
        assertEquals(2, daily.size)
        assertEquals(2, daily[0].code)
        assertEquals(10.5, daily[0].tMax!!, 0.001)
        assertEquals(80, daily[1].precip)
        val hourly = Weather.hourlyRows(forecast, 8)
        // commence à l'heure courante (14:00)
        assertEquals("2026-12-23T14:00", hourly.first().time)
        assertEquals(9.0, hourly.first().temp!!, 0.001)
        assertEquals(2, hourly.size)
    }

    @Test
    fun rssAndAtomParsing() {
        val rss = """<?xml version="1.0"?><rss><channel><title>Flux</title>
            <item><title><![CDATA[Bonjour &amp; <b>monde</b>]]></title><link>https://exemple.fr/a</link></item>
            <item><title>Deuxième &quot;article&quot;</title><link>https://exemple.fr/b?x=1&amp;y=2</link></item>
            </channel></rss>"""
        val items = Feeds.parseFeed(rss, 8)
        assertEquals(2, items.size)
        assertEquals("Bonjour & monde", items[0].first)
        assertEquals("https://exemple.fr/a", items[0].second)
        assertEquals("Deuxième \"article\"", items[1].first)
        assertEquals("https://exemple.fr/b?x=1&y=2", items[1].second)

        val atom = """<feed xmlns="http://www.w3.org/2005/Atom">
            <entry><title>Article Atom</title><link rel="alternate" href="https://atom.test/un"/></entry>
            <entry><title>Deux</title><link href="https://atom.test/deux"/></entry></feed>"""
        val atomItems = Feeds.parseFeed(atom, 8)
        assertEquals(2, atomItems.size)
        assertEquals("Article Atom", atomItems[0].first)
        assertEquals("https://atom.test/un", atomItems[0].second)
        // limite respectée
        assertEquals(1, Feeds.parseFeed(rss, 1).size)
        assertTrue(Feeds.parseFeed("<html></html>", 5).isEmpty())
    }
}
