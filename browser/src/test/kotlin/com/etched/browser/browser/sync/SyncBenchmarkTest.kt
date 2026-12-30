// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncBenchmarkTest {

    @Test
    fun benchmark5kBookmarksAnd10kHistoryEntries() = kotlinx.coroutines.runBlocking {
        val backend = InMemorySyncFolderBackend()
        val storage = SyncVaultStorage(backend)
        val pass = "bench-passphrase-99!".toCharArray()
        val now = 200L * 86_400_000L
        val (meta, key) = storage.openOrCreateVault(pass, now, iterations = 100_000)!!
        val ts = HlcTimestamp(now, 0, "devBench")

        val bookmarks = (1..5_000).map { i ->
            val url = "https://example$i.org/path/$i"
            SyncBookmark(
                id = SyncIds.bookmarkSyncId(meta.vaultId, url),
                url = url,
                title = "Bookmark $i",
                orderKey = FractionalOrderKey.initial(i),
                createdAtMs = now - i * 1000L,
                updatedAt = ts,
            )
        }
        val history = (1..10_000).map { i ->
            val url = "https://hist$i.example.com/article/$i"
            SyncHistoryEntry(
                url = url,
                title = "Article $i",
                visitedAtMs = now - (i % 60) * 86_400_000L,
                visitCount = 1,
                updatedAt = ts,
                syncId = SyncIds.historySyncId(meta.vaultId, url),
            )
        }
        val snap = SyncLocalSnapshot(bookmarks = bookmarks, history = history)

        val rt = Runtime.getRuntime()
        System.gc()
        val heapBefore = rt.totalMemory() - rt.freeMemory()
        val t0 = System.nanoTime()

        storage.writeDeviceCommit(
            vaultId = meta.vaultId,
            masterKey = key,
            deviceId = "devBench",
            deviceName = "BenchDevice",
            seq = 1L,
            nowMs = now,
            snapshot = snap,
            includeHistory = true,
            includeTabs = false,
        )
        val tWrite = System.nanoTime()

        val peer = storage.readPeers(meta.vaultId, key, "devOther", emptyMap()).single()
        assertEquals(PeerReadStatus.OK, peer.status)
        val merged = SyncMergeEngine.mergeAll(
            SyncLocalSnapshot(),
            listOf(peer.data!!.snapshot),
            SyncMergeState(),
            now,
        )
        val tEnd = System.nanoTime()
        val heapAfter = rt.totalMemory() - rt.freeMemory()

        assertEquals(5_000, merged.merged.bookmarks.size)
        assertEquals(10_000, merged.merged.history.size)

        val writeMs = (tWrite - t0) / 1_000_000L
        val readMergeMs = (tEnd - tWrite) / 1_000_000L
        val totalMs = (tEnd - t0) / 1_000_000L
        val heapDeltaMb = ((heapAfter - heapBefore) / (1024.0 * 1024.0)).coerceAtLeast(0.0)
        println("SYNC_BENCHMARK_5K_10K: writeMs=$writeMs readMergeMs=$readMergeMs totalMs=$totalMs heapDeltaMb=${"%.2f".format(heapDeltaMb)}")
        assertTrue("Sync 5k+10k took too long: ${totalMs}ms", totalMs < 30_000L)
    }
}
