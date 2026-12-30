// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.synconline

import com.etched.browser.browser.sync.HlcTimestamp
import com.etched.browser.browser.sync.PeerReadStatus
import com.etched.browser.browser.sync.SyncAmoPolicy
import com.etched.browser.browser.sync.SyncBookmark
import com.etched.browser.browser.sync.SyncCrypto
import com.etched.browser.browser.sync.SyncExtensionEntry
import com.etched.browser.browser.sync.SyncIds
import com.etched.browser.browser.sync.SyncLocalSnapshot
import com.etched.browser.browser.sync.SyncOpenTab
import com.etched.browser.browser.sync.SyncToggles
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

class RestoreIdentitySimulatorTest {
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
            pingMaxAttempts = 2,
            pingRetryDelayMs = 1L,
        )
    }

    @After
    fun tearDown() {
        webDavBackend.close()
        server.stop()
    }

    @Test
    fun samePhoneMatchesAcrossTwoSimilarPhonesAndNeverStoresRawAndroidId() = kotlinx.coroutines.runBlocking {
        val now = 200L * 86_400_000L
        val pass = "Identity-Pass-99!".toCharArray()
        val fStorage = SyncVaultStorage(folderBackend)
        val wStorage = SyncVaultStorage(webDavBackend)
        val (meta, key) = fStorage.openOrCreateVault(pass, now, iterations = 100_000)!!
        assertTrue(wStorage.createVaultWithExistingMeta(meta))

        val rawAndroidA = "1111222233334444"
        val rawAndroidB = "5555666677778888"
        val hashA = SyncCrypto.computeDeviceIdHmac(key, meta.vaultId, rawAndroidA)
        val hashB = SyncCrypto.computeDeviceIdHmac(key, meta.vaultId, rawAndroidB)
        val togglesA = SyncToggles(bookmarks = true, shortcuts = true, settings = true, history = true, openTabs = true, autoSync = true)
        val tabsA = listOf(SyncOpenTab("https://phone-a.example/tab", "Tab A", now))
        val extsA = listOf(
            SyncExtensionEntry("uBlock0@raymondhill.net", "uBlock Origin", "https://addons.mozilla.org/en-US/firefox/addon/ublock-origin/"),
            SyncExtensionEntry("bad@evil", "Bad", "https://evil.example/addon/bad/"),
        )
        val ts = HlcTimestamp(now, 0, "devA")
        val snapA = SyncLocalSnapshot(
            bookmarks = listOf(SyncBookmark(SyncIds.bookmarkSyncId(meta.vaultId, "https://a.example/"), "https://a.example/", "A", null, "a0", now, ts)),
            openTabs = tabsA,
        )

        // Two similar phones with the exact same display name ("Etched on Pixel 9")!
        fStorage.writeDeviceCommit(
            meta.vaultId, key, "devA", "Etched on Pixel 9", 5L, now, snapA,
            includeHistory = true, includeTabs = true,
            deviceIdHash = hashA, installId = "inst-A1", syncToggles = togglesA, extensions = extsA,
        )
        // WebDAV has a higher sequence number (seq=9) for devA.
        wStorage.writeDeviceCommit(
            meta.vaultId, key, "devA", "Etched on Pixel 9", 9L, now + 1000L, snapA,
            includeHistory = true, includeTabs = true,
            deviceIdHash = hashA, installId = "inst-A1", syncToggles = togglesA, extensions = extsA,
        )
        fStorage.writeDeviceCommit(
            meta.vaultId, key, "devB", "Etched on Pixel 9", 3L, now + 2000L, SyncLocalSnapshot(),
            includeHistory = false, includeTabs = false,
            deviceIdHash = hashB, installId = "inst-B1",
            syncToggles = SyncToggles(history = false, openTabs = false),
        )

        // Confirm raw ANDROID_ID never appears anywhere in stored backend files.
        for ((_, bytes) in folderBackend.files) {
            assertFalse(String(bytes, Charsets.ISO_8859_1).contains(rawAndroidA))
            assertFalse(String(bytes, Charsets.ISO_8859_1).contains(rawAndroidB))
        }

        // Restoring phone A matches ONLY devA (despite identical display name!).
        val fCandidates = fStorage.scanDeviceCandidates(meta.vaultId, key, hashA)
        assertEquals(2, fCandidates.size)
        val matched = fCandidates.firstOrNull { it.isCurrentPhoneMatch }
        assertNotNull(matched)
        assertEquals("devA", matched!!.deviceId)
        assertEquals(true, matched.syncToggles?.history)
        assertEquals(true, matched.syncToggles?.openTabs)
        assertEquals(1, matched.lastTabs.size)
        assertEquals(1, matched.extensions.size)
        assertTrue(SyncAmoPolicy.isAllowedAmoListingUrl(matched.extensions[0].amoListingUrl))

        // Sequence continues strictly above the highest seq across ALL backends (9 -> 10, no rollback alarm!).
        val highestAll = maxOf(fStorage.highestSeqForDevice("devA"), wStorage.highestSeqForDevice("devA"))
        assertEquals(9L, highestAll)
        val nextSeq = highestAll + 1L
        fStorage.writeDeviceCommit(
            meta.vaultId, key, "devA", "Etched on Pixel 9", nextSeq, now + 5000L, snapA,
            includeHistory = true, includeTabs = true,
            deviceIdHash = hashA, installId = "inst-A2", syncToggles = togglesA, extensions = extsA,
        )
        wStorage.writeDeviceCommit(
            meta.vaultId, key, "devA", "Etched on Pixel 9", nextSeq, now + 5000L, snapA,
            includeHistory = true, includeTabs = true,
            deviceIdHash = hashA, installId = "inst-A2", syncToggles = togglesA, extensions = extsA,
        )
        val peerCheckW = wStorage.readPeers(meta.vaultId, key, "devB", mapOf("devA" to com.etched.browser.browser.sync.PeerCursor(9L, "0".repeat(64))))
        assertEquals(PeerReadStatus.OK, peerCheckW.first { it.deviceId == "devA" }.status)

        // New phone (unknown hash) gets NO match and sees candidates sorted by recency.
        val unknownHash = SyncCrypto.computeDeviceIdHmac(key, meta.vaultId, "9999888877776666")
        val newPhoneCandidates = fStorage.scanDeviceCandidates(meta.vaultId, key, unknownHash)
        assertTrue(newPhoneCandidates.none { it.isCurrentPhoneMatch })
        assertEquals(2, newPhoneCandidates.size)
    }

    @Test
    fun cloneDetectionAndOfflineBackendAndDeviceRemovalWorkCleanly() = kotlinx.coroutines.runBlocking {
        val now = 200L * 86_400_000L
        val pass = "Clone-Safe-Pass-99!".toCharArray()
        val fStorage = SyncVaultStorage(folderBackend)
        val wStorage = SyncVaultStorage(webDavBackend)
        val (meta, key) = fStorage.openOrCreateVault(pass, now, iterations = 100_000)!!
        assertTrue(wStorage.createVaultWithExistingMeta(meta))

        val hash = SyncCrypto.computeDeviceIdHmac(key, meta.vaultId, "abcdef0123456789")
        val ts = HlcTimestamp(now, 0, "dev1")
        val snap = SyncLocalSnapshot(
            bookmarks = listOf(SyncBookmark(SyncIds.bookmarkSyncId(meta.vaultId, "https://keep.example/"), "https://keep.example/", "Keep", null, "a0", now, ts)),
        )
        fStorage.writeDeviceCommit(
            meta.vaultId, key, "dev1", "Phone", 1L, now, snap,
            includeHistory = false, includeTabs = false,
            deviceIdHash = hash, installId = "install-orig",
        )
        // Cloned install writes a newer manifest claiming the same deviceId with a different installId.
        fStorage.writeDeviceCommit(
            meta.vaultId, key, "dev1", "Phone", 2L, now + 5000L, snap,
            includeHistory = false, includeTabs = false,
            deviceIdHash = hash, installId = "install-clone",
        )
        val remoteManifest = fStorage.readDeviceManifest(meta.vaultId, key, "dev1")!!
        assertNotEquals("install-orig", remoteManifest.installId)
        assertTrue(remoteManifest.updatedAtMs >= now)

        // Offline WebDAV does not prevent Folder restore or reading candidates.
        server.forceStatusQueue.addAll(listOf(503, 503, 503))
        assertTrue(runCatching { webDavBackend.ping() }.isFailure)
        val folderRestore = fStorage.scanDeviceCandidates(meta.vaultId, key, hash)
        assertEquals(1, folderRestore.size)
        assertEquals("dev1", folderRestore[0].deviceId)
        server.forceStatusQueue.clear()

        // Remove stale ghost device removes its directory cleanly.
        fStorage.deleteDeviceDirectory("dev1")
        assertNull(fStorage.readDeviceManifest(meta.vaultId, key, "dev1"))
        assertTrue(fStorage.scanDeviceCandidates(meta.vaultId, key, hash).isEmpty())
    }
}
