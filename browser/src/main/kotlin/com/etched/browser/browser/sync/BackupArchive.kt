// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser.sync

import com.etched.browser.browser.AtomicFiles
import com.etched.browser.engineapi.DEFAULT_PROFILE_ID
import com.etched.browser.engineapi.WebAppRecord
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.util.UUID
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

enum class BackupSchedule(val label: String, val intervalMs: Long) {
    MANUAL("Manual", 0L),
    DAILY("Daily", 24L * 60L * 60L * 1000L),
    WEEKLY("Weekly", 7L * 24L * 60L * 60L * 1000L),
}

enum class RestoreMode {
    MERGE,
    REPLACE,
}

data class BackupBookmarkFolder(
    val profileId: String,
    val id: String,
    val name: String,
    val parentId: String? = null,
    val orderKey: String = "",
)

data class BackupBookmark(
    val profileId: String,
    val url: String,
    val title: String,
    val folder: String = "",
    val folderId: String? = null,
    val orderKey: String = "",
    val createdAtMs: Long = 0L,
)

data class BackupShortcut(
    val profileId: String,
    val id: String,
    val url: String,
    val title: String,
    val colorArgb: Int? = null,
    val position: Int = 0,
    val orderKey: String = "",
    val createdAtMs: Long = 0L,
)

data class BackupHistoryEntry(
    val profileId: String,
    val url: String,
    val title: String,
    val visitedAtMs: Long,
    val visitCount: Int = 1,
)

data class BackupHistoryClear(
    val id: String,
    val clearedBeforeMs: Long,
    val hlc: String = "",
)

data class BackupPlacesData(
    val folders: List<BackupBookmarkFolder> = emptyList(),
    val bookmarks: List<BackupBookmark> = emptyList(),
    val shortcuts: List<BackupShortcut> = emptyList(),
    val history: List<BackupHistoryEntry> = emptyList(),
    val historyClears: List<BackupHistoryClear> = emptyList(),
)

data class FullBackupPayload(
    val schemaVersion: Int = BackupArchiveCodec.SCHEMA_VERSION,
    val backupId: String,
    val vaultId: String,
    val createdAtMs: Long,
    val deviceName: String,
    val deviceSnapshot: DeviceBackupSnapshot,
    val places: BackupPlacesData,
)

data class BackupSummaryCounts(
    val profiles: Int,
    val bookmarks: Int,
    val folders: Int,
    val shortcuts: Int,
    val history: Int,
    val openTabs: Int,
    val closedTabs: Int,
    val spaces: Int,
    val webApps: Int,
    val settings: Int,
    val sitePermissions: Int,
    val translationRules: Int,
    val extensions: Int,
) {
    companion object {
        fun fromPayload(payload: FullBackupPayload): BackupSummaryCounts = BackupSummaryCounts(
            profiles = payload.deviceSnapshot.profiles.size,
            bookmarks = payload.places.bookmarks.size,
            folders = payload.places.folders.size,
            shortcuts = payload.places.shortcuts.size,
            history = payload.places.history.size,
            openTabs = payload.deviceSnapshot.openTabs.size,
            closedTabs = payload.deviceSnapshot.closedTabs.size,
            spaces = payload.deviceSnapshot.spaces.size,
            webApps = payload.deviceSnapshot.webApps.size,
            settings = payload.deviceSnapshot.settings.size,
            sitePermissions = payload.deviceSnapshot.sitePermissions.size,
            translationRules = payload.deviceSnapshot.translationLanguageSettings.size +
                payload.deviceSnapshot.translationNeverSites.size,
            extensions = payload.deviceSnapshot.extensions.size,
        )
    }
}

data class AvailableBackupItem(
    val id: String,
    val backendKind: SyncBackendKind,
    val fileName: String,
    val createdAtMs: Long,
    val sizeBytes: Long,
    val label: String,
    val isLegacySync: Boolean = false,
    val legacyDeviceId: String? = null,
)

data class ValidatedBackupPreview(
    val item: AvailableBackupItem,
    val payload: FullBackupPayload,
    val counts: BackupSummaryCounts,
    val warnings: List<String> = emptyList(),
)

/**
 * Versioned, timestamped, AES-256-GCM encrypted backup archive (`EBAK2`).
 * Chunks unlimited history into `backup_history_N` blobs so no entry is ever dropped,
 * authenticates every chunk's SHA-256 inside `backup_manifest`, and strips any
 * private-tab, credential, Mozilla token, or KeyStore secret fields.
 */
object BackupArchiveCodec {
    const val FORMAT_MAGIC = "EBAK2"
    const val SCHEMA_VERSION = 2
    const val HISTORY_CHUNK_SIZE = 2_000
    const val MAX_CHUNKS = 2048
    private val MAGIC_BYTES = FORMAT_MAGIC.toByteArray(Charsets.US_ASCII)
    val BACKUP_FILE_REGEX = Regex("^backup-(\\d+)-([a-zA-Z0-9_-]{4,32})\\.esync$")

    private val FORBIDDEN_SETTINGS_SUBSTRINGS = listOf(
        "token",
        "password",
        "secret",
        "master_key",
        "fxa",
        "mozilla_account",
        "webdav_pass",
        "vault_key",
        "cookie",
        "onboardingcompleted",
        "downloadlocation",
        "showdebugoverlay",
        "translationyandexconsent",
        "privatetablockenabled",
    )

    fun isAllowedSettingKeyForBackup(key: String): Boolean {
        if (key.isBlank() || key.length > 64) return false
        val lower = key.lowercase()
        if (lower == "kb") return false
        return FORBIDDEN_SETTINGS_SUBSTRINGS.none { lower.contains(it) }
    }

    fun sanitizePayload(payload: FullBackupPayload): FullBackupPayload {
        val cleanSnap = payload.deviceSnapshot.copy(
            vaultId = payload.vaultId,
            openTabs = payload.deviceSnapshot.openTabs.filter {
                SyncIds.isAllowedSyncUrl(it.url) || it.url == "about:blank"
            },
            closedTabs = payload.deviceSnapshot.closedTabs.filter {
                SyncIds.isAllowedSyncUrl(it.url)
            },
            settings = payload.deviceSnapshot.settings.filterKeys { isAllowedSettingKeyForBackup(it) },
            webApps = payload.deviceSnapshot.webApps.filter {
                SyncIds.isAllowedSyncUrl(it.startUrl)
            },
            extensions = payload.deviceSnapshot.extensions.filter {
                SyncAmoPolicy.isAllowedAmoListingUrl(it.amoListingUrl)
            },
            essentials = payload.deviceSnapshot.essentials.filter {
                SyncIds.isAllowedSyncUrl(it.url)
            },
        )
        val cleanPlaces = payload.places.copy(
            bookmarks = payload.places.bookmarks.filter { SyncIds.isAllowedSyncUrl(it.url) },
            shortcuts = payload.places.shortcuts.filter { SyncIds.isAllowedSyncUrl(it.url) },
            history = payload.places.history.filter { SyncIds.isAllowedSyncUrl(it.url) },
        )
        return payload.copy(
            schemaVersion = SCHEMA_VERSION,
            backupId = payload.backupId.take(32).ifBlank { "bk" },
            deviceName = payload.deviceName.take(SyncConstants.MAX_DEVICE_NAME_LEN).ifBlank { "Etched" },
            deviceSnapshot = cleanSnap,
            places = cleanPlaces,
        )
    }

    fun encode(rawPayload: FullBackupPayload, masterKey: ByteArray): ByteArray {
        val payload = sanitizePayload(rawPayload)
        val chunkEntries = ArrayList<Pair<String, ByteArray>>()
        val manifestChunkMeta = JSONArray()

        fun addEncryptedChunk(collection: String, plainUtf8: ByteArray) {
            val aad = SyncAad(
                vaultId = payload.vaultId,
                schemaVersion = SCHEMA_VERSION,
                collection = collection,
                deviceId = payload.backupId,
                seq = payload.createdAtMs,
            )
            val blob = SyncCrypto.encryptBlob(plainUtf8, masterKey, aad)
            chunkEntries.add(collection to blob)
            manifestChunkMeta.put(
                JSONObject()
                    .put("collection", collection)
                    .put("sha256", SyncIds.sha256Hex(blob))
                    .put("sizeBytes", blob.size),
            )
        }

        // 1. Core snapshot + places (folders, bookmarks, shortcuts, historyClears)
        val coreJson = encodeCoreJson(payload)
        addEncryptedChunk("backup_core", coreJson)

        // 2. Chunked unlimited history
        val historyChunks = payload.places.history.chunked(HISTORY_CHUNK_SIZE)
        historyChunks.forEachIndexed { idx, chunk ->
            addEncryptedChunk("backup_history_$idx", encodeHistoryChunkJson(chunk))
        }

        // 3. Manifest authenticating every data chunk
        val counts = BackupSummaryCounts.fromPayload(payload)
        val manifestJson = JSONObject()
            .put("format", FORMAT_MAGIC)
            .put("schemaVersion", SCHEMA_VERSION)
            .put("vaultId", payload.vaultId)
            .put("backupId", payload.backupId)
            .put("createdAtMs", payload.createdAtMs)
            .put("deviceName", payload.deviceName)
            .put("bookmarkCount", counts.bookmarks)
            .put("historyCount", counts.history)
            .put("tabCount", counts.openTabs)
            .put("chunks", manifestChunkMeta)
            .toString()
            .toByteArray(Charsets.UTF_8)
        val manifestAad = SyncAad(
            vaultId = payload.vaultId,
            schemaVersion = SCHEMA_VERSION,
            collection = "backup_manifest",
            deviceId = payload.backupId,
            seq = payload.createdAtMs,
        )
        val manifestBlob = SyncCrypto.encryptBlob(manifestJson, masterKey, manifestAad)

        val allOrdered = ArrayList<Pair<String, ByteArray>>(1 + chunkEntries.size).apply {
            add("backup_manifest" to manifestBlob)
            addAll(chunkEntries)
        }
        val idBytes = payload.backupId.toByteArray(Charsets.UTF_8)
        val out = ByteArrayOutputStream()
        out.write(MAGIC_BYTES)
        out.write(ByteBuffer.allocate(2).putShort(SCHEMA_VERSION.toShort()).array())
        out.write(ByteBuffer.allocate(8).putLong(payload.createdAtMs).array())
        out.write(ByteBuffer.allocate(2).putShort(idBytes.size.toShort()).array())
        out.write(idBytes)
        out.write(ByteBuffer.allocate(4).putInt(allOrdered.size).array())
        for ((colName, blob) in allOrdered) {
            val colBytes = colName.toByteArray(Charsets.UTF_8)
            out.write(ByteBuffer.allocate(2).putShort(colBytes.size.toShort()).array())
            out.write(colBytes)
            out.write(ByteBuffer.allocate(4).putInt(blob.size).array())
            out.write(blob)
        }
        return out.toByteArray()
    }

    fun decodeAndValidate(
        bytes: ByteArray,
        expectedVaultId: String,
        masterKey: ByteArray,
        expectedFileName: String? = null,
    ): Result<FullBackupPayload> {
        if (bytes.size < MAGIC_BYTES.size + 2 + 8 + 2 + 4) {
            return Result.failure(IllegalArgumentException("Backup file is incomplete or truncated."))
        }
        for (i in MAGIC_BYTES.indices) {
            if (bytes[i] != MAGIC_BYTES[i]) {
                return Result.failure(IllegalArgumentException("Unsupported or corrupt backup file."))
            }
        }
        val buf = ByteBuffer.wrap(bytes)
        buf.position(MAGIC_BYTES.size)
        val version = buf.short.toInt() and 0xFFFF
        if (version != SCHEMA_VERSION) {
            return Result.failure(IllegalArgumentException("Unsupported backup version ($version)."))
        }
        val createdAtMs = buf.long
        if (createdAtMs < 0L) {
            return Result.failure(IllegalArgumentException("Backup header timestamp is invalid."))
        }
        val idLen = buf.short.toInt() and 0xFFFF
        if (idLen <= 0 || idLen > 64 || buf.remaining() < idLen + 4) {
            return Result.failure(IllegalArgumentException("Backup header is corrupt."))
        }
        val idBytes = ByteArray(idLen)
        buf.get(idBytes)
        val backupId = String(idBytes, Charsets.UTF_8)
        if (expectedFileName != null) {
            val m = BACKUP_FILE_REGEX.matchEntire(expectedFileName)
            if (m != null) {
                val fileTs = m.groupValues[1].toLongOrNull()
                val fileId = m.groupValues[2]
                if (fileTs != createdAtMs || fileId != backupId) {
                    return Result.failure(IllegalArgumentException("Backup metadata does not match filename."))
                }
            }
        }
        val chunkCount = buf.int
        if (chunkCount < 2 || chunkCount > MAX_CHUNKS) {
            return Result.failure(IllegalArgumentException("Backup chunk count is invalid."))
        }
        val rawChunks = LinkedHashMap<String, ByteArray>(chunkCount)
        repeat(chunkCount) {
            if (buf.remaining() < 2) {
                return Result.failure(IllegalArgumentException("Backup file is truncated."))
            }
            val nameLen = buf.short.toInt() and 0xFFFF
            if (nameLen <= 0 || nameLen > 128 || buf.remaining() < nameLen + 4) {
                return Result.failure(IllegalArgumentException("Backup chunk header is invalid."))
            }
            val nameBytes = ByteArray(nameLen)
            buf.get(nameBytes)
            val colName = String(nameBytes, Charsets.UTF_8)
            if (rawChunks.containsKey(colName)) {
                return Result.failure(IllegalArgumentException("Duplicate backup chunk '$colName'."))
            }
            val blobLen = buf.int
            if (blobLen <= 0 || blobLen > buf.remaining()) {
                return Result.failure(IllegalArgumentException("Backup file is incomplete or truncated."))
            }
            val blob = ByteArray(blobLen)
            buf.get(blob)
            rawChunks[colName] = blob
        }
        if (buf.hasRemaining()) {
            return Result.failure(IllegalArgumentException("Backup file has unexpected trailing bytes."))
        }

        val manifestBlob = rawChunks["backup_manifest"]
            ?: return Result.failure(IllegalArgumentException("Backup manifest is missing."))
        val manifestPlain = SyncCrypto.decryptBlob(
            manifestBlob,
            masterKey,
            SyncAad(
                vaultId = expectedVaultId,
                schemaVersion = SCHEMA_VERSION,
                collection = "backup_manifest",
                deviceId = backupId,
                seq = createdAtMs,
            ),
        ) ?: return Result.failure(IllegalArgumentException("Could not decrypt backup. Check your passphrase."))

        val manifestObj = runCatching { JSONObject(manifestPlain.toString(Charsets.UTF_8)) }.getOrNull()
            ?: return Result.failure(IllegalArgumentException("Backup manifest is malformed."))
        if (manifestObj.optString("format") != FORMAT_MAGIC ||
            manifestObj.optInt("schemaVersion", -1) != SCHEMA_VERSION ||
            manifestObj.optString("vaultId") != expectedVaultId ||
            manifestObj.optString("backupId") != backupId ||
            manifestObj.optLong("createdAtMs", -1L) != createdAtMs
        ) {
            return Result.failure(IllegalArgumentException("Backup manifest validation failed."))
        }
        val deviceName = manifestObj.optString("deviceName", "Etched").take(SyncConstants.MAX_DEVICE_NAME_LEN)
        val manifestChunks = manifestObj.optJSONArray("chunks")
            ?: return Result.failure(IllegalArgumentException("Backup manifest chunk list is missing."))
        if (manifestChunks.length() + 1 != rawChunks.size) {
            return Result.failure(IllegalArgumentException("Backup is missing one or more encrypted chunks."))
        }

        var corePlain: ByteArray? = null
        val historyMap = sortedMapOf<Int, List<BackupHistoryEntry>>()
        for (i in 0 until manifestChunks.length()) {
            val item = manifestChunks.optJSONObject(i)
                ?: return Result.failure(IllegalArgumentException("Backup manifest entry is invalid."))
            val col = item.optString("collection", "")
            val expectedSha = item.optString("sha256", "")
            val expectedSize = item.optInt("sizeBytes", -1)
            val blob = rawChunks[col]
                ?: return Result.failure(IllegalArgumentException("Backup chunk '$col' is missing."))
            if (blob.size != expectedSize || SyncIds.sha256Hex(blob) != expectedSha) {
                return Result.failure(IllegalArgumentException("Backup integrity check failed for '$col'."))
            }
            val plain = SyncCrypto.decryptBlob(
                blob,
                masterKey,
                SyncAad(
                    vaultId = expectedVaultId,
                    schemaVersion = SCHEMA_VERSION,
                    collection = col,
                    deviceId = backupId,
                    seq = createdAtMs,
                ),
            ) ?: return Result.failure(IllegalArgumentException("Failed to decrypt backup chunk '$col'."))

            when {
                col == "backup_core" -> corePlain = plain
                col.startsWith("backup_history_") -> {
                    val idx = col.removePrefix("backup_history_").toIntOrNull()
                        ?: return Result.failure(IllegalArgumentException("Invalid history chunk '$col'."))
                    val parsed = decodeHistoryChunkJson(plain)
                        ?: return Result.failure(IllegalArgumentException("Corrupt history chunk '$col'."))
                    historyMap[idx] = parsed
                }
                else -> return Result.failure(IllegalArgumentException("Unknown backup chunk '$col'."))
            }
        }

        val coreBytes = corePlain
            ?: return Result.failure(IllegalArgumentException("Backup core data is missing."))
        val (deviceSnap, corePlaces) = decodeCoreJson(coreBytes, expectedVaultId)
            ?: return Result.failure(IllegalArgumentException("Backup core data is corrupt."))
        val allHistory = ArrayList<BackupHistoryEntry>()
        for (idx in 0 until historyMap.size) {
            val chunk = historyMap[idx]
                ?: return Result.failure(IllegalArgumentException("History chunk $idx is missing."))
            allHistory.addAll(chunk)
        }
        return Result.success(
            FullBackupPayload(
                schemaVersion = SCHEMA_VERSION,
                backupId = backupId,
                vaultId = expectedVaultId,
                createdAtMs = createdAtMs,
                deviceName = deviceName,
                deviceSnapshot = deviceSnap,
                places = corePlaces.copy(history = allHistory),
            ),
        )
    }

    internal fun encodeCoreJson(payload: FullBackupPayload): ByteArray {
        val snapBytes = DeviceBackupCodec.encode(payload.deviceSnapshot)
        val snapObj = JSONObject(snapBytes.toString(Charsets.UTF_8))
        val root = JSONObject()
            .put("deviceSnapshot", snapObj)
            .put(
                "folders",
                JSONArray().apply {
                    payload.places.folders.forEach { f ->
                        put(
                            JSONObject()
                                .put("profileId", f.profileId)
                                .put("id", f.id)
                                .put("name", f.name)
                                .apply { if (f.parentId != null) put("parentId", f.parentId) }
                                .put("orderKey", f.orderKey),
                        )
                    }
                },
            )
            .put(
                "bookmarks",
                JSONArray().apply {
                    payload.places.bookmarks.forEach { b ->
                        put(
                            JSONObject()
                                .put("profileId", b.profileId)
                                .put("url", b.url)
                                .put("title", b.title)
                                .put("folder", b.folder)
                                .apply { if (b.folderId != null) put("folderId", b.folderId) }
                                .put("orderKey", b.orderKey)
                                .put("createdAtMs", b.createdAtMs),
                        )
                    }
                },
            )
            .put(
                "shortcuts",
                JSONArray().apply {
                    payload.places.shortcuts.forEach { s ->
                        put(
                            JSONObject()
                                .put("profileId", s.profileId)
                                .put("id", s.id)
                                .put("url", s.url)
                                .put("title", s.title)
                                .apply { if (s.colorArgb != null) put("colorArgb", s.colorArgb) }
                                .put("position", s.position)
                                .put("orderKey", s.orderKey)
                                .put("createdAtMs", s.createdAtMs),
                        )
                    }
                },
            )
            .put(
                "historyClears",
                JSONArray().apply {
                    payload.places.historyClears.forEach { c ->
                        put(
                            JSONObject()
                                .put("id", c.id)
                                .put("clearedBeforeMs", c.clearedBeforeMs)
                                .put("hlc", c.hlc),
                        )
                    }
                },
            )
        return root.toString().toByteArray(Charsets.UTF_8)
    }

    internal fun decodeCoreJson(bytes: ByteArray, expectedVaultId: String): Pair<DeviceBackupSnapshot, BackupPlacesData>? {
        val root = runCatching { JSONObject(bytes.toString(Charsets.UTF_8)) }.getOrNull() ?: return null
        val snapObj = root.optJSONObject("deviceSnapshot") ?: return null
        val deviceSnap = DeviceBackupCodec.decode(snapObj.toString().toByteArray(Charsets.UTF_8))
            ?: return null
        if (deviceSnap.vaultId != expectedVaultId) return null

        val folders = ArrayList<BackupBookmarkFolder>()
        root.optJSONArray("folders")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id", "").take(64).ifBlank { continue }
                val name = o.optString("name", "").take(SyncConstants.MAX_FOLDER_NAME_LEN).ifBlank { continue }
                folders.add(
                    BackupBookmarkFolder(
                        profileId = if (!o.has("profileId")) DEFAULT_PROFILE_ID else o.optString("profileId", "").take(64).trim(),
                        id = id,
                        name = name,
                        parentId = o.optString("parentId", "").take(64).ifBlank { null },
                        orderKey = o.optString("orderKey", "").take(128),
                    ),
                )
            }
        }

        val bookmarks = ArrayList<BackupBookmark>()
        root.optJSONArray("bookmarks")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val url = o.optString("url", "").take(SyncConstants.MAX_URL_LEN)
                if (!SyncIds.isAllowedSyncUrl(url)) continue
                bookmarks.add(
                    BackupBookmark(
                        profileId = if (!o.has("profileId")) DEFAULT_PROFILE_ID else o.optString("profileId", "").take(64).trim(),
                        url = url,
                        title = o.optString("title", "").take(SyncConstants.MAX_TITLE_LEN),
                        folder = o.optString("folder", "").take(256),
                        folderId = o.optString("folderId", "").take(64).ifBlank { null },
                        orderKey = o.optString("orderKey", "").take(128),
                        createdAtMs = o.optLong("createdAtMs", 0L).coerceAtLeast(0L),
                    ),
                )
            }
        }

        val shortcuts = ArrayList<BackupShortcut>()
        root.optJSONArray("shortcuts")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val url = o.optString("url", "").take(SyncConstants.MAX_URL_LEN)
                if (!SyncIds.isAllowedSyncUrl(url)) continue
                val id = o.optString("id", "").take(64).ifBlank { continue }
                shortcuts.add(
                    BackupShortcut(
                        profileId = if (!o.has("profileId")) DEFAULT_PROFILE_ID else o.optString("profileId", "").take(64).trim(),
                        id = id,
                        url = url,
                        title = o.optString("title", "").take(SyncConstants.MAX_TITLE_LEN),
                        colorArgb = if (o.has("colorArgb") && !o.isNull("colorArgb")) o.optInt("colorArgb") else null,
                        position = o.optInt("position", i).coerceAtLeast(0),
                        orderKey = o.optString("orderKey", "").take(128),
                        createdAtMs = o.optLong("createdAtMs", 0L).coerceAtLeast(0L),
                    ),
                )
            }
        }

        val clears = ArrayList<BackupHistoryClear>()
        root.optJSONArray("historyClears")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id", "").take(64).ifBlank { continue }
                clears.add(
                    BackupHistoryClear(
                        id = id,
                        clearedBeforeMs = o.optLong("clearedBeforeMs", 0L).coerceAtLeast(0L),
                        hlc = o.optString("hlc", "").take(64),
                    ),
                )
            }
        }

        return deviceSnap to BackupPlacesData(
            folders = folders,
            bookmarks = bookmarks,
            shortcuts = shortcuts,
            history = emptyList(),
            historyClears = clears,
        )
    }

    private fun encodeHistoryChunkJson(entries: List<BackupHistoryEntry>): ByteArray {
        val arr = JSONArray()
        for (h in entries) {
            arr.put(
                JSONObject()
                    .put("profileId", h.profileId)
                    .put("url", h.url)
                    .put("title", h.title)
                    .put("visitedAtMs", h.visitedAtMs)
                    .put("visitCount", h.visitCount.coerceAtLeast(1)),
            )
        }
        return arr.toString().toByteArray(Charsets.UTF_8)
    }

    private fun decodeHistoryChunkJson(bytes: ByteArray): List<BackupHistoryEntry>? {
        val arr = runCatching { JSONArray(bytes.toString(Charsets.UTF_8)) }.getOrNull() ?: return null
        val out = ArrayList<BackupHistoryEntry>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val url = o.optString("url", "").take(SyncConstants.MAX_URL_LEN)
            if (!SyncIds.isAllowedSyncUrl(url)) continue
            out.add(
                BackupHistoryEntry(
                    profileId = if (!o.has("profileId")) DEFAULT_PROFILE_ID else o.optString("profileId", "").take(64).trim(),
                    url = url,
                    title = o.optString("title", "").take(SyncConstants.MAX_TITLE_LEN),
                    visitedAtMs = o.optLong("visitedAtMs", 0L).coerceAtLeast(0L),
                    visitCount = o.optInt("visitCount", 1).coerceAtLeast(1),
                ),
            )
        }
        return out
    }
}

/**
 * Saves an automatic local safety snapshot before any restore mutates local state.
 * Fails closed if the snapshot cannot be written and verified.
 */
class LocalPreRestoreSnapshotStore(
    filesDir: File,
    private val keepLastN: Int = 3,
) {
    private val dir = File(filesDir, "pre_restore_snapshots")

    fun saveSnapshot(rawPayload: FullBackupPayload): File {
        val payload = BackupArchiveCodec.sanitizePayload(rawPayload)
        dir.mkdirs()
        val id = payload.backupId.ifBlank { UUID.randomUUID().toString().replace("-", "").take(8) }
        val target = File(dir, "pre-restore-${payload.createdAtMs}-$id.json.gz")
        val root = JSONObject()
            .put("backupId", id)
            .put("vaultId", payload.vaultId)
            .put("createdAtMs", payload.createdAtMs)
            .put("deviceName", payload.deviceName)
            .put("core", JSONObject(BackupArchiveCodec.encodeCoreJson(payload).toString(Charsets.UTF_8)))
            .put(
                "history",
                JSONArray().apply {
                    payload.places.history.forEach { h ->
                        put(
                            JSONObject()
                                .put("profileId", h.profileId)
                                .put("url", h.url)
                                .put("title", h.title)
                                .put("visitedAtMs", h.visitedAtMs)
                                .put("visitCount", h.visitCount),
                        )
                    }
                },
            )
        val compressed = ByteArrayOutputStream().use { bos ->
            GZIPOutputStream(bos).use { gz ->
                gz.write(root.toString().toByteArray(Charsets.UTF_8))
            }
            bos.toByteArray()
        }
        AtomicFiles.writeBytes(target) { it.write(compressed) }
        if (!target.isFile || readSnapshot(target) == null) {
            throw IllegalStateException("Could not verify pre-restore safety backup.")
        }
        pruneOldSnapshots()
        return target
    }

    fun listSnapshots(): List<File> =
        dir.listFiles()
            ?.filter { it.isFile && it.name.startsWith("pre-restore-") && it.name.endsWith(".json.gz") }
            ?.sortedByDescending { it.name }
            .orEmpty()

    fun readSnapshot(file: File): FullBackupPayload? = runCatching {
        val raw = GZIPInputStream(ByteArrayInputStream(file.readBytes())).use { it.readBytes() }
        val root = JSONObject(raw.toString(Charsets.UTF_8))
        val vaultId = root.optString("vaultId", "").ifBlank { return@runCatching null }
        val backupId = root.optString("backupId", "").ifBlank { return@runCatching null }
        val createdAtMs = root.optLong("createdAtMs", 0L)
        val deviceName = root.optString("deviceName", "Etched")
        val coreObj = root.optJSONObject("core") ?: return@runCatching null
        val (snap, places) = BackupArchiveCodec.decodeCoreJson(
            coreObj.toString().toByteArray(Charsets.UTF_8),
            vaultId,
        ) ?: return@runCatching null
        val histArr = root.optJSONArray("history") ?: JSONArray()
        val hist = ArrayList<BackupHistoryEntry>(histArr.length())
        for (i in 0 until histArr.length()) {
            val o = histArr.optJSONObject(i) ?: continue
            val url = o.optString("url", "")
            if (!SyncIds.isAllowedSyncUrl(url)) continue
            hist.add(
                BackupHistoryEntry(
                    profileId = if (!o.has("profileId")) DEFAULT_PROFILE_ID else o.optString("profileId", "").trim(),
                    url = url,
                    title = o.optString("title", ""),
                    visitedAtMs = o.optLong("visitedAtMs", 0L),
                    visitCount = o.optInt("visitCount", 1),
                ),
            )
        }
        FullBackupPayload(
            schemaVersion = BackupArchiveCodec.SCHEMA_VERSION,
            backupId = backupId,
            vaultId = vaultId,
            createdAtMs = createdAtMs,
            deviceName = deviceName,
            deviceSnapshot = snap,
            places = places.copy(history = hist),
        )
    }.getOrNull()

    private fun pruneOldSnapshots() {
        val files = listSnapshots()
        if (files.size <= keepLastN) return
        files.drop(keepLastN).forEach { runCatching { it.delete() } }
    }
}

data class BackupPlacesApplyCounts(
    val profiles: Int = 0,
    val folders: Int = 0,
    val bookmarks: Int = 0,
    val shortcuts: Int = 0,
    val history: Int = 0,
    val webApps: Int = 0,
    val skippedUnknownProfile: Int = 0,
)
