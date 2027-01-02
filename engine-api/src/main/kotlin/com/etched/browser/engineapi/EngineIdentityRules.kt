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
        // Identity: never let a persisted profile or a WebCompat-style
        // intervention layer replace the stock Firefox UA per site.
        "general.useragent.compatMode.firefox" to false,
        "extensions.webcompat.enable_interventions" to false,
        "extensions.webcompat.enable_shims" to false,
    )

    val ALLOWED_GECKO_USER_PREFS: Set<String> = STOCK_IDENTITY_BOOL_PREFS.keys + setOf(
        "browser.download.open_pdf_attachments_inline",
        "media.geckoview.suspend_when_inactive",
        "browser.translations.enable",
        "browser.translations.automaticallyPopup",
        "privacy.fingerprintingProtection",
        "privacy.trackingprotection.fingerprinting.enabled",
        "media.peerconnection.ice.default_address_only",
        "media.peerconnection.ice.no_host",
        "privacy.globalprivacycontrol.enabled",
        "privacy.globalprivacycontrol.functionality.enabled",
        "xpinstall.signatures.required",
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
        if (out.isEmpty()) {
            return listOf("en-US", "en")
        }
        // Append missing bare base-language fallbacks (e.g. "en-GB" -> "en-GB", "en")
        // so Gecko's Accept-Language matches stock Firefox ("en-GB,en;q=0.5").
        val existingLower = out.mapTo(HashSet()) { it.lowercase() }
        val basesToAdd = ArrayList<String>()
        for (tag in out) {
            val dash = tag.indexOf('-')
            if (dash > 0) {
                val base = tag.substring(0, dash)
                if (base.isNotEmpty() && existingLower.add(base.lowercase())) {
                    basesToAdd.add(base)
                }
            }
        }
        out.addAll(basesToAdd)
        return out.toList()
    }

    /**
     * Delegates to [UserAgentPolicy] (the single source of truth). When
     * [geckoMajor] is given, the UA version tokens must match it exactly;
     * version numbers are otherwise taken from the UA itself, never pinned.
     */
    fun isStockFirefoxMobileUserAgent(ua: String, geckoMajor: String? = null): Boolean {
        if (!UserAgentPolicy.isStockMobileUserAgent(ua)) return false
        if (geckoMajor.isNullOrBlank()) return true
        return ua.contains("rv:$geckoMajor.") &&
            ua.contains("Gecko/$geckoMajor.") &&
            ua.contains("Firefox/$geckoMajor.")
    }

    fun isStockFirefoxDesktopUserAgent(ua: String, geckoMajor: String? = null): Boolean {
        if (!UserAgentPolicy.isStockDesktopUserAgent(ua)) return false
        if (geckoMajor.isNullOrBlank()) return true
        return ua.contains("rv:$geckoMajor.") && ua.contains("Firefox/$geckoMajor.")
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
