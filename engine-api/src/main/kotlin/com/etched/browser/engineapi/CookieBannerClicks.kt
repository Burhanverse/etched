// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Tara Browser (https://github.com/Kjell6/Tara-Browser), GPL-3.0

package com.etched.browser.engineapi

/** How long after an automated banner click a page's `confirm()` still belongs to it. */
const val COOKIE_BANNER_CONFIRM_MS = 5_000L

/** Normalizes a host for per-site cookie-banner overrides (`www.` stripped, lowercase, no trailing dot). */
fun cookieBannerSiteKey(host: String): String =
    host.trim().lowercase().trimEnd('.').removePrefix("www.")

private val ORIGIN_REGEX = Regex("^(https?)://([^/?#]+)")

private fun originKey(url: String?): String? {
    val (scheme, authority) = ORIGIN_REGEX.find(url.orEmpty().lowercase())?.destructured ?: return null
    val host = authority.substringAfterLast('@').removeSuffix(if (scheme == "https") ":443" else ":80")
    return if (host.isEmpty()) null else "$scheme://$host"
}

/**
 * Tracks a control clicked by automated cookie-banner handling and the user's next input.
 * A JS `confirm()` triggered on the same origin within [COOKIE_BANNER_CONFIRM_MS] can be
 * answered without interrupting the user; every other dialog still prompts normally.
 */
class CookieBannerClicks(private val now: () -> Long) {
    @Volatile
    private var clickedAt = 0L

    @Volatile
    private var origin: String? = null

    fun reported(message: String?, sourceOrigin: String) {
        clickedAt = now()
        origin = if (message == "click") originKey(sourceOrigin) else null
    }

    fun forget() {
        origin = null
    }

    /** True when the confirm opened by [url] belongs to the last automated click; consumed once. */
    fun answersConfirm(mode: CookieBannerMode, url: String?): Boolean {
        val clicked = origin ?: return false
        if (mode == CookieBannerMode.OFF || clicked != originKey(url)) return false
        if (now() - clickedAt !in 0..COOKIE_BANNER_CONFIRM_MS) return false
        origin = null
        return true
    }
}
