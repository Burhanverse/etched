// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui

import androidx.compose.ui.graphics.Color
import com.etched.browser.coreui.theme.EtchedPalette
import com.etched.browser.coreui.theme.GLASS_GRAIN_AMOLED
import com.etched.browser.coreui.theme.GLASS_GRAIN_DARK
import com.etched.browser.coreui.theme.GLASS_GRAIN_LIGHT
import com.etched.browser.coreui.theme.GlassFilmGrainGenerator
import com.etched.browser.coreui.theme.SampleAccentSeed
import com.etched.browser.coreui.theme.shouldRenderBackdropGrain
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GlassFilmGrainTest {
    @Test
    fun tileIsSeamlessDeterministicMonochrome2pxAndZeroMean() {
        val size = GlassFilmGrainGenerator.TILE_SIZE
        val a = GlassFilmGrainGenerator.generateMonochromeTileArgb(size)
        val b = GlassFilmGrainGenerator.generateMonochromeTileArgb(size)
        assertEquals(size * size, a.size)
        assertArrayEquals(a, b)

        for (y in 0 until size step 2) {
            for (x in 0 until size step 2) {
                val p00 = a[y * size + x]
                assertEquals(p00, a[y * size + (x + 1)])
                assertEquals(p00, a[(y + 1) * size + x])
                assertEquals(p00, a[(y + 1) * size + (x + 1)])
            }
        }

        var sum = 0.0
        var absAlphaSum = 0.0
        var brightCount = 0
        var darkCount = 0
        for (px in a) {
            val alpha = (px ushr 24) and 0xFF
            val r = (px ushr 16) and 0xFF
            val g = (px ushr 8) and 0xFF
            val bl = px and 0xFF
            assertEquals(r, g)
            assertEquals(g, bl)
            assertTrue("Expected pure black or white grain speck, got $r", r == 0 || r == 255)
            val signed = if (r == 255) alpha / 255.0 else -alpha / 255.0
            sum += signed
            absAlphaSum += alpha / 255.0
            if (r == 255 && alpha > 0) brightCount++
            if (r == 0 && alpha > 0) darkCount++
        }
        val mean = sum / a.size
        val avgAbsAlpha = absAlphaSum / a.size
        assertTrue("Expected zero-mean high-pass grain, got $mean", kotlin.math.abs(mean) < 0.02)
        assertTrue("Expected non-crushed grain energy, got $avgAbsAlpha", avgAbsAlpha >= 0.22)
        assertTrue(brightCount > 1000 && darkCount > 1000)
    }

    @Test
    fun grainRendersOnlyOnActiveBlurredBackdropsNeverOnSurfacesOrFallbacks() {
        assertFalse(shouldRenderBackdropGrain(includeBackdropGrain = false, hasActiveBlur = true, grainAlpha = 0.07f))
        assertFalse(shouldRenderBackdropGrain(includeBackdropGrain = true, hasActiveBlur = false, grainAlpha = 0.07f))
        assertFalse(shouldRenderBackdropGrain(includeBackdropGrain = true, hasActiveBlur = true, grainAlpha = 0f))
        assertTrue(shouldRenderBackdropGrain(includeBackdropGrain = true, hasActiveBlur = true, grainAlpha = 0.05f))
    }

    @Test
    fun themeTokensExposeBackdropGrainStrengthsAndKeepAmoledCanvasBlack() {
        val light = EtchedPalette.sampleRolePalette(SampleAccentSeed.ROSE, dark = false).toEtchedColors()
        val dark = EtchedPalette.sampleRolePalette(SampleAccentSeed.ROSE, dark = true).toEtchedColors()
        val amoled = EtchedPalette.sampleRolePalette(SampleAccentSeed.ROSE, dark = true)
            .toAmoledBlack()
            .toEtchedColors(amoledBlack = true)

        assertEquals(0.05f, GLASS_GRAIN_LIGHT, 0.0001f)
        assertEquals(0.07f, GLASS_GRAIN_DARK, 0.0001f)
        assertEquals(0.05f, GLASS_GRAIN_AMOLED, 0.0001f)
        assertEquals(GLASS_GRAIN_LIGHT, light.glassGrainAlpha, 0.0001f)
        assertEquals(GLASS_GRAIN_DARK, dark.glassGrainAlpha, 0.0001f)
        assertEquals(GLASS_GRAIN_AMOLED, amoled.glassGrainAlpha, 0.0001f)
        assertEquals(Color(0xFF000000), amoled.canvas)
    }
}
