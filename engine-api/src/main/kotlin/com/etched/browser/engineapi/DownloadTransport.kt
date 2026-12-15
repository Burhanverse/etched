// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from ClintGecko (c) jhaiian, GPL-3.0

package com.etched.browser.engineapi

import java.io.Closeable
import java.io.InputStream

data class DownloadRequest(
    val url: String,
    val method: String = "GET",
    val referer: String? = null,
    val userAgent: String? = null,
    val headers: Map<String, String> = emptyMap(),
    val rangeStart: Long? = null,
    val rangeEnd: Long? = null,
    val isPrivate: Boolean = false,
    val readTimeoutMs: Long = 30_000L,
    val allowRedirects: Boolean = true,
) {
    init {
        require(url.isNotBlank()) { "url must not be blank" }
        require(method.isNotBlank()) { "method must not be blank" }
        require(rangeStart == null || rangeStart >= 0L) { "rangeStart must not be >= 0" }
        require(rangeEnd == null || (rangeStart != null && rangeEnd >= rangeStart)) {
            "rangeEnd requires rangeStart and must be >= rangeStart"
        }
        require(readTimeoutMs > 0L) { "readTimeoutMs must be > 0" }
    }

    fun rangeHeaderValue(): String? {
        val start = rangeStart ?: return null
        val end = rangeEnd
        return if (end != null) "bytes=$start-$rangeEnd" else "bytes=$start-"
    }
}

interface DownloadResponse : Closeable {
    val statusCode: Int
    val finalUri: String
    val headers: Map<String, String>
    val body: InputStream?

    fun header(name: String): String? =
        headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value

    fun setReadTimeoutMillis(timeoutMs: Long) {}
}

interface DownloadTransport {
    suspend fun execute(request: DownloadRequest): DownloadResponse
}
