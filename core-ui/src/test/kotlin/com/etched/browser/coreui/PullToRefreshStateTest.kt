// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui

import com.etched.browser.coreui.components.PullRefreshPhase
import com.etched.browser.coreui.components.PullToRefreshStateMachine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PullToRefreshStateTest {

    @Test
    fun pullsArmsTriggersRefreshAndCompletes() {
        val sm = PullToRefreshStateMachine(thresholdPx = 100f, touchSlopPx = 10f, resistance = 0.5f)
        assertEquals(PullRefreshPhase.IDLE, sm.uiState.phase)

        sm.onDown(canPullAtTop = true, enabled = true)
        val pulling = sm.onMove(dxFromDown = 0f, dyFromDown = 110f, canPullAtTop = true) // (110-10)*0.5 = 50px < 100
        assertEquals(PullRefreshPhase.PULLING, pulling.phase)
        assertFalse(pulling.justArmed)

        val armed = sm.onMove(dxFromDown = 0f, dyFromDown = 220f, canPullAtTop = true) // (220-10)*0.5 = 105px >= 100
        assertEquals(PullRefreshPhase.ARMED, armed.phase)
        assertTrue(armed.justArmed)

        // Subsequent move while armed does not re-fire justArmed
        val stillArmed = sm.onMove(dxFromDown = 0f, dyFromDown = 240f, canPullAtTop = true)
        assertEquals(PullRefreshPhase.ARMED, stillArmed.phase)
        assertFalse(stillArmed.justArmed)

        assertTrue(sm.onRelease())
        assertEquals(PullRefreshPhase.REFRESHING, sm.uiState.phase)

        sm.onRefreshComplete()
        assertEquals(PullRefreshPhase.IDLE, sm.uiState.phase)
    }

    @Test
    fun releaseBeforeThresholdCancelsWithoutRefreshing() {
        val sm = PullToRefreshStateMachine(thresholdPx = 100f, touchSlopPx = 10f, resistance = 0.5f)
        sm.onDown(canPullAtTop = true, enabled = true)
        sm.onMove(dxFromDown = 0f, dyFromDown = 90f, canPullAtTop = true)
        assertEquals(PullRefreshPhase.PULLING, sm.uiState.phase)

        assertFalse(sm.onRelease())
        assertEquals(PullRefreshPhase.IDLE, sm.uiState.phase)
    }

    @Test
    fun horizontalSwipeOrContentScrollCancelsGesture() {
        val sm = PullToRefreshStateMachine(thresholdPx = 100f, touchSlopPx = 10f, resistance = 0.5f)
        sm.onDown(canPullAtTop = true, enabled = true)
        val horiz = sm.onMove(dxFromDown = 40f, dyFromDown = 20f, canPullAtTop = true)
        assertEquals(PullRefreshPhase.CANCELLED, horiz.phase)
        assertFalse(sm.onRelease())

        // Non-top / content-consumed touch stays cancelled
        sm.onDown(canPullAtTop = false, enabled = true)
        val nonTop = sm.onMove(dxFromDown = 0f, dyFromDown = 250f, canPullAtTop = false)
        assertEquals(PullRefreshPhase.CANCELLED, nonTop.phase)
        assertFalse(sm.onRelease())
    }

    @Test
    fun timeoutEndsRefreshing() {
        val sm = PullToRefreshStateMachine(thresholdPx = 100f, touchSlopPx = 10f, resistance = 0.5f)
        sm.onDown(canPullAtTop = true, enabled = true)
        sm.onMove(dxFromDown = 0f, dyFromDown = 250f, canPullAtTop = true)
        assertTrue(sm.onRelease())
        assertEquals(PullRefreshPhase.REFRESHING, sm.uiState.phase)

        sm.onTimeout()
        assertEquals(PullRefreshPhase.IDLE, sm.uiState.phase)
    }
}
