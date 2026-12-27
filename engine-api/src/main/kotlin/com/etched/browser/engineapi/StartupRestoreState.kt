// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.engineapi

enum class StartupLaunchKind {
    NORMAL,
    LINK,
    NEW_PRIVATE_TAB,
    QUICK_SEARCH,
    WEB_APP,
}

enum class StartupShellMode {
    RESTORING,
    WEB_PAGE,
    HOME_PAGE,
}

enum class SplashReleaseReason {
    NONE,
    HOME_READY,
    FIRST_PAINT,
    TIMEOUT,
    RECREATED,
    PRIVATE_HOME,
    WARM_READY,
}

data class StartupSurfaceDecision(
    val mode: StartupShellMode,
    val showWebColdStartCover: Boolean,
    val keepSplashOnScreen: Boolean,
    val releaseReason: SplashReleaseReason = SplashReleaseReason.NONE,
)

enum class SplashDurationVariant(
    val id: String,
    val introMs: Long,
    val drawMs: Long,
    val emergeMs: Long,
    val settleMs: Long,
) {
    FAST("900", 900L, 495L, 315L, 90L),
    MEDIUM("1300", 1300L, 715L, 455L, 130L),
    SLOW("1800", 1800L, 990L, 630L, 180L),
    ;

    companion object {
        fun fromId(raw: String?): SplashDurationVariant =
            entries.firstOrNull { it.id == raw } ?: MEDIUM
    }
}

/**
 * Pure startup state resolver that prevents rendering a blank homepage while
 * restored tabs or homepage data are still loading.
 */
object StartupStateResolver {

    val SPLASH_ANIMATION_DURATION_MS: Long = SplashDurationVariant.MEDIUM.introMs
    const val SPLASH_KEEP_TIMEOUT_MS: Long = 5_000L
    const val SPLASH_EXIT_CROSSFADE_MS: Long = 180L
    const val SPLASH_HISTORY_LIMIT: Int = 5
    const val SPLASH_FAST_THRESHOLD_MS: Long = 1_100L
    const val SPLASH_SLOW_THRESHOLD_MS: Long = 1_550L
    const val SPLASH_MIN_SAMPLE_MS: Long = 100L

    fun isBlankStartUrl(url: String?): Boolean =
        url.isNullOrBlank() || url == "about:blank" || url == "about:empty"

    fun shouldIgnoreInitialBlankCallback(
        callbackUrl: String?,
        pendingNonBlankTargetUrl: String?,
    ): Boolean = pendingNonBlankTargetUrl != null && isBlankStartUrl(callbackUrl)

    fun classifyLaunchIntent(
        action: String?,
        dataString: String?,
        sharedUrl: String?,
        sharedText: String?,
        packageName: String,
        hasSavedInstanceState: Boolean,
        externalLinkPreviewEnabled: Boolean,
    ): StartupLaunchKind {
        if (hasSavedInstanceState || action.isNullOrBlank()) {
            return StartupLaunchKind.NORMAL
        }
        return when (action) {
            "$packageName.ACTION_QUICK_SEARCH" -> StartupLaunchKind.QUICK_SEARCH
            "$packageName.ACTION_NEW_PRIVATE_TAB" -> StartupLaunchKind.NEW_PRIVATE_TAB
            "$packageName.ACTION_LAUNCH_WEB_APP" -> StartupLaunchKind.WEB_APP
            "$packageName.ACTION_OPEN_SHARED" -> {
                if (!sharedUrl.isNullOrBlank()) StartupLaunchKind.LINK else StartupLaunchKind.NORMAL
            }
            "android.intent.action.VIEW" -> {
                val raw = dataString?.trim().orEmpty()
                if (raw.isEmpty()) {
                    StartupLaunchKind.NORMAL
                } else {
                    when (UrlParser.classify(raw, source = InputSource.EXTERNAL_INTENT)) {
                        is UrlClassification.Url -> {
                            if (externalLinkPreviewEnabled) StartupLaunchKind.NORMAL else StartupLaunchKind.LINK
                        }
                        is UrlClassification.Search -> StartupLaunchKind.LINK
                        else -> StartupLaunchKind.NORMAL
                    }
                }
            }
            "android.intent.action.SEND" -> {
                val raw = sharedText?.trim().orEmpty()
                if (raw.isEmpty()) {
                    StartupLaunchKind.NORMAL
                } else {
                    when (UrlParser.classify(raw, source = InputSource.SHARE_IN)) {
                        is UrlClassification.Url,
                        is UrlClassification.Search -> StartupLaunchKind.LINK
                        else -> StartupLaunchKind.NORMAL
                    }
                }
            }
            else -> StartupLaunchKind.NORMAL
        }
    }

    fun resolve(
        tabsLoaded: Boolean,
        placesLoaded: Boolean,
        splashTimedOut: Boolean,
        selectedTabUrl: String?,
        selectedTabIsPrivate: Boolean,
        hasFirstContentfulPaint: Boolean,
        launchKind: StartupLaunchKind,
        isRecreation: Boolean = false,
        engineStarted: Boolean = true,
        sessionAttached: Boolean = true,
        homepageDrawn: Boolean = true,
        isWarmStart: Boolean = false,
    ): StartupSurfaceDecision {
        val immediateExit = isRecreation || isWarmStart
        if (!tabsLoaded) {
            return StartupSurfaceDecision(
                mode = StartupShellMode.RESTORING,
                showWebColdStartCover = false,
                keepSplashOnScreen = !immediateExit && !splashTimedOut,
                releaseReason = when {
                    isRecreation -> SplashReleaseReason.RECREATED
                    isWarmStart -> SplashReleaseReason.WARM_READY
                    splashTimedOut -> SplashReleaseReason.TIMEOUT
                    else -> SplashReleaseReason.NONE
                },
            )
        }

        val blank = isBlankStartUrl(selectedTabUrl)
        if (!blank) {
            val webReady = engineStarted && sessionAttached && hasFirstContentfulPaint
            val keep = !immediateExit && !webReady && !splashTimedOut
            val reason = when {
                keep -> SplashReleaseReason.NONE
                isRecreation -> SplashReleaseReason.RECREATED
                isWarmStart -> SplashReleaseReason.WARM_READY
                webReady -> SplashReleaseReason.FIRST_PAINT
                else -> SplashReleaseReason.TIMEOUT
            }
            return StartupSurfaceDecision(
                mode = StartupShellMode.WEB_PAGE,
                showWebColdStartCover = !hasFirstContentfulPaint,
                keepSplashOnScreen = keep,
                releaseReason = reason,
            )
        }

        if (launchKind == StartupLaunchKind.LINK) {
            return if (splashTimedOut || immediateExit) {
                StartupSurfaceDecision(
                    mode = StartupShellMode.HOME_PAGE,
                    showWebColdStartCover = false,
                    keepSplashOnScreen = false,
                    releaseReason = when {
                        isRecreation -> SplashReleaseReason.RECREATED
                        isWarmStart -> SplashReleaseReason.WARM_READY
                        else -> SplashReleaseReason.TIMEOUT
                    },
                )
            } else {
                StartupSurfaceDecision(
                    mode = StartupShellMode.RESTORING,
                    showWebColdStartCover = false,
                    keepSplashOnScreen = true,
                    releaseReason = SplashReleaseReason.NONE,
                )
            }
        }

        val isPrivateHome = launchKind == StartupLaunchKind.NEW_PRIVATE_TAB || selectedTabIsPrivate
        val showHome = placesLoaded || isPrivateHome || splashTimedOut
        if (!showHome) {
            return StartupSurfaceDecision(
                mode = StartupShellMode.RESTORING,
                showWebColdStartCover = false,
                keepSplashOnScreen = !immediateExit,
                releaseReason = when {
                    isRecreation -> SplashReleaseReason.RECREATED
                    isWarmStart -> SplashReleaseReason.WARM_READY
                    else -> SplashReleaseReason.NONE
                },
            )
        }

        val homeReady = engineStarted && homepageDrawn && (placesLoaded || isPrivateHome)
        val keep = !immediateExit && !homeReady && !splashTimedOut
        val reason = when {
            keep -> SplashReleaseReason.NONE
            isRecreation -> SplashReleaseReason.RECREATED
            isWarmStart -> SplashReleaseReason.WARM_READY
            homeReady -> if (isPrivateHome) SplashReleaseReason.PRIVATE_HOME else SplashReleaseReason.HOME_READY
            else -> SplashReleaseReason.TIMEOUT
        }
        return StartupSurfaceDecision(
            mode = StartupShellMode.HOME_PAGE,
            showWebColdStartCover = false,
            keepSplashOnScreen = keep,
            releaseReason = reason,
        )
    }

    fun recordColdStartSample(history: List<Long>, readyElapsedMs: Long): List<Long> {
        val clamped = readyElapsedMs.coerceIn(SPLASH_MIN_SAMPLE_MS, SPLASH_KEEP_TIMEOUT_MS)
        return (history + clamped).takeLast(SPLASH_HISTORY_LIMIT)
    }

    fun medianColdStartMs(history: List<Long>): Long? {
        if (history.isEmpty()) return null
        val sorted = history.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) {
            sorted[mid]
        } else {
            (sorted[mid - 1] + sorted[mid]) / 2L
        }
    }

    fun chooseNextSplashVariant(
        history: List<Long>,
        sdkInt: Int,
    ): SplashDurationVariant {
        if (sdkInt < 33) return SplashDurationVariant.MEDIUM
        val median = medianColdStartMs(history) ?: return SplashDurationVariant.MEDIUM
        return when {
            median < SPLASH_FAST_THRESHOLD_MS -> SplashDurationVariant.FAST
            median <= SPLASH_SLOW_THRESHOLD_MS -> SplashDurationVariant.MEDIUM
            else -> SplashDurationVariant.SLOW
        }
    }

    fun parseColdStartHistory(raw: String?): List<Long> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.split(',')
            .mapNotNull { token ->
                token.trim().toLongOrNull()?.coerceIn(SPLASH_MIN_SAMPLE_MS, SPLASH_KEEP_TIMEOUT_MS)
            }
            .takeLast(SPLASH_HISTORY_LIMIT)
    }

    fun encodeColdStartHistory(history: List<Long>): String =
        history.takeLast(SPLASH_HISTORY_LIMIT).joinToString(",")

    fun shouldKeepSplash(
        decision: StartupSurfaceDecision,
        elapsedMs: Long,
        isTrueColdStart: Boolean = false,
        reduceMotion: Boolean = false,
        introDurationMs: Long = SplashDurationVariant.MEDIUM.introMs,
    ): Boolean {
        if (elapsedMs >= SPLASH_KEEP_TIMEOUT_MS) return false
        if (isTrueColdStart && !reduceMotion && elapsedMs < introDurationMs) {
            return true
        }
        return decision.keepSplashOnScreen
    }

    fun shouldStartEngineEarlyForSnapshot(
        tabsLoaded: Boolean,
        selectedTabUrl: String?,
        launchKind: StartupLaunchKind,
    ): Boolean = tabsLoaded && (!isBlankStartUrl(selectedTabUrl) || launchKind == StartupLaunchKind.LINK)

    fun shouldAnimateSplashExit(isRecreation: Boolean, reduceMotion: Boolean): Boolean =
        !isRecreation && !reduceMotion
}
