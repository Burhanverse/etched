// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui

import com.etched.browser.coreui.components.PullRefreshLayout
import com.etched.browser.coreui.components.PullRefreshPhase
import com.etched.browser.coreui.components.PullToRefreshStateMachine
import com.etched.browser.engineapi.PullRefreshConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PullToRefreshStateTest {

    private fun machine(
        triggerPx: Float = 100f,
        deadZonePx: Float = 0f,
        maxOvershootPx: Float = 30f,
        clock: () -> Long = { 0L },
    ) = PullToRefreshStateMachine(
        triggerFingerTravelPx = triggerPx,
        deadZonePx = deadZonePx,
        maxOvershootPx = maxOvershootPx,
        clockMs = clock,
    )

    @Test
    fun resistanceCurveIsMonotonicDeceleratingAndBounded() {
        val sm = machine(triggerPx = 100f, deadZonePx = 20f, maxOvershootPx = 30f)
        // Dead zone produces 0 visual travel.
        assertEquals(0f, sm.resistedDistance(0f), 0.001f)
        assertEquals(0f, sm.resistedDistance(20f), 0.001f)
        // Pre-trigger uses 0.4x drag rate.
        assertEquals(20f, sm.resistedDistance(70f), 0.001f)
        assertEquals(40f, sm.resistedDistance(120f), 0.001f)

        val distances = listOf(45f, 70f, 120f, 220f, 420f, 1020f).map { sm.resistedDistance(it) }
        for (i in 1 until distances.size) {
            assertTrue("monotonic at $i", distances[i] > distances[i - 1])
        }
        // Bounded by triggerVisualPx (40f) + maxOvershootPx (30f).
        assertTrue(distances.last() <= 70f)
        // Post-trigger resistance is heavier than pre-trigger.
        val preStep = sm.resistedDistance(120f) - sm.resistedDistance(70f)
        val postStep = sm.resistedDistance(220f) - sm.resistedDistance(170f)
        assertTrue(preStep > postStep)
    }

    @Test
    fun tunedConfigAndExactTriggerThreshold() {
        assertEquals(200f, PullRefreshConfig.TRIGGER_FINGER_TRAVEL_DP, 0.001f)
        assertEquals(0.4f, PullRefreshConfig.DRAG_RATE_PRE_TRIGGER, 0.001f)
        assertEquals(0.15f, PullRefreshConfig.DRAG_RATE_POST_TRIGGER, 0.001f)
        assertEquals(24f, PullRefreshConfig.DEAD_ZONE_EXTRA_DP, 0.001f)
        assertEquals(80f, PullRefreshLayout.TRIGGER_VISUAL_DP, 0.001f)

        val sm = machine(
            triggerPx = PullRefreshConfig.TRIGGER_FINGER_TRAVEL_DP,
            deadZonePx = PullRefreshConfig.DEAD_ZONE_EXTRA_DP,
            maxOvershootPx = PullRefreshConfig.MAX_OVERSHOOT_DP,
        )
        sm.onDown(true)
        sm.onConfirmed(40f)
        val justBelow = sm.onProgress(223f)
        assertEquals(PullRefreshPhase.PULLING, justBelow.phase)
        assertTrue(justBelow.progress < 1f)
        assertFalse(sm.onRelease(223f, "https://example.org"))
        assertEquals(PullRefreshPhase.IDLE, sm.uiState.phase)

        sm.onDown(true)
        sm.onConfirmed(40f)
        val atTrigger = sm.onProgress(224f)
        assertEquals(PullRefreshPhase.ARMED, atTrigger.phase)
        assertEquals(1f, atTrigger.progress, 0.001f)
        assertTrue(sm.onRelease(224f, "https://example.org"))
        assertEquals(PullRefreshPhase.REFRESHING, sm.uiState.phase)
    }

    @Test
    fun armHapticFiresAtMostOncePerGestureAndPullBackCancels() {
        val sm = machine(triggerPx = 100f, deadZonePx = 20f)
        sm.onDown(true)
        sm.onConfirmed(50f)
        val armed = sm.onProgress(130f)
        assertEquals(PullRefreshPhase.ARMED, armed.phase)
        assertTrue(armed.justArmed)

        // Pulling back disarms; crossing again does NOT re-fire justArmed.
        val disarmed = sm.onProgress(90f)
        assertEquals(PullRefreshPhase.PULLING, disarmed.phase)
        assertFalse(disarmed.justArmed)
        val reArmed = sm.onProgress(130f)
        assertEquals(PullRefreshPhase.ARMED, reArmed.phase)
        assertFalse(reArmed.justArmed)

        // Pulling back below threshold and releasing cancels cleanly.
        assertFalse(sm.onRelease(90f, "https://example.org"))
        assertEquals(PullRefreshPhase.IDLE, sm.uiState.phase)

        // Next gesture can fire justArmed again.
        sm.onDown(true)
        sm.onConfirmed(50f)
        assertTrue(sm.onProgress(130f).justArmed)
    }

    @Test
    fun staleRefreshingStateRecoversInsteadOfRejectingForever() {
        var now = 0L
        val sm = machine(clock = { now })
        sm.onDown(true)
        sm.onConfirmed(50f)
        sm.onProgress(260f)
        assertTrue(sm.onRelease(260f, "https://example.org"))
        assertEquals(PullRefreshPhase.REFRESHING, sm.uiState.phase)

        // Fresh refresh: DOWN is rejected (no overlapping pulls).
        now = 1_000L
        assertEquals(PullRefreshPhase.REFRESHING, sm.onDown(true).phase)

        // Past max duration with the finish never observed: DOWN recovers
        // and a new pull can track instead of being rejected forever.
        now = PullRefreshLayout.MAX_REFRESH_MS + 1L
        assertEquals(PullRefreshPhase.TRACKING, sm.onDown(true).phase)
        assertEquals(PullRefreshPhase.PULLING, sm.onConfirmed(50f).phase)
    }

    @Test
    fun downGateAndConfirmTransitions() {
        val sm = machine()
        assertEquals(PullRefreshPhase.IDLE, sm.uiState.phase)
        assertEquals(PullRefreshPhase.CANCELLED, sm.onDown(gateAllowed = false).phase)
        assertEquals(PullRefreshPhase.TRACKING, sm.onDown(gateAllowed = true).phase)
        val pulling = sm.onConfirmed(50f)
        assertEquals(PullRefreshPhase.PULLING, pulling.phase)
        assertTrue(pulling.pullDistancePx > 0f && pulling.progress < 1f)
    }

    @Test
    fun armingThresholdAndRelease() {
        val sm = machine()
        sm.onDown(true)
        sm.onConfirmed(50f)
        val armed = sm.onProgress(260f) // resisted >= threshold
        assertEquals(PullRefreshPhase.ARMED, armed.phase)
        assertTrue(armed.justArmed)
        assertEquals(1f, armed.progress, 0.001f)
        assertTrue(sm.onRelease(260f, "https://example.org"))
        assertEquals(PullRefreshPhase.REFRESHING, sm.uiState.phase)

        // Release below threshold springs back without refreshing.
        val sm2 = machine()
        sm2.onDown(true)
        sm2.onConfirmed(40f)
        assertFalse(sm2.onRelease(40f, "https://example.org"))
        assertEquals(PullRefreshPhase.IDLE, sm2.uiState.phase)
    }

    @Test
    fun reversalPastStartResetsToIdle() {
        val sm = machine()
        sm.onDown(true)
        sm.onConfirmed(80f)
        assertEquals(PullRefreshPhase.PULLING, sm.uiState.phase)
        assertEquals(PullRefreshPhase.IDLE, sm.onProgress(-5f).phase)
        assertEquals(0f, sm.uiState.pullDistancePx, 0.001f)
    }

    @Test
    fun refreshingIgnoresNewPullsAndCancelRules() {
        var now = 1_000L
        val sm = machine(clock = { now })
        sm.onDown(true); sm.onConfirmed(300f)
        assertTrue(sm.onRelease(300f, "https://example.org/a"))

        // New gestures are ignored while refreshing.
        assertEquals(PullRefreshPhase.REFRESHING, sm.onDown(true).phase)
        assertEquals(PullRefreshPhase.REFRESHING, sm.onProgress(500f).phase)
        assertFalse(sm.onRelease(500f, "https://example.org/a"))

        // Same-page navigation (the reload itself) does not cancel.
        assertEquals(PullRefreshPhase.REFRESHING, sm.onNavigation("https://example.org/a").phase)
        // Navigation elsewhere cancels immediately.
        assertEquals(PullRefreshPhase.IDLE, sm.onNavigation("https://example.org/b").phase)
    }

    @Test
    fun minimumVisibleTimeAndTimeoutAndFinishing() {
        var now = 10_000L
        val sm = machine(clock = { now })
        sm.onDown(true); sm.onConfirmed(300f)
        assertTrue(sm.onRelease(300f, "https://example.org"))

        // Load finishes at +200ms: still refreshing until the 500ms minimum.
        now += 200
        assertEquals(PullRefreshPhase.REFRESHING, sm.onLoadFinished().phase)
        assertEquals(10_000L + PullRefreshLayout.MIN_REFRESH_MS, sm.pendingFinishAtMs())
        now += 300
        assertEquals(PullRefreshPhase.FINISHING, sm.onTick().phase)
        assertEquals(PullRefreshPhase.IDLE, sm.onFinished().phase)

        // Timeout: a hung load finishes at the 15s cap even without load-finished.
        now = 50_000L
        val sm2 = machine(clock = { now })
        sm2.onDown(true); sm2.onConfirmed(300f)
        assertTrue(sm2.onRelease(300f, "https://example.org"))
        now += PullRefreshLayout.MAX_REFRESH_MS + 1
        assertEquals(PullRefreshPhase.FINISHING, sm2.onTick().phase)
    }

    @Test
    fun cancelResetsFromAnyPhase() {
        val sm = machine()
        sm.onDown(true); sm.onConfirmed(300f)
        assertEquals(PullRefreshPhase.IDLE, sm.onCancel().phase)
        assertEquals(0f, sm.uiState.progress, 0.001f)
    }

    /** One full pull cycle ending in Idle, via the missed-transition path. */
    private fun fullCycle(sm: PullToRefreshStateMachine, now: () -> Long, advance: (Long) -> Unit) {
        assertEquals(PullRefreshPhase.TRACKING, sm.onDown(true).phase)
        sm.onConfirmed(60f)
        sm.onProgress(300f)
        assertTrue("release must trigger", sm.onRelease(300f, "https://example.org"))
        assertEquals(PullRefreshPhase.REFRESHING, sm.uiState.phase)
        advance(PullRefreshLayout.MIN_REFRESH_MS + 100L)
        // No onLoadFinished: not-loading at the min deadline completes it.
        assertEquals(PullRefreshPhase.FINISHING, sm.onMinTimeReached(isLoadingNow = false).phase)
        assertEquals(PullRefreshPhase.IDLE, sm.onFinished().phase)
        assertEquals(0f, sm.uiState.pullDistancePx, 0.001f)
        assertEquals(0f, sm.uiState.progress, 0.001f)
        @Suppress("UNUSED_EXPRESSION") now
    }

    @Test
    fun repeatedPullsWorkIndefinitelyOnSamePage() {
        var now = 0L
        val sm = machine(clock = { now })
        repeat(10) { cycle ->
            fullCycle(sm, { now }) { delta -> now += delta }
            assertEquals("cycle $cycle must end Idle", PullRefreshPhase.IDLE, sm.uiState.phase)
        }
    }

    @Test
    fun missedLoadEventsStillCompleteAtMinTime() {
        var now = 5_000L
        val sm = machine(clock = { now })
        sm.onDown(true); sm.onConfirmed(60f); sm.onProgress(300f)
        assertTrue(sm.onRelease(300f, "https://example.org"))
        // Still loading at the min deadline: stays refreshing.
        now += PullRefreshLayout.MIN_REFRESH_MS
        assertEquals(PullRefreshPhase.REFRESHING, sm.onMinTimeReached(isLoadingNow = true).phase)
        // Load/error/stop reported as not-loading later: finishes via tick.
        now += 400L
        assertEquals(PullRefreshPhase.FINISHING, sm.onMinTimeReached(isLoadingNow = false).phase)
        assertEquals(PullRefreshPhase.IDLE, sm.onFinished().phase)
    }

    @Test
    fun doubleCompletionAndResetAreIdempotent() {
        var now = 0L
        val sm = machine(clock = { now })
        sm.onDown(true); sm.onConfirmed(60f); sm.onProgress(300f)
        assertTrue(sm.onRelease(300f, "https://example.org"))
        now += 600L
        sm.onLoadFinished()
        sm.onLoadFinished()
        assertEquals(PullRefreshPhase.FINISHING, sm.uiState.phase)
        assertEquals(PullRefreshPhase.IDLE, sm.onFinished().phase)
        assertEquals(PullRefreshPhase.IDLE, sm.onFinished().phase)
        assertEquals(PullRefreshPhase.IDLE, sm.reset().phase)
        assertEquals(PullRefreshPhase.IDLE, sm.reset().phase)
    }

    @Test
    fun navigationAndCancelMidGestureReturnToIdle() {
        var now = 0L
        val sm = machine(clock = { now })
        // Mid-gesture cancel, then a fresh pull tracks again.
        sm.onDown(true); sm.onConfirmed(60f); sm.onProgress(200f)
        sm.onCancel()
        assertEquals(PullRefreshPhase.TRACKING, sm.onDown(true).phase)
        // Navigation to a different page during refresh cancels via reset path.
        sm.onConfirmed(60f); sm.onProgress(300f)
        assertTrue(sm.onRelease(300f, "https://example.org/a"))
        assertEquals(PullRefreshPhase.IDLE, sm.onNavigation("https://example.org/b").phase)
        // Same-url navigation (the reload itself) does not cancel.
        val sm2 = machine(clock = { now })
        sm2.onDown(true); sm2.onConfirmed(60f); sm2.onProgress(300f)
        assertTrue(sm2.onRelease(300f, "https://example.org/a"))
        assertEquals(PullRefreshPhase.REFRESHING, sm2.onNavigation("https://example.org/a").phase)
    }

    @Test
    fun releaseBelowThresholdThenPullAgainWorks() {
        val sm = machine()
        sm.onDown(true); sm.onConfirmed(30f)
        assertFalse(sm.onRelease(30f, "https://example.org"))
        assertEquals(PullRefreshPhase.IDLE, sm.uiState.phase)
        assertEquals(PullRefreshPhase.TRACKING, sm.onDown(true).phase)
    }
}
