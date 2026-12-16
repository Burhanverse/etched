// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui

import com.etched.browser.coreui.theme.BackdropContentKey
import com.etched.browser.coreui.theme.BackdropKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackdropKeyTest {

    private val base = BackdropContentKey(tabId = "tab-1", url = "https://example.org/a", themeEpoch = 7)

    @Test
    fun `identical keys match`() {
        assertTrue(BackdropKey(base, 1260, 2800).matches(BackdropKey(base, 1260, 2800)))
    }

    @Test
    fun `new tab never matches previous tab frame`() {
        val otherTab = BackdropKey(base.copy(tabId = "tab-2"), 1260, 2800)
        assertFalse(BackdropKey(base, 1260, 2800).matches(otherTab))
    }

    @Test
    fun `navigation commit never matches previous page frame`() {
        val navigated = BackdropKey(base.copy(url = "https://example.org/b"), 1260, 2800)
        assertFalse(BackdropKey(base, 1260, 2800).matches(navigated))
        val homepage = BackdropKey(base.copy(url = "about:blank"), 1260, 2800)
        assertFalse(BackdropKey(base, 1260, 2800).matches(homepage))
    }

    @Test
    fun `theme epoch change invalidates`() {
        val rethemed = BackdropKey(base.copy(themeEpoch = 8), 1260, 2800)
        assertFalse(BackdropKey(base, 1260, 2800).matches(rethemed))
    }

    @Test
    fun `size change invalidates`() {
        assertFalse(BackdropKey(base, 1260, 2800).matches(BackdropKey(base, 2800, 1260)))
        assertFalse(BackdropKey(base, 1260, 2800).matches(BackdropKey(base, 1260, 448)))
    }

    @Test
    fun `content equality is by value`() {
        assertEquals(base, BackdropContentKey("tab-1", "https://example.org/a", 7))
        assertFalse(base == BackdropContentKey("tab-1", "https://example.org/a", 8))
    }
}
