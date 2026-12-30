// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.engineapi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLinkPolicyTest {

    @Test
    fun `non user gesture navigation without user chain never opens external apps`() {
        assertEquals(
            AppLinkDecision.STAY_IN_BROWSER,
            AppLinkPolicy.evaluate(
                AppLinkNavigationInput(
                    url = "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
                    hasUserGesture = false,
                    userInitiatedChain = false,
                    mode = AppLinksMode.ALWAYS,
                ),
            ),
        )
        assertEquals(
            AppLinkDecision.USE_FALLBACK_OR_DENY,
            AppLinkPolicy.evaluate(
                AppLinkNavigationInput(
                    url = "intent://open#Intent;scheme=https;end",
                    hasUserGesture = false,
                    userInitiatedChain = false,
                    isExternalScheme = true,
                    mode = AppLinksMode.ALWAYS,
                ),
            ),
        )
    }

    @Test
    fun `typed urls stay in browser even in always mode`() {
        assertEquals(
            AppLinkDecision.STAY_IN_BROWSER,
            AppLinkPolicy.evaluate(
                AppLinkNavigationInput(
                    url = "https://www.reddit.com/r/android/",
                    hasUserGesture = true,
                    isDirectNavigation = true,
                    isTypedNavigation = true,
                    mode = AppLinksMode.ALWAYS,
                ),
            ),
        )
    }

    @Test
    fun `youtube reddit instagram and x prompt once per site per tab session in ask mode`() {
        assertEquals("youtube.com", AppLinkPolicy.canonicalSiteKey("https://m.youtube.com/watch?v=1"))
        assertEquals("youtube.com", AppLinkPolicy.canonicalSiteKey("https://youtu.be/1"))
        assertEquals("reddit.com", AppLinkPolicy.canonicalSiteKey("https://www.reddit.com/r/android/"))
        assertEquals("instagram.com", AppLinkPolicy.canonicalSiteKey("https://www.instagram.com/instagram/"))
        assertEquals("x.com", AppLinkPolicy.canonicalSiteKey("https://twitter.com/jack"))

        val searchRedirectReddit = AppLinkNavigationInput(
            url = "https://www.reddit.com/r/android/",
            hasUserGesture = false,
            isRedirect = true,
            userInitiatedChain = true,
            isPageArrivalCheck = true,
            alreadyPromptedSiteInTab = false,
            mode = AppLinksMode.ASK,
        )
        assertEquals(AppLinkDecision.ASK, AppLinkPolicy.evaluate(searchRedirectReddit))
        assertEquals(
            AppLinkDecision.STAY_IN_BROWSER,
            AppLinkPolicy.evaluate(searchRedirectReddit.copy(alreadyPromptedSiteInTab = true)),
        )

        val youtubeTap = AppLinkNavigationInput(
            url = "https://m.youtube.com/watch?v=dQw4w9WgXcQ",
            hasUserGesture = true,
            userInitiatedChain = true,
            isPageArrivalCheck = true,
            mode = AppLinksMode.ASK,
        )
        assertEquals(AppLinkDecision.ASK, AppLinkPolicy.evaluate(youtubeTap))
        assertEquals(AppLinkDecision.OPEN_APP, AppLinkPolicy.evaluate(youtubeTap.copy(mode = AppLinksMode.ALWAYS)))

        val xTap = AppLinkNavigationInput(
            url = "https://x.com/github",
            hasUserGesture = true,
            userInitiatedChain = true,
            isPageArrivalCheck = true,
            mode = AppLinksMode.ASK,
        )
        assertEquals(AppLinkDecision.ASK, AppLinkPolicy.evaluate(xTap))
        assertEquals(AppLinkDecision.OPEN_APP, AppLinkPolicy.evaluate(xTap.copy(mode = AppLinksMode.ALWAYS)))
    }

    @Test
    fun `custom app schemes are allowed while dangerous schemes are rejected`() {
        assertTrue(AppLinkPolicy.isAllowedCustomAppScheme("vnd.youtube"))
        assertTrue(AppLinkPolicy.isAllowedCustomAppScheme("reddit"))
        assertTrue(AppLinkPolicy.isAllowedCustomAppScheme("instagram"))
        assertTrue(AppLinkPolicy.isAllowedCustomAppScheme("twitter"))
        assertFalse(AppLinkPolicy.isAllowedCustomAppScheme("javascript"))
        assertFalse(AppLinkPolicy.isAllowedCustomAppScheme("file"))
        assertFalse(AppLinkPolicy.isAllowedCustomAppScheme("data"))
        assertFalse(AppLinkPolicy.isAllowedCustomAppScheme("moz-extension"))
        assertFalse(AppLinkPolicy.isAllowedCustomAppScheme("http"))
        assertFalse(AppLinkPolicy.isAllowedCustomAppScheme("https"))

        assertEquals(
            AppLinkDecision.ASK,
            AppLinkPolicy.evaluate(
                AppLinkNavigationInput(
                    url = "vnd.youtube://dQw4w9WgXcQ",
                    hasUserGesture = true,
                    isExternalScheme = true,
                    mode = AppLinksMode.ASK,
                ),
            ),
        )
        assertEquals(
            AppLinkDecision.OPEN_APP,
            AppLinkPolicy.evaluate(
                AppLinkNavigationInput(
                    url = "reddit://r/android",
                    hasUserGesture = true,
                    isExternalScheme = true,
                    mode = AppLinksMode.ALWAYS,
                ),
            ),
        )
    }

    @Test
    fun `private tabs always ask even when mode is always or site choice exists`() {
        assertEquals(
            AppLinkDecision.ASK,
            AppLinkPolicy.evaluate(
                AppLinkNavigationInput(
                    url = "https://www.instagram.com/instagram/",
                    isPrivate = true,
                    hasUserGesture = true,
                    userInitiatedChain = true,
                    mode = AppLinksMode.ALWAYS,
                    siteChoice = AppLinkSiteChoice.ALWAYS_OPEN,
                ),
            ),
        )
        assertEquals(
            AppLinkDecision.ASK,
            AppLinkPolicy.evaluate(
                AppLinkNavigationInput(
                    url = "mailto:test@example.com",
                    isPrivate = true,
                    isExternalScheme = true,
                    hasUserGesture = true,
                    mode = AppLinksMode.ALWAYS,
                    siteChoice = AppLinkSiteChoice.ALWAYS_OPEN,
                ),
            ),
        )
    }

    @Test
    fun `mode never site choice stay and recent launch prevent app opening`() {
        assertEquals(
            AppLinkDecision.STAY_IN_BROWSER,
            AppLinkPolicy.evaluate(
                AppLinkNavigationInput(
                    url = "https://www.youtube.com/watch?v=1",
                    hasUserGesture = true,
                    userInitiatedChain = true,
                    mode = AppLinksMode.NEVER,
                    siteChoice = AppLinkSiteChoice.ALWAYS_OPEN,
                ),
            ),
        )
        assertEquals(
            AppLinkDecision.STAY_IN_BROWSER,
            AppLinkPolicy.evaluate(
                AppLinkNavigationInput(
                    url = "https://www.youtube.com/watch?v=1",
                    hasUserGesture = true,
                    userInitiatedChain = true,
                    mode = AppLinksMode.ALWAYS,
                    siteChoice = AppLinkSiteChoice.STAY_IN_BROWSER,
                ),
            ),
        )
        assertEquals(
            AppLinkDecision.STAY_IN_BROWSER,
            AppLinkPolicy.evaluate(
                AppLinkNavigationInput(
                    url = "https://www.youtube.com/watch?v=1",
                    hasUserGesture = true,
                    userInitiatedChain = true,
                    recentlyLaunchedSameUrl = true,
                    mode = AppLinksMode.ALWAYS,
                ),
            ),
        )
    }

    @Test
    fun `oauth and sign in flows stay in browser`() {
        assertTrue(AppLinkPolicy.isAuthOrOAuthUrl("https://accounts.google.com/o/oauth2/v2/auth"))
        assertTrue(AppLinkPolicy.isAuthOrOAuthUrl("https://example.com/app?client_id=123&redirect_uri=https://app/cb"))
        assertTrue(AppLinkPolicy.isAuthOrOAuthUrl("https://github.com/login"))
        assertFalse(AppLinkPolicy.isAuthOrOAuthUrl("https://github.com/Burhanverse/etched"))

        assertEquals(
            AppLinkDecision.STAY_IN_BROWSER,
            AppLinkPolicy.evaluate(
                AppLinkNavigationInput(
                    url = "https://example.com/app?client_id=123&redirect_uri=https://app/cb",
                    hasUserGesture = true,
                    userInitiatedChain = true,
                    mode = AppLinksMode.ALWAYS,
                ),
            ),
        )
        assertEquals(
            AppLinkDecision.STAY_IN_BROWSER,
            AppLinkPolicy.evaluate(
                AppLinkNavigationInput(
                    url = "https://x.com/home",
                    currentPageUrl = "https://accounts.google.com/signin/v2",
                    hasUserGesture = true,
                    userInitiatedChain = true,
                    mode = AppLinksMode.ALWAYS,
                ),
            ),
        )
    }

    @Test
    fun `intent fallback url allows http and https and rejects dangerous schemes`() {
        val igFallback = "intent://instagram.com/_u/instagram/#Intent;package=com.instagram.android;scheme=https;S.browser_fallback_url=https%3A%2F%2Fwww.instagram.com%2Finstagram%2F;end"
        assertEquals("https://www.instagram.com/instagram/", AppLinkPolicy.parseSafeIntentFallbackUrl(igFallback))

        val js = "intent://item/1#Intent;scheme=app;S.browser_fallback_url=javascript%3Aalert(1);end"
        assertNull(AppLinkPolicy.parseSafeIntentFallbackUrl(js))

        val file = "intent://item/1#Intent;scheme=app;S.browser_fallback_url=file%3A%2F%2F%2Fetc%2Fpasswd;end"
        assertNull(AppLinkPolicy.parseSafeIntentFallbackUrl(file))

        val data = "intent://item/1#Intent;scheme=app;S.browser_fallback_url=data%3Atext%2Fhtml%2C%3Ch1%3Ehi;end"
        assertNull(AppLinkPolicy.parseSafeIntentFallbackUrl(data))

        val ext = "intent://item/1#Intent;scheme=app;S.browser_fallback_url=moz-extension%3A%2F%2Fabc%2Fui.html;end"
        assertNull(AppLinkPolicy.parseSafeIntentFallbackUrl(ext))

        val nestedIntent = "intent://item/1#Intent;scheme=app;S.browser_fallback_url=intent%3A%2F%2Ffoo;end"
        assertNull(AppLinkPolicy.parseSafeIntentFallbackUrl(nestedIntent))

        // Reconstructs https:// fallback when S.browser_fallback_url is omitted
        val redditNoFallback = "intent://www.reddit.com/r/android/#Intent;package=com.reddit.frontpage;scheme=https;end"
        assertEquals("https://www.reddit.com/r/android/", AppLinkPolicy.parseSafeIntentFallbackUrl(redditNoFallback))

        val nonWebNoFallback = "intent://r/android/#Intent;package=com.reddit.frontpage;scheme=reddit;end"
        assertNull(AppLinkPolicy.parseSafeIntentFallbackUrl(nonWebNoFallback))
    }

    @Test
    fun `market and play store redirects never prompt for external launch`() {
        assertTrue(AppLinkPolicy.isMarketFallbackIntent("market://details?id=com.reddit.frontpage"))
        assertTrue(
            AppLinkPolicy.isMarketFallbackIntent(
                "intent://details?id=com.reddit.frontpage#Intent;scheme=market;package=com.android.vending;end",
            ),
        )
        assertTrue(
            AppLinkPolicy.isMarketFallbackIntent(
                "intent://www.reddit.com/r/android/#Intent;scheme=https;package=com.android.vending;end",
            ),
        )
        assertTrue(
            AppLinkPolicy.isPlayStoreWebUrl(
                "https://play.google.com/store/apps/details?id=com.instagram.android",
            ),
        )
        assertFalse(AppLinkPolicy.isPlayStoreWebUrl("https://www.instagram.com/reel/abc/"))
        assertFalse(
            AppLinkPolicy.isMarketFallbackIntent(
                "intent://www.reddit.com/r/android/#Intent;scheme=https;package=com.reddit.frontpage;end",
            ),
        )
        assertEquals(
            AppLinkDecision.USE_FALLBACK_OR_DENY,
            AppLinkPolicy.evaluate(
                AppLinkNavigationInput(
                    url = "market://details?id=com.reddit.frontpage",
                    hasUserGesture = true,
                    isExternalScheme = true,
                    mode = AppLinksMode.ALWAYS,
                ),
            ),
        )
    }
}
