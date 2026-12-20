// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser.updater

import android.content.SharedPreferences
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit

object UpdateScheduler {
    fun shouldAutoCheck(
        updaterEnabled: Boolean,
        autoCheckSettingEnabled: Boolean,
        allowMetered: Boolean,
        isMeteredNetwork: Boolean,
        lastCheckedAtMs: Long,
        backoffUntilMs: Long,
        nowMs: Long,
    ): Boolean {
        if (!updaterEnabled || !autoCheckSettingEnabled) return false
        if (isMeteredNetwork && !allowMetered) return false
        if (nowMs < backoffUntilMs) return false
        if (lastCheckedAtMs > 0L && (nowMs - lastCheckedAtMs) < UpdaterConfig.CHECK_INTERVAL_MS) {
            return false
        }
        return true
    }

    fun shouldShowBanner(
        releaseVersion: String,
        skippedVersion: String?,
        lastBannerVersion: String?,
        lastBannerShownAtMs: Long,
        nowMs: Long,
        uiBlocked: Boolean,
    ): Boolean {
        if (uiBlocked) return false
        if (!skippedVersion.isNullOrBlank() && skippedVersion == releaseVersion) return false
        if (lastBannerVersion == releaseVersion &&
            lastBannerShownAtMs > 0L &&
            (nowMs - lastBannerShownAtMs) < UpdaterConfig.CHECK_INTERVAL_MS
        ) {
            return false
        }
        return true
    }

    fun parseRateLimitBackoffMs(
        retryAfterHeader: String?,
        rateLimitResetEpochSecHeader: String?,
        nowMs: Long,
    ): Long {
        retryAfterHeader?.trim()?.toLongOrNull()?.let { seconds ->
            return (seconds.coerceAtLeast(1L) * 1000L).coerceAtMost(UpdaterConfig.MAX_BACKOFF_MS)
        }
        rateLimitResetEpochSecHeader?.trim()?.toLongOrNull()?.let { resetEpochSec ->
            val delta = TimeUnit.SECONDS.toMillis(resetEpochSec) - nowMs
            if (delta > 0L) {
                return delta.coerceAtMost(UpdaterConfig.MAX_BACKOFF_MS)
            }
        }
        return UpdaterConfig.DEFAULT_BACKOFF_MS
    }
}

class UpdateCacheStore(private val prefs: SharedPreferences) {
    var etag: String?
        get() = prefs.getString("etag", null)
        set(value) = prefs.edit().putString("etag", value).apply()

    var cachedJson: String?
        get() = prefs.getString("cached_json", null)
        set(value) = prefs.edit().putString("cached_json", value).apply()

    var lastCheckedAtMs: Long
        get() = prefs.getLong("last_checked_ms", 0L)
        set(value) = prefs.edit().putLong("last_checked_ms", value).apply()

    var backoffUntilMs: Long
        get() = prefs.getLong("backoff_until_ms", 0L)
        set(value) = prefs.edit().putLong("backoff_until_ms", value).apply()

    var skippedVersion: String?
        get() = prefs.getString("skipped_version", null)
        set(value) = prefs.edit().putString("skipped_version", value).apply()

    var lastBannerVersion: String?
        get() = prefs.getString("last_banner_version", null)
        set(value) = prefs.edit().putString("last_banner_version", value).apply()

    var lastBannerShownAtMs: Long
        get() = prefs.getLong("last_banner_shown_ms", 0L)
        set(value) = prefs.edit().putLong("last_banner_shown_ms", value).apply()

    var lastSeenVersionCode: Long
        get() = prefs.getLong("last_seen_version_code", -1L)
        set(value) = prefs.edit().putLong("last_seen_version_code", value).apply()
}

sealed interface CheckOutcome {
    data class UpdateFound(val release: UpdateRelease, val checkedAtMs: Long) : CheckOutcome
    data class UpToDate(val checkedAtMs: Long) : CheckOutcome
    data class RateLimited(val retryAtMs: Long) : CheckOutcome
    data class Failed(val message: String) : CheckOutcome
}

class GitHubUpdateChecker(
    private val cache: UpdateCacheStore,
    private val installedVersionName: String,
    private val installedVersionCode: Long,
    private val supportedAbis: List<String>,
    private val debugMockBaseUrlProvider: () -> String? = { null },
    private val clockMs: () -> Long = { System.currentTimeMillis() },
) {
    fun check(channel: UpdateChannel, manual: Boolean): CheckOutcome {
        val now = clockMs()
        if (!manual && now < cache.backoffUntilMs) {
            return CheckOutcome.RateLimited(cache.backoffUntilMs)
        }
        val mockBase = debugMockBaseUrlProvider()?.takeIf { it.isNotBlank() }
        val apiUrl = if (mockBase != null) {
            "${mockBase.trimEnd('/')}/repos/${UpdaterConfig.REPO_OWNER}/${UpdaterConfig.REPO_NAME}/releases"
        } else {
            UpdaterConfig.RELEASES_API_URL
        }
        if (!UpdateUrlPolicy.isAllowedApiUrl(apiUrl, mockBase)) {
            return CheckOutcome.Failed("Invalid update source")
        }

        val conn = (URL(apiUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = UpdaterConfig.CONNECT_TIMEOUT_MS
            readTimeout = UpdaterConfig.READ_TIMEOUT_MS
            useCaches = false
            instanceFollowRedirects = false
            setRequestProperty("User-Agent", "Etched/$installedVersionName")
            setRequestProperty("Accept", "application/vnd.github+json")
            cache.etag?.takeIf { it.isNotBlank() }?.let { setRequestProperty("If-None-Match", it) }
        }
        return try {
            val code = conn.responseCode
            when (code) {
                HttpURLConnection.HTTP_NOT_MODIFIED -> {
                    cache.lastCheckedAtMs = now
                    val cached = cache.cachedJson
                    if (cached != null) {
                        evaluateJson(cached, channel, now, mockBase)
                    } else {
                        CheckOutcome.UpToDate(now)
                    }
                }
                in 200..299 -> {
                    val body = readCapped(conn.inputStream, UpdaterConfig.MAX_API_RESPONSE_BYTES)
                        ?: return CheckOutcome.Failed("Update response too large")
                    cache.etag = conn.getHeaderField("ETag")?.trim()
                    cache.cachedJson = body
                    cache.lastCheckedAtMs = now
                    cache.backoffUntilMs = 0L
                    evaluateJson(body, channel, now, mockBase)
                }
                403, 429 -> {
                    val backoffMs = UpdateScheduler.parseRateLimitBackoffMs(
                        retryAfterHeader = conn.getHeaderField("Retry-After"),
                        rateLimitResetEpochSecHeader = conn.getHeaderField("X-RateLimit-Reset"),
                        nowMs = now,
                    )
                    val until = now + backoffMs
                    cache.backoffUntilMs = until
                    CheckOutcome.RateLimited(until)
                }
                else -> CheckOutcome.Failed("Server returned HTTP $code")
            }
        } catch (t: Throwable) {
            CheckOutcome.Failed(t.message ?: "Network error")
        } finally {
            conn.disconnect()
        }
    }

    private fun evaluateJson(
        json: String,
        channel: UpdateChannel,
        now: Long,
        mockBase: String?,
    ): CheckOutcome {
        val candidate = UpdateReleaseParser.parseLatestEligibleRelease(
            jsonBody = json,
            channel = channel,
            supportedAbis = supportedAbis,
            debugMockBaseUrl = mockBase,
        ) ?: return CheckOutcome.UpToDate(now)

        val isNewer = SemanticVersion.isNewer(
            candidateVersionName = candidate.versionName,
            candidateVersionCode = candidate.versionCode,
            installedVersionName = installedVersionName,
            installedVersionCode = installedVersionCode,
        )
        return if (isNewer) {
            CheckOutcome.UpdateFound(candidate, now)
        } else {
            CheckOutcome.UpToDate(now)
        }
    }

    fun fetchSha256Sums(url: String): String? {
        val mockBase = debugMockBaseUrlProvider()?.takeIf { it.isNotBlank() }
        var current = url
        var redirects = 0
        while (true) {
            val allowed = if (redirects == 0) {
                UpdateUrlPolicy.isAllowedDownloadUrl(current, mockBase)
            } else {
                UpdateUrlPolicy.isAllowedRedirectTarget(current, mockBase)
            }
            if (!allowed) return null
            val conn = (URL(current).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = UpdaterConfig.CONNECT_TIMEOUT_MS
                readTimeout = UpdaterConfig.READ_TIMEOUT_MS
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", "Etched/$installedVersionName")
            }
            try {
                val code = conn.responseCode
                if (code in 300..399) {
                    if (redirects >= UpdaterConfig.MAX_REDIRECTS) return null
                    val loc = conn.getHeaderField("Location")?.trim() ?: return null
                    current = URL(URL(current), loc).toString()
                    redirects++
                    continue
                }
                if (code !in 200..299) return null
                return readCapped(conn.inputStream, UpdaterConfig.MAX_SHA256_SUMS_BYTES)
            } catch (_: Throwable) {
                return null
            } finally {
                conn.disconnect()
            }
        }
    }

    private fun readCapped(input: InputStream, maxBytes: Int): String? {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        input.use { stream ->
            while (true) {
                val read = stream.read(buf)
                if (read <= 0) break
                total += read
                if (total > maxBytes) return null
                out.write(buf, 0, read)
            }
        }
        return out.toString(Charsets.UTF_8.name())
    }
}
