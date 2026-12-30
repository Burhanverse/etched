// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.overlays

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AnchoredMenuGeometryTest {
    @Test
    fun opensBelowChipAndFlipsAboveWhenNearBottom() {
        val chip = AnchoredRectPx(left = 32f, top = 120f, right = 340f, bottom = 216f)
        val below = AnchoredMenuGeometry.computePlacement(
            anchor = chip,
            menuWidthPx = 620f,
            estimatedMenuHeightPx = 420f,
            viewportWidthPx = 1080f,
            viewportHeightPx = 2400f,
            preferAbove = false,
            alignEndOfAnchor = false,
            isRtl = false,
            marginPx = 32f,
            gapPx = 16f,
            topInsetPx = 80f,
            bottomInsetPx = 60f,
            maxCapHeightPx = 900f,
        )
        assertFalse(below.openedAbove)
        assertEquals(232, below.yPx)
        assertEquals(32, below.xPx)
        assertEquals(0f, below.pivotYFraction, 0.001f)

        val tabBtn = AnchoredRectPx(left = 785f, top = 2180f, right = 905f, bottom = 2300f)
        val above = AnchoredMenuGeometry.computePlacement(
            anchor = tabBtn,
            menuWidthPx = 620f,
            estimatedMenuHeightPx = 420f,
            viewportWidthPx = 1080f,
            viewportHeightPx = 2400f,
            preferAbove = true,
            alignEndOfAnchor = true,
            isRtl = false,
            marginPx = 32f,
            gapPx = 16f,
            topInsetPx = 80f,
            bottomInsetPx = 60f,
            maxCapHeightPx = 900f,
        )
        assertTrue(above.openedAbove)
        assertTrue(above.yPx + 420 <= tabBtn.top.toInt())
        assertTrue(above.xPx + 620 <= 1080 - 32)
        assertEquals(1f, above.pivotYFraction, 0.001f)
    }

    @Test
    fun flipsBelowWhenPreferAboveHasNoRoomAndMirrorsInRtl() {
        val topAnchor = AnchoredRectPx(left = 120f, top = 90f, right = 240f, bottom = 180f)
        val flipped = AnchoredMenuGeometry.computePlacement(
            anchor = topAnchor,
            menuWidthPx = 600f,
            estimatedMenuHeightPx = 400f,
            viewportWidthPx = 1080f,
            viewportHeightPx = 900f,
            preferAbove = true,
            alignEndOfAnchor = true,
            isRtl = true,
            marginPx = 32f,
            gapPx = 16f,
            topInsetPx = 40f,
            bottomInsetPx = 20f,
            maxCapHeightPx = 700f,
        )
        assertFalse(flipped.openedAbove)
        assertTrue(flipped.xPx >= 32)
        assertTrue(flipped.xPx + 600 <= 1080 - 32)
        assertTrue(flipped.yPx >= 180)
    }

    @Test
    fun clampsMenuInsideLandscapeViewport() {
        val anchor = AnchoredRectPx(left = 2000f, top = 600f, right = 2120f, bottom = 720f)
        val p = AnchoredMenuGeometry.computePlacement(
            anchor = anchor,
            menuWidthPx = 640f,
            estimatedMenuHeightPx = 700f,
            viewportWidthPx = 2400f,
            viewportHeightPx = 1080f,
            preferAbove = true,
            alignEndOfAnchor = true,
            isRtl = false,
            marginPx = 32f,
            gapPx = 16f,
            topInsetPx = 24f,
            bottomInsetPx = 24f,
            maxCapHeightPx = 900f,
        )
        assertTrue(p.openedAbove)
        assertTrue(p.yPx >= 56)
        assertTrue(p.xPx + 640 <= 2400 - 32)
        assertTrue(p.maxHeightPx <= 528)
    }

    @Test
    fun spaceChipMenuStaysBoundedInPortraitAndLandscape() {
        val spaceChipPortrait = AnchoredRectPx(left = 32f, top = 232f, right = 280f, bottom = 328f)
        val portrait = AnchoredMenuGeometry.computePlacement(
            anchor = spaceChipPortrait,
            menuWidthPx = 608f,
            estimatedMenuHeightPx = 760f,
            viewportWidthPx = 1080f,
            viewportHeightPx = 2400f,
            preferAbove = false,
            alignEndOfAnchor = false,
            isRtl = false,
            marginPx = 32f,
            gapPx = 16f,
            topInsetPx = 80f,
            bottomInsetPx = 60f,
            maxCapHeightPx = 920f,
        )
        assertFalse(portrait.openedAbove)
        assertEquals(32, portrait.xPx)
        assertEquals(344, portrait.yPx)

        val spaceChipLandscape = AnchoredRectPx(left = 32f, top = 190f, right = 280f, bottom = 286f)
        val landscape = AnchoredMenuGeometry.computePlacement(
            anchor = spaceChipLandscape,
            menuWidthPx = 608f,
            estimatedMenuHeightPx = 900f,
            viewportWidthPx = 2400f,
            viewportHeightPx = 1080f,
            preferAbove = false,
            alignEndOfAnchor = false,
            isRtl = false,
            marginPx = 32f,
            gapPx = 16f,
            topInsetPx = 24f,
            bottomInsetPx = 24f,
            maxCapHeightPx = 920f,
        )
        assertFalse(landscape.openedAbove)
        assertTrue(landscape.yPx >= 302)
        assertTrue(landscape.maxHeightPx <= 722)
    }
}
