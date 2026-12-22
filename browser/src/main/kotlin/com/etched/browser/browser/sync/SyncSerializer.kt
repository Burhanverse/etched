// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser.sync

import org.json.JSONArray
import org.json.JSONObject

data class ManifestCollectionEntry(
    val fileName: String,
    val collection: String,
    val sizeBytes: Long,
    val sha256: String,
)

data class DeviceManifest(
    val schemaVersion: Int,
    val vaultId: String,
    val deviceId: String,
    val deviceName: String,
    val seq: Long,
    val updatedAtMs: Long,
    val files: List<ManifestCollectionEntry>,
)

/**
 * Hardened JSON serialization for Etched Sync collections.
 * Enforces depth limits, collection size caps, string length bounds, and URL scheme filtering
 * on all untrusted remote payloads.
 */
object SyncSerializer {
    const val MAX_JSON_DEPTH = 16
    const val MAX_FOLDERS = 5_000
    const val MAX_BOOKMARKS = 50_000
    const val MAX_SHORTCUTS = 500
    const val MAX_HISTORY_PER_MONTH = 25_000
    const val MAX_HISTORY_CLEARS = 200
    const val MAX_SETTINGS = 200
    const val MAX_OUTBOX = 200

    fun checkDepthWithinLimit(jsonText: String, maxDepth: Int = MAX_JSON_DEPTH): Boolean {
        var depth = 0
        var inString = false
        var escaped = false
        for (ch in jsonText) {
            if (inString) {
                if (escaped) {
                    escaped = false
                } else if (ch == '\\') {
                    escaped = true
                } else if (ch == '"') {
                    inString = false
                }
                continue
            }
            when (ch) {
                '"' -> inString = true
                '{', '[' -> {
                    depth++
                    if (depth > maxDepth) return false
                }
                '}', ']' -> depth = (depth - 1).coerceAtLeast(0)
            }
        }
        return true
    }

    private fun parseRoot(bytes: ByteArray): JSONObject? {
        val text = bytes.toString(Charsets.UTF_8)
        if (!checkDepthWithinLimit(text)) return null
        return runCatching { JSONObject(text) }.getOrNull()
    }

    fun encodeManifest(manifest: DeviceManifest): ByteArray {
        val filesArr = JSONArray()
        for (f in manifest.files) {
            filesArr.put(
                JSONObject()
                    .put("file", f.fileName)
                    .put("collection", f.collection)
                    .put("size", f.sizeBytes)
                    .put("sha256", f.sha256),
            )
        }
        return JSONObject()
            .put("schemaVersion", manifest.schemaVersion)
            .put("vaultId", manifest.vaultId)
            .put("deviceId", manifest.deviceId)
            .put("deviceName", manifest.deviceName.take(SyncConstants.MAX_DEVICE_NAME_LEN))
            .put("seq", manifest.seq)
            .put("updatedAtMs", manifest.updatedAtMs)
            .put("files", filesArr)
            .toString()
            .toByteArray(Charsets.UTF_8)
    }

    fun decodeManifest(bytes: ByteArray): DeviceManifest? {
        val o = parseRoot(bytes) ?: return null
        val schema = o.optInt("schemaVersion", 0)
        val vaultId = o.optString("vaultId", "")
        val deviceId = o.optString("deviceId", "")
        val deviceName = cleanText(o.optString("deviceName", ""), SyncConstants.MAX_DEVICE_NAME_LEN)
            .ifBlank { "Device" }
        val seq = o.optLong("seq", -1L)
        val updatedAtMs = o.optLong("updatedAtMs", 0L)
        if (schema != SyncConstants.SCHEMA_VERSION || vaultId.isBlank() || deviceId.isBlank() || seq < 1L) {
            return null
        }
        val filesArr = o.optJSONArray("files") ?: JSONArray()
        if (filesArr.length() > 128) return null
        val files = ArrayList<ManifestCollectionEntry>(filesArr.length())
        for (i in 0 until filesArr.length()) {
            val item = filesArr.optJSONObject(i) ?: return null
            val fn = item.optString("file", "")
            val col = item.optString("collection", "")
            val sz = item.optLong("size", -1L)
            val sha = item.optString("sha256", "")
            if (fn.isBlank() || col.isBlank() || sz <= 0L || sha.length != 64) return null
            files.add(ManifestCollectionEntry(fn, col, sz, sha))
        }
        return DeviceManifest(schema, vaultId, deviceId, deviceName, seq, updatedAtMs, files)
    }

    fun encodeBookmarksPayload(
        folders: List<SyncBookmarkFolder>,
        bookmarks: List<SyncBookmark>,
        shortcuts: List<SyncShortcut>,
    ): ByteArray {
        val fldArr = JSONArray()
        for (f in folders.take(MAX_FOLDERS)) {
            fldArr.put(
                JSONObject()
                    .put("id", f.id)
                    .put("name", f.name.take(SyncConstants.MAX_FOLDER_NAME_LEN))
                    .put("parentId", f.parentId ?: JSONObject.NULL)
                    .put("orderKey", f.orderKey)
                    .put("hlc", f.updatedAt.encode())
                    .put("deleted", f.deleted),
            )
        }
        val bmArr = JSONArray()
        for (b in bookmarks.take(MAX_BOOKMARKS)) {
            bmArr.put(
                JSONObject()
                    .put("id", b.id)
                    .put("url", if (b.deleted) "" else b.url.take(SyncConstants.MAX_URL_LEN))
                    .put("title", if (b.deleted) "" else b.title.take(SyncConstants.MAX_TITLE_LEN))
                    .put("folderId", if (b.deleted) JSONObject.NULL else (b.folderId ?: JSONObject.NULL))
                    .put("orderKey", b.orderKey)
                    .put("createdAtMs", b.createdAtMs)
                    .put("hlc", b.updatedAt.encode())
                    .put("deleted", b.deleted),
            )
        }
        val scArr = JSONArray()
        for (s in shortcuts.take(MAX_SHORTCUTS)) {
            scArr.put(
                JSONObject()
                    .put("id", s.id)
                    .put("url", if (s.deleted) "" else s.url.take(SyncConstants.MAX_URL_LEN))
                    .put("title", if (s.deleted) "" else s.title.take(SyncConstants.MAX_TITLE_LEN))
                    .put("color", if (s.deleted) JSONObject.NULL else (s.colorArgb ?: JSONObject.NULL))
                    .put("orderKey", s.orderKey)
                    .put("createdAtMs", s.createdAtMs)
                    .put("hlc", s.updatedAt.encode())
                    .put("deleted", s.deleted),
            )
        }
        return JSONObject()
            .put("folders", fldArr)
            .put("bookmarks", bmArr)
            .put("shortcuts", scArr)
            .toString()
            .toByteArray(Charsets.UTF_8)
    }

    fun decodeBookmarksPayload(bytes: ByteArray): Triple<List<SyncBookmarkFolder>, List<SyncBookmark>, List<SyncShortcut>>? {
        val o = parseRoot(bytes) ?: return null
        val fldArr = o.optJSONArray("folders") ?: JSONArray()
        val bmArr = o.optJSONArray("bookmarks") ?: JSONArray()
        val scArr = o.optJSONArray("shortcuts") ?: JSONArray()

        val folders = ArrayList<SyncBookmarkFolder>(minOf(fldArr.length(), MAX_FOLDERS))
        for (i in 0 until minOf(fldArr.length(), MAX_FOLDERS)) {
            val item = fldArr.optJSONObject(i) ?: continue
            val id = item.optString("id", "").take(96)
            val name = cleanText(item.optString("name", ""), SyncConstants.MAX_FOLDER_NAME_LEN)
            val hlc = HlcTimestamp.parse(item.optString("hlc", "")) ?: continue
            val parentId = if (item.isNull("parentId")) null else item.optString("parentId", "").take(96).ifBlank { null }
            val orderKey = item.optString("orderKey", "").take(128).ifBlank { FractionalOrderKey.initial(i) }
            if (id.isBlank() || (name.isBlank() && !item.optBoolean("deleted", false))) continue
            folders.add(SyncBookmarkFolder(id, name, parentId, orderKey, hlc, item.optBoolean("deleted", false)))
        }

        val bookmarks = ArrayList<SyncBookmark>(minOf(bmArr.length(), MAX_BOOKMARKS))
        for (i in 0 until minOf(bmArr.length(), MAX_BOOKMARKS)) {
            val item = bmArr.optJSONObject(i) ?: continue
            val id = item.optString("id", "").take(96)
            val deleted = item.optBoolean("deleted", false)
            val url = item.optString("url", "").trim()
            if (id.isBlank()) continue
            if (!deleted && !SyncIds.isAllowedSyncUrl(url)) continue
            val hlc = HlcTimestamp.parse(item.optString("hlc", "")) ?: continue
            val title = if (deleted) "" else cleanText(item.optString("title", ""), SyncConstants.MAX_TITLE_LEN).ifBlank { url.take(SyncConstants.MAX_TITLE_LEN) }
            val folderId = if (deleted || item.isNull("folderId")) null else item.optString("folderId", "").take(96).ifBlank { null }
            val orderKey = item.optString("orderKey", "").take(128).ifBlank { FractionalOrderKey.initial(i) }
            bookmarks.add(
                SyncBookmark(
                    id = id,
                    url = if (deleted) "" else url,
                    title = title,
                    folderId = folderId,
                    orderKey = orderKey,
                    createdAtMs = item.optLong("createdAtMs", 0L).coerceAtLeast(0L),
                    updatedAt = hlc,
                    deleted = deleted,
                ),
            )
        }

        val shortcuts = ArrayList<SyncShortcut>(minOf(scArr.length(), MAX_SHORTCUTS))
        for (i in 0 until minOf(scArr.length(), MAX_SHORTCUTS)) {
            val item = scArr.optJSONObject(i) ?: continue
            val id = item.optString("id", "").take(96)
            val deleted = item.optBoolean("deleted", false)
            val url = item.optString("url", "").trim()
            if (id.isBlank()) continue
            if (!deleted && !SyncIds.isAllowedSyncUrl(url)) continue
            val hlc = HlcTimestamp.parse(item.optString("hlc", "")) ?: continue
            val title = if (deleted) "" else cleanText(item.optString("title", ""), SyncConstants.MAX_TITLE_LEN).ifBlank { url.take(SyncConstants.MAX_TITLE_LEN) }
            val color = if (deleted || item.isNull("color")) null else item.optInt("color")
            val orderKey = item.optString("orderKey", "").take(128).ifBlank { FractionalOrderKey.initial(i) }
            shortcuts.add(
                SyncShortcut(
                    id = id,
                    url = if (deleted) "" else url,
                    title = title,
                    colorArgb = color,
                    orderKey = orderKey,
                    createdAtMs = item.optLong("createdAtMs", 0L).coerceAtLeast(0L),
                    updatedAt = hlc,
                    deleted = deleted,
                ),
            )
        }
        return Triple(folders, bookmarks, shortcuts)
    }

    fun encodeSettingsPayload(settings: Map<String, SyncSettingChange>): ByteArray {
        val arr = JSONArray()
        for (change in settings.values.take(MAX_SETTINGS)) {
            if (!SyncSettingsPolicy.validateValue(change.key, change.value)) continue
            arr.put(
                JSONObject()
                    .put("key", change.key)
                    .put("value", change.value)
                    .put("group", change.group ?: JSONObject.NULL)
                    .put("hlc", change.updatedAt.encode()),
            )
        }
        return JSONObject().put("settings", arr).toString().toByteArray(Charsets.UTF_8)
    }

    fun decodeSettingsPayload(bytes: ByteArray): Map<String, SyncSettingChange>? {
        val o = parseRoot(bytes) ?: return null
        val arr = o.optJSONArray("settings") ?: return emptyMap()
        val out = LinkedHashMap<String, SyncSettingChange>()
        for (i in 0 until minOf(arr.length(), MAX_SETTINGS)) {
            val item = arr.optJSONObject(i) ?: continue
            val key = item.optString("key", "")
            val value = item.optString("value", "")
            val hlc = HlcTimestamp.parse(item.optString("hlc", "")) ?: continue
            if (!SyncSettingsPolicy.validateValue(key, value)) continue
            val group = if (item.isNull("group")) SyncSettingsPolicy.groupFor(key) else item.optString("group", "").ifBlank { null }
            out[key] = SyncSettingChange(key, value, group, hlc)
        }
        return out
    }

    fun encodeHistoryPayload(
        entries: List<SyncHistoryEntry>,
        clears: List<SyncHistoryClear>,
    ): ByteArray {
        val hArr = JSONArray()
        for (e in entries.take(MAX_HISTORY_PER_MONTH)) {
            hArr.put(
                JSONObject()
                    .put("syncId", e.syncId)
                    .put("url", if (e.deleted) "" else e.url.take(SyncConstants.MAX_URL_LEN))
                    .put("title", if (e.deleted) "" else e.title.take(SyncConstants.MAX_TITLE_LEN))
                    .put("visitedAtMs", e.visitedAtMs)
                    .put("visitCount", e.visitCount)
                    .put("hlc", e.updatedAt.encode())
                    .put("deleted", e.deleted),
            )
        }
        val cArr = JSONArray()
        for (c in clears.take(MAX_HISTORY_CLEARS)) {
            cArr.put(
                JSONObject()
                    .put("id", c.id)
                    .put("clearedBeforeMs", c.clearedBeforeMs)
                    .put("hlc", c.clearedAt.encode()),
            )
        }
        return JSONObject()
            .put("history", hArr)
            .put("clears", cArr)
            .toString()
            .toByteArray(Charsets.UTF_8)
    }

    fun decodeHistoryPayload(bytes: ByteArray): Pair<List<SyncHistoryEntry>, List<SyncHistoryClear>>? {
        val o = parseRoot(bytes) ?: return null
        val hArr = o.optJSONArray("history") ?: JSONArray()
        val cArr = o.optJSONArray("clears") ?: JSONArray()
        val entries = ArrayList<SyncHistoryEntry>(minOf(hArr.length(), MAX_HISTORY_PER_MONTH))
        for (i in 0 until minOf(hArr.length(), MAX_HISTORY_PER_MONTH)) {
            val item = hArr.optJSONObject(i) ?: continue
            val deleted = item.optBoolean("deleted", false)
            val syncId = item.optString("syncId", "").take(96)
            val url = item.optString("url", "").trim()
            if (deleted && syncId.isBlank() && !SyncIds.isAllowedSyncUrl(url)) continue
            if (!deleted && !SyncIds.isAllowedSyncUrl(url)) continue
            val hlc = HlcTimestamp.parse(item.optString("hlc", "")) ?: continue
            val title = if (deleted) "" else cleanText(item.optString("title", ""), SyncConstants.MAX_TITLE_LEN).ifBlank { url.take(SyncConstants.MAX_TITLE_LEN) }
            entries.add(
                SyncHistoryEntry(
                    url = if (deleted) "" else url,
                    title = title,
                    visitedAtMs = item.optLong("visitedAtMs", 0L).coerceAtLeast(0L),
                    visitCount = item.optInt("visitCount", 1).coerceIn(1, 1_000_000),
                    updatedAt = hlc,
                    deleted = deleted,
                    syncId = syncId,
                ),
            )
        }
        val clears = ArrayList<SyncHistoryClear>(minOf(cArr.length(), MAX_HISTORY_CLEARS))
        for (i in 0 until minOf(cArr.length(), MAX_HISTORY_CLEARS)) {
            val item = cArr.optJSONObject(i) ?: continue
            val id = item.optString("id", "").take(96)
            val hlc = HlcTimestamp.parse(item.optString("hlc", "")) ?: continue
            if (id.isBlank()) continue
            clears.add(SyncHistoryClear(id, item.optLong("clearedBeforeMs", 0L).coerceAtLeast(0L), hlc))
        }
        return entries to clears
    }

    fun encodeTabsPayload(tabs: List<SyncOpenTab>): ByteArray {
        val arr = JSONArray()
        for (t in tabs.take(SyncConstants.MAX_OPEN_TABS)) {
            if (!SyncIds.isAllowedSyncUrl(t.url)) continue
            arr.put(
                JSONObject()
                    .put("url", t.url.take(SyncConstants.MAX_URL_LEN))
                    .put("title", t.title.take(SyncConstants.MAX_TITLE_LEN))
                    .put("lastActiveMs", t.lastActiveMs),
            )
        }
        return JSONObject().put("tabs", arr).toString().toByteArray(Charsets.UTF_8)
    }

    fun decodeTabsPayload(bytes: ByteArray): List<SyncOpenTab>? {
        val o = parseRoot(bytes) ?: return null
        val arr = o.optJSONArray("tabs") ?: return emptyList()
        val out = ArrayList<SyncOpenTab>(minOf(arr.length(), SyncConstants.MAX_OPEN_TABS))
        for (i in 0 until minOf(arr.length(), SyncConstants.MAX_OPEN_TABS)) {
            val item = arr.optJSONObject(i) ?: continue
            val url = item.optString("url", "").trim()
            if (!SyncIds.isAllowedSyncUrl(url)) continue
            val title = cleanText(item.optString("title", ""), SyncConstants.MAX_TITLE_LEN).ifBlank { url.take(SyncConstants.MAX_TITLE_LEN) }
            out.add(SyncOpenTab(url, title, item.optLong("lastActiveMs", 0L).coerceAtLeast(0L)))
        }
        return out
    }

    fun encodeOutboxPayload(outbox: List<SyncSentTab>): ByteArray {
        val arr = JSONArray()
        for (item in outbox.take(MAX_OUTBOX)) {
            if (!SyncIds.isAllowedSyncUrl(item.url)) continue
            arr.put(
                JSONObject()
                    .put("id", item.id)
                    .put("targetDeviceId", item.targetDeviceId)
                    .put("fromDeviceId", item.fromDeviceId)
                    .put("fromDeviceName", item.fromDeviceName.take(SyncConstants.MAX_DEVICE_NAME_LEN))
                    .put("url", item.url.take(SyncConstants.MAX_URL_LEN))
                    .put("title", item.title.take(SyncConstants.MAX_TITLE_LEN))
                    .put("sentAtMs", item.sentAtMs)
                    .put("expiresAtMs", item.expiresAtMs),
            )
        }
        return JSONObject().put("outbox", arr).toString().toByteArray(Charsets.UTF_8)
    }

    fun decodeOutboxPayload(bytes: ByteArray): List<SyncSentTab>? {
        val o = parseRoot(bytes) ?: return null
        val arr = o.optJSONArray("outbox") ?: return emptyList()
        val out = ArrayList<SyncSentTab>(minOf(arr.length(), MAX_OUTBOX))
        for (i in 0 until minOf(arr.length(), MAX_OUTBOX)) {
            val item = arr.optJSONObject(i) ?: continue
            val id = item.optString("id", "").take(96)
            val target = item.optString("targetDeviceId", "").take(96)
            val fromId = item.optString("fromDeviceId", "").take(96)
            val url = item.optString("url", "").trim()
            if (id.isBlank() || target.isBlank() || fromId.isBlank() || !SyncIds.isAllowedSyncUrl(url)) continue
            val fromName = cleanText(item.optString("fromDeviceName", ""), SyncConstants.MAX_DEVICE_NAME_LEN).ifBlank { "Device" }
            val title = cleanText(item.optString("title", ""), SyncConstants.MAX_TITLE_LEN).ifBlank { url.take(SyncConstants.MAX_TITLE_LEN) }
            out.add(
                SyncSentTab(
                    id = id,
                    targetDeviceId = target,
                    fromDeviceId = fromId,
                    fromDeviceName = fromName,
                    url = url,
                    title = title,
                    sentAtMs = item.optLong("sentAtMs", 0L).coerceAtLeast(0L),
                    expiresAtMs = item.optLong("expiresAtMs", 0L).coerceAtLeast(0L),
                ),
            )
        }
        return out
    }

    private fun cleanText(raw: String, maxLen: Int): String = buildString(minOf(raw.length, maxLen)) {
        for (ch in raw.trim()) {
            if (length >= maxLen) break
            val type = Character.getType(ch)
            if (type != Character.CONTROL.toInt() && type != Character.FORMAT.toInt()) {
                append(ch)
            }
        }
    }.trim()
}
