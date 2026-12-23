// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.etched.browser.engineapi.PublicNetworkPolicy
import com.etched.browser.engineapi.WebAppIconCandidate
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URI

/**
 * SSRF-safe, bounded icon fetcher and local disk store for installed web apps.
 * Reuses `PublicNetworkPolicy.openPinnedConnection` to block loopback, private, link-local,
 * metadata, and DNS-rebinding targets.
 */
object WebAppIconFetcher {
    private const val MAX_ICON_BYTES = 1024 * 1024 // 1 MiB
    private const val MAX_REDIRECTS = 3
    private const val MAX_DECODE_DIM = 512
    private const val DIR_NAME = "web_apps"

    fun iconFile(filesDir: File, appId: String): File =
        File(File(filesDir, DIR_NAME), "$appId.png")

    fun deleteIcon(filesDir: File, appId: String) {
        runCatching { iconFile(filesDir, appId).delete() }
    }

    fun loadSavedIcon(iconPath: String): Bitmap? {
        if (iconPath.isBlank()) return null
        val f = File(iconPath)
        if (!f.isFile) return null
        return runCatching { BitmapFactory.decodeFile(f.absolutePath) }.getOrNull()
    }

    /** Downloads the best raster icon from [candidates], or returns null on error/unsafe URL. */
    fun fetchBestIcon(
        candidates: List<WebAppIconCandidate>,
        requireHttps: Boolean,
        userAgent: String,
    ): Pair<Bitmap, Boolean>? {
        val ordered = candidates.sortedWith(
            compareByDescending<WebAppIconCandidate> { it.isMaskable }
                .thenByDescending { it.type == "image/png" || it.type == "image/webp" }
                .thenByDescending { if (it.sizePx in 128..512) it.sizePx else 0 }
                .thenByDescending { it.sizePx },
        )
        for (cand in ordered) {
            if (cand.type == "image/svg+xml") continue
            val bytes = fetchPublicBytes(cand.url, requireHttps, userAgent) ?: continue
            val bmp = decodeBounded(bytes) ?: continue
            return bmp to cand.isMaskable
        }
        return null
    }

    fun saveIconPng(filesDir: File, appId: String, bitmap: Bitmap): String? {
        return runCatching {
            val dir = File(filesDir, DIR_NAME)
            if (!dir.exists()) dir.mkdirs()
            val target = File(dir, "$appId.png")
            val tmp = File(dir, "$appId.png.tmp")
            FileOutputStream(tmp).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
            target.absolutePath
        }.getOrNull()
    }

    private fun fetchPublicBytes(
        startUrl: String,
        requireHttps: Boolean,
        userAgent: String,
    ): ByteArray? {
        var currentUrl = startUrl
        val startUri = runCatching { URI(startUrl) }.getOrNull() ?: return null
        val startOrigin = WebAppManifestValidator.originOf(startUri) ?: return null
        var redirects = 0
        while (redirects <= MAX_REDIRECTS) {
            var conn: HttpURLConnection? = null
            try {
                conn = PublicNetworkPolicy.openPinnedConnection(
                    rawUrl = currentUrl,
                    requireHttps = requireHttps,
                    connectTimeoutMs = 5_000,
                    readTimeoutMs = 5_000,
                ) ?: return null
                conn.setRequestProperty("User-Agent", userAgent)
                conn.setRequestProperty("Accept", "image/png,image/webp,image/*;q=0.8")
                conn.connect()
                val code = conn.responseCode
                if (code in 300..399) {
                    val loc = conn.getHeaderField("Location")?.takeIf { it.isNotBlank() } ?: return null
                    val next = runCatching { URI(currentUrl).resolve(loc) }.getOrNull() ?: return null
                    if (WebAppManifestValidator.originOf(next) != startOrigin) return null
                    currentUrl = next.toString()
                    redirects++
                    continue
                }
                if (code !in 200..299) return null
                val contentLength = conn.contentLengthLong
                if (contentLength > MAX_ICON_BYTES) return null
                val out = ByteArrayOutputStream()
                conn.inputStream.use { input ->
                    val buf = ByteArray(8192)
                    var total = 0
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        total += n
                        if (total > MAX_ICON_BYTES) return null
                        out.write(buf, 0, n)
                    }
                }
                return out.toByteArray()
            } catch (_: Exception) {
                return null
            } finally {
                conn?.disconnect()
            }
        }
        return null
    }

    private fun decodeBounded(bytes: ByteArray): Bitmap? {
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            val w = bounds.outWidth
            val h = bounds.outHeight
            if (w <= 0 || h <= 0) return null
            var sample = 1
            while (w / sample > MAX_DECODE_DIM || h / sample > MAX_DECODE_DIM) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        }.getOrNull()
    }
}
