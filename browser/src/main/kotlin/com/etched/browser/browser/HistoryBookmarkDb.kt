// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.etched.browser.engineapi.BookmarkRecord
import com.etched.browser.engineapi.HistoryRecord
import com.etched.browser.engineapi.ShortcutRecord

/**
 * Lazy SQLite store for bookmarks and history. Never opened during cold start.
 */
class HistoryBookmarkDb(context: Context) :
    SQLiteOpenHelper(context.applicationContext, "etched_places.db", null, 4) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE bookmarks (url TEXT PRIMARY KEY, title TEXT NOT NULL, created_at INTEGER NOT NULL, " +
                "folder TEXT NOT NULL DEFAULT '')",
        )
        db.execSQL(
            "CREATE TABLE history (url TEXT PRIMARY KEY, title TEXT NOT NULL, visited_at INTEGER NOT NULL, " +
                "visit_count INTEGER NOT NULL DEFAULT 1)",
        )
        createShortcutsTable(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE bookmarks ADD COLUMN folder TEXT NOT NULL DEFAULT ''")
        }
        if (oldVersion < 3) {
            db.execSQL("ALTER TABLE history ADD COLUMN visit_count INTEGER NOT NULL DEFAULT 1")
        }
        if (oldVersion < 4) {
            createShortcutsTable(db)
        }
    }

    private fun createShortcutsTable(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS shortcuts (id TEXT PRIMARY KEY, title TEXT NOT NULL, " +
                "url TEXT UNIQUE NOT NULL, color INTEGER, position INTEGER NOT NULL DEFAULT 0, " +
                "created_at INTEGER NOT NULL DEFAULT 0)",
        )
    }

    fun addBookmark(url: String, title: String, folder: String = "") {
        if (url.isBlank() || url == "about:blank") return
        val cv = ContentValues().apply {
            put("url", url)
            put("title", title.ifBlank { url })
            put("created_at", System.currentTimeMillis())
            put("folder", folder.trim())
        }
        writableDatabase.insertWithOnConflict("bookmarks", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    /** Bulk import; existing URLs keep their entry (no duplicates). Returns rows added. */
    fun importBookmarks(items: List<BookmarkRecord>): Int {
        val db = writableDatabase
        var added = 0
        db.beginTransaction()
        try {
            items.forEach { b ->
                if (b.url.isBlank()) return@forEach
                val cv = ContentValues().apply {
                    put("url", b.url)
                    put("title", b.title.ifBlank { b.url })
                    put("created_at", if (b.createdAtEpochMs > 0) b.createdAtEpochMs else System.currentTimeMillis())
                    put("folder", b.folder.trim())
                }
                if (db.insertWithOnConflict("bookmarks", null, cv, SQLiteDatabase.CONFLICT_IGNORE) != -1L) added++
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return added
    }

    fun setBookmarkFolder(url: String, folder: String) {
        val cv = ContentValues().apply { put("folder", folder.trim()) }
        writableDatabase.update("bookmarks", cv, "url = ?", arrayOf(url))
    }

    fun removeBookmark(url: String) {
        writableDatabase.delete("bookmarks", "url = ?", arrayOf(url))
    }

    fun updateBookmarkTitle(url: String, title: String) {
        val clean = title.trim()
        if (clean.isEmpty()) return
        val cv = ContentValues().apply { put("title", clean) }
        writableDatabase.update("bookmarks", cv, "url = ?", arrayOf(url))
    }

    fun isBookmarked(url: String): Boolean {
        readableDatabase.rawQuery("SELECT 1 FROM bookmarks WHERE url = ? LIMIT 1", arrayOf(url)).use {
            return it.moveToFirst()
        }
    }

    fun listBookmarks(): List<BookmarkRecord> {
        val out = ArrayList<BookmarkRecord>()
        readableDatabase.query(
            "bookmarks", arrayOf("url", "title", "created_at", "folder"),
            null, null, null, null, "created_at DESC",
        ).use { c ->
            while (c.moveToNext()) {
                out.add(BookmarkRecord(c.getString(0), c.getString(1), c.getLong(2), c.getString(3) ?: ""))
            }
        }
        return out
    }

    fun recordVisit(url: String, title: String) {
        if (com.etched.browser.engineapi.UrlParser.isExcludedFromHistory(url)) return
        if (TranslationUrlPolicy.isWebProxyUrl(url)) return
        writableDatabase.execSQL(
            "INSERT INTO history (url, title, visited_at, visit_count) VALUES (?, ?, ?, 1) " +
                "ON CONFLICT(url) DO UPDATE SET title = excluded.title, " +
                "visited_at = excluded.visited_at, visit_count = visit_count + 1",
            arrayOf<Any>(url, title.ifBlank { url }, System.currentTimeMillis()),
        )
    }

    fun listHistory(limit: Int = 50): List<HistoryRecord> {
        val out = ArrayList<HistoryRecord>()
        readableDatabase.query(
            "history", arrayOf("url", "title", "visited_at", "visit_count"),
            null, null, null, null, "visited_at DESC", "$limit",
        ).use { c ->
                while (c.moveToNext()) {
                    out.add(HistoryRecord(c.getString(0), c.getString(1), c.getLong(2), c.getInt(3)))
                }
            }
        return out
    }

    fun getHistoryEntry(url: String): HistoryRecord? {
        readableDatabase.query(
            "history", arrayOf("url", "title", "visited_at", "visit_count"),
            "url = ?", arrayOf(url), null, null, null, "1",
        ).use { c ->
            return if (c.moveToFirst()) {
                HistoryRecord(c.getString(0), c.getString(1), c.getLong(2), c.getInt(3))
            } else null
        }
    }

    fun restoreHistory(record: HistoryRecord) {
        if (com.etched.browser.engineapi.UrlParser.isExcludedFromHistory(record.url)) return
        val cv = ContentValues().apply {
            put("url", record.url)
            put("title", record.title.ifBlank { record.url })
            put("visited_at", record.visitedAtEpochMs)
            put("visit_count", record.visitCount.coerceAtLeast(1))
        }
        writableDatabase.insertWithOnConflict("history", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun deleteHistory(url: String) {
        writableDatabase.delete("history", "url = ?", arrayOf(url))
    }

    fun clearHistorySince(cutoffEpochMs: Long) {
        writableDatabase.delete("history", "visited_at >= ?", arrayOf(cutoffEpochMs.toString()))
    }

    fun clearHistory() {
        writableDatabase.delete("history", null, null)
    }

    // --- User shortcuts (homepage tiles; never written for private-tab pages) ---

    fun listShortcuts(): List<ShortcutRecord> {
        val out = ArrayList<ShortcutRecord>()
        readableDatabase.query(
            "shortcuts", arrayOf("id", "title", "url", "color", "position", "created_at"),
            null, null, null, null, "position ASC, created_at ASC",
        ).use { c ->
            while (c.moveToNext()) {
                out.add(
                    ShortcutRecord(
                        id = c.getString(0),
                        title = c.getString(1),
                        url = c.getString(2),
                        colorArgb = if (c.isNull(3)) null else c.getInt(3),
                        position = c.getInt(4),
                        createdAtMs = c.getLong(5),
                    ),
                )
            }
        }
        return out
    }

    /** Inserts at the end; returns false when the URL already has a shortcut. */
    fun addShortcut(record: ShortcutRecord): Boolean {
        val position = readableDatabase.rawQuery("SELECT COALESCE(MAX(position), -1) + 1 FROM shortcuts", null)
            .use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }
        val cv = ContentValues().apply {
            put("id", record.id)
            put("title", record.title)
            put("url", record.url)
            if (record.colorArgb != null) put("color", record.colorArgb) else putNull("color")
            put("position", position)
            put("created_at", record.createdAtMs)
        }
        return writableDatabase.insertWithOnConflict(
            "shortcuts", null, cv, SQLiteDatabase.CONFLICT_IGNORE,
        ) != -1L
    }

    fun updateShortcut(id: String, title: String, url: String, colorArgb: Int?) {
        val cv = ContentValues().apply {
            put("title", title)
            put("url", url)
            if (colorArgb != null) put("color", colorArgb) else putNull("color")
        }
        writableDatabase.update("shortcuts", cv, "id = ?", arrayOf(id))
    }

    fun removeShortcut(id: String) {
        writableDatabase.delete("shortcuts", "id = ?", arrayOf(id))
    }

    fun removeShortcutByUrl(url: String) {
        writableDatabase.delete("shortcuts", "url = ?", arrayOf(url))
    }

    /** Re-inserts a removed shortcut at its original position (undo). */
    fun restoreShortcut(record: ShortcutRecord) {
        val cv = ContentValues().apply {
            put("id", record.id)
            put("title", record.title)
            put("url", record.url)
            if (record.colorArgb != null) put("color", record.colorArgb) else putNull("color")
            put("position", record.position)
            put("created_at", record.createdAtMs)
        }
        writableDatabase.insertWithOnConflict("shortcuts", null, cv, SQLiteDatabase.CONFLICT_IGNORE)
    }

    /** Persists the full ordering (ids in display order), renumbering positions. */
    fun reorderShortcuts(orderedIds: List<String>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            orderedIds.forEachIndexed { index, id ->
                val cv = ContentValues().apply { put("position", index) }
                db.update("shortcuts", cv, "id = ?", arrayOf(id))
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** One-time seed (e.g. migrating pinned shortcuts); no-op when rows exist. */
    fun seedShortcutsIfEmpty(items: List<ShortcutRecord>) {
        val count = readableDatabase.rawQuery("SELECT COUNT(*) FROM shortcuts", null)
            .use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }
        if (count > 0) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            items.forEachIndexed { index, item ->
                val cv = ContentValues().apply {
                    put("id", item.id)
                    put("title", item.title)
                    put("url", item.url)
                    if (item.colorArgb != null) put("color", item.colorArgb) else putNull("color")
                    put("position", index)
                    put("created_at", item.createdAtMs)
                }
                db.insertWithOnConflict("shortcuts", null, cv, SQLiteDatabase.CONFLICT_IGNORE)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** Deletes only rows whose URL is a search-results page; returns rows removed. */
    fun clearSearchHistory(): Int {
        val urls = ArrayList<String>()
        readableDatabase.query("history", arrayOf("url"), null, null, null, null, null).use { c ->
            while (c.moveToNext()) urls.add(c.getString(0))
        }
        var removed = 0
        for (url in urls) {
            if (com.etched.browser.engineapi.isSearchResultUrl(url)) {
                writableDatabase.delete("history", "url = ?", arrayOf(url))
                removed++
            }
        }
        return removed
    }
}
