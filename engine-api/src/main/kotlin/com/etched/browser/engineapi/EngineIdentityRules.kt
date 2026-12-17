// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.engineapi

/**
 * Pure identity and request-hygiene invariants keeping Etched's wire and
 * in-page fingerprint indistinguishable from stock Firefox for Android of the
 * same Gecko version, and preventing duplicate navigation loads.
 */
object EngineIdentityRules {

    /**
     * Pref defaults ensuring stock Firefox behavior:
     * - no speculative link prefetching or predictor storms on heavy sites
     * - resistFingerprinting stays OFF by default (no UTC timezone / screen spoofing)
     */
    val STOCK_IDENTITY_BOOL_PREFS: Map<String, Boolean> = mapOf(
        "network.prefetch-next" to false,
        "network.predictor.enabled" to false,
        "privacy.resistFingerprinting" to false,
    )

    const val DUPLICATE_LOAD_WINDOW_MS = 350L

    fun normalizeLocaleTags(rawTags: List<String>): List<String> {
        val out = LinkedHashSet<String>()
        for (tag in rawTags) {
            val clean = tag.trim()
            if (clean.isNotEmpty() && !clean.equals("und", ignoreCase = true)) {
                out.add(clean)
            }
        }
        if (out.isEmpty()) out.add("en-US")
        return out.toList()
    }

    fun isStockFirefoxMobileUserAgent(ua: String, geckoMajor: String = "162"): Boolean {
        if (ua.contains("Etched", ignoreCase = true) || ua.contains("Chrome/")) return false
        return ua.contains("Android ") &&
            ua.contains("Mobile; rv:$geckoMajor.") &&
            ua.contains("Gecko/$geckoMajor.") &&
            ua.contains("Firefox/$geckoMajor.")
    }

    fun isStockFirefoxDesktopUserAgent(ua: String, geckoMajor: String = "162"): Boolean {
        if (ua.contains("Etched", ignoreCase = true) || ua.contains("Chrome/")) return false
        return (ua.contains("Linux x86_64") || ua.contains("Windows NT")) &&
            ua.contains("rv:$geckoMajor.") &&
            ua.contains("Gecko/") &&
            ua.contains("Firefox/$geckoMajor.")
    }

    fun shouldSkipDuplicateLoad(
        lastLoadedUrl: String?,
        lastLoadedAtMs: Long,
        nextUrl: String,
        nowMs: Long,
        isCurrentlyLoading: Boolean,
    ): Boolean {
        if (!isCurrentlyLoading) return false
        if (lastLoadedUrl.isNullOrBlank() || lastLoadedUrl != nextUrl) return false
        val elapsed = nowMs - lastLoadedAtMs
        return elapsed in 0L..DUPLICATE_LOAD_WINDOW_MS
    }
}
