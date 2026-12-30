// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui

import com.etched.browser.coreui.screens.MOZILLA_SYNC_UNOFFICIAL_NOTICE
import com.etched.browser.coreui.screens.ONBOARDING_MOZILLA_UNOFFICIAL_NOTICE
import com.etched.browser.coreui.screens.SYNC_TURN_OFF_WARNING
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncSettingsWordingTest {
    @Test
    fun `backup disconnect warning keeps local data and remote backups intact`() {
        val msg = SYNC_TURN_OFF_WARNING.lowercase()
        assertTrue(msg.contains("stay intact"))
        assertTrue(msg.contains("backup"))
    }

    @Test
    fun `mozilla sync notices state it is unofficial and may stop working`() {
        for (notice in listOf(MOZILLA_SYNC_UNOFFICIAL_NOTICE, ONBOARDING_MOZILLA_UNOFFICIAL_NOTICE)) {
            val lower = notice.lowercase()
            assertTrue(lower.contains("unofficial"))
            assertTrue(lower.contains("stop working"))
        }
    }
}
