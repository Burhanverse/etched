// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui

import com.etched.browser.coreui.screens.RECOMMENDED_EXTENSIONS
import com.etched.browser.engineapi.ExtensionInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExtensionsScreenTest {

    @Test
    fun recommendedExtensionsHaveUniqueOfficialAmoHttpsLinksAndMatchInstalled() {
        assertTrue(RECOMMENDED_EXTENSIONS.size >= 5)
        assertEquals(
            RECOMMENDED_EXTENSIONS.size,
            RECOMMENDED_EXTENSIONS.map { it.xpiUrl }.distinct().size,
        )
        assertEquals(
            RECOMMENDED_EXTENSIONS.size,
            RECOMMENDED_EXTENSIONS.map { it.idMatch }.distinct().size,
        )
        RECOMMENDED_EXTENSIONS.forEach { rec ->
            assertTrue("Expected HTTPS AMO URL for ${rec.name}", rec.xpiUrl.startsWith("https://addons.mozilla.org/firefox/downloads/latest/"))
            assertTrue("Expected .xpi suffix for ${rec.name}", rec.xpiUrl.endsWith("/latest.xpi"))
        }

        val installed = listOf(
            ExtensionInfo(id = "uBlock0@raymondhill.net", name = "uBlock Origin", version = "1.60.0"),
            ExtensionInfo(id = "other@id", name = "Dark Reader", version = "4.9.0"),
        )
        assertTrue(RECOMMENDED_EXTENSIONS.first { it.name == "uBlock Origin" }.isInstalledIn(installed))
        assertTrue(RECOMMENDED_EXTENSIONS.first { it.name == "Dark Reader" }.isInstalledIn(installed))
        assertFalse(RECOMMENDED_EXTENSIONS.first { it.name == "Bitwarden" }.isInstalledIn(installed))
    }
}
