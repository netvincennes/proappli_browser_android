package com.proappli.browser.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.io.File

data class HistoryEntry(val url: String, val title: String, val visitedAt: String)

/** Contact unifié (table _contacts de browser.db, même schéma que core/storage.py). */
data class Contact(
    val id: Long,
    val pubkey: String,
    val npub: String,
    val displayName: String,
    val nickname: String,
    val nip05: String,
    val pictureUrl: String,
    val notes: String,
    val isContact: Boolean,
    val source: String,
    val createdAt: String,
    val updatedAt: String,
    val lastSeenAt: String,
) {
    val label: String
        get() = nickname.ifBlank { displayName }.ifBlank { npub }.ifBlank { pubkey }
}

/** Fiche de contact fournie avec le navigateur (coordonnées publiques, voulues par leur auteur). */
object AuthorContact {
    const val NAME = "David CHEMLA (Espace Informatique de Vincennes)"
    const val EMAIL = "info@netvincennes.fr"
    const val NPUB = "npub1jj9cn042kzz3gczm4k6j9awzl448xzprj6jnmyq9wawxzuyqz5rsh4rp34"
    const val PUBKEY = "948b89beaab08514605badb522f5c2fd6a73082396a53d9005775c6170801507"
    const val NOTES = "ProAppli / Private Browser\nEspace Informatique de Vincennes\n" +
        "26 rue de l'Église, 94300 Vincennes\nTél. : 01 43 28 67 78\nE-mail : info@netvincennes.fr"
}

/**
 * Base SQLite du profil : mêmes tables et colonnes que core/storage.py (browser.db) :
 * _history (id, url, title, visited_at) et _blocked_events (id, host, url, reason, blocked_at).
 */
class HistoryStore(context: Context, dbFile: File) :
    SQLiteOpenHelper(context, dbFile.absolutePath, null, 1) {

    override fun onCreate(db: SQLiteDatabase) = ensureSchema(db)

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = ensureSchema(db)

    override fun onOpen(db: SQLiteDatabase) {
        ensureSchema(db)
    }

    private fun ensureSchema(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS _history (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                url TEXT NOT NULL,
                title TEXT NOT NULL DEFAULT '',
                visited_at TEXT NOT NULL)"""
        )
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS _blocked_events (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                host TEXT NOT NULL,
                url TEXT NOT NULL DEFAULT '',
                reason TEXT NOT NULL DEFAULT '',
                blocked_at TEXT NOT NULL)"""
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_history_visited_at ON _history(visited_at DESC)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_blocked_host ON _blocked_events(host)")
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS _contacts (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                display_name TEXT NOT NULL DEFAULT '',
                nickname TEXT NOT NULL DEFAULT '',
                email TEXT NOT NULL DEFAULT '',
                emails_json TEXT NOT NULL DEFAULT '[]',
                nostr_pubkey TEXT NOT NULL DEFAULT '',
                nostr_npub TEXT NOT NULL DEFAULT '',
                nip05 TEXT NOT NULL DEFAULT '',
                picture_url TEXT NOT NULL DEFAULT '',
                notes TEXT NOT NULL DEFAULT '',
                source TEXT NOT NULL DEFAULT '',
                created_at TEXT NOT NULL DEFAULT '',
                updated_at TEXT NOT NULL DEFAULT '',
                last_seen_at TEXT NOT NULL DEFAULT '',
                is_contact INTEGER NOT NULL DEFAULT 0
            )"""
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_contacts_pubkey ON _contacts(nostr_pubkey)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS idx_contacts_pubkey_u ON _contacts(nostr_pubkey) WHERE nostr_pubkey <> ''")
        try {
            val cols = HashSet<String>()
            db.rawQuery("PRAGMA table_info(_contacts)", null).use { c ->
                while (c.moveToNext()) cols.add(c.getString(1))
            }
            if ("is_contact" !in cols) {
                db.execSQL("ALTER TABLE _contacts ADD COLUMN is_contact INTEGER NOT NULL DEFAULT 0")
            }
        } catch (_: Exception) {
        }
        try {
            seedAuthorContact(db)
        } catch (_: Exception) {
        }
    }

    /**
     * Fiche de l'auteur, ajoutée une seule fois par profil (comme core/storage.py) : supprimée, elle
     * ne revient pas ; un surnom ou une note déjà écrits par l'utilisateur ne sont pas remplacés.
     */
    private fun seedAuthorContact(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS _seeds (name TEXT PRIMARY KEY, done_at TEXT NOT NULL DEFAULT '')")
        db.rawQuery("SELECT 1 FROM _seeds WHERE name='author_contact'", null).use { if (it.moveToFirst()) return }
        val a = AuthorContact
        val now = BookmarksStore.nowIso()
        var rowId: Long? = null
        var mailId: Long? = null
        var mailHasKey = false
        db.rawQuery("SELECT id FROM _contacts WHERE nostr_pubkey=?", arrayOf(a.PUBKEY)).use {
            if (it.moveToFirst()) rowId = it.getLong(0)
        }
        db.rawQuery("SELECT id, nostr_pubkey FROM _contacts WHERE email=?", arrayOf(a.EMAIL)).use {
            if (it.moveToFirst()) {
                mailId = it.getLong(0)
                mailHasKey = !it.getString(1).isNullOrEmpty()
            }
        }
        if (rowId == null && mailId != null && !mailHasKey) rowId = mailId
        val email = if (mailId != null && mailId != rowId) "" else a.EMAIL
        db.beginTransaction()
        try {
            if (rowId == null) {
                db.execSQL(
                    "INSERT INTO _contacts(display_name,nickname,email,emails_json,nostr_pubkey,nostr_npub,notes,source,is_contact,created_at,updated_at,last_seen_at) " +
                        "VALUES(?,?,?,?,?,?,?,'proappli',1,?,?,?)",
                    arrayOf<Any>(a.NAME, a.NAME, email, "[\"${a.EMAIL}\"]", a.PUBKEY, a.NPUB, a.NOTES, now, now, now),
                )
            } else {
                db.execSQL(
                    "UPDATE _contacts SET nickname=CASE WHEN TRIM(nickname)='' THEN ? ELSE nickname END, " +
                        "notes=CASE WHEN TRIM(notes)='' OR is_contact=0 THEN ? ELSE notes END, " +
                        "email=CASE WHEN TRIM(email)='' THEN ? ELSE email END, " +
                        "nostr_pubkey=?, nostr_npub=?, is_contact=1, updated_at=? WHERE id=?",
                    arrayOf<Any>(a.NAME, a.NOTES, email, a.PUBKEY, a.NPUB, now, rowId!!),
                )
            }
            db.execSQL("INSERT INTO _seeds(name, done_at) VALUES('author_contact', ?)", arrayOf<Any>(now))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    // ------------------------------------------------------------ contacts

    private fun nowIso(): String = BookmarksStore.nowIso()

    private fun contactFromCursor(c: android.database.Cursor): Contact = Contact(
        id = c.getLong(0),
        pubkey = c.getString(1) ?: "",
        npub = c.getString(2) ?: "",
        displayName = c.getString(3) ?: "",
        nickname = c.getString(4) ?: "",
        nip05 = c.getString(5) ?: "",
        pictureUrl = c.getString(6) ?: "",
        notes = c.getString(7) ?: "",
        isContact = c.getInt(8) != 0,
        source = c.getString(9) ?: "",
        createdAt = c.getString(10) ?: "",
        updatedAt = c.getString(11) ?: "",
        lastSeenAt = c.getString(12) ?: "",
    )

    private val CONTACT_COLS =
        "id, nostr_pubkey, nostr_npub, display_name, nickname, nip05, picture_url, notes, is_contact, source, created_at, updated_at, last_seen_at"

    /**
     * Crée/met à jour un contact issu de Nostr (profil kind 0, message privé…) sans l'écraser
     * s'il a été ajouté manuellement (is_contact=1), comme upsert_contact_nostr côté bureau.
     */
    fun upsertContactNostr(
        pubkey: String,
        npub: String = "",
        displayName: String = "",
        name: String = "",
        pictureUrl: String = "",
        nip05: String = "",
        about: String = "",
        source: String = "nostr",
    ) {
        val pk = pubkey.trim().lowercase()
        if (pk.isEmpty()) return
        try {
            val db = writableDatabase
            var existing: Contact? = null
            db.rawQuery("SELECT $CONTACT_COLS FROM _contacts WHERE nostr_pubkey=? LIMIT 1", arrayOf(pk)).use { c ->
                if (c.moveToFirst()) existing = contactFromCursor(c)
            }
            val now = nowIso()
            val disp = displayName.trim().ifEmpty { name.trim() }
            if (existing == null) {
                val cv = ContentValues().apply {
                    put("display_name", disp)
                    put("nickname", "")
                    put("emails_json", "[]")
                    put("nostr_pubkey", pk)
                    put("nostr_npub", npub)
                    put("nip05", nip05)
                    put("picture_url", pictureUrl)
                    put("notes", about)
                    put("source", source)
                    put("created_at", now)
                    put("updated_at", now)
                    put("last_seen_at", now)
                    put("is_contact", 0)
                }
                db.insert("_contacts", null, cv)
            } else {
                val e = existing!!
                val newDisp = if (e.isContact && e.displayName.isNotEmpty()) e.displayName else (disp.ifEmpty { e.displayName })
                val newPic = pictureUrl.ifEmpty { e.pictureUrl }
                val newNip05 = nip05.ifEmpty { e.nip05 }
                val newNotes = if (e.isContact) e.notes else (about.ifEmpty { e.notes })
                val newNpub = npub.ifEmpty { e.npub }
                val newSource = if (source.isNotEmpty() && !e.source.contains(source)) {
                    if (e.source.isEmpty()) source else e.source + "," + source
                } else e.source
                val cv = ContentValues().apply {
                    put("display_name", newDisp)
                    put("nostr_npub", newNpub)
                    put("picture_url", newPic)
                    put("nip05", newNip05)
                    put("notes", newNotes)
                    put("source", newSource)
                    put("updated_at", now)
                    put("last_seen_at", now)
                }
                db.update("_contacts", cv, "id=?", arrayOf(e.id.toString()))
            }
        } catch (_: Exception) {
        }
    }

    /** Ajout manuel d'un contact Nostr (is_contact=1). */
    fun addContact(name: String, pubkey: String, npub: String, notes: String = ""): Boolean {
        val pk = pubkey.trim().lowercase()
        if (pk.length != 64) return false
        val label = name.trim().ifEmpty { npub.ifEmpty { pk.take(12) + "…" } }
        try {
            val db = writableDatabase
            var existingId: Long? = null
            db.rawQuery("SELECT id FROM _contacts WHERE nostr_pubkey=? LIMIT 1", arrayOf(pk)).use { c ->
                if (c.moveToFirst()) existingId = c.getLong(0)
            }
            val now = nowIso()
            if (existingId != null) {
                val cv = ContentValues().apply {
                    put("display_name", label)
                    put("nickname", label)
                    put("nostr_npub", npub)
                    put("is_contact", 1)
                    if (notes.isNotBlank()) put("notes", notes.trim())
                    put("updated_at", now)
                }
                db.update("_contacts", cv, "id=?", arrayOf(existingId.toString()))
            } else {
                val cv = ContentValues().apply {
                    put("display_name", label)
                    put("nickname", label)
                    put("emails_json", "[]")
                    put("nostr_pubkey", pk)
                    put("nostr_npub", npub)
                    put("notes", notes.trim())
                    put("source", "manual")
                    put("created_at", now)
                    put("updated_at", now)
                    put("last_seen_at", now)
                    put("is_contact", 1)
                }
                db.insert("_contacts", null, cv)
            }
            return true
        } catch (_: Exception) {
            return false
        }
    }

    fun listContacts(onlyReal: Boolean = true): List<Contact> {
        val out = ArrayList<Contact>()
        val where = if (onlyReal) "WHERE nostr_pubkey <> '' AND is_contact=1" else "WHERE nostr_pubkey <> ''"
        try {
            readableDatabase.rawQuery(
                "SELECT $CONTACT_COLS FROM _contacts $where " +
                    "ORDER BY lower(COALESCE(NULLIF(nickname,''), NULLIF(display_name,''), nostr_npub))",
                null
            ).use { c ->
                while (c.moveToNext()) out.add(contactFromCursor(c))
            }
        } catch (_: Exception) {
        }
        return out
    }

    fun getContact(pubkey: String): Contact? {
        val pk = pubkey.trim().lowercase()
        if (pk.isEmpty()) return null
        try {
            readableDatabase.rawQuery("SELECT $CONTACT_COLS FROM _contacts WHERE nostr_pubkey=? LIMIT 1", arrayOf(pk)).use { c ->
                if (c.moveToFirst()) return contactFromCursor(c)
            }
        } catch (_: Exception) {
        }
        return null
    }

    fun deleteContact(pubkey: String) {
        try {
            writableDatabase.delete("_contacts", "nostr_pubkey=?", arrayOf(pubkey.trim().lowercase()))
        } catch (_: Exception) {
        }
    }

    fun addHistory(url: String, title: String) {
        val u = url.trim()
        if (u.isEmpty() || u.startsWith("about:") || u.startsWith("pb:")) return
        try {
            val cv = ContentValues().apply {
                put("url", u)
                put("title", title.trim().take(300))
                put("visited_at", BookmarksStore.nowIso())
            }
            writableDatabase.insert("_history", null, cv)
        } catch (_: Exception) {
        }
    }

    fun listHistory(limit: Int = 200): List<HistoryEntry> {
        val out = ArrayList<HistoryEntry>()
        try {
            readableDatabase.query(
                "_history", arrayOf("visited_at", "title", "url"),
                null, null, null, null, "id DESC", limit.toString()
            ).use { c ->
                while (c.moveToNext()) {
                    out.add(HistoryEntry(c.getString(2), c.getString(1), c.getString(0)))
                }
            }
        } catch (_: Exception) {
        }
        return out
    }

    fun clearHistory() {
        try {
            writableDatabase.delete("_history", null, null)
        } catch (_: Exception) {
        }
    }

    fun addBlockedEvent(host: String, url: String, reason: String) {
        try {
            val cv = ContentValues().apply {
                put("host", host)
                put("url", url.take(500))
                put("reason", reason)
                put("blocked_at", BookmarksStore.nowIso())
            }
            writableDatabase.insert("_blocked_events", null, cv)
        } catch (_: Exception) {
        }
    }

    fun blockedCount(): Long {
        try {
            readableDatabase.rawQuery("SELECT COUNT(*) FROM _blocked_events", null).use { c ->
                if (c.moveToFirst()) return c.getLong(0)
            }
        } catch (_: Exception) {
        }
        return 0
    }

    fun clearBlockedEvents() {
        try {
            writableDatabase.delete("_blocked_events", null, null)
        } catch (_: Exception) {
        }
    }
}
