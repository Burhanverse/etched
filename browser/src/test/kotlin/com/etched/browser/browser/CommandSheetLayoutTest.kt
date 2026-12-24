// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import com.etched.browser.browser.sync.SyncSettingsPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CommandSheetLayoutTest {

    @Test
    fun defaultLayoutHasTwoBalancedPagesWithUniqueIdsAndProtectedSettings() {
        val def = CommandSheetLayout.defaultLayout()
        assertEquals(2, def.pages.size)
        assertEquals(8, def.pages[0].size)
        assertEquals(7, def.pages[1].size)
        val all = def.pages.flatten()
        assertEquals(all.size, all.distinct().size)
        assertTrue(CommandSheetLayout.ID_SETTINGS in def.pages[0])
        assertTrue("install_app" in def.pages[1])
        assertFalse("site_shortcut" in all)
        assertTrue(def.availableIds().isEmpty())
    }

    @Test
    fun moveShiftRemoveAddAndPageManagementRespectInvariants() {
        var layout = CommandSheetLayout.defaultLayout()
        // Move within page 0
        layout = layout.moveTile("find", 0, 2)
        assertEquals(0 to 2, layout.locate("find"))

        // Shift right across page boundary
        layout = layout.moveTile("translate", 0, 7)
        layout = layout.shiftTile("translate", 1)
        assertEquals(1 to 0, layout.locate("translate"))

        // Protected settings tile cannot be removed
        val afterProtected = layout.removeTile(CommandSheetLayout.ID_SETTINGS)
        assertTrue(afterProtected.locate(CommandSheetLayout.ID_SETTINGS) != null)

        // Remove & re-add tile via Available
        layout = layout.removeTile("copy_url")
        assertEquals(listOf("copy_url"), layout.availableIds())
        layout = layout.addTile("copy_url", preferredPage = 1)
        assertTrue(layout.availableIds().isEmpty())

        // Add empty pages up to MAX_PAGES = 4, delete empty page, never delete non-empty
        layout = layout.addPage().addPage()
        assertEquals(4, layout.pages.size)
        assertEquals(4, layout.addPage().pages.size)
        assertEquals(4, layout.deleteEmptyPage(0).pages.size) // non-empty protected
        assertEquals(3, layout.deleteEmptyPage(3).pages.size) // empty deleted
    }

    @Test
    fun decodeIgnoresUnknownIdsHandlesCorruptJsonAndPreservesSettings() {
        assertEquals(CommandSheetLayout.defaultLayout(), CommandSheetLayout.decode(""))
        assertEquals(CommandSheetLayout.defaultLayout(), CommandSheetLayout.decode("{broken json"))
        assertEquals(CommandSheetLayout.defaultLayout(), CommandSheetLayout.decode("""{"v":0,"pages":[["find"]]}"""))

        val custom = """{"v":1,"pages":[["unknown_future_tile","find","find","bookmarks"]]}"""
        val decoded = CommandSheetLayout.decode(custom)
        assertEquals(1, decoded.pages.size)
        assertEquals(listOf("find", "bookmarks", "settings"), decoded.pages[0])
        assertTrue("history" in decoded.availableIds())

        // Newly introduced IDs show up in Available without rearranging user's saved layout.
        val futureKnown = CommandSheetLayout.ALL_KNOWN_IDS + "future_tile"
        val user = CommandSheetLayout.decode(CommandSheetLayout.defaultLayout().encode(), futureKnown.toSet())
        assertEquals(CommandSheetLayout.DEFAULT_PAGES, user.pages)
        assertEquals(listOf("future_tile"), user.availableIds(futureKnown))
    }

    @Test
    fun layoutIsSyncedAndRoundTripsThroughEncodeDecode() {
        assertTrue(SyncSettingsPolicy.isAllowedKey("commandSheetLayoutJson"))
        val modified = CommandSheetLayout.defaultLayout().removeTile("reader").addPage()
        val encoded = modified.encode()
        assertEquals(modified, CommandSheetLayout.decode(encoded))
        assertFalse(encoded.isBlank())
    }
}
