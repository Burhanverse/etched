// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.syncmozilla

import com.etched.browser.browser.AtomicFiles
import com.etched.browser.engineapi.BookmarkRecord
import com.etched.browser.engineapi.TabRecord
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Atomic pre-sync local safety backup written before first Zen sync / import apply.
 * Stores non-private tabs, spaces.json snapshot, and default-profile bookmarks.
 * Retains the 3 newest backup files only.
 */
class ZenLocalBackupStore(filesDir: File) {
    private val backupDir = File(filesDir, "zen_sync_backups")
    private val spacesFile = File(filesDir, "spaces.json")

    fun createBackup(
        tabs: List<TabRecord>,
        bookmarks: List<BookmarkRecord>,
        nowMs: Long = System.currentTimeMillis(),
    ): File {
        backupDir.mkdirs()
        val nonPrivateTabs = JSONArray().apply {
            tabs.filter { !it.isPrivate }.forEach { t ->
                put(
                    JSONObject()
                        .put("id", t.id)
                        .put("url", t.url)
                        .put("title", t.title)
                        .put("pinned", t.pinned)
                        .put("profileId", t.profileId)
                        .put("spaceId", t.spaceId ?: JSONObject.NULL)
                        .put("folderId", t.folderId ?: JSONObject.NULL),
                )
            }
        }
        val bookmarkArr = JSONArray().apply {
            bookmarks.forEach { b ->
                put(
                    JSONObject()
                        .put("title", b.title)
                        .put("url", b.url)
                        .put("folder", b.folder)
                        .put("createdAtEpochMs", b.createdAtEpochMs),
                )
            }
        }
        val rawSpaces = runCatching {
            if (spacesFile.isFile) spacesFile.readText(Charsets.UTF_8) else ""
        }.getOrDefault("")
        val payload = JSONObject()
            .put("version", 1)
            .put("createdAtMs", nowMs)
            .put("spacesJson", rawSpaces)
            .put("tabs", nonPrivateTabs)
            .put("bookmarks", bookmarkArr)
            .toString()

        val target = File(backupDir, "local-backup-$nowMs.json")
        AtomicFiles.writeUtf8(target, payload)
        pruneOldBackups()
        return target
    }

    fun listBackups(): List<File> =
        backupDir.listFiles { f -> f.isFile && f.name.startsWith("local-backup-") && f.name.endsWith(".json") }
            .orEmpty()
            .sortedByDescending { it.name }

    private fun pruneOldBackups() {
        listBackups().drop(MAX_BACKUPS).forEach { runCatching { it.delete() } }
    }

    private companion object {
        const val MAX_BACKUPS = 3
    }
}
