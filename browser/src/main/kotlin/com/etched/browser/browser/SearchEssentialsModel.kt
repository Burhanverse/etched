// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Tara Browser (https://github.com/Kjell6/Tara-Browser), GPL-3.0

package com.etched.browser.browser

import com.etched.browser.engineapi.EssentialRecord

/** Where the essentials grid above the omnibox gets its tiles. */
enum class SearchEssentialsSource(val storageValue: String) {
    CUSTOM("custom"),
    ZEN("zen"),
    ;

    companion object {
        fun fromStorage(value: String?): SearchEssentialsSource? =
            entries.firstOrNull { it.storageValue == value }
    }
}

/** One tile rendered in the search essentials grid. */
data class SearchEssentialItem(
    val id: String,
    val url: String,
    val title: String,
    val isCustom: Boolean,
    val customId: String? = null,
) {
    val displayTitle: String
        get() = title.trim().ifEmpty { SearchEssentialsRules.hostOf(url).ifEmpty { url } }

    val initial: String
        get() {
            val host = SearchEssentialsRules.hostOf(url).removePrefix("www.")
            val source = title.trim().removePrefix("www.").ifEmpty { host }
            return source.firstOrNull()?.uppercase() ?: "?"
        }

    companion object {
        fun ofCustom(record: EssentialRecord): SearchEssentialItem = SearchEssentialItem(
            id = "custom:${record.id}",
            url = record.url,
            title = record.title.ifBlank { SearchEssentialsRules.hostOf(record.url).ifEmpty { record.url } },
            isCustom = true,
            customId = record.id,
        )

        fun ofZen(tabId: String, url: String, title: String): SearchEssentialItem = SearchEssentialItem(
            id = "zen:$tabId",
            url = url,
            title = title.ifBlank { SearchEssentialsRules.hostOf(url).ifEmpty { url } },
            isCustom = false,
            customId = null,
        )
    }
}

/** Pure rules for search essentials grid layout, matching, source resolution, and privacy gating. */
object SearchEssentialsRules {
    /** Four full rows of five tiles. */
    const val CUSTOM_LIMIT = 20

    /**
     * At most five tiles per row, with rows as balanced as possible:
     * 5->5, 6->3, 7->4, 8->4, 9->5, 10->5, 11->4, 15->5, 20->5.
     */
    fun columnCount(count: Int): Int {
        if (count <= 0) return 1
        val rows = (count + 4) / 5
        return (count + rows - 1) / rows
    }

    /** Effective source: signed out always falls back to custom; signed in defaults to Zen. */
    fun effectiveSource(
        storedSource: SearchEssentialsSource?,
        signedIn: Boolean,
    ): SearchEssentialsSource =
        if (!signedIn) SearchEssentialsSource.CUSTOM else storedSource ?: SearchEssentialsSource.ZEN

    fun shouldShowInOmnibox(
        enabled: Boolean,
        isPrivateTab: Boolean,
        isProfileLocked: Boolean,
        addressTrimmed: String,
        initialAddressTrimmed: String,
        itemCount: Int,
    ): Boolean {
        if (!enabled || isPrivateTab || isProfileLocked || itemCount <= 0) return false
        return addressTrimmed.isEmpty() || addressTrimmed == initialAddressTrimmed
    }

    fun resolveItems(
        enabled: Boolean,
        storedSource: SearchEssentialsSource?,
        signedIn: Boolean,
        isPrivateTab: Boolean,
        isProfileLocked: Boolean,
        customItems: List<SearchEssentialItem>,
        zenItems: List<SearchEssentialItem>,
    ): List<SearchEssentialItem> {
        if (!enabled || isPrivateTab || isProfileLocked) return emptyList()
        return previewItems(effectiveSource(storedSource, signedIn), customItems, zenItems)
    }

    fun previewItems(
        source: SearchEssentialsSource,
        customItems: List<SearchEssentialItem>,
        zenItems: List<SearchEssentialItem>,
    ): List<SearchEssentialItem> = when (source) {
        SearchEssentialsSource.CUSTOM -> customItems.take(CUSTOM_LIMIT)
        SearchEssentialsSource.ZEN -> zenItems.filter { it.url.startsWith("http://", true) || it.url.startsWith("https://", true) }.take(CUSTOM_LIMIT)
    }

    fun containsUrl(items: List<SearchEssentialItem>, url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val key = matchKey(url)
        return items.any { matchKey(it.url) == key }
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
