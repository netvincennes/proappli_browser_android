package com.proappli.browser.data

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class GeoPlace(
    val name: String,
    val country: String = "",
    val admin1: String = "",
    val latitude: Double,
    val longitude: Double,
) {
    val label: String
        get() = listOf(name, admin1, country).filter { it.isNotBlank() }.distinct().joinToString(", ")
}

data class DailyWeather(
    val date: String,
    val code: Int,
    val tMax: Double?,
    val tMin: Double?,
    val precip: Int?,
)

data class HourlyWeather(val time: String, val temp: Double?, val precip: Int?)

/**
 * Météo locale via Open-Meteo (miroir de core/weather.py) : aucune géolocalisation automatique,
 * la ville est choisie manuellement ; les préférences vont dans profiles/default/weather.json
 * (mêmes clés que le bureau : query, label, latitude, longitude, resolved_query).
 */
object Weather {
    private const val UA = "PrivateBrowser-Android/0.7 (local; contact: none)"
    private const val GEOCODE_URL = "https://geocoding-api.open-meteo.com/v1/search"
    private const val FORECAST_URL = "https://api.open-meteo.com/v1/forecast"
    private const val AIR_URL = "https://air-quality-api.open-meteo.com/v1/air-quality"

    const val MAX_SAVED = 30

    fun samePlace(a: GeoPlace, b: GeoPlace): Boolean =
        kotlin.math.abs(a.latitude - b.latitude) < 0.01 && kotlin.math.abs(a.longitude - b.longitude) < 0.01

    /** Villes gardées : même format que core/weather.py ([{name, latitude, longitude}]), sans doublons. */
    fun parseSaved(arr: JSONArray?): List<GeoPlace> {
        val out = ArrayList<GeoPlace>()
        for (i in 0 until (arr?.length() ?: 0)) {
            val o = arr?.optJSONObject(i) ?: continue
            val name = o.optString("name").trim()
            val lat = o.optDouble("latitude", Double.NaN)
            val lon = o.optDouble("longitude", Double.NaN)
            if (name.isEmpty() || lat.isNaN() || lon.isNaN() || lat !in -90.0..90.0 || lon !in -180.0..180.0) continue
            val p = GeoPlace(name = name.take(120), latitude = lat, longitude = lon)
            if (out.none { samePlace(it, p) }) out.add(p)
            if (out.size >= MAX_SAVED) break
        }
        return out
    }

    fun savedToJson(places: List<GeoPlace>): JSONArray = JSONArray().apply {
        places.forEach { put(JSONObject().put("name", it.name).put("latitude", it.latitude).put("longitude", it.longitude)) }
    }

    private fun getJson(url: String, timeoutMs: Int = 10000): JSONObject {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
            requestMethod = "GET"
            setRequestProperty("User-Agent", UA)
            setRequestProperty("Accept", "application/json")
        }
        try {
            val code = conn.responseCode
            val text = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            if (code !in 200..299) throw IllegalStateException(t("Open-Meteo a répondu {0}", code))
            if (text.length > 1024 * 1024) throw IllegalStateException(t("Réponse météo trop volumineuse"))
            return JSONObject(text)
        } finally {
            conn.disconnect()
        }
    }

    fun geocode(query: String, count: Int = 5): List<GeoPlace> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        val url = "$GEOCODE_URL?name=${URLEncoder.encode(q, "UTF-8")}&count=$count&language=${I18n.current}&format=json"
        val o = getJson(url)
        val arr = o.optJSONArray("results") ?: return emptyList()
        val out = ArrayList<GeoPlace>()
        for (i in 0 until arr.length()) {
            val r = arr.optJSONObject(i) ?: continue
            val lat = r.optDouble("latitude", Double.NaN)
            val lon = r.optDouble("longitude", Double.NaN)
            if (lat.isNaN() || lon.isNaN()) continue
            out.add(
                GeoPlace(
                    name = r.optString("name"),
                    country = r.optString("country"),
                    admin1 = r.optString("admin1", ""),
                    latitude = lat,
                    longitude = lon,
                )
            )
        }
        return out
    }

    fun fetchSnapshot(lat: Double, lon: Double, label: String): JSONObject {
        val forecastUrl = "$FORECAST_URL?latitude=$lat&longitude=$lon" +
            "&current=temperature_2m,relative_humidity_2m,apparent_temperature,weather_code,wind_speed_10m" +
            "&hourly=temperature_2m,precipitation_probability" +
            "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max" +
            "&timezone=auto&forecast_days=7"
        val forecast = getJson(forecastUrl)
        var air = JSONObject()
        try {
            air = getJson("$AIR_URL?latitude=$lat&longitude=$lon&current=european_aqi")
        } catch (_: Exception) {
        }
        return JSONObject()
            .put("latitude", lat)
            .put("longitude", lon)
            .put("label", label)
            .put("forecast", forecast)
            .put("air", air)
            .put("ts", System.currentTimeMillis() / 1000)
    }

    fun weatherLabel(code: Int): Pair<String, String> = when (code) {
        0 -> t("Dégagé") to "☀️"
        1 -> t("Principalement dégagé") to "🌤️"
        2 -> t("Partiellement nuageux") to "⛅"
        3 -> t("Couvert") to "☁️"
        45, 48 -> t("Brouillard") to "🌫️"
        51, 53, 55 -> t("Bruine") to "🌦️"
        56, 57, 66, 67 -> t("Pluie verglaçante") to "🌧️"
        61, 63, 65 -> t("Pluie") to "🌧️"
        71, 73, 75, 77 -> t("Neige") to "🌨️"
        80, 81 -> t("Averses") to "🌦️"
        82 -> t("Averses fortes") to "⛈️"
        85, 86 -> t("Averses de neige") to "🌨️"
        95, 96, 99 -> t("Orage") to "⛈️"
        else -> t("Conditions inconnues") to "🌡️"
    }

    fun aqiLabel(aqi: Int?): String = when {
        aqi == null -> ""
        aqi <= 20 -> t("Bon")
        aqi <= 40 -> t("Correct")
        aqi <= 60 -> t("Moyen")
        aqi <= 80 -> t("Médiocre")
        aqi <= 100 -> t("Mauvais")
        else -> t("Très mauvais")
    }

    fun dailyRows(forecast: JSONObject): List<DailyWeather> {
        val d = forecast.optJSONObject("daily") ?: return emptyList()
        val times = d.optJSONArray("time") ?: return emptyList()
        val codes = d.optJSONArray("weather_code")
        val tmax = d.optJSONArray("temperature_2m_max")
        val tmin = d.optJSONArray("temperature_2m_min")
        val prec = d.optJSONArray("precipitation_probability_max")
        val out = ArrayList<DailyWeather>()
        for (i in 0 until times.length()) {
            out.add(
                DailyWeather(
                    date = times.optString(i),
                    code = codes?.optInt(i, -1) ?: -1,
                    tMax = tmax?.optDouble(i, Double.NaN)?.takeUnless { it.isNaN() },
                    tMin = tmin?.optDouble(i, Double.NaN)?.takeUnless { it.isNaN() },
                    precip = prec?.optInt(i, -1)?.takeIf { it >= 0 },
                )
            )
        }
        return out
    }

    fun hourlyRows(forecast: JSONObject, hours: Int = 12): List<HourlyWeather> {
        val h = forecast.optJSONObject("hourly") ?: return emptyList()
        val times = h.optJSONArray("time") ?: return emptyList()
        val temps = h.optJSONArray("temperature_2m")
        val precs = h.optJSONArray("precipitation_probability")
        val currentTime = forecast.optJSONObject("current")?.optString("time") ?: ""
        var start = 0
        if (currentTime.isNotEmpty()) {
            val target = currentTime.take(13) + ":00"
            for (i in 0 until times.length()) {
                if (times.optString(i) == target) {
                    start = i
                    break
                }
            }
        }
        val out = ArrayList<HourlyWeather>()
        var i = start
        while (i < minOf(start + hours, times.length())) {
            out.add(
                HourlyWeather(
                    time = times.optString(i),
                    temp = temps?.optDouble(i, Double.NaN)?.takeUnless { it.isNaN() },
                    precip = precs?.optInt(i, -1)?.takeIf { it >= 0 },
                )
            )
            i++
        }
        return out
    }
}
