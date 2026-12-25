// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.components

import com.etched.browser.engineapi.PullRefreshConfig
import kotlin.math.exp

/** Named pull-to-refresh dimensions (dp), converted to px by the shell. */
object PullRefreshLayout {
    /** Raw finger travel (past dead zone) that arms a refresh. */
    const val TRIGGER_DP = PullRefreshConfig.TRIGGER_FINGER_TRAVEL_DP

    /** Visual travel at the trigger threshold (TRIGGER_DP * pre-trigger drag rate). */
    const val TRIGGER_VISUAL_DP = PullRefreshConfig.TRIGGER_FINGER_TRAVEL_DP * PullRefreshConfig.DRAG_RATE_PRE_TRIGGER

    /** Maximum extra visual travel beyond the trigger threshold. */
    const val MAX_OVERSHOOT_DP = PullRefreshConfig.MAX_OVERSHOOT_DP

    /** Indicator offset from its top anchor while refreshing. */
    const val HOLD_DP = PullRefreshConfig.HOLD_DP

    /** Indicator container size. */
    const val CONTAINER_DP = PullRefreshConfig.CONTAINER_DP

    const val MIN_REFRESH_MS = PullRefreshConfig.MIN_REFRESH_MS
    const val MAX_REFRESH_MS = PullRefreshConfig.MAX_REFRESH_MS

    /** Fade/scale-out duration after a finished refresh. */
    const val FINISH_FADE_MS = PullRefreshConfig.FINISH_FADE_MS
}

enum class PullRefreshPhase {
    IDLE,
    /** Gesture started and passed the gate; pull not yet confirmed (invisible). */
    TRACKING,
    PULLING,
    ARMED,
    REFRESHING,
    FINISHING,
    CANCELLED,
}

data class PullRefreshUiState(
    val phase: PullRefreshPhase = PullRefreshPhase.IDLE,
    /** Resisted (visual) pull distance in px. */
    val pullDistancePx: Float = 0f,
    /** 0..1 against the trigger threshold, drives the determinate indicator. */
    val progress: Float = 0f,
    val justArmed: Boolean = false,
)

/**
 * Pure pull-to-refresh state machine. The engine view owns the touch
 * stream and reports raw finger travel; this machine applies the
 * rubber-band resistance curve and the lifecycle rules:
 * IDLE -> TRACKING -> PULLING -> ARMED -> REFRESHING -> FINISHING -> IDLE.
 * Release below threshold or reversal past the start resets to IDLE;
 * navigation to a different page, tab switch (via onCancel) or timeout
 * cancels a refresh immediately. Pulling is ignored while REFRESHING or
 * FINISHING. A refresh stays visible at least [PullRefreshLayout.MIN_REFRESH_MS]
 * and at most [PullRefreshLayout.MAX_REFRESH_MS].
 */
class PullToRefreshStateMachine(
    private val triggerFingerTravelPx: Float,
    private val deadZonePx: Float = 0f,
    private val maxOvershootPx: Float = triggerFingerTravelPx * PullRefreshConfig.DRAG_RATE_POST_TRIGGER,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
) {
    var uiState: PullRefreshUiState = PullRefreshUiState()
        private set

    private val triggerVisualPx: Float = triggerFingerTravelPx * PullRefreshConfig.DRAG_RATE_PRE_TRIGGER
    private var refreshStartedAtMs: Long = -1L
    private var refreshUrl: String? = null
    private var finishRequested: Boolean = false
    private var armHapticFiredThisGesture: Boolean = false

    /**
     * Rubber-band resistance on finger travel past [deadZonePx]:
     * - Before [triggerFingerTravelPx]: ~0.4x linear drag rate.
     * - Past [triggerFingerTravelPx]: heavier ~0.15x initial slope
     *   asymptotically approaching [triggerVisualPx] + [maxOvershootPx].
     */
    fun resistedDistance(rawDyPx: Float): Float {
        if (triggerFingerTravelPx <= 0f) return 0f
        val effectiveDy = (rawDyPx - deadZonePx).coerceAtLeast(0f)
        if (effectiveDy <= 0f) return 0f
        if (effectiveDy <= triggerFingerTravelPx) {
            return effectiveDy * PullRefreshConfig.DRAG_RATE_PRE_TRIGGER
        }
        val excess = effectiveDy - triggerFingerTravelPx
        val extra = if (maxOvershootPx > 0f) {
            (maxOvershootPx * (1.0 - exp(-excess * PullRefreshConfig.DRAG_RATE_POST_TRIGGER / maxOvershootPx))).toFloat()
        } else {
            0f
        }
        return triggerVisualPx + extra
    }

    fun onDown(gateAllowed: Boolean): PullRefreshUiState {
        if (uiState.phase == PullRefreshPhase.REFRESHING || uiState.phase == PullRefreshPhase.FINISHING) {
            // Stale-state recovery: a refresh that never finished (load
            // state missed, tab switch raced the finish) must not reject
            // every future pull forever. Past the max duration, reset.
            val stale = refreshStartedAtMs >= 0L &&
                clockMs() - refreshStartedAtMs > PullRefreshLayout.MAX_REFRESH_MS
            if (!stale) {
                return uiState.copy(justArmed = false)
            }
            reset()
        }
        armHapticFiredThisGesture = false
        uiState = if (!gateAllowed) {
            PullRefreshUiState(phase = PullRefreshPhase.CANCELLED)
        } else {
            PullRefreshUiState(phase = PullRefreshPhase.TRACKING)
        }
        return uiState
    }

    fun onConfirmed(rawDyPx: Float): PullRefreshUiState {
        if (uiState.phase != PullRefreshPhase.TRACKING) return uiState.copy(justArmed = false)
        return applyPull(rawDyPx)
    }

    fun onProgress(rawDyPx: Float): PullRefreshUiState {
        val phase = uiState.phase
        if (phase == PullRefreshPhase.REFRESHING ||
            phase == PullRefreshPhase.FINISHING ||
            phase == PullRefreshPhase.CANCELLED ||
            phase == PullRefreshPhase.IDLE
        ) {
            return uiState.copy(justArmed = false)
        }
        if (rawDyPx <= 0f) {
            // Reversed past the start point: hand back, indicator springs away.
            uiState = PullRefreshUiState()
            return uiState
        }
        return applyPull(rawDyPx)
    }

    private fun applyPull(rawDyPx: Float): PullRefreshUiState {
        val effectiveDy = (rawDyPx - deadZonePx).coerceAtLeast(0f)
        val resisted = resistedDistance(rawDyPx)
        val progress = if (triggerFingerTravelPx > 0f) {
            (effectiveDy / triggerFingerTravelPx).coerceIn(0f, 1f)
        } else {
            0f
        }
        val armed = triggerFingerTravelPx > 0f && effectiveDy >= triggerFingerTravelPx
        val nextPhase = if (armed) PullRefreshPhase.ARMED else PullRefreshPhase.PULLING
        val justArmed = armed && !armHapticFiredThisGesture
        if (justArmed) {
            armHapticFiredThisGesture = true
        }
        uiState = PullRefreshUiState(
            phase = nextPhase,
            pullDistancePx = resisted,
            progress = progress,
            justArmed = justArmed,
        )
        return uiState
    }

    /**
     * Finger lifted. Returns true when armed and the refresh started;
     * [currentUrl] is remembered so a later navigation elsewhere cancels.
     */
    fun onRelease(rawDyPx: Float, currentUrl: String): Boolean {
        if (uiState.phase == PullRefreshPhase.REFRESHING || uiState.phase == PullRefreshPhase.FINISHING) {
            return false
        }
        // Recompute from the final travel so a stale ARMED cannot fire.
        if (uiState.phase == PullRefreshPhase.PULLING || uiState.phase == PullRefreshPhase.ARMED) {
            applyPull(rawDyPx.coerceAtLeast(0f))
        }
        return if (uiState.phase == PullRefreshPhase.ARMED) {
            refreshStartedAtMs = clockMs()
            refreshUrl = currentUrl
            finishRequested = false
            uiState = uiState.copy(
                phase = PullRefreshPhase.REFRESHING,
                pullDistancePx = triggerVisualPx,
                progress = 1f,
                justArmed = false,
            )
            true
        } else {
            uiState = PullRefreshUiState()
            false
        }
    }

    /**
     * Single idempotent reset to IDLE. Every exit path (completion,
     * timeout, error/stop, navigation, tab switch, cancel) funnels here
     * so no path can leave Refreshing/Finishing/Armed set. Safe to call
     * any number of times from any state.
     */
    fun reset(): PullRefreshUiState {
        uiState = PullRefreshUiState()
        refreshUrl = null
        finishRequested = false
        refreshStartedAtMs = -1L
        armHapticFiredThisGesture = false
        return uiState
    }

    /** External cancellation (tab switch, engine handback, page-owned start). */
    fun onCancel(): PullRefreshUiState = reset()

    /** Navigation observed: a different page than the refreshing one cancels immediately. */
    fun onNavigation(url: String): PullRefreshUiState {
        if ((uiState.phase == PullRefreshPhase.REFRESHING || uiState.phase == PullRefreshPhase.FINISHING) &&
            refreshUrl != null && url != refreshUrl
        ) {
            return onCancel()
        }
        return uiState
    }

    /**
     * Load finished. Moves to FINISHING once the minimum visible time has
     * elapsed; otherwise stays REFRESHING with the finish pending (the
     * shell calls [onTick] when the minimum elapses — no polling).
     */
    fun onLoadFinished(): PullRefreshUiState {
        if (uiState.phase != PullRefreshPhase.REFRESHING) return uiState
        finishRequested = true
        return maybeFinish(clockMs())
    }

    fun onTick(): PullRefreshUiState {
        if (uiState.phase != PullRefreshPhase.REFRESHING) return uiState
        if (clockMs() - refreshStartedAtMs >= PullRefreshLayout.MAX_REFRESH_MS) {
            return finish()
        }
        return maybeFinish(clockMs())
    }

    private fun maybeFinish(nowMs: Long): PullRefreshUiState {
        if (!finishRequested) return uiState
        if (nowMs - refreshStartedAtMs < PullRefreshLayout.MIN_REFRESH_MS) return uiState
        return finish()
    }

    private fun finish(): PullRefreshUiState {
        uiState = uiState.copy(phase = PullRefreshPhase.FINISHING, justArmed = false)
        return uiState
    }

    /**
     * Min-time deadline reached. If the page is not loading *now*, the
     * load is treated as finished even if the loaded transition was
     * never observed (fast/cached reloads complete before any
     * recomposition sees isLoading=true). This is the missed-event path.
     */
    fun onMinTimeReached(isLoadingNow: Boolean): PullRefreshUiState {
        if (uiState.phase != PullRefreshPhase.REFRESHING) return uiState
        if (!isLoadingNow) finishRequested = true
        return maybeFinish(clockMs())
    }

    /** FINISHING fade elapsed: back to IDLE via the single reset path. */
    fun onFinished(): PullRefreshUiState {
        if (uiState.phase == PullRefreshPhase.FINISHING) {
            return reset()
        }
        return uiState
    }

    /** Minimum-visible deadline for a pending finish, or null when not pending. */
    fun pendingFinishAtMs(): Long? =
        if (uiState.phase == PullRefreshPhase.REFRESHING && finishRequested) {
            refreshStartedAtMs + PullRefreshLayout.MIN_REFRESH_MS
        } else {
            null
        }

    fun refreshingSinceMs(): Long? =
        if (uiState.phase == PullRefreshPhase.REFRESHING) refreshStartedAtMs else null
}
