// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from ClintGecko (c) jhaiian, GPL-3.0

package com.etched.browser.browser.download

import java.time.DateTimeException
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.atomic.AtomicLong

class PartRange(
    val start: Long,
    end: Long,
    done: Long = 0L,
) {
    @Volatile var end: Long = end
    val done: AtomicLong = AtomicLong(done)
    @Volatile var active: Boolean = false
    @Volatile var failures: Int = 0
    @Volatile var retryAt: Long = 0L
    @Volatile var lastDataAt: Long = 0L
    @Volatile var stalled: Boolean = false

    val position: Long get() = start + done.get()
    val remaining: Long get() = (end - position + 1L).coerceAtLeast(0L)
    val length: Long get() = (end - start + 1L).coerceAtLeast(1L)
    val complete: Boolean get() = remaining == 0L
}

data class ContentRangeInfo(
    val start: Long,
    val end: Long,
    val total: Long?,
) {
    companion object {
        private val RANGE_REGEX = Regex(
            """^bytes\s+(\d+)-(\d+)/(\d+|\*)$""",
            RegexOption.IGNORE_CASE,
        )
        private val UNSATISFIED_REGEX = Regex(
            """^bytes\s+\*/(\d+)$""",
            RegexOption.IGNORE_CASE,
        )

        fun parse(header: String?): ContentRangeInfo? {
            val trimmed = header?.trim() ?: return null
            val match = RANGE_REGEX.matchEntire(trimmed) ?: return null
            val start = match.groupValues[1].toLongOrNull() ?: return null
            val end = match.groupValues[2].toLongOrNull() ?: return null
            if (end < start) return null
            val totalPart = match.groupValues[3]
            val total = if (totalPart == "*") {
                null
            } else {
                totalPart.toLongOrNull() ?: return null
            }
            return ContentRangeInfo(start = start, end = end, total = total)
        }

        fun parseUnsatisfiedTotal(header: String?): Long? {
            val trimmed = header?.trim() ?: return null
            val match = UNSATISFIED_REGEX.matchEntire(trimmed) ?: return null
            return match.groupValues[1].toLongOrNull()
        }
    }
}

fun parseRetryAfterSeconds(
    value: String?,
    nowEpochMs: Long = System.currentTimeMillis(),
): Long? {
    val trimmed = value?.trim().orEmpty()
    if (trimmed.isEmpty()) return null
    trimmed.toLongOrNull()?.let { return it.coerceAtLeast(0L) }
    return try {
        val retryEpochMs = ZonedDateTime
            .parse(trimmed, DateTimeFormatter.RFC_1123_DATE_TIME)
            .toInstant()
            .toEpochMilli()
        ((retryEpochMs - nowEpochMs) / 1000L).coerceAtLeast(0L)
    } catch (_: DateTimeException) {
        null
    }
}

object PartMap {
    fun encode(ranges: List<PartRange>): String = ranges.joinToString(";") { range ->
        val end = range.end
        val maxDone = (end - range.start + 1L).coerceAtLeast(0L)
        val clampedDone = range.done.get().coerceIn(0L, maxDone)
        "${range.start}-$end:$clampedDone"
    }

    fun decode(encoded: String, totalBytes: Long): MutableList<PartRange>? {
        if (totalBytes <= 0L || encoded.isBlank()) return null
        val parts = encoded.split(';').filter { it.isNotEmpty() }
        if (parts.isEmpty()) return null

        val result = ArrayList<PartRange>(parts.size)
        for (token in parts) {
            val colonIdx = token.indexOf(':')
            if (colonIdx <= 0 || colonIdx != token.lastIndexOf(':')) return null
            val rangeSpec = token.substring(0, colonIdx)
            val doneSpec = token.substring(colonIdx + 1)

            val dashIdx = rangeSpec.indexOf('-')
            if (dashIdx <= 0 || dashIdx != rangeSpec.lastIndexOf('-')) return null
            val start = rangeSpec.substring(0, dashIdx).toLongOrNull() ?: return null
            val end = rangeSpec.substring(dashIdx + 1).toLongOrNull() ?: return null
            val done = doneSpec.toLongOrNull() ?: return null
            if (start < 0L || end < start) return null

            val length = end - start + 1L
            result.add(PartRange(start = start, end = end, done = done.coerceIn(0L, length)))
        }

        result.sortBy { it.start }
        if (result.first().start != 0L || result.last().end != totalBytes - 1L) return null
        for (i in 1 until result.size) {
            if (result[i].start != result[i - 1].end + 1L) return null
        }
        return result
    }

    fun equal(
        totalBytes: Long,
        parts: Int,
        completedMask: Long = 0L,
        offsets: String = "",
    ): MutableList<PartRange> {
        if (totalBytes <= 0L) return mutableListOf()
        val count = parts.coerceAtLeast(1).toLong().coerceAtMost(totalBytes).toInt()
        val offsetMap = parseOffsets(offsets)
        val chunk = totalBytes / count
        val result = ArrayList<PartRange>(count)

        for (i in 0 until count) {
            val start = i * chunk
            val end = if (i == count - 1) totalBytes - 1L else start + chunk - 1L
            val length = end - start + 1L
            val completed = i < 64 && ((completedMask shr i) and 1L) == 1L
            val done = if (completed) {
                length
            } else {
                (offsetMap[i] ?: 0L).coerceIn(0L, length)
            }
            result.add(PartRange(start = start, end = end, done = done))
        }
        return result
    }

    fun splitInHalf(victim: PartRange, minChunkBytes: Long): PartRange? = synchronized(victim) {
        val rem = victim.remaining
        if (rem < 2L || rem / 2L < minChunkBytes) return null
        val middle = victim.position + rem / 2L
        val split = PartRange(start = middle, end = victim.end, done = 0L).also {
            it.active = true
        }
        victim.end = middle - 1L
        split
    }

    fun fractions(encoded: String, totalBytes: Long): List<Float>? {
        val ranges = decode(encoded, totalBytes) ?: return null
        return ranges.map { range ->
            (range.done.get().toDouble() / range.length.toDouble()).toFloat().coerceIn(0f, 1f)
        }
    }

    private fun parseOffsets(offsets: String): Map<Int, Long> {
        if (offsets.isBlank()) return emptyMap()
        return buildMap {
            for (entry in offsets.split(',')) {
                val colonIdx = entry.indexOf(':')
                if (colonIdx <= 0) continue
                val idx = entry.substring(0, colonIdx).trim().toIntOrNull() ?: continue
                val bytes = entry.substring(colonIdx + 1).trim().toLongOrNull() ?: continue
                if (bytes >= 0L) put(idx, bytes)
            }
        }
    }
}

object SegmentMap {
    const val MAX_BUCKETS = 16384
    const val STRIP_BUCKETS = 128

    fun bucketCount(total: Int): Int = if (total <= 0) 0 else total.coerceAtMost(MAX_BUCKETS)

    fun build(total: Int, fraction: (Int) -> Float): List<Float> {
        val buckets = bucketCount(total)
        if (buckets == 0) return emptyList()
        return List(buckets) { bucket ->
            val start = ((bucket.toLong() * total) / buckets).toInt()
            val end = (((bucket + 1L) * total) / buckets)
                .toInt()
                .coerceAtLeast(start + 1)
                .coerceAtMost(total)
            var sum = 0.0
            for (i in start until end) {
                sum += fraction(i).coerceIn(0f, 1f)
            }
            (sum / (end - start)).toFloat().coerceIn(0f, 1f)
        }
    }

    fun downsample(fractions: List<Float>, buckets: Int = STRIP_BUCKETS): List<Float> {
        if (fractions.isEmpty() || buckets <= 0) return emptyList()
        val total = fractions.size
        if (total <= buckets) return fractions.map { it.coerceIn(0f, 1f) }
        return List(buckets) { bucket ->
            val start = ((bucket.toLong() * total) / buckets).toInt()
            val end = (((bucket + 1L) * total) / buckets)
                .toInt()
                .coerceAtLeast(start + 1)
                .coerceAtMost(total)
            var sum = 0.0
            for (i in start until end) {
                sum += fractions[i].coerceIn(0f, 1f)
            }
            (sum / (end - start)).toFloat().coerceIn(0f, 1f)
        }
    }
}
