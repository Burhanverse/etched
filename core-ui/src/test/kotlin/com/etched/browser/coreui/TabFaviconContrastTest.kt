// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui

import com.etched.browser.coreui.screens.needsLightFaviconTile
import com.etched.browser.engineapi.FaviconContrastAnalyzer
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TabFaviconContrastTest {
    @Test
    fun transparentDarkIconGetsLightTileOnDarkSurface() {
        val githubLike = FaviconContrastAnalyzer.PixelStats(
            opaqueRatio = 0.48f,
            avgLuminance = 0.02f,
            avgChroma = 0.0f,
            hasTransparency = true,
        )
        assertTrue(needsLightFaviconTile(githubLike, tileBgLuminance = 0.06f))
    }

    @Test
    fun opaqueDarkIconGetsLightTileOnDarkSurface() {
        val darkIcon = FaviconContrastAnalyzer.PixelStats(
            opaqueRatio = 0.96f,
            avgLuminance = 0.03f,
            avgChroma = 0.01f,
            hasTransparency = false,
        )
        assertTrue(needsLightFaviconTile(darkIcon, tileBgLuminance = 0.05f))
    }

    @Test
    fun brightOrColorfulIconDoesNotGetLightTileOnDarkSurface() {
        val brightIcon = FaviconContrastAnalyzer.PixelStats(
            opaqueRatio = 0.55f,
            avgLuminance = 0.72f,
            avgChroma = 0.45f,
            hasTransparency = true,
        )
        assertFalse(needsLightFaviconTile(brightIcon, tileBgLuminance = 0.06f))
    }

    @Test
    fun darkIconDoesNotGetLightTileOnLightSurface() {
        val githubLike = FaviconContrastAnalyzer.PixelStats(
            opaqueRatio = 0.48f,
            avgLuminance = 0.02f,
            avgChroma = 0.0f,
            hasTransparency = true,
        )
        assertFalse(needsLightFaviconTile(githubLike, tileBgLuminance = 0.78f))
    }
}
