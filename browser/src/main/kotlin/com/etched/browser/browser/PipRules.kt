// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import kotlin.math.roundToInt

/**
 * Pure Picture-in-Picture eligibility, aspect-ratio, SDK policy, and playback-expectation rules.
 * Zero Android/Gecko dependencies.
 */
object PipRules {

    /**
     * Android PiP allowed aspect-ratio bounds: [1 / 2.39, 2.39].
     */
    const val MIN_ASPECT_RATIO = 1f / 2.39f
    const val MAX_ASPECT_RATIO = 2.39f
    const val DEFAULT_ASPECT_NUM = 16
    const val DEFAULT_ASPECT_DEN = 9
    const val RETRY_PLAYBACK_WINDOW_MS = 2_000L
    const val TRANSITION_KEEP_ALIVE_MS = 5_000L

    data class AspectFraction(
        val numerator: Int,
        val denominator: Int,
    )

    data class PipEligibilityInput(
        val isSelectedRegularTab: Boolean,
        val isPrivate: Boolean,
        val sessionActive: Boolean,
        val navigationGeneration: Long,
        val expectedNavigationGeneration: Long,
        val isInAppPip: Boolean,
        val isPlaying: Boolean,
        val videoTrackCount: Int,
        val videoWidth: Int,
        val videoHeight: Int,
        val isInPipMode: Boolean,
        val supportsPip: Boolean,
    )

    enum class PipEntryPath {
        UNSUPPORTED,
        EXPLICIT_ON_USER_LEAVE_HINT,
        AUTO_ENTER_API_35,
    }

    data class SdkEntryPolicy(
        val path: PipEntryPath,
        val useAutoEnterParam: Boolean,
        val enterExplicitlyOnLeaveHint: Boolean,
    )

    /**
     * Strict PiP auto-entry eligibility when the app is minimized:
     * current selected regular tab, session active, valid generation, in-app PiP active,
     * playing, >= 1 video track, and non-zero width & height.
     */
    fun isEligibleForPip(input: PipEligibilityInput): Boolean {
        if (!input.supportsPip || input.isInPipMode) return false
        if (input.isPrivate || !input.isSelectedRegularTab) return false
        if (!input.sessionActive) return false
        if (input.navigationGeneration <= 0L || input.navigationGeneration != input.expectedNavigationGeneration) {
            return false
        }
        if (!input.isInAppPip || !input.isPlaying) return false
        if (input.videoTrackCount <= 0) return false
        if (input.videoWidth <= 0 || input.videoHeight <= 0) return false
        return true
    }

    /**
     * Computes PiP aspect ratio from reported video dimensions, falling back to 16:9 if invalid
     * and clamping strictly within Android's allowed [1/2.39 .. 2.39] bounds.
     */
    fun computeAspectRatio(videoWidth: Int, videoHeight: Int): AspectFraction {
        if (videoWidth <= 0 || videoHeight <= 0) {
            return AspectFraction(DEFAULT_ASPECT_NUM, DEFAULT_ASPECT_DEN)
        }
        val raw = videoWidth.toFloat() / videoHeight.toFloat()
        if (!raw.isFinite() || raw <= 0f) {
            return AspectFraction(DEFAULT_ASPECT_NUM, DEFAULT_ASPECT_DEN)
        }
        val clamped = raw.coerceIn(MIN_ASPECT_RATIO, MAX_ASPECT_RATIO)
        val scaledNum = (clamped * 1000f).roundToInt().coerceIn(419, 2390)
        val g = gcd(scaledNum, 1000)
        return AspectFraction(scaledNum / g, 1000 / g)
    }

    fun entryPolicyForSdk(sdkInt: Int, supportsPip: Boolean): SdkEntryPolicy {
        if (!supportsPip || sdkInt < 26) {
            return SdkEntryPolicy(
                path = PipEntryPath.UNSUPPORTED,
                useAutoEnterParam = false,
                enterExplicitlyOnLeaveHint = false,
            )
        }
        return if (sdkInt >= 35) {
            SdkEntryPolicy(
                path = PipEntryPath.AUTO_ENTER_API_35,
                useAutoEnterParam = true,
                enterExplicitlyOnLeaveHint = false,
            )
        } else {
            SdkEntryPolicy(
                path = PipEntryPath.EXPLICIT_ON_USER_LEAVE_HINT,
                useAutoEnterParam = false,
                enterExplicitlyOnLeaveHint = true,
            )
        }
    }

    private fun gcd(a: Int, b: Int): Int {
        var x = a
        var y = b
        while (y != 0) {
            val t = x % y
            x = y
            y = t
        }
        return if (x > 0) x else 1
    }
}

/**
 * Pure state machine governing PiP playback expectation, retry timing (2s),
 * transition keep-alive (5s), transient Gecko pause suppression, and explicit user pauses.
 */
class PlaybackExpectationState {

    var playbackExpected: Boolean = false
        private set

    var explicitUserPaused: Boolean = false
        private set

    var inPipMode: Boolean = false
        private set

    var entryStartedAtMs: Long = 0L
        private set

    fun onPrepareOrEnter(expectPlayback: Boolean, nowMs: Long) {
        playbackExpected = expectPlayback
        explicitUserPaused = !expectPlayback
        entryStartedAtMs = nowMs
    }

    fun onPipModeEntered(nowMs: Long) {
        inPipMode = true
        if (!explicitUserPaused && entryStartedAtMs <= 0L) {
            entryStartedAtMs = nowMs
        }
    }

    fun onPipModeExited() {
        inPipMode = false
    }

    fun onExplicitUserPause() {
        playbackExpected = false
        explicitUserPaused = true
    }

    fun onExplicitUserPlay(nowMs: Long) {
        playbackExpected = true
        explicitUserPaused = false
        entryStartedAtMs = nowMs
    }

    fun reset() {
        playbackExpected = false
        explicitUserPaused = false
        inPipMode = false
        entryStartedAtMs = 0L
    }

    fun shouldRetryPlayback(nowMs: Long): Boolean {
        if (!playbackExpected || explicitUserPaused || entryStartedAtMs <= 0L) return false
        val elapsed = nowMs - entryStartedAtMs
        return elapsed in 0L..PipRules.RETRY_PLAYBACK_WINDOW_MS
    }

    fun isTransitionKeepAliveActive(nowMs: Long): Boolean {
        if (inPipMode && playbackExpected && !explicitUserPaused) return true
        if (!playbackExpected || explicitUserPaused || entryStartedAtMs <= 0L) return false
        val elapsed = nowMs - entryStartedAtMs
        return elapsed in 0L..PipRules.TRANSITION_KEEP_ALIVE_MS
    }

    fun shouldIgnoreTransientGeckoPause(nowMs: Long): Boolean {
        if (!playbackExpected || explicitUserPaused) return false
        return inPipMode || isTransitionKeepAliveActive(nowMs)
    }
}
