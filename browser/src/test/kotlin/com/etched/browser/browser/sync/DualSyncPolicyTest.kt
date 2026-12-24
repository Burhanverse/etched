// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DualSyncPolicyTest {

    @Test
    fun staleDetectionAndTombstoneRetentionWorkPerBackend() {
        val now = 2_000L * 86_400_000L
        assertFalse(DualSyncPolicy.isStale(0L, now))
        assertFalse(DualSyncPolicy.isStale(now - 30L * 86_400_000L, now))
        assertTrue(DualSyncPolicy.isStale(now - (SyncConstants.TOMBSTONE_RETENTION_MS + 86_400_000L), now))

        // Recent backend keeps cutoff at least as old as standard tombstone retention cutoff
        val cutoff = DualSyncPolicy.safeTombstoneCutoffMs(
            listOf(now - 5L * 86_400_000L, now - (SyncConstants.TOMBSTONE_RETENTION_MS + 10L * 86_400_000L)),
            now,
        )
        assertEquals(now - SyncConstants.TOMBSTONE_RETENTION_MS, cutoff)
    }

    @Test
    fun rekeySnapshotRemapsFoldersAndIdsIntoTargetVaultWithoutDuplicates() {
        val ts = HlcTimestamp(1000L, 0, "devX")
        val snap = SyncLocalSnapshot(
            folders = listOf(
                SyncBookmarkFolder("old_root", "Work", null, "a0", ts),
                SyncBookmarkFolder("old_child", "Projects", "old_root", "a0", ts),
            ),
            bookmarks = listOf(
                SyncBookmark("old_bm", "https://example.com/a", "A", "old_child", "a0", 1000L, ts),
            ),
            shortcuts = listOf(
                SyncShortcut("old_sc", "https://example.com/", "Home", null, "a0", 1000L, ts),
            ),
            history = listOf(
                SyncHistoryEntry("https://example.com/h", "H", 1000L, 1, ts, syncId = "old_h"),
            ),
        )
        val rekeyed = DualSyncPolicy.rekeySnapshotToVault(snap, "targetVault")
        assertEquals(SyncIds.bookmarkSyncId("targetVault", "https://example.com/a"), rekeyed.bookmarks[0].id)
        assertEquals(SyncIds.shortcutSyncId("targetVault", "https://example.com/"), rekeyed.shortcuts[0].id)
        assertEquals(SyncIds.historySyncId("targetVault", "https://example.com/h"), rekeyed.history[0].syncId)
        assertEquals(rekeyed.folders[0].id, rekeyed.folders[1].parentId)
        assertEquals(rekeyed.folders[1].id, rekeyed.bookmarks[0].folderId)
    }

    @Test
    fun sendToDeviceArrivingFromBothBackendsIsDeliveredOnce() {
        val now = 10_000L
        val sent = SyncSentTab("tab-1", "devA", "devB", "Peer B", "https://sent.example/", "Sent", now, now + 60_000L)
        val peerData = PeerDeviceData(
            device = SyncDeviceInfo("devB", "Peer B", now, 1),
            seq = 1L,
            manifestSha256 = "a".repeat(64),
            snapshot = SyncLocalSnapshot(),
            openTabs = emptyList(),
            incomingSentTabs = listOf(sent),
        )
        val seen = mutableSetOf<String>()
        val (_, inbox1) = DualSyncPolicy.collectPeerData(
            listOf(PeerReadResult("devB", PeerReadStatus.OK, peerData)),
            ownDeviceId = "devA",
            nowMs = now,
            seenInboxIds = seen,
        )
        val (_, inbox2) = DualSyncPolicy.collectPeerData(
            listOf(PeerReadResult("devB", PeerReadStatus.OK, peerData)),
            ownDeviceId = "devA",
            nowMs = now,
            seenInboxIds = seen,
        )
        assertEquals(1, inbox1.size)
        assertTrue(inbox2.isEmpty())
    }
}
