package com.proappli.browser.data

import java.net.URLDecoder

/** Miroir de core/privacy.py : nettoyage des paramètres de suivi des URL. */
object Privacy {
    val TRACKING_PARAMS: Set<String> = setOf(
        "utm_source", "utm_medium", "utm_campaign", "utm_term", "utm_content",
        "utm_id", "utm_source_platform", "utm_creative_format", "utm_marketing_tactic",
        "gclid", "dclid", "gbraid", "wbraid", "fbclid", "msclkid", "twclid", "igshid",
        "mc_cid", "mc_eid", "mkt_tok", "yclid", "_hsenc", "_hsmi", "vero_id",
        "oly_anon_id", "oly_enc_id", "rb_clickid", "s_cid", "si",
    )
    private val TRACKING_PREFIXES = listOf("utm_")

    fun cleanUrl(url: String): String {
        if (!url.startsWith("http://") && !url.startsWith("https://")) return url
        val hashIdx = url.indexOf('#')
        val fragment = if (hashIdx >= 0) url.substring(hashIdx) else ""
        val beforeHash = if (hashIdx >= 0) url.substring(0, hashIdx) else url
        val qIdx = beforeHash.indexOf('?')
        if (qIdx < 0) return url
        val base = beforeHash.substring(0, qIdx)
        val query = beforeHash.substring(qIdx + 1)
        if (query.isEmpty()) return url
        var changed = false
        val kept = ArrayList<String>()
        for (pair in query.split('&')) {
            if (pair.isEmpty()) continue
            val rawKey = pair.substringBefore('=')
            val key = try {
                URLDecoder.decode(rawKey, "UTF-8")
            } catch (_: Exception) {
                rawKey
            }.lowercase()
            if (key in TRACKING_PARAMS || TRACKING_PREFIXES.any { key.startsWith(it) }) {
                changed = true
                continue
            }
            kept.add(pair)
        }
        if (!changed) return url
        val newQuery = if (kept.isEmpty()) "" else "?" + kept.joinToString("&")
        return base + newQuery + fragment
    }

    /** Mode strict : force HTTPS sur l'adresse principale (hors hôtes locaux). */
    fun upgradeToHttps(url: String): String {
        if (!url.startsWith("http://")) return url
        val host = Blocker.hostOf(url)
        if (host == "localhost" || host == "127.0.0.1" || host == "::1" || host.startsWith("192.168.") ||
            host.startsWith("10.") || host.startsWith("172.16.") || host.endsWith(".local")
        ) return url
        return "https://" + url.substring("http://".length)
    }
}
