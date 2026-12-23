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
class HistoryBookmarkDb(
    context: Context,
    dbName: String = "etched_places.db",
) :
    SQLiteOpenHelper(context.applicationContext, dbName, null, PlacesSchema.SCHEMA_VERSION) {

    @Volatile var hlcProvider: (() -> String)? = null
    @Volatile var onLocalChange: (() -> Unit)? = null
    @Volatile var syncEnabled: Boolean = false
    @Volatile var syncVaultId: String? = null

    private fun nextHlc(): String =
        hlcProvider?.invoke() ?: HlcTimestamp(System.currentTimeMillis(), 0, "local").encode()

    private fun recordTombstone(db: SQLiteDatabase, kind: String, syncId: String, hlc: String) {
        if (!syncEnabled || syncVaultId.isNullOrBlank() || syncId.isBlank()) return
        val cv = ContentValues().apply {
            put("kind", kind)
            put("sync_id", syncId)
            put("hlc", hlc)
        }
        db.insertWithOnConflict("sync_tombstones", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    private fun clearTombstone(db: SQLiteDatabase, kind: String, syncId: String) {
        if (syncId.isBlank()) return
        db.delete("sync_tombstones", "kind = ? AND sync_id = ?", arrayOf(kind, syncId))
    }

    fun clearAllSyncMetadata() {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("sync_tombstones", null, null)
            db.delete("history_clears", null, null)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /**
     * Assigns deterministic vault-scoped sync IDs to all pre-existing bookmarks and shortcuts
     * when creating or joining a vault, so pre-vault items on different devices unify cleanly.
     */
    fun rekeySyncIdsForVault(vaultId: String) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val bmUrls = ArrayList<String>()
            db.query("bookmarks", arrayOf("url"), null, null, null, null, null).use { c ->
                while (c.moveToNext()) bmUrls.add(c.getString(0))
            }
            for (u in bmUrls) {
                if (SyncIds.isAllowedSyncUrl(u)) {
                    val cv = ContentValues().apply { put("sync_id", SyncIds.bookmarkSyncId(vaultId, u)) }
                    db.update("bookmarks", cv, "url = ?", arrayOf(u))
                }
            }
            val scRows = ArrayList<Pair<String, String>>()
            db.query("shortcuts", arrayOf("id", "url"), null, null, null, null, null).use { c ->
                while (c.moveToNext()) scRows.add(c.getString(0) to c.getString(1))
            }
            for ((id, u) in scRows) {
                if (SyncIds.isAllowedSyncUrl(u)) {
                    val cv = ContentValues().apply { put("sync_id", SyncIds.shortcutSyncId(vaultId, u)) }
                    db.update("shortcuts", cv, "id = ?", arrayOf(id))
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun createBookmarkFolder(name: String, parentId: String? = null): String {
        val id = "fld_" + UUID.randomUUID().toString()
        val cv = ContentValues().apply {
            put("id", id)
            put("name", name.trim())
            if (parentId != null) put("parent_id", parentId) else putNull("parent_id")
            put("order_key", FractionalOrderKey.initial(0))
            put("hlc", nextHlc())
            put("deleted", 0)
        }
        writableDatabase.insertWithOnConflict("bookmark_folders", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        onLocalChange?.invoke()
        return id
    }

    fun renameBookmarkFolder(folderId: String, newName: String) {
        val clean = newName.trim()
        if (clean.isEmpty()) return
        val hlc = nextHlc()
        val db = writableDatabase
        db.beginTransaction()
        try {
            val cv = ContentValues().apply {
                put("name", clean)
                put("hlc", hlc)
            }
            db.update("bookmark_folders", cv, "id = ? AND deleted = 0", arrayOf(folderId))
            val bcv = ContentValues().apply { put("folder", clean) }
            db.update("bookmarks", bcv, "folder_id = ? AND deleted = 0", arrayOf(folderId))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        onLocalChange?.invoke()
    }

    fun moveBookmarkFolder(folderId: String, newParentId: String?) {
        val cv = ContentValues().apply {
            if (newParentId != null) put("parent_id", newParentId) else putNull("parent_id")
            put("hlc", nextHlc())
        }
        writableDatabase.update("bookmark_folders", cv, "id = ? AND deleted = 0", arrayOf(folderId))
        onLocalChange?.invoke()
    }

    fun deleteBookmarkFolder(folderId: String) {
        val db = writableDatabase
        val hlc = nextHlc()
        db.beginTransaction()
        try {
            var parentId: String? = null
            db.query("bookmark_folders", arrayOf("parent_id"), "id = ?", arrayOf(folderId), null, null, null, "1").use { c ->
                if (c.moveToFirst() && !c.isNull(0)) parentId = c.getString(0)
            }
            val childCv = ContentValues().apply {
                if (parentId != null) put("parent_id", parentId) else putNull("parent_id")
                put("hlc", hlc)
            }
            db.update("bookmark_folders", childCv, "parent_id = ?", arrayOf(folderId))
            val bmCv = ContentValues().apply {
                if (parentId != null) put("folder_id", parentId) else putNull("folder_id")
                put("hlc", hlc)
            }
            db.update("bookmarks", bmCv, "folder_id = ?", arrayOf(folderId))
            db.delete("bookmark_folders", "id = ?", arrayOf(folderId))
            recordTombstone(db, "folder", folderId, hlc)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        onLocalChange?.invoke()
    }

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
            val fid = SyncIds.folderSyncIdFromPath("local", "root/$name")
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

    private fun ensureFolderPathLocked(db: SQLiteDatabase, folderPath: String, hlc: String): String? {
        val segments = folderPath.split('/').map { it.trim() }.filter { it.isNotEmpty() }
        if (segments.isEmpty()) return null
        var parentId: String? = null
        for (seg in segments) {
            val existingId = if (parentId == null) {
                db.rawQuery(
                    "SELECT id FROM bookmark_folders WHERE name = ? AND parent_id IS NULL AND deleted = 0 LIMIT 1",
                    arrayOf(seg),
                ).use { if (it.moveToFirst()) it.getString(0) else null }
            } else {
                db.rawQuery(
                    "SELECT id FROM bookmark_folders WHERE name = ? AND parent_id = ? AND deleted = 0 LIMIT 1",
                    arrayOf(seg, parentId),
                ).use { if (it.moveToFirst()) it.getString(0) else null }
            }
            if (existingId != null) {
                parentId = existingId
            } else {
                val id = "fld_${UUID.randomUUID().toString().replace("-", "")}"
                val cv = ContentValues().apply {
                    put("id", id)
                    put("name", seg)
                    if (parentId != null) put("parent_id", parentId) else putNull("parent_id")
                    put("order_key", FractionalOrderKey.initial(0))
                    put("hlc", hlc)
                    put("deleted", 0)
                }
                db.insert("bookmark_folders", null, cv)
                clearTombstone(db, "folder", id)
                parentId = id
            }
        }
        return parentId
    }

    fun addBookmark(url: String, title: String, folder: String = "") {
        if (url.isBlank() || url == "about:blank") return
        val cleanFolder = folder.trim()
        val hlc = nextHlc()
        val vid = syncVaultId
        val syncId = if (vid != null) SyncIds.bookmarkSyncId(vid, url) else ""
        val db = writableDatabase
        db.beginTransaction()
        try {
            val folderId = ensureFolderPathLocked(db, cleanFolder, hlc)
            val cv = ContentValues().apply {
                put("url", url)
                put("title", title.ifBlank { url })
                put("created_at", System.currentTimeMillis())
                put("folder", cleanFolder)
                if (folderId != null) put("folder_id", folderId) else putNull("folder_id")
                if (syncId.isNotEmpty()) put("sync_id", syncId)
                put("hlc", hlc)
                put("deleted", 0)
            }
            db.insertWithOnConflict("bookmarks", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
            if (syncId.isNotEmpty()) clearTombstone(db, "bookmark", syncId)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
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
        val cleanFolder = folder.trim()
        val hlc = nextHlc()
        val db = writableDatabase
        db.beginTransaction()
        try {
            val folderId = ensureFolderPathLocked(db, cleanFolder, hlc)
            val cv = ContentValues().apply {
                put("folder", cleanFolder)
                if (folderId != null) put("folder_id", folderId) else putNull("folder_id")
                put("hlc", hlc)
            }
            db.update("bookmarks", cv, "url = ? AND deleted = 0", arrayOf(url))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        onLocalChange?.invoke()
    }

    fun removeBookmark(url: String) {
        val db = writableDatabase
        val hlc = nextHlc()
        val vid = syncVaultId
        db.beginTransaction()
        try {
            db.delete("bookmarks", "url = ?", arrayOf(url))
            if (syncEnabled && !vid.isNullOrBlank() && SyncIds.isAllowedSyncUrl(url)) {
                recordTombstone(db, "bookmark", SyncIds.bookmarkSyncId(vid, url), hlc)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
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
        val db = writableDatabase
        db.execSQL(
            "INSERT INTO history (url, title, visited_at, visit_count, hlc, deleted) VALUES (?, ?, ?, 1, ?, 0) " +
                "ON CONFLICT(url) DO UPDATE SET title = excluded.title, " +
                "visited_at = excluded.visited_at, visit_count = CASE WHEN history.deleted = 1 THEN 1 ELSE visit_count + 1 END, " +
                "hlc = excluded.hlc, deleted = 0",
            arrayOf<Any>(url, title.ifBlank { url }, now, hlc),
        )
        val vid = syncVaultId
        if (syncEnabled && !vid.isNullOrBlank() && SyncIds.isAllowedSyncUrl(url)) {
            clearTombstone(db, "history", SyncIds.historySyncId(vid, url))
        }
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
        val db = writableDatabase
        val hlc = nextHlc()
        val vid = syncVaultId
        db.beginTransaction()
        try {
            db.delete("history", "url = ?", arrayOf(url))
            if (syncEnabled && !vid.isNullOrBlank() && SyncIds.isAllowedSyncUrl(url)) {
                recordTombstone(db, "history", SyncIds.historySyncId(vid, url), hlc)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        onLocalChange?.invoke()
    }

    fun clearHistorySince(cutoffEpochMs: Long) {
        val hlc = nextHlc()
        val db = writableDatabase
        val vid = syncVaultId
        db.beginTransaction()
        try {
            if (syncEnabled && !vid.isNullOrBlank()) {
                val urls = ArrayList<String>()
                db.query("history", arrayOf("url"), "visited_at >= ?", arrayOf(cutoffEpochMs.toString()), null, null, null).use { c ->
                    while (c.moveToNext()) urls.add(c.getString(0))
                }
                for (u in urls) {
                    if (SyncIds.isAllowedSyncUrl(u)) {
                        recordTombstone(db, "history", SyncIds.historySyncId(vid, u), hlc)
                    }
                }
                if (cutoffEpochMs <= 0L) {
                    val clr = ContentValues().apply {
                        put("id", UUID.randomUUID().toString())
                        put("cleared_before_ms", System.currentTimeMillis())
                        put("hlc", hlc)
                    }
                    db.insertWithOnConflict("history_clears", null, clr, SQLiteDatabase.CONFLICT_REPLACE)
                }
            }
            db.delete("history", "visited_at >= ?", arrayOf(cutoffEpochMs.toString()))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        onLocalChange?.invoke()
    }

    fun clearHistory() {
        val hlc = nextHlc()
        val db = writableDatabase
        val vid = syncVaultId
        db.beginTransaction()
        try {
            if (syncEnabled && !vid.isNullOrBlank()) {
                val clr = ContentValues().apply {
                    put("id", UUID.randomUUID().toString())
                    put("cleared_before_ms", System.currentTimeMillis())
                    put("hlc", hlc)
                }
                db.insertWithOnConflict("history_clears", null, clr, SQLiteDatabase.CONFLICT_REPLACE)
            }
            db.delete("history", null, null)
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
        val db = writableDatabase
        val hlc = nextHlc()
        val vid = syncVaultId
        db.beginTransaction()
        try {
            if (syncEnabled && !vid.isNullOrBlank()) {
                db.query("shortcuts", arrayOf("url"), "id = ?", arrayOf(id), null, null, null, "1").use { c ->
                    if (c.moveToFirst()) {
                        val url = c.getString(0)
                        if (SyncIds.isAllowedSyncUrl(url)) {
                            recordTombstone(db, "shortcut", SyncIds.shortcutSyncId(vid, url), hlc)
                        }
                    }
                }
            }
            db.delete("shortcuts", "id = ?", arrayOf(id))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        onLocalChange?.invoke()
    }

    fun removeShortcutByUrl(url: String) {
        val db = writableDatabase
        val hlc = nextHlc()
        val vid = syncVaultId
        db.beginTransaction()
        try {
            db.delete("shortcuts", "url = ?", arrayOf(url))
            if (syncEnabled && !vid.isNullOrBlank() && SyncIds.isAllowedSyncUrl(url)) {
                recordTombstone(db, "shortcut", SyncIds.shortcutSyncId(vid, url), hlc)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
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
        val vid = syncVaultId
        var removed = 0
        val db = writableDatabase
        db.beginTransaction()
        try {
            for (url in urls) {
                if (com.etched.browser.engineapi.isSearchResultUrl(url)) {
                    db.delete("history", "url = ?", arrayOf(url))
                    if (syncEnabled && !vid.isNullOrBlank() && SyncIds.isAllowedSyncUrl(url)) {
                        recordTombstone(db, "history", SyncIds.historySyncId(vid, url), hlc)
                    }
                    removed++
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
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
            PlacesSchema.ACTIVE_FILTER, null, null, null, "order_key ASC",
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
                        deleted = false,
                    ),
                )
            }
        }
        readableDatabase.query(
            "sync_tombstones",
            arrayOf("sync_id", "hlc"),
            "kind = 'folder'", null, null, null, null,
        ).use { c ->
            while (c.moveToNext()) {
                val ts = HlcTimestamp.parse(c.getString(1)) ?: fallbackHlc
                out.add(SyncBookmarkFolder(id = c.getString(0), name = "", updatedAt = ts, deleted = true))
            }
        }
        return out
    }

    fun listBookmarksForSync(vaultId: String, fallbackHlc: HlcTimestamp): List<SyncBookmark> {
        val out = ArrayList<SyncBookmark>()
        readableDatabase.query(
            "bookmarks",
            arrayOf("url", "title", "created_at", "folder", "sync_id", "folder_id", "order_key", "hlc"),
            PlacesSchema.ACTIVE_FILTER, null, null, null, "order_key ASC, created_at ASC",
        ).use { c ->
            while (c.moveToNext()) {
                val url = c.getString(0)
                if (!SyncIds.isAllowedSyncUrl(url)) continue
                val folderName = c.getString(3)?.trim().orEmpty()
                val syncId = SyncIds.bookmarkSyncId(vaultId, url)
                val folderId = (if (c.isNull(5)) null else c.getString(5))
                    ?.takeIf { it.isNotBlank() }
                    ?: folderName.takeIf { it.isNotEmpty() }?.let { SyncIds.folderSyncIdFromPath(vaultId, "root/$it") }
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
                        deleted = false,
                    ),
                )
            }
        }
        readableDatabase.query(
            "sync_tombstones",
            arrayOf("sync_id", "hlc"),
            "kind = 'bookmark'", null, null, null, null,
        ).use { c ->
            while (c.moveToNext()) {
                val ts = HlcTimestamp.parse(c.getString(1)) ?: fallbackHlc
                out.add(SyncBookmark(id = c.getString(0), url = "", title = "", updatedAt = ts, deleted = true))
            }
        }
        return out
    }

    fun listShortcutsForSync(vaultId: String, fallbackHlc: HlcTimestamp): List<SyncShortcut> {
        val out = ArrayList<SyncShortcut>()
        readableDatabase.query(
            "shortcuts",
            arrayOf("id", "title", "url", "color", "position", "created_at", "order_key", "hlc"),
            PlacesSchema.ACTIVE_FILTER, null, null, null, "position ASC, created_at ASC",
        ).use { c ->
            while (c.moveToNext()) {
                val url = c.getString(2)
                if (!SyncIds.isAllowedSyncUrl(url)) continue
                val syncId = SyncIds.shortcutSyncId(vaultId, url)
                val ts = HlcTimestamp.parse(c.getString(7)) ?: fallbackHlc
                out.add(
                    SyncShortcut(
                        id = syncId,
                        url = url,
                        title = c.getString(1),
                        colorArgb = if (c.isNull(3)) null else c.getInt(3),
                        orderKey = c.getString(6).ifBlank { FractionalOrderKey.initial(c.getInt(4)) },
                        createdAtMs = c.getLong(5),
                        updatedAt = ts,
                        deleted = false,
                    ),
                )
            }
        }
        readableDatabase.query(
            "sync_tombstones",
            arrayOf("sync_id", "hlc"),
            "kind = 'shortcut'", null, null, null, null,
        ).use { c ->
            while (c.moveToNext()) {
                val ts = HlcTimestamp.parse(c.getString(1)) ?: fallbackHlc
                out.add(SyncShortcut(id = c.getString(0), url = "", title = "", updatedAt = ts, deleted = true))
            }
        }
        return out
    }

    fun listHistoryForSync(vaultId: String, fallbackHlc: HlcTimestamp): List<SyncHistoryEntry> {
        val out = ArrayList<SyncHistoryEntry>()
        readableDatabase.query(
            "history",
            arrayOf("url", "title", "visited_at", "visit_count", "hlc"),
            PlacesSchema.ACTIVE_FILTER, null, null, null, "visited_at DESC",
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
                        deleted = false,
                        syncId = SyncIds.historySyncId(vaultId, url),
                    ),
                )
            }
        }
        readableDatabase.query(
            "sync_tombstones",
            arrayOf("sync_id", "hlc"),
            "kind = 'history'", null, null, null, null,
        ).use { c ->
            while (c.moveToNext()) {
                val ts = HlcTimestamp.parse(c.getString(1)) ?: fallbackHlc
                out.add(
                    SyncHistoryEntry(
                        url = "",
                        title = "",
                        visitedAtMs = 0L,
                        visitCount = 1,
                        updatedAt = ts,
                        deleted = true,
                        syncId = c.getString(0),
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
                    if (f.deleted) {
                        db.delete("bookmark_folders", "id = ?", arrayOf(f.id))
                        recordTombstone(db, "folder", f.id, f.updatedAt.encode())
                    } else {
                        clearTombstone(db, "folder", f.id)
                        val cv = ContentValues().apply {
                            put("id", f.id)
                            put("name", f.name)
                            if (f.parentId != null) put("parent_id", f.parentId) else putNull("parent_id")
                            put("order_key", f.orderKey)
                            put("hlc", f.updatedAt.encode())
                            put("deleted", 0)
                        }
                        db.insertWithOnConflict("bookmark_folders", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
                    }
                }
                if (bookmarks != null) {
                    for (bm in bookmarks) {
                        if (bm.deleted) {
                            db.delete("bookmarks", "sync_id = ?", arrayOf(bm.id))
                            recordTombstone(db, "bookmark", bm.id, bm.updatedAt.encode())
                        } else {
                            clearTombstone(db, "bookmark", bm.id)
                            val folderName = bm.folderId?.let { startId ->
                                val parts = ArrayList<String>()
                                val seen = HashSet<String>()
                                var curId: String? = startId
                                while (curId != null && seen.add(curId)) {
                                    val f = folderNames[curId]?.takeIf { !it.deleted } ?: break
                                    parts.add(f.name)
                                    curId = f.parentId
                                }
                                parts.asReversed().joinToString("/")
                            }.orEmpty()
                            val cv = ContentValues().apply {
                                put("url", bm.url)
                                put("title", bm.title.ifBlank { bm.url })
                                put("created_at", if (bm.createdAtMs > 0L) bm.createdAtMs else System.currentTimeMillis())
                                put("folder", folderName)
                                put("sync_id", bm.id)
                                if (bm.folderId != null) put("folder_id", bm.folderId) else putNull("folder_id")
                                put("order_key", bm.orderKey)
                                put("hlc", bm.updatedAt.encode())
                                put("deleted", 0)
                            }
                            db.insertWithOnConflict("bookmarks", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
                        }
                    }
                }
            }
            if (shortcuts != null) {
                shortcuts.forEachIndexed { idx, sc ->
                    if (sc.deleted) {
                        db.delete("shortcuts", "sync_id = ? OR id = ?", arrayOf(sc.id, sc.id))
                        recordTombstone(db, "shortcut", sc.id, sc.updatedAt.encode())
                    } else {
                        clearTombstone(db, "shortcut", sc.id)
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
                            put("deleted", 0)
                        }
                        db.insertWithOnConflict("shortcuts", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
                    }
                }
            }
            if (history != null) {
                val vid = syncVaultId
                for (h in history) {
                    if (h.deleted) {
                        val tid = h.syncId.ifBlank {
                            if (!vid.isNullOrBlank() && SyncIds.isAllowedSyncUrl(h.url)) SyncIds.historySyncId(vid, h.url) else ""
                        }
                        if (h.url.isNotBlank()) {
                            db.delete("history", "url = ?", arrayOf(h.url))
                        }
                        if (!vid.isNullOrBlank()) {
                            val matchingUrls = ArrayList<String>()
                            db.query("history", arrayOf("url"), null, null, null, null, null).use { c ->
                                while (c.moveToNext()) {
                                    val u = c.getString(0)
                                    if (SyncIds.historySyncId(vid, u) == tid) matchingUrls.add(u)
                                }
                            }
                            matchingUrls.forEach { db.delete("history", "url = ?", arrayOf(it)) }
                        }
                        if (tid.isNotEmpty()) recordTombstone(db, "history", tid, h.updatedAt.encode())
                    } else {
                        val tid = h.syncId.ifBlank {
                            if (!vid.isNullOrBlank()) SyncIds.historySyncId(vid, h.url) else ""
                        }
                        if (tid.isNotEmpty()) clearTombstone(db, "history", tid)
                        val cv = ContentValues().apply {
                            put("url", h.url)
                            put("title", h.title.ifBlank { h.url })
                            put("visited_at", h.visitedAtMs)
                            put("visit_count", h.visitCount.coerceAtLeast(1))
                            put("hlc", h.updatedAt.encode())
                            put("deleted", 0)
                        }
                        db.insertWithOnConflict("history", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
                    }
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
        db.delete(
            "sync_tombstones",
            "hlc != '' AND CAST(substr(hlc, 1, instr(hlc, ':') - 1) AS INTEGER) < ?",
            arrayOf(cutoffStr),
        )
    }
}
