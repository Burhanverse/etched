// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.enginegecko

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CrashRecoveryPolicyTest {

    @Test
    fun `background tabs defer recovery until foreground`() {
        val policy = CrashRecoveryPolicy()
        assertEquals(
            RecoveryDecision.DeferUntilForeground,
            policy.onCrashOrKill(nowMs = 1_000L, isForeground = false),
        )
        // Background crash does not consume foreground recovery budget.
        assertEquals(
            RecoveryDecision.Recover(delayMs = 0L),
            policy.onCrashOrKill(nowMs = 2_000L, isForeground = true),
        )
    }

    @Test
    fun `foreground recovery backs off and caps within window`() {
        val policy = CrashRecoveryPolicy(
            windowMs = 30_000L,
            maxAutoRecoveries = 3,
            backoffDelaysMs = longArrayOf(0L, 500L, 2_000L),
        )
        assertEquals(RecoveryDecision.Recover(0L), policy.onCrashOrKill(1_000L, isForeground = true))
        assertEquals(RecoveryDecision.Recover(500L), policy.onCrashOrKill(2_000L, isForeground = true))
        assertEquals(RecoveryDecision.Recover(2_000L), policy.onCrashOrKill(3_000L, isForeground = true))
        assertEquals(RecoveryDecision.GiveUp, policy.onCrashOrKill(4_000L, isForeground = true))

        // After window expires, auto-recovery is allowed again.
        val afterWindow = policy.onCrashOrKill(35_000L, isForeground = true)
        assertTrue(afterWindow is RecoveryDecision.Recover)
    }

    @Test
    fun `healthy load resets crash budget`() {
        val policy = CrashRecoveryPolicy(maxAutoRecoveries = 2)
        assertEquals(RecoveryDecision.Recover(0L), policy.onCrashOrKill(1_000L, isForeground = true))
        assertEquals(RecoveryDecision.Recover(500L), policy.onCrashOrKill(2_000L, isForeground = true))
        assertEquals(RecoveryDecision.GiveUp, policy.onCrashOrKill(3_000L, isForeground = true))

        policy.onHealthyLoad()
        assertEquals(RecoveryDecision.Recover(0L), policy.onCrashOrKill(4_000L, isForeground = true))
    }
}
