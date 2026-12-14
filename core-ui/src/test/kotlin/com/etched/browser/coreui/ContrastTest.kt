// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui

import com.etched.browser.coreui.theme.EtchedContrast
import com.etched.browser.coreui.theme.EtchedPalette
import com.etched.browser.coreui.theme.SampleAccentSeed
import org.junit.Assert.assertTrue
import org.junit.Test

class ContrastTest {
    @Test
    fun allTextAndIconRolePairsMeetWcagAcrossSeedsAndModes() {
        for (seed in SampleAccentSeed.entries) {
            for (dark in listOf(false, true)) {
                val p = EtchedPalette.sampleRolePalette(seed, dark)
                val tag = "${seed.label} (${if (dark) "dark" else "light"})"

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
                for ((name, pair) in textPairs) {
                    val ratio = EtchedContrast.contrastRatio(pair.first, pair.second)
                    assertTrue(
                        "$tag text pair $name contrast $ratio < 4.5",
                        ratio >= 4.5,
                    )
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
                for ((name, pair) in iconPairs) {
                    val ratio = EtchedContrast.contrastRatio(pair.first, pair.second)
                    assertTrue(
                        "$tag icon pair $name contrast $ratio < 3.0",
                        ratio >= 3.0,
                    )
                }

                // Verify adaptive glass alpha raises when needed to keep text >= 4.5:1
                val worstBackdrop = if (dark) 0xFFFFFFFF.toInt() else 0xFF000000.toInt()
                val safeAlpha = EtchedContrast.safeGlassAlpha(
                    textArgb = p.onSurface,
                    glassBaseArgb = p.surfaceContainerHigh,
                    backdropArgb = worstBackdrop,
                )
                val blended = EtchedContrast.compositeOver(p.surfaceContainerHigh, worstBackdrop, safeAlpha)
                val safeRatio = EtchedContrast.contrastRatio(p.onSurface, blended)
                assertTrue("$tag safeGlassAlpha($safeAlpha) ratio $safeRatio < 4.5", safeRatio >= 4.5)
            }
        }
    }
}
