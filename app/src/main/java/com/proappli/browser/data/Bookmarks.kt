package com.proappli.browser.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

/** Élément de favoris : mêmes clés que core/bookmarks.py (Bookmark). */
data class Bookmark(
    val title: String,
    val url: String,
    val added_at: String = "",
    val folder: String = "",
    /** Fichier .url dans proappli/monapp/bookmarks ; vide sans dossier choisi. */
    val path: String = "",
)

class BookmarksStore(private val file: File) {

    fun load(): List<Bookmark> {
        if (!file.exists()) return emptyList()
        return try {
            val arr = JSONArray(file.readText(Charsets.UTF_8))
            val out = ArrayList<Bookmark>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val url = o.optString("url", "").trim()
                if (url.isEmpty()) continue
                out.add(
                    Bookmark(
                        title = o.optString("title", "").trim().ifEmpty { url },
                        url = url,
                        added_at = o.optString("added_at", "").trim(),
                        folder = o.optString("folder", "").trim(),
                    )
                )
            }
            out
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun save(bookmarks: List<Bookmark>) {
        file.parentFile?.mkdirs()
        val arr = JSONArray()
        for (b in bookmarks) {
            arr.put(
                JSONObject()
                    .put("title", b.title)
                    .put("url", b.url)
                    .put("added_at", b.added_at)
                    .put("folder", b.folder)
            )
        }
        file.writeText(arr.toString(2) + "\n", Charsets.UTF_8)
    }

    fun add(bookmarks: List<Bookmark>, title: String, url: String, folder: String = ""): List<Bookmark> {
        val u = url.trim()
        if (u.isEmpty()) return bookmarks
        val t = title.trim().ifEmpty { u }
        val out = bookmarks.toMutableList()
        val idx = out.indexOfFirst { it.url == u }
        if (idx >= 0) {
            out[idx] = out[idx].copy(title = t, folder = folder.ifEmpty { out[idx].folder })
        } else {
            out.add(0, Bookmark(t, u, nowIso(), folder.trim()))
        }
        save(out)
        return out
    }

    fun remove(bookmarks: List<Bookmark>, url: String): List<Bookmark> {
        val out = bookmarks.filter { it.url != url }
        save(out)
        return out
    }

    fun update(bookmarks: List<Bookmark>, oldUrl: String, title: String, url: String, folder: String = ""): List<Bookmark> {
        val newUrl = url.trim()
        if (newUrl.isEmpty()) return bookmarks
        val newTitle = title.trim().ifEmpty { newUrl }
        val out = bookmarks.map {
            if (it.url == oldUrl) it.copy(title = newTitle, url = newUrl, folder = folder.trim()) else it
        }
        save(out)
        return out
    }

    /** direction : -1 vers le haut, +1 vers le bas (comme move_bookmark du bureau). */
    fun move(bookmarks: List<Bookmark>, url: String, direction: Int): List<Bookmark> {
        val out = bookmarks.toMutableList()
        val idx = out.indexOfFirst { it.url == url }
        if (idx < 0) return bookmarks
        val j = idx + direction
        if (j < 0 || j >= out.size) return bookmarks
        val tmp = out[idx]
        out[idx] = out[j]
        out[j] = tmp
        save(out)
        return out
    }

    /** Même format JSON que bookmarks.json sur le bureau (tableau indenté de 2 espaces). */
    fun exportJson(bookmarks: List<Bookmark>): String {
        val arr = JSONArray()
        for (b in bookmarks) {
            arr.put(
                JSONObject()
                    .put("title", b.title)
                    .put("url", b.url)
                    .put("added_at", b.added_at)
                    .put("folder", b.folder)
            )
        }
        return arr.toString(2) + "\n"
    }

    /**
     * Importe un fichier bookmarks.json du bureau (ou exporté par Android) et fusionne :
     * même URL → titre/dossier mis à jour ; nouvelle URL → ajoutée en tête.
     * Renvoie (nouvelle liste, nombre d'entrées importées).
     */
    fun importJson(bookmarks: List<Bookmark>, text: String): Pair<List<Bookmark>, Int> {
        val arr = try {
            JSONArray(text.trim())
        } catch (_: Exception) {
            return bookmarks to 0
        }
        val out = bookmarks.toMutableList()
        val added = ArrayList<Bookmark>()
        var count = 0
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val url = o.optString("url", "").trim()
            if (url.isEmpty()) continue
            val title = o.optString("title", "").trim().ifEmpty { url }
            val folder = o.optString("folder", "").trim()
            val addedAt = o.optString("added_at", "").trim().ifEmpty { nowIso() }
            val idx = out.indexOfFirst { it.url == url }
            if (idx >= 0) {
                out[idx] = out[idx].copy(title = title, folder = folder)
            } else {
                val newIdx = added.indexOfFirst { it.url == url }
                if (newIdx >= 0) {
                    added[newIdx] = added[newIdx].copy(title = title, folder = folder)
                } else {
                    added.add(Bookmark(title, url, addedAt, folder))
                }
            }
            count++
        }
        out.addAll(added)
        if (count > 0) save(out)
        return out to count
    }

    companion object {
        /** Même format que l'ISO Python : 2026-12-21T12:34:56+01:00. */
        fun nowIso(): String =
            OffsetDateTime.now().truncatedTo(ChronoUnit.SECONDS).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)
    }
}
