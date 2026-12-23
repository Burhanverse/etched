// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import com.etched.browser.engineapi.CssColor
import com.etched.browser.engineapi.ValidatedWebAppManifest
import com.etched.browser.engineapi.WebAppDisplayMode
import com.etched.browser.engineapi.WebAppIconCandidate
import com.etched.browser.engineapi.WebAppOrientation
import com.etched.browser.engineapi.WebAppRecord
import org.json.JSONObject
import java.net.URI
import java.security.MessageDigest

/**
 * Strict validator for untrusted Web App Manifest JSON payloads:
 * - Size/length caps on JSON, names, URLs, and icon list.
 * - `http`/`https` schemes only (rejects `javascript:`, `file:`, `data:`, `content:`, `intent:`).
 * - Same-origin enforcement for `start_url` and `scope` relative to `pageUrl`.
 * - Path-boundary-safe `isInScope` check so `/app` never matches `/app2`.
 */
object WebAppManifestValidator {
    const val MAX_MANIFEST_JSON_CHARS = 64 * 1024
    const val MAX_NAME_CHARS = 64
    const val MAX_URL_CHARS = 2048
    const val MAX_ICONS = 16
    const val MAX_ICON_SIZE_PX = 1024

    fun validate(
        manifestJson: String,
        pageUrl: String,
        pageTitle: String? = null,
    ): ValidatedWebAppManifest? {
        if (manifestJson.isBlank() || manifestJson.length > MAX_MANIFEST_JSON_CHARS) return null
        val pageUri = parseHttpUri(pageUrl) ?: return null
        val pageOrigin = originOf(pageUri) ?: return null
        val json = runCatching { JSONObject(manifestJson) }.getOrNull() ?: return null

        val display = WebAppDisplayMode.fromRaw(json.optString("display", ""))
        val orientation = WebAppOrientation.fromRaw(json.optString("orientation", ""))

        val rawName = sanitizeText(json.optString("name", ""))
        val rawShort = sanitizeText(json.optString("short_name", ""))
        val fallbackTitle = sanitizeText(pageTitle.orEmpty())
        val name = rawName.ifBlank { rawShort }.ifBlank { fallbackTitle }.ifBlank { pageUri.host.orEmpty() }
            .take(MAX_NAME_CHARS)
        val shortName = rawShort.ifBlank { name }.take(MAX_NAME_CHARS)
        if (name.isBlank()) return null

        val rawStart = json.optString("start_url", "").trim()
        val resolvedStartUri = if (rawStart.isEmpty()) {
            pageUri
        } else {
            resolveSameOriginHttpUri(pageUri, pageOrigin, rawStart) ?: return null
        }
        val startUrl = resolvedStartUri.toString()
        if (startUrl.length > MAX_URL_CHARS) return null

        val rawScope = json.optString("scope", "").trim()
        val resolvedScopeUri = if (rawScope.isEmpty()) {
            defaultScopeUri(resolvedStartUri)
        } else {
            resolveSameOriginHttpUri(pageUri, pageOrigin, rawScope) ?: return null
        }
        val scope = normalizeScopeString(resolvedScopeUri)
        if (scope.length > MAX_URL_CHARS) return null

        if (!isUriInScope(resolvedStartUri, pageOrigin, scopePath(resolvedScopeUri))) {
            return null
        }

        val themeColor = json.optString("theme_color", "").takeIf { it.isNotBlank() && it != "null" }
            ?.let { CssColor.parse(it) }
        val bgColor = json.optString("background_color", "").takeIf { it.isNotBlank() && it != "null" }
            ?.let { CssColor.parse(it) }

        val icons = parseIcons(json, pageUri)

        return ValidatedWebAppManifest(
            name = name,
            shortName = shortName,
            startUrl = startUrl,
            scope = scope,
            origin = pageOrigin,
            display = display,
            orientation = orientation,
            themeColorArgb = themeColor,
            backgroundColorArgb = bgColor,
            icons = icons,
        )
    }

    /** Stable deterministic app ID scoped by profile and canonical start URL. */
    fun appIdFor(profileId: String, startUrl: String): String {
        val md = MessageDigest.getInstance("SHA-256")
        val bytes = md.digest("$profileId\u0000$startUrl".toByteArray(Charsets.UTF_8))
        val hex = buildString(16) {
            for (i in 0 until 8) {
                val v = bytes[i].toInt() and 0xFF
                append(v.toString(16).padStart(2, '0'))
            }
        }
        return "webapp_$hex"
    }

    /** Returns true iff [candidateUrl] is `http`/`https`, same-origin with [app.origin], and inside [app.scope]. */
    fun isInScope(candidateUrl: String, app: WebAppRecord): Boolean {
        val uri = parseHttpUri(candidateUrl) ?: return false
        val scopeUri = parseHttpUri(app.scope) ?: return false
        return isUriInScope(uri, app.origin, scopePath(scopeUri))
    }

    /**
     * Picks the best raster icon candidate: prefers manifest icons >= 512 px (maskable first),
     * then >= 192 px (maskable first), then >= 96 px, skipping SVG when no renderer is bundled.
     */
    fun pickBestIcon(icons: List<WebAppIconCandidate>): WebAppIconCandidate? {
        if (icons.isEmpty()) return null
        return icons
            .filter { it.type != "image/svg+xml" }
            .sortedWith(
                compareByDescending<WebAppIconCandidate> { sizeTier(it.sizePx) }
                    .thenByDescending { it.isMaskable }
                    .thenByDescending { it.type == "image/png" || it.type == "image/webp" }
                    .thenByDescending { it.sizePx },
            ).firstOrNull()
    }

    private fun sizeTier(sizePx: Int): Int = when {
        sizePx >= 512 -> 3
        sizePx >= 192 -> 2
        sizePx >= 96 -> 1
        sizePx == 0 -> 1 // unspecified size: test decoded bounds during fetch
        else -> 0
    }

    private fun parseIcons(json: JSONObject, baseUri: URI): List<WebAppIconCandidate> {
        val arr = json.optJSONArray("icons") ?: return emptyList()
        val out = ArrayList<WebAppIconCandidate>(arr.length().coerceAtMost(MAX_ICONS))
        for (i in 0 until arr.length()) {
            if (out.size >= MAX_ICONS) break
            val item = arr.optJSONObject(i) ?: continue
            val rawSrc = item.optString("src", "").trim()
            if (rawSrc.isEmpty() || rawSrc.length > MAX_URL_CHARS) continue
            val resolved = resolveHttpUri(baseUri, rawSrc) ?: continue
            val type = item.optString("type", "").trim().lowercase()
                .takeIf { it.isNotEmpty() && it != "null" && it.length <= 64 }
            val sizesRaw = item.optString("sizes", "").trim().lowercase()
            val maxSize = parseLargestSizePx(sizesRaw).coerceAtMost(MAX_ICON_SIZE_PX)
            val purpose = item.optString("purpose", "").trim().lowercase()
            val isMaskable = purpose.split(' ').any { it == "maskable" }
            out.add(
                WebAppIconCandidate(
                    url = resolved.toString(),
                    sizePx = maxSize,
                    type = type,
                    isMaskable = isMaskable,
                ),
            )
        }
        return out
    }

    private fun parseLargestSizePx(sizes: String): Int {
        if (sizes.isBlank()) return 0
        var best = 0
        for (token in sizes.split(' ')) {
            val parts = token.split('x')
            if (parts.size == 2) {
                val w = parts[0].toIntOrNull() ?: continue
                val h = parts[1].toIntOrNull() ?: continue
                if (w > 0 && h > 0) best = maxOf(best, maxOf(w, h))
            }
        }
        return best
    }

    private fun sanitizeText(raw: String): String =
        raw.map { ch ->
            if (ch == '\uFFFE' || ch == '\uFFFF') ' '
            else if (ch.isISOControl()) ' '
            else ch
        }.joinToString("")
            .trim()
            .replace(Regex("\\s+"), " ")
            .take(MAX_NAME_CHARS)

    private fun parseHttpUri(raw: String): URI? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed.length > MAX_URL_CHARS) return null
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase() ?: return null
        if (scheme != "http" && scheme != "https") return null
        if (uri.host.isNullOrBlank() || !uri.userInfo.isNullOrEmpty()) return null
        return uri
    }

    private fun resolveHttpUri(base: URI, raw: String): URI? {
        val resolved = runCatching { base.resolve(raw) }.getOrNull() ?: return null
        val scheme = resolved.scheme?.lowercase() ?: return null
        if (scheme != "http" && scheme != "https") return null
        if (resolved.host.isNullOrBlank() || !resolved.userInfo.isNullOrEmpty()) return null
        return resolved
    }

    private fun resolveSameOriginHttpUri(base: URI, expectedOrigin: String, raw: String): URI? {
        val resolved = resolveHttpUri(base, raw) ?: return null
        return if (originOf(resolved) == expectedOrigin) resolved else null
    }

    fun originOf(uri: URI): String? {
        val scheme = uri.scheme?.lowercase() ?: return null
        if (scheme != "http" && scheme != "https") return null
        val host = uri.host?.lowercase()?.trimEnd('.') ?: return null
        if (host.isEmpty()) return null
        val port = uri.port
        val defaultPort = if (scheme == "https") 443 else 80
        return if (port > 0 && port != defaultPort) "$scheme://$host:$port" else "$scheme://$host"
    }

    private fun defaultScopeUri(startUri: URI): URI {
        val path = startUri.rawPath.orEmpty().ifEmpty { "/" }
        val dirPath = if (path.endsWith("/")) {
            path
        } else {
            val slash = path.lastIndexOf('/')
            if (slash >= 0) path.substring(0, slash + 1) else "/"
        }
        return URI(startUri.scheme.lowercase(), startUri.rawAuthority, dirPath, null, null)
    }

    private fun normalizeScopeString(uri: URI): String =
        URI(uri.scheme.lowercase(), uri.rawAuthority, scopePath(uri), null, null).toString()

    private fun scopePath(uri: URI): String = uri.rawPath.orEmpty().ifEmpty { "/" }

    private fun isUriInScope(uri: URI, expectedOrigin: String, scopePrefix: String): Boolean {
        if (originOf(uri) != expectedOrigin) return false
        val path = uri.rawPath.orEmpty().ifEmpty { "/" }
        if (scopePrefix == "/") return path.startsWith("/")
        if (path == scopePrefix) return true
        val normalized = if (scopePrefix.endsWith("/")) scopePrefix else "$scopePrefix/"
        return path.startsWith(normalized)
    }
}
