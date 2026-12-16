// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.engineapi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StatusBarColorTest {

    private fun argb(hex: Int): Int = (0xFF shl 24) or hex

    @Test
    fun `hsl and named colors parse`() {
        assertEquals(argb(0xFF0000), CssColorNames.parse("hsl(0, 100%, 50%)"))
        assertEquals(argb(0x1DB954), CssColorNames.parse("hsl(141, 73%, 42%)"))
        assertEquals(argb(0xFF0000), CssColorNames.parse("red"))
        assertEquals(argb(0x202124), CssColorNames.parse("#202124"))
        assertEquals(0x00000000, CssColorNames.parse("transparent"))
        assertNull(CssColorNames.parse("hsl(0, 100, 50)"))
        assertNull(CssColorNames.parse("notacolor"))
    }

    @Test
    fun `median sample accepts uniform tops`() {
        val samples = listOf(argb(0x202124), argb(0x212226), argb(0x1F2124), argb(0x202125))
        val median = StatusBarColorRules.medianSample(samples)
        // Per-channel median (index size/2 of sorted values): R 0x20, G 0x21, B 0x25.
        assertEquals(argb(0x202125), median)
    }

    @Test
    fun `median sample rejects gradient and image headers`() {
        val gradient = listOf(argb(0x000000), argb(0x808080), argb(0xFFFFFF), argb(0x404040))
        assertNull(StatusBarColorRules.medianSample(gradient))
        assertNull(StatusBarColorRules.medianSample(listOf(argb(0xFFFFFF), argb(0xFFFFFF))))
        assertNull(StatusBarColorRules.medianSample(emptyList()))
    }

    @Test
    fun `icon choice follows luminance`() {
        assertTrue(StatusBarColorRules.useDarkIcons(argb(0xFFFFFF)))
        assertTrue(StatusBarColorRules.useDarkIcons(argb(0xEAECEF0)))
        assertFalse(StatusBarColorRules.useDarkIcons(argb(0x000000)))
        assertFalse(StatusBarColorRules.useDarkIcons(argb(0x202124)))
        // Spotify green's luminance (~0.35) favors dark glyphs by WCAG contrast.
        assertTrue(StatusBarColorRules.useDarkIcons(argb(0x1DB954)))
        assertTrue(StatusBarColorRules.useDarkIcons(argb(0xFFD500)))
    }

    @Test
    fun `page color usability and priority`() {
        assertTrue(StatusBarColorRules.isUsablePageColor(argb(0x202124)))
        assertTrue(StatusBarColorRules.isUsablePageColor(argb(0xFFFFFF)))
        assertFalse(StatusBarColorRules.isUsablePageColor(0x80202124.toInt()))
        assertFalse(StatusBarColorRules.isUsablePageColor(0x00000000))
        assertTrue(StatusBarColorRules.shouldReplace(PageColorSource.SNAPSHOT, PageColorSource.MANIFEST))
        assertTrue(StatusBarColorRules.shouldReplace(PageColorSource.MANIFEST, PageColorSource.META))
        assertFalse(StatusBarColorRules.shouldReplace(PageColorSource.MANIFEST, PageColorSource.SNAPSHOT))
    }
}
