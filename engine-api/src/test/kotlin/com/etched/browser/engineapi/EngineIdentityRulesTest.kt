// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.engineapi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EngineIdentityRulesTest {

    @Test
    fun stockFirefoxUserAgentsMatchExpectedFormatAndRejectBrandingOrChromeSpoofs() {
        val mobile = "Mozilla/5.0 (Android 15; Mobile; rv:162.0) Gecko/162.0 Firefox/162.0"
        val desktop = "Mozilla/5.0 (X11; Linux x86_64; rv:162.0) Gecko/20100101 Firefox/162.0"
        val branded = "Mozilla/5.0 (Android 15; Mobile; rv:162.0) Gecko/162.0 Firefox/162.0 Etched/0.4"
        val chrome = "Mozilla/5.0 (Linux; Android 15) AppleWebKit/537.36 Chrome/131.0.0.0 Mobile Safari/537.36"

        assertTrue(EngineIdentityRules.isStockFirefoxMobileUserAgent(mobile))
        assertTrue(EngineIdentityRules.isStockFirefoxMobileUserAgent(mobile, "162"))
        assertFalse(EngineIdentityRules.isStockFirefoxMobileUserAgent(mobile, "131"))
        assertFalse(EngineIdentityRules.isStockFirefoxMobileUserAgent(branded))
        assertFalse(EngineIdentityRules.isStockFirefoxMobileUserAgent(chrome))

        assertTrue(EngineIdentityRules.isStockFirefoxDesktopUserAgent(desktop))
        assertTrue(EngineIdentityRules.isStockFirefoxDesktopUserAgent(desktop, "162"))
        assertFalse(EngineIdentityRules.isStockFirefoxDesktopUserAgent(desktop, "131"))
        assertFalse(EngineIdentityRules.isStockFirefoxDesktopUserAgent(mobile))
        assertFalse(EngineIdentityRules.isStockFirefoxDesktopUserAgent(branded))
    }

    @Test
    fun identityDefaultsKeepResistFingerprintingAndSpeculativePrefetchOff() {
        assertEquals(false, EngineIdentityRules.STOCK_IDENTITY_BOOL_PREFS["network.prefetch-next"])
        assertEquals(false, EngineIdentityRules.STOCK_IDENTITY_BOOL_PREFS["network.predictor.enabled"])
        assertEquals(false, EngineIdentityRules.STOCK_IDENTITY_BOOL_PREFS["privacy.resistFingerprinting"])
        assertEquals(false, EngineIdentityRules.STOCK_IDENTITY_BOOL_PREFS["general.useragent.compatMode.firefox"])
        assertEquals(false, EngineIdentityRules.STOCK_IDENTITY_BOOL_PREFS["extensions.webcompat.enable_interventions"])
        assertEquals(false, EngineIdentityRules.STOCK_IDENTITY_BOOL_PREFS["extensions.webcompat.enable_shims"])
    }

    @Test
    fun localeTagsDeduplicateAndFallbackToEnUs() {
        assertEquals(
            listOf("en-IN", "en-US", "hi-IN"),
            EngineIdentityRules.normalizeLocaleTags(listOf(" en-IN ", "und", "en-US", "en-IN", "hi-IN")),
        )
        assertEquals(listOf("en-US"), EngineIdentityRules.normalizeLocaleTags(listOf("", "und")))
    }

    @Test
    fun duplicateLoadGuardSuppressesImmediateDoubleLoadWhileAllowingDistinctOrReloads() {
        assertTrue(
            EngineIdentityRules.shouldSkipDuplicateLoad(
                lastLoadedUrl = "https://github.com/torvalds/linux",
                lastLoadedAtMs = 1_000L,
                nextUrl = "https://github.com/torvalds/linux",
                nowMs = 1_120L,
                isCurrentlyLoading = true,
            ),
        )
        assertFalse(
            EngineIdentityRules.shouldSkipDuplicateLoad(
                lastLoadedUrl = "https://github.com/torvalds/linux",
                lastLoadedAtMs = 1_000L,
                nextUrl = "https://github.com/torvalds/linux/issues",
                nowMs = 1_120L,
                isCurrentlyLoading = true,
            ),
        )
        assertFalse(
            EngineIdentityRules.shouldSkipDuplicateLoad(
                lastLoadedUrl = "https://github.com/torvalds/linux",
                lastLoadedAtMs = 1_000L,
                nextUrl = "https://github.com/torvalds/linux",
                nowMs = 1_120L,
                isCurrentlyLoading = false,
            ),
        )
    }
}
