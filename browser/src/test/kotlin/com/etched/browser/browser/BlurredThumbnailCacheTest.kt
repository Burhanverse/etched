// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class BlurredThumbnailCacheTest {

    @Test
    fun stackBoxBlurReducesHighFrequencyVarianceAndForcesOpaqueAlpha() {
        val w = 48
        val h = 48
        val pixels = IntArray(w * h)
        // High-frequency checkerboard with semi-transparent input alpha
        for (y in 0 until h) {
            for (x in 0 until w) {
                val c = if ((x + y) % 2 == 0) 240 else 20
                pixels[y * w + x] = (128 shl 24) or (c shl 16) or (c shl 8) or c
            }
        }
        val beforeDiff = horizontalGradientSum(pixels, w, h)
        BlurredThumbnailCache.blurPixels(pixels, w, h, radius = 4)
        val afterDiff = horizontalGradientSum(pixels, w, h)

        assertTrue("expected blur to smooth variance: before=$beforeDiff after=$afterDiff", afterDiff < beforeDiff * 0.25)
        for (p in pixels) {
            assertEquals(255, (p ushr 24) and 0xFF)
        }
    }

    private fun horizontalGradientSum(pixels: IntArray, w: Int, h: Int): Long {
        var sum = 0L
        for (y in 0 until h) {
            for (x in 1 until w) {
                val r1 = (pixels[y * w + x] ushr 16) and 0xFF
                val r0 = (pixels[y * w + x - 1] ushr 16) and 0xFF
                sum += abs(r1 - r0)
            }
        }
        return sum
    }
}
