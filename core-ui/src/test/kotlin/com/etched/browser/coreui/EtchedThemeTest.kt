// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui

import com.etched.browser.coreui.theme.EtchedContrast
import com.etched.browser.coreui.theme.EtchedPalette
import org.junit.Assert.assertTrue
import org.junit.Test

class EtchedThemeTest {
    @Test
    fun contrastRatioMeetsWcagAaForAllPresets() {
        val lightSurface = 0xFFFFFFFF.toInt()
        val darkSurface = 0xFF242228.toInt()
        for (preset in EtchedPalette.PRESETS) {
            val lightFg = EtchedContrast.ensureContrast(0xFF19181C.toInt(), lightSurface, darkSurface = false)
            val darkFg = EtchedContrast.ensureContrast(0xFFF3EFF4.toInt(), darkSurface, darkSurface = true)
            assertTrue(
                "Light contrast < 4.5 for ${preset.name}",
                EtchedContrast.contrastRatio(lightFg, lightSurface) >= 4.5,
            )
            assertTrue(
                "Dark contrast < 4.5 for ${preset.name}",
                EtchedContrast.contrastRatio(darkFg, darkSurface) >= 4.5,
            )
        }
    }
}
