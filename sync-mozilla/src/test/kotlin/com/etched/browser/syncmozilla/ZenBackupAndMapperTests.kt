// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.syncmozilla

import com.etched.browser.browser.SpacesStore
import com.etched.browser.engineapi.BookmarkRecord
import com.etched.browser.engineapi.DEFAULT_PROFILE_ID
import com.etched.browser.engineapi.TabRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class ZenBackupAndMapperTests {
    @Test
    fun backupExcludesPrivateTabsAndRetainsLatestThree() {
        val dir = Files.createTempDirectory("zen-backup-test").toFile()
        try {
            val store = ZenLocalBackupStore(dir)
            val tabs = listOf(
                TabRecord(id = "t1", url = "https://example.com", title = "Public", lastActiveEpochMs = 1L, isPrivate = false),
                TabRecord(id = "t2", url = "https://private.example", title = "Secret", lastActiveEpochMs = 2L, isPrivate = true),
            )
            val bookmarks = listOf(BookmarkRecord(url = "https://b.example", title = "B", createdAtEpochMs = 1L))
            val f1 = store.createBackup(tabs, bookmarks, nowMs = 100L)
            store.createBackup(tabs, bookmarks, nowMs = 200L)
            store.createBackup(tabs, bookmarks, nowMs = 300L)
            store.createBackup(tabs, bookmarks, nowMs = 400L)

            val content = File(dir, "zen_sync_backups/local-backup-400.json").readText(Charsets.UTF_8)
            assertTrue(content.contains("https://example.com"))
            assertFalse(content.contains("https://private.example"))
            assertTrue(content.contains("https://b.example"))
            assertFalse(f1.exists())
            assertEquals(3, store.listBackups().size)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun nonDestructiveMergePreservesLocalDataAndSkipsSplitsAndPrivateTabs() {
        val dir = Files.createTempDirectory("zen-mapper-test").toFile()
        try {
            val spacesStore = SpacesStore(dir, writeExecutor = { it.run() })
            spacesStore.loadForProfile(DEFAULT_PROFILE_ID)
            val localSpace = spacesStore.createSpace(DEFAULT_PROFILE_ID, "Local Keep")

            val existingTabs = listOf(
                TabRecord(id = "local1", url = "https://existing.example", title = "Existing", lastActiveEpochMs = 1L, isPrivate = false),
                TabRecord(id = "priv1", url = "https://priv.example", title = "Priv", lastActiveEpochMs = 2L, isPrivate = true),
            )

            val split = ZenSpaces.ZenSplit(
                id = "sp-1",
                gridType = "vsep",
                tabs = listOf(
                    ZenSpaces.ZenTab("st1", "https://one.example", "One"),
                    ZenSpaces.ZenTab("st2", "https://two.example", "Two"),
                ),
            )
            val liveFolder = ZenSpaces.ZenFolder(
                id = "f-live",
                name = "Feed",
                icon = null,
                tabs = emptyList(),
                live = ZenSpaces.ZenLiveFolder("rss", "https://feed.example/rss"),
            )
            val zSpace = ZenSpaces.ZenSpace(
                id = "z-space-1",
                name = "Work",
                icon = "briefcase",
                containerGuid = null,
                theme = ZenSpaces.ZenSpaceTheme.fromGradientColors(listOf("#112233")),
                pinned = listOf(
                    ZenSpaces.ZenItem.Tab(ZenSpaces.ZenTab("zt1", "https://pinned.example", "Pinned")),
                    ZenSpaces.ZenItem.Tab(ZenSpaces.ZenTab("zt-dup", "https://existing.example", "Dup")),
                    ZenSpaces.ZenItem.Tab(ZenSpaces.ZenTab("zt-local", "about:config", "Local")),
                    ZenSpaces.ZenItem.Folder(liveFolder),
                    ZenSpaces.ZenItem.Split(split),
                ),
                tabs = listOf(
                    ZenSpaces.ZenItem.Tab(ZenSpaces.ZenTab("zn1", "https://normal.example", "Normal")),
                ),
            )
            val snapshot = ZenSpaces.ZenSnapshot(
                spaces = listOf(zSpace),
                essentials = mapOf("default" to listOf(ZenSpaces.ZenTab("ze1", "https://ess.example", "Ess"))),
                fetchedAtMillis = 1234L,
                separateEssentialsPref = false,
            )

            val summary = ZenEtchedMapper.mergeNonDestructive(snapshot, spacesStore, existingTabs)
            assertEquals(1, summary.spacesAdded)
            assertEquals(1, summary.foldersAdded)
            assertEquals(1, summary.essentialsAdded)
            assertEquals(1, summary.skippedSplits)
            assertEquals(1, summary.liveFoldersPreserved)
            assertEquals(2, summary.tabsToOpen.size)
            assertTrue(summary.tabsToOpen.any { it.url == "https://pinned.example" && it.pinned })
            assertTrue(summary.tabsToOpen.any { it.url == "https://normal.example" && !it.pinned })
            assertTrue(spacesStore.state.value.spaces.any { it.id == localSpace.id })

            val cache = ZenSnapshotCache(dir)
            val gen = cache.currentGeneration()
            cache.save(snapshot, "uid-a", gen)
            assertNotNull(cache.load("uid-a"))
            assertNull(cache.load("uid-b"))
            cache.clear()
            assertNull(cache.load("uid-a"))
            cache.save(snapshot, "uid-a", gen)
            assertNull(cache.load("uid-a"))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun mergeNonDestructivePreservesActiveSpaceAndSecondaryProfile() {
        val dir = Files.createTempDirectory("zen-mapper-active-test").toFile()
        try {
            val spacesStore = SpacesStore(dir, writeExecutor = { it.run() })
            spacesStore.loadForProfile(DEFAULT_PROFILE_ID)
            val localZen = spacesStore.createSpace(DEFAULT_PROFILE_ID, "Zen")
            // Switch UI to a secondary profile while Default has "Zen" active.
            spacesStore.loadForProfile("prof_2")

            val zSpace = ZenSpaces.ZenSpace(
                id = "z-remote-1",
                name = "Remote Work",
                icon = "briefcase",
                containerGuid = null,
                theme = null,
                pinned = emptyList(),
                tabs = listOf(ZenSpaces.ZenItem.Tab(ZenSpaces.ZenTab("t1", "https://work.example", "Work"))),
            )
            val snapshot = ZenSpaces.ZenSnapshot(
                spaces = listOf(zSpace),
                essentials = emptyMap(),
                fetchedAtMillis = 1234L,
                separateEssentialsPref = false,
            )

            ZenEtchedMapper.mergeNonDestructive(snapshot, spacesStore, emptyList(), DEFAULT_PROFILE_ID)

            // Secondary profile state must not be hijacked.
            assertEquals("prof_2", spacesStore.state.value.profileId)
            // Default profile's active space must remain "Zen", not switched to "Remote Work".
            spacesStore.loadForProfile(DEFAULT_PROFILE_ID)
            assertEquals(localZen.id, spacesStore.state.value.activeSpaceId)
            assertTrue(spacesStore.state.value.spaces.any { it.id == localZen.id && it.name == "Zen" })
            assertTrue(spacesStore.state.value.spaces.any { it.zenUuid == "z-remote-1" })
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun multipleZenSpacesSharingEssentialsDoNotDuplicate() {
        val dir = java.nio.file.Files.createTempDirectory("zen-ess-dedupe").toFile()
        try {
            val spacesStore = SpacesStore(File(dir, "spaces.json"))
            spacesStore.loadForProfile(DEFAULT_PROFILE_ID)
            val s1 = ZenSpaces.ZenSpace(
                id = "sp-1",
                name = "Main",
                icon = null,
                containerGuid = null,
                theme = null,
                pinned = emptyList(),
                tabs = emptyList(),
            )
            val s2 = ZenSpaces.ZenSpace(
                id = "sp-2",
                name = "Work",
                icon = null,
                containerGuid = null,
                theme = null,
                pinned = emptyList(),
                tabs = emptyList(),
            )
            val sharedEss = listOf(
                ZenSpaces.ZenTab("e1", "https://github.com/", "GitHub"),
                ZenSpaces.ZenTab("e2", "https://kotlinlang.org/", "Kotlin"),
            )
            val snapshot = ZenSpaces.ZenSnapshot(
                spaces = listOf(s1, s2),
                essentials = mapOf("default" to sharedEss),
                fetchedAtMillis = 1234L,
                separateEssentialsPref = false,
            )

            val summary = ZenEtchedMapper.mergeNonDestructive(snapshot, spacesStore, emptyList(), DEFAULT_PROFILE_ID)
            assertEquals(2, summary.essentialsAdded)
            assertEquals(2, spacesStore.essentialsForProfile(DEFAULT_PROFILE_ID).size)
        } finally {
            dir.deleteRecursively()
        }
    }
}
