// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser.updater

enum class LaunchCheckDecision {
    SKIP,
    USE_CACHE,
    FETCH_NETWORK,
}

enum class LaunchToastDisplayAction {
    SHOW,
    QUEUE_BEHIND_TOAST,
    SUPPRESS_DROP,
}

data class LaunchUpdateUiContext(
    val updaterEnabled: Boolean,
    val notifyOnLaunch: Boolean,
    val onboardingCompleted: Boolean,
    val isFirstLaunchAfterFreshInstall: Boolean,
    val releaseVersion: String?,
    val skippedVersion: String?,
    val shownThisLaunch: Boolean,
    val dismissedThisSession: Boolean,
    val isFullscreenVideo: Boolean,
    val isInPipMode: Boolean,
    val imeVisible: Boolean,
    val isTabOverviewActive: Boolean,
    val hasBlockingOverlay: Boolean,
    val hasActiveOtherToast: Boolean,
)

object LaunchUpdateToastPolicy {
    fun evaluate(ctx: LaunchUpdateUiContext): LaunchToastDisplayAction {
        if (!ctx.updaterEnabled ||
            !ctx.notifyOnLaunch ||
            !ctx.onboardingCompleted ||
            ctx.isFirstLaunchAfterFreshInstall ||
            ctx.releaseVersion.isNullOrBlank() ||
            ctx.skippedVersion == ctx.releaseVersion ||
            ctx.shownThisLaunch ||
            ctx.dismissedThisSession ||
            ctx.isFullscreenVideo ||
            ctx.isInPipMode ||
            ctx.imeVisible ||
            ctx.isTabOverviewActive ||
            ctx.hasBlockingOverlay
        ) {
            return LaunchToastDisplayAction.SUPPRESS_DROP
        }
        if (ctx.hasActiveOtherToast) {
            return LaunchToastDisplayAction.QUEUE_BEHIND_TOAST
        }
        return LaunchToastDisplayAction.SHOW
    }
}

/**
 * Process-scoped session state for launch update checks and toast suppression.
 * Survives Activity recreation / rotation while resetting on process death or 30m+ backgrounding.
 */
class LaunchUpdateCoordinator(
    private val clockMs: () -> Long = { System.currentTimeMillis() },
) {
    @Volatile
    var checkedThisSession: Boolean = false
        private set

    @Volatile
    var failedThisSession: Boolean = false
        private set

    @Volatile
    var shownThisLaunch: Boolean = false
        private set

    @Volatile
    var dismissedThisSession: Boolean = false
        private set

    @Volatile
    private var backgroundedAtMs: Long = 0L

    @Volatile
    private var freshInstallSession: Boolean? = null

    @Synchronized
    fun resolveFreshInstallFlag(isFirstSeenLaunch: Boolean): Boolean {
        val existing = freshInstallSession
        if (existing != null) return existing
        freshInstallSession = isFirstSeenLaunch
        return isFirstSeenLaunch
    }

    @Synchronized
    fun onAppBackgrounded(isChangingConfigurations: Boolean, nowMs: Long = clockMs()) {
        if (!isChangingConfigurations) {
            backgroundedAtMs = nowMs
        }
    }

    @Synchronized
    fun shouldRecheckOnForeground(nowMs: Long = clockMs()): Boolean {
        val bgAt = backgroundedAtMs
        backgroundedAtMs = 0L
        if (bgAt <= 0L) return false
        val awayMs = nowMs - bgAt
        if (awayMs < UpdaterConfig.FOREGROUND_RECHECK_AWAY_MS) return false
        checkedThisSession = false
        failedThisSession = false
        shownThisLaunch = false
        return true
    }

    @Synchronized
    fun evaluateLaunchCheck(
        updaterEnabled: Boolean,
        notifyOnLaunch: Boolean,
        autoCheckEnabled: Boolean,
        onboardingCompleted: Boolean,
        isFirstLaunchAfterFreshInstall: Boolean,
        allowMetered: Boolean,
        isMeteredNetwork: Boolean,
        lastCheckedAtMs: Long,
        backoffUntilMs: Long,
        hasCachedJson: Boolean,
        nowMs: Long = clockMs(),
    ): LaunchCheckDecision {
        if (!updaterEnabled || !notifyOnLaunch || !autoCheckEnabled) return LaunchCheckDecision.SKIP
        if (!onboardingCompleted || isFirstLaunchAfterFreshInstall) return LaunchCheckDecision.SKIP
        if (checkedThisSession || failedThisSession) return LaunchCheckDecision.SKIP
        if (nowMs < backoffUntilMs) return LaunchCheckDecision.SKIP
        if (lastCheckedAtMs > 0L &&
            (nowMs - lastCheckedAtMs) < UpdaterConfig.LAUNCH_CACHE_TTL_MS &&
            hasCachedJson
        ) {
            return LaunchCheckDecision.USE_CACHE
        }
        if (isMeteredNetwork && !allowMetered) return LaunchCheckDecision.SKIP
        return LaunchCheckDecision.FETCH_NETWORK
    }

    @Synchronized
    fun markCheckStarted() {
        checkedThisSession = true
    }

    @Synchronized
    fun markCheckFailed() {
        failedThisSession = true
    }

    @Synchronized
    fun markToastShown() {
        shownThisLaunch = true
    }

    @Synchronized
    fun markToastDismissed() {
        shownThisLaunch = true
        dismissedThisSession = true
    }

    @Synchronized
    fun hasShownOrDismissedThisLaunch(): Boolean = shownThisLaunch || dismissedThisSession
}

object LaunchCheckFlightPolicy {
    fun shouldResetIdleScheduleOnBackground(
        isChangingConfigurations: Boolean,
        firstFrameIdleCompleted: Boolean,
    ): Boolean = !isChangingConfigurations && !firstFrameIdleCompleted

    fun shouldRunIdleOnForeground(
        updaterEnabled: Boolean,
        firstFrameIdleCompleted: Boolean,
    ): Boolean = updaterEnabled && !firstFrameIdleCompleted

    fun resolveEffectiveManual(manual: Boolean, coalescedManual: Boolean): Boolean =
        manual || coalescedManual
}

object LaunchUpdateSessionState {
    val instance: LaunchUpdateCoordinator by lazy { LaunchUpdateCoordinator() }
}
