// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.engineapi

/**
 * Bridge for the pull-to-refresh touch stream between the engine view
 * (which owns the raw MotionEvents and GeckoView's PanZoom touch results)
 * and the UI layer (which owns eligibility gates, the state machine and
 * the indicator). Implemented by the browser shell; driven by the
 * GeckoView touch handling. All distances are raw finger travel in px
 * from the initial DOWN point.
 */
interface PullGestureHandler {

    /**
     * Called on ACTION_DOWN. Return true only when pull-to-refresh may
     * consider this gesture (setting on, reloadable page, no overlay,
     * fullscreen, PiP, find-in-page, editing or keyboard state).
     */
    fun onPullDown(): Boolean

    /** The gesture was confirmed as a pull and the touch stream was taken over. */
    fun onPullConfirmed()

    /** Finger moved [dyFromDownPx] from DOWN while the pull owns the stream. */
    fun onPullProgress(dyFromDownPx: Float)

    /** Finger lifted after takeover; [dyFromDownPx] is the final travel. */
    fun onPullReleased(dyFromDownPx: Float)

    /** Takeover ended without a release (reversal handoff, multi-touch, cancel). */
    fun onPullCancelled()
}
