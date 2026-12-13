// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.util.LruCache
import java.io.File
import java.io.FileOutputStream

/**
 * Off-main-thread WebP thumbnail store + in-memory LRU cache.
 * Tab switcher reads from disk/cache and never queries the engine.
 */
class ThumbnailStore(cacheDir: File) {
    private val thumbsDir = File(cacheDir, "thumbs")
    private val cache = object : LruCache<String, Bitmap>(24) {}

    fun getCached(tabId: String): Bitmap? = cache.get(tabId)

    fun loadAsync(tabId: String, onLoaded: (Bitmap?) -> Unit) {
        cache.get(tabId)?.let {
            onLoaded(it)
            return
        }
        BgExecutors.io.execute {
            val file = File(thumbsDir, "$tabId.webp")
            val bmp = if (file.isFile) BitmapFactory.decodeFile(file.absolutePath) else null
            if (bmp != null) cache.put(tabId, bmp)
            onLoaded(bmp)
        }
    }

    fun writeAsync(tabId: String, bitmap: Bitmap) {
        BgExecutors.io.execute {
            if (!thumbsDir.exists()) thumbsDir.mkdirs()
            val targetW = 360
            val scale = targetW.toFloat() / bitmap.width.coerceAtLeast(1)
            val targetH = (bitmap.height * scale).toInt().coerceAtLeast(1)
            val scaled = Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
            cache.put(tabId, scaled)

            val tmp = File(thumbsDir, "$tabId.webp.tmp")
            val dest = File(thumbsDir, "$tabId.webp")
            FileOutputStream(tmp).use { out ->
                val fmt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    Bitmap.CompressFormat.WEBP_LOSSY
                } else {
                    @Suppress("DEPRECATION")
                    Bitmap.CompressFormat.WEBP
                }
                scaled.compress(fmt, 78, out)
            }
            tmp.renameTo(dest)
        }
    }

    fun deleteAsync(tabId: String) {
        cache.remove(tabId)
        BgExecutors.io.execute {
            File(thumbsDir, "$tabId.webp").delete()
        }
    }
}
