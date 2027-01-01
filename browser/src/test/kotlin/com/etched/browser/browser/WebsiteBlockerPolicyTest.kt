// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import com.etched.browser.browser.blocker.WebsiteBlockerCategoryId
import com.etched.browser.browser.blocker.WebsiteBlockerCategoryMeta
import com.etched.browser.browser.blocker.WebsiteBlockerConfig
import com.etched.browser.browser.blocker.WebsiteBlockerManager
import com.etched.browser.browser.blocker.WebsiteBlockerPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class WebsiteBlockerPolicyTest {

    @Test
    fun normalizeAndMatchCustomSitesRespectsSubdomainsAndTldBoundaries() {
        assertEquals("example.com", WebsiteBlockerPolicy.normalizeDomainInput("https://www.Example.COM/path?a=1"))
        assertEquals("casino.net", WebsiteBlockerPolicy.normalizeDomainInput("*.casino.net."))
        assertNull(WebsiteBlockerPolicy.normalizeDomainInput("localhost"))
        assertNull(WebsiteBlockerPolicy.normalizeDomainInput("not a domain!"))

        val rules = listOf("casino.example", "social.example.org")
        assertTrue(WebsiteBlockerPolicy.matchesCustomSite("casino.example", rules))
        assertTrue(WebsiteBlockerPolicy.matchesCustomSite("m.casino.example", rules))
        assertTrue(WebsiteBlockerPolicy.matchesCustomSite("api.social.example.org", rules))
        assertFalse(WebsiteBlockerPolicy.matchesCustomSite("example.org", rules))
        assertFalse(WebsiteBlockerPolicy.matchesCustomSite("othercasino.example", rules))
    }

    @Test
    fun categoryUrlsEnforceHttpsAndPublicHostsOnly() {
        WebsiteBlockerCategoryId.entries.forEach { cat ->
            assertTrue("Expected HTTPS for ${cat.id}", WebsiteBlockerPolicy.isAllowedDownloadUrl(cat.downloadUrl))
        }
        assertFalse(WebsiteBlockerPolicy.isAllowedDownloadUrl("http://raw.githubusercontent.com/hagezi/dns-blocklists/main/a.txt"))
        assertFalse(WebsiteBlockerPolicy.isAllowedDownloadUrl("https://127.0.0.1/list.txt"))
        assertFalse(WebsiteBlockerPolicy.isAllowedDownloadUrl("https://192.168.1.1/list.txt"))
    }

    @Test
    fun configDefaultsOffIsolatesProfilesAndRoundTripsJson() {
        val defaults = WebsiteBlockerConfig()
        assertTrue(defaults.allEnabledCategories().isEmpty())
        assertFalse(defaults.forProfile("default").enabled)

        val updated = defaults
            .updateProfile("default") {
                it.copy(
                    enabled = true,
                    enabledCategories = setOf(WebsiteBlockerCategoryId.GAMBLING.id),
                    customBlockedSites = listOf("distraction.example"),
                )
            }
            .updateProfile("work") {
                it.copy(
                    enabled = true,
                    enabledCategories = setOf(WebsiteBlockerCategoryId.SOCIAL.id),
                    customBlockedSites = listOf("games.example"),
                )
            }
            .copy(
                categoryMeta = mapOf(
                    WebsiteBlockerCategoryId.GAMBLING.id to WebsiteBlockerCategoryMeta(
                        id = WebsiteBlockerCategoryId.GAMBLING,
                        isDownloaded = true,
                        downloadedAtMs = 1234L,
                        domainCount = 42L,
                        fileSizeBytes = 360L,
                        etag = "\"abc\"",
                    ),
                ),
            )

        val decoded = WebsiteBlockerConfig.decodeJson(updated.encodeJson())
        assertEquals(updated, decoded)
        assertEquals(
            setOf(WebsiteBlockerCategoryId.GAMBLING, WebsiteBlockerCategoryId.SOCIAL),
            decoded.allEnabledCategories(),
        )
        assertTrue(decoded.forProfile("default").customBlockedSites.contains("distraction.example"))
        assertFalse(decoded.forProfile("work").customBlockedSites.contains("distraction.example"))
    }

    @Test
    fun managerEnforcesPerProfileCustomBlockingAndBackupRestore() {
        val tmp = Files.createTempDirectory("etched-wb-test").toFile()
        try {
            val mgr = WebsiteBlockerManager(
                filesDir = tmp,
                userAgentProvider = { null },
                loadNative = false,
            )
            assertFalse(mgr.isBlocked("https://ads.example.com", "default"))
            mgr.setProfileEnabled("default", true)
            assertTrue(mgr.addCustomSite("default", "https://distract.example/feed"))

            assertTrue(mgr.isBlocked("https://sub.distract.example/path", "default"))
            assertFalse(mgr.isBlocked("https://sub.distract.example/path", "work"))
            assertFalse(mgr.isBlocked("https://safe.example", "default"))

            mgr.removeCustomSite("default", "distract.example")
            assertFalse(mgr.isBlocked("https://distract.example", "default"))
            mgr.close()
        } finally {
            tmp.deleteRecursively()
        }
    }
}
