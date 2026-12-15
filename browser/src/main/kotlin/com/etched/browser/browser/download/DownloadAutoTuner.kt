// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser.download

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/** Per-host concurrent-connection cap (pure counting; callers gate worker start/end with it). */
class HostConnectionLimiter(private val maxPerHost: Int = DEFAULT_MAX_PER_HOST) {
    private val counts = ConcurrentHashMap<String, AtomicInteger>()

    fun tryAcquire(host: String): Boolean {
        if (host.isBlank()) return true
        val counter = counts.computeIfAbsent(host) { AtomicInteger(0) }
        while (true) {
            val cur = counter.get()
            if (cur >= maxPerHost) return false
            if (counter.compareAndSet(cur, cur + 1)) return true
        }
    }

    fun release(host: String) {
        if (host.isBlank()) return
        counts[host]?.updateAndGet { v -> (v - 1).coerceAtLeast(0) }
    }

    fun activeFor(host: String): Int = counts[host]?.get() ?: 0

    fun reset() = counts.clear()

    companion object {
        const val DEFAULT_MAX_PER_HOST = 8
    }
}

/**
 * Adaptively adjusts segment concurrency from observed throughput:
 * ramp up while adding a connection improves total speed, back off on stalls/errors.
 */
class AutoConcurrencyController(
    initial: Int = 4,
    private val minParts: Int = 1,
    private val maxParts: Int = 16,
) {
    private val initialParts: Int = initial.coerceIn(minParts, maxParts)

    @Volatile var currentParts: Int = initialParts
        private set

    private var bestSpeedBytesPerSec: Long = 0L
    private var samplesAtCurrent: Int = 0

    @Synchronized
    fun observeSpeed(bytesPerSec: Long): Int {
        if (bytesPerSec <= 0L) return currentParts
        if (bytesPerSec > bestSpeedBytesPerSec) bestSpeedBytesPerSec = bytesPerSec
        samplesAtCurrent++
        // After a few samples at this level without beating the best, stop growing.
        if (samplesAtCurrent >= REQUIRED_SAMPLES) {
            if (bytesPerSec >= bestSpeedBytesPerSec * 9 / 10 && currentParts < maxParts) {
                currentParts++
                samplesAtCurrent = 0
            }
        }
        return currentParts
    }

    @Synchronized
    fun onStallOrError(): Int {
        currentParts = (currentParts - 1).coerceAtLeast(minParts)
        samplesAtCurrent = 0
        return currentParts
    }

    @Synchronized
    fun reset(parts: Int = initialParts) {
        currentParts = parts.coerceIn(minParts, maxParts)
        bestSpeedBytesPerSec = 0L
        samplesAtCurrent = 0
    }

    companion object {
        const val REQUIRED_SAMPLES = 3
    }
}

object DownloadAutoTuner {
    /** Segment count for segmented downloads: none for tiny files, ramp by size up to the cap. */
    fun chooseParts(totalBytes: Long, manualParts: Int, minSegmentBytes: Long = DEFAULT_MIN_SEGMENT_BYTES): Int {
        if (totalBytes <= 0L) return 1
        if (manualParts > 0) {
            return manualParts.coerceAtMost((totalBytes / minSegmentBytes).coerceAtLeast(1L).toInt())
        }
        val bySize = when {
            totalBytes < 8L * 1024 * 1024 -> 1
            totalBytes < 64L * 1024 * 1024 -> 4
            totalBytes < 512L * 1024 * 1024 -> 8
            else -> AutoConcurrencyController(16).currentParts
        }
        val capBySegment = (totalBytes / minSegmentBytes).coerceAtLeast(1L).toInt()
        return bySize.coerceAtMost(capBySegment).coerceAtLeast(1)
    }

    const val DEFAULT_MIN_SEGMENT_BYTES = 1024L * 1024L
}

/** Flags transfers whose last received byte is older than [stallTimeoutMs]; callers restart/cancel them. */
class DownloadStallMonitor(private val stallTimeoutMs: Long = DEFAULT_STALL_TIMEOUT_MS) {
    private val lastDataAtMs = ConcurrentHashMap<String, Long>()

    fun recordActivity(id: String, nowMs: Long = System.currentTimeMillis()) {
        lastDataAtMs[id] = nowMs
    }

    fun forget(id: String) {
        lastDataAtMs.remove(id)
    }

    fun isStalled(id: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        val last = lastDataAtMs[id] ?: return false
        return nowMs - last >= stallTimeoutMs
    }

    fun stalledIds(nowMs: Long = System.currentTimeMillis()): Set<String> =
        lastDataAtMs.entries.filter { nowMs - it.value >= stallTimeoutMs }.mapTo(HashSet()) { it.key }

    fun reset() = lastDataAtMs.clear()

    companion object {
        const val DEFAULT_STALL_TIMEOUT_MS = 30_000L
    }
}
