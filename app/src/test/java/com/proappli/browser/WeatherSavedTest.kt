package com.proappli.browser

import com.proappli.browser.data.GeoPlace
import com.proappli.browser.data.Weather
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Test

class WeatherSavedTest {
    @Test
    fun villesGardeesNettoyeesEtRelues() {
        val raw = JSONArray(
            """[{"name":"Vincennes, France","latitude":48.8478,"longitude":2.4392},
                {"name":"Doublon","latitude":48.848,"longitude":2.439},
                {"name":"","latitude":1,"longitude":1},{"name":"Hors carte","latitude":120,"longitude":0},
                {"name":"Sans position"},{"name":"Haïfa","latitude":32.8184,"longitude":34.9885}]"""
        )
        val places = Weather.parseSaved(raw)
        assertEquals(listOf("Vincennes, France", "Haïfa"), places.map { it.name })
        assertEquals(places, Weather.parseSaved(Weather.savedToJson(places)))
        assertEquals(emptyList<GeoPlace>(), Weather.parseSaved(null))
    }
}
