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
import java.util.concurrent.atomic.AtomicInteger

class AppUpdaterManager(
    private val appContext: Context,
    private val updaterEnabled: Boolean,
    private val installedVersionName: String,
    private val installedVersionCode: Long,
    private val settingsStore: BrowserSettingsStore,
    private val isNetworkMetered: () -> Boolean,
    private val notifications: UpdateNotifications?,
    private val debugMockBaseUrlProvider: () -> String? = { null },
    private val launchCoordinator: LaunchUpdateCoordinator = LaunchUpdateSessionState.instance,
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

    private val _launchToastRelease = MutableStateFlow<UpdateRelease?>(null)
    val launchToastRelease: StateFlow<UpdateRelease?> = _launchToastRelease.asStateFlow()

    private val _skippedVersionFlow = MutableStateFlow(cache.skippedVersion)
    val skippedVersionFlow: StateFlow<String?> = _skippedVersionFlow.asStateFlow()

    private val _isFirstLaunchFreshInstall = MutableStateFlow(false)
    val isFirstLaunchFreshInstall: StateFlow<Boolean> = _isFirstLaunchFreshInstall.asStateFlow()

    private val checkInFlight = AtomicBoolean(false)
    private val manualCheckRequestedWhileInFlight = AtomicBoolean(false)
    private val downloadInFlight = AtomicBoolean(false)
    private val cancelDownloadFlag = AtomicBoolean(false)
    private val networkCheckCounter = AtomicInteger(0)
    private var idleScheduled = false
    private var firstFrameIdleCompleted = false
    private var pendingLaunchRunnable: Runnable? = null
    private var waitingForUnknownSources = false

    val networkCheckCountForTest: Int
        get() = networkCheckCounter.get()

    val launchShownThisLaunch: Boolean
        get() = launchCoordinator.shownThisLaunch

    val launchDismissedThisSession: Boolean
        get() = launchCoordinator.dismissedThisSession

    fun onAppIdleAfterFirstFrame() {
        if (!updaterEnabled || idleScheduled) return
        idleScheduled = true
        val task = Runnable {
            pendingLaunchRunnable = null
            if (!updaterEnabled) return@Runnable
            val prevSeen = cache.lastSeenVersionCode
            val freshInstall = launchCoordinator.resolveFreshInstallFlag(prevSeen < 0L)
            _isFirstLaunchFreshInstall.value = freshInstall
            if (prevSeen in 1L until installedVersionCode) {
                _showWhatsNewBanner.value = true
            }
            cache.lastSeenVersionCode = installedVersionCode

            BgExecutors.network.execute {
                try {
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
                } catch (_: Throwable) {
                    // Never wedge launch checks if cache inspection fails.
                } finally {
                    firstFrameIdleCompleted = true
                }
                triggerLaunchCheckInternal()
            }
        }
        pendingLaunchRunnable = task
        mainHandler.postDelayed(task, UpdaterConfig.LAUNCH_CHECK_DELAY_MS)
    }

    fun onAppBackgrounded(isChangingConfigurations: Boolean) {
        if (!isChangingConfigurations) {
            pendingLaunchRunnable?.let { mainHandler.removeCallbacks(it) }
            pendingLaunchRunnable = null
            if (LaunchCheckFlightPolicy.shouldResetIdleScheduleOnBackground(
                    isChangingConfigurations = false,
                    firstFrameIdleCompleted = firstFrameIdleCompleted,
                )
            ) {
                idleScheduled = false
            }
        }
        launchCoordinator.onAppBackgrounded(isChangingConfigurations = isChangingConfigurations)
    }

    fun onAppForegrounded() {
        if (!updaterEnabled) return
        if (LaunchCheckFlightPolicy.shouldRunIdleOnForeground(updaterEnabled, firstFrameIdleCompleted)) {
            onAppIdleAfterFirstFrame()
            return
        }
        if (!launchCoordinator.shouldRecheckOnForeground()) return
        pendingLaunchRunnable?.let { mainHandler.removeCallbacks(it) }
        val task = Runnable {
            pendingLaunchRunnable = null
            if (!updaterEnabled) return@Runnable
            BgExecutors.network.execute {
                triggerLaunchCheckInternal()
            }
        }
        pendingLaunchRunnable = task
        mainHandler.postDelayed(task, UpdaterConfig.LAUNCH_CHECK_DELAY_MS)
    }

    fun dismissWhatsNewBanner() {
        _showWhatsNewBanner.value = false
    }

    private fun triggerLaunchCheckInternal() {
        val s = settingsStore.state.value
        val decision = launchCoordinator.evaluateLaunchCheck(
            updaterEnabled = updaterEnabled,
            notifyOnLaunch = s.updaterNotifyOnLaunch,
            autoCheckEnabled = s.updaterAutoCheckEnabled,
            onboardingCompleted = s.onboardingCompleted,
            isFirstLaunchAfterFreshInstall = _isFirstLaunchFreshInstall.value,
            allowMetered = s.updaterAllowMetered,
            isMeteredNetwork = isNetworkMetered(),
            lastCheckedAtMs = cache.lastCheckedAtMs,
            backoffUntilMs = cache.backoffUntilMs,
            hasCachedJson = !cache.cachedJson.isNullOrBlank(),
        )
        when (decision) {
            LaunchCheckDecision.SKIP -> return
            LaunchCheckDecision.USE_CACHE -> {
                launchCoordinator.markCheckStarted()
                val cachedRel = cache.cachedJson?.let {
                    UpdateReleaseParser.parseLatestEligibleRelease(
                        jsonBody = it,
                        channel = s.updaterChannel,
                        supportedAbis = supportedAbis,
                        debugMockBaseUrl = debugMockBaseUrlProvider(),
                    )
                }
                if (cachedRel != null &&
                    SemanticVersion.isNewer(
                        cachedRel.versionName,
                        cachedRel.versionCode,
                        installedVersionName,
                        installedVersionCode,
                    )
                ) {
                    val skipped = cache.skippedVersion == cachedRel.versionName
                    _hasPendingUpdate.value = !skipped
                    if (_state.value is UpdateState.Idle) {
                        _state.value = UpdateState.Available(cachedRel)
                    }
                    if (!skipped && !launchCoordinator.hasShownOrDismissedThisLaunch()) {
                        _launchToastRelease.value = cachedRel
                    }
                }
            }
            LaunchCheckDecision.FETCH_NETWORK -> {
                launchCoordinator.markCheckStarted()
                checkForUpdates(manual = false, forLaunchToast = true)
            }
        }
    }

    fun checkForUpdates(manual: Boolean, forLaunchToast: Boolean = false) {
        if (!updaterEnabled) return
        if (!checkInFlight.compareAndSet(false, true)) {
            if (manual && !downloadInFlight.get()) {
                manualCheckRequestedWhileInFlight.set(true)
                _state.value = UpdateState.Checking
            }
            return
        }
        if (downloadInFlight.get()) {
            manualCheckRequestedWhileInFlight.set(false)
            checkInFlight.set(false)
            return
        }
        if (manual) {
            manualCheckRequestedWhileInFlight.set(false)
            _state.value = UpdateState.Checking
        }
        BgExecutors.network.execute {
            try {
                networkCheckCounter.incrementAndGet()
                val channel = settingsStore.state.value.updaterChannel
                val outcome = checker.check(channel = channel, manual = manual)
                val effectiveManual = LaunchCheckFlightPolicy.resolveEffectiveManual(
                    manual = manual,
                    coalescedManual = manualCheckRequestedWhileInFlight.getAndSet(false),
                )
                when (outcome) {
                    is CheckOutcome.UpdateFound -> {
                        _lastCheckedAtMs.value = outcome.checkedAtMs
                        val rel = outcome.release
                        val file = downloader.targetFileFor(rel)
                        val isSkipped = cache.skippedVersion == rel.versionName
                        if (file.isFile && file.length() == rel.apkSizeBytes) {
                            _hasPendingUpdate.value = true
                            _state.value = UpdateState.ReadyToInstall(rel, file.absolutePath)
                        } else {
                            _hasPendingUpdate.value = !isSkipped
                            _state.value = UpdateState.Available(rel)
                        }
                        if (!effectiveManual && !isSkipped && forLaunchToast && !launchCoordinator.hasShownOrDismissedThisLaunch()) {
                            _launchToastRelease.value = rel
                        } else if (!effectiveManual && !forLaunchToast && UpdateScheduler.shouldShowBanner(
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
                        _launchToastRelease.value = null
                        if (effectiveManual) {
                            _state.value = UpdateState.UpToDate(outcome.checkedAtMs)
                        }
                    }
                    is CheckOutcome.RateLimited -> {
                        if (!effectiveManual) {
                            launchCoordinator.markCheckFailed()
                        } else {
                            _state.value = UpdateState.Error("GitHub rate limit reached. Try again later.")
                        }
                    }
                    is CheckOutcome.Failed -> {
                        if (!effectiveManual) {
                            launchCoordinator.markCheckFailed()
                        } else {
                            _state.value = UpdateState.Error(outcome.message)
                        }
                    }
                }
            } finally {
                manualCheckRequestedWhileInFlight.set(false)
                checkInFlight.set(false)
            }
        }
    }

    fun markLaunchToastShown() {
        launchCoordinator.markToastShown()
        _launchToastRelease.value = null
    }

    fun consumeLaunchToast(dismissed: Boolean) {
        _launchToastRelease.value = null
        if (dismissed) {
            launchCoordinator.markToastDismissed()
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
        _skippedVersionFlow.value = release.versionName
        _hasPendingUpdate.value = false
        _bannerRelease.value = null
        _launchToastRelease.value = null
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
