package com.proappli.browser.data

import org.json.JSONObject
import java.net.URI

/** Publication ou page à enregistrer, contrôlée : la page n'est lue qu'à la demande de l'utilisateur. */
class PagePost(val net: String, val url: String, val post: Boolean, val by: String, val date: String, val text: String, val images: List<String>)

/** Mêmes règles que core/social.py. networks : assets/social_networks.json, tiré de cette version ordinateur. */
class PageSave(networks: String) {
    private class Net(val name: String, val hosts: List<String>, val post: Regex)

    private val nets = JSONObject(networks).let { o ->
        o.keys().asSequence().map { n ->
            val d = o.getJSONObject(n)
            val h = d.getJSONArray("hosts")
            Net(n, (0 until h.length()).map { h.getString(it) }, Regex(d.getString("post")))
        }.toList()
    }

    private fun find(url: String): Net? = host(url).let { h -> if (!url.startsWith("http")) null else nets.firstOrNull { n -> n.hosts.any { h == it || h.endsWith(".$it") } } }

    fun network(url: String): String = find(url)?.name ?: ""

    fun isPost(url: String): Boolean = find(url)?.post?.containsMatchIn(url) == true

    /** json : réponse de social_grab.js. L'adresse reste sur le même réseau que la page. */
    fun read(json: String, pageUrl: String, title: String, article: String): PagePost {
        val d = try { JSONObject(json) } catch (_: Exception) { JSONObject() }
        fun line(k: String, n: Int) = d.optString(k).replace(Regex("\\s+"), " ").trim().take(n)
        val net = network(pageUrl)
        val url = d.optString("url").takeIf { net.isNotEmpty() && network(it) == net } ?: pageUrl
        val images = LinkedHashSet<String>()
        d.optJSONArray("images")?.let { a ->
            for (i in 0 until a.length()) {
                val u = a.optJSONObject(i)?.optString("u") ?: ""
                if (images.size < MAX_IMAGES && u.matches(Regex("https://[^\\s\"'<>]+"))) images += u
            }
        }
        val raw = if (net.isEmpty()) article else d.optString("text")
        return PagePost(
            net.ifEmpty { host(pageUrl).removePrefix("www.") }, url, net.isEmpty() || isPost(url), if (net.isEmpty()) title.trim().take(80) else line("by", 80), line("date", 40),
            raw.replace("\r", "").replace(Regex("\n{3,}"), "\n\n").trim().take(MAX_TEXT), images.toList(),
        )
    }

    /** « Instagram - auteur - début du texte » ; pour un autre site, « site - titre ». */
    fun name(p: PagePost): String {
        val words = if (network(p.url).isEmpty()) "" else p.text.replace(STATS, "").replace(Regex("https?://\\S+|#"), "").substringBefore('\n').trim().take(60)
        return UserFolder.cleanName(listOf(p.net, p.by, words).filter { it.isNotBlank() }.joinToString(" - "), "Page", 110)
    }

    fun document(p: PagePost): String =
        listOf(p.net + if (p.by.isEmpty()) "" else " - " + p.by, p.date, p.url).filter { it.isNotEmpty() }.joinToString("\n") + "\n\n" + p.text + "\n"

    companion object {
        const val MAX_IMAGES = 30
        /** « 35.6K likes, 5491 comments. » que TikTok met devant le texte. */
        private val STATS = Regex("^[\\d.,KMB]+ (?:likes|J’aime), [\\d.,KMB]+ (?:comments|commentaires)\\. ?", RegexOption.IGNORE_CASE)
        const val MAX_TEXT = 1_000_000

        fun host(url: String): String = try { (URI(url.substringBefore('?').substringBefore('#')).host ?: "").lowercase() } catch (_: Exception) { "" }

        /** Fichier de cookies pour yt-dlp : seulement ceux que le navigateur enverrait à cette adresse. header : « a=1; b=2 ». */
        fun cookieFile(url: String, header: String?): String {
            val h = host(url).removePrefix("www.").removePrefix("m.")
            val rows = (header ?: "").split(';').map { it.trim() }.filter { it.indexOf('=') > 0 && !it.contains(Regex("[\\t\\r\\n]")) }
            if (h.isEmpty() || rows.isEmpty()) return ""
            return "# Netscape HTTP Cookie File\n" + rows.joinToString("") { ".$h\tTRUE\t/\tTRUE\t0\t${it.substringBefore('=')}\t${it.substringAfter('=')}\n" }
        }

        /** Phrase claire pour une erreur de yt-dlp. */
        fun why(error: String): String {
            val e = error.lowercase()
            return when {
                Regex("log.?in|logged|cookies|authenticat|private|rate.?limit|empty media response|sensitive|nsfw|age.?restrict").containsMatchIn(e) -> t("Ce site demande d’être connecté pour cette vidéo.")
                Regex("no video|no media|unsupported url|no formats|requested format|no suitable").containsMatchIn(e) -> t("Aucune vidéo ni musique trouvée ici. Ouvrez d’abord la publication ou la vidéo, puis réessayez.")
                Regex("drm").containsMatchIn(e) -> t("Cette vidéo est protégée contre la copie.")
                Regex("resolve|timed out|connection|network|unreachable").containsMatchIn(e) -> t("Connexion impossible. Vérifiez Internet, puis réessayez.")
                else -> t("Enregistrement impossible sur ce site.")
            }
        }

        /** Extension d'une image d'après ses premiers octets ; vide : ce n'est pas une image connue. */
        fun imageKind(b: ByteArray): String {
            fun at(i: Int, s: String) = b.size >= i + s.length && s.indices.all { b[i + it] == s[it].code.toByte() }
            return when {
                b.size > 3 && b[0] == 0xFF.toByte() && b[1] == 0xD8.toByte() -> "jpg"
                at(1, "PNG") -> "png"
                at(0, "GIF8") -> "gif"
                at(0, "RIFF") && at(8, "WEBP") -> "webp"
                at(4, "ftypavif") -> "avif"
                else -> ""
            }
        }
    }
}
