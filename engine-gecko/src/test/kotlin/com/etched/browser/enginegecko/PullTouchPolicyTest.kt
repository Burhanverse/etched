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
    fun canStartOnDownChecksEdgeScrollAndCooldown() {
        assertTrue(
            PullTouchPolicy.canStartOnDown(
                inEdge = false,
                scrollYAtDown = 0,
                nowMs = 1_000L,
                lastActiveScrollAtMs = 0L,
                gateAllowed = true,
            ),
        )
        assertFalse(
            PullTouchPolicy.canStartOnDown(
                inEdge = true,
                scrollYAtDown = 0,
                nowMs = 1_000L,
                lastActiveScrollAtMs = 0L,
                gateAllowed = true,
            ),
        )
        assertFalse(
            PullTouchPolicy.canStartOnDown(
                inEdge = false,
                scrollYAtDown = 12,
                nowMs = 1_000L,
                lastActiveScrollAtMs = 0L,
                gateAllowed = true,
            ),
        )
        // Inside mid-fling cooldown window.
        assertFalse(
            PullTouchPolicy.canStartOnDown(
                inEdge = false,
                scrollYAtDown = 0,
                nowMs = 1_100L,
                lastActiveScrollAtMs = 1_000L,
                gateAllowed = true,
            ),
        )
        // Past cooldown window.
        assertTrue(
            PullTouchPolicy.canStartOnDown(
                inEdge = false,
                scrollYAtDown = 0,
                nowMs = 1_200L,
                lastActiveScrollAtMs = 1_000L,
                gateAllowed = true,
            ),
        )
        assertFalse(
            PullTouchPolicy.canStartOnDown(
                inEdge = false,
                scrollYAtDown = 0,
                nowMs = 1_200L,
                lastActiveScrollAtMs = 0L,
                gateAllowed = false,
            ),
        )
    }

    @Test
    fun isDetailVetoedDetectsPageOwnedInnerScrollersAndOverscrollOptOut() {
        assertFalse(PullTouchPolicy.isDetailVetoed(null, null, null))
        assertFalse(PullTouchPolicy.isDetailVetoed(1, 1, 2))
        // Content handled / unhandled.
        assertTrue(PullTouchPolicy.isDetailVetoed(2, 1, 2))
        assertTrue(PullTouchPolicy.isDetailVetoed(0, 1, 2))
        // Inner scroller can still scroll up (SCROLLABLE_FLAG_TOP not set).
        assertTrue(PullTouchPolicy.isDetailVetoed(1, 0, 2))
        // overscroll-behavior: none / contain (OVERSCROLL_FLAG_VERTICAL not set).
        assertTrue(PullTouchPolicy.isDetailVetoed(1, 1, 0))
        assertTrue(PullTouchPolicy.isDetailVetoed(1, 1, 1))
    }

    @Test
    fun canConfirmPullRequiresNonNullDetailAtTopAndStrictVerticalIntent() {
        val deadZone = 50f
        // Missing detail never confirms.
        assertFalse(PullTouchPolicy.canConfirmPull(80f, 0f, deadZone, null, null, null, 0, 0))
        assertFalse(PullTouchPolicy.canConfirmPull(80f, 0f, deadZone, 1, null, 2, 0, 0))
        assertFalse(PullTouchPolicy.canConfirmPull(80f, 0f, deadZone, 1, 1, null, 0, 0))
        // Not at top at DOWN or now: never confirms.
        assertFalse(PullTouchPolicy.canConfirmPull(80f, 0f, deadZone, 1, 1, 2, 1, 0))
        assertFalse(PullTouchPolicy.canConfirmPull(80f, 0f, deadZone, 1, 1, 2, 0, 40))
        // Content handled / unhandled / inner scroller / overscroll opt-out: denied.
        assertFalse(PullTouchPolicy.canConfirmPull(80f, 0f, deadZone, 2, 1, 2, 0, 0))
        assertFalse(PullTouchPolicy.canConfirmPull(80f, 0f, deadZone, 0, 1, 2, 0, 0))
        assertFalse(PullTouchPolicy.canConfirmPull(80f, 0f, deadZone, 1, 0, 2, 0, 0))
        assertFalse(PullTouchPolicy.canConfirmPull(80f, 0f, deadZone, 1, 1, 0, 0, 0))
        // Handled at top with vertical overscroll and 2:1 downward travel past dead zone: confirms.
        assertTrue(PullTouchPolicy.canConfirmPull(80f, 0f, deadZone, 1, 1, 2, 0, 0))
        assertTrue(PullTouchPolicy.canConfirmPull(80f, 30f, deadZone, 1, 1, 2, 0, 0))
        // Within dead zone or < 2:1 vertical intent: denied.
        assertFalse(PullTouchPolicy.canConfirmPull(45f, 0f, deadZone, 1, 1, 2, 0, 0))
        assertFalse(PullTouchPolicy.canConfirmPull(80f, 45f, deadZone, 1, 1, 2, 0, 0))
        assertFalse(PullTouchPolicy.canConfirmPull(-80f, 0f, deadZone, 1, 1, 2, 0, 0))
    }

    @Test
    fun confirmRequiresDownwardDominantBeyondDeadZone() {
        assertTrue(PullTouchPolicy.shouldConfirmPull(dyFromDown = 60f, dxFromDown = 0f, deadZonePx = 40f))
        assertFalse(PullTouchPolicy.shouldConfirmPull(dyFromDown = 30f, dxFromDown = 0f, deadZonePx = 40f))
        // 60 > 35 * 2 is false (70), so rejected.
        assertFalse(PullTouchPolicy.shouldConfirmPull(dyFromDown = 60f, dxFromDown = 35f, deadZonePx = 40f))
        assertFalse(PullTouchPolicy.shouldConfirmPull(dyFromDown = -60f, dxFromDown = 0f, deadZonePx = 40f))
    }

    @Test
    fun handbackAndPageOwnedStarts() {
        assertTrue(PullTouchPolicy.shouldHandBack(0f))
        assertTrue(PullTouchPolicy.shouldHandBack(-10f))
        assertFalse(PullTouchPolicy.shouldHandBack(10f))
        assertTrue(PullTouchPolicy.isPageOwnedStart(dyFromDown = -30f, dxFromDown = 0f, touchSlopPx = 10f))
        assertTrue(PullTouchPolicy.isPageOwnedStart(dyFromDown = 20f, dxFromDown = 20f, touchSlopPx = 10f))
        assertFalse(PullTouchPolicy.isPageOwnedStart(dyFromDown = 60f, dxFromDown = 5f, touchSlopPx = 10f))
    }
}
