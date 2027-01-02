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
    fun blocksJavascriptAndRoutesIntentSchemes() {
        assertTrue(UrlParser.classify("javascript:alert(1)") is UrlClassification.Blocked)
        assertTrue(UrlParser.classify("intent://scan/#Intent;end") is UrlClassification.ExternalIntent)

        assertFalse(UrlParser.isSafeNavigationUrl("javascript:alert(1)", fromUserGesture = true))
        assertFalse(UrlParser.isSafeNavigationUrl("intent://foo", fromUserGesture = false))
        assertTrue(UrlParser.isSafeNavigationUrl("intent://foo", fromUserGesture = true))
    }

    @Test
    fun plainWordsBecomeSearchQuery() {
        val res = UrlParser.parseOrSearch("etched gecko browser")
        assertEquals("https://duckduckgo.com/?q=etched+gecko+browser", res)
    }

    @Test
    fun classifierTableCoversSchemesHostsQueriesAndSecurity() {
        val extUrl = "moz-extension://12345678-1234-1234-1234-123456789abc/dashboard.html?tab=1#top"

        // Allowlisted URLs
        val urlCases = listOf(
            extUrl to extUrl,
            "  MOZ-EXTENSION://12345678-1234-1234-1234-123456789abc/options.html  " to
                "moz-extension://12345678-1234-1234-1234-123456789abc/options.html",
            "HTTPS://EXAMPLE.COM/Path?A=1#Hash" to "https://EXAMPLE.COM/Path?A=1#Hash",
            "ABOUT:BLANK" to "about:blank",
            "about:addons" to "about:addons",
            "about:config" to "about:config",
            "view-source:https://example.com/page" to "view-source:https://example.com/page",
            "view-source:$extUrl" to "view-source:$extUrl",
            "file:///sdcard/Download/test.html" to "file:///sdcard/Download/test.html",
            "data:text/html,<h1>hi</h1>" to "data:text/html,<h1>hi</h1>",
            "blob:https://example.com/550e8400-e29b-41d4-a716-446655440000" to
                "blob:https://example.com/550e8400-e29b-41d4-a716-446655440000",
            "localhost" to "http://localhost",
            "localhost:3000" to "http://localhost:3000",
            "127.0.0.1" to "http://127.0.0.1",
            "192.168.1.1:8080/admin" to "http://192.168.1.1:8080/admin",
            "[::1]:8080/test" to "http://[::1]:8080/test",
            "example.com:8443/path" to "https://example.com:8443/path",
        )
        urlCases.forEach { (input, expected) ->
            val res = UrlParser.classify(input)
            assertTrue("Expected Url for '$input' but got $res", res is UrlClassification.Url)
            assertEquals(expected, (res as UrlClassification.Url).url)
        }

        // External / intent schemes -> ExternalIntent, never Search
        listOf(
            "mailto:user@example.com",
            "MAILTO:user@example.com",
            "tel:+15551234567",
            "sms:12345",
            "geo:37.7749,-122.4194",
            "market://details?id=org.example",
            "intent://scan/#Intent;scheme=zxing;end",
        ).forEach { input ->
            val res = UrlParser.classify(input)
            assertTrue("Expected ExternalIntent for '$input' but got $res", res is UrlClassification.ExternalIntent)
        }

        // Dangerous or unsupported schemes -> Blocked, never Search
        listOf(
            "javascript:alert(1)",
            "JAVASCRIPT:void(0)",
            "vbscript:msgbox(1)",
            "view-source:javascript:alert(1)",
            "chrome://settings",
            "resource://gre/modules/Foo.jsm",
        ).forEach { input ->
            val res = UrlParser.classify(input)
            assertTrue("Expected Blocked for '$input' but got $res", res is UrlClassification.Blocked)
        }

        // data: and blob: are only allowed when TYPED
        assertTrue(UrlParser.classify("data:text/html,hi", source = InputSource.SUGGESTION) is UrlClassification.Blocked)
        assertTrue(UrlParser.classify("blob:https://example.com/1", source = InputSource.EXTERNAL_INTENT) is UrlClassification.Blocked)

        // External VIEW / SHARE intents must never open moz-extension:// or file://
        assertTrue(UrlParser.classify(extUrl, source = InputSource.EXTERNAL_INTENT) is UrlClassification.Blocked)
        assertTrue(UrlParser.classify(extUrl, source = InputSource.SHARE_IN) is UrlClassification.Blocked)
        assertTrue(UrlParser.classify("file:///sdcard/a.html", source = InputSource.EXTERNAL_INTENT) is UrlClassification.Blocked)

        // Unknown schemes -> UnknownScheme, never Search
        listOf(
            "unknown://x",
            "ftp://files.example.com/a.zip",
            "custom+app://open/item",
        ).forEach { input ->
            val res = UrlParser.classify(input)
            assertTrue("Expected UnknownScheme for '$input' but got $res", res is UrlClassification.UnknownScheme)
        }

        // Plain words, file paths without scheme, dotted code/file tokens, queries with colons -> Search
        listOf(
            "etched browser",
            "/sdcard/Download/test.html",
            "node.js",
            "index.html",
            "v2.0",
            "c++: tutorial",
            "note: meeting at 3pm",
        ).forEach { input ->
            val res = UrlParser.classify(input)
            assertTrue("Expected Search for '$input' but got $res", res is UrlClassification.Search)
        }
    }

    @Test
    fun extensionDisplayNeverExposesRawUuidAndHistoryExcludesSpecialUrls() {
        val uuid = "12345678-1234-1234-1234-123456789abc"
        val url = "moz-extension://$uuid/dashboard.html"
        assertEquals("Extension page", UrlParser.displayHost(url))
        assertFalse(UrlParser.displayHost(url).contains(uuid))

        val ext = ExtensionInfo(
            id = "uBlock0@raymondhill.net",
            name = "uBlock Origin",
            version = "1.60.0",
            baseUrl = "moz-extension://$uuid/",
            optionsPageUrl = url,
        )
        val matched = UrlParser.formatCompactDisplay(url, listOf(ext))
        assertTrue(matched.isExtensionPage)
        assertEquals("uBlock Origin", matched.primaryText)
        assertEquals("Extension page", matched.secondaryIndicator)
        assertEquals("uBlock0@raymondhill.net", matched.extensionId)

        val unmatched = UrlParser.formatCompactDisplay("moz-extension://aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee/opt.html", emptyList())
        assertTrue(unmatched.isExtensionPage)
        assertEquals("Extension", unmatched.primaryText)
        assertEquals("Extension page", unmatched.secondaryIndicator)

        assertTrue(UrlParser.isExcludedFromHistory(url))
        assertTrue(UrlParser.isExcludedFromHistory("about:blank"))
        assertTrue(UrlParser.isExcludedFromHistory("about:addons"))
        assertTrue(UrlParser.isExcludedFromHistory("data:text/html,hi"))
        assertTrue(UrlParser.isExcludedFromHistory("blob:https://example.com/1"))
        assertFalse(UrlParser.isExcludedFromHistory("https://example.com/"))
    }

    @Test
    fun `web navigation, share in, and paste-and-go block sensitive schemes`() {
        for (source in listOf(
            InputSource.WEB_NAVIGATION,
            InputSource.SHARE_IN,
            InputSource.EXTERNAL_INTENT,
            InputSource.PASTE_AND_GO,
        )) {
            assertTrue(UrlParser.classify("file:///etc/passwd", source = source) is UrlClassification.Blocked)
            assertTrue(UrlParser.classify("data:text/html,<script>", source = source) is UrlClassification.Blocked)
            assertTrue(UrlParser.classify("blob:https://example.com/1", source = source) is UrlClassification.Blocked)
            assertTrue(UrlParser.classify("moz-extension://id/page.html", source = source) is UrlClassification.Blocked)
            assertTrue(UrlParser.classify("https://example.com", source = source) is UrlClassification.Url)
        }
        assertFalse(UrlParser.isSafeNavigationUrl("java\tscript:alert(1)", fromUserGesture = true, isDirectNavigation = true))
        assertFalse(UrlParser.isSafeNavigationUrl("content://com.example/secret", fromUserGesture = true, isDirectNavigation = false))
        assertFalse(UrlParser.isSafeNavigationUrl("chrome://settings", fromUserGesture = true, isDirectNavigation = true))
    }

    @Test
    fun `extension source preserves queries and fragments while web triggers stay blocked`() {
        val uuid = "12345678-1234-1234-1234-123456789abc"
        val otherUuid = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee"
        val onboardingUrl = "moz-extension://$uuid/ui/options.html?onboarding#section"

        val extClassified = UrlParser.classify(onboardingUrl, source = InputSource.EXTENSION)
        assertTrue(extClassified is UrlClassification.Url)
        assertEquals(onboardingUrl, (extClassified as UrlClassification.Url).url)

        val typedClassified = UrlParser.classify(onboardingUrl, source = InputSource.TYPED)
        assertTrue(typedClassified is UrlClassification.Url)
        assertEquals(onboardingUrl, (typedClassified as UrlClassification.Url).url)

        assertTrue(
            UrlParser.isSafeNavigationUrl(
                url = onboardingUrl,
                isDirectNavigation = true,
            ),
        )
        assertTrue(
            UrlParser.isSafeNavigationUrl(
                url = onboardingUrl,
                isDirectNavigation = false,
                triggerUri = "moz-extension://$uuid/bg.html",
            ),
        )
        assertTrue(
            UrlParser.isSafeNavigationUrl(
                url = onboardingUrl,
                isDirectNavigation = false,
                triggerUri = null,
                extensionSessionOrigin = "moz-extension://$uuid/",
            ),
        )
        assertTrue(
            UrlParser.isSafeNavigationUrl(
                url = onboardingUrl,
                isDirectNavigation = false,
                triggerUri = null,
                currentPageUrl = "moz-extension://$uuid/ui/options.html",
            ),
        )

        // Web content and cross-extension triggers must never open moz-extension:// pages.
        assertFalse(
            UrlParser.isSafeNavigationUrl(
                url = onboardingUrl,
                fromUserGesture = true,
                isDirectNavigation = false,
                triggerUri = "https://example.com/page",
            ),
        )
        assertFalse(
            UrlParser.isSafeNavigationUrl(
                url = onboardingUrl,
                fromUserGesture = true,
                isDirectNavigation = false,
                triggerUri = "http://example.com/page",
            ),
        )
        assertFalse(
            UrlParser.isSafeNavigationUrl(
                url = onboardingUrl,
                fromUserGesture = true,
                isDirectNavigation = false,
                triggerUri = "moz-extension://$otherUuid/page.html",
            ),
        )
        assertFalse(
            UrlParser.isSafeNavigationUrl(
                url = onboardingUrl,
                fromUserGesture = true,
                isDirectNavigation = false,
                triggerUri = null,
                currentPageUrl = "https://example.com/page",
                extensionSessionOrigin = null,
            ),
        )
    }

    @Test
    fun `displayHost strips userinfo, bidi, zero-width, and converts mixed-script idn to punycode`() {
        assertEquals("evil.com", UrlParser.displayHost("https://google.com@evil.com/login"))
        assertEquals("example.com", UrlParser.displayHost("https://exa\u200Bmple.com/\u202Egpj.exe"))
        assertEquals("data: page", UrlParser.displayHost("data:text/html,https://google.com"))
        assertEquals("file: local document", UrlParser.displayHost("file:///sdcard/Download/bank.html"))
        // Mixed Latin + Cyrillic 'а' (U+0430) in label -> punycode xn--
        val spoofed = "https://goog\u0430l.com/test"
        val displayed = UrlParser.displayHost(spoofed)
        assertTrue("Expected punycode xn-- for mixed script host, got: $displayed", displayed.startsWith("xn--"))
    }

    @Test
    fun `content-initiated blob allows same origin without gesture and denies cross origin or file`() {
        val blobUrl = "blob:https://gitdiagram.com/550e8400-e29b-41d4-a716-446655440000"
        val extUuid = "12345678-1234-1234-1234-123456789abc"

        // Same-origin blob allowed without user gesture via triggerUri, currentPageUrl, or normalized :443.
        assertTrue(
            UrlParser.isSafeNavigationUrl(
                url = blobUrl,
                fromUserGesture = false,
                isDirectNavigation = false,
                triggerUri = "https://gitdiagram.com/burhancodes/etched",
            ),
        )
        assertTrue(
            UrlParser.isSafeNavigationUrl(
                url = blobUrl,
                fromUserGesture = false,
                isDirectNavigation = false,
                triggerUri = null,
                currentPageUrl = "https://gitdiagram.com:443/burhancodes/etched",
            ),
        )
        assertTrue(
            UrlParser.isSafeNavigationUrl(
                url = "blob:moz-extension://$extUuid/550e8400-e29b-41d4-a716-446655440000",
                fromUserGesture = false,
                isDirectNavigation = false,
                triggerUri = "moz-extension://$extUuid/options.html",
            ),
        )

        // Cross-origin, scheme/port mismatch, userinfo, null origin, and missing source denied.
        assertFalse(
            UrlParser.isSafeNavigationUrl(
                url = blobUrl,
                fromUserGesture = true,
                isDirectNavigation = false,
                triggerUri = "https://evil.com/page",
                currentPageUrl = "https://gitdiagram.com/burhancodes/etched",
            ),
        )
        assertFalse(
            UrlParser.isSafeNavigationUrl(
                url = blobUrl,
                fromUserGesture = true,
                isDirectNavigation = false,
                triggerUri = "https://sub.gitdiagram.com/page",
            ),
        )
        assertFalse(
            UrlParser.isSafeNavigationUrl(
                url = blobUrl,
                fromUserGesture = true,
                isDirectNavigation = false,
                triggerUri = "http://gitdiagram.com/page",
            ),
        )
        assertFalse(
            UrlParser.isSafeNavigationUrl(
                url = blobUrl,
                fromUserGesture = true,
                isDirectNavigation = false,
                triggerUri = "https://gitdiagram.com:8443/page",
            ),
        )
        assertFalse(
            UrlParser.isSafeNavigationUrl(
                url = "blob:null/550e8400-e29b-41d4-a716-446655440000",
                fromUserGesture = true,
                isDirectNavigation = false,
                triggerUri = "https://gitdiagram.com/page",
            ),
        )
        assertFalse(
            UrlParser.isSafeNavigationUrl(
                url = "blob:file:///etc/passwd",
                fromUserGesture = true,
                isDirectNavigation = false,
                triggerUri = "https://gitdiagram.com/page",
            ),
        )
        assertFalse(
            UrlParser.isSafeNavigationUrl(
                url = "blob:https://user@gitdiagram.com/id",
                fromUserGesture = true,
                isDirectNavigation = false,
                triggerUri = "https://gitdiagram.com/page",
            ),
        )
        assertFalse(
            UrlParser.isSafeNavigationUrl(
                url = blobUrl,
                fromUserGesture = true,
                isDirectNavigation = false,
            ),
        )

        // file: stays blocked for content navigation even with user gesture.
        assertFalse(
            UrlParser.isSafeNavigationUrl(
                url = "file:///etc/passwd",
                fromUserGesture = true,
                isDirectNavigation = false,
                triggerUri = "https://example.com/",
            ),
        )
    }

    @Test
    fun `content-initiated data allows safe download mimes and blocks top-level html or svg pages`() {
        val page = "https://example.com/export"
        assertTrue(
            UrlParser.isSafeNavigationUrl(
                url = "data:image/png;base64,iVBORw0KGgo=",
                fromUserGesture = false,
                isDirectNavigation = false,
                triggerUri = page,
            ),
        )
        assertTrue(
            UrlParser.isSafeNavigationUrl(
                url = "data:application/octet-stream;base64,AA==",
                fromUserGesture = false,
                isDirectNavigation = false,
                currentPageUrl = page,
            ),
        )
        assertTrue(
            UrlParser.isSafeNavigationUrl(
                url = "data:text/plain;charset=utf-8,hello",
                fromUserGesture = false,
                isDirectNavigation = false,
                triggerUri = page,
            ),
        )
        assertTrue(
            UrlParser.isSafeNavigationUrl(
                url = "data:text/csv,a,b",
                fromUserGesture = false,
                isDirectNavigation = false,
                triggerUri = page,
            ),
        )
        assertTrue(
            UrlParser.isSafeNavigationUrl(
                url = "data:application/json,%7B%7D",
                fromUserGesture = false,
                isDirectNavigation = false,
                triggerUri = page,
            ),
        )

        // Phishing/document data: URLs must remain blocked from web content even with user gesture.
        for (blocked in listOf(
            "data:text/html,<h1>phish</h1>",
            "data:text/html;base64,PGgxPnBoaXNoPC9oMT4=",
            "data:application/xhtml+xml,<html/>",
            "data:image/svg+xml,<svg/>",
            "data:text/xml,<a/>",
            "data:application/xml,<a/>",
            "data:,bare",
            "data:text/javascript,alert(1)",
        )) {
            assertFalse(
                "Expected $blocked to be blocked",
                UrlParser.isSafeNavigationUrl(
                    url = blocked,
                    fromUserGesture = true,
                    isDirectNavigation = false,
                    triggerUri = page,
                ),
            )
        }

        // No http(s) source -> blocked; direct navigation (e.g. error page) -> allowed.
        assertFalse(
            UrlParser.isSafeNavigationUrl(
                url = "data:image/png;base64,AA==",
                fromUserGesture = true,
                isDirectNavigation = false,
                currentPageUrl = "about:blank",
            ),
        )
        assertTrue(
            UrlParser.isSafeNavigationUrl(
                url = "data:text/html;base64,PGgxPmVycm9yPC9oMT4=",
                isDirectNavigation = true,
            ),
        )
    }

    @Test
    fun aboutConfigRequiresOptInAndDirectNavigation() {
        assertFalse(
            UrlParser.isSafeNavigationUrl(
                url = "about:config",
                fromUserGesture = true,
                isDirectNavigation = true,
                allowAboutConfig = false,
            ),
        )
        assertFalse(
            UrlParser.isSafeNavigationUrl(
                url = "about:config",
                fromUserGesture = true,
                isDirectNavigation = false,
                allowAboutConfig = true,
            ),
        )
        assertTrue(
            UrlParser.isSafeNavigationUrl(
                url = "about:config",
                fromUserGesture = true,
                isDirectNavigation = true,
                allowAboutConfig = true,
            ),
        )
    }
}
