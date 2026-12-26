// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Tara Browser (https://github.com/Kjell6/Tara-Browser), GPL-3.0

package com.etched.browser.browser

import com.etched.browser.engineapi.InputSource
import com.etched.browser.engineapi.UrlClassification
import com.etched.browser.engineapi.UrlParser

sealed interface ParsedSharePayload {
    data class WebUrl(val url: String, val title: String?) : ParsedSharePayload
    data class SearchQuery(val query: String) : ParsedSharePayload
    data object Unsupported : ParsedSharePayload
}

/**
 * Parses `ACTION_SEND` text/plain payloads into a safe http(s) URL, search query, or Unsupported.
 * Rejects `file://`, `javascript:`, and `data:` payloads.
 */
object ShareIntentParser {
    private val httpUrlRegex = Regex("""https?://[^\s<>"']+""", RegexOption.IGNORE_CASE)

    fun parse(sharedText: String?, sharedSubject: String? = null): ParsedSharePayload {
        val raw = sharedText?.trim().orEmpty()
        if (raw.isEmpty()) return ParsedSharePayload.Unsupported

        val matchedUrl = httpUrlRegex.find(raw)?.value?.trimEnd('.', ',', ';', ')', ']')
        val candidate = matchedUrl ?: raw
        return when (val classified = UrlParser.classify(candidate, source = InputSource.SHARE_IN)) {
            is UrlClassification.Url -> {
                val title = sharedSubject?.trim()?.takeIf { it.isNotEmpty() }
                    ?: if (matchedUrl != null) {
                        raw.replace(matchedUrl, "").trim().takeIf { it.isNotEmpty() }
                    } else {
                        null
                    }
                ParsedSharePayload.WebUrl(classified.url, title)
            }
            is UrlClassification.Search -> {
                if (raw.startsWith("javascript:", ignoreCase = true) ||
                    raw.startsWith("file:", ignoreCase = true) ||
                    raw.startsWith("data:", ignoreCase = true)
                ) {
                    ParsedSharePayload.Unsupported
                } else {
                    ParsedSharePayload.SearchQuery(raw)
                }
            }
            is UrlClassification.Blocked,
            is UrlClassification.UnknownScheme,
            is UrlClassification.ExternalIntent,
            -> ParsedSharePayload.Unsupported
        }
    }
}
