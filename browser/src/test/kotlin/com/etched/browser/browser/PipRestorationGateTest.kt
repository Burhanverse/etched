// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PipRestorationGateTest {

    @Test
    fun returnSequenceCoversHostDispatchesCompositorOnceAndReleasesOnlyAfterAll4Signals() {
        val gate = PipRestorationGate(deadlineMs = 2_000L)
        val gen = gate.beginReturn(nowMs = 10_000L)

        assertTrue(gate.coverActive)
        assertEquals(PipRestorationGate.Phase.WAITING_SIGNALS, gate.phase)

        // Never sends compositor signal during prep
        assertFalse(gate.consumeCompositorExitSignal(gen, isPreparing = true))
        // Sends compositor exit signal exactly once for this return
        assertTrue(gate.consumeCompositorExitSignal(gen, isPreparing = false))
        assertFalse(gate.consumeCompositorExitSignal(gen, isPreparing = false))

        assertTrue(gate.markLayoutReady(gen))
        assertTrue(gate.coverActive)
        assertTrue(gate.markContentRestored(gen))
        assertTrue(gate.coverActive)
        assertTrue(gate.markPixelReadbackDone(gen))
        assertTrue(gate.coverActive)

        // Stale generation signal is ignored
        assertFalse(gate.markHostFrameDrawn(gen - 1))
        assertTrue(gate.coverActive)

        // Final signal releases cover
        assertTrue(gate.markHostFrameDrawn(gen))
        assertFalse(gate.coverActive)
        assertEquals(PipRestorationGate.Phase.COMPLETED, gate.phase)
    }

    @Test
    fun newPipEntryCancelsPendingRestorationSoStaleAcksDoNothing() {
        val gate = PipRestorationGate(deadlineMs = 2_000L)
        val gen1 = gate.beginReturn(nowMs = 1_000L)
        assertTrue(gate.coverActive)

        val gen2 = gate.cancelForNewPipEntry()
        assertTrue(gen2 > gen1)
        assertFalse(gate.coverActive)
        assertEquals(PipRestorationGate.Phase.IDLE, gate.phase)

        // Stale acks from gen1 cannot restart or change state
        assertFalse(gate.markLayoutReady(gen1))
        assertFalse(gate.markContentRestored(gen1))
        assertFalse(gate.checkDeadline(nowMs = 10_000L, forGeneration = gen1))
        assertEquals(PipRestorationGate.Phase.IDLE, gate.phase)
    }

    @Test
    fun deadlineReleasesOnlyMatchingReturnCoverAfter2Seconds() {
        val gate = PipRestorationGate(deadlineMs = 2_000L)
        val gen1 = gate.beginReturn(nowMs = 5_000L)

        assertFalse(gate.checkDeadline(nowMs = 6_999L, forGeneration = gen1))
        assertTrue(gate.coverActive)

        assertFalse(gate.checkDeadline(nowMs = 7_500L, forGeneration = gen1 - 1))
        assertTrue(gate.coverActive)

        assertTrue(gate.checkDeadline(nowMs = 7_000L, forGeneration = gen1))
        assertFalse(gate.coverActive)
        assertEquals(PipRestorationGate.Phase.TIMED_OUT, gate.phase)
    }
}
