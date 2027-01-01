package com.proappli.browser.data

import com.proappli.browser.nostr.NostrCrypto
import com.proappli.browser.nostr.NostrJson
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Base64

class SharedLink(val url: String, val name: String, val size: Long, val time: Long, val pubkey: String) {
    val host get() = url.substringAfter("://").substringBefore('/')
    val label get() = name.ifEmpty { t("Fichier {0}", url.substringAfterLast('/').take(8)) }
}

/** Fichiers partagés par un lien Blossom : même fichier profiles/default/blossom.json que sur ordinateur (core/blossom.py). */
class SharedLinks(private val file: File) {
    @Synchronized
    fun all(): List<SharedLink> = try {
        val a = JSONArray(file.readText())
        (0 until a.length()).mapNotNull { a.optJSONObject(it) }.filter { it.optString("url").startsWith("http") }
            .map { SharedLink(it.optString("url"), it.optString("name"), it.optLong("size"), it.optLong("ts"), it.optString("pk")) }
    } catch (_: Exception) {
        emptyList()
    }

    private fun write(l: List<SharedLink>) {
        val a = JSONArray(l.map { JSONObject().put("url", it.url).put("name", it.name).put("size", it.size).put("ts", it.time).put("pk", it.pubkey) })
        val tmp = File(file.path + ".tmp")
        tmp.writeText(a.toString(1))
        if (!tmp.renameTo(file)) throw IOException(t("Écriture impossible."))
    }

    /** Ajoute sans doublon ; renvoie le nombre de nouveaux. */
    @Synchronized
    fun add(new: List<SharedLink>): Int {
        val old = all()
        val known = old.map { it.url }.toSet()
        val more = new.filter { it.url !in known }.distinctBy { it.url }
        if (more.isNotEmpty()) write((old + more).sortedByDescending { it.time })
        return more.size
    }

    @Synchronized
    fun forget(url: String) = write(all().filter { it.url != url })

    companion object {
        const val MAX = 20_000_000

        fun sha(url: String): String = Regex("/([0-9a-f]{64})(?:\\.\\w{1,12})?$").find(url.substringBefore('?').substringBefore('#'))?.groupValues?.get(1) ?: ""

        private fun call(method: String, url: String, verb: String, priv: String, pub: String, sha: String = ""): Pair<Int, String> {
            val now = System.currentTimeMillis() / 1000
            val ev = LinkedHashMap<String, Any?>()
            ev["content"] = verb
            ev["created_at"] = now
            ev["kind"] = 24242
            ev["tags"] = listOf(listOf("t", verb), listOf("expiration", "${now + 300}")) + (if (sha.isEmpty()) emptyList() else listOf(listOf("x", sha)))
            val auth = "Nostr " + Base64.getEncoder().encodeToString(NostrJson.canonical(NostrCrypto.signEvent(ev, priv, pub)).toByteArray())
            val c = URL(url).openConnection() as HttpURLConnection
            try {
                c.requestMethod = method
                c.connectTimeout = 15000
                c.readTimeout = 30000
                c.setRequestProperty("Authorization", auth)
                c.setRequestProperty("User-Agent", "Mozilla/5.0")
                val code = c.responseCode
                return code to if (code in 200..299) String(BookReader.readLimited(c.inputStream, 5_000_000)) else ""
            } finally {
                c.disconnect()
            }
        }

        fun parse(json: String, pub: String): List<SharedLink> {
            val a = JSONArray(json)
            return (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map { SharedLink(it.optString("url"), "", it.optLong("size"), it.optLong("uploaded"), pub) }
                .filter { it.url.startsWith("http") && sha(it.url).isNotEmpty() }
        }

        /** Fichiers que ce profil a envoyés sur ce serveur (BUD-02). */
        fun fetch(server: String, priv: String, pub: String): List<SharedLink> {
            val (code, body) = call("GET", server.trimEnd('/') + "/list/" + pub, "list", priv, pub)
            if (code !in 200..299) throw IOException("HTTP $code")
            return parse(body, pub)
        }

        /** Supprime le fichier du serveur ; vide : c'est fait, sinon la raison. */
        fun delete(url: String, priv: String, pub: String): String {
            val sha = sha(url)
            if (sha.isEmpty()) return t("adresse non reconnue")
            return try {
                val (code, _) = call("DELETE", url.substringBefore("://") + "://" + url.substringAfter("://").substringBefore('/') + "/" + sha, "delete", priv, pub, sha)
                if (code in 200..299 || code == 404 || code == 410) "" else "HTTP $code"
            } catch (e: IOException) {
                e.message ?: t("pas de réponse")
            }
        }
    }
}
