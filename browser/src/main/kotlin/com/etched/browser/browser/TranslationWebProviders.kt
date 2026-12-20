// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import com.etched.browser.engineapi.TranslationLanguage
import com.etched.browser.engineapi.TranslationLanguages
import com.etched.browser.engineapi.TranslationProvider
import java.net.IDN
import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale

object TranslationUrlPolicy {
    fun isWebProxyUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val uri = runCatching { URI(url.trim()) }.getOrNull() ?: return false
        val host = uri.host?.lowercase(Locale.ROOT)?.trimEnd('.') ?: return false
        return host == "translate.yandex.com" ||
            host == "translate.yandex.ru" ||
            host == "translated.turbopages.org" ||
            host.endsWith(".turbopages.org")
    }

    fun isEligibleForTranslation(url: String?): Boolean {
        val parsed = parseHttpUriWithHost(url) ?: return false
        if (parsed.host == "etched.browser") return false
        val path = parsed.uri.rawPath.orEmpty().lowercase(Locale.ROOT)
        if (path.endsWith(".pdf")) return false
        return true
    }

    fun isEligibleForWebTranslation(url: String?): Boolean {
        val parsed = parseHttpUriWithHost(url) ?: return false
        if (!parsed.uri.rawUserInfo.isNullOrEmpty()) return false
        if (parsed.host == "etched.browser") return false
        if (isWebProxyUrl(url)) return false
        val path = parsed.uri.rawPath.orEmpty().lowercase(Locale.ROOT)
        if (path.endsWith(".pdf")) return false
        if (isPrivateOrLocalHost(parsed.host)) return false
        return true
    }

    fun isPrivateOrLocalHost(rawHost: String): Boolean {
        val host = rawHost.trim().lowercase(Locale.ROOT).trimStart('[').trimEnd(']').trimEnd('.')
        if (host.isEmpty()) return true
        if (host == "localhost" || host.endsWith(".localhost")) return true
        if (host.endsWith(".local") || host.endsWith(".lan") || host.endsWith(".internal") || host.endsWith(".home.arpa")) {
            return true
        }
        // Single-label hosts without dots (e.g., intranet names) are local/private.
        if (!host.contains('.') && !host.contains(':')) return true
        if (isIpLiteral(host)) return true
        return false
    }

    private fun isIpLiteral(host: String): Boolean {
        val parts = host.split('.')
        if (parts.size == 4 && parts.all { p -> p.isNotEmpty() && p.length <= 3 && p.all { it.isDigit() } && (p.toIntOrNull() ?: 256) <= 255 }) {
            return true
        }
        return host.contains(':')
    }

    internal data class ParsedHttpUri(
        val uri: URI,
        val host: String,
    )

    internal fun parseHttpUriWithHost(url: String?): ParsedHttpUri? {
        if (url.isNullOrBlank()) return null
        val uri = runCatching { URI(url.trim()) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return null
        if (scheme != "http" && scheme != "https") return null
        val rawHost = uri.host ?: uri.rawAuthority
            ?.substringAfterLast('@')
            ?.substringBefore(':')
            ?.takeIf { it.isNotBlank() }
            ?: return null
        val asciiHost = runCatching { IDN.toASCII(rawHost) }.getOrNull()
            ?.lowercase(Locale.ROOT)
            ?.trimEnd('.')
            ?.takeIf { it.isNotBlank() }
            ?: return null
        return ParsedHttpUri(uri = uri, host = asciiHost)
    }
}

object WebTranslationUrlBuilder {
    fun buildUrl(
        provider: TranslationProvider,
        pageUrl: String,
        sourceLang: String,
        targetLang: String,
    ): String? {
        if (!TranslationUrlPolicy.isEligibleForWebTranslation(pageUrl)) return null
        return when (provider) {
            TranslationProvider.ON_DEVICE -> null
            TranslationProvider.YANDEX -> buildYandexTranslateUrl(pageUrl, sourceLang, targetLang)
        }
    }

    fun buildYandexTranslateUrl(
        pageUrl: String,
        sourceLang: String,
        targetLang: String,
    ): String? {
        if (!TranslationUrlPolicy.isEligibleForWebTranslation(pageUrl)) return null
        val tl = normalizeWebCode(targetLang, defaultAuto = false) ?: return null
        val sl = normalizeWebCode(sourceLang, defaultAuto = true) ?: "auto"
        val langParam = if (sl == "auto") tl else "$sl-$tl"
        return "https://translate.yandex.com/translate?url=${urlEncode(pageUrl.trim())}&lang=${urlEncode(langParam)}"
    }

    private fun normalizeWebCode(code: String?, defaultAuto: Boolean): String? {
        val clean = code?.trim()?.replace('_', '-')?.takeIf { it.isNotEmpty() }
        if (clean == null) return if (defaultAuto) "auto" else null
        if (clean.equals("auto", ignoreCase = true)) return if (defaultAuto) "auto" else null
        return clean
    }

    private fun urlEncode(value: String): String =
        URLEncoder.encode(value, StandardCharsets.UTF_8.name())
}

object WebTranslationLanguages {
    private val YANDEX_CODES = listOf(
        "af", "sq", "am", "ar", "hy", "az", "ba", "eu", "be", "bn", "bs", "bg",
        "my", "ca", "ceb", "zh", "hr", "cs", "da", "nl", "en", "eo", "et", "fi",
        "fr", "gl", "ka", "de", "el", "gu", "ht", "he", "hi", "hu", "is", "id",
        "ga", "it", "ja", "jv", "kn", "kk", "km", "ko", "ky", "lo", "la", "lv",
        "lt", "lb", "mk", "mg", "ms", "ml", "mt", "mi", "mr", "mn", "ne", "no",
        "fa", "pl", "pt", "pa", "ro", "ru", "gd", "sr", "si", "sk", "sl", "es",
        "su", "sw", "sv", "tl", "tg", "ta", "tt", "te", "th", "tr", "udm", "uk",
        "ur", "uz", "vi", "cy", "xh", "yi",
    )

    fun languagesFor(provider: TranslationProvider, locale: Locale = Locale.getDefault()): List<TranslationLanguage> {
        val codes = when (provider) {
            TranslationProvider.YANDEX -> YANDEX_CODES
            TranslationProvider.ON_DEVICE -> emptyList()
        }
        return codes.map { code ->
            TranslationLanguage(code = code, localizedDisplayName = TranslationLanguages.displayName(code, locale))
        }.sortedBy { it.localizedDisplayName.lowercase(locale) }
    }
}
