// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui

import com.etched.browser.coreui.screens.resolveStackHeaderPalette
import com.etched.browser.coreui.theme.EtchedContrast
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StackHeaderColorsTest {
    private val darkSurface = 0xFF141418.toInt()
    private val darkContainer = 0xFF1E1E24.toInt()
    private val darkPrimaryContainer = 0xFF3E2D4C.toInt()
    private val darkOnSurface = 0xFFF3EFF4.toInt()
    private val darkOnPrimary = 0xFFEADCF8.toInt()

    private val lightSurface = 0xFFFAF8FC.toInt()
    private val lightContainer = 0xFFEEEBF2.toInt()
    private val lightPrimaryContainer = 0xFFE5D7F7.toInt()
    private val lightOnSurface = 0xFF19181C.toInt()
    private val lightOnPrimary = 0xFF231434.toInt()

    @Test
    fun extremeSiteColorsPreserveWcagContrastInDarkAndLight() {
        val siteColors = listOf(
            null,
            0xFFFFFFFF.toInt(),
            0xFF000000.toInt(),
            0xFFFFEE00.toInt(),
            0xFF1D4ED8.toInt(),
            0xFFDC2626.toInt(),
        )
        for (site in siteColors) {
            for (selected in listOf(false, true)) {
                val dark = resolveStackHeaderPalette(
                    pageColorArgb = site,
                    isSelected = selected,
                    isPrivate = false,
                    isDark = true,
                    glassEnabled = true,
                    surfaceArgb = darkSurface,
                    surfaceContainerHighArgb = darkContainer,
                    primaryContainerArgb = darkPrimaryContainer,
                    onSurfaceArgb = darkOnSurface,
                    onPrimaryContainerArgb = darkOnPrimary,
                )
                val darkEff = EtchedContrast.compositeOver(dark.headerBgArgb, darkSurface, dark.glassAlpha)
                assertTrue(
                    "Dark contrast too low for site=$site selected=$selected",
                    EtchedContrast.contrastRatio(dark.titleArgb, darkEff) >= 4.5,
                )

                val light = resolveStackHeaderPalette(
                    pageColorArgb = site,
                    isSelected = selected,
                    isPrivate = false,
                    isDark = false,
                    glassEnabled = true,
                    surfaceArgb = lightSurface,
                    surfaceContainerHighArgb = lightContainer,
                    primaryContainerArgb = lightPrimaryContainer,
                    onSurfaceArgb = lightOnSurface,
                    onPrimaryContainerArgb = lightOnPrimary,
                )
                val lightEff = EtchedContrast.compositeOver(light.headerBgArgb, lightSurface, light.glassAlpha)
                assertTrue(
                    "Light contrast too low for site=$site selected=$selected",
                    EtchedContrast.contrastRatio(light.titleArgb, lightEff) >= 4.5,
                )
            }
        }
    }

    @Test
    fun privateTabsIgnoreSiteColorAndActiveDiffersFromInactive() {
        val normalTinted = resolveStackHeaderPalette(
            pageColorArgb = 0xFF1D4ED8.toInt(),
            isSelected = false,
            isPrivate = false,
            isDark = true,
            glassEnabled = true,
            surfaceArgb = darkSurface,
            surfaceContainerHighArgb = darkContainer,
            primaryContainerArgb = darkPrimaryContainer,
            onSurfaceArgb = darkOnSurface,
            onPrimaryContainerArgb = darkOnPrimary,
        )
        val privateTab = resolveStackHeaderPalette(
            pageColorArgb = 0xFF1D4ED8.toInt(),
            isSelected = false,
            isPrivate = true,
            isDark = true,
            glassEnabled = true,
            surfaceArgb = darkSurface,
            surfaceContainerHighArgb = darkContainer,
            primaryContainerArgb = darkPrimaryContainer,
            onSurfaceArgb = darkOnSurface,
            onPrimaryContainerArgb = darkOnPrimary,
        )
        assertEquals(darkContainer, privateTab.headerBgArgb)
        assertNotEquals(normalTinted.headerBgArgb, privateTab.headerBgArgb)

        val active = resolveStackHeaderPalette(
            pageColorArgb = null,
            isSelected = true,
            isPrivate = false,
            isDark = true,
            glassEnabled = true,
            surfaceArgb = darkSurface,
            surfaceContainerHighArgb = darkContainer,
            primaryContainerArgb = darkPrimaryContainer,
            onSurfaceArgb = darkOnSurface,
            onPrimaryContainerArgb = darkOnPrimary,
        )
        assertNotEquals(active.headerBgArgb, privateTab.headerBgArgb)
    }
}
