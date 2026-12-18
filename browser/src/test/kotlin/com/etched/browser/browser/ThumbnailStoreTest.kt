// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThumbnailStoreTest {

    @Test
    fun `preserves full portrait aspect without horizontal or 1_68 vertical crop`() {
        val spec = ThumbnailStore.computePortraitDimensions(srcWidth = 1260, srcHeight = 2600)
        assertEquals(2600, spec.cropHeight)
        assertEquals(1080, spec.targetWidth)
        assertEquals((2600f * (1080f / 1260f)).toInt(), spec.targetHeight)
        assertTrue("Expected full portrait aspect preserved", spec.targetHeight > spec.targetWidth * 2)
    }

    @Test
    fun `preserves landscape and desktop mode aspect ratios without cropping`() {
        val spec = ThumbnailStore.computePortraitDimensions(srcWidth = 2600, srcHeight = 1100)
        assertEquals(1100, spec.cropHeight)
        assertEquals(1080, spec.targetWidth)
        assertEquals((1100f * (1080f / 2600f)).toInt(), spec.targetHeight)
    }

    @Test
    fun `preserves smaller capture width without upscaling`() {
        val spec = ThumbnailStore.computePortraitDimensions(srcWidth = 720, srcHeight = 1400)
        assertEquals(720, spec.targetWidth)
        assertEquals(1400, spec.cropHeight)
        assertEquals(1400, spec.targetHeight)
    }
}
