package com.proappli.browser.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONObject
import java.io.File

data class DmPeer(val peer: String, val lastAt: Long, val lastContent: String)
data class DmMessage(
    val id: String,
    val pubkey: String,
    val peer: String,
    val direction: String,
    val createdAt: Long,
    val content: String,
    val kind: Int,
    val ok: Boolean,
)
data class NostrProfile(
    val pubkey: String,
    val name: String,
    val displayName: String,
    val picture: String,
    val nip05: String,
    val about: String,
    val lud16: String,
    val createdAt: Long,
) {
    val label: String get() = displayName.ifBlank { name }.ifBlank { nip05 }
}

/**
 * Cache Nostr local : profiles/default/nostr.db, mêmes tables que core/nostr_client.py et
 * core/nostr_feed.py (_nostr_relays, _nostr_dms, _nostr_profiles, _nostr_events).
 */
class NostrStore(context: Context, dbFile: File) : SQLiteOpenHelper(context, dbFile.absolutePath, null, 1) {

    companion object {
        val DEFAULT_RELAYS = listOf("wss://relay.damus.io", "wss://nos.lol", "wss://relay.nostr.band")
        val PROFILE_RELAYS = listOf("wss://purplepag.es", "wss://relay.damus.io", "wss://nos.lol", "wss://relay.nostr.band")
    }

    override fun onCreate(db: SQLiteDatabase) = ensureSchema(db)

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = ensureSchema(db)

    override fun onOpen(db: SQLiteDatabase) {
        ensureSchema(db)
    }

    private fun ensureSchema(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS _nostr_relays (url TEXT PRIMARY KEY, enabled INTEGER NOT NULL DEFAULT 1, last_ok_at TEXT DEFAULT '')")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS _nostr_dms (" +
                "id TEXT PRIMARY KEY, pubkey TEXT, peer TEXT, direction TEXT, created_at INTEGER, " +
                "content TEXT, kind INTEGER, ok INTEGER DEFAULT 1)"
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS _nostr_profiles (" +
                "pubkey TEXT PRIMARY KEY, name TEXT, display_name TEXT, picture TEXT, nip05 TEXT, " +
                "about TEXT, created_at INTEGER, raw TEXT)"
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS _nostr_events (" +
                "id TEXT PRIMARY KEY, pubkey TEXT, kind INTEGER, created_at INTEGER, content TEXT, " +
                "tags TEXT, raw TEXT)"
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_dm_peer_time ON _nostr_dms(peer, created_at)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_events_time ON _nostr_events(created_at)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_events_pub_time ON _nostr_events(pubkey, created_at)")
        try {
            val c = db.rawQuery("SELECT COUNT(*) FROM _nostr_relays", null)
            val n = if (c.moveToFirst()) c.getInt(0) else 0
            c.close()
            if (n == 0) {
                for (u in DEFAULT_RELAYS) {
                    db.execSQL("INSERT OR IGNORE INTO _nostr_relays(url,enabled,last_ok_at) VALUES(?,1,'')", arrayOf(u))
                }
            }
        } catch (_: Exception) {
        }
    }

    fun listRelayUrls(): List<String> {
        val out = ArrayList<String>()
        try {
            readableDatabase.rawQuery("SELECT url FROM _nostr_relays ORDER BY url", null).use { c ->
                while (c.moveToNext()) out.add(c.getString(0))
            }
        } catch (_: Exception) {
        }
        return out
    }

    fun enabledRelays(): List<String> {
        val out = ArrayList<String>()
        try {
            readableDatabase.rawQuery("SELECT url FROM _nostr_relays WHERE enabled=1 ORDER BY url", null).use { c ->
                while (c.moveToNext()) out.add(c.getString(0))
            }
        } catch (_: Exception) {
        }
        return out.ifEmpty { DEFAULT_RELAYS }
    }

    /** Remplace la liste des relais (comme set_relays du bureau ; au moins un relais). */
    fun setRelays(urls: List<String>) {
        val clean = urls.map { it.trim() }.filter { it.startsWith("wss://") || it.startsWith("ws://") }.distinct()
        val finalList = if (clean.isEmpty()) DEFAULT_RELAYS else clean
        try {
            val db = writableDatabase
            db.beginTransaction()
            try {
                db.delete("_nostr_relays", null, null)
                for (u in finalList) {
                    db.execSQL("INSERT OR IGNORE INTO _nostr_relays(url,enabled,last_ok_at) VALUES(?,1,'')", arrayOf(u))
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        } catch (_: Exception) {
        }
    }

    // ------------------------------------------------------------------ DMs

    /** Renvoie true si un nouveau message a été enregistré (dédoublonnage comme le bureau). */
    fun cacheDm(
        id: String,
        pubkey: String,
        peer: String,
        direction: String,
        createdAt: Long,
        content: String,
        kind: Int,
        ok: Boolean = true,
    ): Boolean {
        if (peer.isEmpty()) return false
        try {
            val db = writableDatabase
            if (id.isNotEmpty()) {
                db.rawQuery("SELECT 1 FROM _nostr_dms WHERE id=? LIMIT 1", arrayOf(id)).use { c ->
                    if (c.moveToFirst()) return false
                }
            }
            db.rawQuery(
                "SELECT id FROM _nostr_dms WHERE peer=? AND direction=? AND content=? AND ABS(created_at-?) <= 120 LIMIT 1",
                arrayOf(peer, direction, content, createdAt.toString())
            ).use { c ->
                if (c.moveToFirst()) return false
            }
            val cv = ContentValues().apply {
                put("id", id)
                put("pubkey", pubkey)
                put("peer", peer)
                put("direction", direction)
                put("created_at", createdAt)
                put("content", content)
                put("kind", kind)
                put("ok", if (ok) 1 else 0)
            }
            db.insertWithOnConflict("_nostr_dms", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
            return true
        } catch (_: Exception) {
            return false
        }
    }

    fun listDmPeers(): List<DmPeer> {
        val out = ArrayList<DmPeer>()
        try {
            readableDatabase.rawQuery(
                "SELECT peer, MAX(created_at) AS last_at, " +
                    "(SELECT content FROM _nostr_dms d2 WHERE d2.peer=d.peer ORDER BY created_at DESC LIMIT 1) AS last_content " +
                    "FROM _nostr_dms d GROUP BY peer ORDER BY last_at DESC LIMIT 100",
                null
            ).use { c ->
                while (c.moveToNext()) {
                    out.add(DmPeer(c.getString(0), c.getLong(1), c.getString(2) ?: ""))
                }
            }
        } catch (_: Exception) {
        }
        return out
    }

    fun listDms(peer: String, limit: Int = 200): List<DmMessage> {
        val out = ArrayList<DmMessage>()
        try {
            readableDatabase.rawQuery(
                "SELECT id,pubkey,peer,direction,created_at,content,kind,ok FROM _nostr_dms WHERE peer=? ORDER BY created_at ASC LIMIT ?",
                arrayOf(peer, limit.toString())
            ).use { c ->
                while (c.moveToNext()) {
                    out.add(
                        DmMessage(
                            id = c.getString(0) ?: "",
                            pubkey = c.getString(1) ?: "",
                            peer = c.getString(2) ?: "",
                            direction = c.getString(3) ?: "",
                            createdAt = c.getLong(4),
                            content = c.getString(5) ?: "",
                            kind = c.getInt(6),
                            ok = c.getInt(7) != 0,
                        )
                    )
                }
            }
        } catch (_: Exception) {
        }
        return out
    }

    // ------------------------------------------------------------- profils

    fun upsertProfile(ev: JSONObject): Boolean {
        val pubkey = ev.optString("pubkey", "").trim().lowercase()
        if (pubkey.isEmpty()) return false
        val createdAt = ev.optLong("created_at", 0)
        val raw = ev.optString("content", "")
        val meta = try {
            JSONObject(raw)
        } catch (_: Exception) {
            JSONObject()
        }
        val name = meta.optString("name", "").trim()
        val displayName = meta.optString("display_name", meta.optString("displayName", "")).trim()
        val picture = meta.optString("picture", "").trim()
        val nip05 = meta.optString("nip05", "").trim()
        val about = meta.optString("about", "").trim()
        try {
            val db = writableDatabase
            var skip = false
            db.rawQuery("SELECT created_at FROM _nostr_profiles WHERE pubkey=?", arrayOf(pubkey)).use { c ->
                if (c.moveToFirst() && c.getLong(0) > createdAt) skip = true
            }
            if (skip) return false
            val cv = ContentValues().apply {
                put("pubkey", pubkey)
                put("name", name)
                put("display_name", displayName)
                put("picture", picture)
                put("nip05", nip05)
                put("about", about)
                put("created_at", createdAt)
                put("raw", raw)
            }
            db.insertWithOnConflict("_nostr_profiles", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
            return true
        } catch (_: Exception) {
            return false
        }
    }

    private fun profileFromCursor(c: android.database.Cursor): NostrProfile {
        val raw = c.getString(7) ?: "{}"
        val meta = try {
            JSONObject(raw)
        } catch (_: Exception) {
            JSONObject()
        }
        return NostrProfile(
            pubkey = c.getString(0) ?: "",
            name = c.getString(1) ?: "",
            displayName = c.getString(2) ?: "",
            picture = c.getString(3) ?: "",
            nip05 = c.getString(4) ?: "",
            about = c.getString(5) ?: "",
            lud16 = meta.optString("lud16", "").trim(),
            createdAt = c.getLong(6),
        )
    }

    fun getProfile(pubkey: String): NostrProfile? {
        val pk = pubkey.trim().lowercase()
        if (pk.length != 64) return null
        try {
            readableDatabase.rawQuery(
                "SELECT pubkey,name,display_name,picture,nip05,about,created_at,raw FROM _nostr_profiles WHERE pubkey=?",
                arrayOf(pk)
            ).use { c ->
                if (c.moveToFirst()) return profileFromCursor(c)
            }
        } catch (_: Exception) {
        }
        return null
    }

    fun getProfiles(pubkeys: Collection<String>): Map<String, NostrProfile> {
        val out = HashMap<String, NostrProfile>()
        val clean = pubkeys.map { it.trim().lowercase() }.filter { it.length == 64 }.distinct()
        if (clean.isEmpty()) return out
        try {
            val db = readableDatabase
            for (chunk in clean.chunked(200)) {
                val placeholders = chunk.joinToString(",") { "?" }
                db.rawQuery(
                    "SELECT pubkey,name,display_name,picture,nip05,about,created_at,raw FROM _nostr_profiles WHERE pubkey IN ($placeholders)",
                    chunk.toTypedArray()
                ).use { c ->
                    while (c.moveToNext()) {
                        val p = profileFromCursor(c)
                        out[p.pubkey] = p
                    }
                }
            }
        } catch (_: Exception) {
        }
        return out
    }

    // -------------------------------------------------------- cache du fil

    fun cacheFeedEvents(events: List<JSONObject>): Int {
        var stored = 0
        try {
            val db = writableDatabase
            for (ev in events) {
                val kind = ev.optInt("kind", 0)
                if (kind != 1 && kind != 6 && kind != 30023) continue
                val id = ev.optString("id", "")
                val pubkey = ev.optString("pubkey", "").trim().lowercase()
                if (id.isEmpty() || pubkey.isEmpty()) continue
                val cv = ContentValues().apply {
                    put("id", id)
                    put("pubkey", pubkey)
                    put("kind", kind)
                    put("created_at", ev.optLong("created_at", 0))
                    put("content", ev.optString("content", ""))
                    put("tags", ev.optJSONArray("tags")?.toString() ?: "[]")
                    put("raw", ev.toString())
                }
                db.insertWithOnConflict("_nostr_events", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
                stored++
            }
        } catch (_: Exception) {
        }
        return stored
    }

    fun listCachedFeed(limit: Int = 100): List<JSONObject> {
        val out = ArrayList<JSONObject>()
        try {
            readableDatabase.rawQuery(
                "SELECT raw FROM _nostr_events WHERE kind IN (1,6,30023) ORDER BY created_at DESC LIMIT ?",
                arrayOf(limit.toString())
            ).use { c ->
                while (c.moveToNext()) {
                    try {
                        out.add(JSONObject(c.getString(0)))
                    } catch (_: Exception) {
                    }
                }
            }
        } catch (_: Exception) {
        }
        return out
    }
}
