package com.proappli.browser.data

/**
 * Miroir de core/blocker.py : normalisation des domaines, correspondance par domaine
 * et sous-domaines, lecture des formats hosts / domaines / ||domaine^.
 */
data class BlockDecision(
    val blocked: Boolean,
    val reason: String = "",
    val matchedRule: String? = null,
)

class Blocker(
    blacklist: Collection<String> = emptyList(),
    whitelist: Collection<String> = emptyList(),
) {
    private val blackSet: Set<String> = blacklist.mapNotNull { normalizeDomain(it).ifEmpty { null } }.toSet()
    private val whiteSet: Set<String> = whitelist.mapNotNull { normalizeDomain(it).ifEmpty { null } }.toSet()

    fun checkUrl(url: String): BlockDecision {
        val host = hostOf(url).lowercase().trim('.')
        if (host.isEmpty()) return BlockDecision(false, "no-host")
        hostMatches(host, whiteSet)?.let { return BlockDecision(false, "whitelisted", it) }
        hostMatches(host, blackSet)?.let { return BlockDecision(true, "blacklisted", it) }
        return BlockDecision(false, "allowed")
    }

    fun checkHost(host: String): BlockDecision = checkUrl("https://$host/")

    companion object {
        fun normalizeDomain(value: String): String {
            var v = value.trim().lowercase()
            if (v.isEmpty() || v.startsWith("#") || v.startsWith("!")) return ""
            if (v.startsWith("||")) {
                v = v.substring(2).substringBefore("^", "")
            }
            if (v.startsWith("http://") || v.startsWith("https://")) {
                v = hostOf(v)
            }
            if (v.startsWith("*.")) v = v.substring(2)
            v = v.substringBefore("/").substringBefore(":")
            return v.trim('.')
        }

        fun hostMatches(host: String, rules: Set<String>): String? {
            val h = host.lowercase().trim('.')
            if (h.isEmpty()) return null
            val parts = h.split(".")
            if (parts.size == 1) return if (h in rules) h else null
            for (i in 0 until parts.size - 1) {
                val candidate = parts.subList(i, parts.size).joinToString(".")
                if (candidate in rules) return candidate
            }
            return null
        }

        /** Extrait l'hôte d'une URL (gère les schémas sans // et les ports). */
        fun hostOf(url: String): String {
            var v = url.trim()
            val idx = v.indexOf("://")
            if (idx >= 0) v = v.substring(idx + 3) else if (v.startsWith("//")) v = v.substring(2)
            v = v.substringBefore('/').substringBefore('?').substringBefore('#')
            if (v.contains("@")) v = v.substringAfterLast("@")
            if (v.startsWith("[")) { // IPv6 littéral
                return v.substring(0, v.indexOf(']') + 1).trim('[', ']').lowercase()
            }
            v = v.substringBefore(':')
            return v.lowercase().trim('.')
        }

        /** Analyse un texte de liste : hôtes, domaines, ||domaine^, format hosts. */
        fun parseListText(text: String): List<String> {
            val out = HashSet<String>()
            for (raw in text.lineSequence()) {
                val line = raw.trim()
                if (line.isEmpty() || line.startsWith("#") || line.startsWith("!")) continue
                if (line.startsWith("||")) {
                    val d = normalizeDomain(line.substring(2).substringBefore("^").substringBefore("/"))
                    if (d.isNotEmpty()) out.add(d)
                    continue
                }
                val parts = line.split(Regex("\\s+"))
                if (parts.size >= 2 && parts[0] in HOSTS_PREFIXES) {
                    val d = normalizeDomain(parts[1])
                    if (d.isNotEmpty()) out.add(d)
                    continue
                }
                val d = normalizeDomain(line)
                if (d.isNotEmpty()) out.add(d)
            }
            return out.sorted()
        }

        private val HOSTS_PREFIXES = setOf("0.0.0.0", "127.0.0.1", "::1", "::")
    }
}
