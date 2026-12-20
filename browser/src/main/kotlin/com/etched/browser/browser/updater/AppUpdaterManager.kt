// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser.updater

import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.etched.browser.browser.BgExecutors
import com.etched.browser.browser.BrowserSettingsStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

class AppUpdaterManager(
    private val appContext: Context,
    private val updaterEnabled: Boolean,
    private val installedVersionName: String,
    private val installedVersionCode: Long,
    private val settingsStore: BrowserSettingsStore,
    private val isNetworkMetered: () -> Boolean,
    private val notifications: UpdateNotifications?,
    private val debugMockBaseUrlProvider: () -> String? = { null },
    private val onUnknownSourcesPermissionNeeded: () -> Unit = {},
    private val onRequestNotificationPermission: () -> Unit = {},
    private val onToast: (String) -> Unit = {},
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val prefs = appContext.getSharedPreferences("etched_updater", Context.MODE_PRIVATE)
    private val cache = UpdateCacheStore(prefs)
    private val supportedAbis = Build.SUPPORTED_ABIS.toList()
    private val checker = GitHubUpdateChecker(
        cache = cache,
        installedVersionName = installedVersionName,
        installedVersionCode = installedVersionCode,
        supportedAbis = supportedAbis,
        debugMockBaseUrlProvider = debugMockBaseUrlProvider,
    )
    private val downloader = UpdateDownloader(
        cacheDir = appContext.cacheDir,
        userAgent = "Etched/$installedVersionName",
        debugMockBaseUrlProvider = debugMockBaseUrlProvider,
    )
    private val verifier = ApkVerifier(AndroidApkInspector(appContext))

    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    private val _bannerRelease = MutableStateFlow<UpdateRelease?>(null)
    val bannerRelease: StateFlow<UpdateRelease?> = _bannerRelease.asStateFlow()

    private val _lastCheckedAtMs = MutableStateFlow(cache.lastCheckedAtMs)
    val lastCheckedAtMs: StateFlow<Long> = _lastCheckedAtMs.asStateFlow()

    private val _hasPendingUpdate = MutableStateFlow(false)
    val hasPendingUpdate: StateFlow<Boolean> = _hasPendingUpdate.asStateFlow()

    private val _showWhatsNewBanner = MutableStateFlow(false)
    val showWhatsNewBanner: StateFlow<Boolean> = _showWhatsNewBanner.asStateFlow()

    private val checkInFlight = AtomicBoolean(false)
    private val downloadInFlight = AtomicBoolean(false)
    private val cancelDownloadFlag = AtomicBoolean(false)
    private var idleScheduled = false
    private var waitingForUnknownSources = false

    fun onAppIdleAfterFirstFrame() {
        if (!updaterEnabled || idleScheduled) return
        idleScheduled = true
        mainHandler.postDelayed({
            if (!updaterEnabled) return@postDelayed
            val prevSeen = cache.lastSeenVersionCode
            if (prevSeen in 1L until installedVersionCode) {
                _showWhatsNewBanner.value = true
            }
            cache.lastSeenVersionCode = installedVersionCode

            BgExecutors.network.execute {
                // Keep any ready/partial cached file for the currently cached release so resume survives process death.
                val cachedRelease = cache.cachedJson?.let {
                    UpdateReleaseParser.parseLatestEligibleRelease(
                        jsonBody = it,
                        channel = settingsStore.state.value.updaterChannel,
                        supportedAbis = supportedAbis,
                        debugMockBaseUrl = debugMockBaseUrlProvider(),
                    )
                }
                val keepVer = if (cachedRelease != null &&
                    SemanticVersion.isNewer(
                        cachedRelease.versionName,
                        cachedRelease.versionCode,
                        installedVersionName,
                        installedVersionCode,
                    )
                ) {
                    cachedRelease.versionName
                } else {
                    null
                }
                downloader.cleanupStaleFiles(keepVersionName = keepVer)
                if (cachedRelease != null && keepVer != null) {
                    val file = downloader.targetFileFor(cachedRelease)
                    if (file.isFile && file.length() == cachedRelease.apkSizeBytes) {
                        val shaUrl = cachedRelease.sha256SumsUrl
                        val expectedSha = if (shaUrl != null) {
                            checker.fetchSha256Sums(shaUrl)?.let { content ->
                                UpdateReleaseParser.parseSha256Sums(content, cachedRelease.apkFileName)
                            }
                        } else {
                            null
                        }
                        val verified = (shaUrl == null || expectedSha != null) &&
                            verifier.verify(file, expectedSha, cachedRelease.apkSizeBytes) is ApkVerifyResult.Valid
                        if (verified) {
                            _hasPendingUpdate.value = true
                            _state.value = UpdateState.ReadyToInstall(cachedRelease, file.absolutePath)
                        } else {
                            file.delete()
                            if (cache.skippedVersion != cachedRelease.versionName) {
                                _hasPendingUpdate.value = true
                            }
                        }
                    } else if (cache.skippedVersion != cachedRelease.versionName) {
                        _hasPendingUpdate.value = true
                    }
                }
                maybeAutoCheckInternal()
            }
        }, UpdaterConfig.IDLE_DELAY_MS)
    }

    fun dismissWhatsNewBanner() {
        _showWhatsNewBanner.value = false
    }

    private fun maybeAutoCheckInternal() {
        val s = settingsStore.state.value
        val shouldCheck = UpdateScheduler.shouldAutoCheck(
            updaterEnabled = updaterEnabled,
            autoCheckSettingEnabled = s.updaterAutoCheckEnabled,
            allowMetered = s.updaterAllowMetered,
            isMeteredNetwork = isNetworkMetered(),
            lastCheckedAtMs = cache.lastCheckedAtMs,
            backoffUntilMs = cache.backoffUntilMs,
            nowMs = System.currentTimeMillis(),
        )
        if (shouldCheck) {
            checkForUpdates(manual = false)
        }
    }

    fun checkForUpdates(manual: Boolean) {
        if (!updaterEnabled) return
        if (!checkInFlight.compareAndSet(false, true)) return
        if (downloadInFlight.get()) {
            checkInFlight.set(false)
            return
        }
        if (manual) {
            _state.value = UpdateState.Checking
        }
        BgExecutors.network.execute {
            try {
                val channel = settingsStore.state.value.updaterChannel
                when (val outcome = checker.check(channel = channel, manual = manual)) {
                    is CheckOutcome.UpdateFound -> {
                        _lastCheckedAtMs.value = outcome.checkedAtMs
                        val rel = outcome.release
                        val file = downloader.targetFileFor(rel)
                        if (file.isFile && file.length() == rel.apkSizeBytes) {
                            _hasPendingUpdate.value = true
                            _state.value = UpdateState.ReadyToInstall(rel, file.absolutePath)
                        } else {
                            _hasPendingUpdate.value = cache.skippedVersion != rel.versionName
                            _state.value = UpdateState.Available(rel)
                        }
                        if (!manual && UpdateScheduler.shouldShowBanner(
                                releaseVersion = rel.versionName,
                                skippedVersion = cache.skippedVersion,
                                lastBannerVersion = cache.lastBannerVersion,
                                lastBannerShownAtMs = cache.lastBannerShownAtMs,
                                nowMs = outcome.checkedAtMs,
                                uiBlocked = false,
                            )
                        ) {
                            _bannerRelease.value = rel
                        }
                    }
                    is CheckOutcome.UpToDate -> {
                        _lastCheckedAtMs.value = outcome.checkedAtMs
                        _hasPendingUpdate.value = false
                        _bannerRelease.value = null
                        if (manual) {
                            _state.value = UpdateState.UpToDate(outcome.checkedAtMs)
                        }
                    }
                    is CheckOutcome.RateLimited -> {
                        if (manual) {
                            _state.value = UpdateState.Error("GitHub rate limit reached. Try again later.")
                        }
                    }
                    is CheckOutcome.Failed -> {
                        if (manual) {
                            _state.value = UpdateState.Error(outcome.message)
                        }
                    }
                }
            } finally {
                checkInFlight.set(false)
            }
        }
    }

    fun markBannerShown(versionName: String) {
        cache.lastBannerVersion = versionName
        cache.lastBannerShownAtMs = System.currentTimeMillis()
    }

    fun dismissBanner(markShown: Boolean = true) {
        val current = _bannerRelease.value
        if (markShown && current != null) {
            markBannerShown(current.versionName)
        }
        _bannerRelease.value = null
    }

    fun skipVersion(release: UpdateRelease) {
        cache.skippedVersion = release.versionName
        _hasPendingUpdate.value = false
        _bannerRelease.value = null
        _state.value = UpdateState.Idle
    }

    fun startDownload(release: UpdateRelease) {
        if (!updaterEnabled) return
        if (!downloadInFlight.compareAndSet(false, true)) return
        cancelDownloadFlag.set(false)
        _bannerRelease.value = null
        onRequestNotificationPermission()
        _state.value = UpdateState.Downloading(release, 0L, release.apkSizeBytes)

        BgExecutors.network.execute {
            try {
                var lastNotifPercent = -1
                val outcome = downloader.download(release, cancelDownloadFlag) { done, total ->
                    _state.value = UpdateState.Downloading(release, done, total)
                    val pct = if (total > 0L) ((done * 100L) / total).toInt() else 0
                    if (pct != lastNotifPercent && (pct % 5 == 0 || pct == 100)) {
                        lastNotifPercent = pct
                        notifications?.showProgress(release.versionName, done, total)
                    }
                }
                when (outcome) {
                    is DownloadOutcome.Cancelled -> {
                        notifications?.cancel()
                        _state.value = UpdateState.Available(release)
                    }
                    is DownloadOutcome.Failed -> {
                        notifications?.cancel()
                        _state.value = UpdateState.Error(
                            message = outcome.message,
                            release = release,
                            releasePageUrl = release.htmlUrl,
                        )
                    }
                    is DownloadOutcome.Completed -> {
                        verifyDownloadedFile(release, outcome.file)
                    }
                }
            } finally {
                downloadInFlight.set(false)
            }
        }
    }

    fun cancelDownload() {
        cancelDownloadFlag.set(true)
    }

    private fun verifyDownloadedFile(release: UpdateRelease, file: File) {
        _state.value = UpdateState.Verifying(release)
        val shaUrl = release.sha256SumsUrl
        val expectedSha = shaUrl?.let { url ->
            checker.fetchSha256Sums(url)?.let { content ->
                UpdateReleaseParser.parseSha256Sums(content, release.apkFileName)
            }
        }
        if (shaUrl != null && expectedSha == null) {
            notifications?.cancel()
            file.delete()
            _state.value = UpdateState.Error(
                message = "Could not verify release checksum",
                release = release,
                releasePageUrl = release.htmlUrl,
            )
            return
        }
        when (val result = verifier.verify(file, expectedSha, release.apkSizeBytes)) {
            is ApkVerifyResult.Valid -> {
                _hasPendingUpdate.value = true
                notifications?.showReadyToInstall(release.versionName)
                _state.value = UpdateState.ReadyToInstall(release, file.absolutePath)
            }
            is ApkVerifyResult.Invalid -> {
                notifications?.cancel()
                _state.value = UpdateState.Error(
                    message = result.reason,
                    release = release,
                    releasePageUrl = release.htmlUrl,
                )
            }
        }
    }

    fun installReadyApk() {
        val current = _state.value as? UpdateState.ReadyToInstall ?: return
        val file = File(current.apkPath)
        if (!file.isFile) {
            _state.value = UpdateState.Available(current.release)
            return
        }
        if (!UpdateInstaller.canRequestPackageInstalls(appContext)) {
            waitingForUnknownSources = true
            onUnknownSourcesPermissionNeeded()
            return
        }
        waitingForUnknownSources = false
        _state.value = UpdateState.Installing(current.release)
        notifications?.cancel()
        UpdateInstaller.installApk(appContext, file) { success, message ->
            mainHandler.post {
                if (success) {
                    file.delete()
                    _hasPendingUpdate.value = false
                    _state.value = UpdateState.Idle
                } else {
                    _state.value = UpdateState.Error(
                        message = message ?: "Installation failed.",
                        release = current.release,
                        releasePageUrl = current.release.htmlUrl,
                    )
                }
            }
        }
    }

    fun onHostResumed() {
        if (waitingForUnknownSources && UpdateInstaller.canRequestPackageInstalls(appContext)) {
            waitingForUnknownSources = false
            installReadyApk()
        }
    }

    fun destroy() {
        mainHandler.removeCallbacksAndMessages(null)
        cancelDownloadFlag.set(true)
        UpdateInstaller.clearCallback()
    }
}
