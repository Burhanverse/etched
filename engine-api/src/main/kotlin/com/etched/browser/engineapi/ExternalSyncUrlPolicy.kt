// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.engineapi

/**
 * Validates URLs arriving from remote sync or split-tab intents strictly as external HTTP(S) URLs.
 */
object ExternalSyncUrlPolicy {
    fun sanitizeHttpUrl(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        val cls = UrlParser.classify(trimmed, source = InputSource.EXTERNAL_INTENT)
        if (cls !is UrlClassification.Url) return null
        val url = cls.url
        return if (url.startsWith("https://", ignoreCase = true) ||
            url.startsWith("http://", ignoreCase = true)
        ) {
            url
        } else {
            null
        }
    }
}
