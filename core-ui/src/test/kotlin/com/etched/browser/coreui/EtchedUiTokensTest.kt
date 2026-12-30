// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui

import androidx.compose.ui.unit.dp
import com.etched.browser.browser.DockedBarGeometry
import com.etched.browser.coreui.screens.OmniboxLayout
import com.etched.browser.coreui.theme.ControlTier
import com.etched.browser.coreui.theme.EtchedUiTokens
import com.etched.browser.engineapi.StartupStateResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EtchedUiTokensTest {

    @Test
    fun `control tiers match role sizes and keep 48dp touch target`() {
        assertEquals(48.dp, EtchedUiTokens.TouchTargetSize)

        assertEquals(48.dp, ControlTier.LARGE.height)
        assertEquals(24.dp, ControlTier.LARGE.iconSize)
        assertEquals(0.dp, ControlTier.LARGE.touchInset)

        assertEquals(40.dp, ControlTier.MEDIUM.height)
        assertEquals(20.dp, ControlTier.MEDIUM.iconSize)
        assertEquals(4.dp, ControlTier.MEDIUM.touchInset)

        assertEquals(32.dp, ControlTier.SMALL.height)
        assertEquals(18.dp, ControlTier.SMALL.iconSize)
        assertEquals(8.dp, ControlTier.SMALL.touchInset)

        assertEquals(16.dp, EtchedUiTokens.ScreenMargin)
        assertEquals(8.dp, EtchedUiTokens.ControlGap)
    }

    @Test
    fun `blank and start page urls have no security line`() {
        assertTrue(StartupStateResolver.isBlankStartUrl(""))
        assertTrue(StartupStateResolver.isBlankStartUrl("   "))
        assertTrue(StartupStateResolver.isBlankStartUrl("about:blank"))
        assertTrue(StartupStateResolver.isBlankStartUrl("about:empty"))
        assertFalse(StartupStateResolver.isBlankStartUrl("https://example.com"))
        assertFalse(StartupStateResolver.isBlankStartUrl("http://example.com"))
    }

    @Test
    fun `concentric corner radii are mathematically exact`() {
        assertEquals(
            EtchedUiTokens.PillCornerRadius,
            EtchedUiTokens.SheetCornerRadius - EtchedUiTokens.CompactCapsuleInset,
        )
        assertEquals(
            EtchedUiTokens.PillCornerRadius,
            EtchedUiTokens.DockCornerRadius - EtchedUiTokens.DockCapsuleInset,
        )
        assertEquals(
            EtchedUiTokens.PillInnerBadgeSize / 2,
            EtchedUiTokens.PillCornerRadius - EtchedUiTokens.PillBadgeInset,
        )
        assertEquals(EtchedUiTokens.MenuRowCornerRadius, EtchedUiTokens.CardCornerRadius - EtchedUiTokens.MenuInnerPadding)
        assertEquals(EtchedUiTokens.CardRowCornerRadius, EtchedUiTokens.CardCornerRadius - EtchedUiTokens.CardInnerInset)
        assertEquals(EtchedUiTokens.SheetCardCornerRadius, EtchedUiTokens.SheetCornerRadius - EtchedUiTokens.SheetInnerInset)
        assertEquals(8.dp, EtchedUiTokens.concentricRadius(10.dp, 6.dp, minRadius = 8.dp))
    }

    @Test
    fun `bar and omnibox layouts share core tokens`() {
        assertEquals(EtchedUiTokens.ScreenMargin, DockedBarGeometry.SIDE_MARGIN_DP.dp)
        assertEquals(EtchedUiTokens.ControlHeight, DockedBarGeometry.CONTENT_HEIGHT_DP.dp)
        assertEquals(EtchedUiTokens.ScreenMargin, OmniboxLayout.SCREEN_INSET)
        assertEquals(EtchedUiTokens.ControlHeight, OmniboxLayout.CHIP_HEIGHT)
        assertEquals(EtchedUiTokens.ControlIconSize, OmniboxLayout.ICON_SIZE)
    }
}
