// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui

import androidx.compose.ui.unit.dp
import com.etched.browser.browser.DockedBarGeometry
import com.etched.browser.coreui.screens.OmniboxLayout
import com.etched.browser.coreui.theme.EtchedUiTokens
import org.junit.Assert.assertEquals
import org.junit.Test

class EtchedUiTokensTest {

    @Test
    fun `control size and margin tokens match unified spec`() {
        assertEquals(48.dp, EtchedUiTokens.ControlHeight)
        assertEquals(24.dp, EtchedUiTokens.ControlIconSize)
        assertEquals(16.dp, EtchedUiTokens.ScreenMargin)
        assertEquals(16.dp, EtchedUiTokens.ControlPaddingHorizontal)
        assertEquals(12.dp, EtchedUiTokens.ControlPaddingVertical)
        assertEquals(8.dp, EtchedUiTokens.ControlGap)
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
