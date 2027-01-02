// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import com.etched.browser.engineapi.ArchivedTabRecord
import com.etched.browser.engineapi.ClosedTabRecord
import com.etched.browser.engineapi.TabRecord
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File

/**
 * Flat-file tab persistence:
 * - filesDir/tabs.json
 * - filesDir/tabs/<id>.state
 * - filesDir/closed.json (ring buffer, max 25)
 * - filesDir/archive.json
 * Private tabs (isPrivate == true) are NEVER persisted.
 */
class TabStore(private val filesDir: File) {

    data class Snapshot(
        val tabs: List<TabRecord>,
        val selectedTabId: String?,
        val closed: List<ClosedTabRecord>,
        val archived: List<ArchivedTabRecord>,
        val skippedInvalidProfileCount: Int = 0,
    )

    private val tabsFile = File(filesDir, "tabs.json")
    private val statesDir = File(filesDir, "tabs")
    private val closedFile = File(filesDir, "closed.json")
    private val archiveFile = File(filesDir, "archive.json")

    fun readSnapshot(): Snapshot {
        val (tabs, selectedId, skippedTabs) = readTabsFile()
        val (closed, skippedClosed) = readClosedFile()
        val (archived, skippedArchived) = readArchiveFile()
        return Snapshot(
            tabs = tabs,
            selectedTabId = selectedId,
            closed = closed,
            archived = archived,
            skippedInvalidProfileCount = skippedTabs + skippedClosed + skippedArchived,
        )
    }

    fun writeTabs(tabs: List<TabRecord>, selectedTabId: String?) {
        val nonPrivate = tabs.filter { !it.isPrivate && it.profileId.isNotBlank() }
        val selected = selectedTabId?.takeIf { id -> nonPrivate.any { it.id == id } }
            ?: nonPrivate.firstOrNull()?.id

        val arr = JSONArray()
        for (t in nonPrivate) {
            arr.put(
                JSONObject().apply {
                    put("id", t.id)
                    put("url", t.url)
                    put("title", t.title)
                    put("lastActive", t.lastActiveEpochMs)
                    put("pinned", t.pinned)
                    put("keepOpen", t.keepOpenFromArchive)
                    put("desktop", t.desktopMode)
                    put("profileId", t.profileId)
                    if (t.spaceId != null) put("spaceId", t.spaceId)
                    if (t.folderId != null) put("folderId", t.folderId)
                },
            )
        }
        val root = JSONObject().apply {
            put("selectedId", selected ?: JSONObject.NULL)
            put("tabs", arr)
        }
        writeAtomic(tabsFile, root.toString())
    }

    fun writeState(tabId: String, serializedState: String) {
        if (!statesDir.exists()) statesDir.mkdirs()
        writeAtomic(File(statesDir, "$tabId.state"), serializedState)
    }

    fun readState(tabId: String): String? {
        val f = File(statesDir, "$tabId.state")
        return if (f.isFile) f.readText(Charsets.UTF_8) else null
    }

    fun deleteState(tabId: String) {
        File(statesDir, "$tabId.state").delete()
    }

    fun clearAllTabs() {
        tabsFile.delete()
        File(filesDir, "${tabsFile.name}.bak").delete()
        statesDir.listFiles()?.forEach { runCatching { it.delete() } }
    }

    fun clearClosed() {
        closedFile.delete()
        File(filesDir, "${closedFile.name}.bak").delete()
    }

    fun writeClosed(closed: List<ClosedTabRecord>) {
        val capped = closed.takeLast(MAX_CLOSED)
        val arr = JSONArray()
        for (c in capped) {
            if (c.record.isPrivate || c.record.profileId.isBlank()) continue
            arr.put(
                JSONObject().apply {
                    put("id", c.record.id)
                    put("url", c.record.url)
                    put("title", c.record.title)
                    put("lastActive", c.record.lastActiveEpochMs)
                    put("pinned", c.record.pinned)
                    put("keepOpen", c.record.keepOpenFromArchive)
                    put("desktop", c.record.desktopMode)
                    put("profileId", c.record.profileId)
                    if (c.record.spaceId != null) put("spaceId", c.record.spaceId)
                    if (c.record.folderId != null) put("folderId", c.record.folderId)
                    put("closedAt", c.closedAtEpochMs)
                    put("state", c.sessionState ?: JSONObject.NULL)
                },
            )
        }
        writeAtomic(closedFile, arr.toString())
    }

    fun writeArchive(archived: List<ArchivedTabRecord>) {
        val arr = JSONArray()
        for (a in archived) {
            if (a.profileId.isBlank()) continue
            arr.put(
                JSONObject().apply {
                    put("id", a.id)
                    put("url", a.url)
                    put("title", a.title)
                    put("archivedAt", a.archivedAtEpochMs)
                    put("profileId", a.profileId)
                },
            )
        }
        writeAtomic(archiveFile, arr.toString())
    }

    private fun parseProfileId(o: JSONObject): String? {
        if (!o.has("profileId")) return com.etched.browser.engineapi.DEFAULT_PROFILE_ID
        if (o.isNull("profileId")) return null
        val raw = o.optString("profileId").trim()
        return if (raw.isEmpty() || raw == "null") null else raw
    }

    private fun readTabsFile(): Triple<List<TabRecord>, String?, Int> {
        readTabsFrom(tabsFile)?.let { return it }
        val backup = File(filesDir, "${tabsFile.name}.bak")
        return readTabsFrom(backup) ?: Triple(emptyList(), null, 0)
    }

    private fun readTabsFrom(source: File): Triple<List<TabRecord>, String?, Int>? {
        if (!source.isFile) return null
        return try {
            val root = JSONObject(source.readText(Charsets.UTF_8))
            val selectedId = root.optString("selectedId").takeIf { it.isNotEmpty() && it != "null" }
            val arr = root.optJSONArray("tabs") ?: JSONArray()
            val list = ArrayList<TabRecord>(arr.length())
            var skipped = 0
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                try {
                    val profileId = parseProfileId(o)
                    if (profileId == null) {
                        skipped++
                        android.util.Log.w(TAG, "Skipping tab record at index $i with blank/null profileId")
                        continue
                    }
                    list.add(
                        TabRecord(
                            id = o.getString("id"),
                            url = o.getString("url"),
                            title = o.optString("title", "New Tab"),
                            lastActiveEpochMs = o.optLong("lastActive", 0L),
                            pinned = o.optBoolean("pinned", false),
                            keepOpenFromArchive = o.optBoolean("keepOpen", false),
                            desktopMode = o.optBoolean("desktop", false),
                            isPrivate = false,
                            profileId = profileId,
                            spaceId = o.optString("spaceId").takeIf { it.isNotBlank() && it != "null" },
                            folderId = o.optString("folderId").takeIf { it.isNotBlank() && it != "null" },
                        ),
                    )
                } catch (e: JSONException) {
                    android.util.Log.w(TAG, "Skipping malformed tab record at index $i", e)
                }
            }
            Triple(list, selectedId?.takeIf { id -> list.any { it.id == id } }, skipped)
        } catch (_: Exception) {
            null
        }
    }

    private fun readClosedFile(): Pair<List<ClosedTabRecord>, Int> {
        readClosedFrom(closedFile)?.let { return it }
        val backup = File(filesDir, "${closedFile.name}.bak")
        return readClosedFrom(backup) ?: (emptyList<ClosedTabRecord>() to 0)
    }

    private fun readClosedFrom(source: File): Pair<List<ClosedTabRecord>, Int>? {
        if (!source.isFile) return null
        return try {
            val arr = JSONArray(source.readText(Charsets.UTF_8))
            val list = ArrayList<ClosedTabRecord>(arr.length())
            var skipped = 0
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                try {
                    val profileId = parseProfileId(o)
                    if (profileId == null) {
                        skipped++
                        android.util.Log.w(TAG, "Skipping closed-tab record at index $i with blank/null profileId")
                        continue
                    }
                    val rec = TabRecord(
                        id = o.getString("id"),
                        url = o.getString("url"),
                        title = o.optString("title", "Closed Tab"),
                        lastActiveEpochMs = o.optLong("lastActive", 0L),
                        pinned = o.optBoolean("pinned", false),
                        keepOpenFromArchive = o.optBoolean("keepOpen", false),
                        desktopMode = o.optBoolean("desktop", false),
                        isPrivate = false,
                        profileId = profileId,
                        spaceId = o.optString("spaceId").takeIf { it.isNotBlank() && it != "null" },
                        folderId = o.optString("folderId").takeIf { it.isNotBlank() && it != "null" },
                    )
                    val st = o.optString("state").takeIf { it.isNotEmpty() && it != "null" }
                    list.add(ClosedTabRecord(rec, st, o.optLong("closedAt", 0L)))
                } catch (e: JSONException) {
                    android.util.Log.w(TAG, "Skipping malformed closed-tab record at index $i", e)
                }
            }
            list.takeLast(MAX_CLOSED) to skipped
        } catch (_: Exception) {
            null
        }
    }

    private fun readArchiveFile(): Pair<List<ArchivedTabRecord>, Int> {
        readArchiveFrom(archiveFile)?.let { return it }
        val backup = File(filesDir, "${archiveFile.name}.bak")
        return readArchiveFrom(backup) ?: (emptyList<ArchivedTabRecord>() to 0)
    }

    private fun readArchiveFrom(source: File): Pair<List<ArchivedTabRecord>, Int>? {
        if (!source.isFile) return null
        return try {
            val arr = JSONArray(source.readText(Charsets.UTF_8))
            val list = ArrayList<ArchivedTabRecord>(arr.length())
            var skipped = 0
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                try {
                    val profileId = parseProfileId(o)
                    if (profileId == null) {
                        skipped++
                        android.util.Log.w(TAG, "Skipping archived-tab record at index $i with blank/null profileId")
                        continue
                    }
                    list.add(
                        ArchivedTabRecord(
                            id = o.getString("id"),
                            url = o.getString("url"),
                            title = o.optString("title", "Archived Tab"),
                            archivedAtEpochMs = o.optLong("archivedAt", 0L),
                            profileId = profileId,
                        ),
                    )
                } catch (e: JSONException) {
                    android.util.Log.w(TAG, "Skipping malformed archived-tab record at index $i", e)
                }
            }
            list to skipped
        } catch (_: Exception) {
            null
        }
    }

    private fun writeAtomic(target: File, content: String) {
        if (target == tabsFile || target == closedFile || target == archiveFile) {
            AtomicFiles.writeUtf8WithBackup(target, content)
        } else {
            AtomicFiles.writeUtf8(target, content)
        }
    }

    companion object {
        const val MAX_CLOSED = 25
        private const val TAG = "TabStore"
    }
}
