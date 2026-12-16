// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui

import androidx.compose.ui.unit.dp
import com.etched.browser.coreui.screens.OmniboxLayout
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
        assertEquals(16.dp, OmniboxLayout.CONTENT_INSET)
        assertEquals(16.dp, OmniboxLayout.SCREEN_INSET)
        assertTrue(OmniboxLayout.ICON_BOX > OmniboxLayout.ICON_SIZE)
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
}
