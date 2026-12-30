// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VerticalTabStackLayoutTest {
    @Test
    fun pitchAlwaysExceedsHeaderHeightAcrossLargeFontAndLandscape() {
        val portraitNormal = VerticalTabStackLayout.computeMetrics(1080f, 1900f, 3f, fontScale = 1.0f)
        assertTrue(portraitNormal.restPitchPx > portraitNormal.headerHeightPx)

        val portraitLarge = VerticalTabStackLayout.computeMetrics(1080f, 1900f, 3f, fontScale = 1.4f)
        assertTrue(portraitLarge.restPitchPx > portraitLarge.headerHeightPx)

        val landscapeLarge = VerticalTabStackLayout.computeMetrics(2400f, 760f, 3f, fontScale = 1.3f)
        assertTrue(landscapeLarge.restPitchPx > landscapeLarge.headerHeightPx)
        assertTrue(landscapeLarge.cardHeightPx < 760f)
    }

    @Test
    fun scrollForTabPositionsFirstMiddleAndLastCleanly() {
        val m = VerticalTabStackLayout.computeMetrics(1080f, 1800f, 3f, 1.0f)
        val maxScroll = VerticalTabStackLayout.maxScrollPx(30, m, 1800f)
        assertEquals(0f, VerticalTabStackLayout.scrollForTab(0, 30, m, 1800f), 0.1f)
        assertEquals(maxScroll, VerticalTabStackLayout.scrollForTab(29, 30, m, 1800f), 0.1f)

        val midScroll = VerticalTabStackLayout.scrollForTab(15, 30, m, 1800f)
        assertTrue(midScroll > 0f && midScroll < maxScroll)
    }

    @Test
    fun visibleIndexRangeVirtualizesLargeTabCounts() {
        val m = VerticalTabStackLayout.computeMetrics(1080f, 1800f, 3f, 1.0f)
        val scroll = VerticalTabStackLayout.scrollForTab(25, 35, m, 1800f)
        val visible = VerticalTabStackLayout.visibleIndexRange(35, scroll, 1800f, m, overscan = 2)
        assertTrue(visible.first > 0)
        assertTrue(visible.last <= 34)
        assertTrue("Expected virtualized slice, got ${visible.count()}", visible.count() < 20)
    }

    @Test
    fun spreadAndDepthScaleRespectReduceMotion() {
        val m = VerticalTabStackLayout.computeMetrics(1080f, 1800f, 3f, 1.0f)
        val pose = VerticalTabStackLayout.MutableCardPose()

        VerticalTabStackLayout.computeCardPoseInto(0, 0f, spreadFactor = 1f, 1800f, m, reduceMotion = true, pose)
        assertEquals(m.topPadPx, pose.translationYPx, 0.01f)
        assertEquals(1f, pose.scale, 0.001f)

        val restPose = VerticalTabStackLayout.MutableCardPose()
        val spreadPose = VerticalTabStackLayout.MutableCardPose()
        VerticalTabStackLayout.computeCardPoseInto(2, 0f, spreadFactor = 0f, 1800f, m, reduceMotion = false, restPose)
        VerticalTabStackLayout.computeCardPoseInto(2, 0f, spreadFactor = 1f, 1800f, m, reduceMotion = false, spreadPose)
        assertTrue(spreadPose.translationYPx != restPose.translationYPx)
        assertTrue(restPose.scale in 0.94f..1.0f)
    }
}
