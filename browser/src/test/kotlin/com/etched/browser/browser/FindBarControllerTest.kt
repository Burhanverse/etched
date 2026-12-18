// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FindBarControllerTest {

    @Test
    fun openCloseAndQueryLifecycle() {
        val c = FindBarController()
        assertFalse(c.isOpen)
        c.open()
        assertTrue(c.isOpen)
        assertEquals("", c.uiState.query)
        assertTrue(c.onQueryChange("port"))
        assertFalse(c.onQueryChange("port")) // unchanged: no re-search
        assertEquals("port", c.nextQuery())
        assertEquals("port", c.prevQuery())
        c.close()
        assertFalse(c.isOpen)
        assertEquals("port", c.uiState.query) // retained in memory per tab
        c.open("hello")
        assertEquals("hello", c.uiState.query) // prefill wins on open
    }

    @Test
    fun blankQueryHasNoSearchTargets() {
        val c = FindBarController()
        c.open()
        assertNull(c.nextQuery())
        assertNull(c.prevQuery())
    }

    @Test
    fun wrapFlagResetsOnNewQueryAndClose() {
        val c = FindBarController()
        c.open("x")
        c.onResult(wrapped = true)
        assertTrue(c.uiState.lastWrapped)
        c.onQueryChange("xy")
        assertFalse(c.uiState.lastWrapped)
        c.onResult(wrapped = true)
        c.close()
        assertFalse(c.uiState.lastWrapped)
    }

    @Test
    fun navigationGenerationChangeClosesOnlyWhenOpen() {
        val c = FindBarController()
        assertFalse(c.onNavigationGenerationChanged())
        c.open("q")
        assertTrue(c.onNavigationGenerationChanged())
        assertFalse(c.isOpen)
    }

    @Test
    fun counterAndSemanticsFormatting() {
        assertEquals("3/12", FindBarController.counterText(3, 12))
        assertEquals("0/0", FindBarController.counterText(0, 0))
        assertEquals("3 of 12", FindBarController.semanticsText(3, 12, wrapped = false))
        assertEquals("Search wrapped, 3 of 12", FindBarController.semanticsText(3, 12, wrapped = true))
        assertEquals("No matches", FindBarController.semanticsText(0, 0, wrapped = false))
        assertTrue(FindBarController.isNoMatches("zzz", 0))
        assertFalse(FindBarController.isNoMatches("", 0))
        assertFalse(FindBarController.isNoMatches("zzz", 2))
        assertTrue(FindBarController.canNavigate(1))
        assertFalse(FindBarController.canNavigate(0))
    }

    @Test
    fun perTabControllersAreIsolated() {
        val a = FindBarController()
        val b = FindBarController()
        a.open("alpha")
        b.open("beta")
        a.onQueryChange("gamma")
        assertEquals("gamma", a.uiState.query)
        assertEquals("beta", b.uiState.query)
        a.close()
        assertTrue(b.isOpen)
    }

    @Test
    fun debounceConstantIsInSpecWindow() {
        assertTrue(FindBarController.SEARCH_DEBOUNCE_MS in 120L..200L)
    }
}
