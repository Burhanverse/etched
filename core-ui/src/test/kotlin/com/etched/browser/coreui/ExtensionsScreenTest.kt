// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui

import com.etched.browser.coreui.screens.RECOMMENDED_EXTENSIONS
import com.etched.browser.engineapi.ExtensionInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ExtensionsScreenTest {

    @Test
    fun recommendedExtensionsHaveUniqueOfficialAmoHttpsLinksIconsAndProtonPass() {
        assertTrue(RECOMMENDED_EXTENSIONS.size >= 7)
        assertTrue(RECOMMENDED_EXTENSIONS.any { it.name == "Proton Pass" })
        assertTrue(RECOMMENDED_EXTENSIONS.any { it.name == "Consent-O-Matic" && it.idMatch == "gdpr@cavi.au.dk" })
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
            assertNotNull("Expected bundled icon for ${rec.name}", rec.iconRes)
        }

        val installed = listOf(
            ExtensionInfo(id = "uBlock0@raymondhill.net", name = "uBlock Origin", version = "1.60.0"),
            ExtensionInfo(id = "other@id", name = "Dark Reader", version = "4.9.0"),
            ExtensionInfo(id = "78272b6fa58f4a1abaac99321d503a20@proton.me", name = "Proton Pass", version = "1.28.0"),
            ExtensionInfo(id = "gdpr@cavi.au.dk", name = "Consent-O-Matic", version = "1.1.3"),
        )
        assertTrue(RECOMMENDED_EXTENSIONS.first { it.name == "uBlock Origin" }.isInstalledIn(installed))
        assertTrue(RECOMMENDED_EXTENSIONS.first { it.name == "Dark Reader" }.isInstalledIn(installed))
        assertTrue(RECOMMENDED_EXTENSIONS.first { it.name == "Proton Pass" }.isInstalledIn(installed))
        assertTrue(RECOMMENDED_EXTENSIONS.first { it.name == "Consent-O-Matic" }.isInstalledIn(installed))
        assertFalse(RECOMMENDED_EXTENSIONS.first { it.name == "Bitwarden" }.isInstalledIn(installed))
    }

    @Test
    fun installedSubPageHasNoRecommendationsAndMainLinksAllSections() {
        val repoRoot = generateSequence(File(System.getProperty("user.dir") ?: ".").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile }
            ?: return
        val src = File(repoRoot, "core-ui/src/main/kotlin/com/etched/browser/coreui/screens/ExtensionsScreen.kt").readText()
        val mainBlock = src.substringAfter("ExtensionsSubPage.MAIN ->").substringBefore("ExtensionsSubPage.INSTALLED ->")
        assertTrue(mainBlock.contains("\"Installed\""))
        assertTrue(mainBlock.contains("\"Recommended\""))
        assertTrue(mainBlock.contains("\"Browse add-ons\""))
        assertTrue(mainBlock.contains("\"Install .xpi\""))
        val installedBlock = src.substringAfter("ExtensionsSubPage.INSTALLED ->").substringBefore("ExtensionsSubPage.RECOMMENDED ->")
        assertFalse(installedBlock.contains("RecommendedExtensionsListContent"))
        assertFalse(installedBlock.contains("RECOMMENDED_EXTENSIONS"))
    }
}
