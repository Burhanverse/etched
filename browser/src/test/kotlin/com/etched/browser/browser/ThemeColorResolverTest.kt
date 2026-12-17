// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import com.etched.browser.engineapi.DomThemeReport
import com.etched.browser.engineapi.SeedCandidate
import com.etched.browser.engineapi.TabThemeSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ThemeColorResolverTest {

    private fun argb(rgb: Int): Int = (0xFF shl 24) or rgb

    @Test
    fun hostLruCacheEvictsOldestAndExpiresByMaxAge() {
        var now = 1_000L
        val cache = HostThemeColorCache(
            storage = InMemoryHostThemeStorage(),
            maxEntries = 2,
            maxAgeMs = 5_000L,
            clockMs = { now },
        )
        cache.put("www.alpha.com", argb(0x112233), argb(0x1DB954))
        cache.put("beta.com", argb(0x223344), argb(0xFF5722))
        assertNotNull(cache.get("alpha.com")) // touch alpha -> beta is LRU
        cache.put("gamma.com", argb(0x334455), null)

        assertEquals(2, cache.size())
        assertNull(cache.get("beta.com"))
        assertNotNull(cache.get("alpha.com"))

        now += 6_000L
        assertNull(cache.get("alpha.com"))
    }

    @Test
    fun resolverProvidesImmediateToggleOnOffAndCachedRepeatVisit() {
        var now = 10_000L
        val cache = HostThemeColorCache(InMemoryHostThemeStorage(), clockMs = { now })
        val resolver = ThemeColorResolver(cache)
        resolver.setFeatureToggles(statusBarFollowsPage = true, matchActiveTabColors = true)

        val tab1 = "tab-1"
        resolver.onNavigationStarted(tab1, "https://example.org/", isPrivate = false)
        resolver.onDomThemeExtracted(
            tab1,
            isPrivate = false,
            report = DomThemeReport(
                url = "https://example.org/",
                metaThemeColor = argb(0x0D6EFD),
                hasMetaThemeTag = true,
                headerBgColor = argb(0x0D6EFD),
                rootBgColor = argb(0xFFFFFF),
                reason = "initial",
            ),
        )
        resolver.onLoadFinished(tab1, "https://example.org/", success = true, isPrivate = false)

        val settled = resolver.snapshotForTab(tab1)!!
        assertEquals(argb(0x0D6EFD), settled.statusBarColor)
        assertEquals(argb(0x0D6EFD), settled.accentSeed)

        // Toggle OFF restores null immediately, toggle ON restores from retained state without navigation
        resolver.setFeatureToggles(statusBarFollowsPage = false, matchActiveTabColors = false)
        val off = resolver.snapshotForTab(tab1)!!
        assertNull(off.statusBarColor)
        assertNull(off.accentSeed)

        resolver.setFeatureToggles(statusBarFollowsPage = true, matchActiveTabColors = true)
        val backOn = resolver.snapshotForTab(tab1)!!
        assertEquals(argb(0x0D6EFD), backOn.statusBarColor)
        assertEquals(argb(0x0D6EFD), backOn.accentSeed)

        // Repeat visit in another tab gets cached host color right at onNavigationStarted
        val tab2 = "tab-2"
        resolver.onNavigationStarted(tab2, "https://www.example.org/docs", isPrivate = false)
        val instant = resolver.snapshotForTab(tab2)!!
        assertEquals(argb(0x0D6EFD), instant.statusBarColor)
        assertEquals("HOST_CACHE", instant.statusBarSource)
    }

    @Test
    fun metaRemovalAndSpaRouteFallBackCleanlyToRenderedHeader() {
        val cache = HostThemeColorCache(InMemoryHostThemeStorage())
        val resolver = ThemeColorResolver(cache)
        val tabId = "tab-spa"

        resolver.onNavigationStarted(tabId, "https://spa.test/home", isPrivate = false)
        resolver.onDomThemeExtracted(
            tabId,
            isPrivate = false,
            report = DomThemeReport(
                url = "https://spa.test/home",
                metaThemeColor = argb(0xE91E63),
                hasMetaThemeTag = true,
                headerBgColor = argb(0x212121),
                rootBgColor = argb(0xFFFFFF),
                reason = "initial",
            ),
        )
        assertEquals(argb(0xE91E63), resolver.snapshotForTab(tabId)!!.statusBarColor)

        // Script removes meta theme-color on SPA route change
        resolver.onNavigationCommitted(tabId, "https://spa.test/article", isPrivate = false)
        resolver.onDomThemeExtracted(
            tabId,
            isPrivate = false,
            report = DomThemeReport(
                url = "https://spa.test/article",
                metaThemeColor = null,
                hasMetaThemeTag = false,
                headerBgColor = argb(0x212121),
                rootBgColor = argb(0xFFFFFF),
                reason = "meta_mutation",
            ),
        )
        resolver.onFaviconCandidates(
            tabId,
            isPrivate = false,
            candidates = listOf(SeedCandidate(argb(0x1DB954), TabThemeSource.FAVICON)),
        )
        resolver.onLoadFinished(tabId, "https://spa.test/article", success = true, isPrivate = false)

        val resolved = resolver.snapshotForTab(tabId)!!
        assertEquals(argb(0x212121), resolved.statusBarColor)
        // Neutral chrome (header #212121) is a higher trust level than the
        // favicon: the accent tints from the chrome hue instead of
        // promoting the saturated favicon green.
        assertNotEquals(argb(0x1DB954), resolved.accentSeed)
        assertEquals("CHROME", resolved.accentSource)
        assertNotNull(resolved.accentSeed)
    }

    @Test
    fun privateTabsStayInMemoryAndClearImmediatelyOnClose() {
        val cache = HostThemeColorCache(InMemoryHostThemeStorage())
        val resolver = ThemeColorResolver(cache)
        val pTab = "priv-1"

        resolver.onNavigationStarted(pTab, "https://secret.site/", isPrivate = true)
        resolver.onDomThemeExtracted(
            pTab,
            isPrivate = true,
            report = DomThemeReport(
                url = "https://secret.site/",
                metaThemeColor = argb(0x6200EE),
                hasMetaThemeTag = true,
                headerBgColor = argb(0x6200EE),
                rootBgColor = argb(0x121212),
                reason = "initial",
            ),
        )
        resolver.onLoadFinished(pTab, "https://secret.site/", success = true, isPrivate = true)

        assertEquals(0, cache.size())
        assertEquals(argb(0x6200EE), resolver.snapshotForTab(pTab)!!.statusBarColor)

        resolver.onTabClosed(pTab)
        assertNull(resolver.snapshotForTab(pTab))
    }

    @Test
    fun neutralGitHubLikePageKeepsTintedAccentAfterLoadFinishes() {
        val cache = HostThemeColorCache(InMemoryHostThemeStorage())
        val resolver = ThemeColorResolver(cache)
        val tabId = "tab-github"
        resolver.onNavigationStarted(tabId, "https://github.com/", isPrivate = false)
        resolver.onDomThemeExtracted(
            tabId,
            isPrivate = false,
            report = DomThemeReport(
                url = "https://github.com/",
                metaThemeColor = argb(0x1F2328),
                hasMetaThemeTag = true,
                headerBgColor = argb(0x010409),
                rootBgColor = argb(0x0D1117),
                reason = "initial",
            ),
        )
        resolver.onRenderedTopStripSampled(tabId, "https://github.com/", isPrivate = false, argb(0x010409))
        resolver.onRenderedTopStripSampled(tabId, "https://github.com/", isPrivate = false, argb(0x010409))
        resolver.onLoadFinished(tabId, "https://github.com/", success = true, isPrivate = false)

        val resolved = resolver.snapshotForTab(tabId)!!
        // Seam rule: rendered near-black header owns the status bar.
        assertEquals(argb(0x010409), resolved.statusBarColor)
        assertEquals("TOP_STRIP_SEAM_OVERRIDE", resolved.statusBarSource)
        // Accent: neutral site still yields a tinted (non-null) seed after load.
        assertNotNull(resolved.accentSeed)
    }

    @Test
    fun validAccentIsNeverDowngradedByLaterNeutralOrLoadingEvents() {
        val cache = HostThemeColorCache(InMemoryHostThemeStorage())
        val resolver = ThemeColorResolver(cache)
        val tabId = "tab-sticky"
        resolver.onNavigationStarted(tabId, "https://example.org/", isPrivate = false)
        resolver.onFaviconCandidates(
            tabId,
            isPrivate = false,
            candidates = listOf(SeedCandidate(argb(0x1DB954), TabThemeSource.FAVICON)),
        )
        // Favicon-only: confidence is below the accept floor, so the seed
        // is a capped-chroma tint of the favicon hue, never the raw color.
        val faviconTint = resolver.snapshotForTab(tabId)!!.accentSeed
        assertNotNull(faviconTint)
        assertNotEquals(argb(0x1DB954), faviconTint)

        // Load finishes with no further signals: seed must stick.
        resolver.onLoadFinished(tabId, "https://example.org/", success = true, isPrivate = false)
        assertEquals(faviconTint, resolver.snapshotForTab(tabId)!!.accentSeed)

        // A later neutral DOM probe is a higher trust level (chrome) than
        // the favicon, so it corrects the seed to a chrome tint; after
        // that, same-level neutral/loading events never downgrade it.
        resolver.onDomThemeExtracted(
            tabId,
            isPrivate = false,
            report = DomThemeReport(
                url = "https://example.org/",
                metaThemeColor = null,
                hasMetaThemeTag = false,
                headerBgColor = argb(0x212121),
                rootBgColor = argb(0xFFFFFF),
                reason = "eta",
            ),
        )
        val chromeTinted = resolver.snapshotForTab(tabId)!!
        assertEquals("CHROME", chromeTinted.accentSource)
        assertNotEquals(faviconTint, chromeTinted.accentSeed)
        resolver.onLoadFinished(tabId, "https://example.org/", success = true, isPrivate = false)
        assertEquals(chromeTinted.accentSeed, resolver.snapshotForTab(tabId)!!.accentSeed)
    }

    @Test
    fun pdfAndAboutPagesClearPreviousColors() {
        val cache = HostThemeColorCache(InMemoryHostThemeStorage())
        val resolver = ThemeColorResolver(cache)
        val tabId = "tab-doc"

        resolver.onNavigationStarted(tabId, "https://example.com/", isPrivate = false)
        resolver.onDomThemeExtracted(
            tabId,
            isPrivate = false,
            report = DomThemeReport(
                url = "https://example.com/",
                metaThemeColor = argb(0xFF0000),
                hasMetaThemeTag = true,
                headerBgColor = null,
                rootBgColor = null,
            ),
        )
        assertEquals(argb(0xFF0000), resolver.snapshotForTab(tabId)!!.statusBarColor)

        resolver.onNavigationStarted(tabId, "https://example.com/manual.pdf?download=0", isPrivate = false)
        assertNull(resolver.snapshotForTab(tabId)!!.statusBarColor)
        assertNull(resolver.snapshotForTab(tabId)!!.accentSeed)

        resolver.onNavigationStarted(tabId, "about:blank", isPrivate = false)
        assertNull(resolver.snapshotForTab(tabId)!!.statusBarColor)
        assertNull(resolver.snapshotForTab(tabId)!!.accentSeed)
    }
}
