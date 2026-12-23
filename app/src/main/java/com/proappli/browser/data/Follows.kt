package com.proappli.browser.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class FollowEntry(val pubkey: String, val label: String = "", val addedAt: String = "")

/**
 * Abonnements Nostr locaux : profiles/default/follows.json, même format que core/follows.py
 * ({"pubkeys":[{"pubkey","label","added_at"}]}). La liste est locale (comme le bureau, la
 * publication NIP-02 kind 3 n'est pas encore faite).
 */
object FollowsStore {
    private const val MAX_FOLLOWS = 1000

    fun load(file: File): List<FollowEntry> {
        if (!file.exists()) return emptyList()
        return try {
            val o = JSONObject(file.readText(Charsets.UTF_8))
            val arr = o.optJSONArray("pubkeys") ?: return emptyList()
            val out = ArrayList<FollowEntry>()
            val seen = HashSet<String>()
            for (i in 0 until arr.length()) {
                val e = arr.opt(i)
                val pk: String
                val label: String
                val added: String
                if (e is JSONObject) {
                    pk = e.optString("pubkey").trim().lowercase()
                    label = e.optString("label").trim().take(80)
                    added = e.optString("added_at").trim()
                } else {
                    pk = e.toString().trim().lowercase()
                    label = ""
                    added = ""
                }
                if (pk.length != 64 || !seen.add(pk)) continue
                out.add(FollowEntry(pk, label, added))
                if (out.size >= MAX_FOLLOWS) break
            }
            out
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun save(file: File, entries: List<FollowEntry>) {
        try {
            val arr = JSONArray()
            for (e in entries.take(MAX_FOLLOWS)) {
                arr.put(JSONObject().put("pubkey", e.pubkey).put("label", e.label.take(80)).put("added_at", e.addedAt))
            }
            file.parentFile?.mkdirs()
            file.writeText(JSONObject().put("pubkeys", arr).toString(2) + "\n", Charsets.UTF_8)
        } catch (_: Exception) {
        }
    }
}

/** Événements sociaux Nostr : réaction kind 7 et republication kind 6 (miroir de core/nostr_client.py). */
object SocialEvents {
    fun buildReaction(
        privHex: String,
        pubHex: String,
        targetEventId: String,
        targetPubkey: String,
        content: String = "+",
    ): LinkedHashMap<String, Any?> {
        val tags = ArrayList<List<String>>()
        tags.add(listOf("e", targetEventId))
        if (targetPubkey.isNotEmpty()) tags.add(listOf("p", targetPubkey.lowercase()))
        val ev = LinkedHashMap<String, Any?>()
        ev["content"] = content.ifEmpty { "+" }
        ev["created_at"] = System.currentTimeMillis() / 1000
        ev["kind"] = 7
        ev["tags"] = tags
        return com.proappli.browser.nostr.NostrCrypto.signEvent(ev, privHex, pubHex)
    }

    fun buildRepost(
        privHex: String,
        pubHex: String,
        targetEventId: String,
        targetPubkey: String,
        targetEventJson: String = "",
    ): LinkedHashMap<String, Any?> {
        val tags = ArrayList<List<String>>()
        tags.add(listOf("e", targetEventId))
        if (targetPubkey.isNotEmpty()) tags.add(listOf("p", targetPubkey.lowercase()))
        val ev = LinkedHashMap<String, Any?>()
        ev["content"] = targetEventJson
        ev["created_at"] = System.currentTimeMillis() / 1000
        ev["kind"] = 6
        ev["tags"] = tags
        return com.proappli.browser.nostr.NostrCrypto.signEvent(ev, privHex, pubHex)
    }
}
