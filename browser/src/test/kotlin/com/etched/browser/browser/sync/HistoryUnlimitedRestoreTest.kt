// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HistoryUnlimitedRestoreTest {

    @Test
    fun twoYearOldLiveHistoryIsPreservedAndDeletionMarkerBlocksResurrection() {
        val nowMs = 1_800_000_000_000L
        val twoYearsMs = 2L * 365 * 24 * 60 * 60 * 1000
        val oldVisitMs = nowMs - twoYearsMs
        val oldHlc = HlcTimestamp(oldVisitMs, 1, "devA")
        val newerDeleteHlc = HlcTimestamp(oldVisitMs + 60_000L, 1, "devB")

        val oldKeep = SyncHistoryEntry(
            url = "https://archive.example/keep-2y",
            title = "Two years old",
            visitedAtMs = oldVisitMs,
            visitCount = 3,
            updatedAt = oldHlc,
            deleted = false,
            syncId = "hist_keep_2y",
        )
        val oldResurrect = SyncHistoryEntry(
            url = "https://archive.example/deleted-2y",
            title = "Should stay deleted",
            visitedAtMs = oldVisitMs,
            visitCount = 1,
            updatedAt = oldHlc,
            deleted = false,
            syncId = "hist_del_2y",
        )
        val oldTombstone = SyncHistoryEntry(
            url = "",
            title = "",
            visitedAtMs = oldVisitMs,
            visitCount = 1,
            updatedAt = newerDeleteHlc,
            deleted = true,
            syncId = "hist_del_2y",
        )

        val result = SyncMergeEngine.mergeAll(
            local = SyncLocalSnapshot(history = listOf(oldKeep, oldResurrect)),
            remotes = listOf(SyncLocalSnapshot(history = listOf(oldTombstone))),
            state = SyncMergeState(hasEverSynced = true, lastSyncEpochMs = nowMs - 86_400_000L),
            nowMs = nowMs,
        )

        val live = result.merged.history.filter { !it.deleted }
        assertEquals(1, live.size)
        assertEquals("https://archive.example/keep-2y", live[0].url)
        assertEquals(oldVisitMs, live[0].visitedAtMs)

        // Tombstone retention is strictly >= 3 years.
        assertTrue(SyncConstants.TOMBSTONE_RETENTION_MS >= 3L * 365 * 24 * 60 * 60 * 1000)
        // Old chunk and new chunk filenames both validate.
        assertTrue(SyncVaultStorage.VALID_FILE_REGEX.matches("history-2024-01.5.esync"))
        assertTrue(SyncVaultStorage.VALID_FILE_REGEX.matches("history-2024-01-p1.5.esync"))
        assertTrue(SyncVaultStorage.VALID_FILE_REGEX.matches("history-2024-01-p12.42.esync"))
        assertFalse(SyncVaultStorage.VALID_FILE_REGEX.matches("history-2024-01-px.5.esync"))
    }

    @Test
    fun chunkedStoragePreservesOver20000EntriesInSingleMonthWithoutLoss() = kotlinx.coroutines.runBlocking {
        val backend = InMemorySyncFolderBackend()
        val storage = SyncVaultStorage(backend)
        val (meta, masterKey) = storage.openOrCreateVault("StrongPass123!".toCharArray(), 1_700_000_000_000L, iterations = 1_000)!!
        val total = 22_000
        val twoYearsAgo = 1_700_000_000_000L - (2L * 365 * 24 * 60 * 60 * 1000)
        val entries = ArrayList<SyncHistoryEntry>(total)
        for (i in 0 until total) {
            entries.add(
                SyncHistoryEntry(
                    url = "https://h.example/p/$i",
                    title = "Page $i",
                    visitedAtMs = twoYearsAgo + i * 100L,
                    visitCount = 1,
                    updatedAt = HlcTimestamp(twoYearsAgo + i * 100L, 0, "devA"),
                    deleted = false,
                    syncId = "hist_$i",
                ),
            )
        }

        storage.writeDeviceCommit(
            vaultId = meta.vaultId,
            masterKey = masterKey,
            deviceId = "devA",
            deviceName = "Phone A",
            seq = 1L,
            nowMs = 1_700_000_000_000L,
            snapshot = SyncLocalSnapshot(history = entries),
            includeHistory = true,
            includeTabs = false,
        )

        val peerResults = storage.readPeers(meta.vaultId, masterKey, ownDeviceId = "devB", peerCursors = emptyMap())
        assertEquals(1, peerResults.size)
        assertEquals(PeerReadStatus.OK, peerResults[0].status)
        assertEquals(total, peerResults[0].data!!.snapshot.history.size)

        // Confirm chunked files were created (22,000 / 10,000 = 3 files).
        val devFiles = backend.list("${SyncVaultStorage.DEVICES_DIR}/devA").map { it.name }
        assertTrue(devFiles.any { it.contains("-p1.1.esync") })
        assertTrue(devFiles.any { it.contains("-p2.1.esync") })
    }

    @Test
    fun benchmark100kHistoryEntriesRoundTrip() = kotlinx.coroutines.runBlocking {
        val backend = InMemorySyncFolderBackend()
        val storage = SyncVaultStorage(backend)
        val (meta, masterKey) = storage.openOrCreateVault("StrongPass123!".toCharArray(), 1_700_000_000_000L, iterations = 1_000)!!
        val total = 100_000
        val monthMs = 31L * 24 * 60 * 60 * 1000
        val baseMs = 1_700_000_000_000L - (2L * 365 * 24 * 60 * 60 * 1000)
        val entries = ArrayList<SyncHistoryEntry>(total)
        for (i in 0 until total) {
            val bucketOffset = (i / 25_000) * monthMs
            val ts = baseMs + bucketOffset + (i % 25_000) * 100L
            entries.add(
                SyncHistoryEntry(
                    url = "https://b.example/$i",
                    title = "B$i",
                    visitedAtMs = ts,
                    visitCount = 1,
                    updatedAt = HlcTimestamp(ts, 0, "devA"),
                    deleted = false,
                    syncId = "b_$i",
                ),
            )
        }

        val rt = Runtime.getRuntime()
        rt.gc()
        val memBeforeMb = (rt.totalMemory() - rt.freeMemory()) / (1024 * 1024)
        val t0 = System.nanoTime()
        storage.writeDeviceCommit(
            vaultId = meta.vaultId,
            masterKey = masterKey,
            deviceId = "devA",
            deviceName = "Bench Phone",
            seq = 1L,
            nowMs = 1_700_000_000_000L,
            snapshot = SyncLocalSnapshot(history = entries),
            includeHistory = true,
            includeTabs = false,
        )
        val writeMs = (System.nanoTime() - t0) / 1_000_000L
        val t1 = System.nanoTime()
        val read = storage.readPeers(meta.vaultId, masterKey, ownDeviceId = "devB", peerCursors = emptyMap())
        val readMs = (System.nanoTime() - t1) / 1_000_000L
        val memAfterMb = (rt.totalMemory() - rt.freeMemory()) / (1024 * 1024)
        println("BENCH_100K: count=${read[0].data!!.snapshot.history.size} writeMs=$writeMs readMs=$readMs memBeforeMb=$memBeforeMb memAfterMb=$memAfterMb")
        assertEquals(PeerReadStatus.OK, read[0].status)
        assertEquals(total, read[0].data!!.snapshot.history.size)
    }
}
