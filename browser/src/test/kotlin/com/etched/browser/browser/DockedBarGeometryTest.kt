// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DockedBarGeometryTest {

    private val navDp = 24f
    private val fractions = listOf(0f, 0.25f, 0.5f, 0.75f, 1f)

    /** Row bottom offset from screen bottom at [f]: inside-glass pad + inset share + external. */
    private fun rowBottomOffsetAt(f: Float): Float =
        DockedBarGeometry.bottomPaddingDp(f) +
            navDp * f +
            DockedBarGeometry.externalBottomSpacerDp(f, navDp)

    @Test
    fun `row bottom offset is identical in both modes at every fraction`() {
        // Parity invariant: the row never moves during the morph.
        for (f in fractions) {
            assertEquals(
                "fraction $f",
                DockedBarGeometry.rowBottomOffsetDp(navDp),
                rowBottomOffsetAt(f),
                0.001f,
            )
        }
        assertEquals(34f, DockedBarGeometry.rowBottomOffsetDp(navDp), 0.001f)
        assertEquals(10f, DockedBarGeometry.rowBottomOffsetDp(0f), 0.001f)
    }

    @Test
    fun `glass plus external spacer equals the interpolated region`() {
        for (f in fractions) {
            val total = DockedBarGeometry.glassHeightDp(f, navDp) +
                DockedBarGeometry.externalBottomSpacerDp(f, navDp)
            assertEquals("fraction $f", DockedBarGeometry.totalRegionDp(f, navDp), total, 0.001f)
        }
        // Floating keeps its original inset (58+inset); docked equals its height (66+inset).
        assertEquals(82f, DockedBarGeometry.totalRegionDp(0f, navDp), 0.001f)
        assertEquals(90f, DockedBarGeometry.totalRegionDp(1f, navDp), 0.001f)
        assertEquals(58f, DockedBarGeometry.totalRegionDp(0f, 0f), 0.001f)
        assertEquals(66f, DockedBarGeometry.totalRegionDp(1f, 0f), 0.001f)
    }

    @Test
    fun `dock height is top pad plus row plus floating margin plus inset once`() {
        assertEquals(
            DockedBarGeometry.TOP_PADDING_DP + DockedBarGeometry.CONTENT_HEIGHT_DP +
                DockedBarGeometry.BOTTOM_MARGIN_DP + navDp,
            DockedBarGeometry.glassHeightDp(1f, navDp),
            0.001f,
        )
    }

    @Test
    fun `row geometry is invariant across modes`() {
        for (f in fractions) {
            assertEquals(48f, DockedBarGeometry.CONTENT_HEIGHT_DP, 0.001f)
            assertEquals("fraction $f", 12f, DockedBarGeometry.sideMarginDp(f), 0.001f)
            assertEquals("fraction $f", 1f, DockedBarGeometry.circleGlassAlpha(f), 0.001f)
        }
    }

    @Test
    fun `endpoints match the two presentations`() {
        // Floating: glass height is only the row; margin + inset below it.
        assertEquals(48f, DockedBarGeometry.glassHeightDp(0f, navDp), 0.001f)
        assertEquals(34f, DockedBarGeometry.externalBottomSpacerDp(0f, navDp), 0.001f)
        assertEquals(0f, DockedBarGeometry.topPaddingDp(0f), 0.001f)
        assertEquals(0f, DockedBarGeometry.bottomPaddingDp(0f), 0.001f)
        assertEquals(24f, DockedBarGeometry.bottomCornerDp(0f), 0.001f)
        assertEquals(24f, DockedBarGeometry.topCornerDp(0f), 0.001f)
        assertEquals(3f, DockedBarGeometry.shadowYOffsetDp(0f), 0.001f)
        assertEquals(0f, DockedBarGeometry.barGlassAlpha(0f), 0.001f)

        // Docked: glass reaches the screen bottom edge-to-edge.
        assertEquals(90f, DockedBarGeometry.glassHeightDp(1f, navDp), 0.001f)
        assertEquals(0f, DockedBarGeometry.externalBottomSpacerDp(1f, navDp), 0.001f)
        assertEquals(8f, DockedBarGeometry.topPaddingDp(1f), 0.001f)
        assertEquals(10f, DockedBarGeometry.bottomPaddingDp(1f), 0.001f)
        assertEquals(0f, DockedBarGeometry.bottomCornerDp(1f), 0.001f)
        assertEquals(0f, DockedBarGeometry.topCornerDp(1f), 0.001f)
        assertEquals(-3f, DockedBarGeometry.shadowYOffsetDp(1f), 0.001f)
        assertEquals(1f, DockedBarGeometry.barGlassAlpha(1f), 0.001f)
    }

    @Test
    fun `midpoint interpolates linearly`() {
        assertEquals(69f, DockedBarGeometry.glassHeightDp(0.5f, navDp), 0.001f)
        assertEquals(17f, DockedBarGeometry.externalBottomSpacerDp(0.5f, navDp), 0.001f)
        assertEquals(4f, DockedBarGeometry.topPaddingDp(0.5f), 0.001f)
        assertEquals(5f, DockedBarGeometry.bottomPaddingDp(0.5f), 0.001f)
        assertEquals(12f, DockedBarGeometry.topCornerDp(0.5f), 0.001f)
        assertEquals(12f, DockedBarGeometry.bottomCornerDp(0.5f), 0.001f)
        assertEquals(0f, DockedBarGeometry.shadowYOffsetDp(0.5f), 0.001f)
    }

    @Test
    fun `docked surface is a perfect rectangle with all radii zero`() {
        assertEquals(0f, DockedBarGeometry.topCornerDp(1f), 0.001f)
        assertEquals(0f, DockedBarGeometry.bottomCornerDp(1f), 0.001f)
        // Radius morphs monotonically pill -> 0 with no residual rounding.
        var prev = Float.MAX_VALUE
        for (f in fractions) {
            val top = DockedBarGeometry.topCornerDp(f)
            assertTrue("top corner must not grow at f=$f", top <= prev)
            prev = top
        }
    }

    @Test
    fun `dock tint floor is stronger than the pill element tint`() {
        assertTrue(DockedBarGeometry.DOCK_TINT_ALPHA > DockedBarGeometry.ELEMENT_TINT_ALPHA)
        assertEquals(0.88f, DockedBarGeometry.DOCK_TINT_ALPHA, 0.001f)
        assertEquals(0.78f, DockedBarGeometry.ELEMENT_TINT_ALPHA, 0.001f)
    }

    @Test
    fun `fraction is clamped`() {
        assertEquals(DockedBarGeometry.glassHeightDp(0f, navDp), DockedBarGeometry.glassHeightDp(-1f, navDp), 0.001f)
        assertEquals(DockedBarGeometry.glassHeightDp(1f, navDp), DockedBarGeometry.glassHeightDp(2f, navDp), 0.001f)
        assertEquals(58f, DockedBarGeometry.totalRegionDp(0f, -4f), 0.001f)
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
