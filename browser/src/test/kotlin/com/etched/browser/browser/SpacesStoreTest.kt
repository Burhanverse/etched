// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Tara Browser (https://github.com/Kjell6/Tara-Browser), GPL-3.0

package com.etched.browser.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SpacesStoreTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun spacesFoldersAndEssentialsPersistAndStayScopedPerProfile() {
        val dir = tempFolder.newFolder("spaces")
        val store = SpacesStore(dir)
        store.loadForProfile("default")
        assertEquals(1, store.state.value.spaces.size)
        assertTrue(store.state.value.spaces.first().isDefault)

        val workSpace = store.createSpace("default", "Work", zenUuid = "zen-sp-1")
        val folder = store.createFolder("default", workSpace.id, "Docs", zenFolderId = "zen-fld-1")
        val essential = store.addEssential("default", "https://github.com", "GitHub", zenTabId = "zen-tab-1")
        assertNotNull(essential)

        // Switching to another profile must not leak default's spaces/folders/essentials
        store.loadForProfile("prof_2")
        assertEquals(1, store.state.value.spaces.size)
        assertTrue(store.state.value.folders.isEmpty())
        assertTrue(store.state.value.essentials.isEmpty())

        // Reloading from disk preserves Zen sync IDs and active space
        val reloaded = SpacesStore(dir)
        reloaded.loadForProfile("default")
        assertEquals(2, reloaded.state.value.spaces.size)
        assertEquals("zen-sp-1", reloaded.state.value.spaces.first { it.id == workSpace.id }.zenUuid)
        assertEquals("zen-fld-1", reloaded.state.value.folders.single().zenFolderId)
        assertEquals("zen-tab-1", reloaded.state.value.essentials.single().zenTabId)

        // Deleting default space is blocked; deleting prof_2 wipes only prof_2
        assertFalse(reloaded.deleteSpace("default", reloaded.state.value.spaces.first { it.isDefault }.id))
        assertTrue(reloaded.deleteSpace("default", workSpace.id))
        reloaded.deleteForProfile("prof_2")
        reloaded.loadForProfile("default")
        assertEquals(1, reloaded.state.value.spaces.size)
    }

    @Test
    fun addEssentialRejectsNonHttpSchemes() {
        val store = SpacesStore(tempFolder.newFolder("spaces-ess"))
        store.loadForProfile("default")
        assertNull(store.addEssential("default", "javascript:alert(1)", "Bad"))
        assertNull(store.addEssential("default", "file:///etc/passwd", "Bad"))
    }

    @Test
    fun deletingFolderReparentsChildFoldersToParent() {
        val store = SpacesStore(tempFolder.newFolder("spaces-nested"))
        store.loadForProfile("default")
        val spaceId = store.state.value.activeSpaceId
        val parent = store.createFolder("default", spaceId, "Parent")
        val child = store.createFolder("default", spaceId, "Child", parentFolderId = parent.id)
        store.deleteFolder("default", parent.id)
        val remaining = store.state.value.folders
        assertEquals(1, remaining.size)
        assertEquals(child.id, remaining.single().id)
        assertNull(remaining.single().parentFolderId)
    }

    @Test
    fun corruptPrimaryRecoversFromBackupPreservingZenSpace() {
        val dir = tempFolder.newFolder("spaces-bak")
        val initial = SpacesStore(dir, writeExecutor = { it.run() })
        initial.loadForProfile("default")
        val zen = initial.createSpace("default", "Zen", zenUuid = "zen-uuid-1")
        initial.createFolder("default", zen.id, "Reading")
        initial.addEssential("default", "https://example.org", "Example")
        // Trigger one more write so .bak holds the previous valid snapshot with Zen.
        initial.renameSpace("default", zen.id, "Zen")

        java.io.File(dir, "spaces.json").writeText("{corrupt json", Charsets.UTF_8)

        val recovered = SpacesStore(dir, writeExecutor = { it.run() })
        recovered.loadForProfile("default")
        assertTrue(recovered.state.value.spaces.any { it.name == "Zen" && it.zenUuid == "zen-uuid-1" })
        assertEquals(1, recovered.state.value.folders.size)
        assertEquals(1, recovered.state.value.essentials.size)
    }

    @Test
    fun corruptPrimaryWithoutBackupDoesNotOverwriteDiskOnLoad() {
        val dir = tempFolder.newFolder("spaces-corrupt-no-bak")
        val file = java.io.File(dir, "spaces.json")
        val corruptText = "{broken-spaces-json"
        file.writeText(corruptText, Charsets.UTF_8)

        val store = SpacesStore(dir, writeExecutor = { it.run() })
        store.loadForProfile("default")

        assertEquals(corruptText, file.readText(Charsets.UTF_8))
    }

    @Test
    fun deferredLoadSkipsDiskInInitAndFlushPersistsPendingWrites() {
        val dir = tempFolder.newFolder("spaces-deferred")
        val executor = java.util.concurrent.Executors.newSingleThreadExecutor()
        try {
            val writer = SpacesStore(dir, writeExecutor = executor, loadSynchronously = false)
            writer.loadForProfile("default")
            writer.createSpace("default", "Zen")
            writer.flush(2_000L)

            val reader = SpacesStore(dir, writeExecutor = executor, loadSynchronously = false)
            assertTrue(reader.state.value.spaces.isEmpty())
            reader.loadForProfile("default")
            assertTrue(reader.state.value.spaces.any { it.name == "Zen" })
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun exportAndMergeRestoredSpacesPreservesExistingAndRestoresMissing() {
        val dir = tempFolder.newFolder("spaces-merge-restore")
        val store = SpacesStore(dir, writeExecutor = { it.run() })
        store.loadForProfile("default")
        val localSpace = store.createSpace("default", "Local")

        val restoredZen = com.etched.browser.engineapi.SpaceRecord(
            id = "sp_zen",
            profileId = "default",
            name = "Zen",
            icon = "globe",
            sortOrder = 1,
            isDefault = false,
        )
        val restoredFolder = com.etched.browser.engineapi.TabFolderRecord(
            id = "fld_1",
            profileId = "default",
            spaceId = "sp_zen",
            name = "Work",
            sortOrder = 0,
        )
        val restoredEss = com.etched.browser.engineapi.EssentialRecord(
            id = "ess_1",
            profileId = "default",
            url = "https://example.com",
            title = "Example",
            sortOrder = 0,
        )

        val added = store.mergeRestoredSpaces(
            spaces = listOf(restoredZen),
            folders = listOf(restoredFolder),
            essentials = listOf(restoredEss),
            activeByProfile = mapOf("default" to "sp_zen"),
            knownProfileIds = setOf("default"),
        )
        assertTrue(added >= 3)
        val exported = store.exportAllForBackup()
        assertTrue(exported.spaces.any { it.id == localSpace.id })
        assertTrue(exported.spaces.any { it.id == "sp_zen" && it.name == "Zen" })
        assertTrue(exported.folders.any { it.id == "fld_1" })
        assertTrue(exported.essentials.any { it.url == "https://example.com" })
    }

    @Test
    fun essentialsDedupeWithMultipleSpacesWithoutDeletingStoredData() {
        val dir = tempFolder.newFolder("spaces-ess-dedupe")
        val store = SpacesStore(dir)
        store.loadForProfile("default")
        store.createSpace("default", "Work")
        store.createSpace("default", "Personal")

        // Simulate duplicate records already persisted on disk from multi-space imports/variants.
        val duplicated = listOf(
            com.etched.browser.engineapi.EssentialRecord("e1", "default", "https://github.com/", "GitHub", sortOrder = 0, zenTabId = "z1"),
            com.etched.browser.engineapi.EssentialRecord("e2", "default", "https://www.github.com", "GitHub Dup", sortOrder = 1, zenTabId = "z1"),
            com.etched.browser.engineapi.EssentialRecord("e3", "default", "https://news.ycombinator.com", "HN", sortOrder = 2, zenTabId = "z2"),
        )
        store.replaceRestoredSpaces(
            spaces = emptyList(),
            folders = emptyList(),
            essentials = duplicated,
            activeByProfile = emptyMap(),
            knownProfileIds = setOf("default"),
        )

        // Adding another URL variant does not create a duplicate.
        store.addEssential("default", "http://github.com/#top", "GitHub Top")

        val visible = store.essentialsForProfile("default")
        assertEquals(2, visible.size)
        assertEquals(listOf("https://github.com/", "https://news.ycombinator.com"), visible.map { it.url })
        assertEquals(2, store.state.value.essentials.size)
        // Stored user records on disk remain intact.
        assertEquals(3, store.exportAllForBackup().essentials.size)
    }
}
