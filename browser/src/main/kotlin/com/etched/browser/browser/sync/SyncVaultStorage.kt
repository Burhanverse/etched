// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Petal (https://github.com/shreyagarwal72/petal), GPL-3.0-or-later

package com.etched.browser.browser.sync

import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

data class PeerCursor(
    val lastSeq: Long,
    val manifestSha256: String,
)

enum class PeerReadStatus {
    OK,
    UNCHANGED_SKIPPED,
    PARTIAL_RETRY_LATER,
    STILL_SYNCING,
    ROLLBACK_DETECTED,
    CORRUPT_SKIPPED,
}

data class PeerDeviceData(
    val device: SyncDeviceInfo,
    val seq: Long,
    val manifestSha256: String,
    val snapshot: SyncLocalSnapshot,
    val openTabs: List<SyncOpenTab>,
    val incomingSentTabs: List<SyncSentTab>,
)

data class PeerReadResult(
    val deviceId: String,
    val status: PeerReadStatus,
    val data: PeerDeviceData? = null,
)

/**
 * Per-device folder storage over [SyncFolderBackend]:
 * - `EtchedSync/vault.meta.esync`
 * - `EtchedSync/devices/<deviceId>/manifest.<seq>.esync`
 * - `EtchedSync/devices/<deviceId>/{bookmarks,settings,history-YYYY-MM,tabs,outbox}.<seq>.esync`
 *
 * Writes `.tmp`, verifies size + SHA-256, renames to live name, commits `manifest.<seq>.esync` last,
 * and deletes old `<oldSeq>` files only AFTER the new manifest is committed.
 */
class SyncVaultStorage(private val backend: SyncFolderBackend) {

    fun openOrCreateVault(
        passphrase: CharArray,
        nowMs: Long,
        iterations: Int = SyncCrypto.PBKDF2_ITERATIONS,
    ): Pair<VaultMeta, ByteArray>? {
        backend.mkdirs(ROOT_DIR)
        val existingStat = backend.stat(VAULT_META_PATH)
        if (existingStat != null) {
            if (existingStat.sizeBytes == 0L) {
                throw SyncStorageException.StillSyncing("Vault metadata is still syncing.")
            }
            val bytes = backend.readBytes(VAULT_META_PATH)
                ?: throw SyncStorageException.StillSyncing("Vault metadata couldn't be read yet.")
            if (bytes.isEmpty()) {
                throw SyncStorageException.StillSyncing("Vault metadata is still downloading.")
            }
            val json = runCatching { JSONObject(bytes.toString(Charsets.UTF_8)) }.getOrNull()
                ?: throw SyncStorageException.VaultCorrupt("Sync vault metadata is invalid.")
            val meta = VaultMeta.fromJson(json)
                ?: throw SyncStorageException.VaultCorrupt("Sync vault metadata is unsupported or damaged.")
            val masterKey = SyncCrypto.verifyPassphrase(meta, passphrase) ?: return null
            return meta to masterKey
        }

        val vaultId = UUID.randomUUID().toString()
        val (meta, masterKey) = SyncCrypto.createVaultMeta(passphrase, vaultId, nowMs, iterations)
        val metaBytes = meta.toJson().toString().toByteArray(Charsets.UTF_8)
        writeVerifiedAtomic(ROOT_DIR, VAULT_META_NAME, metaBytes)
        return meta to masterKey
    }

    fun readVaultMeta(): VaultMeta? {
        val existingStat = backend.stat(VAULT_META_PATH) ?: return null
        if (existingStat.sizeBytes == 0L) {
            throw SyncStorageException.StillSyncing("Vault metadata is still syncing.")
        }
        val bytes = backend.readBytes(VAULT_META_PATH)
            ?: throw SyncStorageException.StillSyncing("Vault metadata couldn't be read.")
        if (bytes.isEmpty()) {
            throw SyncStorageException.StillSyncing("Vault metadata is still downloading.")
        }
        val json = runCatching { JSONObject(bytes.toString(Charsets.UTF_8)) }.getOrNull()
            ?: throw SyncStorageException.VaultCorrupt("Sync vault metadata is invalid.")
        return VaultMeta.fromJson(json)
            ?: throw SyncStorageException.VaultCorrupt("Sync vault metadata is invalid.")
    }

    fun replaceVaultMetaAtomic(newMeta: VaultMeta) {
        backend.mkdirs(ROOT_DIR)
        val newBytes = newMeta.toJson().toString().toByteArray(Charsets.UTF_8)
        val expectedSha = SyncIds.sha256Hex(newBytes)
        val newTmpName = "$VAULT_META_NAME.new"
        val newTmpPath = "$ROOT_DIR/$newTmpName"
        val bakName = "$VAULT_META_NAME.bak"
        val bakPath = "$ROOT_DIR/$bakName"

        backend.writeBytes(newTmpPath, newBytes)
        val readNew = backend.readBytes(newTmpPath)
        if (readNew == null || readNew.size != newBytes.size || SyncIds.sha256Hex(readNew) != expectedSha) {
            backend.delete(newTmpPath)
            throw SyncStorageException.WriteFailed("Verification failed for $newTmpName")
        }

        val hadLive = backend.stat(VAULT_META_PATH) != null
        var backedUp = false
        if (hadLive) {
            backend.delete(bakPath)
            backedUp = backend.rename(VAULT_META_PATH, bakName)
            if (!backedUp) {
                backend.delete(VAULT_META_PATH)
            }
        }

        if (!backend.rename(newTmpPath, VAULT_META_NAME)) {
            if (backedUp) backend.rename(bakPath, VAULT_META_NAME)
            backend.delete(newTmpPath)
            throw SyncStorageException.WriteFailed("Atomic rename failed for $VAULT_META_NAME")
        }

        val liveBytes = backend.readBytes(VAULT_META_PATH)
        if (liveBytes == null || liveBytes.size != newBytes.size || SyncIds.sha256Hex(liveBytes) != expectedSha) {
            if (backedUp) {
                backend.delete(VAULT_META_PATH)
                backend.rename(bakPath, VAULT_META_NAME)
            }
            throw SyncStorageException.WriteFailed("Post-rename verification failed for $VAULT_META_NAME")
        }
        if (backedUp) backend.delete(bakPath)
    }

    fun verifyExistingVault(passphrase: CharArray): Pair<VaultMeta, ByteArray>? {
        val meta = readVaultMeta()
            ?: throw SyncStorageException.FolderUnavailable("No Etched Sync vault found in this folder.")
        val masterKey = SyncCrypto.verifyPassphrase(meta, passphrase) ?: return null
        return meta to masterKey
    }

    fun writeDeviceCommit(
        vaultId: String,
        masterKey: ByteArray,
        deviceId: String,
        deviceName: String,
        seq: Long,
        nowMs: Long,
        snapshot: SyncLocalSnapshot,
        includeHistory: Boolean,
        includeTabs: Boolean,
    ): String {
        val devDir = "$DEVICES_DIR/$deviceId"
        backend.mkdirs(devDir)
        val existingEntries = backend.list(devDir)

        val stagedCollections = ArrayList<Pair<ManifestCollectionEntry, ByteArray>>()
        fun addEncryptedCollection(collection: String, baseName: String, plainBytes: ByteArray) {
            val aad = SyncAad(
                vaultId = vaultId,
                schemaVersion = SyncConstants.SCHEMA_VERSION,
                collection = collection,
                deviceId = deviceId,
                seq = seq,
            )
            val encrypted = SyncCrypto.encryptBlob(plainBytes, masterKey, aad)
            val fileName = "$baseName.$seq.esync"
            stagedCollections.add(
                ManifestCollectionEntry(
                    fileName = fileName,
                    collection = collection,
                    sizeBytes = encrypted.size.toLong(),
                    sha256 = SyncIds.sha256Hex(encrypted),
                ) to encrypted,
            )
        }

        // 1. Bookmarks + folders + shortcuts
        addEncryptedCollection(
            collection = "bookmarks",
            baseName = "bookmarks",
            plainBytes = SyncSerializer.encodeBookmarksPayload(snapshot.folders, snapshot.bookmarks, snapshot.shortcuts),
        )
        // 2. Settings
        addEncryptedCollection(
            collection = "settings",
            baseName = "settings",
            plainBytes = SyncSerializer.encodeSettingsPayload(snapshot.settings),
        )
        // 3. History partitioned by YYYY-MM (UTC)
        if (includeHistory) {
            val byMonth = snapshot.history.groupBy { yearMonthUtc(it.visitedAtMs.coerceAtLeast(0L)) }
            val months = byMonth.keys.toMutableSet()
            if (snapshot.historyClears.isNotEmpty() && months.isEmpty()) {
                months.add(yearMonthUtc(nowMs))
            }
            val sortedMonths = months.sorted()
            sortedMonths.forEachIndexed { idx, ym ->
                val col = "history-$ym"
                val clearsForBucket = if (idx == sortedMonths.lastIndex) snapshot.historyClears else emptyList()
                addEncryptedCollection(
                    collection = col,
                    baseName = col,
                    plainBytes = SyncSerializer.encodeHistoryPayload(byMonth[ym].orEmpty(), clearsForBucket),
                )
            }
        }
        // 4. Open tabs
        if (includeTabs) {
            addEncryptedCollection(
                collection = "tabs",
                baseName = "tabs",
                plainBytes = SyncSerializer.encodeTabsPayload(snapshot.openTabs),
            )
        }
        // 5. Outbox (Send to device)
        if (snapshot.outbox.isNotEmpty()) {
            addEncryptedCollection(
                collection = "outbox",
                baseName = "outbox",
                plainBytes = SyncSerializer.encodeOutboxPayload(snapshot.outbox),
            )
        }

        // Write and verify every collection file BEFORE writing manifest.<seq>.esync.
        for ((entry, encryptedBytes) in stagedCollections) {
            writeVerifiedAtomic(devDir, entry.fileName, encryptedBytes)
        }

        // Commit manifest LAST.
        val manifest = DeviceManifest(
            schemaVersion = SyncConstants.SCHEMA_VERSION,
            vaultId = vaultId,
            deviceId = deviceId,
            deviceName = deviceName,
            seq = seq,
            updatedAtMs = nowMs,
            files = stagedCollections.map { it.first },
        )
        val manifestAad = SyncAad(
            vaultId = vaultId,
            schemaVersion = SyncConstants.SCHEMA_VERSION,
            collection = "manifest",
            deviceId = deviceId,
            seq = seq,
        )
        val encryptedManifest = SyncCrypto.encryptBlob(SyncSerializer.encodeManifest(manifest), masterKey, manifestAad)
        val manifestName = "manifest.$seq.esync"
        writeVerifiedAtomic(devDir, manifestName, encryptedManifest)
        val manifestSha = SyncIds.sha256Hex(encryptedManifest)

        // ONLY AFTER the new manifest is committed, delete old sequence files and any leftover .tmp files.
        val liveNames = stagedCollections.map { it.first.fileName }.toSet() + manifestName
        for (old in existingEntries) {
            if (old.isDirectory) continue
            if (old.name in liveNames) continue
            if (VALID_FILE_REGEX.matches(old.name) || old.name.endsWith(".tmp")) {
                backend.delete("$devDir/${old.name}")
            }
        }
        return manifestSha
    }

    fun readPeers(
        vaultId: String,
        masterKey: ByteArray,
        ownDeviceId: String,
        peerCursors: Map<String, PeerCursor>,
    ): List<PeerReadResult> {
        val deviceDirs = backend.list(DEVICES_DIR).filter { it.isDirectory }
        val results = ArrayList<PeerReadResult>()
        for (dir in deviceDirs) {
            val peerId = dir.name
            if (peerId == ownDeviceId) continue
            results.add(readSinglePeer(vaultId, masterKey, peerId, peerCursors[peerId]))
        }
        return results
    }

    private fun readSinglePeer(
        vaultId: String,
        masterKey: ByteArray,
        peerId: String,
        cursor: PeerCursor?,
    ): PeerReadResult {
        val devDir = "$DEVICES_DIR/$peerId"
        val entries = backend.list(devDir)
        val entryByName = entries.filter { !it.isDirectory }.associateBy { it.name }

        // Select highest strict manifest.<seq>.esync (ignoring conflict copies and .tmp).
        var bestManifestEntry: SyncFileEntry? = null
        var bestSeq = -1L
        for (entry in entryByName.values) {
            val match = VALID_FILE_REGEX.matchEntire(entry.name) ?: continue
            if (match.groupValues[1] != "manifest") continue
            val seq = match.groupValues[2].toLongOrNull() ?: continue
            if (seq > bestSeq) {
                bestSeq = seq
                bestManifestEntry = entry
            }
        }
        val manifestEntry = bestManifestEntry ?: return PeerReadResult(peerId, PeerReadStatus.PARTIAL_RETRY_LATER)
        if (cursor != null && bestSeq < cursor.lastSeq) {
            return PeerReadResult(peerId, PeerReadStatus.ROLLBACK_DETECTED)
        }
        if (manifestEntry.sizeBytes == 0L) {
            return PeerReadResult(peerId, PeerReadStatus.STILL_SYNCING)
        }

        val manifestBytes = backend.readBytes("$devDir/${manifestEntry.name}")
            ?: return PeerReadResult(peerId, PeerReadStatus.PARTIAL_RETRY_LATER)
        if (manifestBytes.isEmpty()) {
            return PeerReadResult(peerId, PeerReadStatus.STILL_SYNCING)
        }
        val manifestSha = SyncIds.sha256Hex(manifestBytes)
        if (cursor != null && bestSeq == cursor.lastSeq && manifestSha == cursor.manifestSha256) {
            return PeerReadResult(peerId, PeerReadStatus.UNCHANGED_SKIPPED)
        }

        val manifestAad = SyncAad(
            vaultId = vaultId,
            schemaVersion = SyncConstants.SCHEMA_VERSION,
            collection = "manifest",
            deviceId = peerId,
            seq = bestSeq,
        )
        val manifestPlain = runCatching { SyncCrypto.decryptBlob(manifestBytes, masterKey, manifestAad) }.getOrNull()
            ?: return PeerReadResult(peerId, PeerReadStatus.CORRUPT_SKIPPED)
        val manifest = SyncSerializer.decodeManifest(manifestPlain)
            ?: return PeerReadResult(peerId, PeerReadStatus.CORRUPT_SKIPPED)
        if (manifest.vaultId != vaultId || manifest.deviceId != peerId || manifest.seq != bestSeq) {
            return PeerReadResult(peerId, PeerReadStatus.CORRUPT_SKIPPED)
        }

        val folders = ArrayList<SyncBookmarkFolder>()
        val bookmarks = ArrayList<SyncBookmark>()
        val shortcuts = ArrayList<SyncShortcut>()
        val history = ArrayList<SyncHistoryEntry>()
        val historyClears = ArrayList<SyncHistoryClear>()
        val settings = LinkedHashMap<String, SyncSettingChange>()
        val openTabs = ArrayList<SyncOpenTab>()
        val incomingSent = ArrayList<SyncSentTab>()

        for (item in manifest.files) {
            if (!VALID_FILE_REGEX.matches(item.fileName)) {
                return PeerReadResult(peerId, PeerReadStatus.CORRUPT_SKIPPED)
            }
            val fileStat = entryByName[item.fileName]
                ?: return PeerReadResult(peerId, PeerReadStatus.PARTIAL_RETRY_LATER)
            if (fileStat.sizeBytes == 0L) {
                return PeerReadResult(peerId, PeerReadStatus.STILL_SYNCING)
            }
            val fileBytes = backend.readBytes("$devDir/${item.fileName}")
                ?: return PeerReadResult(peerId, PeerReadStatus.PARTIAL_RETRY_LATER)
            if (fileBytes.isEmpty()) {
                return PeerReadResult(peerId, PeerReadStatus.STILL_SYNCING)
            }
            if (fileBytes.size.toLong() != item.sizeBytes || SyncIds.sha256Hex(fileBytes) != item.sha256) {
                return PeerReadResult(peerId, PeerReadStatus.PARTIAL_RETRY_LATER)
            }
            val colAad = SyncAad(
                vaultId = vaultId,
                schemaVersion = SyncConstants.SCHEMA_VERSION,
                collection = item.collection,
                deviceId = peerId,
                seq = bestSeq,
            )
            val plain = runCatching { SyncCrypto.decryptBlob(fileBytes, masterKey, colAad) }.getOrNull()
                ?: return PeerReadResult(peerId, PeerReadStatus.CORRUPT_SKIPPED)

            when {
                item.collection == "bookmarks" -> {
                    val decoded = SyncSerializer.decodeBookmarksPayload(plain)
                        ?: return PeerReadResult(peerId, PeerReadStatus.CORRUPT_SKIPPED)
                    folders.addAll(decoded.first)
                    bookmarks.addAll(decoded.second)
                    shortcuts.addAll(decoded.third)
                }
                item.collection == "settings" -> {
                    val decoded = SyncSerializer.decodeSettingsPayload(plain)
                        ?: return PeerReadResult(peerId, PeerReadStatus.CORRUPT_SKIPPED)
                    settings.putAll(decoded)
                }
                item.collection.startsWith("history-") -> {
                    val decoded = SyncSerializer.decodeHistoryPayload(plain)
                        ?: return PeerReadResult(peerId, PeerReadStatus.CORRUPT_SKIPPED)
                    history.addAll(decoded.first)
                    historyClears.addAll(decoded.second)
                }
                item.collection == "tabs" -> {
                    val decoded = SyncSerializer.decodeTabsPayload(plain)
                        ?: return PeerReadResult(peerId, PeerReadStatus.CORRUPT_SKIPPED)
                    openTabs.addAll(decoded)
                }
                item.collection == "outbox" -> {
                    val decoded = SyncSerializer.decodeOutboxPayload(plain)
                        ?: return PeerReadResult(peerId, PeerReadStatus.CORRUPT_SKIPPED)
                    incomingSent.addAll(decoded)
                }
            }
        }

        val snapshot = SyncLocalSnapshot(
            folders = folders,
            bookmarks = bookmarks,
            shortcuts = shortcuts,
            history = history,
            historyClears = historyClears,
            settings = settings,
            openTabs = openTabs,
        )
        return PeerReadResult(
            deviceId = peerId,
            status = PeerReadStatus.OK,
            data = PeerDeviceData(
                device = SyncDeviceInfo(peerId, manifest.deviceName, manifest.updatedAtMs, manifest.schemaVersion),
                seq = bestSeq,
                manifestSha256 = manifestSha,
                snapshot = snapshot,
                openTabs = openTabs,
                incomingSentTabs = incomingSent,
            ),
        )
    }

    fun deleteDeviceDirectory(deviceId: String) {
        val devDir = "$DEVICES_DIR/$deviceId"
        for (entry in backend.list(devDir)) {
            if (!entry.isDirectory) backend.delete("$devDir/${entry.name}")
        }
        backend.delete(devDir)
    }

    fun deleteAllVaultData() {
        for (dir in backend.list(DEVICES_DIR)) {
            if (dir.isDirectory) deleteDeviceDirectory(dir.name)
        }
        backend.delete(DEVICES_DIR)
        for (entry in backend.list(ROOT_DIR)) {
            if (!entry.isDirectory) backend.delete("$ROOT_DIR/${entry.name}")
        }
        backend.delete(ROOT_DIR)
    }

    private fun writeVerifiedAtomic(dirPath: String, targetName: String, bytes: ByteArray) {
        val tmpName = "$targetName.tmp"
        val tmpPath = "$dirPath/$tmpName"
        val expectedSha = SyncIds.sha256Hex(bytes)

        backend.writeBytes(tmpPath, bytes)
        val readBack = backend.readBytes(tmpPath)
        if (readBack == null || readBack.size != bytes.size || SyncIds.sha256Hex(readBack) != expectedSha) {
            backend.delete(tmpPath)
            throw SyncStorageException.WriteFailed("Verification failed for $tmpName")
        }
        if (!backend.rename(tmpPath, targetName)) {
            backend.delete(tmpPath)
            throw SyncStorageException.WriteFailed("Atomic rename failed for $targetName")
        }
    }

    companion object {
        const val ROOT_DIR = "EtchedSync"
        const val DEVICES_DIR = "$ROOT_DIR/devices"
        const val VAULT_META_NAME = "vault.meta.esync"
        const val VAULT_META_PATH = "$ROOT_DIR/$VAULT_META_NAME"

        val VALID_FILE_REGEX = Regex("^(manifest|bookmarks|settings|history-\\d{4}-\\d{2}|tabs|outbox)\\.(\\d+)\\.esync$")

        fun yearMonthUtc(epochMs: Long): String {
            val fmt = SimpleDateFormat("yyyy-MM", Locale.US)
            fmt.timeZone = TimeZone.getTimeZone("UTC")
            return fmt.format(Date(epochMs))
        }
    }
}
