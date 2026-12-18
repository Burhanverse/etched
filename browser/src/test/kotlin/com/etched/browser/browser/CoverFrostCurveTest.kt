// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CoverFrostCurveTest {

    private val config = CoverPagingConfig.Default

    @Test
    fun focusedCardAtRestIsSharpAndOpaque() {
        val v = CoverFrostCurve.compute(
            absDistance = 0f,
            dismissProgress = 0f,
            flyOffProgress = 0f,
            blurAvailable = true,
            blurredBitmapReady = true,
            config = config,
        )
        assertEquals(1f, v.cardOpacity, 0.0001f)
        assertEquals(0f, v.blurredLayerAlpha, 0.0001f)
        assertEquals(0f, v.tintOverlayAlpha, 0.0001f)
    }

    @Test
    fun secondaryCardsStayFullyOpaqueAndScaleBlurWithDistance() {
        val d1 = CoverFrostCurve.compute(1f, 0f, 0f, blurAvailable = true, blurredBitmapReady = true, config = config)
        val d2 = CoverFrostCurve.compute(2f, 0f, 0f, blurAvailable = true, blurredBitmapReady = true, config = config)
        assertEquals(1f, d1.cardOpacity, 0.0001f)
        assertEquals(1f, d2.cardOpacity, 0.0001f)
        assertTrue(d1.blurredLayerAlpha in 0.5f..0.75f)
        assertTrue(d2.blurredLayerAlpha > d1.blurredLayerAlpha)
        assertTrue(d2.tintOverlayAlpha > d1.tintOverlayAlpha)
    }

    @Test
    fun swipeUpCloseTurnsCardIntoOpaqueFrostUntilLastTenPercentOfExit() {
        for (p in listOf(0.25f, 0.50f, 0.75f, 1.0f)) {
            val drag = CoverFrostCurve.compute(0f, p, 0f, blurAvailable = true, blurredBitmapReady = true, config = config)
            assertEquals("drag $p must stay opaque", 1f, drag.cardOpacity, 0.0001f)
            assertEquals(p, drag.blurredLayerAlpha, 0.001f)
        }
        // Fly-off up to 90% remains fully opaque
        val fly85 = CoverFrostCurve.compute(0f, 1f, 0.85f, blurAvailable = true, blurredBitmapReady = true, config = config)
        assertEquals(1f, fly85.cardOpacity, 0.0001f)
        // Last 10% fades out smoothly
        val fly95 = CoverFrostCurve.compute(0f, 1f, 0.95f, blurAvailable = true, blurredBitmapReady = true, config = config)
        assertEquals(0.5f, fly95.cardOpacity, 0.01f)
        val fly100 = CoverFrostCurve.compute(0f, 1f, 1.0f, blurAvailable = true, blurredBitmapReady = true, config = config)
        assertEquals(0f, fly100.cardOpacity, 0.0001f)
    }

    @Test
    fun fallbackUsesOpaqueTintedSolidAndNeverTransparency() {
        val noBlur = CoverFrostCurve.compute(1f, 0f, 0f, blurAvailable = false, blurredBitmapReady = true, config = config)
        assertEquals(1f, noBlur.cardOpacity, 0.0001f)
        assertEquals(0f, noBlur.blurredLayerAlpha, 0.0001f)
        assertTrue("tint ${noBlur.tintOverlayAlpha} must meet glass floor", noBlur.tintOverlayAlpha >= config.frostFallbackTintFloor)

        val notReady = CoverFrostCurve.compute(0f, 0.6f, 0f, blurAvailable = true, blurredBitmapReady = false, config = config)
        assertEquals(1f, notReady.cardOpacity, 0.0001f)
        assertEquals(0f, notReady.blurredLayerAlpha, 0.0001f)
        assertTrue(notReady.tintOverlayAlpha >= config.frostFallbackTintFloor)
    }
}
