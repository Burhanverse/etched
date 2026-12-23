// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import com.etched.browser.engineapi.FaviconCandidate
import com.etched.browser.engineapi.WebAppIconCandidate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WebAppIconRankingTest {

    @Test
    fun ranks512MaskableAheadOf192AndNeverLetsTinyMaskableBeatLargeManifestIcon() {
        val manifestIcons = listOf(
            WebAppIconCandidate("https://ex.com/tiny-maskable.png", 48, "image/png", isMaskable = true),
            WebAppIconCandidate("https://ex.com/192-any.png", 192, "image/png", isMaskable = false),
            WebAppIconCandidate("https://ex.com/192-maskable.png", 192, "image/png", isMaskable = true),
            WebAppIconCandidate("https://ex.com/512-any.png", 512, "image/png", isMaskable = false),
            WebAppIconCandidate("https://ex.com/512-maskable.png", 512, "image/png", isMaskable = true),
            WebAppIconCandidate("https://ex.com/vector.svg", 512, "image/svg+xml", isMaskable = true),
        )
        val ranked = WebAppIconFetcher.rankCandidates(manifestIcons, emptyList(), "https://ex.com/")
        assertEquals(
            listOf(
                "https://ex.com/512-maskable.png",
                "https://ex.com/512-any.png",
                "https://ex.com/192-maskable.png",
                "https://ex.com/192-any.png",
                "https://ex.com/tiny-maskable.png",
            ),
            ranked.map { it.url },
        )
        // Validator helper follows the same priority.
        assertEquals("https://ex.com/512-maskable.png", WebAppManifestValidator.pickBestIcon(manifestIcons)?.url)
        assertEquals(
            "https://ex.com/512-any.png",
            WebAppManifestValidator.pickBestIcon(
                listOf(
                    WebAppIconCandidate("https://ex.com/tiny-maskable.png", 48, "image/png", isMaskable = true),
                    WebAppIconCandidate("https://ex.com/512-any.png", 512, "image/png", isMaskable = false),
                ),
            )?.url,
        )
    }

    @Test
    fun ranksAppleTouchIconAheadOfFaviconAndFiltersSvgAndUnsafeUrls() {
        val pageCandidates = listOf(
            FaviconCandidate("https://ex.com/favicon-16.png", "icon", "16x16", "image/png"),
            FaviconCandidate("https://ex.com/favicon-192.png", "icon", "192x192", "image/png"),
            FaviconCandidate("/apple-touch-icon.png", "apple-touch-icon", "180x180", "image/png"),
            FaviconCandidate("https://ex.com/icon.svg", "icon", "any", "image/svg+xml"),
            FaviconCandidate("javascript:alert(1)", "icon", "512x512", "image/png"),
            FaviconCandidate("file:///etc/passwd", "apple-touch-icon", "180x180", "image/png"),
        )
        val ranked = WebAppIconFetcher.rankCandidates(emptyList(), pageCandidates, "https://ex.com/page")
        assertEquals(
            listOf(
                "https://ex.com/apple-touch-icon.png",
                "https://ex.com/favicon-192.png",
                "https://ex.com/favicon-16.png",
            ),
            ranked.map { it.url },
        )
        assertFalse(ranked.any { it.url.endsWith(".svg") })
        assertTrue(ranked.none { it.url.startsWith("javascript:") || it.url.startsWith("file:") })
    }

    @Test
    fun manifestIconsBeatAppleTouchIconWhichBeatsLinkIcon() {
        val manifest = listOf(
            WebAppIconCandidate("https://ex.com/manifest-192.png", 192, "image/png", isMaskable = false),
        )
        val page = listOf(
            FaviconCandidate("https://ex.com/apple-180.png", "apple-touch-icon", "180x180", "image/png"),
            FaviconCandidate("https://ex.com/link-192.png", "icon", "192x192", "image/png"),
        )
        val ranked = WebAppIconFetcher.rankCandidates(manifest, page, "https://ex.com/")
        assertEquals(
            listOf(
                "https://ex.com/manifest-192.png",
                "https://ex.com/apple-180.png",
                "https://ex.com/link-192.png",
            ),
            ranked.map { it.url },
        )
    }
}
