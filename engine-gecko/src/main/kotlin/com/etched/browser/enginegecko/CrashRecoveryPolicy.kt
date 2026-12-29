// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.enginegecko

internal sealed interface RecoveryDecision {
    data class Recover(val delayMs: Long) : RecoveryDecision
    data object DeferUntilForeground : RecoveryDecision
    data object GiveUp : RecoveryDecision
}

/**
 * Bounds automatic Gecko content-process recovery so repeated crashes or LMK kills
 * cannot trigger an infinite respawn loop or wake background tabs under memory pressure.
 */
internal class CrashRecoveryPolicy(
    private val windowMs: Long = 30_000L,
    private val maxAutoRecoveries: Int = 3,
    private val backoffDelaysMs: LongArray = longArrayOf(0L, 500L, 2_000L),
) {
    private val recentCrashTimesMs = ArrayDeque<Long>()

    fun onCrashOrKill(nowMs: Long, isForeground: Boolean): RecoveryDecision {
        if (!isForeground) {
            return RecoveryDecision.DeferUntilForeground
        }
        val cutoff = nowMs - windowMs
        while (recentCrashTimesMs.isNotEmpty() && recentCrashTimesMs.first() < cutoff) {
            recentCrashTimesMs.removeFirst()
        }
        if (recentCrashTimesMs.size >= maxAutoRecoveries) {
            return RecoveryDecision.GiveUp
        }
        val attemptIndex = recentCrashTimesMs.size
        recentCrashTimesMs.addLast(nowMs)
        val delay = backoffDelaysMs[attemptIndex.coerceAtMost(backoffDelaysMs.lastIndex)]
        return RecoveryDecision.Recover(delayMs = delay)
    }

    fun onHealthyLoad() {
        recentCrashTimesMs.clear()
    }
}
