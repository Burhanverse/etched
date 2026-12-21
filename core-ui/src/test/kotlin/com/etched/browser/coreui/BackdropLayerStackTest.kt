// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui

import com.etched.browser.coreui.theme.BackdropLayerKind
import com.etched.browser.coreui.theme.BackdropLayerResolver
import com.etched.browser.coreui.theme.BackdropLayerSource
import com.etched.browser.coreui.theme.GlassBlurState
import dev.chrisbanes.haze.HazeState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class BackdropLayerStackTest {

    @Test
    fun `sheet over about screen resolves about screen and never browser page`() {
        val resolver = BackdropLayerResolver()
        val aboutHaze = HazeState()
        resolver.registerOrUpdate(
            id = "browser_page",
            kind = BackdropLayerKind.BROWSER_PAGE,
            source = BackdropLayerSource.Snapshot(bitmap = null, state = GlassBlurState.FAILED, averageArgb = 0x112233),
        )
        resolver.registerOrUpdate(
            id = "screen_SETTINGS",
            kind = BackdropLayerKind.FULLSCREEN_SCREEN,
            source = BackdropLayerSource.LiveHaze(aboutHaze),
        )
        val (sheet, _) = resolver.registerOrUpdate(
            id = "update_sheet",
            kind = BackdropLayerKind.SHEET,
            source = BackdropLayerSource.LiveHaze(HazeState()),
        )

        val resolved = resolver.resolveBelow(sheet.id, sheet.zOrder, sheet.sequence)
        assertEquals("screen_SETTINGS", resolved.sourceLayerId)
        assertEquals(BackdropLayerKind.FULLSCREEN_SCREEN, resolved.sourceLayerKind)
        assertSame(aboutHaze, resolved.hazeState)
        assertTrue(resolved.hasHazeSource)
        assertNull(resolved.averageArgb)
    }

    @Test
    fun `sheet over browser page resolves browser page`() {
        val resolver = BackdropLayerResolver()
        val startHaze = HazeState()
        resolver.registerOrUpdate(
            id = "browser_page",
            kind = BackdropLayerKind.BROWSER_PAGE,
            source = BackdropLayerSource.LiveHaze(startHaze),
        )
        val (sheet, _) = resolver.registerOrUpdate(
            id = "translate_sheet",
            kind = BackdropLayerKind.SHEET,
            source = BackdropLayerSource.LiveHaze(HazeState()),
        )

        val resolved = resolver.resolveBelow(sheet.id, sheet.zOrder, sheet.sequence)
        assertEquals("browser_page", resolved.sourceLayerId)
        assertSame(startHaze, resolved.hazeState)
    }

    @Test
    fun `nested sheet dialog and menu resolve immediate layer below`() {
        val resolver = BackdropLayerResolver()
        val settingsHaze = HazeState()
        val sheet1Haze = HazeState()
        val sheet2Haze = HazeState()
        resolver.registerOrUpdate("browser_page", BackdropLayerKind.BROWSER_PAGE, BackdropLayerSource.SolidFallback)
        resolver.registerOrUpdate("screen_SETTINGS", BackdropLayerKind.FULLSCREEN_SCREEN, BackdropLayerSource.LiveHaze(settingsHaze))
        val (sheet1, _) = resolver.registerOrUpdate("sheet_1", BackdropLayerKind.SHEET, BackdropLayerSource.LiveHaze(sheet1Haze))
        val (sheet2, _) = resolver.registerOrUpdate("sheet_2", BackdropLayerKind.SHEET, BackdropLayerSource.LiveHaze(sheet2Haze))
        val (dialog, _) = resolver.registerOrUpdate("dialog_1", BackdropLayerKind.DIALOG, BackdropLayerSource.LiveHaze(HazeState()))
        val (menu, _) = resolver.registerOrUpdate("menu_1", BackdropLayerKind.POPUP, BackdropLayerSource.SolidFallback)
        val (toast, _) = resolver.registerOrUpdate("toast_1", BackdropLayerKind.TOAST, BackdropLayerSource.SolidFallback)

        assertEquals("sheet_1", resolver.resolveBelow(sheet2.id, sheet2.zOrder, sheet2.sequence).sourceLayerId)
        assertEquals("sheet_2", resolver.resolveBelow(dialog.id, dialog.zOrder, dialog.sequence).sourceLayerId)
        assertEquals("dialog_1", resolver.resolveBelow(menu.id, menu.zOrder, menu.sequence).sourceLayerId)
        assertEquals("menu_1", resolver.resolveBelow(toast.id, toast.zOrder, toast.sequence).sourceLayerId)

        resolver.unregister(dialog.id)
        assertEquals("sheet_2", resolver.resolveBelow(menu.id, menu.zOrder, menu.sequence).sourceLayerId)

        resolver.unregister(sheet2.id)
        assertEquals("sheet_1", resolver.resolveBelow(menu.id, menu.zOrder, menu.sequence).sourceLayerId)
        assertEquals("screen_SETTINGS", resolver.resolveBelow(sheet1.id, sheet1.zOrder, sheet1.sequence).sourceLayerId)
    }

    @Test
    fun `inactive exiting layer is skipped during transitions without flicker`() {
        val resolver = BackdropLayerResolver()
        val settingsHaze = HazeState()
        resolver.registerOrUpdate("browser_page", BackdropLayerKind.BROWSER_PAGE, BackdropLayerSource.SolidFallback)
        resolver.registerOrUpdate("screen_SETTINGS", BackdropLayerKind.FULLSCREEN_SCREEN, BackdropLayerSource.LiveHaze(settingsHaze))
        val (sheet, _) = resolver.registerOrUpdate("sheet_exiting", BackdropLayerKind.SHEET, BackdropLayerSource.LiveHaze(HazeState()), active = false)
        val (toast, _) = resolver.registerOrUpdate("toast_1", BackdropLayerKind.TOAST, BackdropLayerSource.SolidFallback)

        val resolvedForToast = resolver.resolveBelow(toast.id, toast.zOrder, toast.sequence)
        assertEquals("screen_SETTINGS", resolvedForToast.sourceLayerId)
        assertFalse(resolvedForToast.isSolidFallback)
        assertEquals("screen_SETTINGS", resolver.resolveBelow(sheet.id, sheet.zOrder, sheet.sequence).sourceLayerId)
    }

    @Test
    fun `empty stack and solid screen never fall back to browser page`() {
        val resolver = BackdropLayerResolver()
        val emptyResolved = resolver.resolveBelow("orphan", BackdropLayerKind.SHEET.defaultZOrder)
        assertNull(emptyResolved.sourceLayerId)
        assertTrue(emptyResolved.isSolidFallback)

        resolver.registerOrUpdate("browser_page", BackdropLayerKind.BROWSER_PAGE, BackdropLayerSource.LiveHaze(HazeState()))
        resolver.registerOrUpdate("screen_OPAQUE", BackdropLayerKind.FULLSCREEN_SCREEN, BackdropLayerSource.SolidFallback)
        val (sheet, _) = resolver.registerOrUpdate("sheet_1", BackdropLayerKind.SHEET, BackdropLayerSource.LiveHaze(HazeState()))

        val overOpaque = resolver.resolveBelow(sheet.id, sheet.zOrder, sheet.sequence)
        assertEquals("screen_OPAQUE", overOpaque.sourceLayerId)
        assertTrue(overOpaque.isSolidFallback)
        assertNull(overOpaque.hazeState)
    }

    @Test
    fun `overlay portal orders siblings deterministically by zOrder and sequence`() {
        val portal = com.etched.browser.coreui.overlays.OverlayPortalState()
        portal.upsert(com.etched.browser.coreui.overlays.PortalEntry("menu", BackdropLayerKind.POPUP.defaultZOrder, 4L) {})
        portal.upsert(com.etched.browser.coreui.overlays.PortalEntry("sheet2", BackdropLayerKind.SHEET.defaultZOrder, 2L) {})
        portal.upsert(com.etched.browser.coreui.overlays.PortalEntry("dialog", BackdropLayerKind.DIALOG.defaultZOrder, 3L) {})
        portal.upsert(com.etched.browser.coreui.overlays.PortalEntry("sheet1", BackdropLayerKind.SHEET.defaultZOrder, 1L) {})

        assertEquals(listOf("sheet1", "sheet2", "dialog", "menu"), portal.sortedEntries().map { it.id })

        // Upsert updates existing entry in-place without duplicating.
        portal.upsert(com.etched.browser.coreui.overlays.PortalEntry("sheet1", BackdropLayerKind.SHEET.defaultZOrder, 1L) {})
        assertEquals(4, portal.sortedEntries().size)

        portal.remove("dialog")
        assertEquals(listOf("sheet1", "sheet2", "menu"), portal.sortedEntries().map { it.id })
    }
}
