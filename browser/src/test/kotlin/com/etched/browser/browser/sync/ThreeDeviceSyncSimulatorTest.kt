// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser.sync

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.random.Random

/**
 * 3-device convergence simulator driving [SyncVaultStorage] + [SyncMergeEngine] + [SyncCrypto]
 * across 1,000 seeded random sequences of operations and partial/out-of-order sync schedules.
 */
class ThreeDeviceSyncSimulatorTest {

    private class SimDevice(
        val id: String,
        var nowMs: Long,
    ) {
        val clock = HybridLogicalClock(id) { nowMs }
        var snapshot = SyncLocalSnapshot()
        var mergeState = SyncMergeState()
        var seq = 0L
        val cursors = HashMap<String, PeerCursor>()
    }

    @Test
    fun threeDevicesConvergeAcross1000SeededSequences() = kotlinx.coroutines.runBlocking {
        val pass = "sim-passphrase-99".toCharArray()
        // Shared vault key created once for fast 1,000-seed simulation.
        val initBackend = InMemorySyncFolderBackend()
        val initStorage = SyncVaultStorage(initBackend)
        val (meta, masterKey) = initStorage.openOrCreateVault(pass, 1_000_000L, iterations = 100_000)!!
        val vaultMetaBytes = meta.toJson().toString().toByteArray(Charsets.UTF_8)

        val urls = listOf(
            "https://example.com/a",
            "https://example.com/b",
            "https://mozilla.org/docs",
            "https://news.ycombinator.com/",
        )
        val folderIds = listOf("fld_1", "fld_2", "fld_3")

        for (seed in 0 until 1_000) {
            val rng = Random(seed)
            val backend = InMemorySyncFolderBackend()
            backend.writeBytes(SyncVaultStorage.VAULT_META_PATH, vaultMetaBytes)
            val storage = SyncVaultStorage(backend)

            var simNow = 200L * 86_400_000L
            val devs = listOf(
                SimDevice("devA", simNow),
                SimDevice("devB", simNow + rng.nextLong(-5_000L, 5_000L)),
                SimDevice("devC", simNow + rng.nextLong(-5_000L, 5_000L)),
            )

            // Apply random mutations across the 3 devices and interleaved syncs.
            val ops = 12
            for (step in 0 until ops) {
                simNow += 1_000L
                val d = devs[rng.nextInt(devs.size)]
                d.nowMs = simNow
                mutateDevice(d, rng, meta.vaultId, urls, folderIds)

                if (rng.nextBoolean()) {
                    syncDevice(d, storage, meta.vaultId, masterKey, simNow)
                }
            }

            // Final quiescence round: every device syncs twice until all peers are observed cleanly.
            simNow += 1_000L
            for (round in 0 until 2) {
                for (d in devs) {
                    d.nowMs = simNow
                    syncDevice(d, storage, meta.vaultId, masterKey, simNow)
                }
            }

            val canonicalA = canonicalState(devs[0].snapshot)
            val canonicalB = canonicalState(devs[1].snapshot)
            val canonicalC = canonicalState(devs[2].snapshot)
            assertEquals("Seed $seed: devA vs devB diverged", canonicalA, canonicalB)
            assertEquals("Seed $seed: devA vs devC diverged", canonicalA, canonicalC)
        }
    }

    private fun mutateDevice(
        d: SimDevice,
        rng: Random,
        vaultId: String,
        urls: List<String>,
        folderIds: List<String>,
    ) {
        val ts = d.clock.tick()
        val folders = d.snapshot.folders.associateBy { it.id }.toMutableMap()
        val bookmarks = d.snapshot.bookmarks.associateBy { it.id }.toMutableMap()
        val shortcuts = d.snapshot.shortcuts.associateBy { it.id }.toMutableMap()
        val history = d.snapshot.history.associateBy { it.url }.toMutableMap()
        val settings = d.snapshot.settings.toMutableMap()

        when (rng.nextInt(6)) {
            0 -> { // Add/update bookmark (possibly with folder)
                val url = urls[rng.nextInt(urls.size)]
                val id = SyncIds.bookmarkSyncId(vaultId, url)
                val fld = if (rng.nextBoolean()) folderIds[rng.nextInt(folderIds.size)] else null
                bookmarks[id] = SyncBookmark(
                    id = id,
                    url = url,
                    title = "Title-${rng.nextInt(50)}",
                    folderId = fld,
                    orderKey = FractionalOrderKey.initial(rng.nextInt(20)),
                    createdAtMs = d.nowMs,
                    updatedAt = ts,
                    deleted = false,
                )
            }
            1 -> { // Delete bookmark if any
                val target = bookmarks.values.firstOrNull { !it.deleted }
                if (target != null) {
                    bookmarks[target.id] = target.copy(updatedAt = ts, deleted = true)
                }
            }
            2 -> { // Create/move/cycle/delete folder
                val fid = folderIds[rng.nextInt(folderIds.size)]
                val parent = if (rng.nextInt(4) == 0) folderIds[rng.nextInt(folderIds.size)] else null
                val del = rng.nextInt(5) == 0
                folders[fid] = SyncBookmarkFolder(
                    id = fid,
                    name = "Folder-${rng.nextInt(10)}",
                    parentId = parent,
                    orderKey = FractionalOrderKey.initial(rng.nextInt(10)),
                    updatedAt = ts,
                    deleted = del,
                )
            }
            3 -> { // Add or delete shortcut
                val url = urls[rng.nextInt(urls.size)]
                val id = SyncIds.shortcutSyncId(vaultId, url)
                shortcuts[id] = SyncShortcut(
                    id = id,
                    url = url,
                    title = "SC-${rng.nextInt(20)}",
                    orderKey = FractionalOrderKey.initial(rng.nextInt(10)),
                    createdAtMs = d.nowMs,
                    updatedAt = ts,
                    deleted = rng.nextInt(4) == 0,
                )
            }
            4 -> { // Visit or delete history
                val url = urls[rng.nextInt(urls.size)]
                history[url] = SyncHistoryEntry(
                    url = url,
                    title = "Hist-${rng.nextInt(20)}",
                    visitedAtMs = d.nowMs,
                    visitCount = 1,
                    updatedAt = ts,
                    deleted = rng.nextInt(4) == 0,
                )
            }
            5 -> { // Change allowlisted setting
                settings["httpsOnly"] = SyncSettingChange(
                    key = "httpsOnly",
                    value = rng.nextBoolean().toString(),
                    group = null,
                    updatedAt = ts,
                )
            }
        }
        d.snapshot = d.snapshot.copy(
            folders = folders.values.toList(),
            bookmarks = bookmarks.values.toList(),
            shortcuts = shortcuts.values.toList(),
            history = history.values.toList(),
            settings = settings,
        )
    }

    private suspend fun syncDevice(
        d: SimDevice,
        storage: SyncVaultStorage,
        vaultId: String,
        masterKey: ByteArray,
        nowMs: Long,
    ) {
        val peerResults = storage.readPeers(vaultId, masterKey, d.id, d.cursors)
        val remotes = peerResults.mapNotNull { it.data?.snapshot }
        val result = SyncMergeEngine.mergeAll(d.snapshot, remotes, d.mergeState, nowMs)
        d.snapshot = result.merged
        d.mergeState = result.nextState
        for (peer in peerResults) {
            val data = peer.data ?: continue
            d.cursors[peer.deviceId] = PeerCursor(data.seq, data.manifestSha256)
        }
        d.seq += 1L
        storage.writeDeviceCommit(
            vaultId = vaultId,
            masterKey = masterKey,
            deviceId = d.id,
            deviceName = d.id,
            seq = d.seq,
            nowMs = nowMs,
            snapshot = d.snapshot,
            includeHistory = true,
            includeTabs = false,
        )
    }

    private fun canonicalState(snap: SyncLocalSnapshot): String = buildString {
        snap.folders.filter { !it.deleted }.sortedBy { it.id }.forEach {
            append("F:${it.id}:${it.name}:${it.parentId}\n")
        }
        snap.bookmarks.filter { !it.deleted }.sortedBy { it.id }.forEach {
            append("B:${it.id}:${it.url}:${it.title}:${it.folderId}\n")
        }
        snap.shortcuts.filter { !it.deleted }.sortedBy { it.id }.forEach {
            append("S:${it.id}:${it.url}:${it.title}\n")
        }
        snap.history.filter { !it.deleted }.sortedBy { it.url }.forEach {
            append("H:${it.url}:${it.title}:${it.visitedAtMs}\n")
        }
        snap.settings.toSortedMap().forEach { (k, v) ->
            append("P:$k=${v.value}\n")
        }
    }
}
