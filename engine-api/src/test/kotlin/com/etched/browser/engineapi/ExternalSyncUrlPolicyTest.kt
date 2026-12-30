// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.engineapi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ExternalSyncUrlPolicyTest {

    @Test
    fun acceptsHttpAndHttpsAndRejectsInternalOrMalformedSchemes() {
        assertEquals("https://example.com/path", ExternalSyncUrlPolicy.sanitizeHttpUrl("https://example.com/path"))
        assertEquals("http://example.org", ExternalSyncUrlPolicy.sanitizeHttpUrl("http://example.org"))

        assertNull(ExternalSyncUrlPolicy.sanitizeHttpUrl("moz-extension://uuid/options.html"))
        assertNull(ExternalSyncUrlPolicy.sanitizeHttpUrl("file:///etc/passwd"))
        assertNull(ExternalSyncUrlPolicy.sanitizeHttpUrl("javascript:alert(1)"))
        assertNull(ExternalSyncUrlPolicy.sanitizeHttpUrl("data:text/html,hi"))
        assertNull(ExternalSyncUrlPolicy.sanitizeHttpUrl("about:config"))
        assertNull(ExternalSyncUrlPolicy.sanitizeHttpUrl("httpfoo:bar"))
        assertNull(ExternalSyncUrlPolicy.sanitizeHttpUrl("   "))
        assertNull(ExternalSyncUrlPolicy.sanitizeHttpUrl(null))
    }
}
