// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui

import com.etched.browser.coreui.theme.BackdropLifecycleController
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
    fun retriesUpToMaxThenEntersFailedAndHandlesRecycledOrStaleBitmaps() {
        val ctrl = GlassSurfaceController("overlay", staleAfterMs = 5_000L)
        ctrl.onCaptureRequested()
        repeat(GlassSurfaceController.DEFAULT_MAX_RETRIES) { attempt ->
            assertTrue("Attempt $attempt should schedule retry", ctrl.onCaptureFailed())
            assertEquals(GlassBlurState.PENDING, ctrl.state)
            assertEquals(GlassSurfaceController.RETRY_BACKOFF_MS[attempt], ctrl.nextRetryDelayMs())
        }
        assertFalse(ctrl.onCaptureFailed())
        assertEquals(GlassBlurState.FAILED, ctrl.state)
        assertEquals(GlassSurfaceController.DEFAULT_MAX_RETRIES + 1, ctrl.nullCount)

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

    @Test
    fun backdropLifecycleReleasesOnBackgroundAndRebuildsOnResumeAndSurfaceReady() {
        val lc = BackdropLifecycleController()
        lc.onStart()
        lc.onResume()
        lc.onSurfaceSizeChanged(1080, 2400)
        assertTrue(lc.shouldCaptureNow())
        lc.markCaptureDispatched()
        assertFalse(lc.shouldCaptureNow())

        val epochBeforeBg = lc.lifecycleEpoch
        lc.onStopOrTrimMemory(releaseBitmaps = true)
        assertTrue(lc.bitmapsReleased)
        assertFalse(lc.isForeground)
        assertFalse(lc.shouldCaptureNow()) // never capture while backgrounded
        assertTrue(lc.lifecycleEpoch > epochBeforeBg)

        // Surface destroyed while backgrounded, then resumed before surface ready
        lc.onSurfaceDestroyed()
        lc.onStart()
        lc.onResume()
        assertFalse(lc.shouldCaptureNow()) // waits until surface is valid

        // Surface becomes valid with non-zero size -> triggers capture with fresh epoch
        val epochBeforeSurface = lc.lifecycleEpoch
        lc.onSurfaceSizeChanged(1080, 2400)
        assertTrue(lc.lifecycleEpoch > epochBeforeSurface)
        assertTrue(lc.shouldCaptureNow())
        lc.markCaptureDispatched()
        assertFalse(lc.bitmapsReleased)
        assertFalse(lc.shouldCaptureNow())

        // Trim memory while visible triggers immediate epoch bump and capture
        val epochBeforeTrim = lc.lifecycleEpoch
        lc.onTrimMemoryWhileVisible()
        assertTrue(lc.lifecycleEpoch > epochBeforeTrim)
        assertTrue(lc.shouldCaptureNow())
    }

    @Test
    fun backdropLifecycleMarksPendingCaptureOnResizeWhileSurfaceStaysValid() {
        val lc = BackdropLifecycleController()
        lc.onStart()
        lc.onResume()
        lc.onSurfaceSizeChanged(1080, 2400)
        lc.markCaptureDispatched()
        assertFalse(lc.shouldCaptureNow())

        // Rotation / split-screen: surface stays valid but size changes.
        // Region key changes, so a fresh capture must be pending — without
        // an epoch bump, since content/theme identity did not change.
        val epochBeforeResize = lc.lifecycleEpoch
        lc.onSurfaceSizeChanged(2400, 1080)
        assertEquals(epochBeforeResize, lc.lifecycleEpoch)
        assertTrue(lc.shouldCaptureNow())
        lc.markCaptureDispatched()
        assertFalse(lc.shouldCaptureNow())

        // Same-size surfaceChanged events must not retrigger captures.
        lc.onSurfaceSizeChanged(2400, 1080)
        assertFalse(lc.shouldCaptureNow())
    }

    @Test
    fun backdropLifecycleRemembersSurfaceReadyWhileBackgrounded() {
        val lc = BackdropLifecycleController()
        lc.onSurfaceSizeChanged(1080, 2400)
        assertFalse(lc.shouldCaptureNow()) // never capture while backgrounded

        lc.onStart()
        lc.onResume()
        assertTrue(lc.shouldCaptureNow()) // captured once foregrounded
    }
}
