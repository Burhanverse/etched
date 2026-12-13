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
}
