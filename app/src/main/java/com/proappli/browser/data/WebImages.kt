package com.proappli.browser.data

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException

class WebImage(val title: String, val by: String, val licence: String, val url: String, val thumb: String, val page: String) {
    fun credit() = listOf(by, licence, page).filter { it.isNotEmpty() }.joinToString(" — ")
}

/** Images libres sur le web (Openverse), sans compte ni clé. Mêmes règles que core/webimages.py. */
class WebImages(private val http: OkHttpClient) {
    private fun get(url: String, max: Int): ByteArray = http.newCall(Request.Builder().url(url).header("User-Agent", "PrivateBrowser/0.1").build()).execute().use { r ->
        if (!r.isSuccessful) throw IOException(t("Ce site ne répond pas ({0}).", r.code))
        if (!r.request.url.isHttps) throw IOException(t("Adresse refusée."))
        BookReader.readLimited(r.body!!.byteStream(), max)
    }

    /** (images, il y en a d'autres) */
    fun search(words: String, page: Int): Pair<List<WebImage>, Boolean> {
        val u = API.toHttpUrl().newBuilder().addQueryParameter("q", words.take(200)).addQueryParameter("page_size", "20").addQueryParameter("page", "$page").build()
        val d = JSONObject(String(get(u.toString(), 4 * 1024 * 1024)))
        return parse(d) to (page < d.optInt("page_count"))
    }

    fun thumb(url: String): ByteArray = get(url, 4 * 1024 * 1024)

    fun image(url: String): ByteArray = get(url, 12 * 1024 * 1024)

    fun download(w: WebImage): Pair<ByteArray, String> {
        val b = get(w.url, 40 * 1024 * 1024)
        val ext = PageSave.imageKind(b)
        if (ext.isEmpty()) throw IOException(t("Ce site n’a pas renvoyé une image."))
        return b to ext
    }

    companion object {
        const val API = "https://api.openverse.org/v1/images/"

        private fun https(v: String) = v.replace(Regex("^http://"), "https://").takeIf { it.matches(Regex("https://[^\\s\"'<>]+")) } ?: ""

        private fun line(v: String, n: Int) = (if (v == "null") "" else v).replace(Regex("\\s+"), " ").trim().take(n)

        fun parse(d: JSONObject): List<WebImage> {
            val a = d.optJSONArray("results") ?: return emptyList()
            return (0 until a.length()).mapNotNull { a.optJSONObject(it) }.mapNotNull { x ->
                val url = https(x.optString("url"))
                val thumb = https(x.optString("thumbnail"))
                if (url.isEmpty() || !thumb.startsWith(API) || x.optBoolean("mature")) return@mapNotNull null
                val code = line(x.optString("license"), 20)
                val lic = when (code) { "" -> ""; "pdm" -> t("domaine public"); "cc0" -> "CC0"; else -> "CC ${code.uppercase()} ${line(x.optString("license_version"), 8)}".trim() }
                WebImage(line(x.optString("title"), 100).ifEmpty { "Image" }, line(x.optString("creator"), 80), lic, url, thumb, https(x.optString("foreign_landing_url")))
            }
        }
    }
}
