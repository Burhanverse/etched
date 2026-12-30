// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

internal class InMemorySyncFolderBackend(
    private val displayName: String = "TestSyncFolder",
) : SyncFolderBackend {

    private sealed interface Node {
        class Dir(val children: LinkedHashMap<String, Node> = LinkedHashMap()) : Node
        class File(var bytes: ByteArray, var modifiedMs: Long = 1000L) : Node
    }

    private val root = Node.Dir()
    var failOnWritePredicate: ((path: String) -> Boolean)? = null
    var failOnRenamePredicate: ((path: String, newName: String) -> Boolean)? = null
    var failOnDeletePredicate: ((path: String) -> Boolean)? = null
    var corruptReadBackOncePath: String? = null

    private fun split(path: String) = path.split('/').filter { it.isNotBlank() }

    private fun resolveDir(segments: List<String>, create: Boolean): Node.Dir? {
        var cur: Node.Dir = root
        for (seg in segments) {
            val existing = cur.children[seg]
            if (existing is Node.Dir) {
                cur = existing
            } else if (existing == null && create) {
                val created = Node.Dir()
                cur.children[seg] = created
                cur = created
            } else {
                return null
            }
        }
        return cur
    }

    override suspend fun folderDisplayName(): String = displayName

    override suspend fun mkdirs(dirPath: String) {
        resolveDir(split(dirPath), create = true)
    }

    override suspend fun list(dirPath: String): List<SyncFileEntry> {
        val dir = resolveDir(split(dirPath), create = false) ?: return emptyList()
        return dir.children.map { (name, node) ->
            when (node) {
                is Node.Dir -> SyncFileEntry(name, isDirectory = true, sizeBytes = 0L, lastModifiedMs = 1000L)
                is Node.File -> SyncFileEntry(name, isDirectory = false, sizeBytes = node.bytes.size.toLong(), lastModifiedMs = node.modifiedMs)
            }
        }
    }

    override suspend fun stat(filePath: String): SyncFileEntry? {
        val parts = split(filePath)
        if (parts.isEmpty()) return null
        val parent = resolveDir(parts.dropLast(1), create = false) ?: return null
        val node = parent.children[parts.last()] ?: return null
        return when (node) {
            is Node.Dir -> SyncFileEntry(parts.last(), isDirectory = true, sizeBytes = 0L, lastModifiedMs = 1000L)
            is Node.File -> SyncFileEntry(parts.last(), isDirectory = false, sizeBytes = node.bytes.size.toLong(), lastModifiedMs = node.modifiedMs)
        }
    }

    override suspend fun readBytes(filePath: String, maxBytes: Int): ByteArray? {
        val parts = split(filePath)
        if (parts.isEmpty()) return null
        val parent = resolveDir(parts.dropLast(1), create = false) ?: return null
        val file = parent.children[parts.last()] as? Node.File ?: return null
        if (file.bytes.size > maxBytes) throw SyncStorageException.VaultCorrupt("Exceeds max")
        if (corruptReadBackOncePath == filePath) {
            corruptReadBackOncePath = null
            return file.bytes.copyOf().apply { if (isNotEmpty()) this[0] = (this[0].toInt() xor 0xFF).toByte() }
        }
        return file.bytes.copyOf()
    }

    override suspend fun writeBytes(filePath: String, bytes: ByteArray) {
        if (failOnWritePredicate?.invoke(filePath) == true) {
            throw SyncStorageException.WriteFailed("Injected write failure for $filePath")
        }
        val parts = split(filePath)
        val parent = resolveDir(parts.dropLast(1), create = true)!!
        parent.children[parts.last()] = Node.File(bytes.copyOf(), System.currentTimeMillis())
    }

    override suspend fun rename(filePath: String, newName: String): Boolean {
        if (failOnRenamePredicate?.invoke(filePath, newName) == true) return false
        val parts = split(filePath)
        val parent = resolveDir(parts.dropLast(1), create = false) ?: return false
        val node = parent.children.remove(parts.last()) ?: return false
        parent.children[newName] = node
        return true
    }

    override suspend fun delete(filePath: String): Boolean {
        if (failOnDeletePredicate?.invoke(filePath) == true) return false
        val parts = split(filePath)
        val parent = resolveDir(parts.dropLast(1), create = false) ?: return false
        return parent.children.remove(parts.last()) != null
    }
}

class SyncFolderStorageTest {

    private val fastIterations = 100_000
    private val pass = "correct-horse-99!".toCharArray()

    @Test
    fun joinExistingVaultRejectsWrongPassphraseAndNeverCreatesSecondVault() = kotlinx.coroutines.runBlocking {
        val backend = InMemorySyncFolderBackend()
        val storage = SyncVaultStorage(backend)
        val (meta1, key1) = storage.openOrCreateVault(pass, 1000L, iterations = fastIterations)!!
        // Second device joins existing vault instead of creating a new one.
        val (meta2, key2) = storage.openOrCreateVault(pass, 2000L, iterations = fastIterations)!!
        assertEquals(meta1.vaultId, meta2.vaultId)
        assertTrue(key1.contentEquals(key2))

        // Wrong passphrase rejected before any peer file is read.
        assertNull(storage.openOrCreateVault("wrong-passphrase".toCharArray(), 3000L, iterations = fastIterations))
    }

    @Test
    fun ignoresConflictCopiesZeroByteFilesSkipsUnchangedAndDetectsRollback() = kotlinx.coroutines.runBlocking {
        val backend = InMemorySyncFolderBackend()
        val storage = SyncVaultStorage(backend)
        val (meta, key) = storage.openOrCreateVault(pass, 1000L, iterations = fastIterations)!!
        val bm = SyncBookmark("bm1", "https://example.org", "Ex", updatedAt = HlcTimestamp(1000L, 0, "devB"))
        val snap = SyncLocalSnapshot(bookmarks = listOf(bm))

        val shaSeq2 = storage.writeDeviceCommit(
            meta.vaultId, key, "devB", "Phone B", seq = 2L, nowMs = 2000L,
            snapshot = snap, includeHistory = true, includeTabs = true,
        )
        // Plant conflict copies alongside live files.
        backend.writeBytes("EtchedSync/devices/devB/manifest.2 (1).esync", byteArrayOf(1, 2, 3))
        backend.writeBytes("EtchedSync/devices/devB/bookmarks.2.esync.sync-conflict-2026", byteArrayOf(4, 5))

        // Read succeeds and ignores conflict copies.
        val res1 = storage.readPeers(meta.vaultId, key, "devA", emptyMap()).single()
        assertEquals(PeerReadStatus.OK, res1.status)
        val data1 = res1.data!!
        assertEquals(2L, data1.seq)
        assertEquals(1, data1.snapshot.bookmarks.size)

        // Unchanged cursor skips reading peer.
        val cursors = mapOf("devB" to PeerCursor(2L, shaSeq2))
        val resSkipped = storage.readPeers(meta.vaultId, key, "devA", cursors).single()
        assertEquals(PeerReadStatus.UNCHANGED_SKIPPED, resSkipped.status)

        // Rollback cursor (peer claims seq=2 when cursor saw seq=5) is rejected.
        val rollback = storage.readPeers(meta.vaultId, key, "devA", mapOf("devB" to PeerCursor(5L, "abc"))).single()
        assertEquals(PeerReadStatus.ROLLBACK_DETECTED, rollback.status)

        // 0-byte file triggers STILL_SYNCING.
        backend.writeBytes("EtchedSync/devices/devB/bookmarks.2.esync", ByteArray(0))
        val syncing = storage.readPeers(meta.vaultId, key, "devA", emptyMap()).single()
        assertEquals(PeerReadStatus.STILL_SYNCING, syncing.status)

        // Missing file triggers PARTIAL_RETRY_LATER.
        backend.delete("EtchedSync/devices/devB/bookmarks.2.esync")
        val partial = storage.readPeers(meta.vaultId, key, "devA", emptyMap()).single()
        assertEquals(PeerReadStatus.PARTIAL_RETRY_LATER, partial.status)
    }

    @Test
    fun faultInjectionAtEveryWriteStepPreservesPreviousLiveCommit() = kotlinx.coroutines.runBlocking {
        val backend = InMemorySyncFolderBackend()
        val storage = SyncVaultStorage(backend)
        val (meta, key) = storage.openOrCreateVault(pass, 1000L, iterations = fastIterations)!!
        val bm1 = SyncBookmark("bm1", "https://v1.example", "V1", updatedAt = HlcTimestamp(1000L, 0, "devB"))
        storage.writeDeviceCommit(meta.vaultId, key, "devB", "Phone B", 1L, 1000L, SyncLocalSnapshot(bookmarks = listOf(bm1)), false, false)

        val bm2 = SyncBookmark("bm2", "https://v2.example", "V2", updatedAt = HlcTimestamp(2000L, 0, "devB"))
        val snap2 = SyncLocalSnapshot(bookmarks = listOf(bm1, bm2))

        suspend fun assertSeq1StillReadable() {
            val res = storage.readPeers(meta.vaultId, key, "devA", emptyMap()).single()
            assertEquals(PeerReadStatus.OK, res.status)
            val data = res.data!!
            assertEquals(1L, data.seq)
            assertEquals(listOf("bm1"), data.snapshot.bookmarks.map { it.id })
        }

        // Fault 1: write tmp fails
        backend.failOnWritePredicate = { it.endsWith("bookmarks.2.esync.tmp") }
        try {
            storage.writeDeviceCommit(meta.vaultId, key, "devB", "Phone B", 2L, 2000L, snap2, false, false)
            fail("Expected write failure")
        } catch (_: SyncStorageException.WriteFailed) {}
        backend.failOnWritePredicate = null
        assertSeq1StillReadable()

        // Fault 2: verification read-back hash mismatch
        backend.corruptReadBackOncePath = "EtchedSync/devices/devB/bookmarks.2.esync.tmp"
        try {
            storage.writeDeviceCommit(meta.vaultId, key, "devB", "Phone B", 2L, 2000L, snap2, false, false)
            fail("Expected verification failure")
        } catch (_: SyncStorageException.WriteFailed) {}
        assertSeq1StillReadable()

        // Fault 3: collection rename fails
        backend.failOnRenamePredicate = { _, newName -> newName == "bookmarks.2.esync" }
        try {
            storage.writeDeviceCommit(meta.vaultId, key, "devB", "Phone B", 2L, 2000L, snap2, false, false)
            fail("Expected rename failure")
        } catch (_: SyncStorageException.WriteFailed) {}
        backend.failOnRenamePredicate = null
        assertSeq1StillReadable()

        // Fault 4: manifest.2.esync.tmp write fails
        backend.failOnWritePredicate = { it.endsWith("manifest.2.esync.tmp") }
        try {
            storage.writeDeviceCommit(meta.vaultId, key, "devB", "Phone B", 2L, 2000L, snap2, false, false)
            fail("Expected manifest tmp write failure")
        } catch (_: SyncStorageException.WriteFailed) {}
        backend.failOnWritePredicate = null
        assertSeq1StillReadable()

        // Fault 5: manifest.2.esync rename fails
        backend.failOnRenamePredicate = { _, newName -> newName == "manifest.2.esync" }
        try {
            storage.writeDeviceCommit(meta.vaultId, key, "devB", "Phone B", 2L, 2000L, snap2, false, false)
            fail("Expected manifest rename failure")
        } catch (_: SyncStorageException.WriteFailed) {}
        backend.failOnRenamePredicate = null
        assertSeq1StillReadable()
    }

    @Test
    fun hostilePayloadsRejectedSafely() {
        val deep = "{".repeat(32) + "}" .repeat(32)
        assertFalse(SyncSerializer.checkDepthWithinLimit(deep))
        assertNull(SyncSerializer.decodeBookmarksPayload(deep.toByteArray()))

        val malicious = """
            {"folders":[],"bookmarks":[
              {"id":"bm_bad","url":"javascript:alert(1)","title":"XSS","hlc":"1000:0:d1","deleted":false},
              {"id":"bm_ok","url":"https://good.example/","title":"Good\u0000Title","hlc":"1000:0:d1","deleted":false}
            ],"shortcuts":[]}
        """.trimIndent().toByteArray()
        val decoded = SyncSerializer.decodeBookmarksPayload(malicious)!!
        assertEquals(1, decoded.second.size)
        assertEquals("https://good.example/", decoded.second[0].url)
        assertEquals("GoodTitle", decoded.second[0].title)
    }

    @Test
    fun readVaultMetaAndReplaceAtomicHandleAllStates() = kotlinx.coroutines.runBlocking {
        val backend = InMemorySyncFolderBackend()
        val storage = SyncVaultStorage(backend)
        assertNull(storage.readVaultMeta())

        backend.mkdirs(SyncVaultStorage.ROOT_DIR)
        backend.writeBytes(SyncVaultStorage.VAULT_META_PATH, ByteArray(0))
        try {
            storage.readVaultMeta()
            fail("Expected StillSyncing on 0-byte meta")
        } catch (_: SyncStorageException.StillSyncing) {}

        backend.writeBytes(SyncVaultStorage.VAULT_META_PATH, "not-json".toByteArray())
        try {
            storage.readVaultMeta()
            fail("Expected VaultCorrupt on invalid JSON")
        } catch (_: SyncStorageException.VaultCorrupt) {}

        backend.delete(SyncVaultStorage.VAULT_META_PATH)
        val (meta1, key1) = storage.openOrCreateVault("first-pass-99".toCharArray(), 1000L, iterations = 100_000)!!
        assertNotNull(storage.readVaultMeta())
        assertTrue(SyncCrypto.verifyMasterKey(storage.readVaultMeta()!!, key1))

        val (meta2, key2) = SyncCrypto.createVaultMeta("second-pass-99".toCharArray(), meta1.vaultId, 2000L, iterations = 100_000)
        storage.replaceVaultMetaAtomic(meta2)
        val read2 = storage.readVaultMeta()!!
        assertFalse(SyncCrypto.verifyMasterKey(read2, key1))
        assertTrue(SyncCrypto.verifyMasterKey(read2, key2))
        assertNull(backend.stat("${SyncVaultStorage.VAULT_META_PATH}.bak"))
        assertNull(backend.stat("${SyncVaultStorage.VAULT_META_PATH}.new"))
    }

    @Test
    fun resolveFolderDetectsParentOrEtchedSyncRootAndRejectsSubfolders() = kotlinx.coroutines.runBlocking {
        val parentBackend = InMemorySyncFolderBackend()
        val parentStorage = SyncVaultStorage(parentBackend)
        assertEquals(VaultFolderKind.NEW_IN_PARENT, SyncVaultStorage.resolveFolder(parentBackend).kind)

        val (meta, key) = parentStorage.openOrCreateVault("pass-word-123".toCharArray(), 1000L, iterations = 100_000)!!
        val snap = SyncLocalSnapshot(
            folders = listOf(SyncBookmarkFolder("fld_1", "Work", null, "a0", HlcTimestamp(1000L, 0, "oldDev"))),
            bookmarks = listOf(SyncBookmark("bm_1", "https://example.com/", "Ex", "fld_1", "a0", 1000L, HlcTimestamp(1000L, 0, "oldDev"))),
            history = listOf(SyncHistoryEntry("https://hist.example/", "Hist", 1000L, 1, HlcTimestamp(1000L, 0, "oldDev"))),
        )
        parentStorage.writeDeviceCommit(meta.vaultId, key, "oldDev", "Old Phone", 1L, 1000L, snap, includeHistory = true, includeTabs = false)

        // 1. Parent folder resolves EXISTING_IN_PARENT
        assertEquals(VaultFolderKind.EXISTING_IN_PARENT, SyncVaultStorage.resolveFolder(parentBackend).kind)

        // 2. Picking EtchedSync directly resolves EXISTING_AT_ROOT and reads peers without creating nested EtchedSync/EtchedSync
        val rootViewBackend = object : SyncFolderBackend {
            private fun mapPath(p: String): String =
                if (p.isEmpty()) SyncVaultStorage.ROOT_DIR else "${SyncVaultStorage.ROOT_DIR}/$p"
            override suspend fun folderDisplayName(): String = "EtchedSync"
            override suspend fun list(dirPath: String) = parentBackend.list(mapPath(dirPath))
            override suspend fun stat(filePath: String) = parentBackend.stat(mapPath(filePath))
            override suspend fun readBytes(filePath: String, maxBytes: Int) = parentBackend.readBytes(mapPath(filePath), maxBytes)
            override suspend fun writeBytes(filePath: String, bytes: ByteArray) = parentBackend.writeBytes(mapPath(filePath), bytes)
            override suspend fun rename(filePath: String, newName: String) = parentBackend.rename(mapPath(filePath), newName)
            override suspend fun delete(filePath: String) = parentBackend.delete(mapPath(filePath))
            override suspend fun mkdirs(dirPath: String) = parentBackend.mkdirs(mapPath(dirPath))
        }
        val rootRes = SyncVaultStorage.resolveFolder(rootViewBackend)
        assertEquals(VaultFolderKind.EXISTING_AT_ROOT, rootRes.kind)
        val rootStorage = SyncVaultStorage(rootViewBackend)

        // Wrong passphrase must return null and never overwrite vault.meta or peer files
        assertNull(rootStorage.openOrCreateVault("wrong-pass-123".toCharArray(), 2000L, iterations = 100_000))
        assertNotNull(parentBackend.stat(SyncVaultStorage.VAULT_META_PATH))

        val joined = rootStorage.openOrCreateVault("pass-word-123".toCharArray(), 2000L, iterations = 100_000)!!
        assertEquals(meta.vaultId, joined.first.vaultId)
        assertNull(parentBackend.stat("${SyncVaultStorage.ROOT_DIR}/${SyncVaultStorage.ROOT_DIR}"))

        val peers = rootStorage.readPeers(meta.vaultId, joined.second, "newDev", emptyMap())
        assertEquals(1, peers.size)
        assertEquals(PeerReadStatus.OK, peers[0].status)
        assertEquals(1, peers[0].data!!.snapshot.bookmarks.size)
        assertEquals(1, peers[0].data!!.snapshot.history.size)

        // 3. Picking devices/ or devices/<id>/ is rejected as INVALID_SUBFOLDER
        val devSubBackend = object : SyncFolderBackend {
            private fun mapPath(p: String): String =
                if (p.isEmpty()) "${SyncVaultStorage.DEVICES_DIR}/oldDev" else "${SyncVaultStorage.DEVICES_DIR}/oldDev/$p"
            override suspend fun folderDisplayName(): String = "oldDev"
            override suspend fun list(dirPath: String) = parentBackend.list(mapPath(dirPath))
            override suspend fun stat(filePath: String) = parentBackend.stat(mapPath(filePath))
            override suspend fun readBytes(filePath: String, maxBytes: Int) = parentBackend.readBytes(mapPath(filePath), maxBytes)
            override suspend fun writeBytes(filePath: String, bytes: ByteArray) = parentBackend.writeBytes(mapPath(filePath), bytes)
            override suspend fun rename(filePath: String, newName: String) = parentBackend.rename(mapPath(filePath), newName)
            override suspend fun delete(filePath: String) = parentBackend.delete(mapPath(filePath))
            override suspend fun mkdirs(dirPath: String) = parentBackend.mkdirs(mapPath(dirPath))
        }
        assertEquals(VaultFolderKind.INVALID_SUBFOLDER, SyncVaultStorage.resolveFolder(devSubBackend).kind)
        try {
            SyncVaultStorage(devSubBackend).openOrCreateVault("pass-word-123".toCharArray(), 3000L, iterations = 100_000)
            fail("Expected FolderUnavailable for device subfolder")
        } catch (_: SyncStorageException.FolderUnavailable) {}
    }
}
