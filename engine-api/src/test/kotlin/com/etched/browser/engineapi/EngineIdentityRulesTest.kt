// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.engineapi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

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
            listOf("en-IN", "en-US", "hi-IN", "en", "hi"),
            EngineIdentityRules.normalizeLocaleTags(listOf(" en-IN ", "und", "en-US", "en-IN", "hi-IN")),
        )
        assertEquals(
            listOf("en-GB", "en"),
            EngineIdentityRules.normalizeLocaleTags(listOf("en-GB")),
        )
        assertEquals(listOf("en-US", "en"), EngineIdentityRules.normalizeLocaleTags(listOf("", "und")))
    }

    @Test
    fun stockTemplatesMatchCurrentGeckoMajorVersion() {
        val repoRoot = generateSequence(File(System.getProperty("user.dir") ?: ".")) { it.parentFile }
            .firstOrNull { File(it, "engine-gecko/build.gradle.kts").isFile }
            ?: return
        val buildText = File(repoRoot, "engine-gecko/build.gradle.kts").readText()
        val match = Regex("""geckoview-arm64-v8a:(\d+)\.""").find(buildText)
        val geckoMajor = match?.groupValues?.get(1) ?: return

        val sampleMobile = "Mozilla/5.0 (Android 16; Mobile; rv:$geckoMajor.0) Gecko/$geckoMajor.0 Firefox/$geckoMajor.0"
        val mobileWire = UserAgentPolicy.wireUserAgent(desktopMode = false, liveMobileUserAgent = sampleMobile)
        val desktopWire = UserAgentPolicy.wireUserAgent(desktopMode = true, liveMobileUserAgent = sampleMobile)

        assertTrue(EngineIdentityRules.isStockFirefoxMobileUserAgent(mobileWire!!, geckoMajor))
        assertTrue(EngineIdentityRules.isStockFirefoxDesktopUserAgent(desktopWire!!, geckoMajor))
        assertFalse(UserAgentPolicy.containsBannedBrowserToken(mobileWire))
        assertFalse(UserAgentPolicy.containsBannedBrowserToken(desktopWire))
    }

    @Test
    fun productionCodeOnlySetsAllowlistedGeckoPrefsAndNeverEnablesResistFingerprinting() {
        val repoRoot = generateSequence(File(System.getProperty("user.dir") ?: ".")) { it.parentFile }
            .firstOrNull { File(it, "engine-gecko/build.gradle.kts").isFile }
            ?: return
        val setPrefRegex = Regex("""setGeckoPref\s*\(\s*([^,\s]+)""")
        val modules = listOf("engine-api", "engine-gecko", "browser", "core-ui", "app")
        for (mod in modules) {
            val srcDir = File(repoRoot, "$mod/src/main")
            if (!srcDir.isDirectory) continue
            srcDir.walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach { file ->
                val text = file.readText()
                assertFalse(
                    "setFingerprintingProtection(true) forbidden in ${file.name}",
                    text.contains("setFingerprintingProtection(true)"),
                )
                for (m in setPrefRegex.findAll(text)) {
                    val arg = m.groupValues[1]
                    if (arg.startsWith("\"")) {
                        val prefName = arg.removeSurrounding("\"")
                        assertTrue(
                            "Non-allowlisted Gecko pref '$prefName' in ${file.name}",
                            prefName in EngineIdentityRules.ALLOWED_GECKO_USER_PREFS,
                        )
                    }
                }
            }
        }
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
