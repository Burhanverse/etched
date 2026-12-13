// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.engineapi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UrlParserTest {
    @Test
    fun parsesLocalhostAndPorts() {
        assertEquals("http://localhost:3000", UrlParser.parseOrSearch("localhost:3000"))
        assertEquals("http://localhost:8080/api", UrlParser.parseOrSearch("localhost:8080/api"))
    }

    @Test
    fun parsesIpv6() {
        assertEquals("http://[::1]:8080/test", UrlParser.parseOrSearch("[::1]:8080/test"))
    }

    @Test
    fun parsesBareDomainAsHttps() {
        assertEquals("https://example.org/docs", UrlParser.parseOrSearch("example.org/docs"))
    }

    @Test
    fun blocksJavascriptAndIntentSchemes() {
        val js = UrlParser.parseOrSearch("javascript:alert(1)")
        assertTrue(js.startsWith("https://duckduckgo.com/?q="))
        val intent = UrlParser.parseOrSearch("intent://scan/#Intent;end")
        assertTrue(intent.startsWith("https://duckduckgo.com/?q="))

        assertFalse(UrlParser.isSafeNavigationUrl("javascript:alert(1)", fromUserGesture = true))
        assertFalse(UrlParser.isSafeNavigationUrl("intent://foo", fromUserGesture = false))
        assertTrue(UrlParser.isSafeNavigationUrl("intent://foo", fromUserGesture = true))
    }

    @Test
    fun plainWordsBecomeSearchQuery() {
        val res = UrlParser.parseOrSearch("etched gecko browser")
        assertEquals("https://duckduckgo.com/?q=etched+gecko+browser", res)
    }
}
