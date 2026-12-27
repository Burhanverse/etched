// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.engineapi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StartupStateResolverTest {

    @Test
    fun `restored web tab shows web page immediately after tab snapshot without waiting for places`() {
        val loading = StartupStateResolver.resolve(
            tabsLoaded = false,
            placesLoaded = false,
            splashTimedOut = false,
            selectedTabUrl = null,
            selectedTabIsPrivate = false,
            hasFirstContentfulPaint = false,
            launchKind = StartupLaunchKind.NORMAL,
        )
        assertEquals(StartupShellMode.RESTORING, loading.mode)
        assertTrue(loading.keepSplashOnScreen)
        assertFalse(loading.showWebColdStartCover)

        val tabsReady = StartupStateResolver.resolve(
            tabsLoaded = true,
            placesLoaded = false,
            splashTimedOut = false,
            selectedTabUrl = "https://example.org",
            selectedTabIsPrivate = false,
            hasFirstContentfulPaint = false,
            launchKind = StartupLaunchKind.NORMAL,
        )
        assertEquals(StartupShellMode.WEB_PAGE, tabsReady.mode)
        assertTrue(tabsReady.showWebColdStartCover)
        assertFalse(tabsReady.keepSplashOnScreen)

        val painted = StartupStateResolver.resolve(
            tabsLoaded = true,
            placesLoaded = false,
            splashTimedOut = false,
            selectedTabUrl = "https://example.org",
            selectedTabIsPrivate = false,
            hasFirstContentfulPaint = true,
            launchKind = StartupLaunchKind.NORMAL,
        )
        assertEquals(StartupShellMode.WEB_PAGE, painted.mode)
        assertFalse(painted.showWebColdStartCover)
    }

    @Test
    fun `restored homepage waits for places or short timeout and never renders blank home prematurely`() {
        val waitingForPlaces = StartupStateResolver.resolve(
            tabsLoaded = true,
            placesLoaded = false,
            splashTimedOut = false,
            selectedTabUrl = "about:blank",
            selectedTabIsPrivate = false,
            hasFirstContentfulPaint = true,
            launchKind = StartupLaunchKind.NORMAL,
        )
        assertEquals(StartupShellMode.RESTORING, waitingForPlaces.mode)
        assertTrue(waitingForPlaces.keepSplashOnScreen)
        assertTrue(StartupStateResolver.shouldKeepSplash(waitingForPlaces, elapsedMs = 40L))
        assertFalse(
            StartupStateResolver.shouldKeepSplash(
                waitingForPlaces,
                elapsedMs = StartupStateResolver.SPLASH_KEEP_TIMEOUT_MS,
            ),
        )

        val placesReady = StartupStateResolver.resolve(
            tabsLoaded = true,
            placesLoaded = true,
            splashTimedOut = false,
            selectedTabUrl = "about:blank",
            selectedTabIsPrivate = false,
            hasFirstContentfulPaint = true,
            launchKind = StartupLaunchKind.NORMAL,
        )
        assertEquals(StartupShellMode.HOME_PAGE, placesReady.mode)
        assertFalse(placesReady.keepSplashOnScreen)

        val timedOut = StartupStateResolver.resolve(
            tabsLoaded = true,
            placesLoaded = false,
            splashTimedOut = true,
            selectedTabUrl = "about:blank",
            selectedTabIsPrivate = false,
            hasFirstContentfulPaint = true,
            launchKind = StartupLaunchKind.NORMAL,
        )
        assertEquals(StartupShellMode.HOME_PAGE, timedOut.mode)
        assertFalse(timedOut.keepSplashOnScreen)
    }

    @Test
    fun `launch from external link never enters home page and transitions directly to web page`() {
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

        val beforeTabs = StartupStateResolver.resolve(
            tabsLoaded = false,
            placesLoaded = false,
            splashTimedOut = false,
            selectedTabUrl = null,
            selectedTabIsPrivate = false,
            hasFirstContentfulPaint = false,
            launchKind = kind,
        )
        assertEquals(StartupShellMode.RESTORING, beforeTabs.mode)

        val afterTabs = StartupStateResolver.resolve(
            tabsLoaded = true,
            placesLoaded = false,
            splashTimedOut = false,
            selectedTabUrl = "https://news.ycombinator.com",
            selectedTabIsPrivate = false,
            hasFirstContentfulPaint = false,
            launchKind = kind,
        )
        assertEquals(StartupShellMode.WEB_PAGE, afterTabs.mode)
        assertTrue(afterTabs.showWebColdStartCover)
    }

    @Test
    fun `private tab and process death restore follow expected startup invariants`() {
        val privateStartup = StartupStateResolver.resolve(
            tabsLoaded = true,
            placesLoaded = false,
            splashTimedOut = false,
            selectedTabUrl = "about:blank",
            selectedTabIsPrivate = true,
            hasFirstContentfulPaint = true,
            launchKind = StartupLaunchKind.NEW_PRIVATE_TAB,
        )
        assertEquals(StartupShellMode.HOME_PAGE, privateStartup.mode)
        assertFalse(privateStartup.keepSplashOnScreen)

        val restoredAfterProcessDeath = StartupStateResolver.classifyLaunchIntent(
            action = "android.intent.action.VIEW",
            dataString = "https://example.org",
            sharedUrl = null,
            sharedText = null,
            packageName = "com.etched.browser",
            hasSavedInstanceState = true,
            externalLinkPreviewEnabled = false,
        )
        assertEquals(StartupLaunchKind.NORMAL, restoredAfterProcessDeath)
    }
}
