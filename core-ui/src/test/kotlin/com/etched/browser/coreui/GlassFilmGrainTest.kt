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
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GlassFilmGrainTest {
    @Test
    fun tileIsSeamlessDeterministicMonochromeAndZeroMean() {
        val a = GlassFilmGrainGenerator.generateMonochromeTileArgb()
        val b = GlassFilmGrainGenerator.generateMonochromeTileArgb()
        assertEquals(GlassFilmGrainGenerator.TILE_SIZE * GlassFilmGrainGenerator.TILE_SIZE, a.size)
        assertArrayEquals(a, b)

        var sum = 0.0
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
            if (r == 255 && alpha > 0) brightCount++
            if (r == 0 && alpha > 0) darkCount++
        }
        val mean = sum / a.size
        assertTrue("Expected zero-mean high-pass grain, got $mean", kotlin.math.abs(mean) < 0.02)
        assertTrue(brightCount > 1000 && darkCount > 1000)
    }

    @Test
    fun themeTokensExposeGrainStrengthsAndKeepAmoledCanvasBlack() {
        val light = EtchedPalette.sampleRolePalette(SampleAccentSeed.ROSE, dark = false).toEtchedColors()
        val dark = EtchedPalette.sampleRolePalette(SampleAccentSeed.ROSE, dark = true).toEtchedColors()
        val amoled = EtchedPalette.sampleRolePalette(SampleAccentSeed.ROSE, dark = true)
            .toAmoledBlack()
            .toEtchedColors(amoledBlack = true)

        assertEquals(GLASS_GRAIN_LIGHT, light.glassGrainAlpha, 0.0001f)
        assertEquals(GLASS_GRAIN_DARK, dark.glassGrainAlpha, 0.0001f)
        assertEquals(GLASS_GRAIN_AMOLED, amoled.glassGrainAlpha, 0.0001f)
        assertEquals(Color(0xFF000000), amoled.canvas)
    }
}
