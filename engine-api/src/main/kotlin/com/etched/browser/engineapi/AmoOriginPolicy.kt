// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.engineapi

import java.net.URI

/**
 * Origin policy restricting web-triggered extension installs to Mozilla AMO over HTTPS.
 */
object AmoOriginPolicy {
    const val AMO_ANDROID_URL = "https://addons.mozilla.org/android/"
    private const val AMO_HOST = "addons.mozilla.org"

    fun isAmoOrigin(rawUrl: String): Boolean {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return false
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase() ?: return false
        if (scheme != "https") return false
        if (!uri.userInfo.isNullOrEmpty()) return false
        val host = uri.host?.lowercase() ?: return false
        if (host != AMO_HOST) return false
        return uri.port == -1 || uri.port == 443
    }

    fun isAmoXpiUrl(rawUrl: String): Boolean {
        if (!isAmoOrigin(rawUrl)) return false
        val path = runCatching { URI(rawUrl.trim()).path }.getOrNull()?.lowercase() ?: return false
        return path.endsWith(".xpi")
    }
}
