// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.engineapi

import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

data class AppLinkNavigationInput(
    val url: String,
    val currentPageUrl: String? = null,
    val isPrivate: Boolean = false,
    val hasUserGesture: Boolean = false,
    val isDirectNavigation: Boolean = false,
    val isTypedNavigation: Boolean = false,
    val isRedirect: Boolean = false,
    val userInitiatedChain: Boolean = false,
    val isExternalScheme: Boolean = false,
    val isPageArrivalCheck: Boolean = false,
    val alreadyPromptedSiteInTab: Boolean = false,
    val mode: AppLinksMode = AppLinksMode.ASK,
    val siteChoice: AppLinkSiteChoice? = null,
    val recentlyLaunchedSameUrl: Boolean = false,
    val bypassedOnce: Boolean = false,
)

enum class AppLinkDecision {
    STAY_IN_BROWSER,
    OPEN_APP,
    ASK,
    USE_FALLBACK_OR_DENY,
}

/**
 * Pure policy for "Open links in apps", OAuth/sign-in protection, loop prevention,
 * private-tab gating, custom app scheme allowlisting, and safe `intent:` fallback URL parsing.
 */
object AppLinkPolicy {

    private val NON_APP_SCHEMES = setOf(
        "http",
        "https",
        "about",
        "file",
        "javascript",
        "vbscript",
        "data",
        "blob",
        "chrome",
        "resource",
        "moz-extension",
        "view-source",
        "content",
    )

    private val SCHEME_SYNTAX_REGEX = Regex("^[a-z][a-z0-9+.-]*$")

    private val AUTH_HOST_EXACT = setOf(
        "accounts.google.com",
        "login.microsoftonline.com",
        "login.live.com",
        "appleid.apple.com",
        "id.apple.com",
        "login.yahoo.com",
        "auth.atlassian.com",
        "accounts.spotify.com",
    )

    private val AUTH_HOST_SUFFIXES = listOf(
        ".auth0.com",
        ".okta.com",
        ".oktapreview.com",
        ".amazoncognito.com",
        ".duosecurity.com",
        ".onelogin.com",
        ".pingidentity.com",
    )

    private val AUTH_PATH_SEGMENTS = listOf(
        "/oauth",
        "/oauth2",
        "/authorize",
        "/login",
        "/signin",
        "/sign-in",
        "/sign_in",
        "/sso",
        "/saml",
        "/auth/",
        "/authenticate",
        "/openid",
        "/accounts/login",
        "/session",
        "/callback",
    )

    fun isAllowedCustomAppScheme(scheme: String): Boolean {
        val clean = scheme.trim().lowercase()
        return clean.isNotEmpty() &&
            clean !in NON_APP_SCHEMES &&
            SCHEME_SYNTAX_REGEX.matches(clean)
    }

    fun canonicalSiteKey(url: String): String {
        val host = UrlParser.displayHost(url).trim().lowercase()
        if (host.isEmpty()) return ""
        return host
            .removePrefix("www.")
            .removePrefix("m.")
            .removePrefix("mobile.")
            .let { if (it == "youtu.be") "youtube.com" else if (it == "twitter.com") "x.com" else it }
    }

    fun evaluate(input: AppLinkNavigationInput): AppLinkDecision {
        if (input.bypassedOnce) {
            return AppLinkDecision.STAY_IN_BROWSER
        }
        if (input.isExternalScheme) {
            if (!input.hasUserGesture && !input.userInitiatedChain) {
                return AppLinkDecision.USE_FALLBACK_OR_DENY
            }
            if (isMarketFallbackIntent(input.url)) {
                return AppLinkDecision.USE_FALLBACK_OR_DENY
            }
            if (input.mode == AppLinksMode.NEVER) {
                return AppLinkDecision.USE_FALLBACK_OR_DENY
            }
            if (input.recentlyLaunchedSameUrl) {
                return AppLinkDecision.USE_FALLBACK_OR_DENY
            }
            if (input.isPrivate) {
                return AppLinkDecision.ASK
            }
            return when (input.siteChoice) {
                AppLinkSiteChoice.STAY_IN_BROWSER -> AppLinkDecision.USE_FALLBACK_OR_DENY
                AppLinkSiteChoice.ALWAYS_OPEN -> AppLinkDecision.OPEN_APP
                null -> if (input.mode == AppLinksMode.ALWAYS) {
                    AppLinkDecision.OPEN_APP
                } else {
                    AppLinkDecision.ASK
                }
            }
        }

        if (input.isDirectNavigation || input.isTypedNavigation) {
            return AppLinkDecision.STAY_IN_BROWSER
        }
        if (!input.hasUserGesture && !input.userInitiatedChain) {
            return AppLinkDecision.STAY_IN_BROWSER
        }
        if (input.recentlyLaunchedSameUrl) {
            return AppLinkDecision.STAY_IN_BROWSER
        }
        if (isAuthOrOAuthUrl(input.url) || isAuthOrOAuthUrl(input.currentPageUrl)) {
            return AppLinkDecision.STAY_IN_BROWSER
        }
        if (input.mode == AppLinksMode.NEVER) {
            return AppLinkDecision.STAY_IN_BROWSER
        }
        if (input.isPrivate) {
            return if (input.isPageArrivalCheck && input.alreadyPromptedSiteInTab) {
                AppLinkDecision.STAY_IN_BROWSER
            } else {
                AppLinkDecision.ASK
            }
        }
        return when (input.siteChoice) {
            AppLinkSiteChoice.STAY_IN_BROWSER -> AppLinkDecision.STAY_IN_BROWSER
            AppLinkSiteChoice.ALWAYS_OPEN -> AppLinkDecision.OPEN_APP
            null -> when (input.mode) {
                AppLinksMode.ALWAYS -> AppLinkDecision.OPEN_APP
                AppLinksMode.ASK -> if (input.alreadyPromptedSiteInTab) {
                    AppLinkDecision.STAY_IN_BROWSER
                } else {
                    AppLinkDecision.ASK
                }
                AppLinksMode.NEVER -> AppLinkDecision.STAY_IN_BROWSER
            }
        }
    }

    fun isAuthOrOAuthUrl(url: String?): Boolean {
        val raw = url?.trim().orEmpty()
        if (raw.isEmpty()) return false
        val parsed = runCatching { URI(raw) }.getOrNull() ?: return false
        val scheme = parsed.scheme?.lowercase().orEmpty()
        if (scheme != "http" && scheme != "https") return false
        val host = parsed.host?.lowercase().orEmpty()
        if (host in AUTH_HOST_EXACT || AUTH_HOST_SUFFIXES.any { host.endsWith(it) }) {
            return true
        }
        val path = parsed.path?.lowercase().orEmpty()
        if (AUTH_PATH_SEGMENTS.any { seg -> path == seg || path.startsWith("$seg/") || path.contains(seg) }) {
            return true
        }
        val query = parsed.rawQuery?.lowercase().orEmpty()
        if (query.isNotEmpty()) {
            val hasClientId = query.contains("client_id=")
            val hasOAuthParam = query.contains("redirect_uri=") ||
                query.contains("response_type=") ||
                query.contains("scope=")
            if (hasClientId && hasOAuthParam) return true
            if (query.contains("samlrequest=") ||
                query.contains("samlresponse=") ||
                query.contains("oauth_token=") ||
                query.contains("code_challenge=") ||
                query.contains("id_token=")
            ) {
                return true
            }
        }
        return false
    }

    /**
     * Returns true when an `http(s)` URL points to the Google Play Store web listing.
     */
    fun isPlayStoreWebUrl(url: String?): Boolean {
        val raw = url?.trim().orEmpty()
        if (raw.isEmpty()) return false
        val parsed = runCatching { URI(raw) }.getOrNull() ?: return false
        val scheme = parsed.scheme?.lowercase().orEmpty()
        if (scheme != "http" && scheme != "https") return false
        val host = parsed.host?.lowercase().orEmpty()
        val path = parsed.path?.lowercase().orEmpty()
        return host == "play.google.com" && (path == "/store" || path.startsWith("/store/"))
    }

    /**
     * Returns true when an external URI redirects to Google Play Store (`market:` scheme or
     * `intent:` targeting `scheme=market` / `package=com.android.vending`).
     */
    fun isMarketFallbackIntent(rawUri: String): Boolean {
        val trimmed = rawUri.trim()
        if (trimmed.startsWith("market:", ignoreCase = true)) return true
        if (!trimmed.startsWith("intent:", ignoreCase = true)) return false
        val fragmentIdx = trimmed.indexOf("#Intent;", ignoreCase = true)
        if (fragmentIdx < 0) return false
        val intentBlock = trimmed.substring(fragmentIdx + "#Intent;".length)
        val endIdx = intentBlock.indexOf(";end", ignoreCase = true)
        val entries = (if (endIdx >= 0) intentBlock.substring(0, endIdx) else intentBlock).split(';')
        return entries.any { entry ->
            entry.equals("scheme=market", ignoreCase = true) ||
                entry.equals("package=com.android.vending", ignoreCase = true)
        }
    }

    /**
     * Extracts and validates `S.browser_fallback_url` from an `intent:` URI, or reconstructs
     * an `http(s)://` URL from the intent body when `#Intent;...;scheme=http(s)` is present.
     * Only `http://` and `https://` destinations without whitespace or control characters are accepted.
     */
    fun parseSafeIntentFallbackUrl(intentUri: String): String? {
        val trimmed = intentUri.trim()
        if (!trimmed.startsWith("intent:", ignoreCase = true)) return null
        val fragmentIdx = trimmed.indexOf("#Intent;", ignoreCase = true)
        if (fragmentIdx < 0) return null
        val intentBlock = trimmed.substring(fragmentIdx + "#Intent;".length)
        val endIdx = intentBlock.indexOf(";end", ignoreCase = true)
        val entries = (if (endIdx >= 0) intentBlock.substring(0, endIdx) else intentBlock).split(';')
        val rawFallback = entries
            .firstOrNull { it.startsWith("S.browser_fallback_url=", ignoreCase = false) }
            ?.substringAfter('=')
            ?.takeIf { it.isNotBlank() }
        if (rawFallback != null) {
            val decoded = runCatching {
                URLDecoder.decode(rawFallback, StandardCharsets.UTF_8.name())
            }.getOrNull()?.trim() ?: return null
            if (decoded.any { it <= ' ' || it == '\u007F' }) return null
            val classified = UrlParser.classify(decoded, source = InputSource.WEB_NAVIGATION)
            return (classified as? UrlClassification.Url)
                ?.takeIf { it.scheme == "http" || it.scheme == "https" }
                ?.url
        }
        val scheme = entries
            .firstOrNull { it.startsWith("scheme=", ignoreCase = true) }
            ?.substringAfter('=')
            ?.trim()
            ?.lowercase()
            ?: return null
        if (scheme != "http" && scheme != "https") return null
        val body = trimmed.substring("intent:".length, fragmentIdx).removePrefix("//").trim()
        if (body.isEmpty() || body.any { it <= ' ' || it == '\u007F' }) return null
        val reconstructed = "$scheme://$body"
        val classified = UrlParser.classify(reconstructed, source = InputSource.WEB_NAVIGATION)
        return (classified as? UrlClassification.Url)
            ?.takeIf { it.scheme == "http" || it.scheme == "https" }
            ?.url
    }
}
