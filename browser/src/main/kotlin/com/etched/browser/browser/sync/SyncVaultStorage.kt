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
    val deviceIdHash: String? = null,
    val installId: String? = null,
    val syncToggles: SyncToggles? = null,
    val extensions: List<SyncExtensionEntry> = emptyList(),
)

data class PeerReadResult(
    val deviceId: String,
    val status: PeerReadStatus,
    val data: PeerDeviceData? = null,
)

enum class VaultFolderKind {
    EXISTING_IN_PARENT,
    EXISTING_AT_ROOT,
    NEW_IN_PARENT,
    NEW_AT_ROOT,
    INVALID_SUBFOLDER,
}

data class VaultFolderResolution(
    val kind: VaultFolderKind,
    val rootPrefix: String,
    val stillSyncing: Boolean = false,
    val error: String? = null,
) {
    val hasExistingVault: Boolean
        get() = kind == VaultFolderKind.EXISTING_IN_PARENT || kind == VaultFolderKind.EXISTING_AT_ROOT
}

/**
 * Per-device folder storage over [SyncFolderBackend]:
 * - `EtchedSync/vault.meta.esync` (or `vault.meta.esync` if user picked `EtchedSync` directly)
 * - `<root>/devices/<deviceId>/manifest.<seq>.esync`
 * - `<root>/devices/<deviceId>/{bookmarks,settings,history-YYYY-MM,tabs,outbox}.<seq>.esync`
 *
 * Writes `.tmp`, verifies size + SHA-256, renames to live name, commits `manifest.<seq>.esync` last,
 * and deletes old `<oldSeq>` files only AFTER the new manifest is committed.
 */
class SyncVaultStorage(private val backend: SyncFolderBackend) {

    private var cachedResolution: VaultFolderResolution? = null

    suspend fun resolution(): VaultFolderResolution {
        cachedResolution?.let { return it }
        return resolveFolder(backend).also { cachedResolution = it }
    }

    private suspend fun rootDir(): String = resolution().rootPrefix
    private suspend fun devicesDir(): String = joinPath(rootDir(), "devices")
    private suspend fun backupsDir(): String = joinPath(rootDir(), BACKUPS_DIR_NAME)
    private suspend fun vaultMetaPath(): String = joinPath(rootDir(), VAULT_META_NAME)

    private fun joinPath(dir: String, child: String): String =
        if (dir.isEmpty()) child else "$dir/$child"

    suspend fun openOrCreateVault(
        passphrase: CharArray,
        nowMs: Long,
        iterations: Int = SyncCrypto.PBKDF2_ITERATIONS,
    ): Pair<VaultMeta, ByteArray>? {
        val res = resolveFolder(backend)
        cachedResolution = res
        if (res.kind == VaultFolderKind.INVALID_SUBFOLDER) {
            throw SyncStorageException.FolderUnavailable(res.error ?: "Choose the EtchedSync folder or its parent folder.")
        }
        val metaPath = vaultMetaPath()
        val existingStat = backend.stat(metaPath)
        if (existingStat != null) {
            if (existingStat.sizeBytes == 0L) {
                throw SyncStorageException.StillSyncing("Vault metadata is still syncing.")
            }
            val bytes = backend.readBytes(metaPath)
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

        val root = rootDir()
        if (root.isNotEmpty()) backend.mkdirs(root)
        val vaultId = UUID.randomUUID().toString()
        val (meta, masterKey) = SyncCrypto.createVaultMeta(passphrase, vaultId, nowMs, iterations)
        val metaBytes = meta.toJson().toString().toByteArray(Charsets.UTF_8)
        val created = backend.writeBytesIfAbsent(metaPath, metaBytes)
        if (!created) {
            // Another device created vault.meta concurrently; re-read and verify instead of overwriting.
            val concurrent = readVaultMeta()
                ?: throw SyncStorageException.WriteFailed("Could not verify existing vault metadata.")
            val concurrentKey = SyncCrypto.verifyPassphrase(concurrent, passphrase) ?: return null
            cachedResolution = VaultFolderResolution(
                kind = if (root.isEmpty()) VaultFolderKind.EXISTING_AT_ROOT else VaultFolderKind.EXISTING_IN_PARENT,
                rootPrefix = root,
            )
            return concurrent to concurrentKey
        }
        val verify = backend.readBytes(metaPath)
        if (verify == null || verify.size != metaBytes.size || SyncIds.sha256Hex(verify) != SyncIds.sha256Hex(metaBytes)) {
            throw SyncStorageException.WriteFailed("Verification failed for $VAULT_META_NAME")
        }
        cachedResolution = VaultFolderResolution(
            kind = if (root.isEmpty()) VaultFolderKind.EXISTING_AT_ROOT else VaultFolderKind.EXISTING_IN_PARENT,
            rootPrefix = root,
        )
        return meta to masterKey
    }

    suspend fun readVaultMeta(): VaultMeta? {
        val res = resolution()
        if (res.kind == VaultFolderKind.INVALID_SUBFOLDER) {
            throw SyncStorageException.FolderUnavailable(res.error ?: "Invalid sync folder selected.")
        }
        val metaPath = vaultMetaPath()
        val existingStat = backend.stat(metaPath) ?: return null
        if (existingStat.sizeBytes == 0L) {
            throw SyncStorageException.StillSyncing("Vault metadata is still syncing.")
        }
        val bytes = backend.readBytes(metaPath)
            ?: throw SyncStorageException.StillSyncing("Vault metadata couldn't be read.")
        if (bytes.isEmpty()) {
            throw SyncStorageException.StillSyncing("Vault metadata is still downloading.")
        }
        val json = runCatching { JSONObject(bytes.toString(Charsets.UTF_8)) }.getOrNull()
            ?: throw SyncStorageException.VaultCorrupt("Sync vault metadata is invalid.")
        return VaultMeta.fromJson(json)
            ?: throw SyncStorageException.VaultCorrupt("Sync vault metadata is invalid.")
    }

    /**
     * Initializes an empty backend with an existing vault's [meta] (same vaultId, salt, keyCheck).
     * Returns false without overwriting if vault metadata already exists on this backend.
     */
    suspend fun createVaultWithExistingMeta(meta: VaultMeta): Boolean {
        val res = resolveFolder(backend)
        cachedResolution = res
        if (res.kind == VaultFolderKind.INVALID_SUBFOLDER) {
            throw SyncStorageException.FolderUnavailable(res.error ?: "Choose the EtchedSync folder or its parent folder.")
        }
        val root = rootDir()
        if (root.isNotEmpty()) backend.mkdirs(root)
        val metaPath = vaultMetaPath()
        val metaBytes = meta.toJson().toString().toByteArray(Charsets.UTF_8)
        val created = backend.writeBytesIfAbsent(metaPath, metaBytes)
        if (!created) return false
        val verify = backend.readBytes(metaPath)
        if (verify == null || verify.size != metaBytes.size || SyncIds.sha256Hex(verify) != SyncIds.sha256Hex(metaBytes)) {
            throw SyncStorageException.WriteFailed("Verification failed for $VAULT_META_NAME")
        }
        cachedResolution = VaultFolderResolution(
            kind = if (root.isEmpty()) VaultFolderKind.EXISTING_AT_ROOT else VaultFolderKind.EXISTING_IN_PARENT,
            rootPrefix = root,
        )
        return true
    }

    suspend fun replaceVaultMetaAtomic(newMeta: VaultMeta) {
        val root = rootDir()
        if (root.isNotEmpty()) backend.mkdirs(root)
        val metaPath = vaultMetaPath()
        val newBytes = newMeta.toJson().toString().toByteArray(Charsets.UTF_8)
        val expectedSha = SyncIds.sha256Hex(newBytes)
        val newTmpName = "$VAULT_META_NAME.new"
        val newTmpPath = joinPath(root, newTmpName)
        val bakName = "$VAULT_META_NAME.bak"
        val bakPath = joinPath(root, bakName)

        backend.writeBytes(newTmpPath, newBytes)
        val readNew = backend.readBytes(newTmpPath)
        if (readNew == null || readNew.size != newBytes.size || SyncIds.sha256Hex(readNew) != expectedSha) {
            backend.delete(newTmpPath)
            throw SyncStorageException.WriteFailed("Verification failed for $newTmpName")
        }

        val hadLive = backend.stat(metaPath) != null
        var backedUp = false
        if (hadLive) {
            backend.delete(bakPath)
            backedUp = backend.rename(metaPath, bakName)
            if (!backedUp) {
                backend.delete(metaPath)
            }
        }

        if (!backend.rename(newTmpPath, VAULT_META_NAME)) {
            if (backedUp) backend.rename(bakPath, VAULT_META_NAME)
            backend.delete(newTmpPath)
            throw SyncStorageException.WriteFailed("Atomic rename failed for $VAULT_META_NAME")
        }

        val liveBytes = backend.readBytes(metaPath)
        if (liveBytes == null || liveBytes.size != newBytes.size || SyncIds.sha256Hex(liveBytes) != expectedSha) {
            if (backedUp) {
                backend.delete(metaPath)
                backend.rename(bakPath, VAULT_META_NAME)
            }
            throw SyncStorageException.WriteFailed("Post-rename verification failed for $VAULT_META_NAME")
        }
        if (backedUp) backend.delete(bakPath)
    }

    suspend fun verifyExistingVault(passphrase: CharArray): Pair<VaultMeta, ByteArray>? {
        val meta = readVaultMeta()
            ?: throw SyncStorageException.FolderUnavailable("No Etched Sync vault found in this folder.")
        val masterKey = SyncCrypto.verifyPassphrase(meta, passphrase) ?: return null
        return meta to masterKey
    }

    suspend fun writeDeviceCommit(
        vaultId: String,
        masterKey: ByteArray,
        deviceId: String,
        deviceName: String,
        seq: Long,
        nowMs: Long,
        snapshot: SyncLocalSnapshot,
        includeHistory: Boolean,
        includeTabs: Boolean,
        deviceIdHash: String? = null,
        installId: String? = null,
        syncToggles: SyncToggles? = null,
        extensions: List<SyncExtensionEntry> = emptyList(),
    ): String {
        val devDir = "${devicesDir()}/$deviceId"
        backend.mkdirs(devDir)
        val existingEntries = backend.list(devDir)

        val stagedCollections = ArrayList<Pair<ManifestCollectionEntry, ByteArray>>()
        suspend fun addEncryptedCollection(collection: String, baseName: String, plainBytes: ByteArray) {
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
        // 3. History partitioned by YYYY-MM (UTC) and split into chunk files so no entry is ever dropped.
        if (includeHistory) {
            val byMonth = snapshot.history.groupBy { yearMonthUtc(it.visitedAtMs.coerceAtLeast(0L)) }
            val months = byMonth.keys.toMutableSet()
            if (snapshot.historyClears.isNotEmpty() && months.isEmpty()) {
                months.add(yearMonthUtc(nowMs))
            }
            val sortedMonths = months.sorted()
            sortedMonths.forEachIndexed { idx, ym ->
                val clearsForBucket = if (idx == sortedMonths.lastIndex) snapshot.historyClears else emptyList()
                val monthEntries = byMonth[ym].orEmpty()
                val chunks = if (monthEntries.isEmpty()) {
                    listOf(emptyList())
                } else {
                    monthEntries.chunked(SyncSerializer.HISTORY_CHUNK_SIZE)
                }
                chunks.forEachIndexed { partIdx, chunk ->
                    val col = if (partIdx == 0) "history-$ym" else "history-$ym-p$partIdx"
                    val partClears = if (partIdx == 0) clearsForBucket else emptyList()
                    addEncryptedCollection(
                        collection = col,
                        baseName = col,
                        plainBytes = SyncSerializer.encodeHistoryPayload(chunk, partClears),
                    )
                }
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
            deviceIdHash = deviceIdHash,
            installId = installId,
            syncToggles = syncToggles,
            lastTabs = if (includeTabs) snapshot.openTabs.take(SyncConstants.MAX_OPEN_TABS) else emptyList(),
            extensions = extensions.take(SyncConstants.MAX_EXTENSIONS),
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
        val liveNames = stagedCollections.map { it.first.fileName }.toSet() + manifestName + DeviceBackupSnapshot.BACKUP_FILE_NAME
        for (old in existingEntries) {
            if (old.isDirectory) continue
            if (old.name in liveNames) continue
            if (VALID_FILE_REGEX.matches(old.name) || old.name.endsWith(".tmp")) {
                backend.delete("$devDir/${old.name}")
            }
        }
        return manifestSha
    }

    /**
     * Encrypts and atomically stores the per-device full backup snapshot at
     * `devices/<deviceId>/backup.esync` using a dedicated AAD collection name.
     */
    suspend fun writeDeviceBackup(
        vaultId: String,
        masterKey: ByteArray,
        snapshot: DeviceBackupSnapshot,
    ) {
        val devDir = "${devicesDir()}/${snapshot.deviceId}"
        backend.mkdirs(devDir)
        val plain = DeviceBackupCodec.encode(snapshot)
        val aad = SyncAad(
            vaultId = vaultId,
            schemaVersion = SyncConstants.SCHEMA_VERSION,
            collection = DeviceBackupSnapshot.BACKUP_COLLECTION,
            deviceId = snapshot.deviceId,
            seq = DeviceBackupSnapshot.BACKUP_SEQ,
        )
        val encrypted = SyncCrypto.encryptBlob(plain, masterKey, aad)
        writeVerifiedAtomic(devDir, DeviceBackupSnapshot.BACKUP_FILE_NAME, encrypted)
    }

    /**
     * Reads and authenticates `devices/<deviceId>/backup.esync`, or returns null if absent
     * (older vaults without snapshots) or unreadable.
     */
    suspend fun readDeviceBackup(
        vaultId: String,
        masterKey: ByteArray,
        deviceId: String,
    ): DeviceBackupSnapshot? {
        val path = "${devicesDir()}/$deviceId/${DeviceBackupSnapshot.BACKUP_FILE_NAME}"
        val stat = backend.stat(path) ?: return null
        if (stat.sizeBytes <= 0L) return null
        val bytes = backend.readBytes(path) ?: return null
        if (bytes.isEmpty()) return null
        val aad = SyncAad(
            vaultId = vaultId,
            schemaVersion = SyncConstants.SCHEMA_VERSION,
            collection = DeviceBackupSnapshot.BACKUP_COLLECTION,
            deviceId = deviceId,
            seq = DeviceBackupSnapshot.BACKUP_SEQ,
        )
        val plain = runCatching { SyncCrypto.decryptBlob(bytes, masterKey, aad) }.getOrNull() ?: return null
        val decoded = DeviceBackupCodec.decode(plain) ?: return null
        if (decoded.vaultId != vaultId || decoded.deviceId != deviceId) return null
        return decoded
    }

    suspend fun readPeers(
        vaultId: String,
        masterKey: ByteArray,
        ownDeviceId: String,
        peerCursors: Map<String, PeerCursor>,
    ): List<PeerReadResult> {
        val deviceDirs = backend.list(devicesDir()).filter { it.isDirectory }
        val results = ArrayList<PeerReadResult>()
        for (dir in deviceDirs) {
            val peerId = dir.name
            if (peerId == ownDeviceId) continue
            results.add(readSinglePeer(vaultId, masterKey, peerId, peerCursors[peerId]))
        }
        return results
    }

    private suspend fun readSinglePeer(
        vaultId: String,
        masterKey: ByteArray,
        peerId: String,
        cursor: PeerCursor?,
    ): PeerReadResult {
        val devDir = "${devicesDir()}/$peerId"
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
                deviceIdHash = manifest.deviceIdHash,
                installId = manifest.installId,
                syncToggles = manifest.syncToggles,
                extensions = manifest.extensions,
            ),
        )
    }

    /**
     * Reads only the highest verified `manifest.<seq>.esync` for [deviceId], or null if missing/unreadable.
     * Used for clone detection and sequence continuation without downloading collection payloads.
     */
    suspend fun readDeviceManifest(
        vaultId: String,
        masterKey: ByteArray,
        deviceId: String,
    ): DeviceManifest? {
        val devDir = "${devicesDir()}/$deviceId"
        val entries = backend.list(devDir)
        var bestEntry: SyncFileEntry? = null
        var bestSeq = -1L
        for (entry in entries) {
            if (entry.isDirectory) continue
            val match = VALID_FILE_REGEX.matchEntire(entry.name) ?: continue
            if (match.groupValues[1] != "manifest") continue
            val seq = match.groupValues[2].toLongOrNull() ?: continue
            if (seq > bestSeq) {
                bestSeq = seq
                bestEntry = entry
            }
        }
        val manifestEntry = bestEntry ?: return null
        if (manifestEntry.sizeBytes == 0L) return null
        val bytes = backend.readBytes("$devDir/${manifestEntry.name}") ?: return null
        if (bytes.isEmpty()) return null
        val aad = SyncAad(
            vaultId = vaultId,
            schemaVersion = SyncConstants.SCHEMA_VERSION,
            collection = "manifest",
            deviceId = deviceId,
            seq = bestSeq,
        )
        val plain = runCatching { SyncCrypto.decryptBlob(bytes, masterKey, aad) }.getOrNull() ?: return null
        val manifest = SyncSerializer.decodeManifest(plain) ?: return null
        if (manifest.vaultId != vaultId || manifest.deviceId != deviceId || manifest.seq != bestSeq) return null
        return manifest
    }

    /**
     * Returns the highest sequence number present in `devices/<deviceId>/` (including manifest and
     * collection files) so a restored device always continues strictly above any existing commit.
     */
    suspend fun highestSeqForDevice(deviceId: String): Long {
        val devDir = "${devicesDir()}/$deviceId"
        var maxSeq = 0L
        for (entry in backend.list(devDir)) {
            if (entry.isDirectory) continue
            val match = VALID_FILE_REGEX.matchEntire(entry.name) ?: continue
            val seq = match.groupValues[2].toLongOrNull() ?: continue
            if (seq > maxSeq) maxSeq = seq
        }
        return maxSeq
    }

    /**
     * Scans all device directories using only their latest encrypted manifest to find restore candidates.
     * Matches [localDeviceIdHash] when present; ignores corrupt/partial devices without failing.
     */
    suspend fun scanDeviceCandidates(
        vaultId: String,
        masterKey: ByteArray,
        localDeviceIdHash: String? = null,
    ): List<RestoreDeviceCandidate> {
        val deviceDirs = backend.list(devicesDir()).filter { it.isDirectory }
        val candidates = ArrayList<RestoreDeviceCandidate>(deviceDirs.size)
        for (dir in deviceDirs) {
            val manifest = readDeviceManifest(vaultId, masterKey, dir.name) ?: continue
            val backup = readDeviceBackup(vaultId, masterKey, dir.name)
            val maxSeq = maxOf(manifest.seq, highestSeqForDevice(dir.name))
            val matched = !localDeviceIdHash.isNullOrBlank() &&
                !manifest.deviceIdHash.isNullOrBlank() &&
                manifest.deviceIdHash == localDeviceIdHash
            candidates.add(
                RestoreDeviceCandidate(
                    deviceId = manifest.deviceId,
                    deviceName = manifest.deviceName,
                    lastSeenMs = manifest.updatedAtMs,
                    maxSeq = maxSeq,
                    deviceIdHash = manifest.deviceIdHash,
                    installId = manifest.installId,
                    syncToggles = backup?.syncToggles ?: manifest.syncToggles,
                    lastTabs = if (backup != null && backup.openTabs.isNotEmpty()) {
                        backup.openTabs.map { SyncOpenTab(it.url, it.title, it.lastActiveMs) }
                    } else {
                        manifest.lastTabs
                    },
                    extensions = if (backup != null && backup.extensions.isNotEmpty()) {
                        backup.extensions
                    } else {
                        manifest.extensions
                    },
                    isCurrentPhoneMatch = matched,
                    hasFullBackup = backup != null,
                    backedUpAtMs = backup?.backedUpAtMs ?: 0L,
                    profileCount = backup?.profiles?.size ?: 0,
                ),
            )
        }
        return candidates.sortedWith(
            compareByDescending<RestoreDeviceCandidate> { it.isCurrentPhoneMatch }
                .thenByDescending { it.lastSeenMs },
        )
    }

    suspend fun deleteDeviceDirectory(deviceId: String) {
        val devDir = "${devicesDir()}/$deviceId"
        for (entry in backend.list(devDir)) {
            if (!entry.isDirectory) backend.delete("$devDir/${entry.name}")
        }
        backend.delete(devDir)
    }

    suspend fun writeVersionedBackup(
        vaultId: String,
        masterKey: ByteArray,
        payload: FullBackupPayload,
        keepLastN: Int,
    ): AvailableBackupItem {
        val dir = backupsDir()
        backend.mkdirs(dir)
        val encoded = BackupArchiveCodec.encode(payload, masterKey)
        val fileName = "backup-${payload.createdAtMs}-${payload.backupId}.esync"
        writeVerifiedAtomic(dir, fileName, encoded)
        pruneOldBackups(dir, keepLastN.coerceIn(1, 50))
        return AvailableBackupItem(
            id = payload.backupId,
            backendKind = SyncBackendKind.FOLDER,
            fileName = fileName,
            createdAtMs = payload.createdAtMs,
            sizeBytes = encoded.size.toLong(),
            label = payload.deviceName,
            isLegacySync = false,
        )
    }

    private suspend fun pruneOldBackups(dir: String, keepLastN: Int) {
        val entries = backend.list(dir)
        val matched = ArrayList<Triple<Long, String, SyncFileEntry>>()
        for (entry in entries) {
            if (entry.isDirectory) continue
            if (entry.name.endsWith(".tmp")) {
                backend.delete("$dir/${entry.name}")
                continue
            }
            val m = BackupArchiveCodec.BACKUP_FILE_REGEX.matchEntire(entry.name) ?: continue
            val ts = m.groupValues[1].toLongOrNull() ?: continue
            matched.add(Triple(ts, entry.name, entry))
        }
        val sorted = matched.sortedWith(
            compareByDescending<Triple<Long, String, SyncFileEntry>> { it.first }
                .thenByDescending { it.second },
        )
        if (sorted.size <= keepLastN) return
        for ((_, name, _) in sorted.drop(keepLastN)) {
            backend.delete("$dir/$name")
        }
    }

    suspend fun listVersionedBackups(backendKind: SyncBackendKind): List<AvailableBackupItem> {
        val dir = backupsDir()
        val entries = backend.list(dir)
        val out = ArrayList<AvailableBackupItem>()
        for (entry in entries) {
            if (entry.isDirectory || entry.sizeBytes <= 0L) continue
            val m = BackupArchiveCodec.BACKUP_FILE_REGEX.matchEntire(entry.name) ?: continue
            val ts = m.groupValues[1].toLongOrNull() ?: continue
            val id = m.groupValues[2]
            out.add(
                AvailableBackupItem(
                    id = id,
                    backendKind = backendKind,
                    fileName = entry.name,
                    createdAtMs = ts,
                    sizeBytes = entry.sizeBytes,
                    label = if (backendKind == SyncBackendKind.WEBDAV) "WebDAV backup" else "Local backup",
                    isLegacySync = false,
                ),
            )
        }
        return out.sortedWith(
            compareByDescending<AvailableBackupItem> { it.createdAtMs }
                .thenByDescending { it.fileName },
        )
    }

    suspend fun readAndValidateBackup(
        item: AvailableBackupItem,
        vaultId: String,
        masterKey: ByteArray,
    ): Result<ValidatedBackupPreview> {
        if (!item.isLegacySync) {
            val path = "${backupsDir()}/${item.fileName}"
            val stat = backend.stat(path)
                ?: return Result.failure(IllegalStateException("Backup file '${item.fileName}' was not found."))
            if (stat.sizeBytes <= 0L) {
                return Result.failure(IllegalStateException("Backup file is still syncing or empty."))
            }
            val bytes = backend.readBytes(path)
                ?: return Result.failure(IllegalStateException("Could not read backup file."))
            if (bytes.isEmpty()) {
                return Result.failure(IllegalStateException("Backup file is empty."))
            }
            val decoded = BackupArchiveCodec.decodeAndValidate(
                bytes = bytes,
                expectedVaultId = vaultId,
                masterKey = masterKey,
                expectedFileName = item.fileName,
            )
            return decoded.map { payload ->
                ValidatedBackupPreview(
                    item = item.copy(label = payload.deviceName),
                    payload = payload,
                    counts = BackupSummaryCounts.fromPayload(payload),
                )
            }
        }

        // Legacy sync vault validation (devices/<id>/...): fail closed on any corrupt/partial peer.
        val targetDeviceId = item.legacyDeviceId
            ?: return Result.failure(IllegalStateException("Legacy backup device id missing."))
        val peers = readPeers(vaultId, masterKey, ownDeviceId = "", peerCursors = emptyMap())
        val targetPeer = peers.firstOrNull { it.deviceId == targetDeviceId }
            ?: return Result.failure(IllegalStateException("Legacy sync data for device was not found."))
        if (targetPeer.status != PeerReadStatus.OK || targetPeer.data == null) {
            return Result.failure(
                IllegalStateException("Legacy sync data is incomplete or damaged (${targetPeer.status.name.lowercase()})."),
            )
        }
        val validRemotes = peers.mapNotNull { if (it.status == PeerReadStatus.OK) it.data?.snapshot else null }
        val mergedLegacy = SyncMergeEngine.mergeAll(
            SyncLocalSnapshot(),
            validRemotes,
            SyncMergeState(),
            item.createdAtMs,
        ).merged
        val legacyFull = readDeviceBackup(vaultId, masterKey, targetDeviceId)
        val warnings = ArrayList<String>()
        if (legacyFull == null) {
            warnings.add("Older sync vault has no full snapshot; only bookmarks, shortcuts, history, settings, and open tabs are available.")
        }
        val deviceSnap = legacyFull ?: DeviceBackupSnapshot(
            vaultId = vaultId,
            deviceId = targetDeviceId,
            backedUpAtMs = targetPeer.data.device.lastSeenMs,
            openTabs = mergedLegacy.openTabs.mapIndexed { idx, t ->
                BackupTabEntry(
                    url = t.url,
                    title = t.title,
                    profileId = com.etched.browser.engineapi.DEFAULT_PROFILE_ID,
                    order = idx,
                    lastActiveMs = t.lastActiveMs,
                )
            },
            settings = mergedLegacy.settings.mapValues { it.value.value },
        )
        val legacyPlaces = BackupPlacesData(
            folders = mergedLegacy.folders.filter { !it.deleted }.map {
                BackupBookmarkFolder(
                    profileId = com.etched.browser.engineapi.DEFAULT_PROFILE_ID,
                    id = it.id,
                    name = it.name,
                    parentId = it.parentId,
                    orderKey = it.orderKey,
                )
            },
            bookmarks = mergedLegacy.bookmarks.filter { !it.deleted }.map {
                BackupBookmark(
                    profileId = com.etched.browser.engineapi.DEFAULT_PROFILE_ID,
                    url = it.url,
                    title = it.title,
                    folderId = it.folderId,
                    orderKey = it.orderKey,
                    createdAtMs = it.createdAtMs,
                )
            },
            shortcuts = mergedLegacy.shortcuts.filter { !it.deleted }.mapIndexed { idx, s ->
                BackupShortcut(
                    profileId = com.etched.browser.engineapi.DEFAULT_PROFILE_ID,
                    id = s.id,
                    url = s.url,
                    title = s.title,
                    colorArgb = s.colorArgb,
                    position = idx,
                    orderKey = s.orderKey,
                    createdAtMs = s.createdAtMs,
                )
            },
            history = mergedLegacy.history.filter { !it.deleted }.map {
                BackupHistoryEntry(
                    profileId = com.etched.browser.engineapi.DEFAULT_PROFILE_ID,
                    url = it.url,
                    title = it.title,
                    visitedAtMs = it.visitedAtMs,
                    visitCount = it.visitCount,
                )
            },
            historyClears = mergedLegacy.historyClears.map {
                BackupHistoryClear(id = it.id, clearedBeforeMs = it.clearedBeforeMs, hlc = it.clearedAt.encode())
            },
        )
        val payload = FullBackupPayload(
            backupId = targetDeviceId.take(16),
            vaultId = vaultId,
            createdAtMs = maxOf(item.createdAtMs, deviceSnap.backedUpAtMs),
            deviceName = targetPeer.data.device.deviceName,
            deviceSnapshot = deviceSnap,
            places = legacyPlaces,
        )
        return Result.success(
            ValidatedBackupPreview(
                item = item,
                payload = payload,
                counts = BackupSummaryCounts.fromPayload(payload),
                warnings = warnings,
            ),
        )
    }

    suspend fun deleteAllVaultData() {
        val devBase = devicesDir()
        for (dir in backend.list(devBase)) {
            if (dir.isDirectory) deleteDeviceDirectory(dir.name)
        }
        backend.delete(devBase)
        val bkpDir = backupsDir()
        for (entry in backend.list(bkpDir)) {
            if (!entry.isDirectory) backend.delete("$bkpDir/${entry.name}")
        }
        backend.delete(bkpDir)
        val root = rootDir()
        for (entry in backend.list(root)) {
            if (!entry.isDirectory) backend.delete(joinPath(root, entry.name))
        }
        if (root.isNotEmpty()) {
            backend.delete(root)
        }
    }

    private suspend fun writeVerifiedAtomic(dirPath: String, targetName: String, bytes: ByteArray) {
        val tmpName = "$targetName.tmp"
        val tmpPath = joinPath(dirPath, tmpName)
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
        const val BACKUPS_DIR_NAME = "backups"
        const val VAULT_META_NAME = "vault.meta.esync"
        const val VAULT_META_PATH = "$ROOT_DIR/$VAULT_META_NAME"

        val VALID_FILE_REGEX = Regex("^(manifest|bookmarks|settings|history-\\d{4}-\\d{2}(?:-p\\d+)?|tabs|outbox)\\.(\\d+)\\.esync$")

        /**
         * Strictly read-only inspection of a user-selected sync folder.
         * Supports picking either the parent folder (containing `EtchedSync/`) or `EtchedSync` directly,
         * and rejects `devices/` or `<deviceId>/` subfolders so nested vaults are never created.
         */
        suspend fun resolveFolder(backend: SyncFolderBackend): VaultFolderResolution {
            val rootMeta = backend.stat(VAULT_META_NAME)
            if (rootMeta != null) {
                return VaultFolderResolution(
                    kind = VaultFolderKind.EXISTING_AT_ROOT,
                    rootPrefix = "",
                    stillSyncing = rootMeta.sizeBytes == 0L,
                )
            }
            val nestedMeta = backend.stat(VAULT_META_PATH)
            if (nestedMeta != null) {
                return VaultFolderResolution(
                    kind = VaultFolderKind.EXISTING_IN_PARENT,
                    rootPrefix = ROOT_DIR,
                    stillSyncing = nestedMeta.sizeBytes == 0L,
                )
            }

            val rootEntries = backend.list("")
            if (rootEntries.any {
                    !it.isDirectory &&
                        (VALID_FILE_REGEX.matches(it.name) || BackupArchiveCodec.BACKUP_FILE_REGEX.matches(it.name))
                }
            ) {
                return VaultFolderResolution(
                    kind = VaultFolderKind.INVALID_SUBFOLDER,
                    rootPrefix = ROOT_DIR,
                    error = "This is a subfolder inside Etched Sync. Pick the EtchedSync folder or its parent folder instead.",
                )
            }

            val displayName = backend.folderDisplayName().orEmpty()
            val hasDeviceChildFiles = rootEntries
                .filter {
                    it.isDirectory &&
                        !it.name.equals(ROOT_DIR, ignoreCase = true) &&
                        !it.name.equals("devices", ignoreCase = true) &&
                        !it.name.equals(BACKUPS_DIR_NAME, ignoreCase = true)
                }
                .any { dir -> backend.list(dir.name).any { !it.isDirectory && VALID_FILE_REGEX.matches(it.name) } }
            if (displayName.equals("devices", ignoreCase = true) ||
                displayName.equals(BACKUPS_DIR_NAME, ignoreCase = true) ||
                hasDeviceChildFiles
            ) {
                return VaultFolderResolution(
                    kind = VaultFolderKind.INVALID_SUBFOLDER,
                    rootPrefix = ROOT_DIR,
                    error = "This is a subfolder inside Etched Sync. Pick the EtchedSync folder or its parent folder instead.",
                )
            }

            val looksLikeEtchedSyncRoot = displayName.equals(ROOT_DIR, ignoreCase = true) ||
                rootEntries.any {
                    it.isDirectory &&
                        (it.name.equals("devices", ignoreCase = true) || it.name.equals(BACKUPS_DIR_NAME, ignoreCase = true))
                }
            return if (looksLikeEtchedSyncRoot) {
                VaultFolderResolution(VaultFolderKind.NEW_AT_ROOT, rootPrefix = "")
            } else {
                VaultFolderResolution(VaultFolderKind.NEW_IN_PARENT, rootPrefix = ROOT_DIR)
            }
        }

        fun yearMonthUtc(epochMs: Long): String {
            val fmt = SimpleDateFormat("yyyy-MM", Locale.US)
            fmt.timeZone = TimeZone.getTimeZone("UTC")
            return fmt.format(Date(epochMs))
        }
    }
}
