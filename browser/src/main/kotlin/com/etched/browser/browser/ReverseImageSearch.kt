// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Tara Browser (https://github.com/Kjell6/Tara-Browser), GPL-3.0

package com.etched.browser.browser

import java.net.InetAddress
import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

enum class ReverseImageSearchEngine(val id: String, val label: String) {
    GOOGLE_LENS("google_lens", "Google Lens"),
    BING("bing", "Bing Visual Search"),
    ;

    companion object {
        fun fromId(id: String?): ReverseImageSearchEngine =
            entries.firstOrNull { it.id == id } ?: GOOGLE_LENS
    }
}

/**
 * Builds a third-party reverse image search URL for a public http(s) image URL.
 * Rejects non-http(s) schemes (`data:`, `blob:`, `file:`) and local/private hosts.
 */
object ReverseImageSearch {
    fun buildSearchUrl(imageUrl: String?, engine: ReverseImageSearchEngine): String? {
        val raw = imageUrl?.trim().orEmpty()
        if (raw.isEmpty()) return null
        val uri = runCatching { URI(raw) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase() ?: return null
        if (scheme != "http" && scheme != "https") return null
        val host = uri.host?.lowercase()?.trim('[', ']') ?: return null
        if (host.isBlank() || isLocalOrPrivateHost(host)) return null

        val encoded = URLEncoder.encode(raw, StandardCharsets.UTF_8.name())
        return when (engine) {
            ReverseImageSearchEngine.GOOGLE_LENS -> "https://lens.google.com/uploadbyurl?url=$encoded"
            ReverseImageSearchEngine.BING ->
                "https://www.bing.com/images/search?view=detailv2&iss=sbi&form=SBIVSP&q=imgurl:$encoded"
        }
    }

    private fun isLocalOrPrivateHost(host: String): Boolean {
        if (host == "localhost" || host.endsWith(".localhost") || host.endsWith(".local")) return true
        if (host.startsWith("127.") || host.startsWith("10.") || host.startsWith("192.168.") ||
            host.startsWith("169.254.") || host == "::1" || host == "0.0.0.0"
        ) {
            return true
        }
        val isIpLiteral = host.all { it in '0'..'9' || it == '.' } || ':' in host
        if (!isIpLiteral) return false
        val addr = runCatching { InetAddress.getByName(host) }.getOrNull() ?: return true
        return addr.isAnyLocalAddress || addr.isLoopbackAddress ||
            addr.isLinkLocalAddress || addr.isSiteLocalAddress
    }
}
