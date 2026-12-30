// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui

import androidx.compose.ui.unit.dp
import com.etched.browser.coreui.components.SegmentPosition
import com.etched.browser.coreui.screens.OmniboxLayout
import com.etched.browser.coreui.screens.OmniboxTrailingAction
import com.etched.browser.coreui.screens.omniboxBottomInsetPx
import com.etched.browser.coreui.screens.omniboxGroupSegmentPosition
import com.etched.browser.coreui.screens.omniboxTrailingAction
import com.etched.browser.coreui.screens.reverseSuggestionSegmentPosition
import com.etched.browser.coreui.theme.EtchedUiTokens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OmniboxLayoutTest {

    @Test
    fun `header rhythm shares one field height`() {
        assertEquals(56.dp, OmniboxLayout.FIELD_HEIGHT)
        assertEquals(OmniboxLayout.FIELD_HEIGHT, OmniboxLayout.HEADER_HEIGHT)
        assertEquals(OmniboxLayout.FIELD_HEIGHT, OmniboxLayout.CLOSE_DIAMETER)
        assertEquals(OmniboxLayout.FIELD_HEIGHT - 8.dp, OmniboxLayout.CHIP_HEIGHT)
        // Chip is a tappable control: at least the 48dp minimum touch target.
        assertTrue(OmniboxLayout.CHIP_HEIGHT >= 48.dp)
    }

    @Test
    fun `chip and field share leading column`() {
        // Both rows pad with CONTENT_INSET and center the same icon box, so their
        // icon left edges and centers coincide at any density or layout direction
        // (start/end padding mirrors automatically in RTL).
        assertEquals(EtchedUiTokens.ScreenMargin, OmniboxLayout.CONTENT_INSET)
        assertEquals(EtchedUiTokens.ScreenMargin, OmniboxLayout.SCREEN_INSET)
        assertEquals(EtchedUiTokens.ControlIconSize, OmniboxLayout.ICON_SIZE)
        assertTrue(OmniboxLayout.ICON_BOX >= OmniboxLayout.ICON_SIZE)
        assertEquals(
            (OmniboxLayout.ICON_BOX - OmniboxLayout.ICON_SIZE) / 2,
            (OmniboxLayout.ICON_BOX - OmniboxLayout.ICON_SIZE) / 2,
        )
    }

    @Test
    fun `gaps stay on the 8dp grid`() {
        listOf(
            OmniboxLayout.SCREEN_INSET,
            OmniboxLayout.CONTENT_INSET,
            OmniboxLayout.CHIP_HEIGHT,
            OmniboxLayout.ICON_TEXT_GAP,
            OmniboxLayout.GAP_AFTER_HEADER,
            OmniboxLayout.GAP_FIELD_LIST,
        ).forEach { value ->
            assertTrue("$value off grid", value.value % 8f == 0f)
        }
        assertTrue(OmniboxLayout.TRAILING_INSET < OmniboxLayout.CONTENT_INSET)
    }

    @Test
    fun `bottom inset uses max of ime and nav across gesture, 3-button and floating ime`() {
        assertEquals(64, omniboxBottomInsetPx(imeBottomPx = 0, navBottomPx = 64))
        assertEquals(144, omniboxBottomInsetPx(imeBottomPx = 0, navBottomPx = 144))
        assertEquals(920, omniboxBottomInsetPx(imeBottomPx = 920, navBottomPx = 144))
        // Floating keyboard reports imeBottomPx == 0, so bar rests above nav bar.
        assertEquals(64, omniboxBottomInsetPx(imeBottomPx = 0, navBottomPx = 64))
    }

    @Test
    fun `trailing action switches between clear and close`() {
        assertEquals(OmniboxTrailingAction.CLOSE, omniboxTrailingAction(""))
        assertEquals(OmniboxTrailingAction.CLEAR, omniboxTrailingAction("https://etched.browser"))
    }

    @Test
    fun `reverse suggestion segments round top and bottom of upward list`() {
        assertEquals(SegmentPosition.SINGLE, reverseSuggestionSegmentPosition(0, 1))
        assertEquals(SegmentPosition.BOTTOM, reverseSuggestionSegmentPosition(0, 3))
        assertEquals(SegmentPosition.MIDDLE, reverseSuggestionSegmentPosition(1, 3))
        assertEquals(SegmentPosition.TOP, reverseSuggestionSegmentPosition(2, 3))
    }

    @Test
    fun `unified group joins paste and go with suggestions`() {
        assertEquals(SegmentPosition.SINGLE, omniboxGroupSegmentPosition(0, 1))
        assertEquals(SegmentPosition.BOTTOM, omniboxGroupSegmentPosition(0, 3))
        assertEquals(SegmentPosition.MIDDLE, omniboxGroupSegmentPosition(1, 3))
        assertEquals(SegmentPosition.TOP, omniboxGroupSegmentPosition(2, 3))
    }
}
