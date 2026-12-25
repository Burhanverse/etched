// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.engineapi

/**
 * Centralized tunable thresholds and timings for pull-to-refresh.
 * Pure Kotlin constants (no Android or engine dependencies) so both
 * :engine-gecko touch gating and :core-ui resistance/animation use
 * identical numbers.
 */
object PullRefreshConfig {
    /** Extra vertical travel beyond system touchSlop before PTR can arm. */
    const val DEAD_ZONE_EXTRA_DP = 24f

    /** Minimum vertical-to-horizontal ratio (dy > |dx| * ratio) to confirm pull. */
    const val VERTICAL_INTENT_RATIO = 2.0f

    /** Total finger travel past dead zone required to reach the refresh trigger. */
    const val TRIGGER_FINGER_TRAVEL_DP = 200f

    /** Visual drag rate before reaching the trigger threshold (~0.4x finger travel). */
    const val DRAG_RATE_PRE_TRIGGER = 0.4f

    /** Heavier rubber-band drag rate beyond the trigger threshold. */
    const val DRAG_RATE_POST_TRIGGER = 0.15f

    /** Maximum extra visual travel beyond the trigger position. */
    const val MAX_OVERSHOOT_DP = 28f

    /** Resting Y offset of the indicator while actively refreshing. */
    const val HOLD_DP = 56f

    /** Indicator container diameter in dp. */
    const val CONTAINER_DP = 48f

    /** Minimum quiet window after an active scroll before a new DOWN can arm PTR. */
    const val FLING_COOLDOWN_MS = 180L

    /** Fallback side-edge exclusion width when system gesture insets are unavailable. */
    const val EDGE_EXCLUSION_FALLBACK_DP = 28f

    /** Minimum time the refreshing indicator stays visible. */
    const val MIN_REFRESH_MS = 500L

    /** Safety watchdog timeout for a refresh cycle. */
    const val MAX_REFRESH_MS = 15_000L

    /** Duration of the finishing fade-out animation. */
    const val FINISH_FADE_MS = 220L

    /** Spring damping ratio for release/cancel settle animations. */
    const val SETTLE_SPRING_DAMPING = 0.85f

    /** Spring stiffness for release/cancel settle animations. */
    const val SETTLE_SPRING_STIFFNESS = 380f
}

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
