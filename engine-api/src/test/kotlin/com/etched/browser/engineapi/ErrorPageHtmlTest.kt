// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.engineapi

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ErrorPageHtmlTest {

    @Test
    fun `render escapes html injection in target label`() {
        val html = ErrorPageHtml.render("<script>alert(1)</script>\"'&", 404, LoadErrorKind.GENERAL)
        assertFalse(html.contains("<script>alert(1)</script>"))
        assertTrue(html.contains("&lt;script&gt;alert(1)&lt;/script&gt;&quot;&#39;&amp;"))
    }

    @Test
    fun `security and safebrowsing errors omit retry bypass and clarify risk`() {
        val tlsHtml = ErrorPageHtml.render("expired.badssl.com", -12288, LoadErrorKind.SECURITY)
        assertTrue(tlsHtml.contains("Connection is not secure"))
        assertTrue(tlsHtml.contains("TLS/certificate error"))
        assertFalse(tlsHtml.contains("location.reload()"))

        val sbHtml = ErrorPageHtml.render("phish.example", -1, LoadErrorKind.SAFE_BROWSING)
        assertTrue(sbHtml.contains("Deceptive or unsafe site"))
        assertFalse(sbHtml.contains("location.reload()"))
        assertTrue(sbHtml.contains("history.back()"))
    }

    @Test
    fun `classifies offline, dns, timeout, redirect loop, https-only, and light theme`() {
        val offline = ErrorPageHtml.render("example.com", -1, LoadErrorKind.GENERAL, LoadErrorReason.OFFLINE)
        assertTrue(offline.contains("You&#39;re offline"))
        assertTrue(offline.contains("location.reload()"))
        assertTrue(offline.contains("prefers-color-scheme:light"))

        val dns = ErrorPageHtml.render("missing.example", -2, LoadErrorKind.GENERAL, LoadErrorReason.UNKNOWN_HOST)
        assertTrue(dns.contains("Server not found"))

        val timeout = ErrorPageHtml.render("slow.example", -3, LoadErrorKind.GENERAL, LoadErrorReason.TIMEOUT)
        assertTrue(timeout.contains("Connection timed out"))

        val loop = ErrorPageHtml.render("loop.example", -4, LoadErrorKind.GENERAL, LoadErrorReason.REDIRECT_LOOP)
        assertTrue(loop.contains("Too many redirects"))

        val httpsOnly = ErrorPageHtml.render("http.example", -5, LoadErrorKind.SECURITY, LoadErrorReason.HTTPS_ONLY)
        assertTrue(httpsOnly.contains("Secure connection unavailable"))
        assertFalse(httpsOnly.contains("location.reload()"))
    }

    @Test
    fun `strict certificates explains no-bypass policy and omits reload`() {
        val html = ErrorPageHtml.render(
            "self-signed.badssl.com",
            -12288,
            LoadErrorKind.SECURITY,
            LoadErrorReason.BAD_CERT,
            strictCertificates = true,
        )
        assertTrue(html.contains("Strict certificate checking blocked"))
        assertTrue(html.contains("Bypassing is disabled"))
        assertFalse(html.contains("location.reload()"))
        assertTrue(html.contains("history.back()"))
    }
}
