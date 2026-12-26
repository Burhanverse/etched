// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Tara Browser (https://github.com/Kjell6/Tara-Browser), GPL-3.0

package com.etched.browser.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ShareIntentParserTest {

    @Test
    fun extractsUrlFromMixedShareText() {
        val res = ShareIntentParser.parse("Great article https://example.org/post?a=1")
        assertTrue(res is ParsedSharePayload.WebUrl)
        val web = res as ParsedSharePayload.WebUrl
        assertEquals("https://example.org/post?a=1", web.url)
        assertEquals("Great article", web.title)
    }

    @Test
    fun treatsPlainTextAsSearchQuery() {
        val res = ShareIntentParser.parse("etched browser android")
        assertEquals(ParsedSharePayload.SearchQuery("etched browser android"), res)
    }

    @Test
    fun rejectsDangerousSchemes() {
        assertEquals(ParsedSharePayload.Unsupported, ShareIntentParser.parse("javascript:alert(1)"))
        assertEquals(ParsedSharePayload.Unsupported, ShareIntentParser.parse("file:///etc/passwd"))
        assertEquals(ParsedSharePayload.Unsupported, ShareIntentParser.parse("data:text/html,<h1>hi</h1>"))
        assertEquals(ParsedSharePayload.Unsupported, ShareIntentParser.parse("   "))
    }
}
