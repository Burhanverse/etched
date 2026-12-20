// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.engineapi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FaviconPipelineTest {

    @Test
    fun `origin normalization strips www and default ports while keeping non-default ports`() {
        assertEquals("github.com", FaviconUrlPolicy.originKey("https://www.github.com/torvalds/linux"))
        assertEquals("github.com", FaviconUrlPolicy.originKey("https://github.com:443/explore"))
        assertEquals("example.com:8443", FaviconUrlPolicy.originKey("https://www.example.com:8443/app"))
        assertEquals("en.wikipedia.org", FaviconUrlPolicy.originKey("https://en.wikipedia.org/wiki/Firefox"))
        assertNull(FaviconUrlPolicy.originKey("http://127.0.0.1:8080/"))
        assertNull(FaviconUrlPolicy.originKey("http://localhost:3000/"))
        assertNull(FaviconUrlPolicy.originKey("http://[::1]:8080/"))
        assertNull(FaviconUrlPolicy.originKey("about:blank"))
        assertNull(FaviconUrlPolicy.originKey("moz-extension://12345678-1234-1234-1234-123456789abc/opt.html"))
    }

    @Test
    fun `same-site redirect and candidate resolution enforce https and reject third-party hosts`() {
        assertTrue(FaviconUrlPolicy.isSameSiteRedirect("https://example.com", "https://www.example.com/icon.png"))
        assertTrue(FaviconUrlPolicy.isSameSiteRedirect("https://en.wikipedia.org", "https://wikipedia.org/static/favicon.ico"))
        assertFalse(FaviconUrlPolicy.isSameSiteRedirect("https://example.com", "http://example.com/icon.png"))
        assertFalse(FaviconUrlPolicy.isSameSiteRedirect("https://example.com", "https://www.google.com/s2/favicons"))
        assertFalse(FaviconUrlPolicy.isSameSiteRedirect("https://github.com", "https://githubassets.com/favicon.png"))

        assertEquals(
            "https://example.com/assets/icon.png",
            FaviconUrlPolicy.resolveCandidateUrl("/assets/icon.png", "https://example.com/docs/page"),
        )
        assertNull(FaviconUrlPolicy.resolveCandidateUrl("http://example.com/icon.png", "https://example.com/"))
        assertNull(FaviconUrlPolicy.resolveCandidateUrl("data:image/png;base64,AAA", "https://example.com/"))
    }

    @Test
    fun `candidate selection ranks raster sizes skips svg mask-icon http and oversize`() {
        val candidates = listOf(
            FaviconCandidate("https://example.com/mask.svg", rel = "mask-icon", type = "image/svg+xml"),
            FaviconCandidate("https://example.com/vector.svg", rel = "icon", type = "image/svg+xml"),
            FaviconCandidate("http://example.com/insecure.png", rel = "icon", sizes = "192x192", type = "image/png"),
            FaviconCandidate("https://thirdparty.cdn/icon.png", rel = "icon", sizes = "192x192", type = "image/png"),
            FaviconCandidate("https://example.com/huge.png", rel = "icon", sizes = "2048x2048", type = "image/png"),
            FaviconCandidate("https://example.com/tiny.png", rel = "icon", sizes = "12x12", type = "image/png"),
            FaviconCandidate("https://example.com/med.png", rel = "icon", sizes = "32x32", type = "image/png"),
            FaviconCandidate("https://example.com/apple-180.png", rel = "apple-touch-icon", sizes = "180x180", type = "image/png"),
            FaviconCandidate("https://example.com/unknown.png", rel = "icon"),
        )

        val ordered = FaviconCandidateSelector.selectOrdered(candidates, "https://example.com/home", targetSizePx = 72)
        assertEquals("https://example.com/apple-180.png", ordered.first())
        assertTrue(ordered.contains("https://example.com/med.png"))
        assertTrue(ordered.contains("https://example.com/favicon.ico"))
        assertFalse(ordered.any { it.contains("svg") })
        assertFalse(ordered.any { it.startsWith("http://") })
        assertFalse(ordered.any { it.contains("thirdparty.cdn") })
        assertFalse(ordered.any { it.contains("huge.png") })
        assertFalse(ordered.any { it.contains("tiny.png") })
    }

    @Test
    fun `candidate selection falls back to origin favicon ico when no candidates exist`() {
        val ordered = FaviconCandidateSelector.selectOrdered(emptyList(), "https://news.ycombinator.com/item?id=1")
        assertEquals(listOf("https://news.ycombinator.com/favicon.ico"), ordered)
    }

    @Test
    fun `surface classification and search engine icon url cover all fallback types`() {
        assertEquals(FaviconSurfaceKind.WEB, FaviconUrlPolicy.classifySurface("https://github.com/"))
        assertEquals(FaviconSurfaceKind.IP_OR_LOCALHOST, FaviconUrlPolicy.classifySurface("http://127.0.0.1:8080/"))
        assertEquals(FaviconSurfaceKind.IP_OR_LOCALHOST, FaviconUrlPolicy.classifySurface("http://localhost:3000"))
        assertEquals(FaviconSurfaceKind.IP_OR_LOCALHOST, FaviconUrlPolicy.classifySurface("http://[::1]:8080"))
        assertEquals(FaviconSurfaceKind.INTERNAL, FaviconUrlPolicy.classifySurface("about:blank"))
        assertEquals(FaviconSurfaceKind.INTERNAL, FaviconUrlPolicy.classifySurface("about:config"))
        assertEquals(FaviconSurfaceKind.EXTENSION, FaviconUrlPolicy.classifySurface("moz-extension://uuid/dashboard.html"))
        assertEquals(FaviconSurfaceKind.DOCUMENT, FaviconUrlPolicy.classifySurface("file:///sdcard/doc.html"))
        assertEquals(FaviconSurfaceKind.DOCUMENT, FaviconUrlPolicy.classifySurface("https://example.com/paper.pdf?dl=1"))

        assertEquals("https://duckduckgo.com", FaviconUrlPolicy.searchEngineIconUrl(SearchEngine.byId("ddg")))
        assertEquals("https://www.google.com", FaviconUrlPolicy.searchEngineIconUrl(SearchEngine.byId("google")))
        assertEquals("https://search.brave.com", FaviconUrlPolicy.searchEngineIconUrl(SearchEngine.byId("brave")))
        val custom = SearchEngine("custom", "SearXNG", "https://search.example.org/search?q={q}")
        assertEquals("https://search.example.org", FaviconUrlPolicy.searchEngineIconUrl(custom))
    }

    @Test
    fun `contrast analyzer selects light or dark plate only for low-contrast transparent icons`() {
        // Dark monochrome transparent icon (50% transparent, dark opaque pixels) on dark chip
        val darkIconPixels = IntArray(100) { idx ->
            if (idx < 50) 0x00000000 else 0xFF101010.toInt()
        }
        val darkStats = FaviconContrastAnalyzer.analyzePixels(darkIconPixels)
        assertTrue(darkStats.hasTransparency)
        assertEquals(
            FaviconContrastAnalyzer.ContrastPlate.LIGHT,
            FaviconContrastAnalyzer.chooseContrastPlate(darkStats, chipBgLuminance = 0.05f),
        )
        assertEquals(
            FaviconContrastAnalyzer.ContrastPlate.NONE,
            FaviconContrastAnalyzer.chooseContrastPlate(darkStats, chipBgLuminance = 0.90f),
        )

        // White monochrome transparent icon on light chip
        val whiteIconPixels = IntArray(100) { idx ->
            if (idx < 50) 0x00000000 else 0xFFFAFAFA.toInt()
        }
        val whiteStats = FaviconContrastAnalyzer.analyzePixels(whiteIconPixels)
        assertEquals(
            FaviconContrastAnalyzer.ContrastPlate.DARK,
            FaviconContrastAnalyzer.chooseContrastPlate(whiteStats, chipBgLuminance = 0.90f),
        )

        // Opaque icon never gets an extra plate
        val opaquePixels = IntArray(100) { 0xFF101010.toInt() }
        val opaqueStats = FaviconContrastAnalyzer.analyzePixels(opaquePixels)
        assertFalse(opaqueStats.hasTransparency)
        assertEquals(
            FaviconContrastAnalyzer.ContrastPlate.NONE,
            FaviconContrastAnalyzer.chooseContrastPlate(opaqueStats, chipBgLuminance = 0.05f),
        )
    }
}
