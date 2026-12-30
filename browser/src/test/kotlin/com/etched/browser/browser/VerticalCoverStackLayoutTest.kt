// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class VerticalCoverStackLayoutTest {

    private val viewports = listOf(
        "portrait_normal" to Triple(1080f, 1800f, 1.0f),
        "portrait_large_font" to Triple(1080f, 1800f, 1.4f),
        "portrait_3btn_nav" to Triple(1080f, 1500f, 1.3f),
        "landscape_normal" to Triple(2400f, 600f, 1.0f),
        "landscape_tight_large" to Triple(2400f, 500f, 1.3f),
    )

    @Test
    fun allVisibleCardsStayStrictlyInsideViewportAcrossCountsAndGestures() {
        val counts = listOf(1, 2, 3, 10, 30)
        for ((name, vp) in viewports) {
            val (w, h, fontScale) = vp
            val metrics = VerticalCoverStackLayout.computeMetrics(
                containerWidthPx = w,
                containerHeightPx = h,
                density = 3f,
                fontScale = fontScale,
            )
            for (count in counts) {
                val positions = buildList {
                    add(-0.35f)
                    var p = 0f
                    while (p <= (count - 1).toFloat() + 0.001f) {
                        add(p)
                        p += 0.25f
                    }
                    add((count - 1).toFloat() + 0.35f)
                }
                for (scrollPos in positions) {
                    val range = VerticalCoverStackLayout.visibleIndexRange(scrollPos, count)
                    for (idx in range) {
                        val b = VerticalCoverStackLayout.computeRenderedBounds(
                            index = idx,
                            scrollPosition = scrollPos,
                            containerWidthPx = w,
                            containerHeightPx = h,
                            metrics = metrics,
                        )
                        if (!b.isVisible) continue
                        assertTrue(
                            "$name n=$count pos=$scrollPos idx=$idx left=${b.left} < sidePad=${metrics.sidePadPx}",
                            b.left >= metrics.sidePadPx - 0.5f,
                        )
                        assertTrue(
                            "$name n=$count pos=$scrollPos idx=$idx right=${b.right} > maxRight=${w - metrics.sidePadPx}",
                            b.right <= w - metrics.sidePadPx + 0.5f,
                        )
                        assertTrue(
                            "$name n=$count pos=$scrollPos idx=$idx top=${b.top} < verticalPad=${metrics.verticalPadPx}",
                            b.top >= metrics.verticalPadPx - 0.5f,
                        )
                        assertTrue(
                            "$name n=$count pos=$scrollPos idx=$idx bottom=${b.bottom} > maxBottom=${h - metrics.verticalPadPx}",
                            b.bottom <= h - metrics.verticalPadPx + 0.5f,
                        )
                    }
                }

                // Expand animation stays inside full viewport [0, 0, w, h]
                val focusIdx = (count - 1) / 2
                for (p in listOf(0f, 0.25f, 0.5f, 0.75f, 1f)) {
                    val b = VerticalCoverStackLayout.computeRenderedBounds(
                        index = focusIdx,
                        scrollPosition = focusIdx.toFloat(),
                        containerWidthPx = w,
                        containerHeightPx = h,
                        metrics = metrics,
                        openProgress = p,
                        isOpening = true,
                    )
                    assertTrue("$name n=$count open=$p left=${b.left}", b.left >= -0.5f)
                    assertTrue("$name n=$count open=$p top=${b.top}", b.top >= -0.5f)
                    assertTrue("$name n=$count open=$p right=${b.right}", b.right <= w + 0.5f)
                    assertTrue("$name n=$count open=$p bottom=${b.bottom}", b.bottom <= h + 0.5f)
                }
            }
        }
    }

    @Test
    fun continuousScrollSweepHasNoJumpsAndZeroPopInOut() {
        val metrics = VerticalCoverStackLayout.computeMetrics(1080f, 1800f, density = 3f, fontScale = 1.0f)
        val pose = VerticalCoverStackLayout.MutablePose()

        for (count in listOf(3, 10, 30)) {
            var scrollPos = 0f
            var prevRange = VerticalCoverStackLayout.visibleIndexRange(scrollPos, count)
            var prevPos = prevRange.associateWith { idx ->
                VerticalCoverStackLayout.computePoseInto(idx, scrollPos, metrics, reduceMotion = false, pose)
                Triple(pose.translationYPx, pose.scale, pose.alpha)
            }

            while (scrollPos < (count - 1).toFloat()) {
                scrollPos = (scrollPos + 0.05f).coerceAtMost((count - 1).toFloat())
                val curRange = VerticalCoverStackLayout.visibleIndexRange(scrollPos, count)
                val curPos = curRange.associateWith { idx ->
                    VerticalCoverStackLayout.computePoseInto(idx, scrollPos, metrics, reduceMotion = false, pose)
                    Triple(pose.translationYPx, pose.scale, pose.alpha)
                }

                for (idx in curRange) {
                    val (y, s, a) = curPos.getValue(idx)
                    val prev = prevPos[idx]
                    if (prev != null) {
                        assertTrue("n=$count idx=$idx y jump", abs(y - prev.first) <= metrics.cardHeightPx * 0.05f)
                        assertTrue("n=$count idx=$idx scale jump", abs(s - prev.second) <= 0.03f)
                        assertTrue("n=$count idx=$idx alpha jump", abs(a - prev.third) <= 0.12f)
                    } else {
                        assertEquals("n=$count idx=$idx must enter at alpha=0", 0f, a, 0.01f)
                    }
                }
                for (idx in prevRange) {
                    if (idx !in curRange) {
                        VerticalCoverStackLayout.computePoseInto(idx, scrollPos, metrics, reduceMotion = false, pose)
                        assertEquals("n=$count idx=$idx must exit at alpha=0", 0f, pose.alpha, 0.01f)
                    }
                }

                prevRange = curRange
                prevPos = curPos
            }
        }
    }

    @Test
    fun onlyFrontCardShowsHeaderAndPeekingCardsShowNonOverlappingStrips() {
        val mNormal = VerticalCoverStackLayout.computeMetrics(1080f, 1800f, density = 3f, fontScale = 1.0f)
        val mLarge = VerticalCoverStackLayout.computeMetrics(1080f, 1800f, density = 3f, fontScale = 1.35f)
        assertTrue(mLarge.peekStripHeightPx > mNormal.peekStripHeightPx)

        // Exact title-row protrusion at d = +-1 and +-2
        val bFront = VerticalCoverStackLayout.computeRenderedBounds(2, 2.0f, 1080f, 1800f, mNormal)
        val bAbove1 = VerticalCoverStackLayout.computeRenderedBounds(1, 2.0f, 1080f, 1800f, mNormal)
        val bAbove2 = VerticalCoverStackLayout.computeRenderedBounds(0, 2.0f, 1080f, 1800f, mNormal)
        val bBelow1 = VerticalCoverStackLayout.computeRenderedBounds(3, 2.0f, 1080f, 1800f, mNormal)
        val bBelow2 = VerticalCoverStackLayout.computeRenderedBounds(4, 2.0f, 1080f, 1800f, mNormal)

        assertEquals(mNormal.peekStripHeightPx, bFront.top - bAbove1.top, 1.0f)
        assertEquals(mNormal.peekStripHeightPx, bAbove1.top - bAbove2.top, 1.0f)
        assertEquals(mNormal.peekStripHeightPx, bBelow1.bottom - bFront.bottom, 1.0f)
        assertEquals(mNormal.peekStripHeightPx, bBelow2.bottom - bBelow1.bottom, 1.0f)

        // Front header and peek strips never overlap at any fractional scroll position
        var p = 0f
        while (p <= 4f) {
            for (idx in 0..4) {
                val fh = VerticalCoverStackLayout.frontHeaderAlpha(idx, p)
                val tp = VerticalCoverStackLayout.topPeekLabelAlpha(idx, p)
                val bp = VerticalCoverStackLayout.bottomPeekLabelAlpha(idx, p)
                assertEquals(0f, fh * tp, 0.001f)
                assertEquals(0f, fh * bp, 0.001f)
                assertEquals(0f, tp * bp, 0.001f)
            }
            p += 0.05f
        }

        // At integer scroll=2: back cards are fully covered and show top (0,1) or bottom (3,4) strips
        assertEquals(1f, VerticalCoverStackLayout.frontHeaderAlpha(2, 2.0f), 0.001f)
        assertEquals(0f, VerticalCoverStackLayout.backCoverAlpha(2, 2.0f), 0.001f)
        for (idx in listOf(0, 1)) {
            assertEquals(1f, VerticalCoverStackLayout.topPeekLabelAlpha(idx, 2.0f), 0.001f)
            assertEquals(0f, VerticalCoverStackLayout.bottomPeekLabelAlpha(idx, 2.0f), 0.001f)
            assertEquals(1f, VerticalCoverStackLayout.backCoverAlpha(idx, 2.0f), 0.001f)
        }
        for (idx in listOf(3, 4)) {
            assertEquals(1f, VerticalCoverStackLayout.bottomPeekLabelAlpha(idx, 2.0f), 0.001f)
            assertEquals(0f, VerticalCoverStackLayout.topPeekLabelAlpha(idx, 2.0f), 0.001f)
            assertEquals(1f, VerticalCoverStackLayout.backCoverAlpha(idx, 2.0f), 0.001f)
        }
    }

    @Test
    fun sidewaysDismissMatchesDistanceAndVelocityThresholds() {
        assertFalse(VerticalCoverStackLayout.shouldDismissSideways(80f, 100f, thresholdPx = 270f))
        assertTrue(VerticalCoverStackLayout.shouldDismissSideways(280f, 0f, thresholdPx = 270f))
        assertTrue(VerticalCoverStackLayout.shouldDismissSideways(-280f, 0f, thresholdPx = 270f))
        assertTrue(VerticalCoverStackLayout.shouldDismissSideways(40f, 1_300f, thresholdPx = 270f))
        assertTrue(VerticalCoverStackLayout.shouldDismissSideways(-40f, -1_300f, thresholdPx = 270f))
    }
}
