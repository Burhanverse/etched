// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui

import com.etched.browser.coreui.components.PillAutoHideController
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PillAutoHideStateTest {

    @Test
    fun hidesAfterDownwardThresholdAndRevealsAfterUpwardThreshold() {
        val ctrl = PillAutoHideController(hideThresholdPx = 72f, revealThresholdPx = 36f)
        assertFalse(ctrl.isHidden)

        // Below 72px downward: stays visible
        ctrl.onScrollY(40, enabled = true, blockedByUi = false)
        assertFalse(ctrl.isHidden)

        // Crosses 72px downward: hides
        ctrl.onScrollY(80, enabled = true, blockedByUi = false)
        assertTrue(ctrl.isHidden)

        // Small 20px upward scroll: stays hidden
        ctrl.onScrollY(60, enabled = true, blockedByUi = false)
        assertTrue(ctrl.isHidden)

        // Crosses 36px upward: reveals
        ctrl.onScrollY(40, enabled = true, blockedByUi = false)
        assertFalse(ctrl.isHidden)
    }

    @Test
    fun directionReversalResetsAccumulatorAndTopAlwaysReveals() {
        val ctrl = PillAutoHideController(hideThresholdPx = 72f, revealThresholdPx = 36f)
        ctrl.onScrollY(60, enabled = true, blockedByUi = false)
        assertFalse(ctrl.isHidden)

        // Reverse up, then down 50px: should not hide because accumulator reset
        ctrl.onScrollY(50, enabled = true, blockedByUi = false)
        ctrl.onScrollY(100, enabled = true, blockedByUi = false)
        assertFalse(ctrl.isHidden)

        // Continue down another 30px -> hides
        ctrl.onScrollY(130, enabled = true, blockedByUi = false)
        assertTrue(ctrl.isHidden)

        // Scroll back to top (scrollY == 0) -> reveals immediately
        ctrl.onScrollY(0, enabled = true, blockedByUi = false)
        assertFalse(ctrl.isHidden)
    }

    @Test
    fun uiBlockOrDisabledRevealsAndPreventsHiding() {
        val ctrl = PillAutoHideController(hideThresholdPx = 72f, revealThresholdPx = 36f)
        ctrl.onScrollY(120, enabled = true, blockedByUi = false)
        assertTrue(ctrl.isHidden)

        // Keyboard / sheet / omnibox / find bar opens -> reveals
        ctrl.onScrollY(140, enabled = true, blockedByUi = true)
        assertFalse(ctrl.isHidden)

        // Disabled -> stays visible
        ctrl.onScrollY(300, enabled = false, blockedByUi = false)
        assertFalse(ctrl.isHidden)
    }

    @Test
    fun resetWithInitialScrollYDoesNotFalselyHideOnTabSwitch() {
        val ctrl = PillAutoHideController(hideThresholdPx = 72f, revealThresholdPx = 36f)
        ctrl.resetForTabOrNavigation(initialScrollY = 1200)
        assertFalse(ctrl.isHidden)

        // Switching to a tab already scrolled to 1200 must keep pill visible until downward delta >= 72
        ctrl.onScrollY(1200, enabled = true, blockedByUi = false)
        assertFalse(ctrl.isHidden)

        ctrl.onScrollY(1280, enabled = true, blockedByUi = false)
        assertTrue(ctrl.isHidden)
    }

    @Test
    fun overviewRoundTripAndPullToRefreshKeepReservationVisible() {
        val ctrl = PillAutoHideController(hideThresholdPx = 72f, revealThresholdPx = 36f)
        ctrl.onScrollY(1200, enabled = true, blockedByUi = false)
        assertTrue(ctrl.isHidden)

        // Entering tab overview sets blockedByUi=true -> pill reveals; returning at same scrollY stays visible
        ctrl.onScrollY(1200, enabled = true, blockedByUi = true)
        assertFalse(ctrl.isHidden)
        ctrl.onScrollY(1200, enabled = true, blockedByUi = false)
        assertFalse(ctrl.isHidden)

        // Fast downward fling then immediate upward reversal reveals cleanly
        ctrl.onScrollY(1500, enabled = true, blockedByUi = false)
        assertTrue(ctrl.isHidden)
        ctrl.onScrollY(1460, enabled = true, blockedByUi = false)
        assertFalse(ctrl.isHidden)

        // Short page / scroll top + pull-to-refresh reveal keeps visible
        ctrl.onScrollY(0, enabled = true, blockedByUi = false)
        ctrl.reveal()
        assertFalse(ctrl.isHidden)
    }
}
