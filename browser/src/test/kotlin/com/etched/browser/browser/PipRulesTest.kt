// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PipRulesTest {

    private fun baseEligible() = PipRules.PipEligibilityInput(
        isSelectedRegularTab = true,
        isPrivate = false,
        sessionActive = true,
        navigationGeneration = 4L,
        expectedNavigationGeneration = 4L,
        isInAppPip = true,
        isPlaying = true,
        videoTrackCount = 1,
        videoWidth = 1920,
        videoHeight = 1080,
        isInPipMode = false,
        supportsPip = true,
    )

    @Test
    fun pipEligibilityCoversValidPrivateStalePausedAudioOnlyAndZeroSizeCases() {
        val valid = baseEligible()
        assertTrue(PipRules.isEligibleForPip(valid))
        assertFalse(PipRules.isEligibleForPip(valid.copy(isPrivate = true)))
        assertFalse(PipRules.isEligibleForPip(valid.copy(isSelectedRegularTab = false)))
        assertFalse(PipRules.isEligibleForPip(valid.copy(sessionActive = false)))
        assertFalse(PipRules.isEligibleForPip(valid.copy(navigationGeneration = 3L)))
        assertFalse(PipRules.isEligibleForPip(valid.copy(isInAppPip = false)))
        assertFalse(PipRules.isEligibleForPip(valid.copy(isPlaying = false)))
        assertFalse(PipRules.isEligibleForPip(valid.copy(videoTrackCount = 0)))
        assertFalse(PipRules.isEligibleForPip(valid.copy(videoWidth = 0)))
        assertFalse(PipRules.isEligibleForPip(valid.copy(videoHeight = 0)))
        assertFalse(PipRules.isEligibleForPip(valid.copy(isInPipMode = true)))
        assertFalse(PipRules.isEligibleForPip(valid.copy(supportsPip = false)))
    }

    @Test
    fun aspectRatioDefaultsTo16x9WhenInvalidAndClampsToAndroidPipBounds() {
        assertEquals(PipRules.AspectFraction(16, 9), PipRules.computeAspectRatio(0, 0))
        assertEquals(PipRules.AspectFraction(16, 9), PipRules.computeAspectRatio(1920, -10))

        val std = PipRules.computeAspectRatio(1920, 1080)
        assertEquals(889, std.numerator * 500 / std.denominator / 1) // ~1.778
        assertEquals(PipRules.AspectFraction(889, 500), std)

        val ultraWide = PipRules.computeAspectRatio(5000, 1000)
        val wideRatio = ultraWide.numerator.toFloat() / ultraWide.denominator.toFloat()
        assertTrue(wideRatio in PipRules.MIN_ASPECT_RATIO..PipRules.MAX_ASPECT_RATIO)
        assertEquals(2.39f, wideRatio, 0.01f)

        val ultraTall = PipRules.computeAspectRatio(500, 3000)
        val tallRatio = ultraTall.numerator.toFloat() / ultraTall.denominator.toFloat()
        assertTrue(tallRatio in PipRules.MIN_ASPECT_RATIO..PipRules.MAX_ASPECT_RATIO)
    }

    @Test
    fun sdkEntryPolicySplitsApi35AutoEnterVsApi34Explicit() {
        val api34 = PipRules.entryPolicyForSdk(34, supportsPip = true)
        assertEquals(PipRules.PipEntryPath.EXPLICIT_ON_USER_LEAVE_HINT, api34.path)
        assertFalse(api34.useAutoEnterParam)
        assertTrue(api34.enterExplicitlyOnLeaveHint)

        val api35 = PipRules.entryPolicyForSdk(35, supportsPip = true)
        assertEquals(PipRules.PipEntryPath.AUTO_ENTER_API_35, api35.path)
        assertTrue(api35.useAutoEnterParam)
        assertFalse(api35.enterExplicitlyOnLeaveHint)

        val unsupported = PipRules.entryPolicyForSdk(35, supportsPip = false)
        assertEquals(PipRules.PipEntryPath.UNSUPPORTED, unsupported.path)
    }

    @Test
    fun playbackExpectationWindowRetries2sKeepsAlive5sAndClearsOnExplicitPause() {
        val tracker = PlaybackExpectationState()
        tracker.onPrepareOrEnter(expectPlayback = true, nowMs = 1_000L)

        assertTrue(tracker.shouldRetryPlayback(1_500L))
        assertTrue(tracker.shouldRetryPlayback(3_000L))
        assertFalse(tracker.shouldRetryPlayback(3_100L))

        assertTrue(tracker.isTransitionKeepAliveActive(4_000L))
        assertTrue(tracker.shouldIgnoreTransientGeckoPause(4_000L))
        assertFalse(tracker.shouldIgnoreTransientGeckoPause(6_100L))

        tracker.onPipModeEntered(6_100L)
        assertTrue(tracker.shouldIgnoreTransientGeckoPause(25_000L))

        tracker.onExplicitUserPause()
        assertFalse(tracker.playbackExpected)
        assertFalse(tracker.shouldIgnoreTransientGeckoPause(25_100L))
        assertFalse(tracker.shouldRetryPlayback(25_100L))
    }
}
