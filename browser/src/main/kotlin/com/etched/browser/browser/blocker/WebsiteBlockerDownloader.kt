// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from ClintGecko (https://github.com/jhaiian/ClintGecko, fb31510), GPL-3.0

package com.etched.browser.browser.blocker

import com.etched.browser.browser.RemoteFilterFetcher
import com.etched.browser.engineapi.PublicNetworkPolicy
import com.etched.browser.engineapi.UserAgentPolicy
import java.io.File
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URI

sealed class BlockerDownloadResult {
    data class Success(
        val etag: String?,
        val lastModified: String?,
        val bytesWritten: Long,
        val file: File,
    ) : BlockerDownloadResult()

    data object NotModified : BlockerDownloadResult()
    data class Failure(val message: String) : BlockerDownloadResult()
}

/**
 * Downloads category domain lists strictly over HTTPS with SSRF checks, size bounds,
 * conditional caching headers, and atomic temp-file writes so the last good list is
 * always preserved on failure.
 */
object WebsiteBlockerDownloader {
    const val MAX_DOWNLOAD_BYTES = 24L * 1024L * 1024L
    const val CONNECT_TIMEOUT_MS = 10_000
    const val READ_TIMEOUT_MS = 20_000
    const val MAX_REDIRECTS = 3

    fun download(
        url: String,
        destination: File,
        etag: String?,
        lastModified: String?,
        userAgentProvider: () -> String?,
    ): BlockerDownloadResult {
        val ua = userAgentProvider()?.takeIf {
            !UserAgentPolicy.containsBannedBrowserToken(it)
        } ?: return BlockerDownloadResult.Failure("Browser engine not ready")

        var currentUrl = url.trim()
        var redirects = 0
        while (true) {
            if (!RemoteFilterFetcher.isValidHttpsUrl(currentUrl)) {
                return BlockerDownloadResult.Failure("Blocked non-HTTPS or private download URL")
            }
            val uri = URI(currentUrl)
            val host = uri.host?.removePrefix("[")?.removeSuffix("]")
                ?: return BlockerDownloadResult.Failure("Invalid download host")
            val resolved = runCatching { InetAddress.getAllByName(host) }.getOrNull()
            if (resolved.isNullOrEmpty() || resolved.any { !PublicNetworkPolicy.isPublicIpAddress(it) }) {
                return BlockerDownloadResult.Failure("Blocked private network destination")
            }
            val conn = (uri.toURL().openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                requestMethod = "GET"
                setRequestProperty("User-Agent", ua)
                if (!etag.isNullOrBlank()) setRequestProperty("If-None-Match", etag)
                if (!lastModified.isNullOrBlank()) setRequestProperty("If-Modified-Since", lastModified)
            }
            try {
                val code = conn.responseCode
                if (code == HttpURLConnection.HTTP_NOT_MODIFIED) {
                    return BlockerDownloadResult.NotModified
                }
                if (code in 300..399) {
                    if (redirects++ >= MAX_REDIRECTS) {
                        return BlockerDownloadResult.Failure("Too many redirects")
                    }
                    val location = conn.getHeaderField("Location")
                        ?: return BlockerDownloadResult.Failure("Invalid redirect")
                    currentUrl = uri.resolve(location).toString()
                    continue
                }
                if (code !in 200..299) {
                    return BlockerDownloadResult.Failure("HTTP $code")
                }
                destination.parentFile?.mkdirs()
                val tmp = File(destination.parentFile, "${destination.name}.tmp")
                var bytesWritten = 0L
                try {
                    conn.inputStream.use { input ->
                        tmp.outputStream().use { output ->
                            val buf = ByteArray(16 * 1024)
                            while (true) {
                                val read = input.read(buf)
                                if (read < 0) break
                                bytesWritten += read
                                if (bytesWritten > MAX_DOWNLOAD_BYTES) {
                                    return BlockerDownloadResult.Failure("List exceeds size limit")
                                }
                                output.write(buf, 0, read)
                            }
                        }
                    }
                    if (bytesWritten <= 0L) {
                        return BlockerDownloadResult.Failure("Downloaded list was empty")
                    }
                    runCatching {
                        com.etched.browser.browser.AtomicFiles.moveReplacing(tmp, destination)
                    }.onFailure {
                        return BlockerDownloadResult.Failure("Could not save downloaded list")
                    }
                    return BlockerDownloadResult.Success(
                        etag = conn.getHeaderField("ETag"),
                        lastModified = conn.getHeaderField("Last-Modified"),
                        bytesWritten = bytesWritten,
                        file = destination,
                    )
                } finally {
                    if (tmp.exists()) tmp.delete()
                }
            } catch (e: Exception) {
                return BlockerDownloadResult.Failure(e.message ?: "Download failed")
            } finally {
                conn.disconnect()
            }
        }
    }
}
