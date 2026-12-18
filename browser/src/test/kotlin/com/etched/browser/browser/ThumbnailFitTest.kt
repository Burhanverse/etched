// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ThumbnailFitTest {

    @Test
    fun exactAspectMatchHasNoCroppingAndNoUncoveredArea() {
        val fit = ThumbnailFit.computeFit(
            thumbWidth = 480f,
            thumbHeight = 1000f,
            cardWidth = 720f,
            cardHeight = 1500f,
        )
        assertFalse(fit.croppedHorizontally)
        assertEquals(0f, fit.destRect.left, 0.001f)
        assertEquals(0f, fit.destRect.top, 0.001f)
        assertEquals(720f, fit.destRect.width, 0.001f)
        assertEquals(1500f, fit.destRect.height, 0.001f)
        assertEquals(0f, fit.croppedBottomPx, 0.001f)
        assertEquals(0f, fit.uncoveredBottomPx, 0.001f)
    }

    @Test
    fun tallerThumbnailCropsOnlyBottomAndNeverHorizontally() {
        val fit = ThumbnailFit.computeFit(
            thumbWidth = 1080f,
            thumbHeight = 2500f,
            cardWidth = 720f,
            cardHeight = 1500f,
        )
        assertFalse(fit.croppedHorizontally)
        assertEquals(0f, fit.destRect.left, 0.001f)
        assertEquals(0f, fit.destRect.top, 0.001f)
        assertEquals(720f, fit.destRect.width, 0.001f)
        assertTrue(fit.croppedBottomPx > 0f)
        assertEquals(0f, fit.uncoveredBottomPx, 0.001f)
        // Aspect ratio preserved (no stretch)
        assertEquals(2500f / 1080f, fit.destRect.height / fit.destRect.width, 0.001f)
    }

    @Test
    fun shorterPortraitOrLandscapeThumbnailLeavesBottomFilledAndNeverCropsHorizontally() {
        // Landscape / desktop-mode capture inside portrait Cover card
        val landscapeFit = ThumbnailFit.computeFit(
            thumbWidth = 2400f,
            thumbHeight = 1080f,
            cardWidth = 780f,
            cardHeight = 1600f,
        )
        assertFalse(landscapeFit.croppedHorizontally)
        assertEquals(0f, landscapeFit.destRect.left, 0.001f)
        assertEquals(0f, landscapeFit.destRect.top, 0.001f)
        assertEquals(780f, landscapeFit.destRect.width, 0.001f)
        assertEquals(351f, landscapeFit.destRect.height, 0.01f)
        assertEquals(0f, landscapeFit.croppedBottomPx, 0.001f)
        assertEquals(1600f - 351f, landscapeFit.uncoveredBottomPx, 0.01f)
    }

    @Test
    fun rotatedLandscapeCardMapsPortraitAndLandscapeThumbnailsWithoutHorizontalCrop() {
        // Rotated landscape card (wider than tall)
        val portraitInLandscapeCard = ThumbnailFit.computeFit(
            thumbWidth = 1080f,
            thumbHeight = 2200f,
            cardWidth = 600f,
            cardHeight = 400f,
        )
        assertFalse(portraitInLandscapeCard.croppedHorizontally)
        assertEquals(600f, portraitInLandscapeCard.destRect.width, 0.001f)
        assertTrue(portraitInLandscapeCard.croppedBottomPx > 0f)
        assertEquals(0f, portraitInLandscapeCard.uncoveredBottomPx, 0.001f)
    }
}
