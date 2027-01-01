package com.proappli.browser.data

import com.proappli.browser.nostr.NostrCrypto
import com.proappli.browser.nostr.NostrJson
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Base64

data class BlossomResult(
    val ok: Boolean,
    val url: String = "",
    val message: String = "",
    val status: Int = 0,
    val sha256: String = "",
    val size: Int = 0,
    val mime: String = "",
)

/**
 * Partage de petit fichier via Blossom (BUD-01 / NIP-24242), miroir de core/blossom.py :
 * calcule le sha256, signe un événement kind 24242 « upload » avec la clé Nostr active,
 * PUT le fichier sur <serveur>/upload avec l'en-tête Authorization: Nostr <event base64>.
 */
object Blossom {
    const val DEFAULT_SERVER = "https://blossom.primal.net"

    private fun sha256Hex(data: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }

    fun authHeader(
        privHex: String,
        pubHex: String,
        sha256Hex: String,
        size: Int,
        filename: String,
        mime: String,
    ): String {
        val now = System.currentTimeMillis() / 1000
        val ev = LinkedHashMap<String, Any?>()
        ev["content"] = "Upload " + (filename.ifBlank { "file" })
        ev["created_at"] = now
        ev["kind"] = 24242
        ev["tags"] = listOf(
            listOf("t", "upload"),
            listOf("x", sha256Hex),
            listOf("size", size.toString()),
            listOf("m", mime),
            listOf("expiration", (now + 600).toString()),
        )
        val signed = NostrCrypto.signEvent(ev, privHex, pubHex)
        val raw = NostrJson.canonical(signed).toByteArray(Charsets.UTF_8)
        return "Nostr " + Base64.getEncoder().encodeToString(raw)
    }

    private fun parseUrl(body: String, server: String, sha: String): String {
        val text = body.trim()
        if (text.isEmpty()) return ""
        val obj: Any = try {
            val first = text.trimStart().firstOrNull()
            if (first == '[') JSONArray(text).opt(0) ?: return "" else JSONObject(text)
        } catch (_: Exception) {
            return if (text.startsWith("http")) text else ""
        }
        if (obj !is JSONObject) return ""
        for (key in listOf("url", "download_url", "href")) {
            val v = obj.optString(key, "").trim()
            if (v.isNotEmpty()) return v
        }
        if (obj.optString("sha256", "").isNotEmpty()) return server.trimEnd('/') + "/" + sha
        return ""
    }

    fun upload(
        server: String,
        data: ByteArray,
        filename: String,
        mime: String,
        privHex: String,
        pubHex: String,
        timeoutMs: Int = 40000,
    ): BlossomResult {
        val srv = server.trim().trimEnd('/').ifEmpty { DEFAULT_SERVER }
        val size = data.size
        val sha = sha256Hex(data)
        var lastErr = ""
        for (endpoint in listOf("$srv/upload", "$srv/")) {
            try {
                val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                    requestMethod = "PUT"
                    doOutput = true
                    connectTimeout = 15000
                    readTimeout = timeoutMs
                    setRequestProperty("Content-Type", mime)
                    setRequestProperty("Content-Length", size.toString())
                    setRequestProperty("X-Filename", filename)
                    setRequestProperty("User-Agent", "PrivateBrowser-Android/0.5")
                }
                if (privHex.isNotEmpty() && pubHex.isNotEmpty()) {
                    try {
                        conn.setRequestProperty(
                            "Authorization",
                            authHeader(privHex, pubHex, sha, size, filename, mime),
                        )
                    } catch (e: Exception) {
                        return BlossomResult(false, message = t("Signature de l'envoi Blossom impossible : {0}", e.message))
                    }
                }
                try {
                    conn.outputStream.use { it.write(data) }
                    val status = conn.responseCode
                    val body = (if (status in 200..299) conn.inputStream else conn.errorStream)
                        ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
                    val location = conn.getHeaderField("Location") ?: ""
                    if (status !in 200..299) {
                        lastErr = t("HTTP {0} sur {1} : {2}", status, endpoint, body.take(200))
                        continue
                    }
                    var url = parseUrl(body, srv, sha)
                    if (url.isEmpty() && location.startsWith("http")) url = location
                    if (url.isEmpty() && status in 200..201) url = srv + "/" + sha
                    if (url.isNotEmpty()) {
                        return BlossomResult(true, url = url, message = t("Envoyé"), status = status, sha256 = sha, size = size, mime = mime)
                    }
                    return BlossomResult(
                        true, url = endpoint, status = status,
                        message = t("Envoyé (réponse du serveur) : {0}", body.take(300)),
                        sha256 = sha, size = size, mime = mime,
                    )
                } finally {
                    conn.disconnect()
                }
            } catch (e: Exception) {
                lastErr = "$endpoint : ${e.message ?: t("erreur")}"
            }
        }
        return BlossomResult(
            false,
            message = t("Échec de l'envoi Blossom. {0}", lastErr),
            sha256 = sha,
            size = size,
            mime = mime,
        )
    }
}
