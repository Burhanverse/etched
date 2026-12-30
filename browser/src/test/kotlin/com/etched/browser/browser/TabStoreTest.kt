// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import com.etched.browser.engineapi.ArchivedTabRecord
import com.etched.browser.engineapi.ClosedTabRecord
import com.etched.browser.engineapi.TabRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class TabStoreTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun roundTripsTabsAndExcludesPrivateTabs() {
        val store = TabStore(tempFolder.root)
        val normal = TabRecord("t1", "https://example.org", "Example", 100L, pinned = true, isPrivate = false)
        val priv = TabRecord("t2", "https://secret.test", "Secret", 200L, pinned = false, isPrivate = true)

        store.writeTabs(listOf(normal, priv), selectedTabId = "t2")
        val snap = store.readSnapshot()
        assertEquals(1, snap.tabs.size)
        assertEquals("t1", snap.tabs[0].id)
        assertEquals("t1", snap.selectedTabId)
        assertFalse(snap.tabs[0].isPrivate)
    }

    @Test
    fun desktopFlagRoundTripsForTabsAndClosedTabs() {
        val store = TabStore(tempFolder.root)
        val desktop = TabRecord("t1", "https://example.org", "Example", 100L, desktopMode = true)
        val mobile = TabRecord("t2", "https://mozilla.org", "Mozilla", 90L)
        store.writeTabs(listOf(desktop, mobile), selectedTabId = "t1")
        val snap = store.readSnapshot()
        assertEquals(true, snap.tabs.first { it.id == "t1" }.desktopMode)
        assertEquals(false, snap.tabs.first { it.id == "t2" }.desktopMode)

        store.writeClosed(
            listOf(
                ClosedTabRecord(
                    record = TabRecord("c1", "https://example.org", "Example", 50L, desktopMode = true),
                    sessionState = "state-1",
                    closedAtEpochMs = 1L,
                ),
            ),
        )
        assertEquals(true, store.readSnapshot().closed.single().record.desktopMode)
    }

    @Test
    fun closedRingBufferCapsAt25AndPersistsState() {
        val store = TabStore(tempFolder.root)
        val list = (1..30).map { i ->
            ClosedTabRecord(
                record = TabRecord("c$i", "https://site$i.org", "Site $i", i.toLong()),
                sessionState = "state-$i",
                closedAtEpochMs = i.toLong(),
            )
        }
        store.writeClosed(list)
        val snap = store.readSnapshot()
        assertEquals(TabStore.MAX_CLOSED, snap.closed.size)
        assertEquals("c6", snap.closed.first().record.id)
        assertEquals("c30", snap.closed.last().record.id)
        assertEquals("state-30", snap.closed.last().sessionState)
    }

    @Test
    fun archivesAndReadsStateFiles() {
        val store = TabStore(tempFolder.root)
        store.writeState("abc", "serialized-history")
        assertEquals("serialized-history", store.readState("abc"))
        store.deleteState("abc")
        assertNull(store.readState("abc"))

        store.writeArchive(listOf(ArchivedTabRecord("a1", "https://a.org", "A", 999L)))
        assertEquals(1, store.readSnapshot().archived.size)
    }

    @Test
    fun malformedRecordsAreSkippedWithoutDroppingValidRecords() {
        File(tempFolder.root, "tabs.json").writeText(
            """{"selectedId":"bad","tabs":[{"id":"good-tab","url":"https://good.example"},{"id":"bad-tab"}]}""",
            Charsets.UTF_8,
        )
        File(tempFolder.root, "closed.json").writeText(
            """[{"id":"bad-closed"},{"id":"good-closed","url":"https://closed.example"}]""",
            Charsets.UTF_8,
        )
        File(tempFolder.root, "archive.json").writeText(
            """[{"id":"bad-archive"},{"id":"good-archive","url":"https://archive.example"}]""",
            Charsets.UTF_8,
        )

        val snapshot = TabStore(tempFolder.root).readSnapshot()

        assertEquals(listOf("good-tab"), snapshot.tabs.map { it.id })
        assertNull(snapshot.selectedTabId)
        assertEquals(listOf("good-closed"), snapshot.closed.map { it.record.id })
        assertEquals(listOf("good-archive"), snapshot.archived.map { it.id })
    }

    @Test
    fun atomicWritesReplaceExistingTabFiles() {
        val store = TabStore(tempFolder.root)
        store.writeTabs(listOf(TabRecord("old", "https://old.example", "Old", 1L)), "old")

        store.writeTabs(listOf(TabRecord("new", "https://new.example", "New", 2L)), "new")

        val snapshot = store.readSnapshot()
        assertEquals(listOf("new"), snapshot.tabs.map { it.id })
        assertEquals("new", snapshot.selectedTabId)
    }

    @Test
    fun keepOpenFromArchiveRoundTripsAndDefaultsFalseForLegacyJson() {
        val store = TabStore(tempFolder.root)
        val kept = TabRecord("t1", "https://example.org", "Keep", 100L, keepOpenFromArchive = true)
        val normal = TabRecord("t2", "https://mozilla.org", "Normal", 90L, keepOpenFromArchive = false)
        store.writeTabs(listOf(kept, normal), selectedTabId = "t1")
        val snap = store.readSnapshot()
        assertEquals(true, snap.tabs.first { it.id == "t1" }.keepOpenFromArchive)
        assertEquals(false, snap.tabs.first { it.id == "t2" }.keepOpenFromArchive)

        // Legacy JSON without "keepOpen" defaults to false.
        File(tempFolder.root, "tabs.json").writeText(
            """{"selectedId":"legacy","tabs":[{"id":"legacy","url":"https://legacy.example","pinned":false}]}""",
            Charsets.UTF_8,
        )
        val legacyTab = store.readSnapshot().tabs.single()
        assertFalse(legacyTab.keepOpenFromArchive)
        assertNull(legacyTab.spaceId)
        assertNull(legacyTab.folderId)

        // spaceId and folderId round-trip cleanly
        val spaced = TabRecord("t-sp", "https://example.org", "Spaced", 120L, spaceId = "sp_1", folderId = "fld_1")
        store.writeTabs(listOf(spaced), selectedTabId = "t-sp")
        val reloaded = store.readSnapshot().tabs.single()
        assertEquals("sp_1", reloaded.spaceId)
        assertEquals("fld_1", reloaded.folderId)
    }

    @Test
    fun corruptTabsJsonRecoversFromBackupFile() {
        val store = TabStore(tempFolder.root)
        val t1 = TabRecord("t1", "https://example.org", "Ex", 100L, spaceId = "sp_zen", folderId = "fld_1")
        store.writeTabs(listOf(t1), selectedTabId = "t1")
        // Second write rotates the previous valid snapshot into tabs.json.bak.
        store.writeTabs(listOf(t1, TabRecord("t2", "https://two.example", "Two", 200L)), selectedTabId = "t1")

        File(tempFolder.root, "tabs.json").writeText("{corrupt", Charsets.UTF_8)

        val recovered = TabStore(tempFolder.root).readSnapshot()
        assertEquals(listOf("t1"), recovered.tabs.map { it.id })
        assertEquals("sp_zen", recovered.tabs.single().spaceId)
        assertEquals("fld_1", recovered.tabs.single().folderId)
    }
}
