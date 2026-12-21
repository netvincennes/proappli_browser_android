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

    companion object {
        /** Même format que l'ISO Python : 2026-12-21T12:34:56+01:00. */
        fun nowIso(): String =
            OffsetDateTime.now().truncatedTo(ChronoUnit.SECONDS).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)
    }
}
