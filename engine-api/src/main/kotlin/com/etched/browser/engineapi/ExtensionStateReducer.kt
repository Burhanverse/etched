// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.engineapi

/**
 * Pure state helpers for WebExtension per-tab action resolution, private-tab
 * isolation, restored extension-page validation, and supported browsingData types.
 */
object ExtensionStateReducer {

    // Mirrors WebExtension.BrowsingDataDelegate.Type constants without importing org.mozilla.*.
    const val BROWSING_DATA_CACHE = 1L shl 0
    const val BROWSING_DATA_COOKIES = 1L shl 1
    const val BROWSING_DATA_DOWNLOADS = 1L shl 2
    const val BROWSING_DATA_FORM_DATA = 1L shl 3
    const val BROWSING_DATA_HISTORY = 1L shl 4
    const val BROWSING_DATA_LOCAL_STORAGE = 1L shl 5
    const val BROWSING_DATA_PASSWORDS = 1L shl 6

    const val SUPPORTED_BROWSING_DATA_TYPES: Long =
        BROWSING_DATA_CACHE or
            BROWSING_DATA_COOKIES or
            BROWSING_DATA_DOWNLOADS or
            BROWSING_DATA_HISTORY or
            BROWSING_DATA_LOCAL_STORAGE

    fun resolveActionForTab(
        defaultAction: ExtensionActionState?,
        tabAction: ExtensionActionState?,
    ): ExtensionActionState? {
        if (defaultAction == null) return tabAction
        if (tabAction == null) return defaultAction
        return ExtensionActionState(
            title = tabAction.title ?: defaultAction.title,
            badgeText = tabAction.badgeText ?: defaultAction.badgeText,
            badgeBackgroundColor = tabAction.badgeBackgroundColor ?: defaultAction.badgeBackgroundColor,
            badgeTextColor = tabAction.badgeTextColor ?: defaultAction.badgeTextColor,
            enabled = tabAction.enabled,
            isPageAction = tabAction.isPageAction || defaultAction.isPageAction,
        )
    }

    fun isExtensionAllowedOnTab(isPrivateTab: Boolean, allowedInPrivate: Boolean): Boolean =
        !isPrivateTab || allowedInPrivate

    fun isRestoredExtensionPageMissing(
        url: String,
        installedBaseUrls: Collection<String>,
    ): Boolean {
        val trimmed = url.trim()
        if (!trimmed.startsWith("moz-extension://", ignoreCase = true)) return false
        val origin = trimmed.substringBefore('/', trimmed).let {
            val idx = trimmed.indexOf('/', "moz-extension://".length)
            if (idx > 0) trimmed.substring(0, idx) else trimmed
        }.lowercase()
        return installedBaseUrls.none { base ->
            val b = base.trim().trimEnd('/').lowercase()
            b.isNotEmpty() && (origin == b || origin.startsWith("$b/"))
        }
    }
}
