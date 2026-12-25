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
    fun `non user gesture navigation never opens external apps`() {
        assertEquals(
            AppLinkDecision.STAY_IN_BROWSER,
            AppLinkPolicy.evaluate(
                AppLinkNavigationInput(
                    url = "https://github.com/org/repo",
                    hasUserGesture = false,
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
                    url = "https://open.spotify.com/track/123",
                    isPrivate = true,
                    hasUserGesture = true,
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
    fun `mode never and site choice stay in browser prevent app opening`() {
        assertEquals(
            AppLinkDecision.STAY_IN_BROWSER,
            AppLinkPolicy.evaluate(
                AppLinkNavigationInput(
                    url = "https://open.spotify.com/track/123",
                    hasUserGesture = true,
                    mode = AppLinksMode.NEVER,
                    siteChoice = AppLinkSiteChoice.ALWAYS_OPEN,
                ),
            ),
        )
        assertEquals(
            AppLinkDecision.STAY_IN_BROWSER,
            AppLinkPolicy.evaluate(
                AppLinkNavigationInput(
                    url = "https://open.spotify.com/track/123",
                    hasUserGesture = true,
                    mode = AppLinksMode.ALWAYS,
                    siteChoice = AppLinkSiteChoice.STAY_IN_BROWSER,
                ),
            ),
        )
    }

    @Test
    fun `redirects direct navigations and recent launches stay in browser to avoid loops`() {
        assertEquals(
            AppLinkDecision.STAY_IN_BROWSER,
            AppLinkPolicy.evaluate(
                AppLinkNavigationInput(
                    url = "https://youtu.be/abc",
                    hasUserGesture = true,
                    isRedirect = true,
                    mode = AppLinksMode.ALWAYS,
                ),
            ),
        )
        assertEquals(
            AppLinkDecision.STAY_IN_BROWSER,
            AppLinkPolicy.evaluate(
                AppLinkNavigationInput(
                    url = "https://youtu.be/abc",
                    hasUserGesture = true,
                    isDirectNavigation = true,
                    mode = AppLinksMode.ALWAYS,
                ),
            ),
        )
        assertEquals(
            AppLinkDecision.STAY_IN_BROWSER,
            AppLinkPolicy.evaluate(
                AppLinkNavigationInput(
                    url = "https://youtu.be/abc",
                    hasUserGesture = true,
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
                    mode = AppLinksMode.ALWAYS,
                ),
            ),
        )
        assertEquals(
            AppLinkDecision.STAY_IN_BROWSER,
            AppLinkPolicy.evaluate(
                AppLinkNavigationInput(
                    url = "https://example.com/home",
                    currentPageUrl = "https://accounts.google.com/signin/v2",
                    hasUserGesture = true,
                    mode = AppLinksMode.ALWAYS,
                ),
            ),
        )
    }

    @Test
    fun `intent fallback url allows http and https and rejects dangerous schemes`() {
        val safe = "intent://item/1#Intent;scheme=app;package=com.example;S.browser_fallback_url=https%3A%2F%2Fexample.com%2Fitem%2F1;end"
        assertEquals("https://example.com/item/1", AppLinkPolicy.parseSafeIntentFallbackUrl(safe))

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
    }
}
