// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Tara Browser (https://github.com/Kjell6/Tara-Browser), GPL-3.0

package com.etched.browser.browser

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs

enum class SplitPane {
    PRIMARY,
    SECONDARY,
}

data class SplitViewState(
    val primaryTabId: String? = null,
    val secondaryTabId: String? = null,
    val focusedPane: SplitPane = SplitPane.PRIMARY,
    val ratio: Float = 0.5f,
) {
    val isActive: Boolean
        get() = primaryTabId != null && secondaryTabId != null && primaryTabId != secondaryTabId

    val focusedTabId: String?
        get() = when (focusedPane) {
            SplitPane.PRIMARY -> primaryTabId
            SplitPane.SECONDARY -> secondaryTabId
        }
}

object SplitGeometry {
    const val MIN_RATIO = 0.2f
    const val MAX_RATIO = 0.8f
    val SNAP_STOPS = listOf(1f / 3f, 0.5f, 2f / 3f)
    const val SNAP_DISTANCE = 0.05f

    fun clampRatio(ratio: Float): Float = ratio.coerceIn(MIN_RATIO, MAX_RATIO)

    fun snapRatio(ratio: Float): Float {
        val clamped = clampRatio(ratio)
        for (stop in SNAP_STOPS) {
            if (abs(clamped - stop) <= SNAP_DISTANCE) return stop
        }
        return clamped
    }
}

/**
 * Owns active Split View state (primary/secondary tab IDs, focused pane, divider ratio).
 * Automatically exits when either tab closes or when the active profile switches.
 */
class SplitViewController {
    private val _state = MutableStateFlow(SplitViewState())
    val state: StateFlow<SplitViewState> = _state.asStateFlow()

    fun enter(primaryTabId: String, secondaryTabId: String): Boolean {
        if (primaryTabId.isBlank() || secondaryTabId.isBlank() || primaryTabId == secondaryTabId) {
            return false
        }
        _state.value = SplitViewState(
            primaryTabId = primaryTabId,
            secondaryTabId = secondaryTabId,
            focusedPane = SplitPane.PRIMARY,
            ratio = 0.5f,
        )
        return true
    }

    fun exit() {
        if (!_state.value.isActive) return
        _state.value = SplitViewState()
    }

    fun focus(pane: SplitPane) {
        val cur = _state.value
        if (!cur.isActive || cur.focusedPane == pane) return
        _state.value = cur.copy(focusedPane = pane)
    }

    fun swap() {
        val cur = _state.value
        if (!cur.isActive) return
        _state.value = cur.copy(
            primaryTabId = cur.secondaryTabId,
            secondaryTabId = cur.primaryTabId,
            focusedPane = if (cur.focusedPane == SplitPane.PRIMARY) SplitPane.SECONDARY else SplitPane.PRIMARY,
            ratio = SplitGeometry.clampRatio(1f - cur.ratio),
        )
    }

    fun setRatio(ratio: Float) {
        val cur = _state.value
        if (!cur.isActive) return
        _state.value = cur.copy(ratio = SplitGeometry.clampRatio(ratio))
    }

    fun settleRatio() {
        val cur = _state.value
        if (!cur.isActive) return
        _state.value = cur.copy(ratio = SplitGeometry.snapRatio(cur.ratio))
    }

    fun onTabClosed(tabId: String) {
        val cur = _state.value
        if (cur.primaryTabId == tabId || cur.secondaryTabId == tabId) {
            exit()
        }
    }

    fun onProfileChanged() {
        exit()
    }
}
