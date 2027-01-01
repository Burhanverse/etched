// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PanelsDrawerConfigTest {

    @Test
    fun defaultConfigExposesAllFourPagesAndOpensOnSpaces() {
        val cfg = PanelsDrawerConfig()
        assertEquals(
            listOf(
                PanelsDrawerPage.BOOKMARKS,
                PanelsDrawerPage.SPACES,
                PanelsDrawerPage.HISTORY,
                PanelsDrawerPage.DOWNLOADS,
            ),
            cfg.visiblePages,
        )
        assertEquals(PanelsDrawerPage.SPACES, cfg.resolvedInitialPage())
    }

    @Test
    fun reorderMovesPagesAndRoundTrips() {
        val moved = PanelsDrawerConfig()
            .move(PanelsDrawerPage.DOWNLOADS, -2)
        val encoded = moved.encodeOrder()
        val decoded = PanelsDrawerConfig.decode(encoded, "", PanelsDrawerPage.DOWNLOADS.id)
        assertEquals(
            listOf(
                PanelsDrawerPage.BOOKMARKS,
                PanelsDrawerPage.DOWNLOADS,
                PanelsDrawerPage.SPACES,
                PanelsDrawerPage.HISTORY,
            ),
            decoded.order,
        )
        assertEquals(PanelsDrawerPage.DOWNLOADS, decoded.resolvedInitialPage())
    }

    @Test
    fun cannotHideLastVisiblePage() {
        var cfg = PanelsDrawerConfig()
        cfg = cfg.setVisible(PanelsDrawerPage.BOOKMARKS, false)
        cfg = cfg.setVisible(PanelsDrawerPage.HISTORY, false)
        cfg = cfg.setVisible(PanelsDrawerPage.DOWNLOADS, false)
        assertEquals(listOf(PanelsDrawerPage.SPACES), cfg.visiblePages)
        assertFalse(cfg.canHide(PanelsDrawerPage.SPACES))
        val attempted = cfg.setVisible(PanelsDrawerPage.SPACES, false)
        assertEquals(listOf(PanelsDrawerPage.SPACES), attempted.visiblePages)
    }

    @Test
    fun hidingLastViewedPageFallsBackToFirstVisible() {
        val cfg = PanelsDrawerConfig(lastPage = PanelsDrawerPage.HISTORY)
            .setVisible(PanelsDrawerPage.HISTORY, false)
        assertEquals(PanelsDrawerPage.BOOKMARKS, cfg.resolvedInitialPage())
    }

    @Test
    fun decodeAllHiddenKeepsFirstPageVisible() {
        val cfg = PanelsDrawerConfig.decode(
            orderRaw = "history,bookmarks,spaces,downloads",
            hiddenRaw = "history,bookmarks,spaces,downloads",
            lastPageRaw = "downloads",
        )
        assertEquals(listOf(PanelsDrawerPage.HISTORY), cfg.visiblePages)
        assertEquals(PanelsDrawerPage.HISTORY, cfg.resolvedInitialPage())
    }

    @Test
    fun decodeIgnoresUnknownAndDuplicateIds() {
        val cfg = PanelsDrawerConfig.decode(
            orderRaw = "spaces,unknown,spaces",
            hiddenRaw = "bad,history",
            lastPageRaw = "missing",
        )
        assertEquals(PanelsDrawerPage.SPACES, cfg.order.first())
        assertEquals(4, cfg.order.size)
        assertTrue(PanelsDrawerPage.HISTORY in cfg.hidden)
        assertEquals(PanelsDrawerPage.SPACES, cfg.resolvedInitialPage())
    }

    @Test
    fun validationRejectsGarbage() {
        assertTrue(PanelsDrawerConfig.isValidOrderValue("bookmarks,spaces"))
        assertTrue(PanelsDrawerConfig.isValidHiddenValue(""))
        assertFalse(PanelsDrawerConfig.isValidOrderValue("bookmarks,nope"))
        assertFalse(PanelsDrawerConfig.isValidHiddenValue("unknown"))
    }
}
