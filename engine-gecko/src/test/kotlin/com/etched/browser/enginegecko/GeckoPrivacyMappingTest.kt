// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.enginegecko

import com.etched.browser.engineapi.CookieBlockingPolicy
import com.etched.browser.engineapi.DohMode
import com.etched.browser.engineapi.DohProvider
import com.etched.browser.engineapi.LinkCleaning
import com.etched.browser.engineapi.TrackingProtectionLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mozilla.geckoview.ContentBlocking
import org.mozilla.geckoview.GeckoRuntimeSettings

class GeckoPrivacyMappingTest {

    @Test
    fun etpMappingSetsCategoriesAndHonorsOptInFingerprintingBit() {
        val off = GeckoPrivacyMapping.etpSpec(TrackingProtectionLevel.OFF, fingerprintingProtectionEnabled = false)
        assertEquals(ContentBlocking.EtpLevel.NONE, off.etpLevel)
        assertEquals(ContentBlocking.EtpCategory.CUSTOM, off.etpCategory)
        assertEquals(ContentBlocking.AntiTracking.NONE, off.antiTrackingCategories)
        assertFalse(off.strictSocialTracking)
        assertFalse(off.emailTrackerPrivateBrowsing)
        assertFalse(off.queryParameterStripping)

        val std = GeckoPrivacyMapping.etpSpec(TrackingProtectionLevel.STANDARD, fingerprintingProtectionEnabled = false)
        assertEquals(ContentBlocking.EtpLevel.DEFAULT, std.etpLevel)
        assertEquals(ContentBlocking.EtpCategory.STANDARD, std.etpCategory)
        assertEquals(
            ContentBlocking.AntiTracking.DEFAULT or ContentBlocking.AntiTracking.CRYPTOMINING,
            std.antiTrackingCategories,
        )
        assertEquals(0, std.antiTrackingCategories and ContentBlocking.AntiTracking.FINGERPRINTING)
        assertFalse(std.strictSocialTracking)
        assertTrue(std.emailTrackerPrivateBrowsing)
        assertFalse(std.queryParameterStripping)

        val stdFp = GeckoPrivacyMapping.etpSpec(TrackingProtectionLevel.STANDARD, fingerprintingProtectionEnabled = true)
        assertTrue((stdFp.antiTrackingCategories and ContentBlocking.AntiTracking.FINGERPRINTING) != 0)

        val strict = GeckoPrivacyMapping.etpSpec(TrackingProtectionLevel.STRICT, fingerprintingProtectionEnabled = false)
        assertEquals(ContentBlocking.EtpLevel.STRICT, strict.etpLevel)
        assertEquals(ContentBlocking.EtpCategory.STRICT, strict.etpCategory)
        assertEquals(0, strict.antiTrackingCategories and ContentBlocking.AntiTracking.FINGERPRINTING)
        assertTrue(strict.strictSocialTracking)
        assertTrue(strict.emailTrackerPrivateBrowsing)
        assertTrue(strict.queryParameterStripping)
    }

    @Test
    fun cookieMappingIsolatesPrivateTabsWhenNormalRelaxesPolicy() {
        assertEquals(
            ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY_AND_ISOLATE_OTHERS to
                ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY_AND_ISOLATE_OTHERS,
            GeckoPrivacyMapping.cookieBehaviors(CookieBlockingPolicy.ISOLATE_CROSS_SITE),
        )
        assertEquals(
            ContentBlocking.CookieBehavior.ACCEPT_ALL to
                ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY_AND_ISOLATE_OTHERS,
            GeckoPrivacyMapping.cookieBehaviors(CookieBlockingPolicy.ALLOW_ALL),
        )
        assertEquals(
            ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY to
                ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY,
            GeckoPrivacyMapping.cookieBehaviors(CookieBlockingPolicy.BLOCK_ALL_THIRD_PARTY),
        )
        assertEquals(
            ContentBlocking.CookieBehavior.ACCEPT_NONE to
                ContentBlocking.CookieBehavior.ACCEPT_NONE,
            GeckoPrivacyMapping.cookieBehaviors(CookieBlockingPolicy.BLOCK_ALL),
        )
    }

    @Test
    fun dohModeDisablesRolloutWhenOffAndValidatesHttpsResolverUris() {
        assertEquals(GeckoRuntimeSettings.TRR_MODE_DISABLED, GeckoPrivacyMapping.trrMode(DohMode.OFF))
        assertEquals(GeckoRuntimeSettings.TRR_MODE_FIRST, GeckoPrivacyMapping.trrMode(DohMode.AUTOMATIC))
        assertEquals(GeckoRuntimeSettings.TRR_MODE_ONLY, GeckoPrivacyMapping.trrMode(DohMode.STRICT))

        assertEquals("https://dns.google/dns-query", DohProvider.GOOGLE.resolveUri(""))
        assertNotNull(GeckoPrivacyMapping.validDohUriOrNull("https://dns.example.org/dns-query"))
        assertNull(GeckoPrivacyMapping.validDohUriOrNull("http://dns.example.org/dns-query"))
        assertNull(GeckoPrivacyMapping.validDohUriOrNull("https://dns.example.org/bad query"))
        assertNull(GeckoPrivacyMapping.validDohUriOrNull(""))
    }

    @Test
    fun extendedTrackingParamsAreStrippedWithoutBreakingRegularParams() {
        assertEquals(
            "https://example.com/item?id=42",
            LinkCleaning.clean("https://example.com/item?id=42&_ga=1.2.3&srsltid=abc&ref_src=twsrc&pk_campaign=x"),
        )
    }
}
