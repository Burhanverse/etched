// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThumbnailStoreTest {

    @Test
    fun `computes crisp 1080px portrait dimensions from tall device capture`() {
        val spec = ThumbnailStore.computePortraitDimensions(srcWidth = 1260, srcHeight = 2800)
        assertEquals(1080, spec.targetWidth)
        assertTrue("Expected portrait thumbnail height > width, got ${spec.targetHeight}", spec.targetHeight > spec.targetWidth)
        assertEquals((1260 * 1.68f).toInt(), spec.cropHeight)
    }

    @Test
    fun `preserves smaller capture width without upscaling`() {
        val spec = ThumbnailStore.computePortraitDimensions(srcWidth = 720, srcHeight = 1400)
        assertEquals(720, spec.targetWidth)
        assertEquals((720 * 1.68f).toInt(), spec.cropHeight)
        assertEquals(spec.cropHeight, spec.targetHeight)
    }
}
