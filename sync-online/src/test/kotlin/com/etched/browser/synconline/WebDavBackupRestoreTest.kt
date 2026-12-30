// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.synconline

import com.etched.browser.browser.sync.AvailableBackupItem
import com.etched.browser.browser.sync.BackupBookmark
import com.etched.browser.browser.sync.BackupPlacesData
import com.etched.browser.browser.sync.DeviceBackupSnapshot
import com.etched.browser.browser.sync.FullBackupPayload
import com.etched.browser.browser.sync.HlcTimestamp
import com.etched.browser.browser.sync.SyncBackendKind
import com.etched.browser.browser.sync.SyncBookmark
import com.etched.browser.browser.sync.SyncLocalSnapshot
import com.etched.browser.browser.sync.SyncVaultStorage
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class WebDavBackupRestoreTest {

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
    fun webDavBackupWritePruneListValidateAndLegacyRestore() = runBlocking {
        val cfg = WebDavConfig(
            baseUrl = server.baseUrl,
            username = server.requiredUser,
            password = server.requiredPass,
        )
        WebDavSyncBackend(cfg, allowLoopbackHttpForTests = true).use { backend ->
            val storage = SyncVaultStorage(backend)
            val (meta, key) = storage.openOrCreateVault("WebDav-Pass-99!".toCharArray(), 1_000L, iterations = 100_000)!!

            // Seed legacy WebDAV sync commit in devices/
            storage.writeDeviceCommit(
                vaultId = meta.vaultId,
                masterKey = key,
                deviceId = "old-dav-dev",
                deviceName = "Legacy WebDAV Phone",
                seq = 1L,
                nowMs = 2_000L,
                snapshot = SyncLocalSnapshot(
                    bookmarks = listOf(
                        SyncBookmark("bm1", "https://old.example/", "Old", null, "a0", 1L, HlcTimestamp(2_000L, 0, "old-dav-dev")),
                    ),
                ),
                includeHistory = false,
                includeTabs = false,
            )

            // Write 4 versioned backups with keepLastN = 2
            for (i in 1..4) {
                val ts = 10_000L + i * 1_000L
                storage.writeVersionedBackup(
                    vaultId = meta.vaultId,
                    masterKey = key,
                    payload = FullBackupPayload(
                        backupId = "wd0$i",
                        vaultId = meta.vaultId,
                        createdAtMs = ts,
                        deviceName = "WebDAV Phone",
                        deviceSnapshot = DeviceBackupSnapshot(vaultId = meta.vaultId, deviceId = "d1", backedUpAtMs = ts),
                        places = BackupPlacesData(
                            bookmarks = listOf(BackupBookmark("default", "https://b$i.example/", "B$i")),
                        ),
                    ),
                    keepLastN = 2,
                )
            }

            val backups = storage.listVersionedBackups(SyncBackendKind.WEBDAV)
            assertEquals(2, backups.size)
            assertEquals(14_000L, backups[0].createdAtMs)
            assertEquals(13_000L, backups[1].createdAtMs)

            val preview = storage.readAndValidateBackup(backups[0], meta.vaultId, key).getOrThrow()
            assertEquals("https://b4.example/", preview.payload.places.bookmarks[0].url)

            // Corrupt remote backup file on FakeWebDavServer -> fails validation cleanly.
            val remotePath = "/dav/EtchedSync/backups/${backups[0].fileName}"
            server.files[remotePath] = server.files[remotePath]!!.copyOf(16)
            assertTrue(storage.readAndValidateBackup(backups[0], meta.vaultId, key).isFailure)

            // Legacy WebDAV sync data remains untouched and restorable.
            val legacyCands = storage.scanDeviceCandidates(meta.vaultId, key)
            assertEquals(1, legacyCands.size)
            val legacyPreview = storage.readAndValidateBackup(
                AvailableBackupItem(
                    id = "legacy-old-dav-dev",
                    backendKind = SyncBackendKind.WEBDAV,
                    fileName = "old-dav-dev",
                    createdAtMs = legacyCands[0].lastSeenMs,
                    sizeBytes = 0L,
                    label = "Legacy WebDAV Phone",
                    isLegacySync = true,
                    legacyDeviceId = "old-dav-dev",
                ),
                meta.vaultId,
                key,
            ).getOrThrow()
            assertEquals("https://old.example/", legacyPreview.payload.places.bookmarks[0].url)
        }
    }
}
