// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import java.net.IDN
import java.net.URI

/**
 * Pure-Kotlin domain boundary matcher for Site Shortcuts.
 * Note: enforces navigation limits on top-level loads, redirects, and new windows only —
 * subresources are not blocked, so this is a navigation limit, not a security sandbox.
 */
object SiteShortcutDomainPolicy {

    private val MULTI_PART_PUBLIC_SUFFIXES = setOf(
        "co.uk", "org.uk", "ac.uk", "gov.uk", "me.uk", "net.uk",
        "com.au", "net.au", "org.au", "edu.au", "gov.au",
        "co.jp", "ne.jp", "or.jp", "ac.jp", "go.jp",
        "co.in", "net.in", "org.in", "ac.in", "gov.in",
        "com.br", "org.br", "net.br",
        "co.nz", "net.nz", "org.nz",
        "co.za", "org.za", "co.kr", "ne.kr",
        "com.mx", "com.cn", "net.cn", "org.cn", "com.sg", "com.hk", "com.tw",
        "github.io", "gitlab.io", "pages.dev", "vercel.app", "netlify.app",
    )

    private val SIGN_IN_HOST_HINTS = listOf(
        "accounts.google.", "login.microsoftonline.", "login.live.", "appleid.apple.",
        "auth0.com", "okta.com", "login.yahoo.", "id.atlassian.", "accounts.firefox.",
    )

    private val SIGN_IN_PATH_HINTS = listOf(
        "/oauth", "/auth", "/login", "/signin", "/sign-in", "/sso", "/authorize", "/saml",
    )

    /** Normalizes a host or URL to canonical lowercase ACE ASCII (IDN-safe), or null if invalid. */
    fun canonicalHost(rawHostOrUrl: String): String? {
        val trimmed = rawHostOrUrl.trim()
        if (trimmed.isEmpty() || trimmed.length > 253 * 2) return null
        if (trimmed.any { it < ' ' || it == '\u007F' }) return null
        val hostPart = if (trimmed.contains("://")) {
            val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
            val scheme = uri.scheme?.lowercase() ?: return null
            if (scheme != "http" && scheme != "https") return null
            if (!uri.userInfo.isNullOrEmpty()) return null
            uri.host ?: extractAuthorityHost(trimmed) ?: return null
        } else {
            if (trimmed.contains('@') || trimmed.contains('/') || trimmed.contains('?') || trimmed.contains('#')) return null
            if (isIpLiteral(trimmed)) trimmed else trimmed.substringBefore(':')
        }
        val clean = hostPart.trim().trimEnd('.').lowercase()
        if (clean.isEmpty()) return null
        if (isIpLiteral(clean)) return clean.removeSurrounding("[", "]")
        val ascii = runCatching { IDN.toASCII(clean, IDN.ALLOW_UNASSIGNED) }.getOrNull()?.lowercase() ?: return null
        if (ascii.isEmpty() || ascii.length > 253 || ascii.contains("..") || ascii.startsWith('.') || ascii.startsWith('-')) {
            return null
        }
        if (!ascii.all { it in 'a'..'z' || it in '0'..'9' || it == '.' || it == '-' }) return null
        return ascii
    }

    /** Returns the default registrable domain for [url] using built-in multi-part public suffix rules. */
    fun defaultDomainFor(url: String): String {
        val host = canonicalHost(url) ?: return ""
        if (isIpLiteral(host)) return host
        val labels = host.split('.')
        if (labels.size <= 2) return host
        val lastTwo = "${labels[labels.size - 2]}.${labels[labels.size - 1]}"
        return if (lastTwo in MULTI_PART_PUBLIC_SUFFIXES && labels.size >= 3) {
            "${labels[labels.size - 3]}.$lastTwo"
        } else {
            lastTwo
        }
    }

    /** Parses comma/newline/whitespace separated user input into canonical unique domains. */
    fun parseAllowedDomainsInput(raw: String): List<String> =
        raw.split(',', '\n', ';', ' ', '\t')
            .mapNotNull { canonicalHost(it) }
            .distinct()
            .take(64)

    /**
     * Checks whether [candidateUrl] is permitted by [allowedDomains] and [allowSubdomains].
     * Enforces dot-boundary matching so `evilexample.com` never matches `example.com`,
     * compares IP literals exactly (never subdomain wildcards), and normalizes IDN via `IDN.toASCII`.
     */
    fun isUrlAllowed(
        candidateUrl: String,
        allowedDomains: List<String>,
        allowSubdomains: Boolean,
    ): Boolean {
        val uri = runCatching { URI(candidateUrl.trim()) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase() ?: return false
        if (scheme != "http" && scheme != "https") return false
        if (!uri.userInfo.isNullOrEmpty()) return false
        val host = canonicalHost(candidateUrl) ?: return false
        val hostIsIp = isIpLiteral(host)
        for (rawRule in allowedDomains) {
            val rule = canonicalHost(rawRule) ?: continue
            if (host == rule) return true
            if (allowSubdomains && !hostIsIp && !isIpLiteral(rule) && host.endsWith(".$rule")) {
                return true
            }
        }
        return false
    }

    /** Heuristic to spot OAuth/SSO sign-in redirects so the dialog offers "Allow this domain". */
    fun isLikelySignInRedirect(url: String): Boolean {
        val lower = url.lowercase()
        val host = canonicalHost(url) ?: return false
        if (SIGN_IN_HOST_HINTS.any { host.contains(it) }) return true
        val path = runCatching { URI(lower).rawPath.orEmpty() }.getOrDefault("")
        return SIGN_IN_PATH_HINTS.any { path.contains(it) }
    }

    fun isIpLiteral(host: String): Boolean {
        val unbracketed = host.removeSurrounding("[", "]")
        if (unbracketed.contains(':')) return true // IPv6 literal
        val parts = unbracketed.split('.')
        if (parts.size != 4) return false
        return parts.all { p -> p.toIntOrNull()?.let { it in 0..255 } == true }
    }

    private fun extractAuthorityHost(url: String): String? {
        val after = url.substringAfter("://", missingDelimiterValue = "")
        val auth = after.substringBefore('/').substringBefore('?').substringBefore('#')
        if (auth.contains('@')) return null
        return if (auth.startsWith("[")) {
            val close = auth.indexOf(']')
            if (close > 0) auth.substring(0, close + 1) else null
        } else {
            auth.substringBefore(':').ifBlank { null }
        }
    }
}
