// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.enginegecko

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PullTouchPolicyTest {

    // PanZoomController constants (javap GV 162): UNHANDLED=0, HANDLED=1,
    // HANDLED_CONTENT=2, IGNORED=3, SCROLLABLE_FLAG_TOP=1,
    // SCROLLABLE_FLAG_BOTTOM=4, OVERSCROLL_FLAG_VERTICAL=2.
    @Test
    fun onlyNotContentHandledAtTopWithVerticalOverscrollIsEligible() {
        // Long page at top (logged: handled=1, scrollable=4, overscroll=3).
        assertTrue(PullTouchPolicy.canOverscrollTop(1, 4, 3))
        // Short non-scrollable page (logged: handled=0, scrollable=0, overscroll=3).
        assertTrue(PullTouchPolicy.canOverscrollTop(0, 0, 3))
        // Content owns the touch (inner scroller / map preventDefault).
        assertFalse(PullTouchPolicy.canOverscrollTop(2, 5, 3))
        assertFalse(PullTouchPolicy.canOverscrollTop(2, 0, 0))
        assertFalse(PullTouchPolicy.canOverscrollTop(3, 0, 3))
        // SCROLLABLE_FLAG_TOP set (1): can still scroll up (mid-page or inner scroller).
        assertFalse(PullTouchPolicy.canOverscrollTop(1, 5, 3))
        assertFalse(PullTouchPolicy.canOverscrollTop(1, 1, 2))
        // Site opted out of vertical overscroll (logged: overscroll=1 or 0).
        assertFalse(PullTouchPolicy.canOverscrollTop(1, 4, 1))
        assertFalse(PullTouchPolicy.canOverscrollTop(1, 0, 0))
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
        // Pending (null) detail must NOT veto so async callbacks can arrive.
        assertFalse(PullTouchPolicy.isDetailVetoed(null, null, null))
        // Logged long page at top (1, 4, 3) and short page (0, 0, 3): not vetoed.
        assertFalse(PullTouchPolicy.isDetailVetoed(1, 4, 3))
        assertFalse(PullTouchPolicy.isDetailVetoed(0, 0, 3))
        // Content handled / ignored (inner scroller, map preventDefault).
        assertTrue(PullTouchPolicy.isDetailVetoed(2, 5, 3))
        assertTrue(PullTouchPolicy.isDetailVetoed(2, 0, 0))
        assertTrue(PullTouchPolicy.isDetailVetoed(3, 0, 3))
        // Mid-page scroll (logged: 1, 5, 3): SCROLLABLE_FLAG_TOP set -> vetoed.
        assertTrue(PullTouchPolicy.isDetailVetoed(1, 5, 3))
        // overscroll-behavior-y: none (logged: 1, 4, 1) -> vetoed.
        assertTrue(PullTouchPolicy.isDetailVetoed(1, 4, 1))
        assertTrue(PullTouchPolicy.isDetailVetoed(1, 0, 0))
    }

    @Test
    fun canConfirmPullWithLoggedDeviceTuplesAndPendingNull() {
        val deadZone = 50f
        // Pending (null) detail: does not confirm yet, but isDetailVetoed stays false.
        assertFalse(PullTouchPolicy.isDetailVetoed(null, null, null))
        assertFalse(PullTouchPolicy.canConfirmPull(80f, 0f, deadZone, null, null, null, 0, 0))
        assertFalse(PullTouchPolicy.canConfirmPull(80f, 0f, deadZone, 1, null, 3, 0, 0))
        assertFalse(PullTouchPolicy.canConfirmPull(80f, 0f, deadZone, 1, 4, null, 0, 0))
        // Late arrival of logged long-page (1, 4, 3) or short-page (0, 0, 3) tuple: confirms.
        assertTrue(PullTouchPolicy.canConfirmPull(80f, 0f, deadZone, 1, 4, 3, 0, 0))
        assertTrue(PullTouchPolicy.canConfirmPull(80f, 30f, deadZone, 0, 0, 3, 0, 0))
        // Not at top at DOWN or now: never confirms.
        assertFalse(PullTouchPolicy.canConfirmPull(80f, 0f, deadZone, 1, 4, 3, 1, 0))
        assertFalse(PullTouchPolicy.canConfirmPull(80f, 0f, deadZone, 1, 4, 3, 0, 40))
        // Logged mid-page (1, 5, 3), inner scroller (2, 5, 3), map (2, 0, 0), overscroll-none (1, 4, 1): denied.
        assertFalse(PullTouchPolicy.canConfirmPull(80f, 0f, deadZone, 1, 5, 3, 0, 0))
        assertFalse(PullTouchPolicy.canConfirmPull(80f, 0f, deadZone, 2, 5, 3, 0, 0))
        assertFalse(PullTouchPolicy.canConfirmPull(80f, 0f, deadZone, 2, 0, 0, 0, 0))
        assertFalse(PullTouchPolicy.canConfirmPull(80f, 0f, deadZone, 1, 4, 1, 0, 0))
        // Within dead zone or < 2:1 vertical intent: denied.
        assertFalse(PullTouchPolicy.canConfirmPull(45f, 0f, deadZone, 1, 4, 3, 0, 0))
        assertFalse(PullTouchPolicy.canConfirmPull(80f, 45f, deadZone, 1, 4, 3, 0, 0))
        assertFalse(PullTouchPolicy.canConfirmPull(-80f, 0f, deadZone, 1, 4, 3, 0, 0))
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
