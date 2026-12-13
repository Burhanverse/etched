// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.engineapi

import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/**
 * Parses omnibox input into a safe URL or search query URL.
 * Blocks dangerous schemes (javascript:, intent:, file:, data:) from user-typed URLs.
 */
object UrlParser {
    private val BLOCKED_SCHEMES = setOf("javascript", "intent", "file", "data", "vbscript")
    private val IPV4_OR_HOST_PORT =
        Regex("^(localhost|[a-zA-Z0-9-]+(\\.[a-zA-Z0-9-]+)*)(:\\d{1,5})?(/.*)?$")
    private val IPV6_BRACKET =
        Regex("^\\[[0-9a-fA-F:]+\\](:\\d{1,5})?(/.*)?$")

    fun parseOrSearch(rawInput: String, engine: SearchEngine = SearchEngine.BUILT_IN.first()): String {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return "about:blank"

        val schemeMatch = Regex("^([a-zA-Z][a-zA-Z0-9+.-]*):").find(trimmed)
        if (schemeMatch != null) {
            val scheme = schemeMatch.groupValues[1].lowercase()
            if (scheme in BLOCKED_SCHEMES) {
                return searchUrl(trimmed, engine)
            }
            if (scheme == "http" || scheme == "https" || scheme == "about") {
                return trimmed
            }
            // Treat things like "localhost:3000" where "localhost" matched as scheme!
            if (trimmed.startsWith("localhost:", ignoreCase = true) ||
                Regex("^[a-zA-Z0-9.-]+:\\d{1,5}(/.*)?$").matches(trimmed)
            ) {
                return "http://$trimmed"
            }
            return searchUrl(trimmed, engine)
        }

        if (IPV6_BRACKET.matches(trimmed)) {
            return "http://$trimmed"
        }

        if (!trimmed.contains(' ') && IPV4_OR_HOST_PORT.matches(trimmed)) {
            val hostPart = trimmed.substringBefore('/').substringBefore(':')
            if (hostPart.equals("localhost", ignoreCase = true) || hostPart.contains('.')) {
                val scheme = if (hostPart.equals("localhost", ignoreCase = true)) "http" else "https"
                return "$scheme://$trimmed"
            }
        }

        return searchUrl(trimmed, engine)
    }

    fun isSafeNavigationUrl(url: String, fromUserGesture: Boolean = false): Boolean {
        val lower = url.trim().lowercase()
        if (lower.startsWith("javascript:") || lower.startsWith("vbscript:")) return false
        if (lower.startsWith("intent:") && !fromUserGesture) return false
        return true
    }

    fun displayHost(url: String): String {
        if (url.isBlank() || url == "about:blank") return "Search or enter URL"
        val withoutScheme = url.substringAfter("://", url)
        val hostPort = withoutScheme.substringBefore('/').substringBefore('?')
        return hostPort.removePrefix("www.").ifBlank { url }
    }

    private fun searchUrl(query: String, engine: SearchEngine): String {
        val encoded = URLEncoder.encode(query, StandardCharsets.UTF_8.name())
        return engine.buildSearchUrl(query, encoded)
    }
}
