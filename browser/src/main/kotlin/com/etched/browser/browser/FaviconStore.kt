// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.etched.browser.engineapi.UrlParser
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

/**
 * Site icons for shortcuts, bookmarks and tab rows.
 *
 * Privacy: fetches only `https://<host>/favicon.ico` from the site itself (no third-party
 * icon service), only for hosts already in history/bookmarks/open tabs, never for private tabs.
 * Icons are cached as 64px PNG in cacheDir; a failed host is remembered (empty marker file)
 * for [RETRY_AFTER_MS] so we don't refetch on every frame.
 */
class FaviconStore(
    cacheDir: File,
    private val canFetch: () -> Boolean = { true },
    private val fetcher: ((String) -> ByteArray?)? = null,
    private val userAgentProvider: () -> String? = { null },
) {
    private val dir = File(cacheDir, "favicons").apply { mkdirs() }
    private val inFlight = ConcurrentHashMap.newKeySet<String>()
    private val _icons = MutableStateFlow<Map<String, Bitmap>>(emptyMap())
    val icons: StateFlow<Map<String, Bitmap>> = _icons.asStateFlow()

    /** Cached icon for [url]'s host, or null; schedules a background load when missing. */
    fun iconFor(url: String): Bitmap? {
        val host = hostKey(url) ?: return null
        _icons.value[host]?.let { return it }
        if (!canFetch()) return null
        request(host)
        return null
    }

    private fun request(host: String) {
        if (!inFlight.add(host)) return
        BgExecutors.io.execute {
            try {
                val file = File(dir, "$host.png")
                val fresh = file.isFile && (file.length() > 0 || System.currentTimeMillis() - file.lastModified() < RETRY_AFTER_MS)
                val bmp = if (fresh) {
                    if (file.length() > 0) BitmapFactory.decodeFile(file.absolutePath) else null
                } else {
                    download(host).also { saved -> writeCache(file, saved) }
                }
                if (bmp != null) _icons.value = _icons.value + (host to bmp)
            } catch (_: Throwable) {
                // Best effort: letter badge stays.
            } finally {
                // Keep failed hosts marked in-flight for this process; marker file covers restarts.
                if (_icons.value.containsKey(host)) inFlight.remove(host)
            }
        }
    }

    private fun download(host: String): Bitmap? {
        val url = "https://$host/favicon.ico"
        val bytes = if (fetcher != null) {
            fetcher.invoke(url) ?: return null
        } else {
            // Fallback transport presents the live stock Firefox UA (see
            // UserAgentPolicy) and fails closed without one.
            val userAgent = userAgentProvider()
                ?.takeIf { com.etched.browser.engineapi.UserAgentPolicy.isGenuineFirefoxUserAgent(it) }
                ?: return null
            val conn = URL(url).openConnection() as HttpURLConnection
            conn.connectTimeout = 5_000
            conn.readTimeout = 5_000
            conn.instanceFollowRedirects = true
            conn.setRequestProperty("Accept", "image/*")
            conn.setRequestProperty("User-Agent", userAgent)
            try {
                if (conn.responseCode !in 200..299) return null
                conn.inputStream.use { it.readBytes() }
            } finally {
                conn.disconnect()
            }
        }
        if (bytes.isEmpty() || bytes.size > 512 * 1024) return null
        val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        if (raw.width < 8 || raw.height < 8) return null
        return if (raw.width == SIZE && raw.height == SIZE) raw else Bitmap.createScaledBitmap(raw, SIZE, SIZE, true)
    }

    private fun writeCache(file: File, bmp: Bitmap?) {
        FileOutputStream(file).use { out -> bmp?.compress(Bitmap.CompressFormat.PNG, 100, out) }
    }

    private fun hostKey(url: String): String? {
        if (!url.startsWith("http://") && !url.startsWith("https://")) return null
        return UrlParser.displayHost(url).substringBefore(':').lowercase().takeIf {
            it.isNotBlank() && it.all { c -> c.isLetterOrDigit() || c == '.' || c == '-' }
        }
    }

    private companion object {
        const val SIZE = 64
        const val RETRY_AFTER_MS = 7L * 24 * 60 * 60 * 1000
    }
}
