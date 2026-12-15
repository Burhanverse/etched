// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from ClintGecko (c) jhaiian, GPL-3.0

package com.etched.browser.browser.download

import com.etched.browser.engineapi.DownloadItem
import com.etched.browser.engineapi.DownloadStatus
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.roundToLong

class SpeedLimiter(
    initialLimitBytesPerSec: Long = 0L,
    private val nanoClock: () -> Long = System::nanoTime,
    private val sleeper: (Long) -> Unit = Thread::sleep,
) {
    private val lock = Any()
    @Volatile private var limitBytesPerSec: Long = initialLimitBytesPerSec.coerceAtLeast(0L)
    private var availableTokens: Double = limitBytesPerSec.toDouble()
    private var lastRefillNanos: Long = nanoClock()

    fun updateLimit(newLimitBytesPerSec: Long) {
        synchronized(lock) {
            val clamped = newLimitBytesPerSec.coerceAtLeast(0L)
            val previous = limitBytesPerSec
            limitBytesPerSec = clamped
            if (previous == 0L && clamped > 0L) lastRefillNanos = nanoClock()
            availableTokens = availableTokens.coerceAtMost(clamped.toDouble())
        }
    }

    fun currentLimit(): Long = limitBytesPerSec

    fun batchBytes(capacity: Int): Int {
        val limit = limitBytesPerSec
        if (limit <= 0L) return capacity
        return minOf(capacity.toLong(), maxOf(MIN_BATCH_BYTES, limit / BATCHES_PER_SECOND))
            .toInt()
            .coerceAtLeast(1)
    }

    fun acquire(bytes: Int) {
        if (bytes <= 0 || limitBytesPerSec <= 0L) return
        var remaining = bytes.toDouble()
        while (remaining > 0.0) {
            val waitMs = synchronized(lock) {
                val rate = limitBytesPerSec
                if (rate <= 0L) return
                val now = nanoClock()
                val elapsedNanos = (now - lastRefillNanos).coerceAtLeast(0L)
                lastRefillNanos = now
                availableTokens = (availableTokens + elapsedNanos.toDouble() * rate / 1_000_000_000.0)
                    .coerceAtMost(rate.toDouble())
                if (availableTokens + EPSILON >= remaining) {
                    availableTokens = (availableTokens - remaining).coerceAtLeast(0.0)
                    return
                }
                if (availableTokens > 0.0) {
                    remaining -= availableTokens
                    availableTokens = 0.0
                }
                val needed = minOf(remaining, rate.toDouble())
                ceil(needed * 1000.0 / rate).toLong().coerceAtLeast(1L)
            }
            sleeper(waitMs)
        }
    }

    companion object {
        const val MIN_BATCH_BYTES = 16L * 1024L
        const val BATCHES_PER_SECOND = 4L
        private const val EPSILON = 1e-9
    }
}

class TransferMeter(
    private val id: String,
    private val itemLimiter: SpeedLimiter?,
    private val globalLimiter: SpeedLimiter?,
    private val onActivity: (String) -> Unit = {},
) {
    fun batch(capacity: Int): Int {
        var size = capacity
        itemLimiter?.let { size = it.batchBytes(size) }
        globalLimiter?.let { size = it.batchBytes(size) }
        return size
    }

    fun record(bytes: Int) {
        onActivity(id)
        itemLimiter?.acquire(bytes)
        globalLimiter?.acquire(bytes)
    }

    fun effectiveLimit(): Long {
        val item = itemLimiter?.currentLimit() ?: 0L
        val global = globalLimiter?.currentLimit() ?: 0L
        return when {
            item > 0L && global > 0L -> minOf(item, global)
            item > 0L -> item
            global > 0L -> global
            else -> 0L
        }
    }

    fun isLimited(): Boolean = effectiveLimit() > 0L
}

class SpeedSampler(
    private val windowMs: Long = 1000L,
    initialBytes: Long = 0L,
    initialSpeed: Long = 0L,
    private val clockMs: () -> Long = System::currentTimeMillis,
) {
    private var lastBytes: Long = initialBytes
    private var lastTimeMs: Long = clockMs()

    var speed: Long = initialSpeed
        private set

    fun sample(totalBytes: Long, now: Long = clockMs()): Long {
        val elapsed = now - lastTimeMs
        if (elapsed >= windowMs && elapsed > 0L) {
            val delta = (totalBytes - lastBytes).coerceAtLeast(0L)
            speed = delta * 1000L / elapsed
            lastBytes = totalBytes
            lastTimeMs = now
        }
        return speed
    }

    fun reset(totalBytes: Long, now: Long = clockMs()) {
        lastBytes = totalBytes
        lastTimeMs = now
        speed = 0L
    }
}

class DownloadSpeedHistory(val capacity: Int = 60) {
    private val lock = Any()
    private val buffer: LongArray
    private var head = 0
    private var count = 0

    init {
        require(capacity > 0) { "capacity must be positive" }
        buffer = LongArray(capacity)
    }

    fun push(bytesPerSec: Long) {
        synchronized(lock) {
            buffer[head] = bytesPerSec.coerceAtLeast(0L)
            head = (head + 1) % capacity
            if (count < capacity) count++
        }
    }

    fun snapshot(): List<Long> = synchronized(lock) {
        if (count == 0) return emptyList()
        val start = if (count < capacity) 0 else head
        List(count) { i -> buffer[(start + i) % capacity] }
    }

    fun clear() {
        synchronized(lock) {
            head = 0
            count = 0
            buffer.fill(0L)
        }
    }
}

class DownloadEta(private val clockMs: () -> Long = System::currentTimeMillis) {
    private val lock = Any()
    private val states = HashMap<String, ItemState>()
    private val overallSettler = EtaSettler()

    fun observe(item: DownloadItem) = synchronized(lock) {
        if (item.status != DownloadStatus.DOWNLOADING) {
            states.remove(item.id)
            return@synchronized
        }
        val now = clockMs()
        val state = states[item.id]
        if (state == null || now - state.lastObserveMs > STALE_MS || item.bytesDownloaded < state.lastBytes) {
            states[item.id] = ItemState(now, now, item.bytesDownloaded)
            return@synchronized
        }
        val dt = now - state.lastObserveMs
        if (dt <= 0L) return@synchronized
        val deltaBytes = (item.bytesDownloaded - state.lastBytes).coerceAtLeast(0L)
        val decay = exp(-dt / SPEED_WINDOW_MS)
        state.weightedBytes = state.weightedBytes * decay + deltaBytes
        state.weightedMs = state.weightedMs * decay + dt
        state.lastBytes = item.bytesDownloaded
        state.lastObserveMs = now
    }

    fun forget(id: String) = synchronized(lock) {
        states.remove(id)
        Unit
    }

    fun reset() = synchronized(lock) {
        states.clear()
        overallSettler.reset()
    }

    fun secondsLeft(item: DownloadItem): Long? = synchronized(lock) {
        if (item.status != DownloadStatus.DOWNLOADING || item.totalBytes <= 0L) return null
        val now = clockMs()
        val state = states[item.id] ?: return null
        if (now - state.lastObserveMs > STALE_MS) {
            state.settler.reset()
            return null
        }
        if (now - state.startedAtMs < WARM_UP_MS) return null
        val speed = state.speedBytesPerSec()
        if (speed <= 0.0) return null
        val remaining = (item.totalBytes - item.bytesDownloaded).coerceAtLeast(0L)
        state.settler.update(remaining / speed, now)
    }

    fun overallSecondsLeft(items: List<DownloadItem>): Long? = synchronized(lock) {
        val now = clockMs()
        var totalRemaining = 0L
        var hasKnownTotal = false
        var totalSpeed = 0.0
        var anyWarmedUp = false
        for (item in items) {
            if (item.status !in DownloadStatus.RUNNING_OR_QUEUED) continue
            if (item.totalBytes > 0L) {
                totalRemaining += (item.totalBytes - item.bytesDownloaded).coerceAtLeast(0L)
                hasKnownTotal = true
            }
            if (item.status == DownloadStatus.DOWNLOADING) {
                val state = states[item.id] ?: continue
                if (now - state.lastObserveMs > STALE_MS) continue
                if (now - state.startedAtMs >= WARM_UP_MS) anyWarmedUp = true
                val speed = state.speedBytesPerSec()
                if (speed > 0.0) totalSpeed += speed
            }
        }
        if (!hasKnownTotal || !anyWarmedUp || totalSpeed <= 0.0) {
            overallSettler.reset()
            return null
        }
        overallSettler.update(totalRemaining / totalSpeed, now)
    }

    private class ItemState(
        val startedAtMs: Long,
        var lastObserveMs: Long,
        var lastBytes: Long,
        var weightedBytes: Double = 0.0,
        var weightedMs: Double = 0.0,
        val settler: EtaSettler = EtaSettler(),
    ) {
        fun speedBytesPerSec(): Double =
            if (weightedMs > 0.0) weightedBytes * 1000.0 / weightedMs else 0.0
    }

    private class EtaSettler {
        private var displayedSeconds: Double? = null
        private var lastUpdateMs: Long = 0L

        fun update(rawSeconds: Double, now: Long): Long {
            if (rawSeconds <= 0.0) {
                displayedSeconds = 0.0
                lastUpdateMs = now
                return 0L
            }
            val prev = displayedSeconds
            if (prev == null) {
                displayedSeconds = rawSeconds
                lastUpdateMs = now
                return rawSeconds.roundToLong().coerceAtLeast(0L)
            }
            val elapsedMs = (now - lastUpdateMs).coerceAtLeast(0L)
            if (elapsedMs == 0L) return prev.roundToLong().coerceAtLeast(0L)
            val projected = (prev - elapsedMs / 1000.0).coerceAtLeast(0.0)
            val relError = abs(rawSeconds - projected) / rawSeconds
            val tau = if (relError > TOLERANCE) CORRECTION_MS else DRIFT_MS
            val factor = 1.0 - exp(-elapsedMs / tau)
            val next = (projected + (rawSeconds - projected) * factor).coerceAtLeast(0.0)
            displayedSeconds = next
            lastUpdateMs = now
            return next.roundToLong().coerceAtLeast(0L)
        }

        fun reset() {
            displayedSeconds = null
            lastUpdateMs = 0L
        }
    }

    companion object {
        const val SPEED_WINDOW_MS = 60_000.0
        const val WARM_UP_MS = 5_000L
        const val TOLERANCE = 0.15
        const val CORRECTION_MS = 5_000.0
        const val DRIFT_MS = 30_000.0
        const val STALE_MS = 15_000L
    }
}
