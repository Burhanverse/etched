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
    }
}
