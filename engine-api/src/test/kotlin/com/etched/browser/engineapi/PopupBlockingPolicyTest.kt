// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Tara Browser (https://github.com/Kjell6/Tara-Browser), GPL-3.0

package com.etched.browser.engineapi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PopupBlockingPolicyTest {

    @Test
    fun blocksPopupRules() {
        val page = "https://news.example.com/article"
        assertTrue(PopupBlockingPolicy.blocksPopup(linkTapped = false, fromUrl = page, toUrl = "https://ads.other.com/pop", sized = false))
        assertFalse(PopupBlockingPolicy.blocksPopup(linkTapped = true, fromUrl = page, toUrl = "https://ads.other.com/pop", sized = false))
        assertFalse(PopupBlockingPolicy.blocksPopup(linkTapped = false, fromUrl = page, toUrl = "https://accounts.other.com/auth", sized = true))
        assertFalse(PopupBlockingPolicy.blocksPopup(linkTapped = false, fromUrl = page, toUrl = "https://sub.example.com/modal", sized = false))
        assertFalse(PopupBlockingPolicy.blocksPopup(linkTapped = false, fromUrl = page, toUrl = "about:blank", sized = false))
    }

    @Test
    fun sameSiteHandlesEtldAndIpAddresses() {
        assertTrue(PopupBlockingPolicy.isSameSite("www.bbc.co.uk", "news.bbc.co.uk"))
        assertFalse(PopupBlockingPolicy.isSameSite("bbc.co.uk", "other.co.uk"))
        assertTrue(PopupBlockingPolicy.isSameSite("www.example.com.au", "shop.example.com.au"))
        assertFalse(PopupBlockingPolicy.isSameSite("192.168.0.1", "10.0.0.1"))
        assertFalse(PopupBlockingPolicy.isSameSite("[2001:db8::1]", "[2001:db8::2]"))
    }

    @Test
    fun windowDecisionRules() {
        val from = "https://example.com"
        val cross = "https://popup.test/ad"
        assertEquals(
            PopupWindowDecision.OPEN,
            PopupBlockingPolicy.windowDecision(isUserGesture = true, linkTapped = false, reported = false, fromUrl = from, toUrl = cross, sized = false),
        )
        assertEquals(
            PopupWindowDecision.DROP,
            PopupBlockingPolicy.windowDecision(isUserGesture = false, linkTapped = false, reported = false, fromUrl = from, toUrl = cross, sized = false),
        )
        assertEquals(
            PopupWindowDecision.BLOCK,
            PopupBlockingPolicy.windowDecision(isUserGesture = false, linkTapped = false, reported = true, fromUrl = from, toUrl = cross, sized = false),
        )
        assertEquals(
            PopupWindowDecision.OPEN,
            PopupBlockingPolicy.windowDecision(isUserGesture = false, linkTapped = false, reported = true, fromUrl = from, toUrl = cross, sized = true),
        )
    }

    @Test
    fun blocksRedirectRules() {
        val from = "https://example.com/page"
        val cross = "https://spam.other.org/landing"
        val same = "https://cdn.example.com/next"
        val finishedAt = 10_000L

        // Navigation in flight -> allowed
        assertFalse(PopupBlockingPolicy.blocksRedirect(from, cross, navigationInFlight = true, pageFinishedAt = finishedAt, lastTouchAt = 0L, appLoadAt = 0L, now = 20_000L))
        // Within settle window (<= 3000ms) -> allowed
        assertFalse(PopupBlockingPolicy.blocksRedirect(from, cross, navigationInFlight = false, pageFinishedAt = finishedAt, lastTouchAt = 0L, appLoadAt = 0L, now = 12_500L))
        // Within touch window (<= 5000ms) -> allowed
        assertFalse(PopupBlockingPolicy.blocksRedirect(from, cross, navigationInFlight = false, pageFinishedAt = finishedAt, lastTouchAt = 16_000L, appLoadAt = 0L, now = 20_000L))
        // Within appLoad window (<= 5000ms) -> allowed
        assertFalse(PopupBlockingPolicy.blocksRedirect(from, cross, navigationInFlight = false, pageFinishedAt = finishedAt, lastTouchAt = 0L, appLoadAt = 17_000L, now = 20_000L))
        // Same-site redirect -> allowed
        assertFalse(PopupBlockingPolicy.blocksRedirect(from, same, navigationInFlight = false, pageFinishedAt = finishedAt, lastTouchAt = 0L, appLoadAt = 0L, now = 20_000L))
        // Unsolicited cross-site redirect after settle & touch windows -> blocked
        assertTrue(PopupBlockingPolicy.blocksRedirect(from, cross, navigationInFlight = false, pageFinishedAt = finishedAt, lastTouchAt = 10_000L, appLoadAt = 10_000L, now = 20_000L))
    }

    @Test
    fun sizedFeaturesAndNotices() {
        assertTrue(PopupBlockingPolicy.sizedFeatures("width=600,height=400"))
        assertTrue(PopupBlockingPolicy.sizedFeatures("toolbar=no width = 500"))
        assertTrue(PopupBlockingPolicy.sizedFeatures("innerWidth=400"))
        assertFalse(PopupBlockingPolicy.sizedFeatures("noopener,noreferrer"))
        assertEquals("Popup blocked · tracker.org", PopupBlockingPolicy.popupBlockedMessage("https://www.tracker.org/ad"))
        assertEquals("Redirect blocked · tracker.org", PopupBlockingPolicy.redirectBlockedMessage("https://www.tracker.org/go"))
        assertTrue(PopupBlockingPolicy.tapOpens("https://example.com/a#sec1", "https://example.com/a#sec2"))
    }

    @Test
    fun earlyAuthRedirectAllowedWhileIdleCrossSiteRedirectBlocked() {
        val from = "https://app.example.com/login"
        val oauth = "https://accounts.other.com/oauth/authorize"
        val finishedAt = 10_000L
        // 400ms after load finish -> allowed (OAuth / payment / verification JS redirect)
        assertFalse(
            PopupBlockingPolicy.blocksRedirect(
                fromUrl = from,
                toUrl = oauth,
                navigationInFlight = false,
                pageFinishedAt = finishedAt,
                lastTouchAt = 0L,
                appLoadAt = 0L,
                now = finishedAt + 400L,
            ),
        )
        // 6000ms after load finish with no recent touch -> blocked
        assertTrue(
            PopupBlockingPolicy.blocksRedirect(
                fromUrl = from,
                toUrl = oauth,
                navigationInFlight = false,
                pageFinishedAt = finishedAt,
                lastTouchAt = 0L,
                appLoadAt = 0L,
                now = finishedAt + 6_000L,
            ),
        )
    }
}
