package com.proappli.browser.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Moteurs de recherche : mêmes noms et URL que core/config.py (SEARCH_ENGINES). */
val SEARCH_ENGINES: Map<String, String> = linkedMapOf(
    "ProAppli Search" to "https://proappli.com/websearch.php?q={query}&type=web&lang=fr&format=html",
    "DuckDuckGo" to "https://duckduckgo.com/?q={query}",
    "Startpage" to "https://www.startpage.com/sp/search?query={query}",
    "Brave Search" to "https://search.brave.com/search?q={query}",
    "Qwant" to "https://www.qwant.com/?q={query}",
)

const val DEFAULT_SEARCH_NAME = "ProAppli Search"
const val DEFAULT_SEARCH_URL = "https://proappli.com/websearch.php?q={query}&type=web&lang=fr&format=html"

/**
 * Sous-ensemble Android des réglages de core/config.py (Settings).
 * Les noms de clés JSON sont identiques à ceux du bureau ; les clés inconnues
 * (réglages propres au bureau) sont conservées lors de l'enregistrement.
 */
data class BrowserSettings(
    val home_url: String = "pb://home",
    val search_url: String = DEFAULT_SEARCH_URL,
    val search_name: String = DEFAULT_SEARCH_NAME,
    val adblock_enabled: Boolean = true,
    val https_only: Boolean = true,
    val private_mode: Boolean = false,
    val clean_on_exit: Boolean = false,
    val protection_level: String = "standard", // standard | strict | off
    val language: String = "auto",
    val enabled_blocklists: List<String> = listOf("ads-trackers", "phishing-local"),
    val whitelist: List<String> = emptyList(),
    val blacklist: List<String> = emptyList(),
    val blocked_count: Long = 0,
    val default_zoom: Float = 1.0f,
    val onboarding_done: Boolean = false,
    val theme_id: String = "nordic-frost",
    val update_check: String = "ask", // ask | on | off
    val update_dismissed: String = "",
    val support_next: Long = 0, // date (secondes) de la prochaine demande de soutien ; 0 = pas encore fixée
    val donation_lud16: String = "proappli@blink.sv",
    val donation_npub: String = "npub1jj9cn042kzz3gczm4k6j9awzl448xzprj6jnmyq9wawxzuyqz5rsh4rp34",
    val blossom_server_url: String = "https://blossom.primal.net",
    val passwords_enabled: Boolean = true,
    val bar_position: String = "bottom", // bottom | top
) {
    val strict: Boolean get() = protection_level == "strict"
    val blockingActive: Boolean get() = adblock_enabled && protection_level != "off"
}

class SettingsStore(private val file: File) {

    fun load(): BrowserSettings {
        if (!file.exists()) return BrowserSettings()
        return try {
            val o = JSONObject(file.readText(Charsets.UTF_8))
            val d = BrowserSettings()
            BrowserSettings(
                home_url = o.optString("home_url", d.home_url),
                search_url = o.optString("search_url", d.search_url).ifBlank { d.search_url },
                search_name = o.optString("search_name", d.search_name).ifBlank { d.search_name },
                adblock_enabled = o.optBoolean("adblock_enabled", d.adblock_enabled),
                https_only = o.optBoolean("https_only", d.https_only),
                private_mode = o.optBoolean("private_mode", d.private_mode),
                clean_on_exit = o.optBoolean("clean_on_exit", d.clean_on_exit),
                protection_level = o.optString("protection_level", d.protection_level)
                    .takeIf { it == "standard" || it == "strict" || it == "off" } ?: d.protection_level,
                language = o.optString("language", d.language),
                enabled_blocklists = o.optJSONArray("enabled_blocklists")?.toStringList() ?: d.enabled_blocklists,
                whitelist = o.optJSONArray("whitelist")?.toStringList() ?: d.whitelist,
                blacklist = o.optJSONArray("blacklist")?.toStringList() ?: d.blacklist,
                blocked_count = o.optLong("blocked_count", d.blocked_count),
                default_zoom = o.optDouble("default_zoom", d.default_zoom.toDouble()).toFloat()
                    .coerceIn(0.5f, 3.0f),
                onboarding_done = o.optBoolean("onboarding_done", d.onboarding_done),
                theme_id = o.optString("theme_id", d.theme_id).ifBlank { d.theme_id },
                bar_position = o.optString("bar_position", d.bar_position).ifBlank { d.bar_position },
                update_check = o.optString("update_check", d.update_check)
                    .takeIf { it == "ask" || it == "on" || it == "off" } ?: d.update_check,
                update_dismissed = o.optString("update_dismissed", d.update_dismissed),
                support_next = o.optLong("support_next", d.support_next),
                donation_lud16 = o.optString("donation_lud16", d.donation_lud16),
                donation_npub = o.optString("donation_npub", d.donation_npub),
                blossom_server_url = o.optString("blossom_server_url", d.blossom_server_url)
                    .ifBlank { d.blossom_server_url },
                passwords_enabled = o.optBoolean("passwords_enabled", d.passwords_enabled),
            )
        } catch (_: Exception) {
            BrowserSettings()
        }
    }

    /** Écrit les clés gérées en conservant les autres clés du fichier d'origine. */
    fun save(s: BrowserSettings) {
        file.parentFile?.mkdirs()
        val o = try {
            if (file.exists()) JSONObject(file.readText(Charsets.UTF_8)) else JSONObject()
        } catch (_: Exception) {
            JSONObject()
        }
        o.put("home_url", s.home_url)
        o.put("search_url", s.search_url)
        o.put("search_name", s.search_name)
        o.put("adblock_enabled", s.adblock_enabled)
        o.put("https_only", s.https_only)
        o.put("private_mode", s.private_mode)
        o.put("clean_on_exit", s.clean_on_exit)
        o.put("protection_level", s.protection_level)
        o.put("language", s.language)
        o.put("enabled_blocklists", JSONArray(s.enabled_blocklists))
        o.put("whitelist", JSONArray(s.whitelist))
        o.put("blacklist", JSONArray(s.blacklist))
        o.put("blocked_count", s.blocked_count)
        o.put("default_zoom", s.default_zoom.toDouble())
        o.put("onboarding_done", s.onboarding_done)
        o.put("theme_id", s.theme_id)
        o.put("bar_position", s.bar_position)
        o.put("update_check", s.update_check)
        o.put("update_dismissed", s.update_dismissed)
        o.put("support_next", s.support_next)
        o.put("donation_lud16", s.donation_lud16)
        o.put("donation_npub", s.donation_npub)
        o.put("blossom_server_url", s.blossom_server_url)
        o.put("passwords_enabled", s.passwords_enabled)
        file.writeText(o.toString(2) + "\n", Charsets.UTF_8)
    }
}

private fun JSONArray.toStringList(): List<String> {
    val out = ArrayList<String>(length())
    for (i in 0 until length()) {
        val v = optString(i, "").trim()
        if (v.isNotEmpty()) out.add(v)
    }
    return out
}
