package com.proappli.browser.data

import org.json.JSONArray
import org.json.JSONObject

/** Conversions entre événements Nostr signés (Map) et JSON pour les relais. */
object NostrEvents {
    fun toJson(map: Map<String, Any?>): JSONObject {
        val o = JSONObject()
        o.put("id", map["id"] ?: "")
        o.put("pubkey", map["pubkey"] ?: "")
        o.put("created_at", (map["created_at"] as? Number)?.toLong() ?: 0L)
        o.put("kind", (map["kind"] as? Number)?.toInt() ?: 0)
        val tags = JSONArray()
        val list = map["tags"] as? List<*>
        if (list != null) {
            for (tag in list) {
                val arr = JSONArray()
                val row = tag as? List<*>
                if (row != null) for (v in row) arr.put(v?.toString() ?: "")
                tags.put(arr)
            }
        }
        o.put("tags", tags)
        o.put("content", map["content"]?.toString() ?: "")
        o.put("sig", map["sig"] ?: "")
        return o
    }

    fun tags(ev: JSONObject): List<List<String>> {
        val arr = ev.optJSONArray("tags") ?: return emptyList()
        val out = ArrayList<List<String>>(arr.length())
        for (i in 0 until arr.length()) {
            val t = arr.optJSONArray(i) ?: continue
            val row = ArrayList<String>(t.length())
            for (j in 0 until t.length()) row.add(t.optString(j, ""))
            out.add(row)
        }
        return out
    }

    fun tagValues(ev: JSONObject, name: String): List<String> =
        tags(ev).filter { it.isNotEmpty() && it[0] == name && it.size >= 2 }.map { it[1] }

    fun tagValue(ev: JSONObject, name: String, default: String = ""): String =
        tagValues(ev, name).firstOrNull() ?: default

    fun pTags(ev: JSONObject): List<String> = tagValues(ev, "p")
}
