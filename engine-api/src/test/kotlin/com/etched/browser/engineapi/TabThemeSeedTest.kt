// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.engineapi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TabThemeSeedTest {

    private fun argb(hex: Int): Int = (0xFF shl 24) or hex

    @Test
    fun `css hex colors parse`() {
        assertEquals(argb(0xFF0000), CssColor.parse("#FF0000"))
        assertEquals(argb(0xFF0000), CssColor.parse("#f00"))
        assertEquals(argb(0x1DB954), CssColor.parse("#1db954"))
        assertEquals(0x801DB954.toInt(), CssColor.parse("#801DB954"))
        assertEquals(argb(0x0F0F0F), CssColor.parse("  #0f0f0f "))
    }

    @Test
    fun `css rgb functions parse`() {
        assertEquals(argb(0x1DB954), CssColor.parse("rgb(29, 185, 84)"))
        assertEquals(argb(0xFF0000), CssColor.parse("rgb(100%, 0%, 0%)"))
        assertEquals(0x80FF0000.toInt(), CssColor.parse("rgba(255, 0, 0, 0.5)"))
    }

    @Test
    fun `malformed colors are rejected`() {
        assertNull(CssColor.parse(null))
        assertNull(CssColor.parse(""))
        assertNull(CssColor.parse("#12"))
        assertNull(CssColor.parse("#GGGGGG"))
        assertNull(CssColor.parse("rgb(1,2)"))
        assertNull(CssColor.parse("red"))
    }

    @Test
    fun `seed usability rejects white black and gray`() {
        assertFalse(TabThemeSeedRules.isUsableSeed(argb(0xFFFFFF)))
        assertFalse(TabThemeSeedRules.isUsableSeed(argb(0x000000)))
        assertFalse(TabThemeSeedRules.isUsableSeed(argb(0x808080)))
        assertFalse(TabThemeSeedRules.isUsableSeed(argb(0x0F0F0F)))
        assertTrue(TabThemeSeedRules.isUsableSeed(argb(0xFF0000)))
        assertTrue(TabThemeSeedRules.isUsableSeed(argb(0x1DB954)))
        assertTrue(TabThemeSeedRules.isUsableSeed(argb(0xFFD500)))
        // Near-black brand darks are rejected as seeds (status-bar exact color
        // is handled separately; palette generation needs a usable accent).
        assertFalse(TabThemeSeedRules.isUsableSeed(argb(0x24292F)))
    }

    @Test
    fun `source priority gates replacement`() {
        assertTrue(TabThemeSeedRules.shouldReplace(null, TabThemeSource.FAVICON))
        assertTrue(TabThemeSeedRules.shouldReplace(TabThemeSource.FAVICON, TabThemeSource.MANIFEST))
        assertTrue(TabThemeSeedRules.shouldReplace(TabThemeSource.MANIFEST, TabThemeSource.META))
        assertFalse(TabThemeSeedRules.shouldReplace(TabThemeSource.META, TabThemeSource.FAVICON))
        assertFalse(TabThemeSeedRules.shouldReplace(TabThemeSource.MANIFEST, TabThemeSource.FAVICON))
        assertTrue(TabThemeSeedRules.shouldReplace(TabThemeSource.META, TabThemeSource.META))
    }
}
