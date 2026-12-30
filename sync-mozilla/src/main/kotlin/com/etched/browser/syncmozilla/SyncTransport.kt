// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Tara Browser (https://github.com/Kjell6/Tara-Browser, commit 4f75150), GPL-3.0

package com.etched.browser.syncmozilla

import java.net.HttpURLConnection
import java.net.URL

data class SyncHttpRequest(
    val method: String,
    val url: URL,
    val headers: Map<String, String>,
    val body: ByteArray?,
)

data class SyncHttpResponse(
    val statusCode: Int,
    /** Response headers with lowercased names, copied before disconnect. */
    val headers: Map<String, String>,
    val body: ByteArray,
) {
    fun header(name: String): String? = headers[name.lowercase()]
}

interface SyncHttpTransport {
    fun execute(request: SyncHttpRequest): SyncHttpResponse
}

/**
 * Blocking `HttpURLConnection` transport with redirects disabled (SPEC §7).
 * Callers must stay off the main thread.
 */
class UrlConnectionTransport(
    private val connectTimeoutMs: Int = 30_000,
    private val readTimeoutMs: Int = 60_000,
) : SyncHttpTransport {
    override fun execute(request: SyncHttpRequest): SyncHttpResponse {
        val connection = request.url.openConnection() as HttpURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.requestMethod = request.method
            connection.connectTimeout = connectTimeoutMs
            connection.readTimeout = readTimeoutMs
            for ((name, value) in request.headers) {
                connection.setRequestProperty(name, value)
            }
            val body = request.body
            if (body != null) {
                connection.doOutput = true
                connection.outputStream.use { it.write(body) }
            }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val data = stream?.use { it.readBytes() } ?: ByteArray(0)
            val responseHeaders = linkedMapOf<String, String>()
            for ((key, values) in connection.headerFields) {
                if (key != null && values.isNotEmpty()) {
                    responseHeaders[key.lowercase()] = values.first()
                }
            }
            return SyncHttpResponse(code, responseHeaders, data)
        } finally {
            connection.disconnect()
        }
    }
}
