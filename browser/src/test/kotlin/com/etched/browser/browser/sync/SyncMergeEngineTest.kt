// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser.sync

import com.etched.browser.browser.BrowserSettings
import com.etched.browser.browser.ThemeMode
import com.etched.browser.engineapi.DohMode
import com.etched.browser.engineapi.DohProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncMergeEngineTest {

    private val vaultId = "vault-test-1"

    @Test
    fun hlcClampsFutureSkewAndBreaksTiesAddWinsThenDeviceId() {
        val now = 1_000_000_000L
        val skewed = HlcTimestamp(now + 60L * 60L * 1000L, 0, "devA")
        val normal = HlcTimestamp(now + 6 * 60 * 1000L, 0, "devB")
        // Both clamp to now + 5 min; devB > devA on deviceId tie-break.
        assertFalse(SyncMergeEngine.resolveLww(skewed, aDeleted = false, normal, bDeleted = false, nowMs = now))

        // On exact (wallMs, logical) tie, add-wins (!deleted beats deleted regardless of deviceId).
        val tsDel = HlcTimestamp(now, 3, "zzz")
        val tsAdd = HlcTimestamp(now, 3, "aaa")
        assertTrue(SyncMergeEngine.resolveLww(tsAdd, aDeleted = false, tsDel, bDeleted = true, nowMs = now))
        assertFalse(SyncMergeEngine.resolveLww(tsDel, aDeleted = true, tsAdd, bDeleted = false, nowMs = now))
    }

    @Test
    fun bookmarkIdIsDeterministicFromVaultAndCanonicalUrl() {
        val id1 = SyncIds.bookmarkSyncId(vaultId, "HTTPS://Example.COM:443/path?a=1")
        val id2 = SyncIds.bookmarkSyncId(vaultId, "https://example.com/path?a=1")
        val idOtherVault = SyncIds.bookmarkSyncId("vault-2", "https://example.com/path?a=1")
        assertEquals(id1, id2)
        assertFalse(id1 == idOtherVault)
        assertFalse(SyncIds.isAllowedSyncUrl("javascript:alert(1)"))
        assertFalse(SyncIds.isAllowedSyncUrl("file:///etc/passwd"))
        assertTrue(SyncIds.isAllowedSyncUrl("https://example.org"))
    }

    @Test
    fun folderCycleRepairAndDeletedFolderReparenting() {
        val t1 = HlcTimestamp(1000L, 0, "devA")
        val folders = mapOf(
            "f_b" to SyncBookmarkFolder("f_b", "B", parentId = "f_a", updatedAt = t1),
            "f_a" to SyncBookmarkFolder("f_a", "A", parentId = "f_b", updatedAt = t1),
            "f_del" to SyncBookmarkFolder("f_del", "Old", parentId = "f_a", updatedAt = t1, deleted = true),
            "f_child" to SyncBookmarkFolder("f_child", "Child", parentId = "f_del", updatedAt = t1),
        )
        val bookmarks = mapOf(
            "bm1" to SyncBookmark("bm1", "https://example.com", "Ex", folderId = "f_del", updatedAt = t1),
        )
        val (rf, rb) = SyncMergeEngine.repairFolderTree(folders, bookmarks)
        // Cycle f_a <-> f_b broken at lexicographically smallest ID ("f_a").
        assertNull(rf["f_a"]!!.parentId)
        assertEquals("f_a", rf["f_b"]!!.parentId)
        // Deleted f_del re-parents surviving f_child and bm1 to f_a.
        assertEquals("f_a", rf["f_child"]!!.parentId)
        assertEquals("f_a", rb["bm1"]!!.folderId)
    }

    @Test
    fun fractionalOrderKeyOrdersInsertionsBetweenNeighbors() {
        val k0 = FractionalOrderKey.initial(0)
        val k1 = FractionalOrderKey.initial(1)
        val mid = FractionalOrderKey.between(k0, k1)
        val mid2 = FractionalOrderKey.between(k0, mid)
        val before = FractionalOrderKey.between(null, k0)
        val after = FractionalOrderKey.between(k1, null)
        assertTrue(before < k0)
        assertTrue(k0 < mid2)
        assertTrue(mid2 < mid)
        assertTrue(mid < k1)
        assertTrue(k1 < after)
    }

    @Test
    fun settingsAllowlistGroupsDependentKeysAndRejectsInvalidValues() {
        val defaults = BrowserSettings()
        val t1 = HlcTimestamp(10_000L, 0, "devA")
        // Untouched settings are never emitted.
        assertTrue(SyncSettingsPolicy.extractChangedSettings(defaults, emptyMap()).isEmpty())

        val changed = defaults.copy(
            themeMode = ThemeMode.DARK,
            dohMode = DohMode.STRICT,
            dohProvider = DohProvider.CUSTOM,
            dohCustomUrl = "https://dns.example/dns-query",
        )
        val extracted = SyncSettingsPolicy.extractChangedSettings(
            changed,
            mapOf("dohCustomUrl" to t1, "themeMode" to t1, "glassEnabled" to t1),
        )
        // glassEnabled is device-specific and excluded; doh group emits all 3 DoH keys atomically.
        assertFalse(extracted.containsKey("glassEnabled"))
        assertEquals("DARK", extracted["themeMode"]?.value)
        assertTrue(extracted.containsKey("dohMode"))
        assertTrue(extracted.containsKey("dohProvider"))
        assertTrue(extracted.containsKey("dohCustomUrl"))

        assertFalse(SyncSettingsPolicy.validateValue("dohCustomUrl", "http://insecure.example/dns"))
        val applied = SyncSettingsPolicy.applyMergedSettings(
            defaults,
            mapOf("dohCustomUrl" to SyncSettingChange("dohCustomUrl", "http://bad", "doh", t1)),
        )
        assertEquals(defaults.dohCustomUrl, applied.dohCustomUrl)
    }

    @Test
    fun historyMergeClearPropagationAndRetentionWork() {
        val now = 200L * 86_400_000L
        val tOld = HlcTimestamp(now - 5_000L, 0, "devA")
        val tClear = HlcTimestamp(now - 3_000L, 0, "devB")
        val tNew = HlcTimestamp(now - 1_000L, 0, "devA")

        val local = SyncLocalSnapshot(
            history = listOf(
                SyncHistoryEntry("https://old.example/", "Old", visitedAtMs = now - 10_000L, updatedAt = tOld),
                SyncHistoryEntry("https://new.example/", "New", visitedAtMs = now - 1_000L, updatedAt = tNew),
                SyncHistoryEntry("https://ancient.example/", "Ancient", visitedAtMs = now - 95L * 86_400_000L, updatedAt = tOld),
            ),
        )
        val remote = SyncLocalSnapshot(
            historyClears = listOf(SyncHistoryClear("clr1", clearedBeforeMs = now - 4_000L, clearedAt = tClear)),
        )
        val result = SyncMergeEngine.mergeAll(local, listOf(remote), SyncMergeState(hasEverSynced = true), now)
        val byUrl = result.merged.history.associateBy { it.url }
        assertTrue(result.merged.history.any { it.deleted && it.url.isEmpty() && it.title.isEmpty() })
        assertFalse(byUrl["https://new.example/"]!!.deleted)
        assertFalse(byUrl.containsKey("https://ancient.example/"))
    }

    @Test
    fun neverSyncedUnionStaleDeviceAndMassDeletionGuard() {
        val now = 200L * 86_400_000L
        val tLocal = HlcTimestamp(now - 1000L, 0, "devA")
        val tRemote = HlcTimestamp(now - 2000L, 0, "devB")

        // 1. Linking two populated never-synced devices yields the union.
        val bmA = SyncBookmark(SyncIds.bookmarkSyncId(vaultId, "https://a.example"), "https://a.example", "A", updatedAt = tLocal)
        val bmB = SyncBookmark(SyncIds.bookmarkSyncId(vaultId, "https://b.example"), "https://b.example", "B", updatedAt = tRemote)
        val union = SyncMergeEngine.mergeAll(
            SyncLocalSnapshot(bookmarks = listOf(bmA)),
            listOf(SyncLocalSnapshot(bookmarks = listOf(bmB))),
            SyncMergeState(hasEverSynced = false),
            now,
        )
        assertEquals(2, union.merged.bookmarks.count { !it.deleted })

        // 2. Mass-deletion guard (>50% and >=10 vanished locally) preserves remote items.
        val prevIds = (1..12).map { SyncIds.bookmarkSyncId(vaultId, "https://site$it.example") }.toSet()
        val remoteAll = prevIds.mapIndexed { idx, id ->
            SyncBookmark(id, "https://site${idx + 1}.example", "S", updatedAt = tRemote)
        }
        val localDeletedAll = prevIds.mapIndexed { idx, id ->
            SyncBookmark(id, "https://site${idx + 1}.example", "S", updatedAt = tLocal, deleted = true)
        }
        val guarded = SyncMergeEngine.mergeAll(
            SyncLocalSnapshot(bookmarks = localDeletedAll),
            listOf(SyncLocalSnapshot(bookmarks = remoteAll)),
            SyncMergeState(hasEverSynced = true, lastSyncEpochMs = now - 5_000L, lastSyncedBookmarkIds = prevIds),
            now,
        )
        assertTrue("bookmarks" in guarded.massDeletionGuardedCategories)
        assertEquals(12, guarded.merged.bookmarks.count { !it.deleted })

        // 3. Stale device (offline past tombstone retention) adopts remote first so old local items absent from remote don't resurrect.
        val staleNow = now + SyncConstants.TOMBSTONE_RETENTION_MS + 30L * 86_400_000L
        val staleLocalTs = HlcTimestamp(staleNow - SyncConstants.TOMBSTONE_RETENTION_MS - 10L * 86_400_000L, 0, "devA")
        val staleBm = SyncBookmark(SyncIds.bookmarkSyncId(vaultId, "https://deleted-elsewhere.example"), "https://deleted-elsewhere.example", "Old", updatedAt = staleLocalTs)
        val freshBmB = bmB.copy(updatedAt = HlcTimestamp(staleNow - 1000L, 0, "devB"))
        val staleResult = SyncMergeEngine.mergeAll(
            SyncLocalSnapshot(bookmarks = listOf(staleBm)),
            listOf(SyncLocalSnapshot(bookmarks = listOf(freshBmB))),
            SyncMergeState(hasEverSynced = true, lastSyncEpochMs = staleNow - SyncConstants.TOMBSTONE_RETENTION_MS - 5L * 86_400_000L),
            staleNow,
        )
        assertTrue(staleResult.staleDeviceAdoptedRemote)
        assertEquals(listOf(freshBmB.id), staleResult.merged.bookmarks.map { it.id })
    }

    @Test
    fun deletedHistoryTombstonesStripUrlAndTitleAndPropagateBySyncId() {
        val now = 200L * 86_400_000L
        val t1 = HlcTimestamp(now - 5_000L, 0, "devA")
        val t2 = HlcTimestamp(now - 1_000L, 0, "devB")
        val secretUrl = "https://secret.example/banking"
        val sid = SyncIds.historySyncId(vaultId, secretUrl)

        val live = SyncHistoryEntry(secretUrl, "My Bank", now - 5_000L, 1, t1, deleted = false, syncId = sid)
        val deletedTombstone = SyncHistoryEntry("", "", 0L, 1, t2, deleted = true, syncId = sid)

        val encoded = SyncSerializer.encodeHistoryPayload(listOf(deletedTombstone), emptyList()).toString(Charsets.UTF_8)
        assertFalse(encoded.contains("secret.example"))
        assertFalse(encoded.contains("My Bank"))

        val merged = SyncMergeEngine.mergeAll(
            SyncLocalSnapshot(history = listOf(live)),
            listOf(SyncLocalSnapshot(history = listOf(deletedTombstone))),
            SyncMergeState(hasEverSynced = true),
            now,
        )
        assertEquals(1, merged.merged.history.size)
        assertTrue(merged.merged.history[0].deleted)
        assertEquals("", merged.merged.history[0].url)
        assertEquals("", merged.merged.history[0].title)
        assertEquals(sid, merged.merged.history[0].syncId)
    }

    @Test
    fun folderKeepsIdOnRenameAndSameNamedFoldersUnderDifferentParentsStaySeparate() {
        val now = 200L * 86_400_000L
        val t1 = HlcTimestamp(now - 5_000L, 0, "devA")
        val t2 = HlcTimestamp(now - 1_000L, 0, "devB")
        val parentA = SyncBookmarkFolder("fld_pA", "Personal", parentId = null, updatedAt = t1)
        val parentB = SyncBookmarkFolder("fld_pB", "Office", parentId = null, updatedAt = t1)
        val workA = SyncBookmarkFolder("fld_workA", "Work", parentId = "fld_pA", updatedAt = t1)
        val workB = SyncBookmarkFolder("fld_workB", "Work", parentId = "fld_pB", updatedAt = t1)
        val workARenamed = workA.copy(name = "Projects", updatedAt = t2)

        val merged = SyncMergeEngine.mergeAll(
            SyncLocalSnapshot(folders = listOf(parentA, parentB, workA, workB)),
            listOf(SyncLocalSnapshot(folders = listOf(workARenamed))),
            SyncMergeState(hasEverSynced = true),
            now,
        )
        val live = merged.merged.folders.associateBy { it.id }
        assertEquals(4, live.size)
        assertEquals("Projects", live["fld_workA"]!!.name)
        assertEquals("fld_pA", live["fld_workA"]!!.parentId)
        assertEquals("Work", live["fld_workB"]!!.name)
        assertEquals("fld_pB", live["fld_workB"]!!.parentId)
    }

    @Test
    fun preVaultBookmarksWithSameUrlUnifyWithoutDuplicatesAfterJoiningVault() {
        val now = 200L * 86_400_000L
        val tA = HlcTimestamp(now - 2_000L, 0, "devA")
        val tB = HlcTimestamp(now - 1_000L, 0, "devB")
        val bmA = SyncBookmark(
            id = SyncIds.bookmarkSyncId(vaultId, "HTTPS://Example.COM:443/docs"),
            url = "HTTPS://Example.COM:443/docs",
            title = "Docs A",
            updatedAt = tA,
        )
        val bmB = SyncBookmark(
            id = SyncIds.bookmarkSyncId(vaultId, "https://example.com/docs"),
            url = "https://example.com/docs",
            title = "Docs B",
            updatedAt = tB,
        )
        val merged = SyncMergeEngine.mergeAll(
            SyncLocalSnapshot(bookmarks = listOf(bmA)),
            listOf(SyncLocalSnapshot(bookmarks = listOf(bmB))),
            SyncMergeState(hasEverSynced = false),
            now,
        )
        assertEquals(1, merged.merged.bookmarks.size)
        assertEquals("Docs B", merged.merged.bookmarks[0].title)
    }

    @Test
    fun nestedFolderParentChainReconstructsDistinctPaths() {
        val now = 200L * 86_400_000L
        val t = HlcTimestamp(now, 0, "devA")
        val fWork = SyncBookmarkFolder("fld_work", "Work", null, "a0", t)
        val fWorkProj = SyncBookmarkFolder("fld_wp", "Projects", "fld_work", "a0", t)
        val fPers = SyncBookmarkFolder("fld_pers", "Personal", null, "a1", t)
        val fPersProj = SyncBookmarkFolder("fld_pp", "Projects", "fld_pers", "a0", t)
        val merged = SyncMergeEngine.mergeAll(
            SyncLocalSnapshot(folders = listOf(fWork, fWorkProj, fPers, fPersProj)),
            emptyList(),
            SyncMergeState(hasEverSynced = true, lastSyncEpochMs = now - 1000L),
            now,
        )
        val byId = merged.merged.folders.associateBy { it.id }
        fun fullPath(id: String): String {
            val parts = ArrayList<String>()
            var cur: String? = id
            val seen = HashSet<String>()
            while (cur != null && seen.add(cur)) {
                val f = byId[cur] ?: break
                parts.add(f.name)
                cur = f.parentId
            }
            return parts.asReversed().joinToString("/")
        }
        assertEquals("Work/Projects", fullPath("fld_wp"))
        assertEquals("Personal/Projects", fullPath("fld_pp"))
    }
}
