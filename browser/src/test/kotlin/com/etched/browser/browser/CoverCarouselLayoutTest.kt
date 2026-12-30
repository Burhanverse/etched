// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CoverCarouselLayoutTest {

    private val w = 900f
    private val pitch = CoverCarouselLayout.cardPitchPx(w)

    @Test
    fun focusedCardIsCenteredFullScaleNoDim() {
        val pose = CoverCarouselLayout.pose(2, 2f, w, rtl = false)
        assertEquals(0f, pose.translationXPx, 0.001f)
        assertEquals(1f, pose.scale, 0.001f)
        assertEquals(1f, pose.alpha, 0.001f)
        assertEquals(0f, pose.dimAlpha, 0.001f)
        assertEquals(0f, pose.zIndex, 0.001f)
        assertEquals(w, pose.visibleStripPx, 0.001f)
    }

    @Test
    fun scaleCurveHitsTargetMilestonesSmoothly() {
        val p0 = CoverCarouselLayout.pose(2, 2f, w, rtl = false)
        val p1 = CoverCarouselLayout.pose(3, 2f, w, rtl = false)
        val p2 = CoverCarouselLayout.pose(4, 2f, w, rtl = false)
        assertEquals(1.0f, p0.scale, 0.001f)
        assertEquals(0.92f, p1.scale, 0.002f)
        assertEquals(0.86f, p2.scale, 0.002f)
        assertTrue(p2.scale < p1.scale && p1.scale < p0.scale)
    }

    @Test
    fun neighborsPeekWithin14To18PercentAndCompressFarther() {
        val right1 = CoverCarouselLayout.pose(3, 2f, w, rtl = false)
        val right2 = CoverCarouselLayout.pose(4, 2f, w, rtl = false)
        val neighborW = w * right1.scale
        val peekFraction = right1.visibleStripPx / neighborW
        assertTrue("peek fraction $peekFraction should be in 0.14..0.18", peekFraction in 0.14f..0.18f)
        assertEquals(1f, right1.alpha, 0.001f)
        assertEquals(0f, right1.dimAlpha, 0.001f)
        assertTrue(right1.zIndex < 0f)
        // Farther card compresses: delta(1->2) < delta(0->1)
        val step01 = right1.translationXPx
        val step12 = right2.translationXPx - right1.translationXPx
        assertTrue("step12 ($step12) must be smaller than step01 ($step01)", step12 < step01)

        val left1 = CoverCarouselLayout.pose(1, 2f, w, rtl = false)
        assertEquals(-right1.translationXPx, left1.translationXPx, 0.001f)
        assertEquals(right1.visibleStripPx, left1.visibleStripPx, 0.001f)
    }

    @Test
    fun fractionalScrollInterpolatesContinuously() {
        val a = CoverCarouselLayout.pose(3, 2.25f, w, rtl = false)
        val b = CoverCarouselLayout.pose(3, 2.75f, w, rtl = false)
        assertTrue(b.translationXPx < a.translationXPx)
        assertTrue(b.scale > a.scale)
        assertEquals(1f, b.alpha, 0.001f)
        assertTrue(b.zIndex > a.zIndex)
    }

    @Test
    fun rtlMirrorsTranslationAndPreservesSymmetricVisibleStrip() {
        val ltr = CoverCarouselLayout.pose(3, 2f, w, rtl = false)
        val rtlPose = CoverCarouselLayout.pose(3, 2f, w, rtl = true)
        assertEquals(-ltr.translationXPx, rtlPose.translationXPx, 0.001f)
        assertEquals(ltr.scale, rtlPose.scale, 0.001f)
        assertEquals(ltr.visibleStripPx, rtlPose.visibleStripPx, 0.001f)
    }

    @Test
    fun reduceMotionUsesSimpleSlideAndCrossfadeWithoutScaleOrDim() {
        val center = CoverCarouselLayout.pose(2, 2f, w, rtl = false, reduceMotion = true)
        val side = CoverCarouselLayout.pose(3, 2f, w, rtl = false, reduceMotion = true)
        val mid = CoverCarouselLayout.pose(3, 2.4f, w, rtl = false, reduceMotion = true)
        assertEquals(0f, center.translationXPx, 0.001f)
        assertEquals(1f, side.scale, 0.001f)
        assertEquals(0f, side.dimAlpha, 0.001f)
        assertEquals(pitch, side.translationXPx, 0.001f)
        assertEquals(0f, side.alpha, 0.001f)
        assertEquals(0.4f, mid.alpha, 0.001f)
    }

    @Test
    fun computePoseIntoMatchesImmutablePose() {
        val out = CoverCarouselLayout.MutablePose()
        CoverCarouselLayout.computePoseInto(
            index = 3,
            scrollPosition = 2.3f,
            focusedWidthPx = w,
            cardPitchPx = pitch,
            rtl = true,
            reduceMotion = false,
            out = out,
        )
        val imm = CoverCarouselLayout.pose(3, 2.3f, w, rtl = true)
        assertEquals(imm.translationXPx, out.translationXPx, 0.0001f)
        assertEquals(imm.scale, out.scale, 0.0001f)
        assertEquals(imm.alpha, out.alpha, 0.0001f)
        assertEquals(imm.dimAlpha, out.dimAlpha, 0.0001f)
        assertEquals(imm.zIndex, out.zIndex, 0.0001f)
        assertEquals(imm.visibleStripPx, out.visibleStripPx, 0.0001f)
    }

    @Test
    fun visibilityWindowCapsAtTwoToThreePerSide() {
        assertTrue(CoverCarouselLayout.isVisible(4, 2f))
        assertFalse(CoverCarouselLayout.isVisible(5, 2f))
        assertFalse(CoverCarouselLayout.isVisible(0, 5f))
        assertTrue(CoverCarouselLayout.isVisible(5, 5f))
    }

    @Test
    fun labelStripsNeverOverlapFocusedZone() {
        val pos = 2f
        for (index in 0..4) {
            val pose = CoverCarouselLayout.pose(index, pos, w, rtl = false)
            val rightEdge = pose.translationXPx + w * pose.scale / 2f
            val leftEdge = pose.translationXPx - w * pose.scale / 2f
            when (index) {
                1 -> assertTrue(
                    "left neighbor strip must end at focus edge",
                    kotlin.math.abs((leftEdge + pose.visibleStripPx) - (-w / 2f)) < 1f,
                )
                3 -> assertTrue(
                    "right neighbor strip must start at focus edge",
                    kotlin.math.abs((rightEdge - pose.visibleStripPx) - (w / 2f)) < 1f,
                )
                else -> assertTrue(
                    "strip $index bounded by card width",
                    pose.visibleStripPx in 0f..(w * pose.scale),
                )
            }
        }
    }

    @Test
    fun dismissThresholdAndVelocityRules() {
        val th = 240f
        assertTrue(CoverCarouselLayout.shouldDismiss(-240f, 0f, th))
        assertFalse(CoverCarouselLayout.shouldDismiss(-239f, 0f, th))
        assertTrue(CoverCarouselLayout.shouldDismiss(-60f, -1500f, th))
        assertFalse(CoverCarouselLayout.shouldDismiss(60f, -1500f, th))
        assertFalse(CoverCarouselLayout.shouldDismiss(-60f, -500f, th))
    }

    @Test
    fun cardSizeFillsFreeHeightAndCapsWidthByAspect() {
        val (w1, h1) = CoverCarouselLayout.focusedCardSizePx(1080f, 1900f, 76f)
        assertEquals(1900f * 0.90f - 76f, h1, 0.001f)
        assertEquals(h1 * CoverCarouselLayout.THUMB_ASPECT, w1, 0.001f)
        val (w2, h2) = CoverCarouselLayout.focusedCardSizePx(500f, 4000f, 76f)
        assertEquals(500f * CoverCarouselLayout.MAX_WIDTH_FRACTION, w2, 0.001f)
        assertEquals(w2 / CoverCarouselLayout.THUMB_ASPECT, h2, 0.001f)
        val (w3, h3) = CoverCarouselLayout.focusedCardSizePx(2400f, 800f, 76f)
        assertEquals(800f * 0.90f - 76f, h3, 0.001f)
        assertTrue(w3 <= 2400f * CoverCarouselLayout.MAX_WIDTH_FRACTION)
    }

    @Test
    fun singleTabCounts() {
        val pose = CoverCarouselLayout.pose(0, 0f, w, rtl = false)
        assertEquals(0f, pose.translationXPx, 0.001f)
        assertEquals(0, CoverCarouselLayout.nearestIndex(0.4f, 1))
    }

    @Test
    fun labelAlphaShowsOnlyFrontCardAndFadesNeighborsSmoothly() {
        assertEquals(1f, CoverCarouselLayout.labelAlpha(2, 2f), 0.001f)
        assertEquals(0.5f, CoverCarouselLayout.labelAlpha(2, 2f + CoverCarouselLayout.LABEL_FADE_END_DISTANCE * 0.5f), 0.001f)
        assertEquals(0f, CoverCarouselLayout.labelAlpha(2, 2f + CoverCarouselLayout.LABEL_FADE_END_DISTANCE), 0.001f)
        assertEquals(0f, CoverCarouselLayout.labelAlpha(1, 2f), 0.001f)
        assertEquals(0f, CoverCarouselLayout.labelAlpha(3, 2f), 0.001f)
        assertEquals(0f, CoverCarouselLayout.labelAlpha(0, 2f), 0.001f)
        assertEquals(1f, CoverCarouselLayout.labelAlpha(0, 0f), 0.001f)
        assertEquals(1f, CoverCarouselLayout.labelAlpha(14, 14f), 0.001f)
        assertEquals(0f, CoverCarouselLayout.labelAlpha(13, 14f), 0.001f)
    }
}
