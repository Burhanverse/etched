// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser.updater

import java.net.URI
import java.util.Locale

object UpdateUrlPolicy {
    fun isAllowedApiUrl(url: String?, debugMockBaseUrl: String? = null): Boolean {
        if (url.isNullOrBlank()) return false
        if (!debugMockBaseUrl.isNullOrBlank() && isLocalDebugMockUrl(url, debugMockBaseUrl)) {
            return true
        }
        return url == UpdaterConfig.RELEASES_API_URL
    }

    fun isAllowedDownloadUrl(url: String?, debugMockBaseUrl: String? = null): Boolean {
        if (url.isNullOrBlank()) return false
        if (!debugMockBaseUrl.isNullOrBlank() && isLocalDebugMockUrl(url, debugMockBaseUrl)) {
            return true
        }
        val uri = parseHttpsUri(url) ?: return false
        val host = uri.host?.lowercase(Locale.ROOT)?.trimEnd('.') ?: return false
        return host == "github.com" &&
            uri.rawPath.orEmpty().startsWith("/${UpdaterConfig.REPO_OWNER}/${UpdaterConfig.REPO_NAME}/releases/download/") &&
            url.startsWith(UpdaterConfig.ALLOWED_DOWNLOAD_PREFIX)
    }

    fun isAllowedRedirectTarget(url: String?, debugMockBaseUrl: String? = null): Boolean {
        if (url.isNullOrBlank()) return false
        if (!debugMockBaseUrl.isNullOrBlank() && isLocalDebugMockUrl(url, debugMockBaseUrl)) {
            return true
        }
        val uri = parseHttpsUri(url) ?: return false
        val host = uri.host?.lowercase(Locale.ROOT)?.trimEnd('.') ?: return false
        return host in UpdaterConfig.ALLOWED_ASSET_HOSTS
    }

    fun isAllowedHtmlUrl(url: String?): Boolean {
        val uri = parseHttpsUri(url) ?: return false
        val host = uri.host?.lowercase(Locale.ROOT)?.trimEnd('.') ?: return false
        return host == "github.com" &&
            uri.rawPath.orEmpty().startsWith("/${UpdaterConfig.REPO_OWNER}/${UpdaterConfig.REPO_NAME}/")
    }

    fun isValidApkSize(sizeBytes: Long): Boolean =
        sizeBytes in 1L..UpdaterConfig.MAX_APK_BYTES

    private fun parseHttpsUri(url: String?): URI? {
        if (url.isNullOrBlank()) return null
        val uri = runCatching { URI(url.trim()) }.getOrNull() ?: return null
        if (!uri.scheme.equals("https", ignoreCase = true)) return null
        if (!uri.userInfo.isNullOrEmpty()) return null
        if (uri.host.isNullOrBlank()) return null
        if (uri.port != -1 && uri.port != 443) return null
        if (hasPathTraversal(uri.rawPath)) return null
        return uri
    }

    private fun hasPathTraversal(rawPath: String?): Boolean {
        val path = rawPath ?: return false
        val lower = path.lowercase(Locale.ROOT)
        if (lower.contains("%2e") || lower.contains("%2f") || lower.contains("\\")) return true
        return path.split('/').any { it == ".." || it == "." }
    }

    private fun isLocalDebugMockUrl(url: String, debugMockBaseUrl: String): Boolean {
        val cleanBase = debugMockBaseUrl.trimEnd('/')
        if (!url.startsWith(cleanBase)) return false
        val uri = runCatching { URI(url) }.getOrNull() ?: return false
        val host = uri.host?.lowercase(Locale.ROOT) ?: return false
        return host == "127.0.0.1" || host == "localhost"
    }
}
