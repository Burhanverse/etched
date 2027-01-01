// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Tara Browser (https://github.com/Kjell6/Tara-Browser), GPL-3.0

package com.etched.browser.browser

import com.etched.browser.engineapi.COOKIE_BANNER_CONFIRM_MS
import com.etched.browser.engineapi.CookieBannerClicks
import com.etched.browser.engineapi.CookieBannerMode
import com.etched.browser.engineapi.FilterRuleConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CookieBannerTest {

    @Test
    fun legacySwitchMigratesCleanlyAndStoredModeWins() {
        assertEquals(CookieBannerMode.DECLINE, CookieBannerMode.fromStorage(null, null))
        assertEquals(CookieBannerMode.DECLINE, CookieBannerMode.fromStorage(null, true))
        assertEquals(CookieBannerMode.OFF, CookieBannerMode.fromStorage(null, false))
        assertEquals(CookieBannerMode.ACCEPT, CookieBannerMode.fromStorage("accept", false))
        assertEquals(CookieBannerMode.DECLINE, CookieBannerMode.fromStorage("decline", false))
        assertEquals(CookieBannerMode.OFF, CookieBannerMode.fromStorage("off", true))
        assertEquals(CookieBannerMode.OFF, CookieBannerMode.fromStorage("unknown", false))
    }

    @Test
    fun perSiteOffIsProfileScopedAndNormalizesWww() {
        val initial = FilterRuleConfig(cookieBannerMode = CookieBannerMode.DECLINE)
        val toggled = initial.toggleCookieBannerSiteOff("default", "WWW.News.Example.")
        assertFalse(toggled.isCookieBannerEnabledFor("default", "news.example"))
        assertTrue(toggled.isCookieBannerEnabledFor("default", "other.example"))
        assertTrue(toggled.isCookieBannerEnabledFor("work", "news.example"))

        val backOn = toggled.toggleCookieBannerSiteOff("default", "news.example")
        assertTrue(backOn.isCookieBannerEnabledFor("default", "news.example"))
    }

    @Test
    fun confirmIsAnsweredOnlyJustAfterAutomatedClickOnSameOrigin() {
        var now = 100_000L
        val clicks = CookieBannerClicks { now }
        val site = "https://a.example"
        fun answers(mode: CookieBannerMode = CookieBannerMode.DECLINE, url: String? = "https://a.example:443/page?x") =
            clicks.answersConfirm(mode, url)

        assertFalse(answers())

        clicks.reported("click", site)
        assertFalse(answers(CookieBannerMode.OFF))
        assertFalse(answers(url = "https://b.example/"))
        assertFalse(answers(url = "https://a.example@b.example/"))
        assertFalse(answers(url = "http://a.example/"))
        assertTrue(answers())
        assertFalse("Each click answers only one confirm", answers())

        clicks.reported("click", site)
        now += COOKIE_BANNER_CONFIRM_MS + 1L
        assertFalse(answers(CookieBannerMode.ACCEPT))

        clicks.reported("click", site)
        clicks.reported("input", site)
        assertFalse(answers())

        clicks.reported("click", site)
        clicks.forget()
        assertFalse(answers())
    }
}
