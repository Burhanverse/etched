// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Tara Browser (https://github.com/Kjell6/Tara-Browser), GPL-3.0

package com.etched.browser.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SplitViewControllerTest {

    @Test
    fun enterSwapFocusAndExitLifecycle() {
        val ctrl = SplitViewController()
        assertFalse(ctrl.state.value.isActive)
        assertFalse(ctrl.enter("t1", "t1"))

        assertTrue(ctrl.enter("t1", "t2"))
        assertTrue(ctrl.state.value.isActive)
        assertEquals("t1", ctrl.state.value.focusedTabId)

        ctrl.focus(SplitPane.SECONDARY)
        assertEquals("t2", ctrl.state.value.focusedTabId)

        ctrl.swap()
        assertEquals("t2", ctrl.state.value.primaryTabId)
        assertEquals("t1", ctrl.state.value.secondaryTabId)
        assertEquals(SplitPane.PRIMARY, ctrl.state.value.focusedPane)

        ctrl.onTabClosed("t1")
        assertFalse(ctrl.state.value.isActive)
    }

    @Test
    fun ratioClampsAndSnapsToStops() {
        val ctrl = SplitViewController()
        ctrl.enter("t1", "t2")

        ctrl.setRatio(0.05f)
        assertEquals(SplitGeometry.MIN_RATIO, ctrl.state.value.ratio, 0.0001f)

        ctrl.setRatio(0.95f)
        assertEquals(SplitGeometry.MAX_RATIO, ctrl.state.value.ratio, 0.0001f)

        ctrl.setRatio(0.48f)
        ctrl.settleRatio()
        assertEquals(0.5f, ctrl.state.value.ratio, 0.0001f)

        ctrl.onProfileChanged()
        assertFalse(ctrl.state.value.isActive)
    }
}
