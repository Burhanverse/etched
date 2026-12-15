// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

/**
 * Pure generation-scoped restoration gate eliminating flash/flicker on PiP return.
 *
 * Order enforced:
 *  1. Activate restoration cover first (`beginReturn`)
 *  2. Emit `CompositorController.onPipModeChanged(false)` ONCE per return for the owning session (never during prep)
 *  3. Wait for all 4 signals: layoutReady, contentRestored, pixelReadbackDone, hostFrameDrawn
 *  4. Release cover only once all signals arrive OR when the 2s hard deadline expires for that exact generation
 *  5. Any new PiP entry cancels pending restoration so stale acks cannot restart or lift a newer cover.
 */
class PipRestorationGate(
    private val deadlineMs: Long = DEFAULT_DEADLINE_MS,
) {
    enum class Phase {
        IDLE,
        WAITING_SIGNALS,
        COMPLETED,
        TIMED_OUT,
    }

    var generation: Long = 0L
        private set

    var phase: Phase = Phase.IDLE
        private set

    var coverActive: Boolean = false
        private set

    var compositorExitDispatched: Boolean = false
        private set

    var layoutReady: Boolean = false
        private set

    var contentRestored: Boolean = false
        private set

    var pixelReadbackDone: Boolean = false
        private set

    var hostFrameDrawn: Boolean = false
        private set

    private var startedAtMs: Long = 0L

    /**
     * Starts return sequence for the owning session.
     * Never dispatches compositor exit signal during preparation (`isPreparing == true`).
     */
    fun beginReturn(nowMs: Long): Long {
        generation += 1L
        phase = Phase.WAITING_SIGNALS
        coverActive = true
        compositorExitDispatched = false
        layoutReady = false
        contentRestored = false
        pixelReadbackDone = false
        hostFrameDrawn = false
        startedAtMs = nowMs
        return generation
    }

    /**
     * Returns true at most once per return generation (after `beginReturn` covered the host)
     * so `CompositorController.onPipModeChanged(false)` is called once and never during preparation.
     */
    fun consumeCompositorExitSignal(forGeneration: Long, isPreparing: Boolean = false): Boolean {
        if (isPreparing || phase != Phase.WAITING_SIGNALS || forGeneration != generation) return false
        if (compositorExitDispatched) return false
        compositorExitDispatched = true
        return true
    }

    fun markLayoutReady(forGeneration: Long): Boolean = updateSignal(forGeneration) { layoutReady = true }

    fun markContentRestored(forGeneration: Long): Boolean = updateSignal(forGeneration) { contentRestored = true }

    fun markPixelReadbackDone(forGeneration: Long): Boolean = updateSignal(forGeneration) { pixelReadbackDone = true }

    fun markHostFrameDrawn(forGeneration: Long): Boolean = updateSignal(forGeneration) { hostFrameDrawn = true }

    /**
     * Enforces the hard 2s deadline, releasing ONLY the matching return generation's cover.
     */
    fun checkDeadline(nowMs: Long, forGeneration: Long = generation): Boolean {
        if (phase != Phase.WAITING_SIGNALS || forGeneration != generation) return false
        if (nowMs - startedAtMs < deadlineMs) return false
        phase = Phase.TIMED_OUT
        coverActive = false
        return true
    }

    /**
     * Cancels any in-flight restoration immediately when a new PiP entry begins.
     * Subsequent stale acks with the previous generation are ignored.
     */
    fun cancelForNewPipEntry(): Long {
        generation += 1L
        phase = Phase.IDLE
        coverActive = false
        compositorExitDispatched = true
        layoutReady = false
        contentRestored = false
        pixelReadbackDone = false
        hostFrameDrawn = false
        startedAtMs = 0L
        return generation
    }

    private inline fun updateSignal(forGeneration: Long, setter: () -> Unit): Boolean {
        if (phase != Phase.WAITING_SIGNALS || forGeneration != generation) return false
        setter()
        if (layoutReady && contentRestored && pixelReadbackDone && hostFrameDrawn) {
            phase = Phase.COMPLETED
            coverActive = false
        }
        return true
    }

    companion object {
        const val DEFAULT_DEADLINE_MS = 2_000L
    }
}
