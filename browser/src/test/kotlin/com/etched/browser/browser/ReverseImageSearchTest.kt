// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Tara Browser (https://github.com/Kjell6/Tara-Browser), GPL-3.0

package com.etched.browser.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReverseImageSearchTest {

    @Test
    fun buildsGoogleLensAndBingUrlsForPublicImages() {
        val url = "https://example.org/photo.jpg?size=large"
        val lens = ReverseImageSearch.buildSearchUrl(url, ReverseImageSearchEngine.GOOGLE_LENS)!!
        assertTrue(lens.startsWith("https://lens.google.com/uploadbyurl?url="))
        assertTrue(lens.contains("example.org"))

        val bing = ReverseImageSearch.buildSearchUrl(url, ReverseImageSearchEngine.BING)!!
        assertTrue(bing.startsWith("https://www.bing.com/images/search?"))
        assertTrue(bing.contains("imgurl:"))
    }

    @Test
    fun rejectsNonPublicSchemesAndLocalHosts() {
        assertNull(ReverseImageSearch.buildSearchUrl("file:///sdcard/pic.jpg", ReverseImageSearchEngine.GOOGLE_LENS))
        assertNull(ReverseImageSearch.buildSearchUrl("data:image/png;base64,AAA", ReverseImageSearchEngine.GOOGLE_LENS))
        assertNull(ReverseImageSearch.buildSearchUrl("blob:https://example.org/1", ReverseImageSearchEngine.GOOGLE_LENS))
        assertNull(ReverseImageSearch.buildSearchUrl("http://localhost/img.png", ReverseImageSearchEngine.GOOGLE_LENS))
        assertNull(ReverseImageSearch.buildSearchUrl("http://192.168.1.10/img.png", ReverseImageSearchEngine.GOOGLE_LENS))
        assertNull(ReverseImageSearch.buildSearchUrl("http://127.0.0.1/img.png", ReverseImageSearchEngine.GOOGLE_LENS))
        assertNull(ReverseImageSearch.buildSearchUrl("http://[::1]/img.png", ReverseImageSearchEngine.GOOGLE_LENS))
    }

    @Test
    fun resolvesEngineFromIdWithSafeDefault() {
        assertEquals(ReverseImageSearchEngine.BING, ReverseImageSearchEngine.fromId("bing"))
        assertEquals(ReverseImageSearchEngine.GOOGLE_LENS, ReverseImageSearchEngine.fromId("unknown"))
    }
}
