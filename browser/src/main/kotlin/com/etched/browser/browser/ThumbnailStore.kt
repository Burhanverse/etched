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

/**
 * Off-main-thread WebP thumbnail store + in-memory LRU cache.
 * Stores high-resolution portrait thumbnails (up to 1080px wide) so Cover Flow and Grid
 * cards render crisp previews without querying GeckoView.
 */
class ThumbnailStore(cacheDir: File) {
    private val thumbsDir = File(cacheDir, "thumbs_v3")
    private val legacyThumbsDir = File(cacheDir, "thumbs_v2")
    private val cache = object : LruCache<String, Bitmap>(24) {}
    private val _bitmaps = MutableStateFlow<Map<String, Bitmap>>(emptyMap())
    val bitmaps: StateFlow<Map<String, Bitmap>> = _bitmaps.asStateFlow()
    @Volatile
    private var legacyCleaned = false

    fun getCached(tabId: String): Bitmap? = cache.get(tabId)

    private fun publishSnapshot() {
        _bitmaps.value = cache.snapshot()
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
                if (legacyThumbsDir.exists()) legacyThumbsDir.deleteRecursively()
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
            cache.put(tabId, scaled)
            publishSnapshot()

            val tmp = File(thumbsDir, "$tabId.webp.tmp")
            val dest = File(thumbsDir, "$tabId.webp")
            FileOutputStream(tmp).use { out ->
                val fmt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    Bitmap.CompressFormat.WEBP_LOSSY
                } else {
                    @Suppress("DEPRECATION")
                    Bitmap.CompressFormat.WEBP
                }
                scaled.compress(fmt, WEBP_QUALITY, out)
            }
            tmp.renameTo(dest)
        }
    }

    fun deleteAsync(tabId: String) {
        cache.remove(tabId)
        publishSnapshot()
        BgExecutors.io.execute {
            File(thumbsDir, "$tabId.webp").delete()
        }
    }

    data class PortraitSpec(
        val cropHeight: Int,
        val targetWidth: Int,
        val targetHeight: Int,
    )

    companion object {
        const val MAX_THUMB_WIDTH = 1080
        const val PORTRAIT_ASPECT_HEIGHT_RATIO = 1.68f
        const val WEBP_QUALITY = 92

        fun computePortraitDimensions(srcWidth: Int, srcHeight: Int): PortraitSpec {
            val w = srcWidth.coerceAtLeast(1)
            val h = srcHeight.coerceAtLeast(1)
            val cropH = (w * PORTRAIT_ASPECT_HEIGHT_RATIO).toInt().coerceIn(1, h)
            val targetW = w.coerceAtMost(MAX_THUMB_WIDTH)
            val scale = targetW.toFloat() / w.toFloat()
            val targetH = (cropH * scale).toInt().coerceAtLeast(1)
            return PortraitSpec(cropHeight = cropH, targetWidth = targetW, targetHeight = targetH)
        }
    }
}
