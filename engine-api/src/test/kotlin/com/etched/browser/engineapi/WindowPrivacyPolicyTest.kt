// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.engineapi

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WindowPrivacyPolicyTest {

    @Test
    fun `rejects obscured and partially obscured touches only when prompt is active`() {
        assertTrue(
            WindowPrivacyPolicy.shouldRejectTouch(
                securityPromptActive = true,
                flags = WindowPrivacyPolicy.FLAG_WINDOW_IS_OBSCURED,
                sdkInt = 28,
            ),
        )
        assertTrue(
            WindowPrivacyPolicy.shouldRejectTouch(
                securityPromptActive = true,
                flags = WindowPrivacyPolicy.FLAG_WINDOW_IS_PARTIALLY_OBSCURED,
                sdkInt = 29,
            ),
        )
        assertFalse(
            WindowPrivacyPolicy.shouldRejectTouch(
                securityPromptActive = false,
                flags = WindowPrivacyPolicy.FLAG_WINDOW_IS_OBSCURED,
                sdkInt = 34,
            ),
        )
        assertFalse(
            WindowPrivacyPolicy.shouldRejectTouch(
                securityPromptActive = true,
                flags = 0,
                sdkInt = 34,
            ),
        )
    }
}
