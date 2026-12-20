// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.engineapi

import java.net.URI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

enum class FaviconCandidateSource {
    LINK_TAG,
    MANIFEST,
    FALLBACK,
}

data class FaviconCandidate(
    val url: String,
    val rel: String = "icon",
    val sizes: String? = null,
    val type: String? = null,
    val source: FaviconCandidateSource = FaviconCandidateSource.LINK_TAG,
)

data class FaviconFetchResult(
    val bytes: ByteArray,
    val contentType: String?,
    val finalUrl: String,
)

enum class FaviconSurfaceKind {
    WEB,
    IP_OR_LOCALHOST,
    INTERNAL,
    EXTENSION,
    DOCUMENT,
}

/**
 * Pure URL/origin normalization and strict privacy-safe same-site/HTTPS rules for favicons.
 */
object FaviconUrlPolicy {

    private val IPV4_REGEX = Regex("^(\\d{1,3}\\.){3}\\d{1,3}$")

    fun isIpOrLocalhostHost(host: String): Boolean {
        val h = host.trim().lowercase().removeSurrounding("[", "]")
        if (h == "localhost" || h.endsWith(".localhost")) return true
        if (h.contains(':')) return true // IPv6 literal
        if (IPV4_REGEX.matches(h)) {
            return h.split('.').all { (it.toIntOrNull() ?: 999) <= 255 }
        }
        return false
    }

    fun classifySurface(url: String): FaviconSurfaceKind {
        val trimmed = url.trim()
        val lower = trimmed.lowercase()
        if (lower.isEmpty() || lower.startsWith("about:") || lower.startsWith("chrome:") || lower.startsWith("etched:")) {
            return FaviconSurfaceKind.INTERNAL
        }
        if (lower.startsWith("moz-extension:")) {
            return FaviconSurfaceKind.EXTENSION
        }
        val withoutQuery = lower.substringBefore('?').substringBefore('#')
        if (lower.startsWith("file:") || withoutQuery.endsWith(".pdf")) {
            return FaviconSurfaceKind.DOCUMENT
        }
        if (lower.startsWith("http://") || lower.startsWith("https://")) {
            val host = extractHost(trimmed) ?: return FaviconSurfaceKind.INTERNAL
            return if (isIpOrLocalhostHost(host)) FaviconSurfaceKind.IP_OR_LOCALHOST else FaviconSurfaceKind.WEB
        }
        return FaviconSurfaceKind.INTERNAL
    }

    /**
     * Normalized cache key for web origins (lowercase host without leading `www.`,
     * preserving non-default ports). Returns null for internal/extension/file/IP/localhost URLs.
     */
    fun originKey(url: String): String? {
        if (classifySurface(url) != FaviconSurfaceKind.WEB) return null
        val uri = parseUri(url) ?: return null
        val host = uri.host?.lowercase()?.removePrefix("www.")?.takeIf { it.isNotBlank() } ?: return null
        if (isIpOrLocalhostHost(host)) return null
        val port = normalizePort(uri.scheme?.lowercase(), uri.port)
        return if (port > 0) "$host:$port" else host
    }

    /**
     * Exact HTTPS origin (`https://<host>[:port]`) used for fetching `<origin>/favicon.ico`.
     * Returns null for non-web, IP, or localhost URLs.
     */
    fun fetchOriginHttps(url: String): String? {
        if (classifySurface(url) != FaviconSurfaceKind.WEB) return null
        val uri = parseUri(url) ?: return null
        val host = uri.host?.lowercase()?.takeIf { it.isNotBlank() } ?: return null
        if (isIpOrLocalhostHost(host)) return null
        val port = normalizePort(uri.scheme?.lowercase(), uri.port)
        return if (port > 0) "https://$host:$port" else "https://$host"
    }

    /**
     * Resolves a candidate href against [pageUrl]. Enforces HTTPS only: plaintext HTTP
     * and non-http(s) URLs return null so they are never fetched.
     */
    fun resolveCandidateUrl(rawHref: String, pageUrl: String): String? {
        val href = rawHref.trim()
        if (href.isEmpty() || href.startsWith("data:", ignoreCase = true) || href.startsWith("javascript:", ignoreCase = true)) {
            return null
        }
        val base = parseUri(pageUrl) ?: return null
        val resolved = runCatching { base.resolve(href) }.getOrNull() ?: return null
        if (!resolved.scheme.equals("https", ignoreCase = true)) return null
        val host = resolved.host?.takeIf { it.isNotBlank() } ?: return null
        if (isIpOrLocalhostHost(host)) return null
        return resolved.toASCIIString()
    }

    /**
     * True when [candidateHost] belongs to the same site as [pageHost] (exact match,
     * `www.` equivalent, or subdomain/parent domain relationship). Rejects third-party hosts.
     */
    fun isSameSiteHost(candidateHost: String, pageHost: String): Boolean {
        val a = candidateHost.trim().lowercase().removePrefix("www.")
        val b = pageHost.trim().lowercase().removePrefix("www.")
        if (a.isEmpty() || b.isEmpty()) return false
        return a == b || a.endsWith(".$b") || b.endsWith(".$a")
    }

    /**
     * True when a redirect target is HTTPS and remains on the same site as [originUrl].
     */
    fun isSameSiteRedirect(originUrl: String, redirectUrl: String): Boolean {
        val originUri = parseUri(originUrl) ?: return false
        val targetUri = parseUri(redirectUrl) ?: return false
        if (!targetUri.scheme.equals("https", ignoreCase = true)) return false
        val originHost = originUri.host ?: return false
        val targetHost = targetUri.host ?: return false
        if (isIpOrLocalhostHost(targetHost)) return false
        return isSameSiteHost(targetHost, originHost)
    }

    fun searchEngineIconUrl(engine: SearchEngine): String? {
        val raw = engine.searchUrlTemplate.replace("{q}", "search")
        return fetchOriginHttps(raw)
    }

    fun extractHost(url: String): String? = parseUri(url)?.host?.lowercase()?.takeIf { it.isNotBlank() }

    private fun parseUri(raw: String): URI? = runCatching {
        val u = URI(raw.trim())
        if (u.host.isNullOrBlank()) null else u
    }.getOrNull()

    private fun normalizePort(scheme: String?, port: Int): Int = when {
        port <= 0 -> -1
        scheme == "http" && port == 80 -> -1
        scheme == "https" && port == 443 -> -1
        else -> port
    }
}

/**
 * Selects and ranks raster favicon candidates for a target chip size.
 */
object FaviconCandidateSelector {

    const val MAX_ICON_DIMENSION = 1024
    const val MAX_ICON_BYTES = 512 * 1024
    const val MIN_PREFERRED_PX = 16
    const val MAX_ATTEMPTS = 5

    private val ALLOWED_CONTENT_TYPES = setOf(
        "image/png",
        "image/webp",
        "image/jpeg",
        "image/jpg",
        "image/x-icon",
        "image/vnd.microsoft.icon",
        "image/ico",
        "image/icon",
        "image/gif",
        "image/bmp",
    )

    private data class ScoredCandidate(
        val url: String,
        val sizePx: Int?,
        val score: Int,
    )

    /**
     * Parses HTML `sizes` attribute (e.g. `"32x32 64x64"`, `"180x180"`).
     * Returns null when unspecified/`any`, -1 if all declared dimensions exceed [MAX_ICON_DIMENSION],
     * or the largest valid dimension `<= MAX_ICON_DIMENSION`.
     */
    fun parseMaxSizePx(sizes: String?): Int? {
        val raw = sizes?.trim()?.lowercase() ?: return null
        if (raw.isEmpty() || raw == "any") return null
        var bestValid: Int? = null
        var sawOversize = false
        for (token in raw.split(Regex("\\s+"))) {
            val parts = token.split('x', '×')
            if (parts.size != 2) continue
            val w = parts[0].toIntOrNull() ?: continue
            val h = parts[1].toIntOrNull() ?: continue
            if (w <= 0 || h <= 0) continue
            val dim = max(w, h)
            if (dim > MAX_ICON_DIMENSION) {
                sawOversize = true
            } else if (bestValid == null || dim > bestValid) {
                bestValid = dim
            }
        }
        return bestValid ?: if (sawOversize) -1 else null
    }

    fun isAllowedContentType(contentType: String?, url: String): Boolean {
        val cleanType = contentType?.substringBefore(';')?.trim()?.lowercase().orEmpty()
        val path = url.substringBefore('?').substringBefore('#').lowercase()
        if (cleanType.contains("svg") || path.endsWith(".svg")) return false
        if (cleanType.isEmpty() || cleanType == "application/octet-stream") {
            return !path.endsWith(".html") && !path.endsWith(".htm") && !path.endsWith(".js") && !path.endsWith(".css")
        }
        return cleanType in ALLOWED_CONTENT_TYPES
    }

    fun selectOrdered(
        candidates: List<FaviconCandidate>,
        pageUrl: String,
        targetSizePx: Int = 72,
    ): List<String> {
        val originHttps = FaviconUrlPolicy.fetchOriginHttps(pageUrl) ?: return emptyList()
        val pageHost = FaviconUrlPolicy.extractHost(originHttps) ?: return emptyList()
        val desiredPx = max(targetSizePx * 2, 64)

        val valid = candidates.mapNotNull { c ->
            val relLower = c.rel.trim().lowercase()
            if (relLower.contains("mask-icon")) return@mapNotNull null
            val resolved = FaviconUrlPolicy.resolveCandidateUrl(c.url, pageUrl) ?: return@mapNotNull null
            val candHost = FaviconUrlPolicy.extractHost(resolved) ?: return@mapNotNull null
            if (!FaviconUrlPolicy.isSameSiteHost(candHost, pageHost)) return@mapNotNull null
            if (!isAllowedContentType(c.type, resolved)) return@mapNotNull null
            val maxPx = parseMaxSizePx(c.sizes)
            if (maxPx == -1) return@mapNotNull null

            val score = scoreCandidate(resolved, relLower, c.type, c.source, maxPx, desiredPx, targetSizePx)
            ScoredCandidate(resolved, maxPx, score)
        }

        val hasNonTiny = valid.any { it.sizePx == null || it.sizePx >= MIN_PREFERRED_PX }
        val filtered = if (hasNonTiny) {
            valid.filter { it.sizePx == null || it.sizePx >= MIN_PREFERRED_PX }
        } else {
            valid
        }

        val ordered = filtered
            .sortedByDescending { it.score }
            .map { it.url }
            .toMutableList()

        ordered += "$originHttps/favicon.ico"
        return ordered.distinct().take(MAX_ATTEMPTS)
    }

    private fun scoreCandidate(
        url: String,
        relLower: String,
        type: String?,
        source: FaviconCandidateSource,
        sizePx: Int?,
        desiredPx: Int,
        targetSizePx: Int,
    ): Int {
        var score = 0
        val path = url.substringBefore('?').substringBefore('#').lowercase()
        val t = type?.lowercase().orEmpty()

        // Format preference: PNG / WebP > JPEG > ICO
        score += when {
            t.contains("png") || path.endsWith(".png") -> 300
            t.contains("webp") || path.endsWith(".webp") -> 280
            t.contains("jpeg") || t.contains("jpg") || path.endsWith(".jpg") || path.endsWith(".jpeg") -> 220
            t.contains("icon") || path.endsWith(".ico") -> 180
            else -> 200
        }

        // Size preference: prefer >= 2x target, penalize tiny <16px
        score += when {
            sizePx == null -> 150
            sizePx >= desiredPx -> 420 - min(abs(sizePx - desiredPx), 200) / 4
            sizePx >= targetSizePx -> 350 - (desiredPx - sizePx) / 2
            sizePx >= MIN_PREFERRED_PX -> 240 + sizePx
            else -> 20 + sizePx
        }

        // Source / rel tie-breaker
        score += when {
            source == FaviconCandidateSource.LINK_TAG && !relLower.contains("apple-touch") -> 40
            source == FaviconCandidateSource.MANIFEST -> 30
            relLower.contains("apple-touch") -> 20
            else -> 0
        }
        return score
    }
}

/**
 * Pure ARGB pixel contrast analyzer for transparent/monochrome favicons on tonal chips.
 */
object FaviconContrastAnalyzer {

    data class PixelStats(
        val opaqueRatio: Float,
        val avgLuminance: Float,
        val avgChroma: Float,
        val hasTransparency: Boolean,
    )

    enum class ContrastPlate {
        NONE,
        LIGHT,
        DARK,
    }

    fun analyzePixels(argb: IntArray): PixelStats {
        if (argb.isEmpty()) {
            return PixelStats(opaqueRatio = 0f, avgLuminance = 0.5f, avgChroma = 0f, hasTransparency = false)
        }
        var opaqueCount = 0
        var lumSum = 0.0
        var chromaSum = 0.0
        for (px in argb) {
            val a = (px ushr 24) and 0xFF
            if (a < 128) continue
            opaqueCount++
            val r = ((px ushr 16) and 0xFF) / 255.0
            val g = ((px ushr 8) and 0xFF) / 255.0
            val b = (px and 0xFF) / 255.0
            lumSum += 0.2126 * r + 0.7152 * g + 0.0722 * b
            chromaSum += max(r, max(g, b)) - min(r, min(g, b))
        }
        val opaqueRatio = opaqueCount.toFloat() / argb.size.toFloat()
        val avgLum = if (opaqueCount > 0) (lumSum / opaqueCount).toFloat() else 0.5f
        val avgChroma = if (opaqueCount > 0) (chromaSum / opaqueCount).toFloat() else 0f
        return PixelStats(
            opaqueRatio = opaqueRatio,
            avgLuminance = avgLum,
            avgChroma = avgChroma,
            hasTransparency = opaqueRatio < 0.88f,
        )
    }

    fun contrastRatio(lum1: Float, lum2: Float): Float {
        val hi = max(lum1, lum2)
        val lo = min(lum1, lum2)
        return (hi + 0.05f) / (lo + 0.05f)
    }

    fun chooseContrastPlate(stats: PixelStats, chipBgLuminance: Float): ContrastPlate {
        if (!stats.hasTransparency) return ContrastPlate.NONE
        if (contrastRatio(stats.avgLuminance, chipBgLuminance) >= 2.2f) return ContrastPlate.NONE
        return if (stats.avgLuminance < 0.45f) ContrastPlate.LIGHT else ContrastPlate.DARK
    }
}
