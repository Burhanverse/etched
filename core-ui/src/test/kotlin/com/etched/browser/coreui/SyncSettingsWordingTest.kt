// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui

import com.etched.browser.coreui.screens.SYNC_TURN_OFF_WARNING
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncSettingsWordingTest {
    @Test
    fun `turn off warning states turning sync off then on can restore deleted items`() {
        val msg = SYNC_TURN_OFF_WARNING.lowercase()
        assertTrue(msg.contains("off"))
        assertTrue(msg.contains("on"))
        assertTrue(msg.contains("restore"))
        assertTrue(msg.contains("deleted"))
    }
}
