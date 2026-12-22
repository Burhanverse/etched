// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.synconline

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

data class WebDavConfig(
    val baseUrl: String,
    val username: String,
    val password: String,
)

data class WebDavTestResult(
    val ok: Boolean,
    val hasExistingVault: Boolean = false,
    val message: String,
)

interface WebDavCredentialStore {
    fun load(): WebDavConfig?
    fun save(config: WebDavConfig)
    fun clear()
}

object WebDavUrlRules {
    /**
     * Validates and canonicalizes a WebDAV base URL with a single trailing slash.
     * Production always requires HTTPS; [allowLoopbackHttp] is strictly for local unit tests.
     */
    fun normalizeBaseUrl(raw: String, allowLoopbackHttp: Boolean = false): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed.length > 1024) return null
        if (trimmed.any { it < ' ' || it == '\u007F' }) return null
        val parsed = trimmed.toHttpUrlOrNull() ?: return null
        if (parsed.username.isNotEmpty() || parsed.password.isNotEmpty()) return null
        if (parsed.query != null || parsed.fragment != null) return null
        val isHttps = parsed.scheme == "https"
        val isAllowedTestLoopback = allowLoopbackHttp && parsed.scheme == "http" &&
            (parsed.host == "127.0.0.1" || parsed.host == "localhost" || parsed.host == "::1")
        if (!isHttps && !isAllowedTestLoopback) return null
        val withSlash = if (parsed.encodedPath.endsWith('/')) {
            parsed
        } else {
            parsed.newBuilder().addPathSegment("").build()
        }
        return withSlash.toString()
    }

    /**
     * Resolves a relative sync path (e.g. `EtchedSync/vault.meta.esync`) strictly inside [baseUrl].
     * Rejects traversal segments (`..`, `.`) and backslashes.
     */
    fun resolveChildUrl(baseUrl: HttpUrl, relativePath: String, asCollection: Boolean = false): HttpUrl? {
        val clean = relativePath.trim().trim('/')
        if (clean.isEmpty()) {
            return if (baseUrl.encodedPath.endsWith('/')) baseUrl else baseUrl.newBuilder().addPathSegment("").build()
        }
        val segments = clean.split('/').filter { it.isNotEmpty() }
        if (segments.any { it == "." || it == ".." || it.contains('\\') || it.any { ch -> ch < ' ' } }) {
            return null
        }
        val b = baseUrl.newBuilder()
        if (!baseUrl.encodedPath.endsWith('/')) {
            b.addPathSegment("")
        }
        for (seg in segments) {
            b.addPathSegment(seg)
        }
        if (asCollection) {
            b.addPathSegment("")
        }
        return b.build()
    }

    fun isSameOrigin(a: HttpUrl, b: HttpUrl): Boolean =
        a.scheme == b.scheme && a.host.equals(b.host, ignoreCase = true) && a.port == b.port

    fun displayNameFor(baseUrl: String): String {
        val parsed = baseUrl.toHttpUrlOrNull() ?: return "WebDAV"
        val segs = parsed.pathSegments.filter { it.isNotBlank() }
        return segs.lastOrNull()?.takeIf { it.isNotBlank() } ?: parsed.host
    }

    fun parseRetryAfterSeconds(headerValue: String?, nowEpochMs: Long = System.currentTimeMillis()): Long? {
        val v = headerValue?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        v.toLongOrNull()?.let { return it.coerceIn(1L, 3600L) }
        return runCatching {
            val date = ZonedDateTime.parse(v, DateTimeFormatter.RFC_1123_DATE_TIME)
            val deltaSec = (date.toInstant().toEpochMilli() - nowEpochMs) / 1000L
            deltaSec.coerceIn(1L, 3600L)
        }.getOrNull()
    }

    fun parseHttpDateEpochMs(headerValue: String?): Long {
        val v = headerValue?.trim()?.takeIf { it.isNotEmpty() } ?: return 0L
        return runCatching {
            ZonedDateTime.parse(v, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli()
        }.getOrDefault(0L)
    }

    fun normalizeEtag(raw: String?): String? =
        raw?.trim()?.takeIf { it.isNotEmpty() && it.length <= 256 }

    fun decodePathSegment(encoded: String): String =
        java.net.URLDecoder.decode(encoded.replace("+", "%2B"), "UTF-8")

    fun normalizedPathKey(path: String): String {
        val parts = path.split('/').filter { it.isNotEmpty() }.map { seg ->
            decodePathSegment(seg)
        }
        return "/" + parts.joinToString("/")
    }
}
