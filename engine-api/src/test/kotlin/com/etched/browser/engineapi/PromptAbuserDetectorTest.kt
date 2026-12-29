// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.engineapi

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PromptAbuserDetectorTest {

    @Test
    fun `allows normal sequence and suppresses rapid flood until pause or reset`() {
        var now = 1_000L
        val detector = PromptAbuserDetector(
            maxSuccessiveCount = 3,
            successiveWindowMs = 1_500L,
            nowMs = { now },
        )

        assertFalse(detector.shouldSuppressNext())
        now += 200L
        assertFalse(detector.shouldSuppressNext())
        now += 200L
        assertFalse(detector.shouldSuppressNext())
        now += 200L
        assertTrue(detector.shouldSuppressNext())

        // After a pause longer than the window, dialogs are allowed again.
        now += 2_000L
        assertFalse(detector.shouldSuppressNext())

        // Reset clears count immediately.
        assertFalse(detector.shouldSuppressNext())
        assertFalse(detector.shouldSuppressNext())
        assertTrue(detector.shouldSuppressNext())
        detector.reset()
        assertFalse(detector.shouldSuppressNext())
    }
}
