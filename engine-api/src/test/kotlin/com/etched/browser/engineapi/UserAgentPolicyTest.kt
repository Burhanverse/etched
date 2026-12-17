// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.engineapi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UserAgentPolicyTest {

    private val mobile =
        "Mozilla/5.0 (Android 17; Mobile; rv:162.0) Gecko/162.0 Firefox/162.0"
    private val spoofed =
        "Mozilla/5.0 (Linux; Android 6.0; Nexus 5 Build/MRA58N) FxQuantum/162.0 " +
            "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/166.0.0.0 Mobile Safari/537.36"

    @Test
    fun defaultPolicyAppliesNoSessionOverride() {
        assertNull(UserAgentPolicy.sessionOverride())
        assertNull(UserAgentPolicy.sessionOverride(customUserAgent = ""))
        assertNull(UserAgentPolicy.sessionOverride(customUserAgent = "   "))
    }

    @Test
    fun policyProducedUserAgentsAreGenuineFirefoxFormats() {
        val mobileWire = UserAgentPolicy.wireUserAgent(false, mobile)
        assertEquals(mobile, mobileWire)
        assertTrue(UserAgentPolicy.isStockMobileUserAgent(mobileWire))

        val desktopWire = UserAgentPolicy.wireUserAgent(true, mobile)
        assertEquals(
            "Mozilla/5.0 (X11; Linux x86_64; rv:162.0) Gecko/20100101 Firefox/162.0",
            desktopWire,
        )
        assertTrue(UserAgentPolicy.isStockDesktopUserAgent(desktopWire))
    }

    @Test
    fun desktopDerivationMirrorsGeckoViewAndUsesLiveVersion() {
        // Different live versions must flow through untouched: nothing is
        // hard-coded in the policy.
        val live = "Mozilla/5.0 (Android 15; Mobile; rv:199.0) Gecko/199.0 Firefox/199.0"
        assertEquals(
            "Mozilla/5.0 (X11; Linux x86_64; rv:199.0) Gecko/20100101 Firefox/199.0",
            UserAgentPolicy.desktopUserAgentFromMobile(live),
        )
        assertNull(UserAgentPolicy.desktopUserAgentFromMobile(spoofed))
        assertNull(UserAgentPolicy.desktopUserAgentFromMobile(null))
        assertNull(UserAgentPolicy.desktopUserAgentFromMobile(""))
    }

    @Test
    fun spoofedAndForeignUserAgentsAreRejected() {
        assertFalse(UserAgentPolicy.isGenuineFirefoxUserAgent(spoofed))
        assertFalse(UserAgentPolicy.isStockMobileUserAgent(spoofed))
        assertFalse(UserAgentPolicy.isStockDesktopUserAgent(spoofed))
        assertFalse(UserAgentPolicy.isGenuineFirefoxUserAgent("EtchedBrowser-Shield/1.0"))
        assertFalse(UserAgentPolicy.isGenuineFirefoxUserAgent("Dalvik/2.1.0 (Linux; U; Android 17)"))
        assertFalse(UserAgentPolicy.isGenuineFirefoxUserAgent(null))
        assertFalse(UserAgentPolicy.isGenuineFirefoxUserAgent(""))
        assertFalse(
            UserAgentPolicy.isGenuineFirefoxUserAgent(
                "Mozilla/5.0 (Android 17; Mobile; rv:162.0) Gecko/162.0 Firefox/162.0 Edg/131.0",
            ),
        )
        assertTrue(UserAgentPolicy.containsBannedBrowserToken(spoofed))
        assertFalse(UserAgentPolicy.containsBannedBrowserToken(mobile))
    }

    @Test
    fun customUserAgentIsHonouredOnlyWhenGenuineFirefox() {
        assertEquals(mobile, UserAgentPolicy.sessionOverride(customUserAgent = mobile))
        assertNull(UserAgentPolicy.sessionOverride(customUserAgent = spoofed))
        // An invalid custom UA falls back to the live stock identity on the wire.
        assertEquals(mobile, UserAgentPolicy.wireUserAgent(false, mobile, spoofed))
        assertEquals(mobile, UserAgentPolicy.wireUserAgent(false, mobile, "EtchedBrowser-Shield/1.0"))
    }

    @Test
    fun storedUserAgentsAreSanitizedForResumedDownloads() {
        val desktop = "Mozilla/5.0 (X11; Linux x86_64; rv:162.0) Gecko/20100101 Firefox/162.0"
        // Genuine stored values (either mode) are kept as captured.
        assertEquals(mobile, UserAgentPolicy.sanitizeStoredUserAgent(mobile, mobile))
        assertEquals(desktop, UserAgentPolicy.sanitizeStoredUserAgent(desktop, mobile))
        // Spoofed or foreign stored values are replaced by the live stock UA.
        assertEquals(mobile, UserAgentPolicy.sanitizeStoredUserAgent(spoofed, mobile))
        assertEquals(mobile, UserAgentPolicy.sanitizeStoredUserAgent("EtchedBrowser-Shield/1.0", mobile))
        assertEquals(mobile, UserAgentPolicy.sanitizeStoredUserAgent(null, mobile))
        // With no genuine live UA, nothing is produced rather than a substitution.
        assertNull(UserAgentPolicy.sanitizeStoredUserAgent(spoofed, spoofed))
        assertNull(UserAgentPolicy.wireUserAgent(true, spoofed))
    }

    @Test
    fun persistedOverridePrefsToClearCoverEveryIdentityOverride() {
        assertEquals(
            setOf(
                "general.useragent.override",
                "general.platform.override",
                "general.appversion.override",
                "general.oscpu.override",
                "general.useragent.use_device",
                "general.useragent.device_string",
            ),
            UserAgentPolicy.USER_PREFS_TO_CLEAR.toSet(),
        )
    }
}
