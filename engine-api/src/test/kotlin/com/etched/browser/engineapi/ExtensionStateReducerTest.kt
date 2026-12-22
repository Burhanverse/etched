// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.engineapi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExtensionStateReducerTest {

    @Test
    fun `resolveActionForTab merges per-tab overrides onto default action`() {
        val base = ExtensionActionState(
            title = "uBlock Origin",
            badgeText = "0",
            badgeBackgroundColor = 0xFF222222.toInt(),
            badgeTextColor = 0xFFFFFFFF.toInt(),
            enabled = true,
            isPageAction = false,
        )
        val tabOverride = ExtensionActionState(
            title = null,
            badgeText = "12",
            badgeBackgroundColor = 0xFFAA0000.toInt(),
            badgeTextColor = null,
            enabled = true,
            isPageAction = false,
        )
        val merged = ExtensionStateReducer.resolveActionForTab(base, tabOverride)
        assertNotNull(merged)
        assertEquals("uBlock Origin", merged!!.title)
        assertEquals("12", merged.badgeText)
        assertEquals(0xFFAA0000.toInt(), merged.badgeBackgroundColor)
        assertEquals(0xFFFFFFFF.toInt(), merged.badgeTextColor)
        assertTrue(merged.enabled)

        assertEquals(base, ExtensionStateReducer.resolveActionForTab(base, null))
        assertEquals(tabOverride, ExtensionStateReducer.resolveActionForTab(null, tabOverride))
        assertNull(ExtensionStateReducer.resolveActionForTab(null, null))
    }

    @Test
    fun `isExtensionAllowedOnTab enforces private tab isolation`() {
        assertTrue(ExtensionStateReducer.isExtensionAllowedOnTab(isPrivateTab = false, allowedInPrivate = false))
        assertTrue(ExtensionStateReducer.isExtensionAllowedOnTab(isPrivateTab = false, allowedInPrivate = true))
        assertFalse(ExtensionStateReducer.isExtensionAllowedOnTab(isPrivateTab = true, allowedInPrivate = false))
        assertTrue(ExtensionStateReducer.isExtensionAllowedOnTab(isPrivateTab = true, allowedInPrivate = true))
    }

    @Test
    fun `isRestoredExtensionPageMissing detects uninstalled extension origins`() {
        val installed = listOf("moz-extension://11111111-1111-1111-1111-111111111111/")
        assertFalse(
            ExtensionStateReducer.isRestoredExtensionPageMissing(
                "moz-extension://11111111-1111-1111-1111-111111111111/options.html",
                installed,
            ),
        )
        assertTrue(
            ExtensionStateReducer.isRestoredExtensionPageMissing(
                "moz-extension://22222222-2222-2222-2222-222222222222/options.html",
                installed,
            ),
        )
        assertFalse(
            ExtensionStateReducer.isRestoredExtensionPageMissing(
                "https://example.org",
                installed,
            ),
        )
    }

    @Test
    fun `supported browsing data types exclude unsupported passwords and form data`() {
        val mask = ExtensionStateReducer.SUPPORTED_BROWSING_DATA_TYPES
        assertTrue((mask and ExtensionStateReducer.BROWSING_DATA_CACHE) != 0L)
        assertTrue((mask and ExtensionStateReducer.BROWSING_DATA_COOKIES) != 0L)
        assertTrue((mask and ExtensionStateReducer.BROWSING_DATA_HISTORY) != 0L)
        assertTrue((mask and ExtensionStateReducer.BROWSING_DATA_DOWNLOADS) != 0L)
        assertTrue((mask and ExtensionStateReducer.BROWSING_DATA_LOCAL_STORAGE) != 0L)
        assertEquals(0L, mask and ExtensionStateReducer.BROWSING_DATA_PASSWORDS)
        assertEquals(0L, mask and ExtensionStateReducer.BROWSING_DATA_FORM_DATA)
    }
}
