// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DockedBarGeometryTest {

    private val navDp = 24f

    @Test
    fun `glass plus external spacer always equals the morph-constant region`() {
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
    fun `dock height is top pad plus row plus bottom pad plus inset once`() {
        // 8 + 48 + 6 + inset, counted exactly once.
        assertEquals(86f, DockedBarGeometry.totalRegionDp(navDp), 0.001f)
        assertEquals(62f, DockedBarGeometry.totalRegionDp(0f), 0.001f)
        assertEquals(
            DockedBarGeometry.TOP_PADDING_DP + DockedBarGeometry.CONTENT_HEIGHT_DP +
                DockedBarGeometry.BOTTOM_PADDING_DP + navDp,
            DockedBarGeometry.totalRegionDp(navDp),
            0.001f,
        )
    }

    @Test
    fun `endpoints match the two presentations`() {
        // Floating: glass is only the control row; margin + inset sit below.
        assertEquals(48f, DockedBarGeometry.glassHeightDp(0f, navDp), 0.001f)
        assertEquals(38f, DockedBarGeometry.externalBottomSpacerDp(0f, navDp), 0.001f)
        assertEquals(12f, DockedBarGeometry.sideMarginDp(0f), 0.001f)
        assertEquals(0f, DockedBarGeometry.topPaddingDp(0f), 0.001f)
        assertEquals(0f, DockedBarGeometry.bottomPaddingDp(0f), 0.001f)
        assertEquals(24f, DockedBarGeometry.bottomCornerDp(0f), 0.001f)
        assertEquals(24f, DockedBarGeometry.topCornerDp(0f), 0.001f)
        assertEquals(3f, DockedBarGeometry.shadowYOffsetDp(0f), 0.001f)

        // Docked: glass reaches the screen bottom edge-to-edge.
        assertEquals(86f, DockedBarGeometry.glassHeightDp(1f, navDp), 0.001f)
        assertEquals(0f, DockedBarGeometry.externalBottomSpacerDp(1f, navDp), 0.001f)
        assertEquals(12f, DockedBarGeometry.sideMarginDp(1f), 0.001f)
        assertEquals(8f, DockedBarGeometry.topPaddingDp(1f), 0.001f)
        assertEquals(6f, DockedBarGeometry.bottomPaddingDp(1f), 0.001f)
        assertEquals(0f, DockedBarGeometry.bottomCornerDp(1f), 0.001f)
        assertEquals(14f, DockedBarGeometry.TOP_CORNER_DP, 0.001f)
        assertEquals(14f, DockedBarGeometry.topCornerDp(1f), 0.001f)
        assertEquals(-3f, DockedBarGeometry.shadowYOffsetDp(1f), 0.001f)
    }

    @Test
    fun `element containers keep full glass in both modes`() {
        // No pop-in/out: per-element glass never fades with the morph.
        for (f in listOf(0f, 0.5f, 1f)) {
            assertEquals(1f, DockedBarGeometry.circleGlassAlpha(f), 0.001f)
        }
        assertEquals(0f, DockedBarGeometry.barGlassAlpha(0f), 0.001f)
        assertEquals(1f, DockedBarGeometry.barGlassAlpha(1f), 0.001f)
    }

    @Test
    fun `dock tint floor is stronger than the pill element tint`() {
        assertTrue(DockedBarGeometry.DOCK_TINT_ALPHA > DockedBarGeometry.ELEMENT_TINT_ALPHA)
        assertEquals(0.88f, DockedBarGeometry.DOCK_TINT_ALPHA, 0.001f)
        assertEquals(0.78f, DockedBarGeometry.ELEMENT_TINT_ALPHA, 0.001f)
    }

    @Test
    fun `midpoint interpolates linearly`() {
        assertEquals(67f, DockedBarGeometry.glassHeightDp(0.5f, navDp), 0.001f)
        assertEquals(19f, DockedBarGeometry.externalBottomSpacerDp(0.5f, navDp), 0.001f)
        assertEquals(12f, DockedBarGeometry.sideMarginDp(0.5f), 0.001f)
        assertEquals(4f, DockedBarGeometry.topPaddingDp(0.5f), 0.001f)
        assertEquals(3f, DockedBarGeometry.bottomPaddingDp(0.5f), 0.001f)
        assertEquals(19f, DockedBarGeometry.topCornerDp(0.5f), 0.001f)
        assertEquals(12f, DockedBarGeometry.bottomCornerDp(0.5f), 0.001f)
        assertEquals(0f, DockedBarGeometry.shadowYOffsetDp(0.5f), 0.001f)
    }

    @Test
    fun `fraction is clamped`() {
        assertEquals(DockedBarGeometry.glassHeightDp(0f, navDp), DockedBarGeometry.glassHeightDp(-1f, navDp), 0.001f)
        assertEquals(DockedBarGeometry.glassHeightDp(1f, navDp), DockedBarGeometry.glassHeightDp(2f, navDp), 0.001f)
        assertEquals(62f, DockedBarGeometry.totalRegionDp(-4f), 0.001f)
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
