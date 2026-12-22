// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui

import com.etched.browser.coreui.screens.resolveExtensionPageError
import com.etched.browser.engineapi.ExtensionInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExtensionPageErrorTest {

    private val uuid = "12345678-1234-1234-1234-123456789abc"
    private val extUrl = "moz-extension://$uuid/ui/options.html?onboarding"
    private val enabledExt = ExtensionInfo(
        id = "{73a6fe31-595d-460b-a920-fcc0f8843232}",
        name = "NoScript",
        version = "11.4.40",
        enabled = true,
        baseUrl = "moz-extension://$uuid/",
        optionsPageUrl = extUrl,
    )

    @Test
    fun `web urls and healthy extension pages produce no error state`() {
        assertNull(resolveExtensionPageError("https://example.com", "Network error", listOf(enabledExt), true))
        assertNull(resolveExtensionPageError(extUrl, null, listOf(enabledExt), true))
        assertNull(resolveExtensionPageError(extUrl, null, emptyList(), false))
    }

    @Test
    fun `explicit load failure shows retryable error`() {
        val state = resolveExtensionPageError(extUrl, "Unable to load extension page.", listOf(enabledExt), true)
        assertNotNull(state)
        assertEquals("Extension page didn't load", state!!.title)
        assertEquals("Unable to load extension page.", state.message)
        assertTrue(state.showManageExtensions)
    }

    @Test
    fun `disabled or missing extension shows clear error state`() {
        val disabled = resolveExtensionPageError(extUrl, null, listOf(enabledExt.copy(enabled = false)), true)
        assertNotNull(disabled)
        assertTrue(disabled!!.title.contains("NoScript"))
        assertTrue(disabled.title.contains("disabled"))

        val missing = resolveExtensionPageError(
            "moz-extension://aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee/ui/options.html",
            null,
            listOf(enabledExt),
            true,
        )
        assertNotNull(missing)
        assertEquals("Extension unavailable", missing!!.title)
    }
}
