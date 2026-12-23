// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import com.etched.browser.engineapi.ArchivedTabRecord
import com.etched.browser.engineapi.ClosedTabRecord
import com.etched.browser.engineapi.DEFAULT_PROFILE_ID
import com.etched.browser.engineapi.TabRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class TabStoreProfileScopeTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun closedAndArchivedPersistProfileIdAndExcludePrivate() {
        val dir = tempFolder.newFolder("tabs_store")
        val store = TabStore(dir)

        val closed = listOf(
            ClosedTabRecord(
                record = TabRecord("c1", "https://default.example", "Default", 1L, isPrivate = false, profileId = DEFAULT_PROFILE_ID),
                sessionState = null,
                closedAtEpochMs = 100L,
            ),
            ClosedTabRecord(
                record = TabRecord("c2", "https://work.example", "Work", 2L, isPrivate = false, profileId = "work"),
                sessionState = null,
                closedAtEpochMs = 200L,
            ),
            ClosedTabRecord(
                record = TabRecord("c3", "https://priv.example", "Private", 3L, isPrivate = true, profileId = DEFAULT_PROFILE_ID),
                sessionState = null,
                closedAtEpochMs = 300L,
            ),
        )
        store.writeClosed(closed)

        val archived = listOf(
            ArchivedTabRecord("a1", "https://default-a.example", "Default A", 10L, profileId = DEFAULT_PROFILE_ID),
            ArchivedTabRecord("a2", "https://work-a.example", "Work A", 20L, profileId = "work"),
        )
        store.writeArchive(archived)

        val snap = store.readSnapshot()
        assertEquals(2, snap.closed.size)
        assertEquals(DEFAULT_PROFILE_ID, snap.closed[0].record.profileId)
        assertEquals("work", snap.closed[1].record.profileId)
        assertTrue(snap.closed.none { it.record.url.contains("priv.example") })

        assertEquals(2, snap.archived.size)
        assertEquals(DEFAULT_PROFILE_ID, snap.archived[0].profileId)
        assertEquals("work", snap.archived[1].profileId)
    }

    @Test
    fun legacyClosedAndArchivedWithoutProfileIdDefaultToDefault() {
        val dir = tempFolder.newFolder("tabs_legacy")
        File(dir, "closed.json").writeText(
            """[{"id":"old_c","url":"https://legacy.example","title":"Legacy","lastActive":1,"pinned":false,"desktop":false,"closedAt":5,"state":null}]""",
            Charsets.UTF_8,
        )
        File(dir, "archive.json").writeText(
            """[{"id":"old_a","url":"https://legacy-a.example","title":"Legacy A","archivedAt":6}]""",
            Charsets.UTF_8,
        )
        val snap = TabStore(dir).readSnapshot()
        assertEquals(1, snap.closed.size)
        assertEquals(DEFAULT_PROFILE_ID, snap.closed[0].record.profileId)
        assertEquals(1, snap.archived.size)
        assertEquals(DEFAULT_PROFILE_ID, snap.archived[0].profileId)
    }
}
