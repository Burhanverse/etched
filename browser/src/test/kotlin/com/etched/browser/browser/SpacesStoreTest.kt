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
}
