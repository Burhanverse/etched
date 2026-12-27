// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.util.LruCache
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * Off-main-thread WebP thumbnail store + in-memory LRU cache.
 * Stores high-resolution portrait thumbnails (up to 1080px wide) so Cover Flow and Grid
 * cards render crisp previews without querying GeckoView.
 */
class ThumbnailStore(cacheDir: File) {
    private val thumbsDir = File(cacheDir, "thumbs_v4")
    private val legacyThumbsDirs = listOf(
        File(cacheDir, "thumbs_v2"),
        File(cacheDir, "thumbs_v3"),
    )
    private val mainHandler by lazy { android.os.Handler(android.os.Looper.getMainLooper()) }

    private val cache = object : LruCache<String, Bitmap>(MAX_CACHE_KB) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            (value.allocationByteCount / 1024).coerceAtLeast(1)

        override fun entryRemoved(
            evicted: Boolean,
            key: String,
            oldValue: Bitmap,
            newValue: Bitmap?,
        ) {
            // Delayed like BackdropSource: snapshot publishers swap the
            // exposed map right after eviction, so a brief grace period
            // keeps a still-composing frame from drawing a recycled bitmap.
            if (oldValue !== newValue && !oldValue.isRecycled) {
                runCatching {
                    mainHandler.postDelayed({ if (!oldValue.isRecycled) oldValue.recycle() }, 250L)
                }.onFailure { if (!oldValue.isRecycled) oldValue.recycle() }
            }
            super.entryRemoved(evicted, key, oldValue, newValue)
        }
    }
    private val _bitmaps = MutableStateFlow<Map<String, Bitmap>>(emptyMap())
    val bitmaps: StateFlow<Map<String, Bitmap>> = _bitmaps.asStateFlow()
    private val versions = ConcurrentHashMap<String, Long>()
    private val versionSeq = AtomicLong(1L)
    @Volatile
    private var legacyCleaned = false

    fun getCached(tabId: String): Bitmap? = cache.get(tabId)

    /**
     * Synchronously decodes a cached thumbnail for the active restored tab during
     * cold start. Must only be called from `BgExecutors.io`.
     */
    fun loadSyncForColdStart(tabId: String): Bitmap? {
        cache.get(tabId)?.takeUnless { it.isRecycled }?.let { return it }
        val file = File(thumbsDir, "$tabId.webp")
        val bmp = if (file.isFile) BitmapFactory.decodeFile(file.absolutePath) else null
        if (bmp != null) {
            cache.put(tabId, bmp)
            publishSnapshot()
        }
        return bmp
    }

    fun versionFor(tabId: String): Long = versions[tabId] ?: 0L

    private fun publishSnapshot() {
        _bitmaps.value = cache.snapshot() ?: emptyMap()
    }

    fun preloadAsync(tabIds: Collection<String>) {
        val missing = tabIds.filter { cache.get(it) == null }
        if (missing.isEmpty()) return
        BgExecutors.io.execute {
            var changed = false
            for (tabId in missing) {
                val file = File(thumbsDir, "$tabId.webp")
                val bmp = if (file.isFile) BitmapFactory.decodeFile(file.absolutePath) else null
                if (bmp != null) {
                    cache.put(tabId, bmp)
                    changed = true
                }
            }
            if (changed) publishSnapshot()
        }
    }

    fun loadAsync(tabId: String, onLoaded: (Bitmap?) -> Unit) {
        cache.get(tabId)?.let {
            onLoaded(it)
            return
        }
        BgExecutors.io.execute {
            val file = File(thumbsDir, "$tabId.webp")
            val bmp = if (file.isFile) BitmapFactory.decodeFile(file.absolutePath) else null
            if (bmp != null) {
                cache.put(tabId, bmp)
                publishSnapshot()
            }
            onLoaded(bmp)
        }
    }

    fun writeAsync(tabId: String, bitmap: Bitmap) {
        BgExecutors.io.execute {
            if (!legacyCleaned) {
                legacyCleaned = true
                for (legacyDir in legacyThumbsDirs) {
                    if (legacyDir.exists()) legacyDir.deleteRecursively()
                }
            }
            if (!thumbsDir.exists()) thumbsDir.mkdirs()
            val spec = computePortraitDimensions(bitmap.width, bitmap.height)
            val cropped = if (spec.cropHeight < bitmap.height) {
                Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, spec.cropHeight)
            } else {
                bitmap
            }
            val scaled = if (spec.targetWidth < cropped.width || spec.targetHeight < cropped.height) {
                Bitmap.createScaledBitmap(cropped, spec.targetWidth, spec.targetHeight, true)
            } else {
                cropped
            }
            if (cropped !== bitmap && cropped !== scaled) cropped.recycle()
            if (bitmap !== scaled && !bitmap.isRecycled) bitmap.recycle()
            versions[tabId] = versionSeq.incrementAndGet()
            cache.put(tabId, scaled)
            publishSnapshot()

            AtomicFiles.writeBytes(File(thumbsDir, "$tabId.webp")) { out ->
                val fmt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    Bitmap.CompressFormat.WEBP_LOSSY
                } else {
                    @Suppress("DEPRECATION")
                    Bitmap.CompressFormat.WEBP
                }
                scaled.compress(fmt, WEBP_QUALITY, out)
            }
        }
    }

    fun deleteAsync(tabId: String) {
        versions.remove(tabId)
        cache.remove(tabId)
        publishSnapshot()
        BgExecutors.io.execute {
            File(thumbsDir, "$tabId.webp").delete()
        }
    }

    fun trimMemory(aggressive: Boolean) {
        if (aggressive) {
            cache.evictAll()
        } else {
            cache.trimToSize(cache.maxSize() / 2)
        }
        publishSnapshot()
    }

    data class PortraitSpec(
        val cropHeight: Int,
        val targetWidth: Int,
        val targetHeight: Int,
    )

    companion object {
        const val MAX_CACHE_KB = 24 * 1024
        const val MAX_THUMB_WIDTH = 1080
        const val MAX_THUMB_HEIGHT = 2400
        const val WEBP_QUALITY = 92

        /**
         * Preserves the exact captured viewport aspect ratio without
         * horizontal or artificial vertical cropping; downscales uniformly
         * within [MAX_THUMB_WIDTH] x [MAX_THUMB_HEIGHT] without upscaling.
         */
        fun computePortraitDimensions(srcWidth: Int, srcHeight: Int): PortraitSpec {
            val w = srcWidth.coerceAtLeast(1)
            val h = srcHeight.coerceAtLeast(1)
            val scale = minOf(
                1f,
                MAX_THUMB_WIDTH.toFloat() / w.toFloat(),
                MAX_THUMB_HEIGHT.toFloat() / h.toFloat(),
            )
            val targetW = (w * scale).toInt().coerceAtLeast(1)
            val targetH = (h * scale).toInt().coerceAtLeast(1)
            return PortraitSpec(cropHeight = h, targetWidth = targetW, targetHeight = targetH)
        }
    }
}
