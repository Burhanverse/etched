// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser.updater

enum class UpdateChannel(val label: String) {
    STABLE("Stable"),
    BETA("Beta"),
}

object UpdaterConfig {
    const val PRODUCTION_APPLICATION_ID = "com.etched.browser"

    fun isUpdaterAllowedForApplicationId(
        buildFlagEnabled: Boolean,
        applicationId: String,
    ): Boolean = buildFlagEnabled && applicationId == PRODUCTION_APPLICATION_ID

    const val REPO_OWNER = "Burhanverse"
    const val REPO_NAME = "etched"
    const val RELEASES_API_URL = "https://api.github.com/repos/$REPO_OWNER/$REPO_NAME/releases?per_page=10"
    const val RELEASES_HTML_URL = "https://github.com/$REPO_OWNER/$REPO_NAME/releases"
    const val ALLOWED_DOWNLOAD_PREFIX = "https://github.com/$REPO_OWNER/$REPO_NAME/releases/download/"

    val ALLOWED_ASSET_HOSTS: Set<String> = setOf(
        "github.com",
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com",
        "github-releases.githubusercontent.com",
    )

    const val MAX_REDIRECTS = 3
    const val CONNECT_TIMEOUT_MS = 10_000
    const val READ_TIMEOUT_MS = 10_000
    const val MAX_API_RESPONSE_BYTES = 512 * 1024
    const val MAX_SHA256_SUMS_BYTES = 64 * 1024
    const val MAX_APK_BYTES = 300L * 1024L * 1024L
    const val CHECK_INTERVAL_MS = 24L * 60L * 60L * 1000L
    const val IDLE_DELAY_MS = 6_000L
    const val LAUNCH_CHECK_DELAY_MS = 3_000L
    const val LAUNCH_CACHE_TTL_MS = 60L * 60L * 1000L
    const val FOREGROUND_RECHECK_AWAY_MS = 30L * 60L * 1000L
    const val LAUNCH_TOAST_DURATION_MS = 8_000L
    const val DEFAULT_BACKOFF_MS = 60L * 60L * 1000L
    const val MAX_BACKOFF_MS = 24L * 60L * 60L * 1000L
    const val MIN_FREE_SPACE_BUFFER_BYTES = 32L * 1024L * 1024L
}

data class SemanticVersion(
    val major: Int,
    val minor: Int,
    val patch: Int,
    val prerelease: String? = null,
) : Comparable<SemanticVersion> {

    override fun compareTo(other: SemanticVersion): Int {
        if (major != other.major) return major.compareTo(other.major)
        if (minor != other.minor) return minor.compareTo(other.minor)
        if (patch != other.patch) return patch.compareTo(other.patch)
        if (prerelease == null && other.prerelease == null) return 0
        if (prerelease == null) return 1
        if (other.prerelease == null) return -1
        val aParts = prerelease.split('.')
        val bParts = other.prerelease.split('.')
        val maxLen = maxOf(aParts.size, bParts.size)
        for (i in 0 until maxLen) {
            val a = aParts.getOrNull(i) ?: return -1
            val b = bParts.getOrNull(i) ?: return 1
            val aNum = a.toIntOrNull()
            val bNum = b.toIntOrNull()
            val cmp = when {
                aNum != null && bNum != null -> aNum.compareTo(bNum)
                aNum != null -> -1 // numeric identifiers have lower precedence than non-numeric
                bNum != null -> 1
                else -> a.compareTo(b)
            }
            if (cmp != 0) return cmp
        }
        return 0
    }

    companion object {
        private val SEMVER_REGEX = Regex("""^v?(\d+)\.(\d+)(?:\.(\d+))?(?:-([0-9A-Za-z.-]+))?(?:\+.*)?$""")

        fun parse(raw: String?): SemanticVersion? {
            if (raw.isNullOrBlank()) return null
            val m = SEMVER_REGEX.matchEntire(raw.trim()) ?: return null
            val major = m.groupValues[1].toIntOrNull() ?: return null
            val minor = m.groupValues[2].toIntOrNull() ?: return null
            val patch = m.groupValues[3].takeIf { it.isNotEmpty() }?.toIntOrNull() ?: 0
            val pre = m.groupValues[4].takeIf { it.isNotEmpty() }
            return SemanticVersion(major, minor, patch, pre)
        }

        fun isNewer(
            candidateVersionName: String,
            candidateVersionCode: Long?,
            installedVersionName: String,
            installedVersionCode: Long,
        ): Boolean {
            val candVer = parse(candidateVersionName)
            val instVer = parse(installedVersionName)
            if (candVer != null && instVer != null) {
                val cmp = candVer.compareTo(instVer)
                if (cmp > 0) return true
                if (cmp < 0) return false
                // Same semver: only newer if candidate provides a strictly higher versionCode.
                return candidateVersionCode != null && candidateVersionCode > installedVersionCode
            }
            return candidateVersionCode != null && candidateVersionCode > installedVersionCode
        }
    }
}

data class UpdateRelease(
    val tagName: String,
    val versionName: String,
    val versionCode: Long?,
    val isPrerelease: Boolean,
    val publishedAt: String,
    val releaseNotes: String,
    val htmlUrl: String,
    val apkUrl: String,
    val apkFileName: String,
    val apkSizeBytes: Long,
    val sha256SumsUrl: String?,
)

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data class UpToDate(val checkedAtMs: Long) : UpdateState
    data class Available(val release: UpdateRelease) : UpdateState
    data class Downloading(
        val release: UpdateRelease,
        val bytesDownloaded: Long,
        val totalBytes: Long,
    ) : UpdateState {
        val progressFraction: Float
            get() = if (totalBytes > 0L) (bytesDownloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
    }

    data class Verifying(val release: UpdateRelease) : UpdateState
    data class ReadyToInstall(val release: UpdateRelease, val apkPath: String) : UpdateState
    data class Installing(val release: UpdateRelease) : UpdateState
    data class Error(
        val message: String,
        val release: UpdateRelease? = null,
        val releasePageUrl: String = UpdaterConfig.RELEASES_HTML_URL,
    ) : UpdateState
}
