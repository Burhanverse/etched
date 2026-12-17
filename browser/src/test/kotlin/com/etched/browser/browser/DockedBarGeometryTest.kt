// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DockedBarGeometryTest {

    private val navDp = 24f

    @Test
    fun `glass plus external spacer always equals the floating region`() {
        for (f in listOf(0f, 0.25f, 0.5f, 0.75f, 1f)) {
            val total = DockedBarGeometry.glassHeightDp(f, navDp) +
                DockedBarGeometry.externalBottomSpacerDp(f, navDp)
            assertEquals(
                "fraction $f",
                DockedBarGeometry.totalRegionDp(navDp),
                total,
                0.001f,
            )
        }
    }

    @Test
    fun `region is unchanged between floating and docked`() {
        // The morph never changes the dynamic-toolbar reservation: the
        // floating region and the docked region are the same height.
        assertEquals(
            DockedBarGeometry.glassHeightDp(0f, navDp) + DockedBarGeometry.externalBottomSpacerDp(0f, navDp),
            DockedBarGeometry.glassHeightDp(1f, navDp) + DockedBarGeometry.externalBottomSpacerDp(1f, navDp),
            0.001f,
        )
        assertEquals(82f, DockedBarGeometry.totalRegionDp(navDp), 0.001f)
        assertEquals(82f, DockedBarGeometry.totalRegionDp(24f), 0.001f)
        assertEquals(58f, DockedBarGeometry.totalRegionDp(0f), 0.001f)
    }

    @Test
    fun `endpoints match the two presentations`() {
        // Floating: glass is only the control row; 10dp margin + inset sit below.
        assertEquals(48f, DockedBarGeometry.glassHeightDp(0f, navDp), 0.001f)
        assertEquals(34f, DockedBarGeometry.externalBottomSpacerDp(0f, navDp), 0.001f)
        assertEquals(12f, DockedBarGeometry.sideMarginDp(0f), 0.001f)
        assertEquals(0f, DockedBarGeometry.topPaddingDp(0f), 0.001f)
        assertEquals(24f, DockedBarGeometry.bottomCornerDp(0f), 0.001f)
        assertEquals(3f, DockedBarGeometry.shadowYOffsetDp(0f), 0.001f)
        assertEquals(1f, DockedBarGeometry.circleGlassAlpha(0f), 0.001f)
        assertEquals(0f, DockedBarGeometry.barGlassAlpha(0f), 0.001f)

        // Docked: glass reaches the screen bottom (content + margin + inset).
        assertEquals(82f, DockedBarGeometry.glassHeightDp(1f, navDp), 0.001f)
        assertEquals(0f, DockedBarGeometry.externalBottomSpacerDp(1f, navDp), 0.001f)
        assertEquals(0f, DockedBarGeometry.sideMarginDp(1f), 0.001f)
        assertEquals(10f, DockedBarGeometry.topPaddingDp(1f), 0.001f)
        assertEquals(0f, DockedBarGeometry.bottomCornerDp(1f), 0.001f)
        assertEquals(-3f, DockedBarGeometry.shadowYOffsetDp(1f), 0.001f)
        assertEquals(24f, DockedBarGeometry.TOP_CORNER_DP, 0.001f)
        assertEquals(0f, DockedBarGeometry.circleGlassAlpha(1f), 0.001f)
        assertEquals(1f, DockedBarGeometry.barGlassAlpha(1f), 0.001f)
    }

    @Test
    fun `midpoint interpolates linearly`() {
        assertEquals(65f, DockedBarGeometry.glassHeightDp(0.5f, navDp), 0.001f)
        assertEquals(17f, DockedBarGeometry.externalBottomSpacerDp(0.5f, navDp), 0.001f)
        assertEquals(6f, DockedBarGeometry.sideMarginDp(0.5f), 0.001f)
        assertEquals(5f, DockedBarGeometry.topPaddingDp(0.5f), 0.001f)
        assertEquals(12f, DockedBarGeometry.bottomCornerDp(0.5f), 0.001f)
        assertEquals(0f, DockedBarGeometry.shadowYOffsetDp(0.5f), 0.001f)
    }

    @Test
    fun `fraction is clamped`() {
        assertEquals(DockedBarGeometry.glassHeightDp(0f, navDp), DockedBarGeometry.glassHeightDp(-1f, navDp), 0.001f)
        assertEquals(DockedBarGeometry.glassHeightDp(1f, navDp), DockedBarGeometry.glassHeightDp(2f, navDp), 0.001f)
        assertEquals(58f, DockedBarGeometry.totalRegionDp(-4f), 0.001f)
    }

    @Test
    fun `morph duration is in the spec window`() {
        assertTrue(DockedBarGeometry.MORPH_DURATION_MS in 250..300)
    }

    @Test
    fun `morph target application defers while busy`() {
        assertTrue(DockedBarRules.shouldApplyTarget(busy = false))
        assertTrue(!DockedBarRules.shouldApplyTarget(busy = true))
    }
}
