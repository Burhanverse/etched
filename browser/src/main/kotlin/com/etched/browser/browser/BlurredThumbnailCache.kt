// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import android.graphics.Bitmap
import android.util.LruCache
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Off-main-thread, memory-only LRU cache of downscaled, opaque frosted-glass
 * thumbnails for Cover overview cards.
 *
 * - Downscales source bitmaps by ~1/6 (max 180px wide) and runs a fast pure-Kotlin
 *   2-pass sliding-window box blur (no RenderScript, no live per-frame blur).
 * - Invalidates entries automatically when [ThumbnailStore] bumps a tab's version.
 * - Private tab entries live in memory only and are wiped on close / session end.
 */
class BlurredThumbnailCache(
    maxEntries: Int = MAX_ENTRIES,
) {
    private data class Entry(
        val version: Long,
        val bitmap: Bitmap,
        val isPrivate: Boolean,
    )

    private val mainHandler by lazy { android.os.Handler(android.os.Looper.getMainLooper()) }

    private val cache = object : LruCache<String, Entry>(maxEntries.coerceAtLeast(1)) {
        override fun entryRemoved(
            evicted: Boolean,
            key: String,
            oldValue: Entry,
            newValue: Entry?,
        ) {
            if (oldValue.bitmap !== newValue?.bitmap && !oldValue.bitmap.isRecycled) {
                runCatching {
                    mainHandler.postDelayed({ if (!oldValue.bitmap.isRecycled) oldValue.bitmap.recycle() }, 250L)
                }.onFailure { if (!oldValue.bitmap.isRecycled) oldValue.bitmap.recycle() }
            }
            super.entryRemoved(evicted, key, oldValue, newValue)
        }
    }
    private val inFlight = Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())
    private val privateIds = Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())
    private val _bitmaps = MutableStateFlow<Map<String, Bitmap>>(emptyMap())
    val bitmaps: StateFlow<Map<String, Bitmap>> = _bitmaps.asStateFlow()

    private val publishTick = AtomicInteger(0)

    fun getCached(tabId: String, expectedVersion: Long): Bitmap? {
        val entry = cache.get(tabId) ?: return null
        if (entry.version != expectedVersion || entry.bitmap.isRecycled) {
            cache.remove(tabId)
            return null
        }
        return entry.bitmap
    }

    /**
     * Requests off-thread generation of a downscaled blurred bitmap for [tabId]
     * if not already cached at [version] or currently in-flight.
     */
    fun request(
        tabId: String,
        source: Bitmap?,
        version: Long,
        isPrivate: Boolean,
    ) {
        if (source == null || source.isRecycled) return
        val existing = cache.get(tabId)
        if (existing != null && existing.version == version && !existing.bitmap.isRecycled) {
            return
        }
        val flightKey = "$tabId#$version"
        if (!inFlight.add(flightKey)) return
        if (isPrivate) privateIds.add(tabId)

        BgExecutors.io.execute {
            try {
                if (source.isRecycled) return@execute
                val blurred = createBlurredBitmap(source) ?: return@execute
                if (isPrivate && !privateIds.contains(tabId)) {
                    // Private session ended while blur was running: discard immediately.
                    if (!blurred.isRecycled) blurred.recycle()
                    return@execute
                }
                cache.put(tabId, Entry(version = version, bitmap = blurred, isPrivate = isPrivate))
                publishSnapshot()
            } finally {
                inFlight.remove(flightKey)
            }
        }
    }

    fun evict(tabId: String) {
        privateIds.remove(tabId)
        if (cache.remove(tabId) != null) {
            publishSnapshot()
        }
    }

    fun clearPrivate() {
        privateIds.clear()
        val snapshot = cache.snapshot()
        var removed = false
        for ((id, entry) in snapshot) {
            if (entry.isPrivate) {
                cache.remove(id)
                removed = true
            }
        }
        if (removed) {
            publishSnapshot()
        }
    }

    fun size(): Int = cache.size()

    fun trimMemory(aggressive: Boolean) {
        if (aggressive) {
            cache.evictAll()
        } else {
            cache.trimToSize(cache.maxSize() / 2)
        }
        publishSnapshot()
    }

    private fun publishSnapshot() {
        val snap = cache.snapshot()
        val map = HashMap<String, Bitmap>(snap.size)
        for ((id, entry) in snap) {
            if (!entry.bitmap.isRecycled) {
                map[id] = entry.bitmap
            }
        }
        publishTick.incrementAndGet()
        _bitmaps.value = map
    }

    companion object {
        const val MAX_ENTRIES = 16
        const val MAX_BLUR_WIDTH = 180
        const val DOWNSCALE_DIVISOR = 6
        const val BLUR_RADIUS = 10

        fun createBlurredBitmap(source: Bitmap): Bitmap? {
            if (source.isRecycled) return null
            val srcW = source.width.coerceAtLeast(1)
            val srcH = source.height.coerceAtLeast(1)
            val targetW = (srcW / DOWNSCALE_DIVISOR).coerceIn(24, MAX_BLUR_WIDTH)
            val scale = targetW.toFloat() / srcW.toFloat()
            val targetH = (srcH * scale).toInt().coerceAtLeast(24)

            val scaled = Bitmap.createScaledBitmap(source, targetW, targetH, true)
            val argb = if (scaled.config == Bitmap.Config.ARGB_8888) {
                scaled
            } else {
                scaled.copy(Bitmap.Config.ARGB_8888, true).also {
                    if (scaled !== source && !scaled.isRecycled) scaled.recycle()
                }
            }
            val pixels = IntArray(targetW * targetH)
            argb.getPixels(pixels, 0, targetW, 0, 0, targetW, targetH)
            blurPixels(pixels, targetW, targetH, BLUR_RADIUS)
            argb.setPixels(pixels, 0, targetW, 0, 0, targetW, targetH)
            return argb
        }

        /**
         * Fast 2-pass (horizontal + vertical) sliding-window box blur on ARGB
         * pixels in O(W * H) time, forcing output alpha to opaque 255.
         */
        fun blurPixels(pixels: IntArray, width: Int, height: Int, radius: Int) {
            if (width <= 1 || height <= 1 || radius <= 0) return
            val r = radius.coerceAtMost(minOf(width, height) - 1).coerceAtLeast(1)
            val window = r * 2 + 1
            val temp = IntArray(pixels.size)
            val opaqueAlpha = 255 shl 24

            // Horizontal pass -> temp
            for (y in 0 until height) {
                val rowOff = y * width
                var sumR = 0
                var sumG = 0
                var sumB = 0
                for (dx in -r..r) {
                    val c = pixels[rowOff + dx.coerceIn(0, width - 1)]
                    sumR += (c ushr 16) and 0xFF
                    sumG += (c ushr 8) and 0xFF
                    sumB += c and 0xFF
                }
                for (x in 0 until width) {
                    temp[rowOff + x] = opaqueAlpha or
                        ((sumR / window) shl 16) or
                        ((sumG / window) shl 8) or
                        (sumB / window)
                    val outIdx = rowOff + (x - r).coerceIn(0, width - 1)
                    val inIdx = rowOff + (x + r + 1).coerceIn(0, width - 1)
                    val cOut = pixels[outIdx]
                    val cIn = pixels[inIdx]
                    sumR += ((cIn ushr 16) and 0xFF) - ((cOut ushr 16) and 0xFF)
                    sumG += ((cIn ushr 8) and 0xFF) - ((cOut ushr 8) and 0xFF)
                    sumB += (cIn and 0xFF) - (cOut and 0xFF)
                }
            }

            // Vertical pass -> pixels
            for (x in 0 until width) {
                var sumR = 0
                var sumG = 0
                var sumB = 0
                for (dy in -r..r) {
                    val c = temp[dy.coerceIn(0, height - 1) * width + x]
                    sumR += (c ushr 16) and 0xFF
                    sumG += (c ushr 8) and 0xFF
                    sumB += c and 0xFF
                }
                for (y in 0 until height) {
                    pixels[y * width + x] = opaqueAlpha or
                        ((sumR / window) shl 16) or
                        ((sumG / window) shl 8) or
                        (sumB / window)
                    val outIdx = (y - r).coerceIn(0, height - 1) * width + x
                    val inIdx = (y + r + 1).coerceIn(0, height - 1) * width + x
                    val cOut = temp[outIdx]
                    val cIn = temp[inIdx]
                    sumR += ((cIn ushr 16) and 0xFF) - ((cOut ushr 16) and 0xFF)
                    sumG += ((cIn ushr 8) and 0xFF) - ((cOut ushr 8) and 0xFF)
                    sumB += (cIn and 0xFF) - (cOut and 0xFF)
                }
            }
        }
    }
}
