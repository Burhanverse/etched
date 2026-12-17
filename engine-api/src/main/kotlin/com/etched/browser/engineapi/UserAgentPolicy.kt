// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.engineapi

/**
 * Single source of truth for every User-Agent Etched presents.
 *
 * Etched presents itself as stock Firefox for Android: in default mobile
 * mode no session override is applied at all (GeckoView produces its own
 * `Mozilla/5.0 (Android <version>; Mobile; rv:<N>.0) Gecko/<N>.0 Firefox/<N>.0`),
 * and desktop mode uses GeckoView's USER_AGENT_MODE_DESKTOP, which derives
 * the genuine Firefox desktop string from the live mobile UA. Version
 * numbers always come from the live runtime value, never from constants
 * here.
 *
 * Never impersonate another browser or invent browser tokens. Any UA this policy
 * can produce must match the genuine-Firefox allowlist regexes below.
 * Per-site or custom overrides are not shipped; a custom UA (no user-facing
 * setting exists today) would only be honoured when it already matches the
 * allowlist, and is never applied silently.
 */
object UserAgentPolicy {

    // Genuine stock Firefox formats only. The Android version, Gecko major
    // and Firefox major are captured from the live runtime UA, never pinned.
    private val MOBILE_USER_AGENT = Regex(
        """^Mozilla/5\.0 \(Android \d+; (Mobile|TV); rv:\d+\.0\) Gecko/\d+\.0 Firefox/\d+\.0$""",
    )
    private val DESKTOP_USER_AGENT = Regex(
        """^Mozilla/5\.0 \((X11; Linux x86_64|Windows NT 10\.0; Win64; x64); rv:\d+\.0\) Gecko/(20100101|\d+\.0) Firefox/\d+\.0$""",
    )

    // Tokens that must never appear in a presented UA. This list is the only
    // place in production sources where these browser names are named: a
    // source-scan test forbids them everywhere else outside test fixtures.
    private val BANNED_TOKEN = Regex(
        """(?i)(chrome/|chromium|applewebkit|fxquantum|nexus|crios|safari/|(^|[/\s])edg(/|\s|$)|(^|[/\s])opr/)""",
    )

    /**
     * Gecko user prefs that, when present in a persisted profile, silently
     * override the stock identity everywhere. Cleared at engine start so an
     * update cannot keep a stale or foreign override. (`compatMode.firefox`
     * is a boolean and is pinned false via
     * [EngineIdentityRules.STOCK_IDENTITY_BOOL_PREFS] instead of cleared.)
     */
    val USER_PREFS_TO_CLEAR: List<String> = listOf(
        "general.useragent.override",
        "general.platform.override",
        "general.appversion.override",
        "general.oscpu.override",
        "general.useragent.use_device",
        "general.useragent.device_string",
    )

    fun isGenuineFirefoxUserAgent(userAgent: String?): Boolean {
        if (userAgent.isNullOrBlank() || containsBannedBrowserToken(userAgent)) return false
        return MOBILE_USER_AGENT.matches(userAgent) || DESKTOP_USER_AGENT.matches(userAgent)
    }

    fun isStockMobileUserAgent(userAgent: String?): Boolean =
        !userAgent.isNullOrBlank() &&
            !containsBannedBrowserToken(userAgent) &&
            MOBILE_USER_AGENT.matches(userAgent)

    fun isStockDesktopUserAgent(userAgent: String?): Boolean =
        !userAgent.isNullOrBlank() &&
            !containsBannedBrowserToken(userAgent) &&
            DESKTOP_USER_AGENT.matches(userAgent)

    fun containsBannedBrowserToken(userAgent: String?): Boolean =
        !userAgent.isNullOrBlank() && BANNED_TOKEN.containsMatchIn(userAgent)

    /**
     * Session-level override to apply, or null for no override. Default
     * mobile mode and GeckoView desktop mode both return null: the engine's
     * own UA generation is the stock identity. A custom UA is honoured only
     * when explicitly supplied here and already a genuine Firefox string.
     */
    fun sessionOverride(customUserAgent: String? = null): String? =
        customUserAgent?.takeIf { isGenuineFirefoxUserAgent(it) }

    /**
     * Desktop UA derived from the live mobile UA exactly as GeckoView does
     * (Android segment replaced with `X11; Linux x86_64`, Gecko token with
     * the legacy `20100101` trail), or null when the live UA is not a
     * genuine stock mobile UA.
     */
    fun desktopUserAgentFromMobile(liveMobileUserAgent: String?): String? {
        if (!isStockMobileUserAgent(liveMobileUserAgent)) return null
        val desktop = liveMobileUserAgent!!
            .replace(Regex("""Android \d+.*?; [A-Za-z]+"""), "X11; Linux x86_64")
            .replace(Regex("""Gecko/\d+\.0"""), "Gecko/20100101")
        return desktop.takeIf { isStockDesktopUserAgent(it) }
    }

    /**
     * UA for non-session HTTP clients (downloads, favicons, suggestions,
     * filter lists) so every request carries the same identity as page
     * loads. Returns null when no genuine UA can be produced; callers must
     * then omit the explicit header (letting the transport default apply)
     * or fail closed — never substitute another identity.
     */
    fun wireUserAgent(
        desktopMode: Boolean,
        liveMobileUserAgent: String?,
        customUserAgent: String? = null,
    ): String? {
        sessionOverride(customUserAgent)?.let { return it }
        if (desktopMode) {
            desktopUserAgentFromMobile(liveMobileUserAgent)?.let { return it }
        }
        return liveMobileUserAgent?.takeIf { isGenuineFirefoxUserAgent(it) }
    }

    /**
     * Sanitizes a previously stored UA (download rows persisted by an older
     * build): a genuine Firefox UA is kept, anything else (banned tokens,
     * foreign or stale formats) is replaced by the live wire UA.
     */
    fun sanitizeStoredUserAgent(
        storedUserAgent: String?,
        liveMobileUserAgent: String?,
        desktopMode: Boolean = false,
    ): String? =
        if (isGenuineFirefoxUserAgent(storedUserAgent)) {
            storedUserAgent
        } else {
            wireUserAgent(desktopMode, liveMobileUserAgent)
        }
}
