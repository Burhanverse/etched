// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui

import com.etched.browser.coreui.theme.GlassBlurState
import com.etched.browser.coreui.theme.GlassSurfaceController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GlassBackdropStateTest {

    @Test
    fun transitionsFromNoneToPendingToReadyAndNeverTransparent() {
        val ctrl = GlassSurfaceController("pill", staleAfterMs = 10_000L)
        val specNone = ctrl.resolveDrawSpec(
            glassEnabled = true,
            reduceTransparency = false,
            requestedBaseAlpha = 0.70f,
            nowMs = 1_000L,
            hasBitmap = false,
            bitmapRecycled = false,
        )
        assertEquals(GlassBlurState.NONE, specNone.state)
        assertTrue(specNone.useSolidFallback)
        assertTrue(specNone.effectiveAlpha >= 0.66f)

        ctrl.onCaptureRequested()
        val specPending = ctrl.resolveDrawSpec(
            glassEnabled = true,
            reduceTransparency = false,
            requestedBaseAlpha = 0.50f, // clamps up to 0.66f
            nowMs = 1_100L,
            hasBitmap = false,
            bitmapRecycled = false,
        )
        assertEquals(GlassBlurState.PENDING, specPending.state)
        assertTrue(specPending.useSolidFallback)
        assertTrue(specPending.effectiveAlpha >= 0.66f)

        ctrl.onCaptureSucceeded(1_200L)
        val specReady = ctrl.resolveDrawSpec(
            glassEnabled = true,
            reduceTransparency = false,
            requestedBaseAlpha = 0.72f,
            nowMs = 2_000L,
            hasBitmap = true,
            bitmapRecycled = false,
        )
        assertEquals(GlassBlurState.READY, specReady.state)
        assertFalse(specReady.useSolidFallback)
        assertEquals(0.72f, specReady.effectiveAlpha, 0.001f)
        assertEquals(1f, specReady.blurOverlayAlpha, 0.001f)
    }

    @Test
    fun retriesOnceThenEntersFailedAndHandlesRecycledOrStaleBitmaps() {
        val ctrl = GlassSurfaceController("overlay", staleAfterMs = 5_000L)
        ctrl.onCaptureRequested()
        assertTrue(ctrl.onCaptureFailed())
        assertEquals(GlassBlurState.PENDING, ctrl.state)
        assertFalse(ctrl.onCaptureFailed())
        assertEquals(GlassBlurState.FAILED, ctrl.state)
        assertEquals(2, ctrl.nullCount)

        val specFailed = ctrl.resolveDrawSpec(
            glassEnabled = true,
            reduceTransparency = false,
            requestedBaseAlpha = 0.68f,
            nowMs = 3_000L,
            hasBitmap = false,
            bitmapRecycled = false,
        )
        assertTrue(specFailed.useSolidFallback)
        assertEquals(0.92f, specFailed.effectiveAlpha, 0.001f)

        // Recover, then test stale and recycled transitions
        ctrl.onCaptureSucceeded(1_000L)
        val specStale = ctrl.resolveDrawSpec(
            glassEnabled = true,
            reduceTransparency = false,
            requestedBaseAlpha = 0.68f,
            nowMs = 10_000L,
            hasBitmap = true,
            bitmapRecycled = false,
        )
        assertTrue(specStale.useSolidFallback)
        assertTrue(specStale.effectiveAlpha >= 0.66f)

        val specRecycled = ctrl.resolveDrawSpec(
            glassEnabled = true,
            reduceTransparency = false,
            requestedBaseAlpha = 0.68f,
            nowMs = 2_000L,
            hasBitmap = true,
            bitmapRecycled = true,
        )
        assertEquals(GlassBlurState.FAILED, specRecycled.state)
        assertTrue(specRecycled.useSolidFallback)
        assertEquals(1, ctrl.recycledCount)
        assertTrue(specRecycled.effectiveAlpha >= 0.66f)
    }
}
