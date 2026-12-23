// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import com.etched.browser.engineapi.WebAppDisplayMode
import com.etched.browser.engineapi.WebAppOrientation
import com.etched.browser.engineapi.WebAppRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WebAppManifestValidatorTest {
    @Test
    fun parsesValidStandaloneManifestAndChecksScope() {
        val json = """
            {
              "name": "Example App",
              "short_name": "ExApp",
              "start_url": "/app/index.html",
              "scope": "/app/",
              "display": "standalone",
              "orientation": "portrait",
              "theme_color": "#112233",
              "background_color": "#ffffff",
              "icons": [
                {"src": "/icons/192.png", "sizes": "192x192", "type": "image/png"},
                {"src": "/icons/512.png", "sizes": "512x512", "type": "image/png", "purpose": "any maskable"}
              ]
            }
        """.trimIndent()
        val m = WebAppManifestValidator.validate(json, "https://example.com/app/home", "Fallback")
        assertNotNull(m)
        m!!
        assertTrue(m.isInstallable)
        assertEquals("Example App", m.name)
        assertEquals("ExApp", m.shortName)
        assertEquals("https://example.com/app/index.html", m.startUrl)
        assertEquals("https://example.com/app/", m.scope)
        assertEquals("https://example.com", m.origin)
        assertEquals(WebAppDisplayMode.STANDALONE, m.display)
        assertEquals(WebAppOrientation.PORTRAIT, m.orientation)
        assertEquals(0xFF112233.toInt(), m.themeColorArgb)
        assertEquals(0xFFFFFFFF.toInt(), m.backgroundColorArgb)
        assertEquals("https://example.com/icons/512.png", WebAppManifestValidator.pickBestIcon(m.icons)?.url)

        val record = WebAppRecord(
            id = WebAppManifestValidator.appIdFor("default", m.startUrl),
            profileId = "default",
            name = m.name,
            shortName = m.shortName,
            startUrl = m.startUrl,
            scope = m.scope,
            origin = m.origin,
        )
        assertTrue(WebAppManifestValidator.isInScope("https://example.com/app/settings", record))
        assertFalse(WebAppManifestValidator.isInScope("https://example.com/app2/settings", record))
        assertFalse(WebAppManifestValidator.isInScope("https://evil.example/app/settings", record))
        assertFalse(WebAppManifestValidator.isInScope("javascript:alert(1)", record))
    }

    @Test
    fun rejectsHostileSchemesCrossOriginStartAndOversizedInputs() {
        assertNull(
            WebAppManifestValidator.validate(
                """{"name":"X","start_url":"https://evil.example/","display":"standalone"}""",
                "https://good.example/",
            ),
        )
        assertNull(
            WebAppManifestValidator.validate(
                """{"name":"X","scope":"https://evil.example/","display":"standalone"}""",
                "https://good.example/",
            ),
        )
        assertNull(
            WebAppManifestValidator.validate(
                """{"name":"X","start_url":"javascript:alert(1)","display":"standalone"}""",
                "https://good.example/",
            ),
        )
        assertNull(
            WebAppManifestValidator.validate(
                """{"name":"X","start_url":"/other","scope":"/app/","display":"standalone"}""",
                "https://good.example/app/",
            ),
        )
        assertNull(
            WebAppManifestValidator.validate(
                """{"name":"X","display":"standalone"}""",
                "file:///etc/passwd",
            ),
        )
        val huge = "a".repeat(WebAppManifestValidator.MAX_MANIFEST_JSON_CHARS + 10)
        assertNull(WebAppManifestValidator.validate(huge, "https://good.example/"))
        val browserOnly = WebAppManifestValidator.validate(
            """{"name":"Docs","display":"browser"}""",
            "https://good.example/",
        )
        assertNotNull(browserOnly)
        assertFalse(browserOnly!!.isInstallable)
        val sanitized = WebAppManifestValidator.validate(
            """{"name":"Hi\u0000\nWorld","display":"standalone","icons":[{"src":"javascript:1"},{"src":"data:image/png;base64,abc"},{"src":"/ok.png","sizes":"192x192"}]}""",
            "https://good.example/",
        )!!
        assertEquals("Hi World", sanitized.name)
        assertEquals(1, sanitized.icons.size)
        assertEquals("https://good.example/ok.png", sanitized.icons[0].url)
    }
}
