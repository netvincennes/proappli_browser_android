package com.proappli.browser.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class RadioStation(
    val name: String,
    val url: String,
    val country: String = "",
    val favorite: Boolean = false,
    val custom: Boolean = false,
)

/** Radios web : mêmes presets que le bureau (assets/radios_presets.json) et profil radios.json. */
object RadiosCatalog {
    fun loadPresets(context: Context): List<RadioStation> {
        val out = ArrayList<RadioStation>()
        try {
            val text = context.assets.open("radios_presets.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
            val arr = JSONArray(text)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val url = o.optString("url").trim()
                val name = o.optString("name").trim()
                if (url.isEmpty() || name.isEmpty()) continue
                out.add(RadioStation(name, url, o.optString("country", "")))
            }
        } catch (_: Exception) {
        }
        return out
    }

    fun loadStored(file: File): List<RadioStation> {
        if (!file.exists()) return emptyList()
        return try {
            val arr = JSONArray(file.readText(Charsets.UTF_8))
            val out = ArrayList<RadioStation>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val url = o.optString("url").trim()
                val name = o.optString("name").trim()
                if (url.isEmpty()) continue
                out.add(
                    RadioStation(
                        name = name.ifEmpty { url },
                        url = url,
                        country = o.optString("country", ""),
                        favorite = o.optBoolean("favorite", false),
                        custom = o.optBoolean("custom", false),
                    )
                )
            }
            out
        } catch (_: Exception) {
            emptyList()
        }
    }

    /** Enregistre les radios favorites et personnalisées (format proche du radios.json du bureau). */
    fun saveStored(file: File, stations: List<RadioStation>) {
        try {
            val arr = JSONArray()
            for (s in stations) {
                arr.put(
                    JSONObject()
                        .put("name", s.name)
                        .put("url", s.url)
                        .put("country", s.country)
                        .put("favorite", s.favorite)
                        .put("custom", s.custom)
                        .put("logo", "")
                )
            }
            file.parentFile?.mkdirs()
            file.writeText(arr.toString(2) + "\n", Charsets.UTF_8)
        } catch (_: Exception) {
        }
    }
}
