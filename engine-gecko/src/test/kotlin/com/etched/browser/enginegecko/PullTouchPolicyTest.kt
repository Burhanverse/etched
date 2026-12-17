// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.enginegecko

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PullTouchPolicyTest {

    // PanZoomController constants (javap GV 162): HANDLED=1, HANDLED_CONTENT=2,
    // UNHANDLED=0, SCROLLABLE_FLAG_TOP=1, OVERSCROLL_FLAG_VERTICAL=2.
    @Test
    fun onlyHandledAtTopWithVerticalOverscrollIsEligible() {
        assertTrue(PullTouchPolicy.pageCannotScrollUp(1, 1, 2))
        // Content owns the touch (its own scroller / PTR / selection).
        assertFalse(PullTouchPolicy.pageCannotScrollUp(2, 1, 2))
        assertFalse(PullTouchPolicy.pageCannotScrollUp(0, 1, 2))
        // Can still scroll up: not at the top.
        assertFalse(PullTouchPolicy.pageCannotScrollUp(1, 0, 2))
        // Site opted out of browser PTR via overscroll-behavior.
        assertFalse(PullTouchPolicy.pageCannotScrollUp(1, 1, 0))
        assertFalse(PullTouchPolicy.pageCannotScrollUp(1, 1, 1))
    }

    @Test
    fun canConfirmPullTableIncludingTimeoutFallback() {
        val slop = 10f
        // Detail not yet arrived (async timeout path): scrollY==0 + downward confirms.
        assertTrue(PullTouchPolicy.canConfirmPull(60f, 0f, slop, null, null, scrollY = 0))
        // Not at top: never confirms, whatever the detail says.
        assertFalse(PullTouchPolicy.canConfirmPull(60f, 0f, slop, null, null, scrollY = 1))
        assertFalse(PullTouchPolicy.canConfirmPull(60f, 0f, slop, 1, 2, scrollY = 40))
        // Content handled the touch: page owns it.
        assertFalse(PullTouchPolicy.canConfirmPull(60f, 0f, slop, 2, 2, scrollY = 0))
        // Unhandled: page owns it.
        assertFalse(PullTouchPolicy.canConfirmPull(60f, 0f, slop, 0, 2, scrollY = 0))
        // Handled at top with vertical overscroll: confirms.
        assertTrue(PullTouchPolicy.canConfirmPull(60f, 0f, slop, 1, 2, scrollY = 0))
        // Handled but site opted out of browser PTR (no vertical overscroll flag).
        assertFalse(PullTouchPolicy.canConfirmPull(60f, 0f, slop, 1, 0, scrollY = 0))
        assertFalse(PullTouchPolicy.canConfirmPull(60f, 0f, slop, 1, 1, scrollY = 0))
        // Handled with unknown overscroll mask at scroll top: confirms.
        assertTrue(PullTouchPolicy.canConfirmPull(60f, 0f, slop, 1, null, scrollY = 0))
        // Slop/dominance still required on every path.
        assertFalse(PullTouchPolicy.canConfirmPull(5f, 0f, slop, null, null, scrollY = 0))
        assertFalse(PullTouchPolicy.canConfirmPull(60f, 60f, slop, null, null, scrollY = 0))
        assertFalse(PullTouchPolicy.canConfirmPull(-60f, 0f, slop, null, null, scrollY = 0))
    }

    @Test
    fun confirmRequiresDownwardDominantBeyondSlop() {
        assertTrue(PullTouchPolicy.shouldConfirmPull(dyFromDown = 40f, dxFromDown = 0f, touchSlopPx = 10f))
        assertFalse(PullTouchPolicy.shouldConfirmPull(dyFromDown = 5f, dxFromDown = 0f, touchSlopPx = 10f))
        assertFalse(PullTouchPolicy.shouldConfirmPull(dyFromDown = 40f, dxFromDown = 40f, touchSlopPx = 10f))
        assertFalse(PullTouchPolicy.shouldConfirmPull(dyFromDown = -40f, dxFromDown = 0f, touchSlopPx = 10f))
    }

    @Test
    fun handbackAndPageOwnedStarts() {
        assertTrue(PullTouchPolicy.shouldHandBack(0f))
        assertTrue(PullTouchPolicy.shouldHandBack(-10f))
        assertFalse(PullTouchPolicy.shouldHandBack(10f))
        assertTrue(PullTouchPolicy.isPageOwnedStart(dyFromDown = -30f, dxFromDown = 0f, touchSlopPx = 10f))
        assertTrue(PullTouchPolicy.isPageOwnedStart(dyFromDown = 20f, dxFromDown = 60f, touchSlopPx = 10f))
        assertFalse(PullTouchPolicy.isPageOwnedStart(dyFromDown = 60f, dxFromDown = 5f, touchSlopPx = 10f))
    }
}
