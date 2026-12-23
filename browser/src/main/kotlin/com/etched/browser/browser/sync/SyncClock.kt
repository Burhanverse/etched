// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser.sync

/**
 * Hybrid Logical Clock timestamp: physical wall time (ms), monotonic logical counter,
 * and deterministic deviceId tie-breaker.
 */
data class HlcTimestamp(
    val wallMs: Long,
    val logical: Int,
    val deviceId: String,
) : Comparable<HlcTimestamp> {

    override fun compareTo(other: HlcTimestamp): Int {
        val w = wallMs.compareTo(other.wallMs)
        if (w != 0) return w
        val l = logical.compareTo(other.logical)
        if (l != 0) return l
        return deviceId.compareTo(other.deviceId)
    }

    fun encode(): String = "$wallMs:$logical:$deviceId"

    companion object {
        val ZERO = HlcTimestamp(0L, 0, "")

        fun parse(raw: String?): HlcTimestamp? {
            if (raw.isNullOrBlank()) return null
            val first = raw.indexOf(':')
            if (first <= 0) return null
            val second = raw.indexOf(':', first + 1)
            if (second <= first + 1) return null
            val wall = raw.substring(0, first).toLongOrNull() ?: return null
            val logical = raw.substring(first + 1, second).toIntOrNull() ?: return null
            val dev = raw.substring(second + 1)
            if (wall < 0L || logical < 0) return null
            return HlcTimestamp(wall, logical, dev)
        }
    }
}

/**
 * Monotonic Hybrid Logical Clock with 5-minute future-skew clamping.
 */
class HybridLogicalClock(
    val deviceId: String,
    private val wallClockMs: () -> Long = System::currentTimeMillis,
) {
    private var lastWallMs: Long = 0L
    private var logical: Int = 0

    @Synchronized
    fun current(): HlcTimestamp = HlcTimestamp(lastWallMs, logical, deviceId)

    @Synchronized
    fun restore(last: HlcTimestamp) {
        if (last.wallMs > lastWallMs) {
            lastWallMs = last.wallMs
            logical = last.logical
        } else if (last.wallMs == lastWallMs && last.logical > logical) {
            logical = last.logical
        }
    }

    @Synchronized
    fun tick(): HlcTimestamp {
        val now = wallClockMs().coerceAtLeast(0L)
        if (now > lastWallMs) {
            lastWallMs = now
            logical = 0
        } else {
            logical += 1
        }
        return HlcTimestamp(lastWallMs, logical, deviceId)
    }

    @Synchronized
    fun receive(remote: HlcTimestamp): HlcTimestamp {
        val now = wallClockMs().coerceAtLeast(0L)
        val clampedRemoteWall = remote.wallMs.coerceAtMost(now + MAX_FUTURE_SKEW_MS).coerceAtLeast(0L)
        val nextWall = maxOf(now, lastWallMs, clampedRemoteWall)
        logical = when {
            nextWall == lastWallMs && nextWall == clampedRemoteWall -> maxOf(logical, remote.logical) + 1
            nextWall == lastWallMs -> logical + 1
            nextWall == clampedRemoteWall -> remote.logical + 1
            else -> 0
        }
        lastWallMs = nextWall
        return HlcTimestamp(lastWallMs, logical, deviceId)
    }

    companion object {
        const val MAX_FUTURE_SKEW_MS = 5L * 60L * 1000L

        fun clamp(ts: HlcTimestamp, nowMs: Long): HlcTimestamp {
            val maxAllowed = (nowMs.coerceAtLeast(0L)) + MAX_FUTURE_SKEW_MS
            return if (ts.wallMs > maxAllowed) {
                ts.copy(wallMs = maxAllowed)
            } else {
                ts
            }
        }
    }
}
