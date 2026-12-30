// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.synconline

import com.etched.browser.browser.sync.DualSyncPolicy
import com.etched.browser.browser.sync.HlcTimestamp
import com.etched.browser.browser.sync.PeerCursor
import com.etched.browser.browser.sync.PeerReadStatus
import com.etched.browser.browser.sync.SyncBookmark
import com.etched.browser.browser.sync.SyncBookmarkFolder
import com.etched.browser.browser.sync.SyncConstants
import com.etched.browser.browser.sync.SyncCrypto
import com.etched.browser.browser.sync.SyncFileEntry
import com.etched.browser.browser.sync.SyncFolderBackend
import com.etched.browser.browser.sync.SyncHistoryClear
import com.etched.browser.browser.sync.SyncHistoryEntry
import com.etched.browser.browser.sync.SyncIds
import com.etched.browser.browser.sync.SyncLocalSnapshot
import com.etched.browser.browser.sync.SyncMergeEngine
import com.etched.browser.browser.sync.SyncMergeState
import com.etched.browser.browser.sync.SyncSentTab
import com.etched.browser.browser.sync.SyncStorageException
import com.etched.browser.browser.sync.SyncTriggerPolicy
import com.etched.browser.browser.sync.SyncVaultStorage
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.ConcurrentHashMap

internal class MemoryFolderBackend(
    @Volatile var offline: Boolean = false,
) : SyncFolderBackend {
    override val requiresNetwork: Boolean = false
    val files = ConcurrentHashMap<String, ByteArray>()
    val dirs = ConcurrentHashMap.newKeySet<String>()

    override suspend fun folderDisplayName(): String = "MemoryFolder"

    override suspend fun list(dirPath: String): List<SyncFileEntry> {
        if (offline) throw SyncStorageException.FolderUnavailable("Folder offline")
        val dir = dirPath.trim('/')
        val prefix = if (dir.isEmpty()) "" else "$dir/"
        val seen = LinkedHashMap<String, SyncFileEntry>()
        for ((path, bytes) in files) {
            if (!path.startsWith(prefix)) continue
            val rest = path.removePrefix(prefix)
            if ('/' !in rest) {
                seen[rest] = SyncFileEntry(rest, isDirectory = false, sizeBytes = bytes.size.toLong(), lastModifiedMs = 0L)
            } else {
                val sub = rest.substringBefore('/')
                seen[sub] = SyncFileEntry(sub, isDirectory = true, sizeBytes = 0L, lastModifiedMs = 0L)
            }
        }
        for (d in dirs) {
            if (!d.startsWith(prefix)) continue
            val rest = d.removePrefix(prefix)
            if (rest.isNotEmpty() && '/' !in rest) {
                seen.putIfAbsent(rest, SyncFileEntry(rest, isDirectory = true, sizeBytes = 0L, lastModifiedMs = 0L))
            }
        }
        return seen.values.toList()
    }

    override suspend fun readBytes(filePath: String, maxBytes: Int): ByteArray? {
        if (offline) throw SyncStorageException.FolderUnavailable("Folder offline")
        val data = files[filePath.trim('/')] ?: return null
        if (data.size > maxBytes) throw SyncStorageException.WriteFailed("File too large")
        return data.copyOf()
    }

    override suspend fun writeBytes(relativePath: String, bytes: ByteArray) {
        if (offline) throw SyncStorageException.FolderUnavailable("Folder offline")
        val p = relativePath.trim('/')
        if ('/' in p) mkdirs(p.substringBeforeLast('/'))
        files[p] = bytes.copyOf()
    }

    override suspend fun writeBytesIfAbsent(relativePath: String, bytes: ByteArray): Boolean {
        if (offline) throw SyncStorageException.FolderUnavailable("Folder offline")
        val p = relativePath.trim('/')
        if ('/' in p) mkdirs(p.substringBeforeLast('/'))
        return files.putIfAbsent(p, bytes.copyOf()) == null
    }

    override suspend fun rename(relativePath: String, newName: String): Boolean {
        if (offline) throw SyncStorageException.FolderUnavailable("Folder offline")
        val p = relativePath.trim('/')
        val data = files.remove(p) ?: return false
        val target = if ('/' in p) "${p.substringBeforeLast('/')}/$newName" else newName
        files[target] = data
        return true
    }

    override suspend fun delete(relativePath: String): Boolean {
        if (offline) throw SyncStorageException.FolderUnavailable("Folder offline")
        val p = relativePath.trim('/')
        if (files.remove(p) != null) return true
        val removed = files.keys.filter { it.startsWith("$p/") }.onEach { files.remove(it) }.isNotEmpty()
        val removedDirs = dirs.removeIf { it == p || it.startsWith("$p/") }
        return removed || removedDirs
    }

    override suspend fun mkdirs(relativeDir: String) {
        if (offline) throw SyncStorageException.FolderUnavailable("Folder offline")
        val parts = relativeDir.trim('/').split('/').filter { it.isNotEmpty() }
        var cur = ""
        for (part in parts) {
            cur = if (cur.isEmpty()) part else "$cur/$part"
            dirs.add(cur)
        }
    }

    override suspend fun stat(filePath: String): SyncFileEntry? {
        if (offline) throw SyncStorageException.FolderUnavailable("Folder offline")
        val p = filePath.trim('/')
        files[p]?.let { return SyncFileEntry(p.substringAfterLast('/'), false, it.size.toLong(), 0L) }
        if (dirs.contains(p)) return SyncFileEntry(p.substringAfterLast('/'), true, 0L, 0L)
        return null
    }
}

class DualBackendSyncSimulatorTest {
    private lateinit var server: FakeWebDavServer
    private lateinit var folderBackend: MemoryFolderBackend
    private lateinit var webDavBackend: WebDavSyncBackend

    @Before
    fun setUp() {
        server = FakeWebDavServer()
        server.start()
        folderBackend = MemoryFolderBackend()
        webDavBackend = WebDavSyncBackend(
            WebDavConfig(server.baseUrl, "alice", "secret-pass"),
            allowLoopbackHttpForTests = true,
        )
    }

    @After
    fun tearDown() {
        server.stop()
    }

    @Test
    fun folderOnlyWebDavOnlyAndDualBridgeConvergeWithDeletesAndHistoryClear() = kotlinx.coroutines.runBlocking {
        val now = 200L * 86_400_000L
        val pass = "Dual-Replica-Pass-99!".toCharArray()
        val fStorage = SyncVaultStorage(folderBackend)
        val wStorage = SyncVaultStorage(webDavBackend)

        // Device F creates vault on Folder; Device B attaches empty WebDAV with SAME VaultMeta.
        val (meta, key) = fStorage.openOrCreateVault(pass, now, iterations = 100_000)!!
        assertTrue(wStorage.createVaultWithExistingMeta(meta))
        val wMeta = wStorage.readVaultMeta()!!
        assertEquals(meta.vaultId, wMeta.vaultId)
        assertEquals(meta.saltBase64, wMeta.saltBase64)
        assertEquals(meta.keyCheckBlobBase64, wMeta.keyCheckBlobBase64)
        // Second create on WebDAV must never overwrite.
        assertFalse(wStorage.createVaultWithExistingMeta(meta))

        val snaps = mutableMapOf(
            "devF" to SyncLocalSnapshot(),
            "devW" to SyncLocalSnapshot(),
            "devB" to SyncLocalSnapshot(),
        )
        val states = mutableMapOf(
            "devF" to SyncMergeState(),
            "devW" to SyncMergeState(),
            "devB" to SyncMergeState(),
        )
        val seqs = mutableMapOf("devF" to 0L, "devW" to 0L, "devB" to 0L)

        suspend fun syncDevice(id: String, storages: List<SyncVaultStorage>, t: Long) {
            val allPeers = storages.flatMap { it.readPeers(meta.vaultId, key, id, emptyMap()) }
            val (remotes, _) = DualSyncPolicy.collectPeerData(allPeers, id, t, mutableSetOf())
            val merged = SyncMergeEngine.mergeAll(snaps[id]!!, remotes, states[id]!!, t)
            snaps[id] = merged.merged
            states[id] = merged.nextState
            val nextSeq = seqs[id]!! + 1L
            seqs[id] = nextSeq
            for (st in storages) {
                st.writeDeviceCommit(meta.vaultId, key, id, id, nextSeq, t, merged.merged, includeHistory = true, includeTabs = false)
            }
        }

        val t0 = HlcTimestamp(now, 0, "devF")
        snaps["devF"] = SyncLocalSnapshot(
            folders = listOf(SyncBookmarkFolder("fld_1", "Reading", null, "a0", t0)),
            bookmarks = listOf(
                SyncBookmark(SyncIds.bookmarkSyncId(meta.vaultId, "https://f.example/"), "https://f.example/", "F", "fld_1", "a0", now, t0),
                SyncBookmark(SyncIds.bookmarkSyncId(meta.vaultId, "https://del.example/"), "https://del.example/", "Del", null, "a1", now, t0),
            ),
            history = listOf(
                SyncHistoryEntry("https://hist.example/", "H", now, 1, t0, syncId = SyncIds.historySyncId(meta.vaultId, "https://hist.example/")),
            ),
        )
        val t1 = HlcTimestamp(now + 1000L, 0, "devW")
        snaps["devW"] = SyncLocalSnapshot(
            bookmarks = listOf(
                SyncBookmark(SyncIds.bookmarkSyncId(meta.vaultId, "https://w.example/"), "https://w.example/", "W", null, "a0", now, t1),
            ),
        )

        // Round 1: F pushes to Folder, W pushes to WebDAV, B bridges both -> all converge with no dupes.
        syncDevice("devF", listOf(fStorage), now + 2000L)
        syncDevice("devW", listOf(wStorage), now + 2000L)
        syncDevice("devB", listOf(fStorage, wStorage), now + 3000L)
        syncDevice("devF", listOf(fStorage), now + 4000L)
        syncDevice("devW", listOf(wStorage), now + 4000L)

        val expected = setOf("https://f.example/", "https://w.example/", "https://del.example/")
        assertEquals(expected, snaps["devF"]!!.bookmarks.filter { !it.deleted }.map { it.url }.toSet())
        assertEquals(expected, snaps["devW"]!!.bookmarks.filter { !it.deleted }.map { it.url }.toSet())
        assertEquals(expected, snaps["devB"]!!.bookmarks.filter { !it.deleted }.map { it.url }.toSet())
        assertEquals(3, snaps["devB"]!!.bookmarks.count { !it.deleted })

        // Delete bookmark on F and clear history on W; bridge via B; confirm neither resurrects.
        val tDel = HlcTimestamp(now + 10_000L, 0, "devF")
        snaps["devF"] = snaps["devF"]!!.copy(
            bookmarks = snaps["devF"]!!.bookmarks.map {
                if (it.url == "https://del.example/") it.copy(deleted = true, updatedAt = tDel) else it
            },
        )
        val tClear = HlcTimestamp(now + 11_000L, 0, "devW")
        snaps["devW"] = snaps["devW"]!!.copy(
            history = emptyList(),
            historyClears = listOf(SyncHistoryClear("clr-1", now + 11_000L, tClear)),
        )
        syncDevice("devF", listOf(fStorage), now + 12_000L)
        syncDevice("devW", listOf(wStorage), now + 12_000L)
        syncDevice("devB", listOf(fStorage, wStorage), now + 13_000L)
        syncDevice("devF", listOf(fStorage), now + 14_000L)
        syncDevice("devW", listOf(wStorage), now + 14_000L)

        val afterDel = setOf("https://f.example/", "https://w.example/")
        assertEquals(afterDel, snaps["devF"]!!.bookmarks.filter { !it.deleted }.map { it.url }.toSet())
        assertEquals(afterDel, snaps["devW"]!!.bookmarks.filter { !it.deleted }.map { it.url }.toSet())
        assertEquals(afterDel, snaps["devB"]!!.bookmarks.filter { !it.deleted }.map { it.url }.toSet())
        assertTrue(snaps["devF"]!!.history.none { !it.deleted })
        assertTrue(snaps["devW"]!!.history.none { !it.deleted })
        assertTrue(snaps["devB"]!!.history.none { !it.deleted })
    }

    @Test
    fun offlineOrCorruptBackendDoesNotBlockOtherAndCatchesUpLater() = kotlinx.coroutines.runBlocking {
        val now = 200L * 86_400_000L
        val pass = "Catchup-Pass-99!".toCharArray()
        val fStorage = SyncVaultStorage(folderBackend)
        val wStorage = SyncVaultStorage(webDavBackend)
        val (meta, key) = fStorage.openOrCreateVault(pass, now, iterations = 100_000)!!
        assertTrue(wStorage.createVaultWithExistingMeta(meta))

        // Corrupt a peer dir on WebDAV while Folder is healthy.
        webDavBackend.writeBytes("EtchedSync/devices/corruptPeer/manifest.1.esync", "not-encrypted".toByteArray())
        val t0 = HlcTimestamp(now, 0, "devB")
        val snapB = SyncLocalSnapshot(
            bookmarks = listOf(SyncBookmark(SyncIds.bookmarkSyncId(meta.vaultId, "https://b.example/"), "https://b.example/", "B", null, "a0", now, t0)),
        )
        // Folder succeeds even if WebDAV has corrupt peer + temporary 503.
        server.forceStatusOnce = "*" to 503
        val wReadFailed = runCatching { wStorage.readPeers(meta.vaultId, key, "devB", emptyMap()) }.isFailure
        assertTrue(wReadFailed)
        fStorage.writeDeviceCommit(meta.vaultId, key, "devB", "Bridge", 1L, now, snapB, false, false)

        // When WebDAV recovers, corrupt peer is skipped cleanly and B pushes catch-up commit.
        val wPeers = wStorage.readPeers(meta.vaultId, key, "devB", emptyMap())
        assertEquals(PeerReadStatus.CORRUPT_SKIPPED, wPeers.first { it.deviceId == "corruptPeer" }.status)
        wStorage.writeDeviceCommit(meta.vaultId, key, "devB", "Bridge", 1L, now + 1000L, snapB, false, false)
        val wView = wStorage.readPeers(meta.vaultId, key, "devW", emptyMap()).first { it.deviceId == "devB" }
        assertEquals(PeerReadStatus.OK, wView.status)
        assertEquals(1, wView.data!!.snapshot.bookmarks.size)
    }

    @Test
    fun differentVaultMergeRekeysWithoutTouchingRemoteAndInterruptedPassphraseCatchesUp() = kotlinx.coroutines.runBlocking {
        val now = 200L * 86_400_000L
        val pass1 = "Vault-One-Pass-99!".toCharArray()
        val pass2 = "Vault-Two-Pass-88!".toCharArray()
        val fStorage = SyncVaultStorage(folderBackend)
        val wStorage = SyncVaultStorage(webDavBackend)

        val (meta1, key1) = fStorage.openOrCreateVault(pass1, now, iterations = 100_000)!!
        val (meta2, key2) = wStorage.openOrCreateVault(pass2, now, iterations = 100_000)!!
        assertNotEquals(meta1.vaultId, meta2.vaultId)

        // Seed Vault 2 with one overlapping URL and one unique URL.
        val ts2 = HlcTimestamp(now, 0, "oldDev")
        wStorage.writeDeviceCommit(
            meta2.vaultId,
            key2,
            "oldDev",
            "Old",
            1L,
            now,
            SyncLocalSnapshot(
                bookmarks = listOf(
                    SyncBookmark(SyncIds.bookmarkSyncId(meta2.vaultId, "https://shared.example/"), "https://shared.example/", "Shared", null, "a0", now, ts2),
                    SyncBookmark(SyncIds.bookmarkSyncId(meta2.vaultId, "https://only2.example/"), "https://only2.example/", "Only2", null, "a1", now, ts2),
                ),
            ),
            includeHistory = false,
            includeTabs = false,
        )
        val meta2Before = wStorage.readVaultMeta()!!.toJson().toString()

        // Wrong passphrase rejected before reading Vault 2 data.
        assertNull(wStorage.verifyExistingVault("wrong-pass-99!".toCharArray()))
        val verified2 = wStorage.verifyExistingVault(pass2)
        assertNotNull(verified2)
        val snap2 = wStorage.readPeers(meta2.vaultId, verified2!!.second, "", emptyMap()).first().data!!.snapshot
        val rekeyed = DualSyncPolicy.rekeySnapshotToVault(snap2, meta1.vaultId)

        val ts1 = HlcTimestamp(now + 100L, 0, "devA")
        val local1 = SyncLocalSnapshot(
            bookmarks = listOf(
                SyncBookmark(SyncIds.bookmarkSyncId(meta1.vaultId, "https://shared.example/"), "https://shared.example/", "Shared", null, "a0", now, ts1),
            ),
        )
        val merged = SyncMergeEngine.mergeAll(local1, listOf(rekeyed), SyncMergeState(), now + 1000L).merged
        assertEquals(2, merged.bookmarks.count { !it.deleted })
        // Vault 2 files untouched!
        assertEquals(meta2Before, wStorage.readVaultMeta()!!.toJson().toString())

        // Interrupted passphrase rotation: Folder updates immediately, WebDAV stays old (pending),
        // then catches up later and allows unlock with new passphrase.
        val (newMeta1, newKey1) = SyncCrypto.createVaultMeta("Rotated-Pass-77!".toCharArray(), meta1.vaultId, now + 5000L, iterations = 100_000)
        fStorage.replaceVaultMetaAtomic(newMeta1)
        assertFalse(SyncCrypto.verifyMasterKey(fStorage.readVaultMeta()!!, key1))
        assertTrue(SyncCrypto.verifyMasterKey(fStorage.readVaultMeta()!!, newKey1))

        // WebDAV still had vault 2 or old meta in real rotation; attach clean vault1 replica then simulate catch-up.
        val catchupFolder = MemoryFolderBackend()
        val catchupStorage = SyncVaultStorage(catchupFolder)
        assertTrue(catchupStorage.createVaultWithExistingMeta(meta1))
        assertTrue(newMeta1.createdAtMs >= catchupStorage.readVaultMeta()!!.createdAtMs)
        catchupStorage.replaceVaultMetaAtomic(newMeta1)
        assertTrue(SyncCrypto.verifyMasterKey(catchupStorage.readVaultMeta()!!, newKey1))
    }

    @Test
    fun sendToDeviceDedupedAcrossBackendsAndSchedulerFlagsAreIndependent() = kotlinx.coroutines.runBlocking {
        val now = 100_000L
        val sent = SyncSentTab("sent-42", "devA", "devB", "Peer", "https://tab.example/", "Tab", now, now + 60_000L)
        val pd = com.etched.browser.browser.sync.PeerDeviceData(
            device = com.etched.browser.browser.sync.SyncDeviceInfo("devB", "Peer", now, 1),
            seq = 1L,
            manifestSha256 = "b".repeat(64),
            snapshot = SyncLocalSnapshot(),
            openTabs = emptyList(),
            incomingSentTabs = listOf(sent),
        )
        val seen = mutableSetOf<String>()
        val (_, inbox) = DualSyncPolicy.collectPeerData(
            listOf(
                com.etched.browser.browser.sync.PeerReadResult("devB", PeerReadStatus.OK, pd),
                com.etched.browser.browser.sync.PeerReadResult("devB", PeerReadStatus.OK, pd),
            ),
            ownDeviceId = "devA",
            nowMs = now,
            seenInboxIds = seen,
        )
        assertEquals(1, inbox.size)
        assertNotEquals(SyncTriggerPolicy.JOB_ID_FOLDER, SyncTriggerPolicy.JOB_ID_WEBDAV)
        assertFalse(folderBackend.requiresNetwork)
        assertTrue(webDavBackend.requiresNetwork)
        assertTrue(SyncConstants.TOMBSTONE_RETENTION_MS > 0L)
    }
}
