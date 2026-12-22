// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.etched.browser.browser.sync.FractionalOrderKey
import com.etched.browser.browser.sync.HlcTimestamp
import com.etched.browser.browser.sync.SyncBookmark
import com.etched.browser.browser.sync.SyncBookmarkFolder
import com.etched.browser.browser.sync.SyncHistoryClear
import com.etched.browser.browser.sync.SyncHistoryEntry
import com.etched.browser.browser.sync.SyncIds
import com.etched.browser.browser.sync.SyncShortcut
import com.etched.browser.engineapi.BookmarkRecord
import com.etched.browser.engineapi.HistoryRecord
import com.etched.browser.engineapi.ShortcutRecord
import java.util.UUID

/**
 * Lazy SQLite store for bookmarks and history. Never opened during cold start.
 */
class HistoryBookmarkDb(context: Context) :
    SQLiteOpenHelper(context.applicationContext, "etched_places.db", null, PlacesSchema.SCHEMA_VERSION) {

    @Volatile var hlcProvider: (() -> String)? = null
    @Volatile var onLocalChange: (() -> Unit)? = null

    private fun nextHlc(): String =
        hlcProvider?.invoke() ?: HlcTimestamp(System.currentTimeMillis(), 0, "local").encode()

    override fun onCreate(db: SQLiteDatabase) {
        PlacesSchema.V5_CREATE_STATEMENTS.forEach { db.execSQL(it) }
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE bookmarks ADD COLUMN folder TEXT NOT NULL DEFAULT ''")
        }
        if (oldVersion < 3) {
            db.execSQL("ALTER TABLE history ADD COLUMN visit_count INTEGER NOT NULL DEFAULT 1")
        }
        if (oldVersion < 4) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS shortcuts (id TEXT PRIMARY KEY, title TEXT NOT NULL, " +
                    "url TEXT UNIQUE NOT NULL, color INTEGER, position INTEGER NOT NULL DEFAULT 0, " +
                    "created_at INTEGER NOT NULL DEFAULT 0)",
            )
        }
        if (oldVersion < 5) {
            PlacesSchema.V5_MIGRATION_DDL.forEach { db.execSQL(it) }
            backfillV5(db)
        }
    }

    private fun backfillV5(db: SQLiteDatabase) {
        val nowHlc = HlcTimestamp(System.currentTimeMillis(), 0, "local").encode()
        // Create folder records for distinct non-empty v4 bookmark folder names.
        val folderNames = ArrayList<String>()
        db.rawQuery(
            "SELECT DISTINCT folder FROM bookmarks WHERE folder IS NOT NULL AND TRIM(folder) != '' ORDER BY folder ASC",
            null,
        ).use { c ->
            while (c.moveToNext()) folderNames.add(c.getString(0).trim())
        }
        folderNames.forEachIndexed { idx, name ->
            val fid = SyncIds.folderSyncIdFromName("local", name)
            val cv = ContentValues().apply {
                put("id", fid)
                put("name", name)
                put("order_key", FractionalOrderKey.initial(idx))
                put("hlc", nowHlc)
                put("deleted", 0)
            }
            db.insertWithOnConflict("bookmark_folders", null, cv, SQLiteDatabase.CONFLICT_IGNORE)
            val bcv = ContentValues().apply { put("folder_id", fid) }
            db.update("bookmarks", bcv, "TRIM(folder) = ?", arrayOf(name))
        }
        // Backfill order_key and hlc on bookmarks & shortcuts where empty.
        val bmUrls = ArrayList<String>()
        db.rawQuery("SELECT url FROM bookmarks ORDER BY created_at ASC", null).use { c ->
            while (c.moveToNext()) bmUrls.add(c.getString(0))
        }
        bmUrls.forEachIndexed { idx, url ->
            val cv = ContentValues().apply {
                put("order_key", FractionalOrderKey.initial(idx))
                put("hlc", nowHlc)
            }
            db.update("bookmarks", cv, "url = ? AND order_key = ''", arrayOf(url))
        }
        val scIds = ArrayList<String>()
        db.rawQuery("SELECT id FROM shortcuts ORDER BY position ASC, created_at ASC", null).use { c ->
            while (c.moveToNext()) scIds.add(c.getString(0))
        }
        scIds.forEachIndexed { idx, id ->
            val cv = ContentValues().apply {
                put("order_key", FractionalOrderKey.initial(idx))
                put("hlc", nowHlc)
            }
            db.update("shortcuts", cv, "id = ? AND order_key = ''", arrayOf(id))
        }
        db.execSQL("UPDATE history SET hlc = ? WHERE hlc = ''", arrayOf<Any>(nowHlc))
    }

    fun addBookmark(url: String, title: String, folder: String = "") {
        if (url.isBlank() || url == "about:blank") return
        val cleanFolder = folder.trim()
        val hlc = nextHlc()
        val cv = ContentValues().apply {
            put("url", url)
            put("title", title.ifBlank { url })
            put("created_at", System.currentTimeMillis())
            put("folder", cleanFolder)
            put("hlc", hlc)
            put("deleted", 0)
        }
        writableDatabase.insertWithOnConflict("bookmarks", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        onLocalChange?.invoke()
    }

    /** Bulk import; existing active URLs keep their entry (no duplicates). Returns rows added. */
    fun importBookmarks(items: List<BookmarkRecord>): Int {
        val db = writableDatabase
        val hlc = nextHlc()
        var added = 0
        db.beginTransaction()
        try {
            items.forEach { b ->
                if (b.url.isBlank()) return@forEach
                val existsActive = db.rawQuery(
                    "SELECT 1 FROM bookmarks WHERE url = ? AND deleted = 0 LIMIT 1",
                    arrayOf(b.url),
                ).use { it.moveToFirst() }
                if (existsActive) return@forEach
                val cv = ContentValues().apply {
                    put("url", b.url)
                    put("title", b.title.ifBlank { b.url })
                    put("created_at", if (b.createdAtEpochMs > 0) b.createdAtEpochMs else System.currentTimeMillis())
                    put("folder", b.folder.trim())
                    put("hlc", hlc)
                    put("deleted", 0)
                }
                if (db.insertWithOnConflict("bookmarks", null, cv, SQLiteDatabase.CONFLICT_REPLACE) != -1L) added++
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        if (added > 0) onLocalChange?.invoke()
        return added
    }

    fun setBookmarkFolder(url: String, folder: String) {
        val cv = ContentValues().apply {
            put("folder", folder.trim())
            put("hlc", nextHlc())
        }
        writableDatabase.update("bookmarks", cv, "url = ? AND deleted = 0", arrayOf(url))
        onLocalChange?.invoke()
    }

    fun removeBookmark(url: String) {
        val cv = ContentValues().apply {
            put("deleted", 1)
            put("hlc", nextHlc())
        }
        writableDatabase.update("bookmarks", cv, "url = ?", arrayOf(url))
        onLocalChange?.invoke()
    }

    fun updateBookmarkTitle(url: String, title: String) {
        val clean = title.trim()
        if (clean.isEmpty()) return
        val cv = ContentValues().apply {
            put("title", clean)
            put("hlc", nextHlc())
        }
        writableDatabase.update("bookmarks", cv, "url = ? AND deleted = 0", arrayOf(url))
        onLocalChange?.invoke()
    }

    fun isBookmarked(url: String): Boolean {
        readableDatabase.rawQuery("SELECT 1 FROM bookmarks WHERE url = ? AND deleted = 0 LIMIT 1", arrayOf(url)).use {
            return it.moveToFirst()
        }
    }

    fun listBookmarks(): List<BookmarkRecord> {
        val out = ArrayList<BookmarkRecord>()
        readableDatabase.query(
            "bookmarks", arrayOf("url", "title", "created_at", "folder"),
            PlacesSchema.ACTIVE_FILTER, null, null, null, "created_at DESC",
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
        val now = System.currentTimeMillis()
        val hlc = nextHlc()
        writableDatabase.execSQL(
            "INSERT INTO history (url, title, visited_at, visit_count, hlc, deleted) VALUES (?, ?, ?, 1, ?, 0) " +
                "ON CONFLICT(url) DO UPDATE SET title = excluded.title, " +
                "visited_at = excluded.visited_at, visit_count = CASE WHEN history.deleted = 1 THEN 1 ELSE visit_count + 1 END, " +
                "hlc = excluded.hlc, deleted = 0",
            arrayOf<Any>(url, title.ifBlank { url }, now, hlc),
        )
        onLocalChange?.invoke()
    }

    fun listHistory(limit: Int = 50): List<HistoryRecord> {
        val out = ArrayList<HistoryRecord>()
        readableDatabase.query(
            "history", arrayOf("url", "title", "visited_at", "visit_count"),
            PlacesSchema.ACTIVE_FILTER, null, null, null, "visited_at DESC", "$limit",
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
            "url = ? AND deleted = 0", arrayOf(url), null, null, null, "1",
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
            put("hlc", nextHlc())
            put("deleted", 0)
        }
        writableDatabase.insertWithOnConflict("history", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        onLocalChange?.invoke()
    }

    fun deleteHistory(url: String) {
        val cv = ContentValues().apply {
            put("deleted", 1)
            put("hlc", nextHlc())
        }
        writableDatabase.update("history", cv, "url = ?", arrayOf(url))
        onLocalChange?.invoke()
    }

    fun clearHistorySince(cutoffEpochMs: Long) {
        val hlc = nextHlc()
        val db = writableDatabase
        db.beginTransaction()
        try {
            val cv = ContentValues().apply {
                put("deleted", 1)
                put("hlc", hlc)
            }
            db.update("history", cv, "visited_at >= ? AND deleted = 0", arrayOf(cutoffEpochMs.toString()))
            val clr = ContentValues().apply {
                put("id", UUID.randomUUID().toString())
                put("cleared_before_ms", System.currentTimeMillis())
                put("hlc", hlc)
            }
            if (cutoffEpochMs <= 0L) {
                db.insertWithOnConflict("history_clears", null, clr, SQLiteDatabase.CONFLICT_REPLACE)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        onLocalChange?.invoke()
    }

    fun clearHistory() {
        val hlc = nextHlc()
        val db = writableDatabase
        db.beginTransaction()
        try {
            val cv = ContentValues().apply {
                put("deleted", 1)
                put("hlc", hlc)
            }
            db.update("history", cv, "deleted = 0", null)
            val clr = ContentValues().apply {
                put("id", UUID.randomUUID().toString())
                put("cleared_before_ms", System.currentTimeMillis())
                put("hlc", hlc)
            }
            db.insertWithOnConflict("history_clears", null, clr, SQLiteDatabase.CONFLICT_REPLACE)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        onLocalChange?.invoke()
    }

    // --- User shortcuts (homepage tiles; never written for private-tab pages) ---

    fun listShortcuts(): List<ShortcutRecord> {
        val out = ArrayList<ShortcutRecord>()
        readableDatabase.query(
            "shortcuts", arrayOf("id", "title", "url", "color", "position", "created_at"),
            PlacesSchema.ACTIVE_FILTER, null, null, null, "position ASC, created_at ASC",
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

    /** Inserts at the end; returns false when the URL already has an active shortcut. */
    fun addShortcut(record: ShortcutRecord): Boolean {
        val existsActive = readableDatabase.rawQuery(
            "SELECT 1 FROM shortcuts WHERE url = ? AND deleted = 0 LIMIT 1",
            arrayOf(record.url),
        ).use { it.moveToFirst() }
        if (existsActive) return false
        val position = readableDatabase.rawQuery(
            "SELECT COALESCE(MAX(position), -1) + 1 FROM shortcuts WHERE deleted = 0",
            null,
        ).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }
        val cv = ContentValues().apply {
            put("id", record.id)
            put("title", record.title)
            put("url", record.url)
            if (record.colorArgb != null) put("color", record.colorArgb) else putNull("color")
            put("position", position)
            put("created_at", record.createdAtMs)
            put("order_key", FractionalOrderKey.initial(position))
            put("hlc", nextHlc())
            put("deleted", 0)
        }
        val inserted = writableDatabase.insertWithOnConflict(
            "shortcuts", null, cv, SQLiteDatabase.CONFLICT_REPLACE,
        ) != -1L
        if (inserted) onLocalChange?.invoke()
        return inserted
    }

    fun updateShortcut(id: String, title: String, url: String, colorArgb: Int?) {
        val cv = ContentValues().apply {
            put("title", title)
            put("url", url)
            if (colorArgb != null) put("color", colorArgb) else putNull("color")
            put("hlc", nextHlc())
        }
        writableDatabase.update("shortcuts", cv, "id = ? AND deleted = 0", arrayOf(id))
        onLocalChange?.invoke()
    }

    fun removeShortcut(id: String) {
        val cv = ContentValues().apply {
            put("deleted", 1)
            put("hlc", nextHlc())
        }
        writableDatabase.update("shortcuts", cv, "id = ?", arrayOf(id))
        onLocalChange?.invoke()
    }

    fun removeShortcutByUrl(url: String) {
        val cv = ContentValues().apply {
            put("deleted", 1)
            put("hlc", nextHlc())
        }
        writableDatabase.update("shortcuts", cv, "url = ?", arrayOf(url))
        onLocalChange?.invoke()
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
            put("order_key", FractionalOrderKey.initial(record.position))
            put("hlc", nextHlc())
            put("deleted", 0)
        }
        writableDatabase.insertWithOnConflict("shortcuts", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        onLocalChange?.invoke()
    }

    /** Persists the full ordering (ids in display order), renumbering positions. */
    fun reorderShortcuts(orderedIds: List<String>) {
        val hlc = nextHlc()
        val db = writableDatabase
        db.beginTransaction()
        try {
            orderedIds.forEachIndexed { index, id ->
                val cv = ContentValues().apply {
                    put("position", index)
                    put("order_key", FractionalOrderKey.initial(index))
                    put("hlc", hlc)
                }
                db.update("shortcuts", cv, "id = ? AND deleted = 0", arrayOf(id))
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        onLocalChange?.invoke()
    }

    /** One-time seed (e.g. migrating pinned shortcuts); no-op when active rows exist. */
    fun seedShortcutsIfEmpty(items: List<ShortcutRecord>) {
        val count = readableDatabase.rawQuery("SELECT COUNT(*) FROM shortcuts WHERE deleted = 0", null)
            .use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }
        if (count > 0) return
        val hlc = nextHlc()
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
                    put("order_key", FractionalOrderKey.initial(index))
                    put("hlc", hlc)
                    put("deleted", 0)
                }
                db.insertWithOnConflict("shortcuts", null, cv, SQLiteDatabase.CONFLICT_IGNORE)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** Deletes only active rows whose URL is a search-results page; returns rows removed. */
    fun clearSearchHistory(): Int {
        val urls = ArrayList<String>()
        readableDatabase.query("history", arrayOf("url"), PlacesSchema.ACTIVE_FILTER, null, null, null, null).use { c ->
            while (c.moveToNext()) urls.add(c.getString(0))
        }
        val hlc = nextHlc()
        var removed = 0
        for (url in urls) {
            if (com.etched.browser.engineapi.isSearchResultUrl(url)) {
                val cv = ContentValues().apply {
                    put("deleted", 1)
                    put("hlc", hlc)
                }
                writableDatabase.update("history", cv, "url = ?", arrayOf(url))
                removed++
            }
        }
        if (removed > 0) onLocalChange?.invoke()
        return removed
    }

    // --- Sync read/write bridge ---

    fun listFoldersForSync(fallbackHlc: HlcTimestamp): List<SyncBookmarkFolder> {
        val out = ArrayList<SyncBookmarkFolder>()
        readableDatabase.query(
            "bookmark_folders",
            arrayOf("id", "name", "parent_id", "order_key", "hlc", "deleted"),
            null, null, null, null, "order_key ASC",
        ).use { c ->
            while (c.moveToNext()) {
                val ts = HlcTimestamp.parse(c.getString(4)) ?: fallbackHlc
                out.add(
                    SyncBookmarkFolder(
                        id = c.getString(0),
                        name = c.getString(1),
                        parentId = if (c.isNull(2)) null else c.getString(2),
                        orderKey = c.getString(3).ifBlank { FractionalOrderKey.initial(out.size) },
                        updatedAt = ts,
                        deleted = c.getInt(5) != 0,
                    ),
                )
            }
        }
        return out
    }

    fun listBookmarksForSync(vaultId: String, fallbackHlc: HlcTimestamp): List<SyncBookmark> {
        val out = ArrayList<SyncBookmark>()
        readableDatabase.query(
            "bookmarks",
            arrayOf("url", "title", "created_at", "folder", "sync_id", "folder_id", "order_key", "hlc", "deleted"),
            null, null, null, null, "order_key ASC, created_at ASC",
        ).use { c ->
            while (c.moveToNext()) {
                val url = c.getString(0)
                if (!SyncIds.isAllowedSyncUrl(url)) continue
                val folderName = c.getString(3)?.trim().orEmpty()
                val syncId = c.getString(4)?.takeIf { it.isNotBlank() } ?: SyncIds.bookmarkSyncId(vaultId, url)
                val folderId = (if (c.isNull(5)) null else c.getString(5))
                    ?.takeIf { it.isNotBlank() }
                    ?: folderName.takeIf { it.isNotEmpty() }?.let { SyncIds.folderSyncIdFromName(vaultId, it) }
                val ts = HlcTimestamp.parse(c.getString(7)) ?: fallbackHlc
                out.add(
                    SyncBookmark(
                        id = syncId,
                        url = url,
                        title = c.getString(1),
                        folderId = folderId,
                        orderKey = c.getString(6).ifBlank { FractionalOrderKey.initial(out.size) },
                        createdAtMs = c.getLong(2),
                        updatedAt = ts,
                        deleted = c.getInt(8) != 0,
                    ),
                )
            }
        }
        return out
    }

    fun listShortcutsForSync(vaultId: String, fallbackHlc: HlcTimestamp): List<SyncShortcut> {
        val out = ArrayList<SyncShortcut>()
        readableDatabase.query(
            "shortcuts",
            arrayOf("id", "title", "url", "color", "position", "created_at", "sync_id", "order_key", "hlc", "deleted"),
            null, null, null, null, "position ASC, created_at ASC",
        ).use { c ->
            while (c.moveToNext()) {
                val url = c.getString(2)
                if (!SyncIds.isAllowedSyncUrl(url)) continue
                val syncId = c.getString(6)?.takeIf { it.isNotBlank() } ?: SyncIds.shortcutSyncId(vaultId, url)
                val ts = HlcTimestamp.parse(c.getString(8)) ?: fallbackHlc
                out.add(
                    SyncShortcut(
                        id = syncId,
                        url = url,
                        title = c.getString(1),
                        colorArgb = if (c.isNull(3)) null else c.getInt(3),
                        orderKey = c.getString(7).ifBlank { FractionalOrderKey.initial(c.getInt(4)) },
                        createdAtMs = c.getLong(5),
                        updatedAt = ts,
                        deleted = c.getInt(9) != 0,
                    ),
                )
            }
        }
        return out
    }

    fun listHistoryForSync(fallbackHlc: HlcTimestamp): List<SyncHistoryEntry> {
        val out = ArrayList<SyncHistoryEntry>()
        readableDatabase.query(
            "history",
            arrayOf("url", "title", "visited_at", "visit_count", "hlc", "deleted"),
            null, null, null, null, "visited_at DESC",
        ).use { c ->
            while (c.moveToNext()) {
                val url = c.getString(0)
                if (!SyncIds.isAllowedSyncUrl(url)) continue
                val ts = HlcTimestamp.parse(c.getString(4)) ?: fallbackHlc
                out.add(
                    SyncHistoryEntry(
                        url = url,
                        title = c.getString(1),
                        visitedAtMs = c.getLong(2),
                        visitCount = c.getInt(3).coerceAtLeast(1),
                        updatedAt = ts,
                        deleted = c.getInt(5) != 0,
                    ),
                )
            }
        }
        return out
    }

    fun listHistoryClearsForSync(fallbackHlc: HlcTimestamp): List<SyncHistoryClear> {
        val out = ArrayList<SyncHistoryClear>()
        readableDatabase.query(
            "history_clears",
            arrayOf("id", "cleared_before_ms", "hlc"),
            null, null, null, null, null,
        ).use { c ->
            while (c.moveToNext()) {
                val ts = HlcTimestamp.parse(c.getString(2)) ?: fallbackHlc
                out.add(SyncHistoryClear(c.getString(0), c.getLong(1), ts))
            }
        }
        return out
    }

    fun applySyncedState(
        folders: List<SyncBookmarkFolder>?,
        bookmarks: List<SyncBookmark>?,
        shortcuts: List<SyncShortcut>?,
        history: List<SyncHistoryEntry>?,
        historyClears: List<SyncHistoryClear>?,
        tombstoneCutoffWallMs: Long,
    ) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            if (folders != null) {
                val folderNames = folders.associateBy { it.id }
                for (f in folders) {
                    val cv = ContentValues().apply {
                        put("id", f.id)
                        put("name", f.name)
                        if (f.parentId != null) put("parent_id", f.parentId) else putNull("parent_id")
                        put("order_key", f.orderKey)
                        put("hlc", f.updatedAt.encode())
                        put("deleted", if (f.deleted) 1 else 0)
                    }
                    db.insertWithOnConflict("bookmark_folders", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
                }
                if (bookmarks != null) {
                    for (bm in bookmarks) {
                        val folderName = bm.folderId?.let { folderNames[it]?.takeIf { f -> !f.deleted }?.name }.orEmpty()
                        val cv = ContentValues().apply {
                            put("url", bm.url)
                            put("title", bm.title.ifBlank { bm.url })
                            put("created_at", if (bm.createdAtMs > 0L) bm.createdAtMs else System.currentTimeMillis())
                            put("folder", folderName)
                            put("sync_id", bm.id)
                            if (bm.folderId != null) put("folder_id", bm.folderId) else putNull("folder_id")
                            put("order_key", bm.orderKey)
                            put("hlc", bm.updatedAt.encode())
                            put("deleted", if (bm.deleted) 1 else 0)
                        }
                        db.insertWithOnConflict("bookmarks", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
                    }
                }
            }
            if (shortcuts != null) {
                shortcuts.forEachIndexed { idx, sc ->
                    val cv = ContentValues().apply {
                        put("id", sc.id)
                        put("title", sc.title)
                        put("url", sc.url)
                        if (sc.colorArgb != null) put("color", sc.colorArgb) else putNull("color")
                        put("position", idx)
                        put("created_at", sc.createdAtMs)
                        put("sync_id", sc.id)
                        put("order_key", sc.orderKey)
                        put("hlc", sc.updatedAt.encode())
                        put("deleted", if (sc.deleted) 1 else 0)
                    }
                    db.insertWithOnConflict("shortcuts", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
                }
            }
            if (history != null) {
                for (h in history) {
                    val cv = ContentValues().apply {
                        put("url", h.url)
                        put("title", h.title.ifBlank { h.url })
                        put("visited_at", h.visitedAtMs)
                        put("visit_count", h.visitCount.coerceAtLeast(1))
                        put("hlc", h.updatedAt.encode())
                        put("deleted", if (h.deleted) 1 else 0)
                    }
                    db.insertWithOnConflict("history", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
                }
            }
            if (historyClears != null) {
                for (clr in historyClears) {
                    val cv = ContentValues().apply {
                        put("id", clr.id)
                        put("cleared_before_ms", clr.clearedBeforeMs)
                        put("hlc", clr.clearedAt.encode())
                    }
                    db.insertWithOnConflict("history_clears", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
                }
            }
            purgeExpiredTombstonesInternal(db, tombstoneCutoffWallMs)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun purgeExpiredTombstonesInternal(db: SQLiteDatabase, cutoffWallMs: Long) {
        if (cutoffWallMs <= 0L) return
        val cutoffStr = cutoffWallMs.toString()
        for (table in listOf("bookmarks", "bookmark_folders", "shortcuts", "history")) {
            db.delete(
                table,
                "deleted = 1 AND hlc != '' AND CAST(substr(hlc, 1, instr(hlc, ':') - 1) AS INTEGER) < ?",
                arrayOf(cutoffStr),
            )
        }
    }
}
