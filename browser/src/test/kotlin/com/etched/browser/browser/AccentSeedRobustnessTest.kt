// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import com.etched.browser.engineapi.ColorPerception
import com.etched.browser.engineapi.DomThemeReport
import com.etched.browser.engineapi.SeedCandidate
import com.etched.browser.engineapi.TabThemeSource
import com.etched.browser.engineapi.ThemeSeedScorer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Synthetic versions of the "neutral chrome, colorful content" class:
 * saturated badges/graphs/buttons/images must never become the accent.
 */
class AccentSeedRobustnessTest {

    private fun argb(rgb: Int): Int = (0xFF shl 24) or rgb

    private fun resolver() = ThemeColorResolver(HostThemeColorCache(InMemoryHostThemeStorage()))

    private fun hueOf(argb: Int): Float = ColorPerception.toHct(argb).hue

    private fun dom(
        url: String,
        meta: Int? = null,
        hasMeta: Boolean = false,
        header: Int? = null,
        root: Int? = null,
        chromaticHeader: Int? = null,
        prefersDark: Boolean = false,
    ) = DomThemeReport(
        url = url,
        metaThemeColor = meta,
        hasMetaThemeTag = hasMeta,
        headerBgColor = header,
        rootBgColor = root,
        chromaticHeaderColor = chromaticHeader,
        prefersDark = prefersDark,
        reason = "test",
    )

    @Test
    fun gitHubDarkStaysNeutralTintDespiteGreenContentAndFavicon() {
        val resolver = resolver()
        val tab = "tab-gh-dark"
        resolver.onNavigationStarted(tab, "https://github.com/Burhanverse", isPrivate = false)
        resolver.onDomThemeExtracted(
            tab, isPrivate = false,
            dom(
                url = "https://github.com/Burhanverse",
                meta = argb(0x010409), hasMeta = true,
                header = argb(0x010409), root = argb(0x0D1117),
                chromaticHeader = argb(0x1A7F37), // scrolled-to graph/badges at viewport top
                prefersDark = true,
            ),
        )
        resolver.onRenderedTopStripSampled(tab, "https://github.com/Burhanverse", false, argb(0x1A7F37))
        resolver.onFaviconCandidates(
            tab, isPrivate = false,
            candidates = listOf(SeedCandidate(argb(0x1A7F37), TabThemeSource.FAVICON, weight = 0.8)),
        )
        val resolved = resolver.snapshotForTab(tab)!!
        assertNotNull(resolved.accentSeed)
        val hue = hueOf(resolved.accentSeed!!)
        assertTrue("hue $hue must stay blue-gray, not green", hue in 240f..320f)
        assertEquals("META", resolved.accentSource)
        assertTrue(resolved.accentConfidence >= 0.8f)
    }

    @Test
    fun gitHubLightStaysNeutralTintDespiteGreenFavicon() {
        val resolver = resolver()
        val tab = "tab-gh-light"
        resolver.onNavigationStarted(tab, "https://github.com/", isPrivate = false)
        resolver.onDomThemeExtracted(
            tab, isPrivate = false,
            dom(
                url = "https://github.com/",
                meta = argb(0xFFFFFF), hasMeta = true,
                header = argb(0xFFFFFF), root = argb(0xFFFFFF),
                chromaticHeader = argb(0x1A7F37),
                prefersDark = false,
            ),
        )
        resolver.onFaviconCandidates(
            tab, isPrivate = false,
            candidates = listOf(SeedCandidate(argb(0x1A7F37), TabThemeSource.FAVICON, weight = 1.0)),
        )
        val resolved = resolver.snapshotForTab(tab)!!
        assertNotNull(resolved.accentSeed)
        val hue = hueOf(resolved.accentSeed!!)
        assertTrue("hue $hue must not be green", hue !in 110f..170f)
        assertEquals("META", resolved.accentSource)
    }

    @Test
    fun coloredMastheadWinsAsChrome() {
        val resolver = resolver()
        val tab = "tab-news"
        resolver.onNavigationStarted(tab, "https://news.example/", isPrivate = false)
        resolver.onDomThemeExtracted(
            tab, isPrivate = false,
            dom(url = "https://news.example/", header = argb(0xCC0000), root = argb(0xFFFFFF)),
        )
        val resolved = resolver.snapshotForTab(tab)!!
        assertEquals("CHROME", resolved.accentSource)
        assertNotNull(resolved.accentSeed)
        val hue = hueOf(resolved.accentSeed!!)
        assertTrue("hue $hue must be red-family", hue in 15f..55f)
    }

    @Test
    fun themeColorBeatsColorfulContent() {
        val resolver = resolver()
        val tab = "tab-brand"
        resolver.onNavigationStarted(tab, "https://brand.example/", isPrivate = false)
        resolver.onDomThemeExtracted(
            tab, isPrivate = false,
            dom(
                url = "https://brand.example/",
                meta = argb(0x1A73E8), hasMeta = true,
                header = argb(0x0F9D58), root = argb(0xFFFFFF),
            ),
        )
        resolver.onFaviconCandidates(
            tab, isPrivate = false,
            candidates = listOf(SeedCandidate(argb(0x0F9D58), TabThemeSource.FAVICON, weight = 1.0)),
        )
        val resolved = resolver.snapshotForTab(tab)!!
        assertEquals("META", resolved.accentSource)
        val hue = hueOf(resolved.accentSeed!!)
        assertTrue("hue $hue must stay blue", hue in 240f..310f)
    }

    @Test
    fun neutralHeaderIgnoresHeroImageFavicon() {
        val resolver = resolver()
        val tab = "tab-hero"
        resolver.onNavigationStarted(tab, "https://shop.example/", isPrivate = false)
        resolver.onDomThemeExtracted(
            tab, isPrivate = false,
            dom(url = "https://shop.example/", header = argb(0x111827), root = argb(0xFFFFFF)),
        )
        resolver.onFaviconCandidates(
            tab, isPrivate = false,
            candidates = listOf(SeedCandidate(argb(0xFF5722), TabThemeSource.FAVICON, weight = 0.9)),
        )
        val resolved = resolver.snapshotForTab(tab)!!
        assertEquals("CHROME", resolved.accentSource)
        val hue = hueOf(resolved.accentSeed!!)
        assertTrue("hue $hue must not be orange content", hue !in 10f..45f)
    }

    @Test
    fun brandSitesKeepTheirIdentity() {
        // YouTube-like red meta.
        val yt = resolver()
        yt.onNavigationStarted("t", "https://m.youtube.com/", isPrivate = false)
        yt.onDomThemeExtracted(
            "t", isPrivate = false,
            dom(url = "https://m.youtube.com/", meta = argb(0xFF0000), hasMeta = true,
                header = argb(0x0F0F0F), root = argb(0x0F0F0F)),
        )
        assertEquals("META", yt.snapshotForTab("t")!!.accentSource)

        // Spotify-like green header, no meta: chrome brand is allowed.
        val sp = resolver()
        sp.onNavigationStarted("t", "https://open.spotify.example/", isPrivate = false)
        sp.onDomThemeExtracted(
            "t", isPrivate = false,
            dom(url = "https://open.spotify.example/", header = argb(0x1DB954), root = argb(0x121212)),
        )
        val spResolved = sp.snapshotForTab("t")!!
        assertEquals("CHROME", spResolved.accentSource)
        assertNotNull(spResolved.accentSeed)
    }

    @Test
    fun schemeSwitchReResolvesOnceThenSticks() {
        val resolver = resolver()
        val tab = "tab-scheme"
        resolver.onNavigationStarted(tab, "https://github.com/", isPrivate = false)
        resolver.onDomThemeExtracted(
            tab, isPrivate = false,
            dom(url = "https://github.com/", meta = argb(0x010409), hasMeta = true,
                header = argb(0x010409), root = argb(0x0D1117), prefersDark = true),
        )
        val darkSeed = resolver.snapshotForTab(tab)!!.accentSeed
        assertNotNull(darkSeed)

        // Scheme flip: light meta/header arrive in the same generation.
        resolver.onDomThemeExtracted(
            tab, isPrivate = false,
            dom(url = "https://github.com/", meta = argb(0xFFFFFF), hasMeta = true,
                header = argb(0xFFFFFF), root = argb(0xFFFFFF), prefersDark = false),
        )
        val light = resolver.snapshotForTab(tab)!!
        assertEquals("META", light.accentSource)
        assertNotNull(light.accentSeed)
        assertTrue(hueOf(light.accentSeed!!) !in 110f..170f)

        // Sticky afterwards: identical report changes nothing.
        resolver.onDomThemeExtracted(
            tab, isPrivate = false,
            dom(url = "https://github.com/", meta = argb(0xFFFFFF), hasMeta = true,
                header = argb(0xFFFFFF), root = argb(0xFFFFFF), prefersDark = false),
        )
        assertEquals(light.accentSeed, resolver.snapshotForTab(tab)!!.accentSeed)
    }

    @Test
    fun confidenceReflectsTrustLevel() {
        val resolver = resolver()
        resolver.onNavigationStarted("a", "https://a.example/", isPrivate = false)
        resolver.onDomThemeExtracted(
            "a", isPrivate = false,
            dom(url = "https://a.example/", meta = argb(0x1A73E8), hasMeta = true),
        )
        assertEquals(0.95f, resolver.snapshotForTab("a")!!.accentConfidence, 0.001f)

        resolver.onNavigationStarted("b", "https://b.example/", isPrivate = false)
        resolver.onFaviconCandidates(
            "b", isPrivate = false,
            candidates = listOf(SeedCandidate(argb(0x1DB954), TabThemeSource.FAVICON, weight = 1.0)),
        )
        assertEquals(0.5f, resolver.snapshotForTab("b")!!.accentConfidence, 0.001f)
        assertTrue(ThemeSeedScorer.MIN_ACCEPT_CONFIDENCE > 0.5f)
    }

    @Test
    fun scorerTrustBeatsChromaAndAreaBeatsSaturationWithinLevel() {
        // Chrome trust beats a maximally saturated favicon.
        val trusted = ThemeSeedScorer.pickBestSeed(
            listOf(
                SeedCandidate(argb(0x1DB954), TabThemeSource.FAVICON, weight = 1.0),
                SeedCandidate(argb(0x1A73E8), TabThemeSource.CHROME, weight = 0.1),
            ),
        )
        assertEquals(argb(0x1A73E8), trusted!!.argb)

        // Within favicon level, dominant area beats tiny saturated detail.
        val byArea = ThemeSeedScorer.pickBestSeed(
            listOf(
                SeedCandidate(argb(0x1DB954), TabThemeSource.FAVICON, weight = 0.05),
                SeedCandidate(argb(0xB26A00), TabThemeSource.FAVICON, weight = 0.8),
            ),
        )
        assertEquals(argb(0xB26A00), byArea!!.argb)
    }

    @Test
    fun neutralChromeTintCapsChromaAndKeepsHue() {
        val tinted = ThemeSeedScorer.neutralTintSeedFromChrome(argb(0x010409))!!
        val hct = ColorPerception.toHct(tinted)
        assertTrue("chroma ${hct.chroma} must stay capped", hct.chroma < 45f)
        assertFalse("hue ${hct.hue} must not be green", hct.hue in 110f..170f)
        assertTrue(ThemeSeedScorer.isBrandLikeSeed(tinted))

        val lightTinted = ThemeSeedScorer.neutralTintSeedFromChrome(argb(0xFFFFFF))!!
        assertFalse(ColorPerception.toHct(lightTinted).hue in 110f..170f)
        assertNotEquals(argb(0x1A7F37), lightTinted)
    }
}
