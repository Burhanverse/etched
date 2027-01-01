// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.engineapi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SiteCookiePolicyTest {

    @Test
    fun inspectableHttpUrlRejectsNonWebSchemes() {
        assertTrue(SiteCookiePolicy.isInspectableHttpUrl("https://example.com/a"))
        assertTrue(SiteCookiePolicy.isInspectableHttpUrl("http://example.com"))
        assertFalse(SiteCookiePolicy.isInspectableHttpUrl("about:blank"))
        assertFalse(SiteCookiePolicy.isInspectableHttpUrl("moz-extension://id/index.html"))
        assertFalse(SiteCookiePolicy.isInspectableHttpUrl("data:text/html,hi"))
    }

    @Test
    fun removalUrlNormalizesLeadingDotAndBlocksInvalidDomains() {
        val cookie = SiteCookie(
            name = "sid",
            value = "secret",
            domain = ".example.com",
            path = "account",
            secure = true,
            storeId = "firefox-default",
        )
        assertEquals("https://example.com/account", SiteCookiePolicy.removalUrl("https://sub.example.com", cookie))

        val bad = cookie.copy(domain = "bad/domain.com")
        assertNull(SiteCookiePolicy.removalUrl("https://example.com", bad))
    }
}
