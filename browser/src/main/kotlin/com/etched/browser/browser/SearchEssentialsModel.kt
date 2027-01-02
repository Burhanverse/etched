// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Tara Browser (https://github.com/Kjell6/Tara-Browser), GPL-3.0

package com.etched.browser.browser

/** Pure rules for balanced tile grid columns and URL key matching. */
object SearchEssentialsRules {
    /**
     * At most five tiles per row, with rows as balanced as possible:
     * 5->5, 6->3, 7->4, 8->4, 9->5, 10->5, 11->4, 15->5, 20->5.
     */
    fun columnCount(count: Int): Int {
        if (count <= 0) return 1
        val rows = (count + 4) / 5
        return (count + rows - 1) / rows
    }

    /**
     * Two addresses match when differing only by scheme, leading `www.`, trailing slash, or fragment.
     * Parsed manually so unescaped characters (`|`, `{`, `}`) and underscore hosts never collapse.
     */
    fun matchKey(raw: String): String {
        val rest = raw.substringAfter("://", raw).substringBefore('#')
        val authorityEnd = rest.indexOfAny(charArrayOf('/', '?')).let { if (it < 0) rest.length else it }
        val authority = rest.substring(0, authorityEnd).substringAfterLast('@').lowercase().removePrefix("www.")
        return (authority + rest.substring(authorityEnd)).trimEnd('/').lowercase()
    }

    fun hostOf(url: String): String =
        url.substringAfter("://", "")
            .substringBefore('#')
            .let { rest ->
                rest.substring(0, rest.indexOfAny(charArrayOf('/', '?')).let { if (it < 0) rest.length else it })
            }
            .substringAfterLast('@')
            .substringBefore(':')
            .lowercase()

    fun normalizeTypedUrl(text: String): String? {
        val trimmed = text.trim()
        if (trimmed.isEmpty() || trimmed.any { it.isWhitespace() }) return null
        val lower = trimmed.lowercase()
        val withScheme = when {
            lower.startsWith("http://") || lower.startsWith("https://") -> trimmed
            "://" in trimmed -> return null
            lower.startsWith("javascript:") || lower.startsWith("data:") || lower.startsWith("file:") || lower.startsWith("blob:") -> return null
            '.' in trimmed -> "https://$trimmed"
            else -> return null
        }
        val host = hostOf(withScheme)
        if (host.isEmpty() || '.' !in host) return null
        return withScheme
    }
}
