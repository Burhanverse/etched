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
}
