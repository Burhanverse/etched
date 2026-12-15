// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import com.etched.browser.engineapi.FilterRuleConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class FilterEngineTest {
    @Test
    fun matchesAnchoredDomainsSubdomainsCustomPatternsAndAllowlist() {
        val easyList = listOf(
            "! Comment line",
            "||doubleclick.net^",
            "||googlesyndication.com^",
            "example.com##.ad-banner",
        )
        val easyPrivacy = listOf(
            "||google-analytics.com^",
            "/tracking/pixel",
        )
        val cfg = FilterRuleConfig(
            easyListEnabled = true,
            easyPrivacyEnabled = true,
            customRules = listOf("||ads.custom.test^", "@@||trusted.doubleclick.net^"),
            allowlistedSites = listOf("allowlisted-site.org"),
        )
        val compiled = FilterEngine.compile(easyList, easyPrivacy, cfg)

        assertEquals("||doubleclick.net^", FilterEngine.match("https://ad.doubleclick.net/img.js", "news.com", compiled))
        assertEquals("||google-analytics.com^", FilterEngine.match("https://www.google-analytics.com/g/collect", "news.com", compiled))
        assertEquals("||ads.custom.test^", FilterEngine.match("https://ads.custom.test/banner.png", "news.com", compiled))
        assertNotNull(FilterEngine.match("https://cdn.example.org/tracking/pixel?id=1", "news.com", compiled))

        // Allowlist exception on subdomain and site
        assertNull(FilterEngine.match("https://trusted.doubleclick.net/ok.js", "news.com", compiled))
        assertNull(FilterEngine.match("https://ad.doubleclick.net/img.js", "allowlisted-site.org", compiled))
    }

    @Test
    fun customAllowRuleOverridesEasyListBlock() {
        val easyList = listOf("||doubleclick.net^", "||googlesyndication.com^")
        val cfg = FilterRuleConfig(
            easyListEnabled = true,
            easyPrivacyEnabled = false,
            customRules = listOf("@@||doubleclick.net^"),
        )
        val compiled = FilterEngine.compile(easyList, emptyList(), cfg)
        assertNull(FilterEngine.match("https://ad.doubleclick.net/img.js", "news.com", compiled))
        assertEquals("||googlesyndication.com^", FilterEngine.match("https://pagead.googlesyndication.com/ad.js", "news.com", compiled))
    }
}
