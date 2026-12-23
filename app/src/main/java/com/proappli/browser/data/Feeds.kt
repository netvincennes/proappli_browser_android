package com.proappli.browser.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class FeedSource(val name: String, val url: String, val category: String = "")

data class NewsArticle(val title: String, val url: String, val source: String)

/** Actualités RSS/Atom : catalogue du bureau (assets/feeds_catalog.json) + profiles/default/feeds.json. */
object Feeds {
    private const val UA = "PrivateBrowser-Android/0.7 (local; contact: none)"

    fun loadCatalog(context: Context): List<FeedSource> {
        val out = ArrayList<FeedSource>()
        try {
            val text = context.assets.open("feeds_catalog.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
            val arr = JSONArray(text)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val url = o.optString("url").trim()
                if (url.isEmpty()) continue
                out.add(FeedSource(o.optString("name").trim().ifEmpty { url }, url, o.optString("category", "")))
            }
        } catch (_: Exception) {
        }
        return out
    }

    fun defaultFeeds(context: Context): List<FeedSource> {
        val out = ArrayList<FeedSource>()
        try {
            val text = context.assets.open("feeds_default.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
            val arr = JSONArray(text)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val url = o.optString("url").trim()
                if (url.isEmpty()) continue
                out.add(FeedSource(o.optString("name").trim().ifEmpty { url }, url))
            }
        } catch (_: Exception) {
        }
        return out
    }

    fun loadSubscribed(file: File, defaults: List<FeedSource>): List<FeedSource> {
        if (!file.exists()) return defaults
        return try {
            val arr = JSONArray(file.readText(Charsets.UTF_8))
            val out = ArrayList<FeedSource>()
            val seen = HashSet<String>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val url = o.optString("url").trim()
                if (url.isEmpty()) continue
                if (!url.startsWith("http://") && !url.startsWith("https://")) continue
                val key = url.lowercase()
                if (!seen.add(key)) continue
                out.add(FeedSource(o.optString("name").trim().ifEmpty { url }, url))
            }
            out.ifEmpty { defaults }
        } catch (_: Exception) {
            defaults
        }
    }

    fun saveSubscribed(file: File, feeds: List<FeedSource>) {
        try {
            val arr = JSONArray()
            for (f in feeds) arr.put(JSONObject().put("name", f.name).put("url", f.url))
            file.parentFile?.mkdirs()
            file.writeText(arr.toString(2) + "\n", Charsets.UTF_8)
        } catch (_: Exception) {
        }
    }

    fun fetchFeed(url: String, limit: Int = 8, timeoutMs: Int = 10000): List<Pair<String, String>> {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
            requestMethod = "GET"
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", UA)
            setRequestProperty("Accept", "application/rss+xml, application/atom+xml, application/xml, text/xml, */*")
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) throw IllegalStateException("HTTP $code")
            val text = conn.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                val sb = StringBuilder()
                val buf = CharArray(8192)
                while (true) {
                    val n = reader.read(buf)
                    if (n < 0) break
                    sb.append(buf, 0, n)
                    if (sb.length > 2 * 1024 * 1024) break
                }
                sb.toString()
            }
            return parseFeed(text, limit)
        } finally {
            conn.disconnect()
        }
    }

    /** Parse RSS 2.0 (<item>) et Atom (<entry>) : (titre, lien). */
    fun parseFeed(xml: String, limit: Int = 8): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>()
        val blocks = Regex("<item[\\s\\S]*?</item>|<entry[\\s\\S]*?</entry>", RegexOption.IGNORE_CASE).findAll(xml)
        for (m in blocks) {
            val block = m.value
            val rawTitle = tagValue(block, "title") ?: continue
            val title = cleanText(rawTitle)
            if (title.isBlank()) continue
            var link = cleanText(tagValue(block, "link") ?: "")
            if (link.isBlank() || !link.startsWith("http")) {
                val lm = Regex("<link[^>]*href=[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE).find(block)
                link = lm?.groupValues?.get(1)?.trim() ?: ""
            }
            if (link.isBlank()) continue
            out.add(title to link)
            if (out.size >= limit) break
        }
        return out
    }

    private fun tagValue(block: String, tag: String): String? {
        val m = Regex("<$tag(?:\\s[^>]*)?>([\\s\\S]*?)</$tag>", RegexOption.IGNORE_CASE).find(block) ?: return null
        return m.groupValues[1].trim()
    }

    fun cleanText(raw: String): String {
        var s = raw.trim()
        if (s.startsWith("<![CDATA[") && s.endsWith("]]>")) s = s.substring(9, s.length - 3)
        s = s.replace(Regex("<[^>]+>"), " ")
        s = s.replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
        s = Regex("&#(x?[0-9a-fA-F]+);").replace(s) { m ->
            val v = m.groupValues[1]
            val code = if (v.startsWith("x", true)) v.substring(1).toIntOrNull(16) else v.toIntOrNull()
            if (code != null && code > 0) String(Character.toChars(code)) else " "
        }
        return s.replace(Regex("\\s+"), " ").trim()
    }
}
