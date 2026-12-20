// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.engineapi

import java.net.URLEncoder
import java.nio.charset.StandardCharsets

enum class InputSource {
    TYPED,
    SUGGESTION,
    SHARE_IN,
    EXTERNAL_INTENT,
    WEB_NAVIGATION,
    PASTE_AND_GO,
}

sealed interface UrlClassification {
    data class Url(val url: String, val scheme: String) : UrlClassification
    data class Search(val query: String, val searchUrl: String) : UrlClassification
    data class ExternalIntent(val uri: String, val scheme: String) : UrlClassification
    data class Blocked(val raw: String, val scheme: String) : UrlClassification
    data class UnknownScheme(val raw: String, val scheme: String) : UrlClassification
}

data class CompactAddressDisplay(
    val primaryText: String,
    val isExtensionPage: Boolean,
    val secondaryIndicator: String? = null,
    val extensionId: String? = null,
)

/**
 * Pure omnibox/navigation input classifier, URL safety helper, and compact address formatter.
 */
object UrlParser {
    private val EXTERNAL_SCHEMES = setOf("mailto", "tel", "sms", "geo", "market", "intent")
    private val DANGEROUS_OR_UNSUPPORTED_SCHEMES = setOf("javascript", "vbscript", "chrome", "resource")
    private val VIEW_SOURCE_ALLOWED_INNER = setOf("http", "https", "moz-extension", "about", "file")

    private val NON_TLD_FILE_SUFFIXES = setOf(
        "js", "jsx", "ts", "tsx", "css", "html", "htm", "json", "xml", "yaml", "yml",
        "toml", "txt", "md", "pdf", "png", "jpg", "jpeg", "gif", "svg", "webp",
        "mp3", "mp4", "mkv", "zip", "tar", "gz", "apk", "xpi", "exe", "dll", "jar",
        "class", "java", "kt", "kts", "cpp", "hpp", "swift", "dart", "vue", "svelte",
        "php", "sql", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "csv", "log",
        "ini", "cfg", "conf", "bak", "tmp",
    )

    private val SCHEME_PREFIX_REGEX = Regex("^([a-zA-Z][a-zA-Z0-9+.-]*):(.*)$", RegexOption.DOT_MATCHES_ALL)
    private val SCHEME_SLASHES_REGEX = Regex("^([a-zA-Z][a-zA-Z0-9+.-]*)://(.*)$", RegexOption.DOT_MATCHES_ALL)
    private val HOST_PORT_REGEX = Regex("^[a-zA-Z0-9.-]+:\\d{1,5}([/?#].*)?$")
    private val IPV6_BRACKET_REGEX = Regex("^\\[[0-9a-fA-F:]+\\](:\\d{1,5})?([/?#].*)?$")
    private val DOMAIN_REGEX = Regex("^[a-zA-Z0-9-]+(\\.[a-zA-Z0-9-]+)+(:(\\d{1,5}))?([/?#].*)?$")

    fun classify(
        rawInput: String,
        engine: SearchEngine = SearchEngine.BUILT_IN.first(),
        source: InputSource = InputSource.TYPED,
    ): UrlClassification {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            return UrlClassification.Search("", searchUrl("", engine))
        }

        // 1. Host:port without scheme (e.g. localhost:3000, 127.0.0.1:8080, example.com:8443/p)
        // must be checked before generic scheme matching so "localhost:" isn't treated as a scheme.
        if (!trimmed.any { it.isWhitespace() } && !trimmed.contains("://")) {
            if (IPV6_BRACKET_REGEX.matches(trimmed)) {
                return UrlClassification.Url("http://$trimmed", "http")
            }
            if (HOST_PORT_REGEX.matches(trimmed)) {
                val hostOnly = trimmed.substringBefore(':')
                val port = trimmed.substringAfter(':').substringBefore('/').substringBefore('?').substringBefore('#').toIntOrNull()
                if (port != null && port in 1..65535 &&
                    (hostOnly.equals("localhost", ignoreCase = true) || isIpv4(hostOnly) || hostOnly.contains('.'))
                ) {
                    val scheme = if (hostOnly.equals("localhost", ignoreCase = true) || isIpv4(hostOnly)) "http" else "https"
                    return UrlClassification.Url("$scheme://$trimmed", scheme)
                }
            }
        }

        // 2. Explicit scheme matching
        val schemeMatch = SCHEME_PREFIX_REGEX.matchEntire(trimmed)
        if (schemeMatch != null) {
            val scheme = schemeMatch.groupValues[1].lowercase()
            val rest = schemeMatch.groupValues[2]
            val normalized = "$scheme:$rest"

            when (scheme) {
                "http", "https" -> {
                    if (!rest.startsWith("//") || trimmed.any { it.isWhitespace() }) {
                        return UrlClassification.UnknownScheme(trimmed, scheme)
                    }
                    val authority = rest.removePrefix("//").substringBefore('/').substringBefore('?').substringBefore('#')
                    return if (authority.isNotBlank()) {
                        UrlClassification.Url(normalized, scheme)
                    } else {
                        UrlClassification.UnknownScheme(trimmed, scheme)
                    }
                }

                "moz-extension" -> {
                    // Security: external, share, paste, and web-triggered navigations must never open moz-extension:// pages.
                    if (source == InputSource.EXTERNAL_INTENT ||
                        source == InputSource.SHARE_IN ||
                        source == InputSource.WEB_NAVIGATION ||
                        source == InputSource.PASTE_AND_GO
                    ) {
                        return UrlClassification.Blocked(trimmed, scheme)
                    }
                    if (!rest.startsWith("//") || trimmed.any { it.isWhitespace() }) {
                        return UrlClassification.UnknownScheme(trimmed, scheme)
                    }
                    val host = rest.removePrefix("//").substringBefore('/').substringBefore('?').substringBefore('#')
                    return if (host.isNotBlank()) {
                        UrlClassification.Url(normalized, scheme)
                    } else {
                        UrlClassification.UnknownScheme(trimmed, scheme)
                    }
                }

                "about" -> {
                    val page = rest.trim()
                    if (page.isNotEmpty() && !page.any { it.isWhitespace() } && !rest.startsWith("//")) {
                        val sepIdx = page.indexOfFirst { it == '?' || it == '#' }
                        val lowerPage = if (sepIdx >= 0) {
                            page.substring(0, sepIdx).lowercase() + page.substring(sepIdx)
                        } else {
                            page.lowercase()
                        }
                        if (source == InputSource.EXTERNAL_INTENT ||
                            source == InputSource.SHARE_IN ||
                            source == InputSource.PASTE_AND_GO
                        ) {
                            return UrlClassification.Blocked(trimmed, "about")
                        }
                        if (source == InputSource.WEB_NAVIGATION &&
                            lowerPage != "blank" &&
                            lowerPage != "empty"
                        ) {
                            return UrlClassification.Blocked(trimmed, "about")
                        }
                        return UrlClassification.Url("about:$lowerPage", "about")
                    }
                    return UrlClassification.UnknownScheme(trimmed, "about")
                }

                "file" -> {
                    if (source == InputSource.EXTERNAL_INTENT ||
                        source == InputSource.SHARE_IN ||
                        source == InputSource.WEB_NAVIGATION ||
                        source == InputSource.PASTE_AND_GO
                    ) {
                        return UrlClassification.Blocked(trimmed, "file")
                    }
                    return if (rest.startsWith("//") && !trimmed.any { it.isWhitespace() }) {
                        UrlClassification.Url(normalized, "file")
                    } else {
                        UrlClassification.UnknownScheme(trimmed, "file")
                    }
                }

                "view-source" -> {
                    val innerRaw = rest.trim()
                    if (innerRaw.isEmpty()) return UrlClassification.UnknownScheme(trimmed, "view-source")
                    return when (val inner = classify(innerRaw, engine, source)) {
                        is UrlClassification.Url -> {
                            if (inner.scheme in VIEW_SOURCE_ALLOWED_INNER) {
                                UrlClassification.Url("view-source:${inner.url}", "view-source")
                            } else {
                                UrlClassification.Blocked(trimmed, "view-source")
                            }
                        }
                        is UrlClassification.Blocked -> UrlClassification.Blocked(trimmed, "view-source")
                        else -> UrlClassification.UnknownScheme(trimmed, "view-source")
                    }
                }

                "data" -> {
                    if (source != InputSource.TYPED) {
                        return UrlClassification.Blocked(trimmed, "data")
                    }
                    return if (rest.isNotBlank() && rest.contains(',')) {
                        UrlClassification.Url(normalized, "data")
                    } else {
                        UrlClassification.UnknownScheme(trimmed, "data")
                    }
                }

                "blob" -> {
                    if (source != InputSource.TYPED) {
                        return UrlClassification.Blocked(trimmed, "blob")
                    }
                    val lowerRest = rest.lowercase()
                    val validInner = lowerRest.startsWith("http://") ||
                        lowerRest.startsWith("https://") ||
                        lowerRest.startsWith("moz-extension://") ||
                        lowerRest.startsWith("null/")
                    return if (validInner && !trimmed.any { it.isWhitespace() }) {
                        UrlClassification.Url(normalized, "blob")
                    } else {
                        UrlClassification.UnknownScheme(trimmed, "blob")
                    }
                }

                in EXTERNAL_SCHEMES -> {
                    return if (rest.isNotBlank()) {
                        UrlClassification.ExternalIntent(normalized, scheme)
                    } else {
                        UrlClassification.UnknownScheme(trimmed, scheme)
                    }
                }

                in DANGEROUS_OR_UNSUPPORTED_SCHEMES -> {
                    return UrlClassification.Blocked(trimmed, scheme)
                }

                else -> {
                    // Any explicit scheme:// not in our allowlist must never silently search.
                    if (SCHEME_SLASHES_REGEX.matches(trimmed)) {
                        return UrlClassification.UnknownScheme(trimmed, scheme)
                    }
                    // Otherwise, inputs like "c++: tutorial" or "12:30" fall through to Search.
                }
            }
        }

        // 3. Host-like input without scheme (no whitespace)
        if (!trimmed.any { it.isWhitespace() }) {
            if (IPV6_BRACKET_REGEX.matches(trimmed)) {
                return UrlClassification.Url("http://$trimmed", "http")
            }
            val hostPart = trimmed.substringBefore('/').substringBefore('?').substringBefore('#')
            val hostNoPort = hostPart.substringBefore(':')
            if (hostNoPort.equals("localhost", ignoreCase = true) || isIpv4(hostNoPort)) {
                return UrlClassification.Url("http://$trimmed", "http")
            }
            val domainMatch = DOMAIN_REGEX.matchEntire(trimmed)
            if (domainMatch != null) {
                val labels = hostNoPort.split('.')
                val tld = labels.last().lowercase()
                val hasPort = domainMatch.groupValues[2].isNotEmpty()
                val hasPathQueryFrag = domainMatch.groupValues[4].isNotEmpty()
                val allDigitsTld = tld.all { it.isDigit() }
                val looksLikeFileOrCodeToken = !hasPort && !hasPathQueryFrag && labels.size == 2 && tld in NON_TLD_FILE_SUFFIXES
                if (!allDigitsTld && !looksLikeFileOrCodeToken) {
                    return UrlClassification.Url("https://$trimmed", "https")
                }
            }
        }

        // 4. Everything else is a search query.
        return UrlClassification.Search(trimmed, searchUrl(trimmed, engine))
    }

    fun parseOrSearch(rawInput: String, engine: SearchEngine = SearchEngine.BUILT_IN.first()): String {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return "about:blank"
        return when (val c = classify(trimmed, engine, InputSource.TYPED)) {
            is UrlClassification.Url -> c.url
            is UrlClassification.Search -> c.searchUrl
            is UrlClassification.ExternalIntent -> c.uri
            is UrlClassification.Blocked, is UrlClassification.UnknownScheme -> ""
        }
    }

    fun isSafeNavigationUrl(
        url: String,
        fromUserGesture: Boolean = false,
        isDirectNavigation: Boolean = false,
    ): Boolean {
        val compact = url.filterNot { it <= ' ' || it == '\u007F' }.lowercase()
        if (compact.isEmpty()) return false
        if (compact.startsWith("http://") || compact.startsWith("https://")) return true
        if (compact == "about:blank" || compact == "about:empty") return true
        if (compact.startsWith("moz-extension://") ||
            compact.startsWith("file:") ||
            compact.startsWith("data:") ||
            compact.startsWith("blob:")
        ) {
            return isDirectNavigation
        }
        if (EXTERNAL_SCHEMES.any { compact.startsWith("$it:") }) {
            return fromUserGesture
        }
        return false
    }

    fun isExtensionPage(url: String): Boolean =
        url.trim().lowercase().startsWith("moz-extension:")

    fun extensionOrigin(url: String): String? {
        val trimmed = url.trim()
        if (!trimmed.lowercase().startsWith("moz-extension://")) return null
        val host = trimmed.substringAfter("://").substringBefore('/').substringBefore('?').substringBefore('#')
        if (host.isBlank()) return null
        return "moz-extension://${host.lowercase()}/"
    }

    fun isExcludedFromHistory(url: String): Boolean {
        val lower = url.trim().lowercase()
        if (lower.isEmpty()) return true
        return lower.startsWith("about:") ||
            lower.startsWith("moz-extension:") ||
            lower.startsWith("data:") ||
            lower.startsWith("blob:") ||
            lower.startsWith("javascript:") ||
            lower.startsWith("view-source:")
    }

    fun findExtensionForUrl(url: String, extensions: List<ExtensionInfo>): ExtensionInfo? {
        val origin = extensionOrigin(url) ?: return null
        return extensions.firstOrNull { ext ->
            val baseOrigin = ext.baseUrl?.let { extensionOrigin(it) }
            val optOrigin = ext.optionsPageUrl?.let { extensionOrigin(it) }
            baseOrigin == origin || optOrigin == origin
        }
    }

    fun formatCompactDisplay(
        url: String,
        extensions: List<ExtensionInfo> = emptyList(),
    ): CompactAddressDisplay {
        if (isExtensionPage(url)) {
            val ext = findExtensionForUrl(url, extensions)
            return CompactAddressDisplay(
                primaryText = ext?.name?.takeIf { it.isNotBlank() } ?: "Extension",
                isExtensionPage = true,
                secondaryIndicator = "Extension page",
                extensionId = ext?.id,
            )
        }
        return CompactAddressDisplay(
            primaryText = displayHost(url),
            isExtensionPage = false,
        )
    }

    fun displayHost(url: String): String {
        if (url.isBlank() || url == "about:blank") return "Search or enter URL"
        if (isExtensionPage(url)) return "Extension page"
        val withoutScheme = url.substringAfter("://", url)
        val hostPort = withoutScheme.substringBefore('/').substringBefore('?')
        return hostPort.removePrefix("www.").ifBlank { url }
    }

    private fun isIpv4(host: String): Boolean {
        val parts = host.split('.')
        if (parts.size != 4) return false
        return parts.all { p -> p.length in 1..3 && p.all { it.isDigit() } && (p.toIntOrNull() ?: 999) <= 255 }
    }

    private fun searchUrl(query: String, engine: SearchEngine): String {
        val encoded = URLEncoder.encode(query, StandardCharsets.UTF_8.name())
        return engine.buildSearchUrl(query, encoded)
    }
}
