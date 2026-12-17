// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.engineapi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeColorModelTest {

    private fun argb(rgb: Int): Int = (0xFF shl 24) or rgb

    @Test
    fun seamAvoidanceOverridesStaleMetaWhenSolidHeaderDiffers() {
        val redMeta = argb(0xCC0000)
        val darkSlateHeader = argb(0x161B22)
        val out = StatusBarColorDecision.resolve(
            StatusBarColorDecision.Inputs(
                metaThemeColor = redMeta,
                renderedTopStrip = darkSlateHeader,
                renderedTopStripStableCount = 2,
                isLoading = false,
            ),
        )
        assertEquals(darkSlateHeader, out.colorArgb)
        assertEquals("TOP_STRIP_SEAM_OVERRIDE", out.sourceLabel)
    }

    @Test
    fun explicitMetaWinsWhenRenderedTopStripMatchesOrIsGradient() {
        val brandBlue = argb(0x1A73E8)
        val slightlyShadedBlue = argb(0x1B74E4)
        val matchingOut = StatusBarColorDecision.resolve(
            StatusBarColorDecision.Inputs(
                metaThemeColor = brandBlue,
                renderedTopStrip = slightlyShadedBlue,
                renderedTopStripStableCount = 2,
                isLoading = false,
            ),
        )
        assertEquals(brandBlue, matchingOut.colorArgb)
        assertEquals("META", matchingOut.sourceLabel)

        val gradientOut = StatusBarColorDecision.resolve(
            StatusBarColorDecision.Inputs(
                metaThemeColor = brandBlue,
                renderedTopStrip = null,
                isLoading = false,
            ),
        )
        assertEquals(brandBlue, gradientOut.colorArgb)
        assertEquals("META", gradientOut.sourceLabel)
    }

    @Test
    fun transientLoadingWhiteAndBlackRequireTwoStableSamples() {
        val flashWhite = argb(0xFFFFFF)
        val rejected = StatusBarColorDecision.resolve(
            StatusBarColorDecision.Inputs(
                renderedTopStrip = flashWhite,
                renderedTopStripStableCount = 1,
                domRootBg = argb(0x202124),
                isLoading = true,
            ),
        )
        assertEquals(argb(0x202124), rejected.colorArgb)
        assertEquals("DOM_ROOT_BG", rejected.sourceLabel)

        val accepted = StatusBarColorDecision.resolve(
            StatusBarColorDecision.Inputs(
                renderedTopStrip = flashWhite,
                renderedTopStripStableCount = 2,
                domRootBg = argb(0x202124),
                isLoading = true,
            ),
        )
        assertEquals(flashWhite, accepted.colorArgb)
        assertEquals("TOP_STRIP", accepted.sourceLabel)
    }

    @Test
    fun hctSeedScorerPrefersBrandColorOverNeutralsAndResistsSmallJitter() {
        assertFalse(ThemeSeedScorer.isBrandLikeSeed(argb(0xFFFFFF)))
        assertFalse(ThemeSeedScorer.isBrandLikeSeed(argb(0x121212)))
        assertFalse(ThemeSeedScorer.isBrandLikeSeed(argb(0x888C91)))
        assertFalse(ThemeSeedScorer.isBrandLikeSeed(argb(0x24292F)))
        assertTrue(ThemeSeedScorer.isBrandLikeSeed(argb(0x1DB954)))

        val picked = ThemeSeedScorer.pickBestSeed(
            listOf(
                SeedCandidate(argb(0x888C91), TabThemeSource.META, weight = 2.0),
                SeedCandidate(argb(0x1DB954), TabThemeSource.FAVICON, weight = 1.0),
            ),
        )
        assertNotNull(picked)
        assertEquals(argb(0x1DB954), picked!!.argb)

        val tinyShift = argb(0x1EBC57)
        assertFalse(
            ThemeSeedScorer.shouldSwitchSeed(
                currentArgb = argb(0x1DB954),
                currentSource = TabThemeSource.FAVICON,
                incomingArgb = tinyShift,
                incomingSource = TabThemeSource.FAVICON,
                isLoading = true,
            ),
        )
        assertTrue(
            ThemeSeedScorer.shouldSwitchSeed(
                currentArgb = argb(0x1DB954),
                currentSource = TabThemeSource.FAVICON,
                incomingArgb = argb(0xFF5722),
                incomingSource = TabThemeSource.META,
                isLoading = true,
            ),
        )
    }

    @Test
    fun seamOverrideFiresForNearBlackGitHubDarkPair() {
        // GitHub dark: meta #1f2328 vs rendered header #010409 (ΔE ~12.6).
        val out = StatusBarColorDecision.resolve(
            StatusBarColorDecision.Inputs(
                metaThemeColor = argb(0x1F2328),
                renderedTopStrip = argb(0x010409),
                renderedTopStripStableCount = 2,
                isLoading = false,
            ),
        )
        assertEquals(argb(0x010409), out.colorArgb)
        assertEquals("TOP_STRIP_SEAM_OVERRIDE", out.sourceLabel)
    }

    @Test
    fun tintedSeedKeepsPageHueAtLowChroma() {
        val githubMeta = argb(0x1F2328)
        val tinted = ThemeSeedScorer.tintedSeedFromPageColor(githubMeta)
        assertNotNull(tinted)
        val (hue, saturation) = ThemeSeedScorer.rgbToHsl(tinted!!)
        assertTrue("hue $hue should stay blue-gray", hue in 190f..240f)
        assertTrue("saturation $saturation should be boosted but low", saturation in 0.25f..0.50f)
        assertTrue(ThemeSeedScorer.isBrandLikeSeed(tinted))

        // Achromatic sources yield a muted seed, never null when usable.
        val gray = ThemeSeedScorer.tintedSeedFromPageColor(argb(0xFFFFFF))
        assertNotNull(gray)
        assertNull(ThemeSeedScorer.tintedSeedFromPageColor(0x80202124.toInt()))
    }

    @Test
    fun specialInternalAndPdfPagesAlwaysResetStatusBarColor() {
        val out = StatusBarColorDecision.resolve(
            StatusBarColorDecision.Inputs(
                metaThemeColor = argb(0xFF0000),
                renderedTopStrip = argb(0xFF0000),
                renderedTopStripStableCount = 2,
                isInternalOrSpecialPage = true,
            ),
        )
        assertNull(out.colorArgb)
        assertEquals("DEFAULT_INTERNAL", out.sourceLabel)
    }
}
