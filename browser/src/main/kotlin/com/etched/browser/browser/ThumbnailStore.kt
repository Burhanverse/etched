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
 * Tab switcher reads from disk/cache and never queries the engine.
 */
class ThumbnailStore(cacheDir: File) {
    private val thumbsDir = File(cacheDir, "thumbs_v2")
    private val cache = object : LruCache<String, Bitmap>(24) {}
    private val _bitmaps = MutableStateFlow<Map<String, Bitmap>>(emptyMap())
    val bitmaps: StateFlow<Map<String, Bitmap>> = _bitmaps.asStateFlow()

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
            if (!thumbsDir.exists()) thumbsDir.mkdirs()
            val cropH = (bitmap.width * 0.72f).toInt().coerceIn(1, bitmap.height)
            val cropped = if (cropH < bitmap.height) {
                Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, cropH)
            } else {
                bitmap
            }
            val targetW = cropped.width.coerceAtMost(960)
            val scale = targetW.toFloat() / cropped.width.coerceAtLeast(1)
            val targetH = (cropped.height * scale).toInt().coerceAtLeast(1)
            val scaled = if (targetW < cropped.width) {
                Bitmap.createScaledBitmap(cropped, targetW, targetH, true)
            } else {
                cropped
            }
            if (cropped !== bitmap && cropped !== scaled) cropped.recycle()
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
                scaled.compress(fmt, 92, out)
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
}
