package com.proappli.browser.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.io.File

data class HistoryEntry(val url: String, val title: String, val visitedAt: String)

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
