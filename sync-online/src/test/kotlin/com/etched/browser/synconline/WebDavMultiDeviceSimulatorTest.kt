// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.synconline

import com.etched.browser.browser.sync.HlcTimestamp
import com.etched.browser.browser.sync.PeerCursor
import com.etched.browser.browser.sync.PeerReadStatus
import com.etched.browser.browser.sync.SyncBookmark
import com.etched.browser.browser.sync.SyncBookmarkFolder
import com.etched.browser.browser.sync.SyncLocalSnapshot
import com.etched.browser.browser.sync.SyncMergeEngine
import com.etched.browser.browser.sync.SyncMergeState
import com.etched.browser.browser.sync.SyncShortcut
import com.etched.browser.browser.sync.SyncVaultStorage
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class WebDavMultiDeviceSimulatorTest {
    private lateinit var server: FakeWebDavServer

    @Before
    fun setUp() {
        server = FakeWebDavServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.stop()
    }

    @Test
    fun threeDevicesConvergeOverWebDavBackendAndHandleReinstall() = kotlinx.coroutines.runBlocking {
        val devIds = listOf("devA", "devB", "devC")
        val backends = devIds.associateWith {
            WebDavSyncBackend(WebDavConfig(server.baseUrl, "alice", "secret-pass"), allowLoopbackHttpForTests = true)
        }
        val storages = backends.mapValues { SyncVaultStorage(it.value) }
        val pass = "Sim-WebDav-Pass-99!".toCharArray()
        val now = 200L * 86_400_000L

        val (meta, key) = storages["devA"]!!.openOrCreateVault(pass, now, iterations = 100_000)!!
        val snaps = mutableMapOf<String, SyncLocalSnapshot>()
        val states = mutableMapOf<String, SyncMergeState>()
        val cursors = mutableMapOf<String, MutableMap<String, PeerCursor>>()
        val seqs = mutableMapOf<String, Long>()

        for (id in devIds) {
            snaps[id] = SyncLocalSnapshot()
            states[id] = SyncMergeState()
            cursors[id] = mutableMapOf()
            seqs[id] = 0L
        }

        // Seed distinct items on all 3 devices (bookmarks, nested folders, shortcuts)
        val t0 = HlcTimestamp(now, 0, "devA")
        snaps["devA"] = SyncLocalSnapshot(
            folders = listOf(SyncBookmarkFolder("fld_work", "Work", null, "a0", t0)),
            bookmarks = listOf(SyncBookmark("bm_a1", "https://a1.example/", "A1", "fld_work", "a0", now, t0)),
            shortcuts = listOf(SyncShortcut("sc_a", "https://sc-a.example/", "SCA", null, "a0", now, t0)),
        )
        val t1 = HlcTimestamp(now + 1000L, 0, "devB")
        snaps["devB"] = SyncLocalSnapshot(
            folders = listOf(SyncBookmarkFolder("fld_proj", "Projects", "fld_work", "a0", t1)),
            bookmarks = listOf(SyncBookmark("bm_b1", "https://b1.example/", "B1", "fld_proj", "a0", now, t1)),
        )
        val t2 = HlcTimestamp(now + 2000L, 0, "devC")
        snaps["devC"] = SyncLocalSnapshot(
            bookmarks = listOf(SyncBookmark("bm_c1", "https://c1.example/", "C1", null, "a0", now, t2)),
        )

        // Two convergence rounds
        repeat(2) { round ->
            for (id in devIds) {
                val st = storages[id]!!
                val cur = cursors[id]!!
                val peers = st.readPeers(meta.vaultId, key, id, cur)
                val remotes = peers.filter { it.status == PeerReadStatus.OK }.mapNotNull { p ->
                    val d = p.data!!
                    cur[p.deviceId] = PeerCursor(d.seq, d.manifestSha256)
                    d.snapshot
                }
                val merged = SyncMergeEngine.mergeAll(snaps[id]!!, remotes, states[id]!!, now + round * 5000L)
                snaps[id] = merged.merged
                states[id] = merged.nextState
                val nextSeq = seqs[id]!! + 1L
                seqs[id] = nextSeq
                st.writeDeviceCommit(meta.vaultId, key, id, "Device $id", nextSeq, now + round * 5000L, merged.merged, false, false)
            }
        }

        val liveA = snaps["devA"]!!.bookmarks.filter { !it.deleted }.map { it.url }.toSet()
        val liveB = snaps["devB"]!!.bookmarks.filter { !it.deleted }.map { it.url }.toSet()
        val liveC = snaps["devC"]!!.bookmarks.filter { !it.deleted }.map { it.url }.toSet()
        assertEquals(setOf("https://a1.example/", "https://b1.example/", "https://c1.example/"), liveA)
        assertEquals(liveA, liveB)
        assertEquals(liveA, liveC)

        // Simulate fresh reinstall on devD joining existing WebDAV vault
        val devDBackend = WebDavSyncBackend(WebDavConfig(server.baseUrl, "alice", "secret-pass"), allowLoopbackHttpForTests = true)
        val devDStorage = SyncVaultStorage(devDBackend)
        val joined = devDStorage.openOrCreateVault(pass, now + 10_000L, iterations = 100_000)!!
        assertEquals(meta.vaultId, joined.first.vaultId)
        val dPeers = devDStorage.readPeers(meta.vaultId, joined.second, "devD", emptyMap())
        val dMerged = SyncMergeEngine.mergeAll(
            SyncLocalSnapshot(),
            dPeers.mapNotNull { it.data?.snapshot },
            SyncMergeState(),
            now + 10_000L,
        )
        assertEquals(3, dMerged.merged.bookmarks.count { !it.deleted })
        assertEquals(2, dMerged.merged.folders.count { !it.deleted })
        assertEquals(1, dMerged.merged.shortcuts.count { !it.deleted })
        assertTrue(dMerged.merged.bookmarks.any { it.url == "https://b1.example/" && it.folderId == "fld_proj" })
    }

    @Test
    fun benchmark5000BookmarksOverFakeWebDavServer() = kotlinx.coroutines.runBlocking {
        val backendA = WebDavSyncBackend(WebDavConfig(server.baseUrl, "alice", "secret-pass"), allowLoopbackHttpForTests = true)
        val backendB = WebDavSyncBackend(WebDavConfig(server.baseUrl, "alice", "secret-pass"), allowLoopbackHttpForTests = true)
        val storageA = SyncVaultStorage(backendA)
        val storageB = SyncVaultStorage(backendB)
        val now = 200L * 86_400_000L
        val (meta, key) = storageA.openOrCreateVault("Bench-Pass-99!".toCharArray(), now, iterations = 100_000)!!
        val ts = HlcTimestamp(now, 0, "devA")
        val bookmarks = (0 until 5_000).map { i ->
            SyncBookmark("bm_$i", "https://bench.example/item/$i", "Item $i", null, "a$i", now, ts)
        }
        val t0 = System.nanoTime()
        storageA.writeDeviceCommit(meta.vaultId, key, "devA", "Phone A", 1L, now, SyncLocalSnapshot(bookmarks = bookmarks), false, false)
        val pushMs = (System.nanoTime() - t0) / 1_000_000L
        val t1 = System.nanoTime()
        val peers = storageB.readPeers(meta.vaultId, key, "devB", emptyMap())
        val merged = SyncMergeEngine.mergeAll(SyncLocalSnapshot(), peers.mapNotNull { it.data?.snapshot }, SyncMergeState(), now)
        val pullMs = (System.nanoTime() - t1) / 1_000_000L
        println("WEBDAV_5K_BENCH pushMs=$pushMs pullMergeMs=$pullMs totalMs=${pushMs + pullMs} count=${merged.merged.bookmarks.size}")
        assertEquals(5_000, merged.merged.bookmarks.size)
    }
}
