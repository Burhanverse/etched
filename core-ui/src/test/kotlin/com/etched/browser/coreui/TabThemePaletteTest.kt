// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui

import com.etched.browser.coreui.theme.EtchedContrast
import com.etched.browser.coreui.theme.TabThemePalette
import com.etched.browser.engineapi.TabThemeSeedRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TabThemePaletteTest {

    private fun argb(hex: Int): Int = (0xFF shl 24) or hex

    private val corpus = listOf(
        "pure red" to argb(0xFF0000),
        "youtube red" to argb(0xFF0033),
        "yellow" to argb(0xFFD500),
        "lime" to argb(0xA6E22E),
        "neon green" to argb(0x39FF14),
        "spotify green" to argb(0x1DB954),
        "brand blue" to argb(0x24A0ED),
        "orange" to argb(0xFF6700),
        "magenta" to argb(0xD6336C),
        "teal" to argb(0x008080),
    )

    @Test
    fun generatedPalettesMeetSamePairsAsContrastTest() {
        for ((name, seed) in corpus) {
            assertTrue("$name should be a usable seed", TabThemeSeedRules.isUsableSeed(seed))
            for (dark in listOf(false, true)) {
                val p = TabThemePalette.generate(seed, dark)
                val tag = "$name (${if (dark) "dark" else "light"})"
                val textPairs = listOf(
                    "onPrimary/primary" to (p.onPrimary to p.primary),
                    "onPrimaryContainer/primaryContainer" to (p.onPrimaryContainer to p.primaryContainer),
                    "onSecondaryContainer/secondaryContainer" to (p.onSecondaryContainer to p.secondaryContainer),
                    "onTertiaryContainer/tertiaryContainer" to (p.onTertiaryContainer to p.tertiaryContainer),
                    "onSurface/surface" to (p.onSurface to p.surface),
                    "onSurface/surfaceContainerHigh" to (p.onSurface to p.surfaceContainerHigh),
                    "onSurface/surfaceContainerHighest" to (p.onSurface to p.surfaceContainerHighest),
                    "onSurfaceVariant/surface" to (p.onSurfaceVariant to p.surface),
                    "onSurfaceVariant/surfaceContainerHigh" to (p.onSurfaceVariant to p.surfaceContainerHigh),
                    "onError/error" to (p.onError to p.error),
                    "onErrorContainer/errorContainer" to (p.onErrorContainer to p.errorContainer),
                )
                for ((pairName, pair) in textPairs) {
                    val ratio = EtchedContrast.contrastRatio(pair.first, pair.second)
                    assertTrue("$tag text $pairName contrast $ratio < 4.5", ratio >= 4.5)
                }
                val iconPairs = listOf(
                    "primary/surface" to (p.primary to p.surface),
                    "primary/surfaceContainerHigh" to (p.primary to p.surfaceContainerHigh),
                    "primary/surfaceContainerHighest" to (p.primary to p.surfaceContainerHighest),
                    "onPrimaryContainer/primaryContainer" to (p.onPrimaryContainer to p.primaryContainer),
                    "onTertiaryContainer/tertiaryContainer" to (p.onTertiaryContainer to p.tertiaryContainer),
                    "onSurfaceVariant/surfaceContainerHigh" to (p.onSurfaceVariant to p.surfaceContainerHigh),
                    "onSurfaceVariant/surfaceContainerHighest" to (p.onSurfaceVariant to p.surfaceContainerHighest),
                    "outline/surfaceContainerHighest" to (p.outline to p.surfaceContainerHighest),
                )
                for ((pairName, pair) in iconPairs) {
                    val ratio = EtchedContrast.contrastRatio(pair.first, pair.second)
                    assertTrue("$tag icon $pairName contrast $ratio < 3.0", ratio >= 3.0)
                }
            }
        }
    }

    @Test
    fun unusableSeedsAreRejected() {
        assertFalse(TabThemeSeedRules.isUsableSeed(argb(0xFFFFFF)))
        assertFalse(TabThemeSeedRules.isUsableSeed(argb(0x000000)))
        assertFalse(TabThemeSeedRules.isUsableSeed(argb(0x808080)))
        assertFalse(TabThemeSeedRules.isUsableSeed(argb(0x0F0F0F)))
        assertFalse(TabThemeSeedRules.isUsableSeed(argb(0x24292F)))
    }

    @Test
    fun neutralTintedSeedsGenerateContrastSafePalettes() {
        val seeds = listOf(
            "github dark tinted" to com.etched.browser.engineapi.ThemeSeedScorer
                .tintedSeedFromPageColor(argb(0x1F2328))!!,
            "achromatic white tinted" to com.etched.browser.engineapi.ThemeSeedScorer
                .tintedSeedFromPageColor(argb(0xFFFFFF))!!,
        )
        for ((name, seed) in seeds) {
            for (dark in listOf(false, true)) {
                val p = TabThemePalette.generate(seed, dark)
                val tag = "$name (${if (dark) "dark" else "light"})"
                val pairs = listOf(
                    "onPrimary/primary" to (p.onPrimary to p.primary),
                    "onPrimaryContainer/primaryContainer" to (p.onPrimaryContainer to p.primaryContainer),
                    "onSurface/surface" to (p.onSurface to p.surface),
                    "onSurface/surfaceContainerHigh" to (p.onSurface to p.surfaceContainerHigh),
                    "onSurfaceVariant/surface" to (p.onSurfaceVariant to p.surface),
                )
                for ((pairName, pair) in pairs) {
                    val ratio = EtchedContrast.contrastRatio(pair.first, pair.second)
                    assertTrue("$tag $pairName contrast $ratio < 4.5", ratio >= 4.5)
                }
                val iconRatio = EtchedContrast.contrastRatio(p.primary, p.surface)
                assertTrue("$tag primary/surface icon contrast $iconRatio < 3.0", iconRatio >= 3.0)
            }
        }
    }

    @Test
    fun lerpEndpointsAreExact() {
        val a = TabThemePalette.generate(argb(0xFF0000), dark = false)
        val b = TabThemePalette.generate(argb(0x1DB954), dark = false)
        assertEquals(a, TabThemePalette.lerp(a, b, 0f))
        assertEquals(b, TabThemePalette.lerp(a, b, 1f))
        val mid = TabThemePalette.lerp(a, b, 0.5f)
        assertEquals(false, mid.isDark)
    }

    @Test
    fun hslRoundTripApproachesSeed() {
        val (h, s, l) = TabThemePalette.rgbToHsl(argb(0x1DB954))
        val back = TabThemePalette.hslToRgb(h, s, l)
        fun channel(shift: Int, expected: Int) {
            val v = (back shr shift) and 0xFF
            assertTrue("channel $v not within 1 of $expected", kotlin.math.abs(v - expected) <= 1)
        }
        channel(16, 0x1D)
        channel(8, 0xB9)
        channel(0, 0x54)
    }
}
