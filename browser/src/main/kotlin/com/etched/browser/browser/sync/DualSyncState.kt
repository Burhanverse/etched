// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser.sync

enum class SyncBackendKind {
    FOLDER,
    WEBDAV,
}

data class BackendSyncState(
    val kind: SyncBackendKind,
    val enabled: Boolean = false,
    val configured: Boolean = false,
    val folderName: String? = null,
    val status: SyncStatusKind = SyncStatusKind.OFF,
    val lastSyncMs: Long = 0L,
    val localSeq: Long = 0L,
    val pendingLocalChanges: Boolean = false,
    val pendingPassphraseUpdate: Boolean = false,
    val staleNeedsPullFirst: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
)

data class DifferentVaultPrompt(
    val targetKind: SyncBackendKind,
    val otherVaultId: String,
    val folderName: String,
    val unlocked: Boolean = false,
    val bookmarkCount: Int = 0,
    val folderCount: Int = 0,
    val shortcutCount: Int = 0,
    val historyCount: Int = 0,
    val error: String? = null,
)

/**
 * Pure policies for running Folder and WebDAV as independent replicas of ONE vault.
 */
object DualSyncPolicy {

    fun isStale(lastSyncMs: Long, nowMs: Long): Boolean =
        lastSyncMs > 0L && (nowMs - lastSyncMs) > SyncConstants.TOMBSTONE_RETENTION_MS

    /**
     * Computes a tombstone purge cutoff that respects [SyncConstants.TOMBSTONE_RETENTION_MS]
     * while ensuring an enabled non-stale backend that synced recently doesn't lose tombstones
     * it still needs. Any backend offline past retention must pull-before-push instead.
     */
    fun safeTombstoneCutoffMs(enabledLastSyncMs: List<Long>, nowMs: Long): Long {
        val standardCutoff = nowMs - SyncConstants.TOMBSTONE_RETENTION_MS
        val oldestRecent = enabledLastSyncMs
            .filter { it > 0L && !isStale(it, nowMs) }
            .minOrNull()
            ?: return standardCutoff
        return minOf(standardCutoff, oldestRecent)
    }

    /**
     * Re-keys live records read from another vault into [targetVaultId] so merging two vaults
     * produces deterministic IDs under the current vault without duplicates.
     */
    fun rekeySnapshotToVault(snapshot: SyncLocalSnapshot, targetVaultId: String): SyncLocalSnapshot {
        val folderIdMap = LinkedHashMap<String, String>()
        val folders = snapshot.folders
            .filter { !it.deleted }
            .map { f ->
                val newId = "fld_${SyncIds.sha256Hex("$targetVaultId\u0000import\u0000${f.id}".toByteArray(Charsets.UTF_8)).take(32)}"
                folderIdMap[f.id] = newId
                f
            }
            .mapNotNull { f ->
                val newId = folderIdMap[f.id] ?: return@mapNotNull null
                f.copy(
                    id = newId,
                    parentId = f.parentId?.let { folderIdMap[it] },
                )
            }
        val bookmarks = snapshot.bookmarks
            .filter { !it.deleted && SyncIds.isAllowedSyncUrl(it.url) }
            .map { b ->
                b.copy(
                    id = SyncIds.bookmarkSyncId(targetVaultId, b.url),
                    folderId = b.folderId?.let { folderIdMap[it] },
                )
            }
        val shortcuts = snapshot.shortcuts
            .filter { !it.deleted && SyncIds.isAllowedSyncUrl(it.url) }
            .map { s ->
                s.copy(id = SyncIds.shortcutSyncId(targetVaultId, s.url))
            }
        val history = snapshot.history
            .filter { !it.deleted && SyncIds.isAllowedSyncUrl(it.url) }
            .map { h ->
                h.copy(syncId = SyncIds.historySyncId(targetVaultId, h.url))
            }
        return SyncLocalSnapshot(
            folders = folders,
            bookmarks = bookmarks,
            shortcuts = shortcuts,
            history = history,
            historyClears = snapshot.historyClears,
            settings = snapshot.settings,
            openTabs = snapshot.openTabs,
            outbox = emptyList(),
        )
    }

    /**
     * Collects snapshots from all peer read results and deduplicates incoming Send-to-device
     * tabs across backends using [seenInboxIds].
     */
    fun collectPeerData(
        peerResults: List<PeerReadResult>,
        ownDeviceId: String,
        nowMs: Long,
        seenInboxIds: MutableSet<String>,
    ): Pair<List<SyncLocalSnapshot>, List<SyncSentTab>> {
        val snapshots = ArrayList<SyncLocalSnapshot>()
        val inbox = ArrayList<SyncSentTab>()
        for (peer in peerResults) {
            if (peer.status != PeerReadStatus.OK) continue
            val data = peer.data ?: continue
            snapshots.add(data.snapshot)
            for (sent in data.incomingSentTabs) {
                if (sent.targetDeviceId == ownDeviceId &&
                    sent.expiresAtMs > nowMs &&
                    seenInboxIds.add(sent.id)
                ) {
                    inbox.add(sent)
                }
            }
        }
        return snapshots to inbox
    }
}
