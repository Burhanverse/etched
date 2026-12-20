// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser.updater

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

object UpdateReleaseParser {
    private val VERSION_CODE_TAG_REGEX = Regex("""(?i)(?:vc|versioncode|code)[:=\s_-]*(\d+)""")

    fun parseLatestEligibleRelease(
        jsonBody: String,
        channel: UpdateChannel,
        supportedAbis: List<String>,
        debugMockBaseUrl: String? = null,
    ): UpdateRelease? {
        val trimmed = jsonBody.trim()
        if (trimmed.isEmpty()) return null
        val array = runCatching {
            if (trimmed.startsWith("[")) JSONArray(trimmed) else JSONArray().put(JSONObject(trimmed))
        }.getOrNull() ?: return null

        var best: UpdateRelease? = null
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val candidate = parseSingleRelease(obj, channel, supportedAbis, debugMockBaseUrl) ?: continue
            val currentBest = best
            if (currentBest == null) {
                best = candidate
            } else {
                val candVer = SemanticVersion.parse(candidate.versionName)
                val bestVer = SemanticVersion.parse(currentBest.versionName)
                if (candVer != null && bestVer != null && candVer > bestVer) {
                    best = candidate
                }
            }
        }
        return best
    }

    private fun parseSingleRelease(
        obj: JSONObject,
        channel: UpdateChannel,
        supportedAbis: List<String>,
        debugMockBaseUrl: String?,
    ): UpdateRelease? {
        if (obj.optBoolean("draft", false)) return null
        val isPrerelease = obj.optBoolean("prerelease", false)
        if (isPrerelease && channel != UpdateChannel.BETA) return null

        val tagName = obj.optString("tag_name", "").trim()
        if (tagName.isEmpty()) return null
        val versionName = tagName.removePrefix("v").removePrefix("V")
        if (SemanticVersion.parse(versionName) == null) return null

        val assets = obj.optJSONArray("assets") ?: return null
        val apkAsset = selectApkAsset(assets, supportedAbis, debugMockBaseUrl) ?: return null
        val shaUrl = findSha256SumsUrl(assets, debugMockBaseUrl)

        val rawBody = obj.optString("body", "")
        val versionCode = extractVersionCode(obj.optString("name", ""), rawBody)
        val rawHtmlUrl = obj.optString("html_url", "")
        val htmlUrl = if (UpdateUrlPolicy.isAllowedHtmlUrl(rawHtmlUrl)) {
            rawHtmlUrl
        } else {
            "${UpdaterConfig.RELEASES_HTML_URL}/tag/$tagName"
        }

        return UpdateRelease(
            tagName = tagName,
            versionName = versionName,
            versionCode = versionCode,
            isPrerelease = isPrerelease,
            publishedAt = obj.optString("published_at", ""),
            releaseNotes = ReleaseNotesFormatter.format(rawBody),
            htmlUrl = htmlUrl,
            apkUrl = apkAsset.url,
            apkFileName = apkAsset.name,
            apkSizeBytes = apkAsset.sizeBytes,
            sha256SumsUrl = shaUrl,
        )
    }

    private data class ParsedAsset(
        val name: String,
        val url: String,
        val sizeBytes: Long,
    )

    private fun selectApkAsset(
        assets: JSONArray,
        supportedAbis: List<String>,
        debugMockBaseUrl: String?,
    ): ParsedAsset? {
        val candidates = ArrayList<ParsedAsset>()
        for (i in 0 until assets.length()) {
            val a = assets.optJSONObject(i) ?: continue
            val name = a.optString("name", "").trim()
            val url = a.optString("browser_download_url", "").trim()
            val size = a.optLong("size", -1L)
            if (!name.endsWith(".apk", ignoreCase = true)) continue
            if (!UpdateUrlPolicy.isAllowedDownloadUrl(url, debugMockBaseUrl)) continue
            if (!UpdateUrlPolicy.isValidApkSize(size)) continue
            candidates.add(ParsedAsset(name = name, url = url, sizeBytes = size))
        }
        if (candidates.isEmpty()) return null

        // 1. Exact ABI match in preference order (e.g. arm64-v8a)
        for (abi in supportedAbis) {
            val cleanAbi = abi.trim().lowercase(Locale.ROOT)
            if (cleanAbi.isEmpty()) continue
            candidates.firstOrNull {
                it.name.lowercase(Locale.ROOT).contains("-$cleanAbi.apk") ||
                    it.name.lowercase(Locale.ROOT).contains("_$cleanAbi.apk")
            }?.let { return it }
        }
        // 2. Universal fallback
        candidates.firstOrNull {
            it.name.lowercase(Locale.ROOT).contains("universal")
        }?.let { return it }

        // 3. Single ABI-agnostic APK (e.g. etched-0.4.2.apk)
        if (candidates.size == 1 && !candidates[0].name.contains("armeabi", ignoreCase = true) &&
            !candidates[0].name.contains("x86", ignoreCase = true)
        ) {
            return candidates[0]
        }
        return null
    }

    private fun findSha256SumsUrl(assets: JSONArray, debugMockBaseUrl: String?): String? {
        for (i in 0 until assets.length()) {
            val a = assets.optJSONObject(i) ?: continue
            val name = a.optString("name", "").trim()
            val url = a.optString("browser_download_url", "").trim()
            val size = a.optLong("size", 0L)
            if (name.equals("SHA256SUMS", ignoreCase = true) &&
                size in 1L..UpdaterConfig.MAX_SHA256_SUMS_BYTES.toLong() &&
                UpdateUrlPolicy.isAllowedDownloadUrl(url, debugMockBaseUrl)
            ) {
                return url
            }
        }
        return null
    }

    fun parseSha256Sums(content: String, targetFileName: String): String? {
        val hex64 = Regex("""^[0-9a-fA-F]{64}$""")
        for (line in content.lineSequence()) {
            val trimmed = line.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("#")) continue
            val parts = trimmed.split(Regex("""\s+"""), limit = 2)
            if (parts.size != 2) continue
            val hash = parts[0].trim()
            val file = parts[1].trim().removePrefix("*").substringAfterLast('/')
            if (file == targetFileName && hex64.matches(hash)) {
                return hash.lowercase(Locale.ROOT)
            }
        }
        return null
    }

    private fun extractVersionCode(name: String, body: String): Long? {
        VERSION_CODE_TAG_REGEX.find(name)?.groupValues?.getOrNull(1)?.toLongOrNull()?.let { return it }
        VERSION_CODE_TAG_REGEX.find(body)?.groupValues?.getOrNull(1)?.toLongOrNull()?.let { return it }
        return null
    }
}
