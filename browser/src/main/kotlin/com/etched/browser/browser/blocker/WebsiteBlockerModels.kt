// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Category list definitions adapted from ClintGecko (https://github.com/jhaiian/ClintGecko, fb31510), GPL-3.0
// Blocklists provided by HaGeZi DNS Blocklists (https://github.com/hagezi/dns-blocklists), GPL-3.0

package com.etched.browser.browser.blocker

import com.etched.browser.engineapi.DEFAULT_PROFILE_ID
import org.json.JSONArray
import org.json.JSONObject

enum class WebsiteBlockerCategoryId(
    val id: String,
    val label: String,
    val summary: String,
    val downloadUrl: String,
) {
    GAMBLING(
        id = "gambling",
        label = "Gambling",
        summary = "Betting, casino, and lottery sites",
        downloadUrl = "$HAGEZI_BASE/gambling-onlydomains.txt",
    ),
    MALWARE(
        id = "malware",
        label = "Malware & threat intelligence",
        summary = "Malware, phishing, and command servers",
        downloadUrl = "$HAGEZI_BASE/tif-onlydomains.txt",
    ),
    PIRACY(
        id = "piracy",
        label = "Piracy",
        summary = "Warez and copyright-infringing sites",
        downloadUrl = "$HAGEZI_BASE/anti.piracy-onlydomains.txt",
    ),
    PORN(
        id = "porn",
        label = "Adult content",
        summary = "Explicit and NSFW domains",
        downloadUrl = "$HAGEZI_BASE/nsfw-onlydomains.txt",
    ),
    SCAM(
        id = "scam",
        label = "Scams & fake sites",
        summary = "Fake shops, crypto scams, and fraud",
        downloadUrl = "$HAGEZI_BASE/fake-onlydomains.txt",
    ),
    SOCIAL(
        id = "social",
        label = "Social media",
        summary = "Major social networks and feeds",
        downloadUrl = "$HAGEZI_BASE/social-onlydomains.txt",
    ),
    ;

    companion object {
        fun byId(id: String): WebsiteBlockerCategoryId? =
            entries.firstOrNull { it.id == id }
    }
}

private const val HAGEZI_BASE = "https://raw.githubusercontent.com/hagezi/dns-blocklists/main/wildcard"

data class WebsiteBlockerCategoryMeta(
    val id: WebsiteBlockerCategoryId,
    val isDownloaded: Boolean = false,
    val downloadedAtMs: Long = 0L,
    val domainCount: Long = 0L,
    val fileSizeBytes: Long = 0L,
    val etag: String? = null,
    val lastModified: String? = null,
    val lastError: String? = null,
)

data class WebsiteBlockerProfileConfig(
    val enabled: Boolean = false,
    val enabledCategories: Set<String> = emptySet(),
    val customBlockedSites: List<String> = emptyList(),
)

data class WebsiteBlockerConfig(
    val profiles: Map<String, WebsiteBlockerProfileConfig> = emptyMap(),
    val categoryMeta: Map<String, WebsiteBlockerCategoryMeta> = emptyMap(),
) {
    fun forProfile(profileId: String): WebsiteBlockerProfileConfig {
        val pid = profileId.trim().ifBlank { DEFAULT_PROFILE_ID }
        return profiles[pid] ?: WebsiteBlockerProfileConfig()
    }

    fun updateProfile(
        profileId: String,
        transform: (WebsiteBlockerProfileConfig) -> WebsiteBlockerProfileConfig,
    ): WebsiteBlockerConfig {
        val pid = profileId.trim().ifBlank { DEFAULT_PROFILE_ID }
        val updated = transform(forProfile(pid))
        return copy(profiles = profiles + (pid to updated))
    }

    fun allEnabledCategories(): Set<WebsiteBlockerCategoryId> =
        profiles.values
            .filter { it.enabled }
            .flatMap { it.enabledCategories }
            .mapNotNull { WebsiteBlockerCategoryId.byId(it) }
            .toSet()

    fun encodeJson(): String {
        val root = JSONObject()
        val profObj = JSONObject()
        profiles.forEach { (pid, cfg) ->
            profObj.put(
                pid,
                JSONObject().apply {
                    put("enabled", cfg.enabled)
                    put("categories", JSONArray(cfg.enabledCategories.sorted()))
                    put("customSites", JSONArray(cfg.customBlockedSites))
                },
            )
        }
        root.put("profiles", profObj)
        val metaObj = JSONObject()
        categoryMeta.forEach { (id, meta) ->
            metaObj.put(
                id,
                JSONObject().apply {
                    put("downloaded", meta.isDownloaded)
                    put("downloadedAtMs", meta.downloadedAtMs)
                    put("domainCount", meta.domainCount)
                    put("fileSizeBytes", meta.fileSizeBytes)
                    if (!meta.etag.isNullOrBlank()) put("etag", meta.etag)
                    if (!meta.lastModified.isNullOrBlank()) put("lastModified", meta.lastModified)
                    if (!meta.lastError.isNullOrBlank()) put("lastError", meta.lastError)
                },
            )
        }
        root.put("categoryMeta", metaObj)
        return root.toString()
    }

    companion object {
        fun decodeJson(raw: String): WebsiteBlockerConfig {
            if (raw.isBlank()) return WebsiteBlockerConfig()
            return runCatching {
                val root = JSONObject(raw)
                val profiles = LinkedHashMap<String, WebsiteBlockerProfileConfig>()
                root.optJSONObject("profiles")?.let { profObj ->
                    val keys = profObj.keys()
                    while (keys.hasNext()) {
                        val pid = keys.next()
                        val item = profObj.optJSONObject(pid) ?: continue
                        val cats = LinkedHashSet<String>()
                        item.optJSONArray("categories")?.let { arr ->
                            for (i in 0 until arr.length()) {
                                val id = arr.optString(i)
                                if (WebsiteBlockerCategoryId.byId(id) != null) cats.add(id)
                            }
                        }
                        val custom = ArrayList<String>()
                        item.optJSONArray("customSites")?.let { arr ->
                            for (i in 0 until arr.length()) {
                                WebsiteBlockerPolicy.normalizeDomainInput(arr.optString(i))?.let { custom.add(it) }
                            }
                        }
                        profiles[pid] = WebsiteBlockerProfileConfig(
                            enabled = item.optBoolean("enabled", false),
                            enabledCategories = cats,
                            customBlockedSites = custom.distinct(),
                        )
                    }
                }
                val metaMap = LinkedHashMap<String, WebsiteBlockerCategoryMeta>()
                root.optJSONObject("categoryMeta")?.let { metaObj ->
                    val keys = metaObj.keys()
                    while (keys.hasNext()) {
                        val id = keys.next()
                        val cat = WebsiteBlockerCategoryId.byId(id) ?: continue
                        val item = metaObj.optJSONObject(id) ?: continue
                        metaMap[id] = WebsiteBlockerCategoryMeta(
                            id = cat,
                            isDownloaded = item.optBoolean("downloaded", false),
                            downloadedAtMs = item.optLong("downloadedAtMs", 0L),
                            domainCount = item.optLong("domainCount", 0L),
                            fileSizeBytes = item.optLong("fileSizeBytes", 0L),
                            etag = item.optString("etag").takeIf { it.isNotBlank() },
                            lastModified = item.optString("lastModified").takeIf { it.isNotBlank() },
                            lastError = item.optString("lastError").takeIf { it.isNotBlank() },
                        )
                    }
                }
                WebsiteBlockerConfig(profiles = profiles, categoryMeta = metaMap)
            }.getOrDefault(WebsiteBlockerConfig())
        }
    }
}

data class WebsiteBlockerUiState(
    val config: WebsiteBlockerConfig = WebsiteBlockerConfig(),
    val updatingCategoryIds: Set<String> = emptySet(),
    val nativeReady: Boolean = false,
)

object WebsiteBlockerPolicy {
    fun normalizeDomainInput(raw: String): String? {
        var s = raw.trim().lowercase()
        if (s.startsWith("https://")) s = s.removePrefix("https://")
        if (s.startsWith("http://")) s = s.removePrefix("http://")
        s = s.substringBefore('/').substringBefore('?').substringBefore('#')
        s = s.substringAfterLast('@')
        s = if (s.startsWith("[")) {
            return null
        } else {
            s.substringBefore(':')
        }
        s = s.removePrefix("*.").removePrefix("www.").trimEnd('.')
        if (s.isEmpty() || !s.contains('.')) return null
        if (s.startsWith('.') || s.startsWith('-') || s.endsWith('-') || s.contains("..")) return null
        if (!s.all { it.isLetterOrDigit() || it == '.' || it == '-' }) return null
        return s
    }

    fun extractHost(url: String): String? {
        val lower = url.trim().lowercase()
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) return null
        return normalizeDomainInput(url)
    }

    fun matchesCustomSite(host: String, customSites: Collection<String>): Boolean {
        val normalized = normalizeDomainInput(host) ?: return false
        if (normalized in customSites) return true
        var cur = normalized
        while (true) {
            val dot = cur.indexOf('.')
            if (dot < 0) break
            val suffix = cur.substring(dot + 1)
            if (!suffix.contains('.')) break
            if (suffix in customSites) return true
            cur = suffix
        }
        return false
    }

    fun isAllowedDownloadUrl(url: String): Boolean =
        com.etched.browser.browser.RemoteFilterFetcher.isValidHttpsUrl(url)
}
