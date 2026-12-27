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

data class StartupSurfaceDecision(
    val mode: StartupShellMode,
    val showWebColdStartCover: Boolean,
    val keepSplashOnScreen: Boolean,
)

/**
 * Pure startup state resolver that prevents rendering a blank homepage while
 * restored tabs or homepage data are still loading.
 */
object StartupStateResolver {

    const val SPLASH_KEEP_TIMEOUT_MS: Long = 250L

    fun isBlankStartUrl(url: String?): Boolean =
        url.isNullOrBlank() || url == "about:blank" || url == "about:empty"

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
    ): StartupSurfaceDecision {
        if (!tabsLoaded) {
            return StartupSurfaceDecision(
                mode = StartupShellMode.RESTORING,
                showWebColdStartCover = false,
                keepSplashOnScreen = !splashTimedOut,
            )
        }

        val blank = isBlankStartUrl(selectedTabUrl)
        return when (launchKind) {
            StartupLaunchKind.LINK -> {
                if (!blank) {
                    StartupSurfaceDecision(
                        mode = StartupShellMode.WEB_PAGE,
                        showWebColdStartCover = !hasFirstContentfulPaint,
                        keepSplashOnScreen = false,
                    )
                } else {
                    StartupSurfaceDecision(
                        mode = StartupShellMode.RESTORING,
                        showWebColdStartCover = false,
                        keepSplashOnScreen = !splashTimedOut,
                    )
                }
            }
            StartupLaunchKind.NEW_PRIVATE_TAB -> {
                if (!blank) {
                    StartupSurfaceDecision(
                        mode = StartupShellMode.WEB_PAGE,
                        showWebColdStartCover = !hasFirstContentfulPaint,
                        keepSplashOnScreen = false,
                    )
                } else {
                    StartupSurfaceDecision(
                        mode = StartupShellMode.HOME_PAGE,
                        showWebColdStartCover = false,
                        keepSplashOnScreen = false,
                    )
                }
            }
            StartupLaunchKind.NORMAL,
            StartupLaunchKind.QUICK_SEARCH,
            StartupLaunchKind.WEB_APP -> {
                if (!blank) {
                    StartupSurfaceDecision(
                        mode = StartupShellMode.WEB_PAGE,
                        showWebColdStartCover = !hasFirstContentfulPaint,
                        keepSplashOnScreen = false,
                    )
                } else if (selectedTabIsPrivate || placesLoaded || splashTimedOut) {
                    StartupSurfaceDecision(
                        mode = StartupShellMode.HOME_PAGE,
                        showWebColdStartCover = false,
                        keepSplashOnScreen = false,
                    )
                } else {
                    StartupSurfaceDecision(
                        mode = StartupShellMode.RESTORING,
                        showWebColdStartCover = false,
                        keepSplashOnScreen = true,
                    )
                }
            }
        }
    }

    fun shouldKeepSplash(decision: StartupSurfaceDecision, elapsedMs: Long): Boolean =
        decision.keepSplashOnScreen && elapsedMs < SPLASH_KEEP_TIMEOUT_MS
}
