// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.components

import kotlin.math.abs

/**
 * Pure state machine governing scroll-driven auto-hide/reveal of the floating pill.
 * Hides after [hideThresholdPx] (~24dp) of downward scroll and reveals after
 * [revealThresholdPx] (~12dp) of upward scroll, at scroll top, or when UI/keyboard blocks hiding.
 */
class PillAutoHideController(
    private val hideThresholdPx: Float,
    private val revealThresholdPx: Float,
) {
    var isHidden: Boolean = false
        private set

    var scrollY: Int = 0
        private set

    private var accumulatedDy: Float = 0f

    fun onScrollY(
        newScrollY: Int,
        enabled: Boolean,
        blockedByUi: Boolean,
    ): Boolean {
        val prevY = scrollY
        scrollY = newScrollY.coerceAtLeast(0)

        if (!enabled || blockedByUi || scrollY <= 0) {
            isHidden = false
            accumulatedDy = 0f
            return isHidden
        }

        val dy = (scrollY - prevY).toFloat()
        if (abs(dy) < 0.5f) return isHidden

        // Reset accumulator on direction reversal so small jitter doesn't carry over.
        if ((dy > 0f && accumulatedDy < 0f) || (dy < 0f && accumulatedDy > 0f)) {
            accumulatedDy = 0f
        }
        accumulatedDy += dy

        if (!isHidden && accumulatedDy >= hideThresholdPx) {
            isHidden = true
            accumulatedDy = 0f
        } else if (isHidden && accumulatedDy <= -revealThresholdPx) {
            isHidden = false
            accumulatedDy = 0f
        }
        return isHidden
    }

    fun reveal() {
        isHidden = false
        accumulatedDy = 0f
    }

    fun resetForTabOrNavigation(initialScrollY: Int = 0) {
        scrollY = initialScrollY.coerceAtLeast(0)
        isHidden = false
        accumulatedDy = 0f
    }
}

/**
 * Pure state machine governing idle auto-hide of both the floating media mini-player and
 * the main floating pill bar while media is actively playing, revealing only when the user
 * clicks/taps on the video viewport (or when playback pauses/stops or an overlay opens).
 */
class MediaChromeAutoHideController {
    var isHidden: Boolean = false
        private set

    fun syncState(
        mediaActive: Boolean,
        isPlaying: Boolean,
        blockedByUi: Boolean,
    ): Boolean {
        if (!mediaActive || !isPlaying || blockedByUi) {
            isHidden = false
        }
        return isHidden
    }

    fun onIdleTimeout(
        mediaActive: Boolean,
        isPlaying: Boolean,
        blockedByUi: Boolean,
    ): Boolean {
        if (mediaActive && isPlaying && !blockedByUi) {
            isHidden = true
        }
        return isHidden
    }

    fun onViewportTap(): Boolean {
        isHidden = false
        return isHidden
    }

    fun reset(): Boolean {
        isHidden = false
        return isHidden
    }
}
