// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.components

import kotlin.math.abs

enum class PullRefreshPhase {
    IDLE,
    PULLING,
    ARMED,
    REFRESHING,
    CANCELLED,
}

data class PullRefreshUiState(
    val phase: PullRefreshPhase = PullRefreshPhase.IDLE,
    val pullDistancePx: Float = 0f,
    val progress: Float = 0f,
    val justArmed: Boolean = false,
)

/**
 * Pure state machine for pull-to-refresh gesture tracking.
 * Applies a 0.5x resistance curve, requires vertical downward pull from top without
 * page-content consumption, arms at [thresholdPx] (~72dp), and cancels cleanly on
 * horizontal scrolls or non-top overscroll.
 */
class PullToRefreshStateMachine(
    private val thresholdPx: Float,
    private val touchSlopPx: Float,
    private val resistance: Float = 0.5f,
    private val maxPullPx: Float = thresholdPx * 1.6f,
) {
    var uiState: PullRefreshUiState = PullRefreshUiState()
        private set

    fun onDown(canPullAtTop: Boolean, enabled: Boolean): PullRefreshUiState {
        if (uiState.phase == PullRefreshPhase.REFRESHING) {
            return uiState.copy(justArmed = false)
        }
        uiState = if (!enabled || !canPullAtTop) {
            PullRefreshUiState(phase = PullRefreshPhase.CANCELLED)
        } else {
            PullRefreshUiState(phase = PullRefreshPhase.IDLE)
        }
        return uiState
    }

    fun onMove(
        dxFromDown: Float,
        dyFromDown: Float,
        canPullAtTop: Boolean,
    ): PullRefreshUiState {
        val currentPhase = uiState.phase
        if (currentPhase == PullRefreshPhase.REFRESHING || currentPhase == PullRefreshPhase.CANCELLED) {
            uiState = uiState.copy(justArmed = false)
            return uiState
        }
        if (!canPullAtTop) {
            uiState = PullRefreshUiState(phase = PullRefreshPhase.CANCELLED)
            return uiState
        }

        // Before pulling starts, cancel if the user is scrolling up or swiping horizontally.
        if (currentPhase == PullRefreshPhase.IDLE) {
            if (dyFromDown < -touchSlopPx || abs(dxFromDown) * 1.5f >= dyFromDown.coerceAtLeast(0f) && abs(dxFromDown) > touchSlopPx) {
                uiState = PullRefreshUiState(phase = PullRefreshPhase.CANCELLED)
                return uiState
            }
            if (dyFromDown <= touchSlopPx) {
                return uiState
            }
        }

        val effectiveRaw = (dyFromDown - touchSlopPx).coerceAtLeast(0f)
        val pullDist = (effectiveRaw * resistance).coerceIn(0f, maxPullPx)
        val progress = (pullDist / thresholdPx).coerceIn(0f, 1.35f)
        val nextPhase = if (pullDist >= thresholdPx) PullRefreshPhase.ARMED else PullRefreshPhase.PULLING
        val justArmed = nextPhase == PullRefreshPhase.ARMED && currentPhase != PullRefreshPhase.ARMED

        uiState = PullRefreshUiState(
            phase = nextPhase,
            pullDistancePx = pullDist,
            progress = progress,
            justArmed = justArmed,
        )
        return uiState
    }

    /**
     * @return `true` if the gesture was armed and transitioned to [PullRefreshPhase.REFRESHING].
     */
    fun onRelease(): Boolean {
        if (uiState.phase == PullRefreshPhase.REFRESHING) return false
        return if (uiState.phase == PullRefreshPhase.ARMED) {
            uiState = PullRefreshUiState(
                phase = PullRefreshPhase.REFRESHING,
                pullDistancePx = thresholdPx * 0.72f,
                progress = 1f,
                justArmed = false,
            )
            true
        } else {
            uiState = PullRefreshUiState()
            false
        }
    }

    fun onCancel(): PullRefreshUiState {
        if (uiState.phase != PullRefreshPhase.REFRESHING) {
            uiState = PullRefreshUiState()
        }
        return uiState
    }

    fun onRefreshComplete() {
        uiState = PullRefreshUiState()
    }

    fun onTimeout() {
        if (uiState.phase == PullRefreshPhase.REFRESHING) {
            uiState = PullRefreshUiState()
        }
    }
}
