// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.engineapi

import java.net.URI

enum class ContentPermissionDecision {
    ALLOW_SILENT,
    PROMPT_LOCATION,
    PROMPT_NOTIFICATIONS,
    DENY,
}

object SitePermissionPolicy {
    fun originKey(rawOrigin: String?): String? {
        val trimmed = rawOrigin?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase() ?: return null
        if (scheme != "http" && scheme != "https") return null
        val host = uri.host?.lowercase()?.takeIf { it.isNotBlank() } ?: return null
        val port = uri.port
        val includePort = port > 0 && !((scheme == "http" && port == 80) || (scheme == "https" && port == 443))
        return if (includePort) "$scheme://$host:$port" else "$scheme://$host"
    }

    fun isSecureOriginForSensitivePermission(rawOrigin: String?): Boolean {
        val key = originKey(rawOrigin) ?: return false
        if (key.startsWith("https://")) return true
        val hostPort = key.removePrefix("http://")
        val host = if (hostPort.startsWith("[")) {
            hostPort.substringBefore(']') + "]"
        } else {
            hostPort.substringBefore(':')
        }
        return host == "localhost" || host == "127.0.0.1" || host == "[::1]"
    }

    fun classifyContentPermission(
        isGeolocation: Boolean,
        isNotification: Boolean,
        isAutoplayInaudible: Boolean,
    ): ContentPermissionDecision = when {
        isGeolocation -> ContentPermissionDecision.PROMPT_LOCATION
        isNotification -> ContentPermissionDecision.PROMPT_NOTIFICATIONS
        isAutoplayInaudible -> ContentPermissionDecision.ALLOW_SILENT
        else -> ContentPermissionDecision.DENY
    }
}
