package com.proappli.browser.data

import android.content.Context
import org.json.JSONObject

/** Thème du bureau (fichiers .theme.json de data/themes), réutilisé tel quel sur Android. */
data class DesktopTheme(
    val id: String,
    val name: String,
    val bg: String,
    val sidebar: String,
    val surface: String,
    val surface2: String,
    val text: String,
    val muted: String,
    val accent: String,
    val accentText: String,
    val border: String,
    val danger: String,
)

object ThemeCatalog {
    private var cached: List<DesktopTheme>? = null

    fun load(context: Context): List<DesktopTheme> {
        cached?.let { return it }
        val list = ArrayList<DesktopTheme>()
        try {
            val names = context.assets.list("themes")
                ?.filter { it.endsWith(".theme.json") }
                ?.sorted()
                ?: emptyList()
            for (name in names) {
                try {
                    val text = context.assets.open("themes/$name").bufferedReader(Charsets.UTF_8).use { it.readText() }
                    val o = JSONObject(text)
                    list.add(
                        DesktopTheme(
                            id = o.getString("id"),
                            name = o.getString("name"),
                            bg = o.getString("bg"),
                            sidebar = o.getString("sidebar"),
                            surface = o.getString("surface"),
                            surface2 = o.getString("surface2"),
                            text = o.getString("text"),
                            muted = o.getString("muted"),
                            accent = o.getString("accent"),
                            accentText = o.getString("accent_text"),
                            border = o.getString("border"),
                            danger = o.getString("danger"),
                        )
                    )
                } catch (_: Exception) {
                }
            }
        } catch (_: Exception) {
        }
        cached = list
        return list
    }

    fun find(context: Context, id: String): DesktopTheme? = load(context).firstOrNull { it.id == id }
}
