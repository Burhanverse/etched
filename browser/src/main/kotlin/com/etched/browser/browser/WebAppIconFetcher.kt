// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.etched.browser.engineapi.FaviconCandidate
import com.etched.browser.engineapi.PublicNetworkPolicy
import com.etched.browser.engineapi.WebAppIconCandidate
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URI

/**
 * SSRF-safe, bounded icon fetcher and local disk store for installed web apps and home-screen
 * shortcuts. Reuses `PublicNetworkPolicy.openPinnedConnection` to block loopback, private,
 * link-local, metadata, and DNS-rebinding targets.
 *
 * Selection priority:
 * 1. Manifest icons >= 512 px (maskable first, then PNG/WebP)
 * 2. Manifest icons >= 192 px (maskable first, then PNG/WebP)
 * 3. Other manifest raster icons >= 96 px (or unspecified size verified after decode)
 * 4. `apple-touch-icon` / `apple-touch-icon-precomposed`
 * 5. High-resolution `<link rel="icon">`
 *
 * SVG icons are skipped because no SVG renderer dependency is bundled. Decoded bitmaps smaller
 * than [MIN_USABLE_ICON_PX] are rejected so callers fall back to a crisp letter tile instead of
 * upscaling blurry favicons.
 */
object WebAppIconFetcher {
    const val MIN_USABLE_ICON_PX = 96
    private const val MAX_ICON_BYTES = 1024 * 1024 // 1 MiB
    private const val MAX_HTML_BYTES = 256 * 1024 // 256 KiB
    private const val MAX_REDIRECTS = 3
    private const val MAX_DECODE_DIM = 512
    private const val DIR_NAME = "web_apps"

    data class ResolvedIconCandidate(
        val url: String,
        val sizePx: Int,
        val type: String?,
        val isMaskable: Boolean,
        val kind: Kind,
    ) {
        enum class Kind {
            MANIFEST,
            APPLE_TOUCH,
            LINK_ICON,
        }
    }

    data class DiscoveredPageIcons(
        val manifestIcons: List<WebAppIconCandidate>,
        val pageCandidates: List<FaviconCandidate>,
        val backgroundColorArgb: Int?,
        val themeColorArgb: Int?,
    )

    fun iconFile(filesDir: File, appId: String): File =
        File(File(filesDir, DIR_NAME), "$appId.png")

    fun deleteIcon(filesDir: File, appId: String) {
        runCatching { iconFile(filesDir, appId).delete() }
    }

    fun loadSavedIcon(iconPath: String): Bitmap? {
        if (iconPath.isBlank()) return null
        val f = File(iconPath)
        if (!f.isFile) return null
        return runCatching { BitmapFactory.decodeFile(f.absolutePath) }.getOrNull()
    }

    /** Ranks manifest icons, `apple-touch-icon`, and `<link rel="icon">` candidates cleanly. */
    fun rankCandidates(
        manifestIcons: List<WebAppIconCandidate>,
        pageCandidates: List<FaviconCandidate>,
        pageUrl: String?,
    ): List<ResolvedIconCandidate> {
        val baseUri = pageUrl?.let { runCatching { URI(it) }.getOrNull() }
        val combined = ArrayList<ResolvedIconCandidate>(manifestIcons.size + pageCandidates.size)
        val seenUrls = HashSet<String>()

        for (m in manifestIcons) {
            if (isSvg(m.type, m.url)) continue
            val cleanUrl = resolveHttpUrl(baseUri, m.url) ?: continue
            if (seenUrls.add(cleanUrl)) {
                combined.add(
                    ResolvedIconCandidate(
                        url = cleanUrl,
                        sizePx = m.sizePx,
                        type = m.type,
                        isMaskable = m.isMaskable,
                        kind = ResolvedIconCandidate.Kind.MANIFEST,
                    ),
                )
            }
        }
        for (p in pageCandidates) {
            if (isSvg(p.type, p.url)) continue
            val cleanUrl = resolveHttpUrl(baseUri, p.url) ?: continue
            val rel = p.rel.lowercase()
            val kind = when {
                rel.contains("apple-touch-icon") -> ResolvedIconCandidate.Kind.APPLE_TOUCH
                else -> ResolvedIconCandidate.Kind.LINK_ICON
            }
            if (seenUrls.add(cleanUrl)) {
                combined.add(
                    ResolvedIconCandidate(
                        url = cleanUrl,
                        sizePx = parseLargestSize(p.sizes),
                        type = p.type?.lowercase(),
                        isMaskable = false,
                        kind = kind,
                    ),
                )
            }
        }

        return combined.sortedWith(
            compareByDescending<ResolvedIconCandidate> { priorityBucket(it) }
                .thenByDescending { it.isMaskable }
                .thenByDescending { it.type == "image/png" || it.type == "image/webp" }
                .thenByDescending { it.sizePx },
        )
    }

    private fun priorityBucket(c: ResolvedIconCandidate): Int = when (c.kind) {
        ResolvedIconCandidate.Kind.MANIFEST -> when {
            c.sizePx >= 512 -> 60
            c.sizePx >= 192 -> 50
            c.sizePx >= MIN_USABLE_ICON_PX -> 40
            c.sizePx == 0 -> 35 // unknown size: verify decoded dimensions
            else -> 5
        }
        ResolvedIconCandidate.Kind.APPLE_TOUCH -> when {
            c.sizePx >= 180 -> 32
            c.sizePx >= MIN_USABLE_ICON_PX -> 30
            c.sizePx == 0 -> 28
            else -> 4
        }
        ResolvedIconCandidate.Kind.LINK_ICON -> when {
            c.sizePx >= 192 -> 25
            c.sizePx >= MIN_USABLE_ICON_PX -> 20
            c.sizePx == 0 -> 15
            else -> 2
        }
    }

    /**
     * Downloads the highest-quality usable raster icon from [manifestIcons] and [pageCandidates].
     * Rejects decoded bitmaps smaller than [MIN_USABLE_ICON_PX] so small favicons are never upscaled.
     */
    fun fetchBestIcon(
        candidates: List<WebAppIconCandidate>,
        requireHttps: Boolean,
        userAgent: String,
        pageCandidates: List<FaviconCandidate> = emptyList(),
        pageUrl: String? = null,
    ): Pair<Bitmap, Boolean>? {
        val ordered = rankCandidates(candidates, pageCandidates, pageUrl)
        var bestRejected: Pair<Bitmap, Boolean>? = null
        for (cand in ordered) {
            val bytes = fetchPublicBytes(cand.url, requireHttps, userAgent, MAX_ICON_BYTES, "image/png,image/webp,image/*;q=0.8")
                ?: continue
            val bmp = decodeBounded(bytes) ?: continue
            val maxDim = maxOf(bmp.width, bmp.height)
            if (maxDim >= MIN_USABLE_ICON_PX) {
                bestRejected?.first?.recycle()
                return bmp to cand.isMaskable
            }
            bmp.recycle()
        }
        return bestRejected
    }

    /**
     * Fetches the page HTML (bounded, SSRF-safe) to discover manifest icons, `apple-touch-icon`,
     * and `<link rel="icon">` entries for refreshing already-installed web apps.
     */
    fun discoverIconsFromPage(
        startUrl: String,
        requireHttps: Boolean,
        userAgent: String,
    ): DiscoveredPageIcons {
        val htmlBytes = fetchPublicBytes(startUrl, requireHttps, userAgent, MAX_HTML_BYTES, "text/html,application/xhtml+xml;q=0.9")
            ?: return DiscoveredPageIcons(emptyList(), emptyList(), null, null)
        val html = htmlBytes.toString(Charsets.UTF_8)
        val baseUri = runCatching { URI(startUrl) }.getOrNull()
        val pageOrigin = baseUri?.let { WebAppManifestValidator.originOf(it) }

        val linkTags = Regex("""<link\b[^>]*>""", RegexOption.IGNORE_CASE).findAll(html)
        var manifestHref: String? = null
        val pageCandidates = ArrayList<FaviconCandidate>()

        for (match in linkTags) {
            val tag = match.value
            val rel = attrValue(tag, "rel")?.lowercase().orEmpty()
            val href = attrValue(tag, "href")?.trim().orEmpty()
            if (rel.isEmpty() || href.isEmpty()) continue
            val tokens = rel.split(Regex("\\s+"))
            if (manifestHref == null && tokens.contains("manifest")) {
                manifestHref = href
                continue
            }
            if (tokens.contains("mask-icon")) continue
            val isIcon = tokens.contains("icon") ||
                tokens.contains("apple-touch-icon") ||
                tokens.contains("apple-touch-icon-precomposed")
            if (!isIcon || pageCandidates.size >= 16) continue
            val resolved = resolveHttpUrl(baseUri, href) ?: continue
            pageCandidates.add(
                FaviconCandidate(
                    url = resolved,
                    rel = rel,
                    sizes = attrValue(tag, "sizes")?.trim(),
                    type = attrValue(tag, "type")?.trim()?.lowercase(),
                ),
            )
        }

        var manifestIcons: List<WebAppIconCandidate> = emptyList()
        var bg: Int? = null
        var theme: Int? = null
        if (manifestHref != null && baseUri != null && pageOrigin != null) {
            val manifestUri = runCatching { baseUri.resolve(manifestHref) }.getOrNull()
            if (manifestUri != null && WebAppManifestValidator.originOf(manifestUri) == pageOrigin) {
                val mBytes = fetchPublicBytes(
                    manifestUri.toString(),
                    requireHttps,
                    userAgent,
                    WebAppManifestValidator.MAX_MANIFEST_JSON_CHARS,
                    "application/manifest+json,application/json;q=0.9",
                )
                val validated = mBytes?.let {
                    WebAppManifestValidator.validate(it.toString(Charsets.UTF_8), startUrl)
                }
                if (validated != null) {
                    manifestIcons = validated.icons
                    bg = validated.backgroundColorArgb
                    theme = validated.themeColorArgb
                }
            }
        }
        return DiscoveredPageIcons(manifestIcons, pageCandidates, bg, theme)
    }

    fun saveIconPng(filesDir: File, appId: String, bitmap: Bitmap): String? {
        return runCatching {
            val dir = File(filesDir, DIR_NAME)
            if (!dir.exists()) dir.mkdirs()
            val target = File(dir, "$appId.png")
            val tmp = File(dir, "$appId.png.tmp")
            FileOutputStream(tmp).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
            target.absolutePath
        }.getOrNull()
    }

    private fun isSvg(type: String?, url: String): Boolean {
        if (type?.lowercase()?.contains("svg") == true) return true
        val path = url.substringBefore('?').substringBefore('#').lowercase()
        return path.endsWith(".svg") || path.endsWith(".svgz")
    }

    private fun resolveHttpUrl(baseUri: URI?, raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed.length > WebAppManifestValidator.MAX_URL_CHARS) return null
        val uri = runCatching {
            if (baseUri != null) baseUri.resolve(trimmed) else URI(trimmed)
        }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase() ?: return null
        if (scheme != "http" && scheme != "https") return null
        if (uri.host.isNullOrBlank() || !uri.userInfo.isNullOrEmpty()) return null
        return uri.toString()
    }

    private fun attrValue(tag: String, name: String): String? {
        val quoted = Regex("""\b$name\s*=\s*["']([^"']*)["']""", RegexOption.IGNORE_CASE).find(tag)
        if (quoted != null) return quoted.groupValues[1]
        val bare = Regex("""\b$name\s*=\s*([^\s>]+)""", RegexOption.IGNORE_CASE).find(tag)
        return bare?.groupValues?.get(1)
    }

    private fun parseLargestSize(raw: String?): Int {
        if (raw.isNullOrBlank()) return 0
        var best = 0
        for (token in raw.lowercase().split(' ')) {
            val parts = token.split('x')
            if (parts.size == 2) {
                val w = parts[0].toIntOrNull() ?: continue
                val h = parts[1].toIntOrNull() ?: continue
                if (w > 0 && h > 0) best = maxOf(best, maxOf(w, h))
            }
        }
        return best.coerceAtMost(WebAppManifestValidator.MAX_ICON_SIZE_PX)
    }

    private fun fetchPublicBytes(
        startUrl: String,
        requireHttps: Boolean,
        userAgent: String,
        maxBytes: Int,
        accept: String,
    ): ByteArray? {
        var currentUrl = startUrl
        val startUri = runCatching { URI(startUrl) }.getOrNull() ?: return null
        val startOrigin = WebAppManifestValidator.originOf(startUri) ?: return null
        var redirects = 0
        while (redirects <= MAX_REDIRECTS) {
            var conn: HttpURLConnection? = null
            try {
                conn = PublicNetworkPolicy.openPinnedConnection(
                    rawUrl = currentUrl,
                    requireHttps = requireHttps,
                    connectTimeoutMs = 5_000,
                    readTimeoutMs = 5_000,
                ) ?: return null
                conn.setRequestProperty("User-Agent", userAgent)
                conn.setRequestProperty("Accept", accept)
                conn.connect()
                val code = conn.responseCode
                if (code in 300..399) {
                    val loc = conn.getHeaderField("Location")?.takeIf { it.isNotBlank() } ?: return null
                    val next = runCatching { URI(currentUrl).resolve(loc) }.getOrNull() ?: return null
                    if (WebAppManifestValidator.originOf(next) != startOrigin) return null
                    currentUrl = next.toString()
                    redirects++
                    continue
                }
                if (code !in 200..299) return null
                val contentLength = conn.contentLengthLong
                if (contentLength > maxBytes) return null
                val out = ByteArrayOutputStream()
                conn.inputStream.use { input ->
                    val buf = ByteArray(8192)
                    var total = 0
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        total += n
                        if (total > maxBytes) return null
                        out.write(buf, 0, n)
                    }
                }
                return out.toByteArray()
            } catch (_: Exception) {
                return null
            } finally {
                conn?.disconnect()
            }
        }
        return null
    }

    private fun decodeBounded(bytes: ByteArray): Bitmap? {
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            val w = bounds.outWidth
            val h = bounds.outHeight
            if (w <= 0 || h <= 0) return null
            var sample = 1
            while (w / sample > MAX_DECODE_DIM || h / sample > MAX_DECODE_DIM) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        }.getOrNull()
    }
}
