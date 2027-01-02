// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.etched.browser.browser.sync.BackupBookmark
import com.etched.browser.browser.sync.BackupBookmarkFolder
import com.etched.browser.browser.sync.BackupHistoryClear
import com.etched.browser.browser.sync.BackupHistoryEntry
import com.etched.browser.browser.sync.BackupPlacesApplyCounts
import com.etched.browser.browser.sync.BackupPlacesData
import com.etched.browser.browser.sync.BackupShortcut
import com.etched.browser.browser.sync.FractionalOrderKey
import com.etched.browser.browser.sync.RestoreMode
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

internal fun wouldCreateFolderCycle(
    folderId: String,
    newParentId: String?,
    parentLookup: (String) -> String?,
): Boolean {
    if (newParentId == null) return false
    if (newParentId == folderId) return true
    val seen = HashSet<String>()
    var cur: String? = newParentId
    while (cur != null && seen.add(cur)) {
        if (cur == folderId) return true
        cur = parentLookup(cur)
    }
    return false
}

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

    private fun notifyDefaultProfileChanged(profileId: String) {
        if (profileId == PlacesSchema.DEFAULT_PROFILE_ID) onLocalChange?.invoke()
    }

    // --- Profile CRUD ---

    fun listProfiles(): List<com.etched.browser.engineapi.ProfileInfo> {
        val out = ArrayList<com.etched.browser.engineapi.ProfileInfo>()
        readableDatabase.query(
            "profiles",
            arrayOf("id", "name", "context_id", "color_index", "icon", "emoji", "is_default", "created_at", "locked"),
            null, null, null, null, "is_default DESC, created_at ASC",
        ).use { c ->
            while (c.moveToNext()) {
                out.add(
                    com.etched.browser.engineapi.ProfileInfo(
                        id = c.getString(0),
                        name = c.getString(1),
                        contextId = c.getString(2),
                        colorIndex = c.getInt(3),
                        icon = c.getString(4),
                        emoji = c.getString(5).orEmpty(),
                        isDefault = c.getInt(6) == 1,
                        createdAtMs = c.getLong(7),
                        locked = c.getInt(8) == 1,
                    ),
                )
            }
        }
        return out.ifEmpty {
            listOf(
                com.etched.browser.engineapi.ProfileInfo(
                    id = PlacesSchema.DEFAULT_PROFILE_ID,
                    name = "Default",
                    contextId = PlacesSchema.DEFAULT_PROFILE_ID,
                    isDefault = true,
                ),
            )
        }
    }

    fun getProfile(profileId: String): com.etched.browser.engineapi.ProfileInfo? =
        listProfiles().firstOrNull { it.id == profileId }

    fun createProfile(
        name: String,
        colorIndex: Int = 1,
        icon: String = "user",
        emoji: String = "",
    ): com.etched.browser.engineapi.ProfileInfo {
        val cleanName = name.trim().take(32).ifBlank { "Profile" }
        val cleanIcon = icon.trim().take(24).ifBlank { "user" }
        val cleanEmoji = com.etched.browser.engineapi.ProfileIdentityValidator.sanitizeEmoji(emoji)
        val id = "prof_" + UUID.randomUUID().toString().take(12)
        val contextId = id
        val now = System.currentTimeMillis()
        val cv = ContentValues().apply {
            put("id", id)
            put("name", cleanName)
            put("context_id", contextId)
            put("color_index", colorIndex.coerceIn(0, 12))
            put("icon", cleanIcon)
            put("emoji", cleanEmoji)
            put("is_default", 0)
            put("created_at", now)
        }
        writableDatabase.insertOrThrow("profiles", null, cv)
        return com.etched.browser.engineapi.ProfileInfo(
            id = id,
            name = cleanName,
            contextId = contextId,
            colorIndex = colorIndex.coerceIn(0, 12),
            icon = cleanIcon,
            emoji = cleanEmoji,
            isDefault = false,
            createdAtMs = now,
        )
    }

    fun updateProfile(
        profileId: String,
        name: String,
        colorIndex: Int,
        icon: String? = null,
        emoji: String? = null,
    ) {
        val cleanName = name.trim().take(32)
        if (cleanName.isEmpty()) return
        val cv = ContentValues().apply {
            put("name", cleanName)
            put("color_index", colorIndex.coerceIn(0, 12))
            if (icon != null) put("icon", icon.trim().take(24))
            if (emoji != null) {
                put("emoji", com.etched.browser.engineapi.ProfileIdentityValidator.sanitizeEmoji(emoji))
            }
        }
        writableDatabase.update("profiles", cv, "id = ?", arrayOf(profileId))
    }

    fun setProfileLocked(profileId: String, locked: Boolean) {
        val cv = ContentValues().apply {
            put("locked", if (locked) 1 else 0)
        }
        writableDatabase.update("profiles", cv, "id = ?", arrayOf(profileId))
    }

    /** Inserts or updates a profile preserving its original id, contextId, and existing lock state during restore. */
    fun upsertRestoredProfile(profile: com.etched.browser.engineapi.ProfileInfo) {
        val cleanId = profile.id.trim().take(64).ifBlank { return }
        val cleanCtx = profile.contextId.trim().take(96).ifBlank { cleanId }
        val cleanName = profile.name.trim().take(32).ifBlank { "Profile" }
        val cleanIcon = profile.icon.trim().take(24).ifBlank { "user" }
        val cleanEmoji = com.etched.browser.engineapi.ProfileIdentityValidator.sanitizeEmoji(profile.emoji)
        val db = writableDatabase
        val existingLocked = db.rawQuery(
            "SELECT locked FROM profiles WHERE id = ? LIMIT 1",
            arrayOf(cleanId),
        ).use { c -> c.moveToFirst() && c.getInt(0) == 1 }
        val keepLocked = existingLocked || profile.locked
        val cv = ContentValues().apply {
            put("id", cleanId)
            put("name", cleanName)
            put("context_id", cleanCtx)
            put("color_index", profile.colorIndex.coerceIn(0, 12))
            put("icon", cleanIcon)
            put("emoji", cleanEmoji)
            put("is_default", if (cleanId == PlacesSchema.DEFAULT_PROFILE_ID || profile.isDefault) 1 else 0)
            put("created_at", profile.createdAtMs.coerceAtLeast(0L))
            put("locked", if (keepLocked) 1 else 0)
        }
        db.insertWithOnConflict("profiles", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    /** Deletes a non-default profile and ALL its local rows (bookmarks, history, shortcuts, folders, web apps). */
    fun deleteProfileData(profileId: String): Boolean {
        if (profileId == PlacesSchema.DEFAULT_PROFILE_ID) return false
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("bookmarks", "profile_id = ?", arrayOf(profileId))
            db.delete("history", "profile_id = ?", arrayOf(profileId))
            db.delete("shortcuts", "profile_id = ?", arrayOf(profileId))
            db.delete("bookmark_folders", "profile_id = ?", arrayOf(profileId))
            db.delete("web_apps", "profile_id = ?", arrayOf(profileId))
            val removed = db.delete("profiles", "id = ? AND is_default = 0", arrayOf(profileId))
            db.setTransactionSuccessful()
            return removed > 0
        } finally {
            db.endTransaction()
        }
    }

    // --- Local-only Installable Web Apps CRUD (never synced) ---

    fun listWebAppsForProfile(profileId: String): List<com.etched.browser.engineapi.WebAppRecord> =
        queryWebApps("profile_id = ?", arrayOf(profileId))

    fun listAllWebApps(): List<com.etched.browser.engineapi.WebAppRecord> =
        queryWebApps(null, null)

    fun getWebAppById(id: String): com.etched.browser.engineapi.WebAppRecord? =
        queryWebApps("id = ?", arrayOf(id)).firstOrNull()

    fun findWebAppByStartUrl(profileId: String, startUrl: String): com.etched.browser.engineapi.WebAppRecord? =
        queryWebApps("profile_id = ? AND start_url = ?", arrayOf(profileId, startUrl)).firstOrNull()

    fun insertWebApp(record: com.etched.browser.engineapi.WebAppRecord) {
        val cv = ContentValues().apply {
            put("id", record.id)
            put("profile_id", record.profileId)
            put("name", record.name.take(WebAppManifestValidator.MAX_NAME_CHARS))
            put("short_name", record.shortName.take(WebAppManifestValidator.MAX_NAME_CHARS))
            put("start_url", record.startUrl)
            put("scope", record.scope)
            put("origin", record.origin)
            put("display", record.display.raw)
            put("orientation", record.orientation.raw)
            if (record.themeColorArgb != null) put("theme_color", record.themeColorArgb) else putNull("theme_color")
            if (record.backgroundColorArgb != null) put("background_color", record.backgroundColorArgb) else putNull("background_color")
            put("icon_path", record.iconPath)
            put("created_at", record.createdAtMs)
            put("last_launched_at", record.lastLaunchedAtMs)
            put("is_site_shortcut", if (record.isSiteShortcut) 1 else 0)
            put("allowed_domains", record.allowedDomains.joinToString("\n"))
            put("allow_subdomains", if (record.allowSubdomains) 1 else 0)
        }
        writableDatabase.insertWithOnConflict("web_apps", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun updateWebAppSettings(
        id: String,
        name: String,
        allowedDomains: List<String>,
        allowSubdomains: Boolean,
    ) {
        val cleanName = name.trim().take(WebAppManifestValidator.MAX_NAME_CHARS)
        if (cleanName.isEmpty()) return
        val cv = ContentValues().apply {
            put("name", cleanName)
            put("short_name", cleanName.take(24))
            put("allowed_domains", allowedDomains.joinToString("\n"))
            put("allow_subdomains", if (allowSubdomains) 1 else 0)
        }
        writableDatabase.update("web_apps", cv, "id = ?", arrayOf(id))
    }

    fun touchWebAppLaunched(id: String, nowMs: Long = System.currentTimeMillis()) {
        val cv = ContentValues().apply { put("last_launched_at", nowMs) }
        writableDatabase.update("web_apps", cv, "id = ?", arrayOf(id))
    }

    fun deleteWebApp(id: String): Boolean =
        writableDatabase.delete("web_apps", "id = ?", arrayOf(id)) > 0

    private fun queryWebApps(
        selection: String?,
        selectionArgs: Array<String>?,
    ): List<com.etched.browser.engineapi.WebAppRecord> {
        val out = ArrayList<com.etched.browser.engineapi.WebAppRecord>()
        readableDatabase.query(
            "web_apps",
            arrayOf(
                "id", "profile_id", "name", "short_name", "start_url", "scope", "origin",
                "display", "orientation", "theme_color", "background_color", "icon_path",
                "created_at", "last_launched_at", "is_site_shortcut", "allowed_domains", "allow_subdomains",
            ),
            selection, selectionArgs, null, null, "last_launched_at DESC, created_at DESC",
        ).use { c ->
            while (c.moveToNext()) {
                val domainsRaw = c.getString(15).orEmpty()
                val domains = domainsRaw.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
                out.add(
                    com.etched.browser.engineapi.WebAppRecord(
                        id = c.getString(0),
                        profileId = c.getString(1),
                        name = c.getString(2),
                        shortName = c.getString(3),
                        startUrl = c.getString(4),
                        scope = c.getString(5),
                        origin = c.getString(6),
                        display = com.etched.browser.engineapi.WebAppDisplayMode.fromRaw(c.getString(7)),
                        orientation = com.etched.browser.engineapi.WebAppOrientation.fromRaw(c.getString(8)),
                        themeColorArgb = if (c.isNull(9)) null else c.getInt(9),
                        backgroundColorArgb = if (c.isNull(10)) null else c.getInt(10),
                        iconPath = c.getString(11).orEmpty(),
                        createdAtMs = c.getLong(12),
                        lastLaunchedAtMs = c.getLong(13),
                        isSiteShortcut = c.getInt(14) != 0,
                        allowedDomains = domains,
                        allowSubdomains = c.getInt(16) != 0,
                    ),
                )
            }
        }
        return out
    }

    private fun nextHlc(): String =
        hlcProvider?.invoke() ?: HlcTimestamp(System.currentTimeMillis(), 0, "local").encode()

    private fun recordTombstone(db: SQLiteDatabase, profileId: String, kind: String, syncId: String, hlc: String) {
        if (profileId != PlacesSchema.DEFAULT_PROFILE_ID || !syncEnabled || syncVaultId.isNullOrBlank() || syncId.isBlank()) return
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
            db.query("bookmarks", arrayOf("url"), "profile_id = 'default'", null, null, null, null).use { c ->
                while (c.moveToNext()) bmUrls.add(c.getString(0))
            }
            for (u in bmUrls) {
                if (SyncIds.isAllowedSyncUrl(u)) {
                    val cv = ContentValues().apply { put("sync_id", SyncIds.bookmarkSyncId(vaultId, u)) }
                    db.update("bookmarks", cv, "profile_id = 'default' AND url = ?", arrayOf(u))
                }
            }
            val scRows = ArrayList<Pair<String, String>>()
            db.query("shortcuts", arrayOf("id", "url"), "profile_id = 'default'", null, null, null, null).use { c ->
                while (c.moveToNext()) scRows.add(c.getString(0) to c.getString(1))
            }
            for ((id, u) in scRows) {
                if (SyncIds.isAllowedSyncUrl(u)) {
                    val cv = ContentValues().apply { put("sync_id", SyncIds.shortcutSyncId(vaultId, u)) }
                    db.update("shortcuts", cv, "profile_id = 'default' AND id = ?", arrayOf(id))
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun createBookmarkFolder(profileId: String, name: String, parentId: String? = null): String {
        val id = "fld_" + UUID.randomUUID().toString()
        val cv = ContentValues().apply {
            put("id", id)
            put("profile_id", profileId)
            put("name", name.trim())
            if (parentId != null) put("parent_id", parentId) else putNull("parent_id")
            put("order_key", FractionalOrderKey.initial(0))
            put("hlc", nextHlc())
            put("deleted", 0)
        }
        writableDatabase.insertWithOnConflict("bookmark_folders", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        notifyDefaultProfileChanged(profileId)
        return id
    }

    fun renameBookmarkFolder(profileId: String, folderId: String, newName: String) {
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
            db.update("bookmark_folders", cv, "profile_id = ? AND id = ? AND deleted = 0", arrayOf(profileId, folderId))
            val bcv = ContentValues().apply { put("folder", clean) }
            db.update("bookmarks", bcv, "profile_id = ? AND folder_id = ? AND deleted = 0", arrayOf(profileId, folderId))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        notifyDefaultProfileChanged(profileId)
    }

    fun moveBookmarkFolder(profileId: String, folderId: String, newParentId: String?) {
        if (newParentId == folderId) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            if (newParentId != null) {
                val targetExists = db.rawQuery(
                    "SELECT 1 FROM bookmark_folders WHERE profile_id = ? AND id = ? AND deleted = 0 LIMIT 1",
                    arrayOf(profileId, newParentId),
                ).use { it.moveToFirst() }
                if (!targetExists) return
                val createsCycle = wouldCreateFolderCycle(folderId, newParentId) { curId ->
                    db.rawQuery(
                        "SELECT parent_id FROM bookmark_folders WHERE profile_id = ? AND id = ? AND deleted = 0 LIMIT 1",
                        arrayOf(profileId, curId),
                    ).use { c -> if (c.moveToFirst() && !c.isNull(0)) c.getString(0) else null }
                }
                if (createsCycle) return
            }
            val cv = ContentValues().apply {
                if (newParentId != null) put("parent_id", newParentId) else putNull("parent_id")
                put("hlc", nextHlc())
            }
            db.update("bookmark_folders", cv, "profile_id = ? AND id = ? AND deleted = 0", arrayOf(profileId, folderId))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        notifyDefaultProfileChanged(profileId)
    }

    fun deleteBookmarkFolder(profileId: String, folderId: String) {
        val db = writableDatabase
        val hlc = nextHlc()
        db.beginTransaction()
        try {
            var parentId: String? = null
            db.query("bookmark_folders", arrayOf("parent_id"), "profile_id = ? AND id = ?", arrayOf(profileId, folderId), null, null, null, "1").use { c ->
                if (c.moveToFirst() && !c.isNull(0)) parentId = c.getString(0)
            }
            val childCv = ContentValues().apply {
                if (parentId != null) put("parent_id", parentId) else putNull("parent_id")
                put("hlc", hlc)
            }
            db.update("bookmark_folders", childCv, "profile_id = ? AND parent_id = ?", arrayOf(profileId, folderId))
            val bmCv = ContentValues().apply {
                if (parentId != null) put("folder_id", parentId) else putNull("folder_id")
                put("hlc", hlc)
            }
            db.update("bookmarks", bmCv, "profile_id = ? AND folder_id = ?", arrayOf(profileId, folderId))
            db.delete("bookmark_folders", "profile_id = ? AND id = ?", arrayOf(profileId, folderId))
            recordTombstone(db, profileId, "folder", folderId, hlc)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        notifyDefaultProfileChanged(profileId)
    }

    override fun onCreate(db: SQLiteDatabase) {
        PlacesSchema.V10_CREATE_STATEMENTS.forEach { db.execSQL(it) }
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
        if (oldVersion < 6) {
            db.beginTransaction()
            try {
                PlacesSchema.V6_MIGRATION_DDL.forEach { db.execSQL(it) }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }
        if (oldVersion < 7) {
            PlacesSchema.V7_MIGRATION_DDL.forEach { db.execSQL(it) }
        }
        if (oldVersion < 8) {
            PlacesSchema.V8_MIGRATION_DDL.forEach { db.execSQL(it) }
        }
        if (oldVersion < 9) {
            PlacesSchema.V9_MIGRATION_DDL.forEach { db.execSQL(it) }
        }
        if (oldVersion < 10) {
            PlacesSchema.V10_MIGRATION_DDL.forEach { db.execSQL(it) }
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

    private fun ensureFolderPathLocked(db: SQLiteDatabase, profileId: String, folderPath: String, hlc: String): String? {
        val segments = folderPath.split('/').map { it.trim() }.filter { it.isNotEmpty() }
        if (segments.isEmpty()) return null
        var parentId: String? = null
        for (seg in segments) {
            val existingId = if (parentId == null) {
                db.rawQuery(
                    "SELECT id FROM bookmark_folders WHERE profile_id = ? AND name = ? AND parent_id IS NULL AND deleted = 0 LIMIT 1",
                    arrayOf(profileId, seg),
                ).use { if (it.moveToFirst()) it.getString(0) else null }
            } else {
                db.rawQuery(
                    "SELECT id FROM bookmark_folders WHERE profile_id = ? AND name = ? AND parent_id = ? AND deleted = 0 LIMIT 1",
                    arrayOf(profileId, seg, parentId),
                ).use { if (it.moveToFirst()) it.getString(0) else null }
            }
            if (existingId != null) {
                parentId = existingId
            } else {
                val id = "fld_${UUID.randomUUID().toString().replace("-", "")}"
                val cv = ContentValues().apply {
                    put("id", id)
                    put("profile_id", profileId)
                    put("name", seg)
                    if (parentId != null) put("parent_id", parentId) else putNull("parent_id")
                    put("order_key", FractionalOrderKey.initial(0))
                    put("hlc", hlc)
                    put("deleted", 0)
                }
                db.insert("bookmark_folders", null, cv)
                if (profileId == PlacesSchema.DEFAULT_PROFILE_ID) clearTombstone(db, "folder", id)
                parentId = id
            }
        }
        return parentId
    }

    fun addBookmark(profileId: String, url: String, title: String, folder: String = "") {
        if (url.isBlank() || url == "about:blank") return
        val cleanFolder = folder.trim()
        val hlc = nextHlc()
        val vid = syncVaultId
        val syncId = if (profileId == PlacesSchema.DEFAULT_PROFILE_ID && vid != null) SyncIds.bookmarkSyncId(vid, url) else ""
        val db = writableDatabase
        db.beginTransaction()
        try {
            val folderId = ensureFolderPathLocked(db, profileId, cleanFolder, hlc)
            val cv = ContentValues().apply {
                put("profile_id", profileId)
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
        notifyDefaultProfileChanged(profileId)
    }

    /** Bulk import; existing active URLs keep their entry (no duplicates). Returns rows added. */
    fun importBookmarks(profileId: String, items: List<BookmarkRecord>): Int {
        val db = writableDatabase
        val hlc = nextHlc()
        var added = 0
        db.beginTransaction()
        try {
            items.forEach { b ->
                if (b.url.isBlank()) return@forEach
                val existsActive = db.rawQuery(
                    "SELECT 1 FROM bookmarks WHERE profile_id = ? AND url = ? AND deleted = 0 LIMIT 1",
                    arrayOf(profileId, b.url),
                ).use { it.moveToFirst() }
                if (existsActive) return@forEach
                val cleanFolder = b.folder.trim()
                val folderId = ensureFolderPathLocked(db, profileId, cleanFolder, hlc)
                val cv = ContentValues().apply {
                    put("profile_id", profileId)
                    put("url", b.url)
                    put("title", b.title.ifBlank { b.url })
                    put("created_at", if (b.createdAtEpochMs > 0) b.createdAtEpochMs else System.currentTimeMillis())
                    put("folder", cleanFolder)
                    if (folderId != null) put("folder_id", folderId) else putNull("folder_id")
                    put("hlc", hlc)
                    put("deleted", 0)
                }
                if (db.insertWithOnConflict("bookmarks", null, cv, SQLiteDatabase.CONFLICT_REPLACE) != -1L) added++
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        if (added > 0) notifyDefaultProfileChanged(profileId)
        return added
    }

    fun setBookmarkFolder(profileId: String, url: String, folder: String) {
        val cleanFolder = folder.trim()
        val hlc = nextHlc()
        val db = writableDatabase
        db.beginTransaction()
        try {
            val folderId = ensureFolderPathLocked(db, profileId, cleanFolder, hlc)
            val cv = ContentValues().apply {
                put("folder", cleanFolder)
                if (folderId != null) put("folder_id", folderId) else putNull("folder_id")
                put("hlc", hlc)
            }
            db.update("bookmarks", cv, "profile_id = ? AND url = ? AND deleted = 0", arrayOf(profileId, url))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        notifyDefaultProfileChanged(profileId)
    }

    fun removeBookmark(profileId: String, url: String) {
        val db = writableDatabase
        val hlc = nextHlc()
        val vid = syncVaultId
        db.beginTransaction()
        try {
            db.delete("bookmarks", "profile_id = ? AND url = ?", arrayOf(profileId, url))
            if (profileId == PlacesSchema.DEFAULT_PROFILE_ID && syncEnabled && !vid.isNullOrBlank() && SyncIds.isAllowedSyncUrl(url)) {
                recordTombstone(db, profileId, "bookmark", SyncIds.bookmarkSyncId(vid, url), hlc)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        notifyDefaultProfileChanged(profileId)
    }

    fun updateBookmarkTitle(profileId: String, url: String, title: String) {
        val clean = title.trim()
        if (clean.isEmpty()) return
        val cv = ContentValues().apply {
            put("title", clean)
            put("hlc", nextHlc())
        }
        writableDatabase.update("bookmarks", cv, "profile_id = ? AND url = ? AND deleted = 0", arrayOf(profileId, url))
        notifyDefaultProfileChanged(profileId)
    }

    fun isBookmarked(profileId: String, url: String): Boolean {
        readableDatabase.rawQuery(
            "SELECT 1 FROM bookmarks WHERE profile_id = ? AND url = ? AND deleted = 0 LIMIT 1",
            arrayOf(profileId, url),
        ).use {
            return it.moveToFirst()
        }
    }

    fun listBookmarksForProfile(profileId: String): List<BookmarkRecord> {
        val out = ArrayList<BookmarkRecord>()
        readableDatabase.query(
            "bookmarks", arrayOf("url", "title", "created_at", "folder"),
            "profile_id = ? AND ${PlacesSchema.ACTIVE_FILTER}", arrayOf(profileId),
            null, null, "created_at DESC",
        ).use { c ->
            while (c.moveToNext()) {
                out.add(BookmarkRecord(c.getString(0), c.getString(1), c.getLong(2), c.getString(3) ?: ""))
            }
        }
        return out
    }

    fun recordVisit(profileId: String, url: String, title: String) {
        if (com.etched.browser.engineapi.UrlParser.isExcludedFromHistory(url)) return
        if (TranslationUrlPolicy.isWebProxyUrl(url)) return
        val now = System.currentTimeMillis()
        val hlc = nextHlc()
        val db = writableDatabase
        db.execSQL(
            "INSERT INTO history (profile_id, url, title, visited_at, visit_count, hlc, deleted) VALUES (?, ?, ?, ?, 1, ?, 0) " +
                "ON CONFLICT(profile_id, url) DO UPDATE SET title = excluded.title, " +
                "visited_at = excluded.visited_at, visit_count = CASE WHEN history.deleted = 1 THEN 1 ELSE visit_count + 1 END, " +
                "hlc = excluded.hlc, deleted = 0",
            arrayOf<Any>(profileId, url, title.ifBlank { url }, now, hlc),
        )
        val vid = syncVaultId
        if (profileId == PlacesSchema.DEFAULT_PROFILE_ID && syncEnabled && !vid.isNullOrBlank() && SyncIds.isAllowedSyncUrl(url)) {
            clearTombstone(db, "history", SyncIds.historySyncId(vid, url))
        }
        notifyDefaultProfileChanged(profileId)
    }

    fun listHistory(profileId: String, limit: Int = 2_000): List<HistoryRecord> {
        val out = ArrayList<HistoryRecord>()
        readableDatabase.query(
            "history", arrayOf("url", "title", "visited_at", "visit_count"),
            "profile_id = ? AND ${PlacesSchema.ACTIVE_FILTER}", arrayOf(profileId),
            null, null, "visited_at DESC", "$limit",
        ).use { c ->
            while (c.moveToNext()) {
                out.add(HistoryRecord(c.getString(0), c.getString(1), c.getLong(2), c.getInt(3)))
            }
        }
        return out
    }

    fun getHistoryEntry(profileId: String, url: String): HistoryRecord? {
        readableDatabase.query(
            "history", arrayOf("url", "title", "visited_at", "visit_count"),
            "profile_id = ? AND url = ? AND deleted = 0", arrayOf(profileId, url),
            null, null, null, "1",
        ).use { c ->
            return if (c.moveToFirst()) {
                HistoryRecord(c.getString(0), c.getString(1), c.getLong(2), c.getInt(3))
            } else null
        }
    }

    fun restoreHistory(profileId: String, record: HistoryRecord) {
        if (com.etched.browser.engineapi.UrlParser.isExcludedFromHistory(record.url)) return
        val cv = ContentValues().apply {
            put("profile_id", profileId)
            put("url", record.url)
            put("title", record.title.ifBlank { record.url })
            put("visited_at", record.visitedAtEpochMs)
            put("visit_count", record.visitCount.coerceAtLeast(1))
            put("hlc", nextHlc())
            put("deleted", 0)
        }
        writableDatabase.insertWithOnConflict("history", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        notifyDefaultProfileChanged(profileId)
    }

    fun deleteHistory(profileId: String, url: String) {
        val db = writableDatabase
        val hlc = nextHlc()
        val vid = syncVaultId
        db.beginTransaction()
        try {
            db.delete("history", "profile_id = ? AND url = ?", arrayOf(profileId, url))
            if (profileId == PlacesSchema.DEFAULT_PROFILE_ID && syncEnabled && !vid.isNullOrBlank() && SyncIds.isAllowedSyncUrl(url)) {
                recordTombstone(db, profileId, "history", SyncIds.historySyncId(vid, url), hlc)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        notifyDefaultProfileChanged(profileId)
    }

    fun clearHistorySince(profileId: String, cutoffEpochMs: Long) {
        val hlc = nextHlc()
        val db = writableDatabase
        val vid = syncVaultId
        db.beginTransaction()
        try {
            if (profileId == PlacesSchema.DEFAULT_PROFILE_ID && syncEnabled && !vid.isNullOrBlank()) {
                val urls = ArrayList<String>()
                db.query(
                    "history", arrayOf("url"), "profile_id = ? AND visited_at >= ?",
                    arrayOf(profileId, cutoffEpochMs.toString()), null, null, null,
                ).use { c ->
                    while (c.moveToNext()) urls.add(c.getString(0))
                }
                for (u in urls) {
                    if (SyncIds.isAllowedSyncUrl(u)) {
                        recordTombstone(db, profileId, "history", SyncIds.historySyncId(vid, u), hlc)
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
            db.delete("history", "profile_id = ? AND visited_at >= ?", arrayOf(profileId, cutoffEpochMs.toString()))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        notifyDefaultProfileChanged(profileId)
    }

    fun clearHistory(profileId: String) {
        val hlc = nextHlc()
        val db = writableDatabase
        val vid = syncVaultId
        db.beginTransaction()
        try {
            if (profileId == PlacesSchema.DEFAULT_PROFILE_ID && syncEnabled && !vid.isNullOrBlank()) {
                val clr = ContentValues().apply {
                    put("id", UUID.randomUUID().toString())
                    put("cleared_before_ms", System.currentTimeMillis())
                    put("hlc", hlc)
                }
                db.insertWithOnConflict("history_clears", null, clr, SQLiteDatabase.CONFLICT_REPLACE)
            }
            db.delete("history", "profile_id = ?", arrayOf(profileId))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        notifyDefaultProfileChanged(profileId)
    }

    // --- User shortcuts (homepage tiles; never written for private-tab pages) ---

    fun listShortcuts(profileId: String): List<ShortcutRecord> {
        val out = ArrayList<ShortcutRecord>()
        readableDatabase.query(
            "shortcuts", arrayOf("id", "title", "url", "color", "position", "created_at"),
            "profile_id = ? AND ${PlacesSchema.ACTIVE_FILTER}", arrayOf(profileId),
            null, null, "position ASC, created_at ASC",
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
    fun addShortcut(profileId: String, record: ShortcutRecord): Boolean {
        val existsActive = readableDatabase.rawQuery(
            "SELECT 1 FROM shortcuts WHERE profile_id = ? AND url = ? AND deleted = 0 LIMIT 1",
            arrayOf(profileId, record.url),
        ).use { it.moveToFirst() }
        if (existsActive) return false
        val position = readableDatabase.rawQuery(
            "SELECT COALESCE(MAX(position), -1) + 1 FROM shortcuts WHERE profile_id = ? AND deleted = 0",
            arrayOf(profileId),
        ).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }
        val cv = ContentValues().apply {
            put("id", record.id)
            put("profile_id", profileId)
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
        if (inserted) notifyDefaultProfileChanged(profileId)
        return inserted
    }

    fun updateShortcut(profileId: String, id: String, title: String, url: String, colorArgb: Int?) {
        val cv = ContentValues().apply {
            put("title", title)
            put("url", url)
            if (colorArgb != null) put("color", colorArgb) else putNull("color")
            put("hlc", nextHlc())
        }
        writableDatabase.update("shortcuts", cv, "profile_id = ? AND id = ? AND deleted = 0", arrayOf(profileId, id))
        notifyDefaultProfileChanged(profileId)
    }

    fun removeShortcut(profileId: String, id: String) {
        val db = writableDatabase
        val hlc = nextHlc()
        val vid = syncVaultId
        db.beginTransaction()
        try {
            if (profileId == PlacesSchema.DEFAULT_PROFILE_ID && syncEnabled && !vid.isNullOrBlank()) {
                db.query("shortcuts", arrayOf("url"), "profile_id = ? AND id = ?", arrayOf(profileId, id), null, null, null, "1").use { c ->
                    if (c.moveToFirst()) {
                        val url = c.getString(0)
                        if (SyncIds.isAllowedSyncUrl(url)) {
                            recordTombstone(db, profileId, "shortcut", SyncIds.shortcutSyncId(vid, url), hlc)
                        }
                    }
                }
            }
            db.delete("shortcuts", "profile_id = ? AND id = ?", arrayOf(profileId, id))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        notifyDefaultProfileChanged(profileId)
    }

    fun removeShortcutByUrl(profileId: String, url: String) {
        val db = writableDatabase
        val hlc = nextHlc()
        val vid = syncVaultId
        db.beginTransaction()
        try {
            db.delete("shortcuts", "profile_id = ? AND url = ?", arrayOf(profileId, url))
            if (profileId == PlacesSchema.DEFAULT_PROFILE_ID && syncEnabled && !vid.isNullOrBlank() && SyncIds.isAllowedSyncUrl(url)) {
                recordTombstone(db, profileId, "shortcut", SyncIds.shortcutSyncId(vid, url), hlc)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        notifyDefaultProfileChanged(profileId)
    }

    /** Re-inserts a removed shortcut at its original position (undo). */
    fun restoreShortcut(profileId: String, record: ShortcutRecord) {
        val cv = ContentValues().apply {
            put("id", record.id)
            put("profile_id", profileId)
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
        notifyDefaultProfileChanged(profileId)
    }

    /** Persists the full ordering (ids in display order), renumbering positions. */
    fun reorderShortcuts(profileId: String, orderedIds: List<String>) {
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
                db.update("shortcuts", cv, "profile_id = ? AND id = ? AND deleted = 0", arrayOf(profileId, id))
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        notifyDefaultProfileChanged(profileId)
    }

    /** One-time seed (e.g. migrating pinned shortcuts); no-op when active rows exist. */
    fun seedShortcutsIfEmpty(profileId: String, items: List<ShortcutRecord>) {
        val count = readableDatabase.rawQuery("SELECT COUNT(*) FROM shortcuts WHERE profile_id = ? AND deleted = 0", arrayOf(profileId))
            .use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }
        if (count > 0) return
        val hlc = nextHlc()
        val db = writableDatabase
        db.beginTransaction()
        try {
            items.forEachIndexed { index, item ->
                val cv = ContentValues().apply {
                    put("id", item.id)
                    put("profile_id", profileId)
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
    fun clearSearchHistory(profileId: String): Int {
        val urls = ArrayList<String>()
        readableDatabase.query("history", arrayOf("url"), "profile_id = ? AND ${PlacesSchema.ACTIVE_FILTER}", arrayOf(profileId), null, null, null).use { c ->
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
                    db.delete("history", "profile_id = ? AND url = ?", arrayOf(profileId, url))
                    if (profileId == PlacesSchema.DEFAULT_PROFILE_ID && syncEnabled && !vid.isNullOrBlank() && SyncIds.isAllowedSyncUrl(url)) {
                        recordTombstone(db, profileId, "history", SyncIds.historySyncId(vid, url), hlc)
                    }
                    removed++
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        if (removed > 0) notifyDefaultProfileChanged(profileId)
        return removed
    }

    // --- Sync read/write bridge ---

    fun listFoldersForSync(fallbackHlc: HlcTimestamp): List<SyncBookmarkFolder> {
        val out = ArrayList<SyncBookmarkFolder>()
        readableDatabase.query(
            "bookmark_folders",
            arrayOf("id", "name", "parent_id", "order_key", "hlc", "deleted"),
            "profile_id = 'default' AND ${PlacesSchema.ACTIVE_FILTER}", null, null, null, "order_key ASC",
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
            "profile_id = 'default' AND ${PlacesSchema.ACTIVE_FILTER}", null, null, null, "order_key ASC, created_at ASC",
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
            "profile_id = 'default' AND ${PlacesSchema.ACTIVE_FILTER}", null, null, null, "position ASC, created_at ASC",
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
            "profile_id = 'default' AND ${PlacesSchema.ACTIVE_FILTER}", null, null, null, "visited_at DESC",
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
                        recordTombstone(db, PlacesSchema.DEFAULT_PROFILE_ID, "folder", f.id, f.updatedAt.encode())
                    } else {
                        clearTombstone(db, "folder", f.id)
                        val cv = ContentValues().apply {
                            put("id", f.id)
                            put("profile_id", PlacesSchema.DEFAULT_PROFILE_ID)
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
                            db.delete("bookmarks", "profile_id = 'default' AND sync_id = ?", arrayOf(bm.id))
                            recordTombstone(db, PlacesSchema.DEFAULT_PROFILE_ID, "bookmark", bm.id, bm.updatedAt.encode())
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
                                put("profile_id", PlacesSchema.DEFAULT_PROFILE_ID)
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
                        db.delete("shortcuts", "profile_id = 'default' AND (sync_id = ? OR id = ?)", arrayOf(sc.id, sc.id))
                        recordTombstone(db, PlacesSchema.DEFAULT_PROFILE_ID, "shortcut", sc.id, sc.updatedAt.encode())
                    } else {
                        clearTombstone(db, "shortcut", sc.id)
                        val cv = ContentValues().apply {
                            put("id", sc.id)
                            put("profile_id", PlacesSchema.DEFAULT_PROFILE_ID)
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
                            db.delete("history", "profile_id = 'default' AND url = ?", arrayOf(h.url))
                        }
                        if (!vid.isNullOrBlank()) {
                            val matchingUrls = ArrayList<String>()
                            db.query("history", arrayOf("url"), "profile_id = 'default'", null, null, null, null).use { c ->
                                while (c.moveToNext()) {
                                    val u = c.getString(0)
                                    if (SyncIds.historySyncId(vid, u) == tid) matchingUrls.add(u)
                                }
                            }
                            matchingUrls.forEach { db.delete("history", "profile_id = 'default' AND url = ?", arrayOf(it)) }
                        }
                        if (tid.isNotEmpty()) recordTombstone(db, PlacesSchema.DEFAULT_PROFILE_ID, "history", tid, h.updatedAt.encode())
                    } else {
                        val tid = h.syncId.ifBlank {
                            if (!vid.isNullOrBlank()) SyncIds.historySyncId(vid, h.url) else ""
                        }
                        if (tid.isNotEmpty()) clearTombstone(db, "history", tid)
                        val cv = ContentValues().apply {
                            put("profile_id", PlacesSchema.DEFAULT_PROFILE_ID)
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

    // --- Encrypted Backup & Restore (all profiles) ---

    fun exportAllPlacesForBackup(): BackupPlacesData {
        val folders = ArrayList<BackupBookmarkFolder>()
        readableDatabase.query(
            "bookmark_folders",
            arrayOf("profile_id", "id", "name", "parent_id", "order_key"),
            PlacesSchema.ACTIVE_FILTER, null, null, null, "profile_id ASC, order_key ASC",
        ).use { c ->
            while (c.moveToNext()) {
                folders.add(
                    BackupBookmarkFolder(
                        profileId = c.getString(0).ifBlank { PlacesSchema.DEFAULT_PROFILE_ID },
                        id = c.getString(1),
                        name = c.getString(2),
                        parentId = if (c.isNull(3)) null else c.getString(3),
                        orderKey = c.getString(4).orEmpty(),
                    ),
                )
            }
        }

        val bookmarks = ArrayList<BackupBookmark>()
        readableDatabase.query(
            "bookmarks",
            arrayOf("profile_id", "url", "title", "created_at", "folder", "folder_id", "order_key"),
            PlacesSchema.ACTIVE_FILTER, null, null, null, "profile_id ASC, order_key ASC, created_at ASC",
        ).use { c ->
            while (c.moveToNext()) {
                val url = c.getString(1)
                if (!SyncIds.isAllowedSyncUrl(url)) continue
                bookmarks.add(
                    BackupBookmark(
                        profileId = c.getString(0).ifBlank { PlacesSchema.DEFAULT_PROFILE_ID },
                        url = url,
                        title = c.getString(2),
                        createdAtMs = c.getLong(3),
                        folder = c.getString(4).orEmpty(),
                        folderId = if (c.isNull(5)) null else c.getString(5),
                        orderKey = c.getString(6).orEmpty(),
                    ),
                )
            }
        }

        val shortcuts = ArrayList<BackupShortcut>()
        readableDatabase.query(
            "shortcuts",
            arrayOf("profile_id", "id", "url", "title", "color", "position", "order_key", "created_at"),
            PlacesSchema.ACTIVE_FILTER, null, null, null, "profile_id ASC, position ASC, created_at ASC",
        ).use { c ->
            while (c.moveToNext()) {
                val url = c.getString(2)
                if (!SyncIds.isAllowedSyncUrl(url)) continue
                shortcuts.add(
                    BackupShortcut(
                        profileId = c.getString(0).ifBlank { PlacesSchema.DEFAULT_PROFILE_ID },
                        id = c.getString(1),
                        url = url,
                        title = c.getString(3),
                        colorArgb = if (c.isNull(4)) null else c.getInt(4),
                        position = c.getInt(5),
                        orderKey = c.getString(6).orEmpty(),
                        createdAtMs = c.getLong(7),
                    ),
                )
            }
        }

        val history = ArrayList<BackupHistoryEntry>()
        readableDatabase.query(
            "history",
            arrayOf("profile_id", "url", "title", "visited_at", "visit_count"),
            PlacesSchema.ACTIVE_FILTER, null, null, null, "visited_at DESC",
        ).use { c ->
            while (c.moveToNext()) {
                val url = c.getString(1)
                if (!SyncIds.isAllowedSyncUrl(url)) continue
                history.add(
                    BackupHistoryEntry(
                        profileId = c.getString(0).ifBlank { PlacesSchema.DEFAULT_PROFILE_ID },
                        url = url,
                        title = c.getString(2),
                        visitedAtMs = c.getLong(3),
                        visitCount = c.getInt(4).coerceAtLeast(1),
                    ),
                )
            }
        }

        val clears = ArrayList<BackupHistoryClear>()
        readableDatabase.query(
            "history_clears",
            arrayOf("id", "cleared_before_ms", "hlc"),
            null, null, null, null, null,
        ).use { c ->
            while (c.moveToNext()) {
                clears.add(BackupHistoryClear(c.getString(0), c.getLong(1), c.getString(2).orEmpty()))
            }
        }

        return BackupPlacesData(
            folders = folders,
            bookmarks = bookmarks,
            shortcuts = shortcuts,
            history = history,
            historyClears = clears,
        )
    }

    fun applyBackupPlaces(
        profiles: List<com.etched.browser.engineapi.ProfileInfo>,
        places: BackupPlacesData,
        webApps: List<com.etched.browser.engineapi.WebAppRecord>,
        mode: RestoreMode,
    ): BackupPlacesApplyCounts {
        val db = writableDatabase
        var profileCount = 0
        var folderCount = 0
        var bookmarkCount = 0
        var shortcutCount = 0
        var historyCount = 0
        var webAppCount = 0
        var skippedUnknownProfile = 0

        db.beginTransaction()
        try {
            // Preserve existing lock flags so a backup/replace restore can never bypass a profile lock.
            val existingLockedIds = HashSet<String>()
            db.rawQuery("SELECT id FROM profiles WHERE locked = 1", null).use { c ->
                while (c.moveToNext()) existingLockedIds.add(c.getString(0))
            }
            if (mode == RestoreMode.REPLACE) {
                db.delete("bookmarks", null, null)
                db.delete("bookmark_folders", null, null)
                db.delete("shortcuts", null, null)
                db.delete("history", null, null)
                db.delete("history_clears", null, null)
                db.delete("sync_tombstones", null, null)
                db.delete("web_apps", null, null)
                db.delete("profiles", "is_default = 0 AND locked = 0", null)
            }

            // Ensure default profile always exists, then upsert restored profiles.
            db.execSQL(
                "INSERT OR IGNORE INTO profiles (id, name, context_id, color_index, icon, emoji, is_default, created_at, locked) " +
                    "VALUES ('default', 'Default', 'default', 0, 'user', '', 1, 0, 0)",
            )
            val knownProfileIds = HashSet<String>().apply { add(PlacesSchema.DEFAULT_PROFILE_ID) }
            for (p in profiles) {
                val cleanId = p.id.trim().take(64).ifBlank { continue }
                val cleanCtx = p.contextId.trim().take(96).ifBlank { cleanId }
                val cleanName = p.name.trim().take(32).ifBlank { "Profile" }
                val cleanIcon = p.icon.trim().take(24).ifBlank { "user" }
                val cleanEmoji = com.etched.browser.engineapi.ProfileIdentityValidator.sanitizeEmoji(p.emoji)
                val keepLocked = p.locked || cleanId in existingLockedIds
                val cv = ContentValues().apply {
                    put("id", cleanId)
                    put("name", cleanName)
                    put("context_id", cleanCtx)
                    put("color_index", p.colorIndex.coerceIn(0, 12))
                    put("icon", cleanIcon)
                    put("emoji", cleanEmoji)
                    put("is_default", if (cleanId == PlacesSchema.DEFAULT_PROFILE_ID || p.isDefault) 1 else 0)
                    put("created_at", p.createdAtMs.coerceAtLeast(0L))
                    put("locked", if (keepLocked) 1 else 0)
                }
                db.insertWithOnConflict("profiles", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
                knownProfileIds.add(cleanId)
                profileCount++
            }
            if (mode == RestoreMode.MERGE) {
                db.query("profiles", arrayOf("id"), null, null, null, null, null).use { c ->
                    while (c.moveToNext()) knownProfileIds.add(c.getString(0))
                }
            }

            for (f in places.folders) {
                if (f.profileId.isBlank() || f.profileId !in knownProfileIds) {
                    skippedUnknownProfile++
                    continue
                }
                val pid = f.profileId
                val cv = ContentValues().apply {
                    put("id", f.id)
                    put("profile_id", pid)
                    put("name", f.name)
                    if (f.parentId != null) put("parent_id", f.parentId) else putNull("parent_id")
                    put("order_key", f.orderKey)
                    put("hlc", "")
                    put("deleted", 0)
                }
                val rowId = db.insertWithOnConflict(
                    "bookmark_folders",
                    null,
                    cv,
                    if (mode == RestoreMode.REPLACE) SQLiteDatabase.CONFLICT_REPLACE else SQLiteDatabase.CONFLICT_IGNORE,
                )
                if (rowId != -1L) folderCount++
            }

            for (bm in places.bookmarks) {
                if (!SyncIds.isAllowedSyncUrl(bm.url)) continue
                if (bm.profileId.isBlank() || bm.profileId !in knownProfileIds) {
                    skippedUnknownProfile++
                    continue
                }
                val pid = bm.profileId
                val cv = ContentValues().apply {
                    put("profile_id", pid)
                    put("url", bm.url)
                    put("title", bm.title.ifBlank { bm.url })
                    put("created_at", if (bm.createdAtMs > 0L) bm.createdAtMs else System.currentTimeMillis())
                    put("folder", bm.folder)
                    put("sync_id", "")
                    if (bm.folderId != null) put("folder_id", bm.folderId) else putNull("folder_id")
                    put("order_key", bm.orderKey)
                    put("hlc", "")
                    put("deleted", 0)
                }
                val rowId = db.insertWithOnConflict(
                    "bookmarks",
                    null,
                    cv,
                    if (mode == RestoreMode.REPLACE) SQLiteDatabase.CONFLICT_REPLACE else SQLiteDatabase.CONFLICT_IGNORE,
                )
                if (rowId != -1L) bookmarkCount++
            }

            for (sc in places.shortcuts) {
                if (!SyncIds.isAllowedSyncUrl(sc.url)) continue
                if (sc.profileId.isBlank() || sc.profileId !in knownProfileIds) {
                    skippedUnknownProfile++
                    continue
                }
                val pid = sc.profileId
                val cv = ContentValues().apply {
                    put("id", sc.id)
                    put("profile_id", pid)
                    put("title", sc.title.ifBlank { sc.url })
                    put("url", sc.url)
                    if (sc.colorArgb != null) put("color", sc.colorArgb) else putNull("color")
                    put("position", sc.position)
                    put("created_at", sc.createdAtMs)
                    put("sync_id", "")
                    put("order_key", sc.orderKey)
                    put("hlc", "")
                    put("deleted", 0)
                }
                val rowId = db.insertWithOnConflict(
                    "shortcuts",
                    null,
                    cv,
                    if (mode == RestoreMode.REPLACE) SQLiteDatabase.CONFLICT_REPLACE else SQLiteDatabase.CONFLICT_IGNORE,
                )
                if (rowId != -1L) shortcutCount++
            }

            for (h in places.history) {
                if (!SyncIds.isAllowedSyncUrl(h.url)) continue
                if (h.profileId.isBlank() || h.profileId !in knownProfileIds) {
                    skippedUnknownProfile++
                    continue
                }
                val pid = h.profileId
                if (mode == RestoreMode.MERGE) {
                    var existingVisited = -1L
                    var existingCount = 0
                    var existingTitle = ""
                    db.query(
                        "history",
                        arrayOf("visited_at", "visit_count", "title"),
                        "profile_id = ? AND url = ? AND ${PlacesSchema.ACTIVE_FILTER}",
                        arrayOf(pid, h.url),
                        null, null, null,
                    ).use { c ->
                        if (c.moveToFirst()) {
                            existingVisited = c.getLong(0)
                            existingCount = c.getInt(1)
                            existingTitle = c.getString(2).orEmpty()
                        }
                    }
                    if (existingVisited >= 0L) {
                        val cv = ContentValues().apply {
                            put("visited_at", maxOf(existingVisited, h.visitedAtMs))
                            put("visit_count", maxOf(existingCount, h.visitCount).coerceAtLeast(1))
                            put("title", if (h.visitedAtMs >= existingVisited && h.title.isNotBlank()) h.title else existingTitle.ifBlank { h.url })
                        }
                        db.update("history", cv, "profile_id = ? AND url = ?", arrayOf(pid, h.url))
                        historyCount++
                        continue
                    }
                }
                val cv = ContentValues().apply {
                    put("profile_id", pid)
                    put("url", h.url)
                    put("title", h.title.ifBlank { h.url })
                    put("visited_at", h.visitedAtMs)
                    put("visit_count", h.visitCount.coerceAtLeast(1))
                    put("hlc", "")
                    put("deleted", 0)
                }
                val rowId = db.insertWithOnConflict("history", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
                if (rowId != -1L) historyCount++
            }

            for (clr in places.historyClears) {
                val cv = ContentValues().apply {
                    put("id", clr.id)
                    put("cleared_before_ms", clr.clearedBeforeMs)
                    put("hlc", clr.hlc)
                }
                db.insertWithOnConflict("history_clears", null, cv, SQLiteDatabase.CONFLICT_IGNORE)
            }

            for (wa in webApps) {
                if (wa.profileId.isBlank() || wa.profileId !in knownProfileIds) {
                    skippedUnknownProfile++
                    continue
                }
                val pid = wa.profileId
                val cv = ContentValues().apply {
                    put("id", wa.id)
                    put("profile_id", pid)
                    put("name", wa.name.take(WebAppManifestValidator.MAX_NAME_CHARS))
                    put("short_name", wa.shortName.take(WebAppManifestValidator.MAX_NAME_CHARS))
                    put("start_url", wa.startUrl)
                    put("scope", wa.scope)
                    put("origin", wa.origin)
                    put("display", wa.display.raw)
                    put("orientation", wa.orientation.raw)
                    if (wa.themeColorArgb != null) put("theme_color", wa.themeColorArgb) else putNull("theme_color")
                    if (wa.backgroundColorArgb != null) put("background_color", wa.backgroundColorArgb) else putNull("background_color")
                    put("icon_path", wa.iconPath)
                    put("created_at", wa.createdAtMs)
                    put("last_launched_at", wa.lastLaunchedAtMs)
                    put("is_site_shortcut", if (wa.isSiteShortcut) 1 else 0)
                    put("allowed_domains", wa.allowedDomains.joinToString("\n"))
                    put("allow_subdomains", if (wa.allowSubdomains) 1 else 0)
                }
                val rowId = db.insertWithOnConflict(
                    "web_apps",
                    null,
                    cv,
                    if (mode == RestoreMode.REPLACE) SQLiteDatabase.CONFLICT_REPLACE else SQLiteDatabase.CONFLICT_IGNORE,
                )
                if (rowId != -1L) webAppCount++
            }

            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }

        return BackupPlacesApplyCounts(
            profiles = profileCount,
            folders = folderCount,
            bookmarks = bookmarkCount,
            shortcuts = shortcutCount,
            history = historyCount,
            webApps = webAppCount,
            skippedUnknownProfile = skippedUnknownProfile,
        )
    }
}
