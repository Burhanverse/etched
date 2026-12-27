// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import com.etched.browser.engineapi.UserAgentPolicy
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URI

data class RemoteFilterPreset(
    val name: String,
    val url: String,
    val summary: String,
)

/**
 * Downloads remote hosts and Adblock filter lists over HTTPS off-main-thread,
 * normalizing GitHub/GitLab/Codeberg web URLs to raw file endpoints and enforcing
 * strict size, redirect, and private-network safety bounds.
 */
object RemoteFilterFetcher {

    const val MAX_DOWNLOAD_BYTES = 8 * 1024 * 1024
    const val CONNECT_TIMEOUT_MS = 10_000
    const val READ_TIMEOUT_MS = 15_000
    const val MAX_REDIRECTS = 3

    val PRESETS: List<RemoteFilterPreset> = listOf(
        RemoteFilterPreset(
            name = "StevenBlack Hosts",
            url = "https://raw.githubusercontent.com/StevenBlack/hosts/master/hosts",
            summary = "Unified adware + malware hosts",
        ),
        RemoteFilterPreset(
            name = "HaGeZi Light",
            url = "https://raw.githubusercontent.com/hagezi/dns-blocklists/main/adblock/light.txt",
            summary = "Lightweight ads & tracker blocklist",
        ),
        RemoteFilterPreset(
            name = "OISD Small",
            url = "https://small.oisd.nl/domainswild2",
            summary = "Low-breakage wildcard blocklist",
        ),
        RemoteFilterPreset(
            name = "Peter Lowe",
            url = "https://pgl.yoyo.org/adservers/serverlist.php?hostformat=hosts&showintro=0&mimetype=plaintext",
            summary = "Compact classic adserver hosts",
        ),
    )

    fun normalizeRemoteUrl(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        val githubBlob = Regex("^https://github\\.com/([^/]+/[^/]+)/blob/(.+)$")
        githubBlob.matchEntire(trimmed)?.let { m ->
            return "https://raw.githubusercontent.com/${m.groupValues[1]}/${m.groupValues[2]}"
        }
        val gitlabBlob = Regex("^https://gitlab\\.com/(.+)/-/blob/(.+)$")
        gitlabBlob.matchEntire(trimmed)?.let { m ->
            return "https://gitlab.com/${m.groupValues[1]}/-/raw/${m.groupValues[2]}"
        }
        val codebergBlob = Regex("^https://codeberg\\.org/([^/]+/[^/]+)/src/branch/(.+)$")
        codebergBlob.matchEntire(trimmed)?.let { m ->
            return "https://codeberg.org/${m.groupValues[1]}/raw/branch/${m.groupValues[2]}"
        }
        return trimmed
    }

    fun isValidHttpsUrl(raw: String): Boolean {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("https://") || trimmed.any { it.isWhitespace() }) return false
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return false
        if (uri.scheme != "https") return false
        if (!uri.userInfo.isNullOrEmpty()) return false
        val cleanHost = uri.host?.trim()?.removePrefix("[")?.removeSuffix("]")?.lowercase() ?: return false
        if (com.etched.browser.engineapi.PublicNetworkPolicy.isBlockedHostname(cleanHost)) return false
        val isIpLiteral = cleanHost.contains(':') || cleanHost.all { it.isDigit() || it == '.' }
        if (isIpLiteral) {
            val addr = runCatching { java.net.InetAddress.getByName(cleanHost) }.getOrNull() ?: return false
            if (!com.etched.browser.engineapi.PublicNetworkPolicy.isPublicIpAddress(addr)) return false
        }
        return true
    }

    fun inferListName(url: String): String {
        val uri = runCatching { URI(url) }.getOrNull() ?: return "Remote List"
        val host = uri.host?.lowercase().orEmpty()
        val segments = uri.path.orEmpty().split('/').filter { it.isNotBlank() }
        if (host == "raw.githubusercontent.com" && segments.size >= 2) {
            return "${segments[0]}/${segments[1]}"
        }
        val last = segments.lastOrNull()
        return if (!last.isNullOrBlank()) last else host.ifBlank { "Remote List" }
    }

    /**
     * [userAgentProvider] supplies the live stock Firefox UA (see
     * UserAgentPolicy) so filter-list requests present the same identity as
     * page loads. The fetch fails closed when no genuine UA is available
     * instead of sending a platform or branded identity.
     */
    fun fetch(rawUrl: String, userAgentProvider: () -> String? = { null }): Result<String> {
        var currentUrl = normalizeRemoteUrl(rawUrl)
        if (!isValidHttpsUrl(currentUrl)) {
            return Result.failure(IllegalArgumentException("Only valid public HTTPS URLs are supported"))
        }
        val userAgent = userAgentProvider()?.takeIf { UserAgentPolicy.isGenuineFirefoxUserAgent(it) }
            ?: return Result.failure(IllegalStateException("User agent unavailable"))

        var redirects = 0
        while (true) {
            val conn = com.etched.browser.engineapi.PublicNetworkPolicy.openPinnedConnection(
                rawUrl = currentUrl,
                requireHttps = true,
                connectTimeoutMs = CONNECT_TIMEOUT_MS,
                readTimeoutMs = READ_TIMEOUT_MS,
            ) ?: return Result.failure(IllegalArgumentException("Only valid public HTTPS URLs are supported"))
            try {
                conn.setRequestProperty("Accept", "text/plain, */*")
                conn.setRequestProperty("User-Agent", userAgent)

                val code = conn.responseCode
                if (code in 300..399) {
                    val location = conn.getHeaderField("Location")
                    if (location.isNullOrBlank() || redirects >= MAX_REDIRECTS) {
                        return Result.failure(IllegalStateException("Too many redirects"))
                    }
                    val resolved = runCatching { URI(currentUrl).resolve(location).toString() }.getOrNull()
                    if (resolved == null || !isValidHttpsUrl(resolved)) {
                        return Result.failure(IllegalArgumentException("Unsafe redirect target"))
                    }
                    currentUrl = resolved
                    redirects++
                    continue
                }
                if (code !in 200..299) {
                    return Result.failure(IllegalStateException("HTTP $code"))
                }
                val contentLen = conn.contentLengthLong
                if (contentLen > MAX_DOWNLOAD_BYTES) {
                    return Result.failure(IllegalStateException("File exceeds 8 MB limit"))
                }
                val body = conn.inputStream.use { input ->
                    val out = ByteArrayOutputStream()
                    val buf = ByteArray(8 * 1024)
                    var total = 0
                    while (true) {
                        val read = input.read(buf)
                        if (read < 0) break
                        total += read
                        if (total > MAX_DOWNLOAD_BYTES) {
                            return Result.failure(IllegalStateException("File exceeds 8 MB limit"))
                        }
                        out.write(buf, 0, read)
                    }
                    out.toString(Charsets.UTF_8.name())
                }
                return Result.success(body)
            } catch (e: Exception) {
                val msg = e.message?.takeIf { it.isNotBlank() } ?: "Network error"
                return Result.failure(IllegalStateException(msg))
            } finally {
                conn.disconnect()
            }
        }
    }
}
