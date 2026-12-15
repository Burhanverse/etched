// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MiniPlayerAndGestureRulesTest {

    @Test
    fun miniPlayerClampsInsideViewportInsetsAndSnapsToNearestCorner() {
        val bounds = MiniPlayerRules.ViewportBounds(
            viewportWidthPx = 1080f,
            viewportHeightPx = 2400f,
            miniWidthPx = 320f,
            miniHeightPx = 180f,
            topInsetPx = 100f,
            bottomInsetPx = 220f,
            marginPx = 16f,
        )

        val clampedNeg = MiniPlayerRules.clampOffset(MiniPlayerRules.OffsetPx(-50f, 10f), bounds)
        assertEquals(16f, clampedNeg.x, 0.01f)
        assertEquals(116f, clampedNeg.y, 0.01f)

        val clampedMax = MiniPlayerRules.clampOffset(MiniPlayerRules.OffsetPx(2000f, 3000f), bounds)
        assertEquals(744f, clampedMax.x, 0.01f)
        assertEquals(1984f, clampedMax.y, 0.01f)

        val (topStartCorner, topStartPos) = MiniPlayerRules.snapToNearestAnchor(
            MiniPlayerRules.OffsetPx(50f, 120f),
            bounds,
        )
        assertEquals(MiniPlayerRules.Corner.TOP_START, topStartCorner)
        assertEquals(16f, topStartPos.x, 0.01f)

        val (bottomEndCorner, bottomEndPos) = MiniPlayerRules.snapToNearestAnchor(
            MiniPlayerRules.OffsetPx(700f, 1800f),
            bounds,
        )
        assertEquals(MiniPlayerRules.Corner.BOTTOM_END, bottomEndCorner)
        assertEquals(744f, bottomEndPos.x, 0.01f)
        assertEquals(1984f, bottomEndPos.y, 0.01f)
    }
}
