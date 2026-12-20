// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.engineapi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SitePermissionPolicyTest {

    @Test
    fun `unhandled content permissions default to deny`() {
        assertEquals(
            ContentPermissionDecision.DENY,
            SitePermissionPolicy.classifyContentPermission(
                isGeolocation = false,
                isNotification = false,
                isAutoplayInaudible = false,
            ),
        )
        assertEquals(
            ContentPermissionDecision.ALLOW_SILENT,
            SitePermissionPolicy.classifyContentPermission(
                isGeolocation = false,
                isNotification = false,
                isAutoplayInaudible = true,
            ),
        )
        assertEquals(
            ContentPermissionDecision.PROMPT_LOCATION,
            SitePermissionPolicy.classifyContentPermission(
                isGeolocation = true,
                isNotification = false,
                isAutoplayInaudible = false,
            ),
        )
    }

    @Test
    fun `originKey separates http and https and strips userinfo`() {
        val httpsKey = SitePermissionPolicy.originKey("https://user:pass@Example.com:443/path")
        val httpKey = SitePermissionPolicy.originKey("http://Example.com/path")
        assertEquals("https://example.com", httpsKey)
        assertEquals("http://example.com", httpKey)
        assertNotEquals(httpsKey, httpKey)
        assertNull(SitePermissionPolicy.originKey("data:text/html,hello"))
        assertNull(SitePermissionPolicy.originKey("file:///etc/passwd"))
    }

    @Test
    fun `sensitive permissions require https or localhost`() {
        assertTrue(SitePermissionPolicy.isSecureOriginForSensitivePermission("https://example.com"))
        assertTrue(SitePermissionPolicy.isSecureOriginForSensitivePermission("http://localhost:8080"))
        assertTrue(SitePermissionPolicy.isSecureOriginForSensitivePermission("http://127.0.0.1/app"))
        assertFalse(SitePermissionPolicy.isSecureOriginForSensitivePermission("http://example.com"))
        assertFalse(SitePermissionPolicy.isSecureOriginForSensitivePermission("file:///tmp/a.html"))
    }
}
