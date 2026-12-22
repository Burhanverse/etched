// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Petal (https://github.com/shreyagarwal72/petal), GPL-3.0-or-later

package com.etched.browser.browser.sync

data class SyncMergeResult(
    val merged: SyncLocalSnapshot,
    val nextState: SyncMergeState,
    val massDeletionGuardedCategories: Set<String> = emptySet(),
    val staleDeviceAdoptedRemote: Boolean = false,
)

/**
 * Pure Kotlin HLC-based merge engine for Etched Sync.
 * Enforces 5-min future-skew clamping, add-wins tie-breaking, 90-day tombstone retention,
 * deterministic folder cycle repair, stale-device recovery, and mass-deletion protection.
 */
object SyncMergeEngine {

    /**
     * Returns true if candidate [a] beats [b].
     * Clamps future wallMs skew to [HybridLogicalClock.MAX_FUTURE_SKEW_MS], then compares
     * (wallMs, logical). On exact (wallMs, logical) tie, add-wins (!deleted beats deleted),
     * then higher deviceId breaks ties.
     */
    fun resolveLww(
        a: HlcTimestamp,
        aDeleted: Boolean,
        b: HlcTimestamp,
        bDeleted: Boolean,
        nowMs: Long,
    ): Boolean {
        val ca = HybridLogicalClock.clamp(a, nowMs)
        val cb = HybridLogicalClock.clamp(b, nowMs)
        if (ca.wallMs != cb.wallMs) return ca.wallMs > cb.wallMs
        if (ca.logical != cb.logical) return ca.logical > cb.logical
        if (aDeleted != bDeleted) return !aDeleted
        return ca.deviceId > cb.deviceId
    }

    fun checkMassDeletion(previousLiveIds: Set<String>, currentLiveIds: Set<String>): Boolean {
        if (previousLiveIds.size < SyncConstants.MASS_DELETE_MIN_ITEMS) return false
        val gone = previousLiveIds.count { it !in currentLiveIds }
        return gone > previousLiveIds.size * SyncConstants.MASS_DELETE_RATIO
    }

    /**
     * Deterministically breaks folder parent cycles (at the lexicographically smallest folder ID
     * in each cycle) and re-parents surviving folders and bookmarks whose parent/folder is missing
     * or deleted up to the nearest live ancestor (or root null).
     */
    fun repairFolderTree(
        folders: Map<String, SyncBookmarkFolder>,
        bookmarks: Map<String, SyncBookmark>,
    ): Pair<Map<String, SyncBookmarkFolder>, Map<String, SyncBookmark>> {
        val repairedFolders = folders.toMutableMap()

        // 1. Break any cycle among folders deterministically.
        val sortedIds = repairedFolders.keys.sorted()
        for (startId in sortedIds) {
            val visited = LinkedHashSet<String>()
            var cur: String? = startId
            while (cur != null && cur !in visited) {
                visited.add(cur)
                cur = repairedFolders[cur]?.parentId
            }
            if (cur != null) {
                // Extract cycle members starting at 'cur'.
                val cycle = visited.dropWhile { it != cur }
                val breakId = cycle.minOrNull()
                if (breakId != null) {
                    val f = repairedFolders[breakId]
                    if (f != null && f.parentId != null) {
                        repairedFolders[breakId] = f.copy(parentId = null)
                    }
                }
            }
        }

        fun nearestLiveAncestor(startParentId: String?): String? {
            val seen = HashSet<String>()
            var cur = startParentId
            while (cur != null && seen.add(cur)) {
                val f = repairedFolders[cur] ?: return null
                if (!f.deleted) return f.id
                cur = f.parentId
            }
            return null
        }

        // 2. Re-parent live folders whose parent is deleted or missing.
        for (id in sortedIds) {
            val f = repairedFolders[id] ?: continue
            if (!f.deleted && f.parentId != null) {
                val targetParent = nearestLiveAncestor(f.parentId)
                if (targetParent != f.parentId) {
                    repairedFolders[id] = f.copy(parentId = targetParent)
                }
            }
        }

        // 3. Re-parent live bookmarks whose folderId is deleted or missing.
        val repairedBookmarks = bookmarks.toMutableMap()
        for ((id, bm) in bookmarks) {
            if (!bm.deleted && bm.folderId != null) {
                val targetFolder = nearestLiveAncestor(bm.folderId)
                if (targetFolder != bm.folderId) {
                    repairedBookmarks[id] = bm.copy(folderId = targetFolder)
                }
            }
        }

        return repairedFolders to repairedBookmarks
    }

    fun mergeAll(
        local: SyncLocalSnapshot,
        remotes: List<SyncLocalSnapshot>,
        state: SyncMergeState,
        nowMs: Long,
    ): SyncMergeResult {
        val staleAdopted = state.hasEverSynced &&
            state.lastSyncEpochMs > 0L &&
            (nowMs - state.lastSyncEpochMs) > SyncConstants.TOMBSTONE_RETENTION_MS
        val tombstoneCutoff = nowMs - SyncConstants.TOMBSTONE_RETENTION_MS
        val historyCutoff = nowMs - SyncConstants.HISTORY_RETENTION_MS

        val guarded = LinkedHashSet<String>()

        // Mass-deletion guard: if >50% (and >=10) of previously synced live items disappeared locally,
        // suppress those local tombstones so remote items survive.
        val localLiveBmIds = local.bookmarks.filter { !it.deleted }.map { it.id }.toSet()
        val bmMassDelete = state.hasEverSynced && checkMassDeletion(state.lastSyncedBookmarkIds, localLiveBmIds)
        if (bmMassDelete) guarded.add("bookmarks")

        val localLiveFldIds = local.folders.filter { !it.deleted }.map { it.id }.toSet()
        val fldMassDelete = state.hasEverSynced && checkMassDeletion(state.lastSyncedFolderIds, localLiveFldIds)
        if (fldMassDelete) guarded.add("folders")

        val localLiveScIds = local.shortcuts.filter { !it.deleted }.map { it.id }.toSet()
        val scMassDelete = state.hasEverSynced && checkMassDeletion(state.lastSyncedShortcutIds, localLiveScIds)
        if (scMassDelete) guarded.add("shortcuts")

        val localLiveHistUrls = local.history.filter { !it.deleted }.map { it.stableKey() }.toSet()
        val histMassDelete = state.hasEverSynced && checkMassDeletion(state.lastSyncedHistoryUrls, localLiveHistUrls)
        if (histMassDelete) guarded.add("history")

        // If stale (>90 days offline), collect keys present in remotes so pre-offline local items absent
        // from remotes don't resurrect remote deletions.
        val remoteFolderIds = remotes.flatMap { it.folders }.map { it.id }.toSet()
        val remoteBookmarkIds = remotes.flatMap { it.bookmarks }.map { it.id }.toSet()
        val remoteShortcutIds = remotes.flatMap { it.shortcuts }.map { it.id }.toSet()

        // 1. Folders
        val mergedFolders = LinkedHashMap<String, SyncBookmarkFolder>()
        for (f in local.folders) {
            if (fldMassDelete && f.deleted) continue
            if (staleAdopted && f.id !in remoteFolderIds && f.updatedAt.wallMs <= state.lastSyncEpochMs) continue
            mergedFolders[f.id] = f
        }
        for (r in remotes) {
            for (f in r.folders) {
                val existing = mergedFolders[f.id]
                val wins = when {
                    existing == null -> true
                    f.updatedAt == existing.updatedAt && f.deleted == existing.deleted ->
                        (f.parentId ?: "") < (existing.parentId ?: "")
                    else -> resolveLww(f.updatedAt, f.deleted, existing.updatedAt, existing.deleted, nowMs)
                }
                if (wins) {
                    mergedFolders[f.id] = f
                }
            }
        }
        mergedFolders.entries.removeAll { (_, f) -> f.deleted && f.updatedAt.wallMs < tombstoneCutoff }

        // 2. Bookmarks
        val mergedBookmarks = LinkedHashMap<String, SyncBookmark>()
        for (b in local.bookmarks) {
            if (!b.deleted && !SyncIds.isAllowedSyncUrl(b.url)) continue
            if (bmMassDelete && b.deleted) continue
            if (staleAdopted && b.id !in remoteBookmarkIds && b.updatedAt.wallMs <= state.lastSyncEpochMs) continue
            mergedBookmarks[b.id] = if (b.deleted) b.copy(url = "", title = "", folderId = null) else b
        }
        for (r in remotes) {
            for (b in r.bookmarks) {
                if (!b.deleted && !SyncIds.isAllowedSyncUrl(b.url)) continue
                val clean = if (b.deleted) b.copy(url = "", title = "", folderId = null) else b
                val existing = mergedBookmarks[clean.id]
                val wins = when {
                    existing == null -> true
                    clean.updatedAt == existing.updatedAt && clean.deleted == existing.deleted ->
                        (clean.folderId ?: "") < (existing.folderId ?: "")
                    else -> resolveLww(clean.updatedAt, clean.deleted, existing.updatedAt, existing.deleted, nowMs)
                }
                if (wins) {
                    mergedBookmarks[clean.id] = clean
                }
            }
        }
        mergedBookmarks.entries.removeAll { (_, b) -> b.deleted && b.updatedAt.wallMs < tombstoneCutoff }

        val (repairedFolders, repairedBookmarks) = repairFolderTree(mergedFolders, mergedBookmarks)

        // 3. Shortcuts
        val mergedShortcuts = LinkedHashMap<String, SyncShortcut>()
        for (s in local.shortcuts) {
            if (!s.deleted && !SyncIds.isAllowedSyncUrl(s.url)) continue
            if (scMassDelete && s.deleted) continue
            if (staleAdopted && s.id !in remoteShortcutIds && s.updatedAt.wallMs <= state.lastSyncEpochMs) continue
            mergedShortcuts[s.id] = if (s.deleted) s.copy(url = "", title = "", colorArgb = null) else s
        }
        for (r in remotes) {
            for (s in r.shortcuts) {
                if (!s.deleted && !SyncIds.isAllowedSyncUrl(s.url)) continue
                val clean = if (s.deleted) s.copy(url = "", title = "", colorArgb = null) else s
                val existing = mergedShortcuts[clean.id]
                if (existing == null || resolveLww(clean.updatedAt, clean.deleted, existing.updatedAt, existing.deleted, nowMs)) {
                    mergedShortcuts[clean.id] = clean
                }
            }
        }
        mergedShortcuts.entries.removeAll { (_, s) -> s.deleted && s.updatedAt.wallMs < tombstoneCutoff }

        // 4. Settings (per key or atomic dependent group)
        val mergedSettings = mergeSettings(local.settings, remotes.map { it.settings }, nowMs)

        // 5. History + clear watermarks
        val mergedClears = LinkedHashMap<String, SyncHistoryClear>()
        for (c in local.historyClears) {
            if (c.clearedAt.wallMs >= tombstoneCutoff) mergedClears[c.id] = c
        }
        for (r in remotes) {
            for (c in r.historyClears) {
                if (c.clearedAt.wallMs < tombstoneCutoff) continue
                val existing = mergedClears[c.id]
                if (existing == null || c.clearedAt > existing.clearedAt) {
                    mergedClears[c.id] = c
                }
            }
        }

        val mergedHistory = LinkedHashMap<String, SyncHistoryEntry>()
        fun absorbHistory(entry: SyncHistoryEntry) {
            if (!entry.deleted && !SyncIds.isAllowedSyncUrl(entry.url)) return
            if (!entry.deleted && entry.visitedAtMs < historyCutoff) return
            if (entry.deleted && entry.updatedAt.wallMs < tombstoneCutoff) return
            val key = entry.stableKey()
            val normUrl = if (entry.deleted) "" else SyncIds.canonicalizeSyncUrl(entry.url)
            val normTitle = if (entry.deleted) "" else entry.title
            val existing = mergedHistory[key]
            if (existing == null) {
                mergedHistory[key] = entry.copy(url = normUrl, title = normTitle)
                return
            }
            val candidateWins = resolveLww(entry.updatedAt, entry.deleted, existing.updatedAt, existing.deleted, nowMs)
            val winner = if (candidateWins) entry else existing
            val loser = if (candidateWins) existing else entry
            if (winner.deleted) {
                mergedHistory[key] = winner.copy(
                    url = "",
                    title = "",
                    visitedAtMs = maxOf(winner.visitedAtMs, loser.visitedAtMs),
                    syncId = winner.syncId.ifBlank { loser.syncId },
                )
            } else {
                val mergedVisitedAt = maxOf(winner.visitedAtMs, loser.visitedAtMs)
                val mergedTitle = if (winner.visitedAtMs >= loser.visitedAtMs || loser.deleted) winner.title else loser.title
                val mergedCount = maxOf(winner.visitCount, loser.visitCount)
                mergedHistory[key] = winner.copy(
                    url = if (winner === entry) normUrl else winner.url,
                    title = mergedTitle,
                    visitedAtMs = mergedVisitedAt,
                    visitCount = mergedCount.coerceAtLeast(1),
                    syncId = winner.syncId.ifBlank { loser.syncId },
                )
            }
        }
        for (h in local.history) {
            if (histMassDelete && h.deleted) continue
            absorbHistory(h)
        }
        for (r in remotes) {
            for (h in r.history) absorbHistory(h)
        }
        // Apply history clear watermarks: any live entry older than clearedBeforeMs and updated before clearedAt becomes a hash-only tombstone.
        for ((key, h) in mergedHistory) {
            if (h.deleted) continue
            val blockingClear = mergedClears.values.firstOrNull { clear ->
                h.visitedAtMs <= clear.clearedBeforeMs &&
                    HybridLogicalClock.clamp(h.updatedAt, nowMs) < HybridLogicalClock.clamp(clear.clearedAt, nowMs)
            }
            if (blockingClear != null) {
                mergedHistory[key] = h.copy(url = "", title = "", deleted = true, updatedAt = blockingClear.clearedAt)
            }
        }

        // 6. Outbox (non-expired, valid URLs)
        val mergedOutbox = LinkedHashMap<String, SyncSentTab>()
        for (item in local.outbox) {
            if (item.expiresAtMs > nowMs && SyncIds.isAllowedSyncUrl(item.url)) {
                mergedOutbox[item.id] = item
            }
        }

        val sortedFolders = repairedFolders.values.sortedWith { a, b ->
            FractionalOrderKey.compareOrdered(a.orderKey, a.id, b.orderKey, b.id)
        }
        val sortedBookmarks = repairedBookmarks.values.sortedWith { a, b ->
            FractionalOrderKey.compareOrdered(a.orderKey, a.id, b.orderKey, b.id)
        }
        val sortedShortcuts = mergedShortcuts.values.sortedWith { a, b ->
            FractionalOrderKey.compareOrdered(a.orderKey, a.id, b.orderKey, b.id)
        }
        val sortedHistory = mergedHistory.values.sortedByDescending { it.visitedAtMs }

        val nextState = SyncMergeState(
            hasEverSynced = true,
            lastSyncEpochMs = nowMs,
            lastSyncedBookmarkIds = sortedBookmarks.filter { !it.deleted }.map { it.id }.toSet(),
            lastSyncedFolderIds = sortedFolders.filter { !it.deleted }.map { it.id }.toSet(),
            lastSyncedShortcutIds = sortedShortcuts.filter { !it.deleted }.map { it.id }.toSet(),
            lastSyncedHistoryUrls = sortedHistory.filter { !it.deleted }.map { it.stableKey() }.toSet(),
        )

        return SyncMergeResult(
            merged = SyncLocalSnapshot(
                folders = sortedFolders,
                bookmarks = sortedBookmarks,
                shortcuts = sortedShortcuts,
                history = sortedHistory,
                historyClears = mergedClears.values.toList(),
                settings = mergedSettings,
                openTabs = local.openTabs.filter { SyncIds.isAllowedSyncUrl(it.url) }.take(SyncConstants.MAX_OPEN_TABS),
                outbox = mergedOutbox.values.toList(),
            ),
            nextState = nextState,
            massDeletionGuardedCategories = guarded,
            staleDeviceAdoptedRemote = staleAdopted,
        )
    }

    private fun mergeSettings(
        local: Map<String, SyncSettingChange>,
        remotes: List<Map<String, SyncSettingChange>>,
        nowMs: Long,
    ): Map<String, SyncSettingChange> {
        val allSources = listOf(local) + remotes
        val standalone = LinkedHashMap<String, SyncSettingChange>()
        val groups = LinkedHashMap<String, Pair<HlcTimestamp, Map<String, SyncSettingChange>>>()

        for (src in allSources) {
            val groupedBuckets = LinkedHashMap<String, MutableMap<String, SyncSettingChange>>()
            for ((key, change) in src) {
                if (!SyncSettingsPolicy.validateValue(key, change.value)) continue
                val grp = SyncSettingsPolicy.groupFor(key)
                if (grp != null) {
                    groupedBuckets.getOrPut(grp) { LinkedHashMap() }[key] = change.copy(group = grp)
                } else {
                    val existing = standalone[key]
                    if (existing == null || resolveLww(change.updatedAt, false, existing.updatedAt, false, nowMs)) {
                        standalone[key] = change
                    }
                }
            }
            for ((grp, bucket) in groupedBuckets) {
                val maxTs = bucket.values.maxOf { it.updatedAt }
                val existing = groups[grp]
                if (existing == null || resolveLww(maxTs, false, existing.first, false, nowMs)) {
                    groups[grp] = maxTs to bucket
                }
            }
        }

        val out = LinkedHashMap<String, SyncSettingChange>(standalone)
        for ((_, pair) in groups) {
            out.putAll(pair.second)
        }
        return out
    }
}
