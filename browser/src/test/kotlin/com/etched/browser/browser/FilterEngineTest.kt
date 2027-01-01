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

    @Test
    fun parsesHostsWildcardDnsmasqAndPlainDomainRemoteLists() {
        val remoteHosts = listOf(
            "# StevenBlack style header",
            "127.0.0.1 localhost",
            "127.0.0.1 localhost.localdomain",
            "::1 localhost",
            "0.0.0.0 0.0.0.0",
            "0.0.0.0 ads.hosts.example tracking.hosts.example # inline comment",
            "127.0.0.1 pixel.hosts.example",
            "*.wildcard.example",
            "address=/dnsmasq.example/0.0.0.0",
            "plain.domain.example # trailing comment",
        )
        val cfg = FilterRuleConfig(easyListEnabled = false, easyPrivacyEnabled = false)
        val compiled = FilterEngine.compile(emptyList(), emptyList(), cfg, listOf(remoteHosts))

        assertEquals("||ads.hosts.example^", FilterEngine.match("https://sub.ads.hosts.example/a.js", "news.com", compiled))
        assertEquals("||tracking.hosts.example^", FilterEngine.match("https://tracking.hosts.example/p", "news.com", compiled))
        assertEquals("||pixel.hosts.example^", FilterEngine.match("https://pixel.hosts.example/px", "news.com", compiled))
        assertEquals("||wildcard.example^", FilterEngine.match("https://cdn.wildcard.example/x.js", "news.com", compiled))
        assertEquals("||dnsmasq.example^", FilterEngine.match("https://dnsmasq.example/ad", "news.com", compiled))
        assertEquals("||plain.domain.example^", FilterEngine.match("https://plain.domain.example/b", "news.com", compiled))
        assertNull(FilterEngine.match("https://localhost/test", "news.com", compiled))
        assertEquals(6, FilterEngine.countRules(remoteHosts.joinToString("\n")))
    }

    @Test
    fun masterOffSkipsAllFilterRulesAndCustomRulesToggleIsolatesCustomRules() {
        val easyList = listOf("||ads.example^")
        val easyPrivacy = listOf("||tracker.example^")
        val remote = listOf("||remote.example^")
        val custom = listOf("||custom.example^")

        val masterOff = FilterRuleConfig(
            masterEnabled = false,
            easyListEnabled = true,
            easyPrivacyEnabled = true,
            customRulesEnabled = true,
            customRules = custom,
        )
        val offCompiled = FilterEngine.compile(easyList, easyPrivacy, masterOff, listOf(remote))
        assertNull(FilterEngine.match("https://ads.example/a.js", "news.com", offCompiled))
        assertNull(FilterEngine.match("https://tracker.example/t.js", "news.com", offCompiled))
        assertNull(FilterEngine.match("https://remote.example/r.js", "news.com", offCompiled))
        assertNull(FilterEngine.match("https://custom.example/c.js", "news.com", offCompiled))

        val customPaused = FilterRuleConfig(
            masterEnabled = true,
            easyListEnabled = true,
            easyPrivacyEnabled = false,
            customRulesEnabled = false,
            customRules = custom,
        )
        val pausedCompiled = FilterEngine.compile(easyList, easyPrivacy, customPaused, emptyList())
        assertEquals("||ads.example^", FilterEngine.match("https://ads.example/a.js", "news.com", pausedCompiled))
        assertNull(FilterEngine.match("https://custom.example/c.js", "news.com", pausedCompiled))
    }

    @Test
    fun filterRuleConfigJsonRoundTripsMasterStateAndSnapshotAndLegacyDefaults() {
        val legacy = FilterRuleStore.decodeConfigJson(
            """{"easyListEnabled":true,"easyPrivacyEnabled":false,"cookieBannerMode":"accept"}""",
        )
        assertEquals(true, legacy.masterEnabled)
        assertEquals(true, legacy.customRulesEnabled)
        assertNull(legacy.savedSnapshot)
        assertEquals(false, legacy.easyPrivacyEnabled)

        val (offCfg, _) = legacy.copy(
            remoteLists = listOf(
                com.etched.browser.engineapi.RemoteFilterList(
                    id = "r1",
                    name = "R1",
                    url = "https://example.org/r1.txt",
                    enabled = true,
                ),
            ),
        ).toggleMaster(enabled = false, currentLinkCleaning = false, currentPopupBlocking = true)
        val roundTripped = FilterRuleStore.decodeConfigJson(FilterRuleStore.encodeConfigJson(offCfg))
        assertEquals(false, roundTripped.masterEnabled)
        assertEquals(false, roundTripped.customRulesEnabled)
        assertEquals(false, roundTripped.savedSnapshot?.linkCleaningEnabled)
        assertEquals(true, roundTripped.savedSnapshot?.popupBlockingEnabled)
        assertEquals(true, roundTripped.savedSnapshot?.easyListEnabled)
        assertEquals(false, roundTripped.savedSnapshot?.easyPrivacyEnabled)
        assertEquals(listOf("r1"), roundTripped.savedSnapshot?.enabledRemoteListIds)
    }

    @Test
    fun allowlistMatchesHostWithPortAndSubdomainsWithPort() {
        val easyList = listOf("||doubleclick.net^")
        val cfg = FilterRuleConfig(
            easyListEnabled = true,
            easyPrivacyEnabled = false,
            allowlistedSites = listOf("127.0.0.1:18080", "example.com"),
        )
        val compiled = FilterEngine.compile(easyList, emptyList(), cfg)
        assertNull(FilterEngine.match("https://ad.doubleclick.net/a.js", "127.0.0.1:18080", compiled))
        assertNotNull(FilterEngine.match("https://ad.doubleclick.net/a.js", "127.0.0.1:9999", compiled))
        assertNull(FilterEngine.match("https://ad.doubleclick.net/a.js", "sub.example.com:8443", compiled))
    }

    @Test
    fun allowlistIsScopedPerProfilePreservesLegacyDefaultAndIsolatesPrivate() {
        val base = FilterRuleConfig(
            easyListEnabled = true,
            easyPrivacyEnabled = false,
            allowlistedSites = listOf("legacy.example"),
            customRules = listOf("@@||global-allow.example^"),
        )
        val updated = base
            .toggleAllowlistedSite("work", "work-only.example")
            .toggleAllowlistedSite("default", "default-new.example")
        val compiled = FilterEngine.compile(listOf("||doubleclick.net^"), emptyList(), updated)

        // Legacy default sites preserved alongside new default toggle.
        assertEquals(true, FilterEngine.isAllowlistedForProfile("legacy.example", compiled, "default", false))
        assertEquals(true, FilterEngine.isAllowlistedForProfile("default-new.example", compiled, "default", false))
        assertEquals(false, FilterEngine.isAllowlistedForProfile("work-only.example", compiled, "default", false))

        // Secondary profile isolated from default and vice versa.
        assertEquals(true, FilterEngine.isAllowlistedForProfile("work-only.example", compiled, "work", false))
        assertEquals(false, FilterEngine.isAllowlistedForProfile("legacy.example", compiled, "work", false))

        // Private tabs ignore profile/default paused sites, honor global rule exceptions and in-memory private list.
        assertEquals(false, FilterEngine.isAllowlistedForProfile("legacy.example", compiled, "default", true))
        assertEquals(false, FilterEngine.isAllowlistedForProfile("work-only.example", compiled, "work", true))
        assertEquals(true, FilterEngine.isAllowlistedForProfile("global-allow.example", compiled, "work", true))
        assertEquals(
            true,
            FilterEngine.isAllowlistedForProfile("priv.example", compiled, "default", true, setOf("priv.example")),
        )

        // Removing a profile clears only that profile's allowlist.
        val cleaned = updated.withoutProfileAllowlist("work")
        assertEquals(listOf("legacy.example", "default-new.example"), cleaned.allowlistedSitesFor("default"))
        assertEquals(emptyList<String>(), cleaned.allowlistedSitesFor("work"))
    }
}
