// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui

import com.etched.browser.coreui.theme.SnapshotBlurCache
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SnapshotBlurCacheTest {

    @Test
    fun `downscaled dimensions stay bounded to maxDim while preserving aspect ratio`() {
        val (w1, h1) = SnapshotBlurCache.computeDownscaledDimensions(1080, 2400)
        assertEquals(480, h1)
        assertEquals(216, w1)

        val (w2, h2) = SnapshotBlurCache.computeDownscaledDimensions(120, 240)
        assertEquals(120, w2)
        assertEquals(240, h2)

        val (w3, h3) = SnapshotBlurCache.computeDownscaledDimensions(0, -10)
        assertEquals(1, w3)
        assertEquals(1, h3)
    }

    @Test
    fun `fallback blur radius scales with dimensions and rounded 3-pass avoids dark bias`() {
        assertTrue(SnapshotBlurCache.computeFallbackBlurRadius(480, 1000) > SnapshotBlurCache.computeFallbackBlurRadius(160, 320))

        val w = 16
        val h = 16
        val pixels = IntArray(w * h) { 0xFF141418.toInt() }
        SnapshotBlurCache.blurArgbPixels3Pass(pixels, w, h, radius = 3)
        val centerR = (pixels[8 * w + 8] ushr 16) and 0xFF
        assertTrue("Expected zero dark-bias drift on uniform dark surface, got $centerR", centerR in 0x13..0x15)
    }

    @Test
    fun `3-pass box blur smooths sharp impulse without overflow`() {
        val w = 16
        val h = 16
        val pixels = IntArray(w * h) { 0xFF102030.toInt() }
        pixels[8 * w + 8] = 0xFFFFFFFF.toInt()

        SnapshotBlurCache.blurArgbPixels3Pass(pixels, w, h, radius = 3)

        val centerAlpha = (pixels[8 * w + 8] ushr 24) and 0xFF
        val centerRed = (pixels[8 * w + 8] ushr 16) and 0xFF
        val neighborRed = (pixels[8 * w + 9] ushr 16) and 0xFF
        assertEquals(255, centerAlpha)
        assertTrue(centerRed in 17..254)
        assertTrue(neighborRed >= 16)
    }
}
