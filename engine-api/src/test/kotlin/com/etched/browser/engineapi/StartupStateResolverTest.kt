// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.engineapi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StartupStateResolverTest {

    @Test
    fun `restored web tab holds splash until engine started session attached and first paint or 5s cap`() {
        val loading = StartupStateResolver.resolve(
            tabsLoaded = false,
            placesLoaded = false,
            splashTimedOut = false,
            selectedTabUrl = null,
            selectedTabIsPrivate = false,
            hasFirstContentfulPaint = false,
            launchKind = StartupLaunchKind.NORMAL,
            engineStarted = false,
            sessionAttached = false,
            homepageDrawn = false,
        )
        assertEquals(StartupShellMode.RESTORING, loading.mode)
        assertTrue(loading.keepSplashOnScreen)
        assertFalse(loading.showWebColdStartCover)
        assertEquals(SplashReleaseReason.NONE, loading.releaseReason)

        val tabsReadyWaitingEngine = StartupStateResolver.resolve(
            tabsLoaded = true,
            placesLoaded = false,
            splashTimedOut = false,
            selectedTabUrl = "https://example.org",
            selectedTabIsPrivate = false,
            hasFirstContentfulPaint = false,
            launchKind = StartupLaunchKind.NORMAL,
            engineStarted = false,
            sessionAttached = false,
            homepageDrawn = false,
        )
        assertEquals(StartupShellMode.WEB_PAGE, tabsReadyWaitingEngine.mode)
        assertTrue(tabsReadyWaitingEngine.showWebColdStartCover)
        assertTrue(tabsReadyWaitingEngine.keepSplashOnScreen)

        val attachedWaitingPaint = StartupStateResolver.resolve(
            tabsLoaded = true,
            placesLoaded = false,
            splashTimedOut = false,
            selectedTabUrl = "https://example.org",
            selectedTabIsPrivate = false,
            hasFirstContentfulPaint = false,
            launchKind = StartupLaunchKind.NORMAL,
            engineStarted = true,
            sessionAttached = true,
            homepageDrawn = false,
        )
        assertTrue(attachedWaitingPaint.keepSplashOnScreen)
        assertTrue(StartupStateResolver.shouldKeepSplash(attachedWaitingPaint, elapsedMs = 1_500L))
        assertFalse(
            StartupStateResolver.shouldKeepSplash(
                attachedWaitingPaint,
                elapsedMs = StartupStateResolver.SPLASH_KEEP_TIMEOUT_MS,
            ),
        )

        val timedOutBeforePaint = StartupStateResolver.resolve(
            tabsLoaded = true,
            placesLoaded = false,
            splashTimedOut = true,
            selectedTabUrl = "https://example.org",
            selectedTabIsPrivate = false,
            hasFirstContentfulPaint = false,
            launchKind = StartupLaunchKind.NORMAL,
            engineStarted = true,
            sessionAttached = true,
            homepageDrawn = false,
        )
        assertEquals(StartupShellMode.WEB_PAGE, timedOutBeforePaint.mode)
        assertTrue(timedOutBeforePaint.showWebColdStartCover)
        assertFalse(timedOutBeforePaint.keepSplashOnScreen)
        assertEquals(SplashReleaseReason.TIMEOUT, timedOutBeforePaint.releaseReason)

        val painted = StartupStateResolver.resolve(
            tabsLoaded = true,
            placesLoaded = false,
            splashTimedOut = false,
            selectedTabUrl = "https://example.org",
            selectedTabIsPrivate = false,
            hasFirstContentfulPaint = true,
            launchKind = StartupLaunchKind.NORMAL,
            engineStarted = true,
            sessionAttached = true,
            homepageDrawn = false,
        )
        assertEquals(StartupShellMode.WEB_PAGE, painted.mode)
        assertFalse(painted.showWebColdStartCover)
        assertFalse(painted.keepSplashOnScreen)
        assertEquals(SplashReleaseReason.FIRST_PAINT, painted.releaseReason)
    }

    @Test
    fun `restored homepage requires engine started places loaded and homepage drawn`() {
        val waitingForPlaces = StartupStateResolver.resolve(
            tabsLoaded = true,
            placesLoaded = false,
            splashTimedOut = false,
            selectedTabUrl = "about:blank",
            selectedTabIsPrivate = false,
            hasFirstContentfulPaint = true,
            launchKind = StartupLaunchKind.NORMAL,
            engineStarted = true,
            sessionAttached = true,
            homepageDrawn = false,
        )
        assertEquals(StartupShellMode.RESTORING, waitingForPlaces.mode)
        assertTrue(waitingForPlaces.keepSplashOnScreen)

        val placesReadyWaitingEngineAndDraw = StartupStateResolver.resolve(
            tabsLoaded = true,
            placesLoaded = true,
            splashTimedOut = false,
            selectedTabUrl = "about:blank",
            selectedTabIsPrivate = false,
            hasFirstContentfulPaint = true,
            launchKind = StartupLaunchKind.NORMAL,
            engineStarted = false,
            sessionAttached = false,
            homepageDrawn = false,
        )
        assertEquals(StartupShellMode.HOME_PAGE, placesReadyWaitingEngineAndDraw.mode)
        assertTrue(placesReadyWaitingEngineAndDraw.keepSplashOnScreen)
        assertEquals(SplashReleaseReason.NONE, placesReadyWaitingEngineAndDraw.releaseReason)

        val engineAndDrawReady = StartupStateResolver.resolve(
            tabsLoaded = true,
            placesLoaded = true,
            splashTimedOut = false,
            selectedTabUrl = "about:blank",
            selectedTabIsPrivate = false,
            hasFirstContentfulPaint = true,
            launchKind = StartupLaunchKind.NORMAL,
            engineStarted = true,
            sessionAttached = false,
            homepageDrawn = true,
        )
        assertEquals(StartupShellMode.HOME_PAGE, engineAndDrawReady.mode)
        assertFalse(engineAndDrawReady.keepSplashOnScreen)
        assertEquals(SplashReleaseReason.HOME_READY, engineAndDrawReady.releaseReason)
    }

    @Test
    fun `launch from external link follows same web readiness rule and never flashes home`() {
        val kind = StartupStateResolver.classifyLaunchIntent(
            action = "android.intent.action.VIEW",
            dataString = "https://news.ycombinator.com",
            sharedUrl = null,
            sharedText = null,
            packageName = "com.etched.browser",
            hasSavedInstanceState = false,
            externalLinkPreviewEnabled = false,
        )
        assertEquals(StartupLaunchKind.LINK, kind)

        val afterTabs = StartupStateResolver.resolve(
            tabsLoaded = true,
            placesLoaded = false,
            splashTimedOut = false,
            selectedTabUrl = "https://news.ycombinator.com",
            selectedTabIsPrivate = false,
            hasFirstContentfulPaint = false,
            launchKind = kind,
            engineStarted = true,
            sessionAttached = true,
            homepageDrawn = false,
        )
        assertEquals(StartupShellMode.WEB_PAGE, afterTabs.mode)
        assertTrue(afterTabs.keepSplashOnScreen)

        val painted = StartupStateResolver.resolve(
            tabsLoaded = true,
            placesLoaded = false,
            splashTimedOut = false,
            selectedTabUrl = "https://news.ycombinator.com",
            selectedTabIsPrivate = false,
            hasFirstContentfulPaint = true,
            launchKind = kind,
            engineStarted = true,
            sessionAttached = true,
            homepageDrawn = false,
        )
        assertFalse(painted.keepSplashOnScreen)
        assertEquals(SplashReleaseReason.FIRST_PAINT, painted.releaseReason)
    }

    @Test
    fun `true cold start waits 800ms while warm start recreation and animations-off do not`() {
        val homeReady = StartupStateResolver.resolve(
            tabsLoaded = true,
            placesLoaded = true,
            splashTimedOut = false,
            selectedTabUrl = "about:blank",
            selectedTabIsPrivate = false,
            hasFirstContentfulPaint = true,
            launchKind = StartupLaunchKind.NORMAL,
            engineStarted = true,
            sessionAttached = true,
            homepageDrawn = true,
        )
        assertFalse(homeReady.keepSplashOnScreen)

        assertTrue(
            StartupStateResolver.shouldKeepSplash(
                decision = homeReady,
                elapsedMs = 150L,
                isTrueColdStart = true,
                reduceMotion = false,
            ),
        )
        assertFalse(
            StartupStateResolver.shouldKeepSplash(
                decision = homeReady,
                elapsedMs = StartupStateResolver.SPLASH_ANIMATION_DURATION_MS,
                isTrueColdStart = true,
                reduceMotion = false,
            ),
        )
        assertFalse(
            StartupStateResolver.shouldKeepSplash(
                decision = homeReady,
                elapsedMs = 150L,
                isTrueColdStart = true,
                reduceMotion = true,
            ),
        )

        val warmNotReady = StartupStateResolver.resolve(
            tabsLoaded = true,
            placesLoaded = true,
            splashTimedOut = false,
            selectedTabUrl = "https://example.org",
            selectedTabIsPrivate = false,
            hasFirstContentfulPaint = false,
            launchKind = StartupLaunchKind.NORMAL,
            engineStarted = true,
            sessionAttached = false,
            homepageDrawn = false,
            isWarmStart = true,
        )
        assertFalse(warmNotReady.keepSplashOnScreen)
        assertEquals(SplashReleaseReason.WARM_READY, warmNotReady.releaseReason)
        assertFalse(
            StartupStateResolver.shouldKeepSplash(
                decision = warmNotReady,
                elapsedMs = 150L,
                isTrueColdStart = false,
                reduceMotion = false,
            ),
        )

        val recreated = StartupStateResolver.resolve(
            tabsLoaded = false,
            placesLoaded = false,
            splashTimedOut = false,
            selectedTabUrl = null,
            selectedTabIsPrivate = false,
            hasFirstContentfulPaint = false,
            launchKind = StartupLaunchKind.NORMAL,
            isRecreation = true,
        )
        assertFalse(recreated.keepSplashOnScreen)
        assertEquals(SplashReleaseReason.RECREATED, recreated.releaseReason)
        assertTrue(StartupStateResolver.shouldAnimateSplashExit(isRecreation = false, reduceMotion = false))
        assertFalse(StartupStateResolver.shouldAnimateSplashExit(isRecreation = true, reduceMotion = false))
        assertFalse(StartupStateResolver.shouldAnimateSplashExit(isRecreation = false, reduceMotion = true))
    }

    @Test
    fun `initial blank callbacks are ignored only while non-blank target is pending`() {
        assertTrue(
            StartupStateResolver.shouldIgnoreInitialBlankCallback(
                callbackUrl = "about:blank",
                pendingNonBlankTargetUrl = "https://example.org",
            ),
        )
        assertTrue(
            StartupStateResolver.shouldIgnoreInitialBlankCallback(
                callbackUrl = "about:empty",
                pendingNonBlankTargetUrl = "https://example.org",
            ),
        )
        assertTrue(
            StartupStateResolver.shouldIgnoreInitialBlankCallback(
                callbackUrl = "",
                pendingNonBlankTargetUrl = "https://example.org",
            ),
        )
        assertTrue(
            StartupStateResolver.shouldIgnoreInitialBlankCallback(
                callbackUrl = null,
                pendingNonBlankTargetUrl = "https://example.org",
            ),
        )
        assertFalse(
            StartupStateResolver.shouldIgnoreInitialBlankCallback(
                callbackUrl = "about:blank",
                pendingNonBlankTargetUrl = null,
            ),
        )
        assertFalse(
            StartupStateResolver.shouldIgnoreInitialBlankCallback(
                callbackUrl = "https://example.org",
                pendingNonBlankTargetUrl = "https://example.org",
            ),
        )
    }

    @Test
    fun `cold start history keeps last 5 clamped samples and computes median`() {
        assertEquals(null, StartupStateResolver.medianColdStartMs(emptyList()))

        var history = emptyList<Long>()
        for (sample in listOf(40L, 1200L, 1400L, 1600L, 2000L, 7000L)) {
            history = StartupStateResolver.recordColdStartSample(history, sample)
        }
        assertEquals(listOf(1200L, 1400L, 1600L, 2000L, 5000L), history)
        assertEquals(1600L, StartupStateResolver.medianColdStartMs(history))
        assertEquals(1300L, StartupStateResolver.medianColdStartMs(listOf(1200L, 1400L)))

        val encoded = StartupStateResolver.encodeColdStartHistory(history)
        assertEquals(history, StartupStateResolver.parseColdStartHistory(encoded))
        assertEquals(
            listOf(100L, 1450L, 5000L),
            StartupStateResolver.parseColdStartHistory("bad, 10, 1450, , 9000"),
        )
    }

    @Test
    fun `adaptive variant selects 1300ms on first run or API 31-32 and adapts on API 33+`() {
        assertEquals(
            SplashDurationVariant.MEDIUM,
            StartupStateResolver.chooseNextSplashVariant(emptyList(), sdkInt = 33),
        )
        assertEquals(
            SplashDurationVariant.MEDIUM,
            StartupStateResolver.chooseNextSplashVariant(listOf(800L, 900L), sdkInt = 31),
        )
        assertEquals(
            SplashDurationVariant.MEDIUM,
            StartupStateResolver.chooseNextSplashVariant(listOf(3000L, 3200L), sdkInt = 32),
        )
        assertEquals(
            SplashDurationVariant.FAST,
            StartupStateResolver.chooseNextSplashVariant(listOf(950L, 1050L, 1099L), sdkInt = 33),
        )
        assertEquals(
            SplashDurationVariant.MEDIUM,
            StartupStateResolver.chooseNextSplashVariant(listOf(1100L, 1300L, 1550L), sdkInt = 33),
        )
        assertEquals(
            SplashDurationVariant.SLOW,
            StartupStateResolver.chooseNextSplashVariant(listOf(1551L, 2200L, 2800L), sdkInt = 33),
        )
    }

    @Test
    fun `shouldKeepSplash finishes custom intro when ready early and releases immediately when ready late`() {
        val homeReady = StartupStateResolver.resolve(
            tabsLoaded = true,
            placesLoaded = true,
            splashTimedOut = false,
            selectedTabUrl = "about:blank",
            selectedTabIsPrivate = false,
            hasFirstContentfulPaint = true,
            launchKind = StartupLaunchKind.NORMAL,
            engineStarted = true,
            sessionAttached = true,
            homepageDrawn = true,
        )
        assertTrue(
            StartupStateResolver.shouldKeepSplash(
                decision = homeReady,
                elapsedMs = 1799L,
                isTrueColdStart = true,
                reduceMotion = false,
                introDurationMs = SplashDurationVariant.SLOW.introMs,
            ),
        )
        assertFalse(
            StartupStateResolver.shouldKeepSplash(
                decision = homeReady,
                elapsedMs = 1800L,
                isTrueColdStart = true,
                reduceMotion = false,
                introDurationMs = SplashDurationVariant.SLOW.introMs,
            ),
        )

        val stillLoading = StartupStateResolver.resolve(
            tabsLoaded = true,
            placesLoaded = false,
            splashTimedOut = false,
            selectedTabUrl = "https://example.org",
            selectedTabIsPrivate = false,
            hasFirstContentfulPaint = false,
            launchKind = StartupLaunchKind.NORMAL,
            engineStarted = true,
            sessionAttached = true,
            homepageDrawn = false,
        )
        assertTrue(
            StartupStateResolver.shouldKeepSplash(
                decision = stillLoading,
                elapsedMs = 1950L,
                isTrueColdStart = true,
                reduceMotion = false,
                introDurationMs = SplashDurationVariant.FAST.introMs,
            ),
        )
        assertFalse(
            StartupStateResolver.shouldKeepSplash(
                decision = homeReady,
                elapsedMs = 1950L,
                isTrueColdStart = true,
                reduceMotion = false,
                introDurationMs = SplashDurationVariant.FAST.introMs,
            ),
        )
    }
}
