// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.engineapi

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackdropRefreshPolicyTest {

    @Test
    fun `intervals follow activity`() {
        org.junit.Assert.assertEquals(33L, BackdropRefreshPolicy.intervalMs(scrolling = true, videoPlaying = false, batterySaver = false))
        org.junit.Assert.assertEquals(66L, BackdropRefreshPolicy.intervalMs(scrolling = false, videoPlaying = true, batterySaver = false))
        org.junit.Assert.assertEquals(120L, BackdropRefreshPolicy.intervalMs(scrolling = true, videoPlaying = true, batterySaver = true))
        org.junit.Assert.assertEquals(Long.MAX_VALUE, BackdropRefreshPolicy.intervalMs(scrolling = false, videoPlaying = false, batterySaver = false))
    }

    @Test
    fun `idle channels never capture unforced`() {
        assertFalse(
            BackdropRefreshPolicy.shouldCapture(
                nowMs = 10_000, lastCaptureStartMs = 0, force = false,
                scrolling = false, videoPlaying = false, batterySaver = false,
            ),
        )
    }

    @Test
    fun `forced captures always pass`() {
        assertTrue(
            BackdropRefreshPolicy.shouldCapture(
                nowMs = 10, lastCaptureStartMs = 9, force = true,
                scrolling = false, videoPlaying = false, batterySaver = true,
            ),
        )
    }

    @Test
    fun `scrolling throttles to interval`() {
        assertFalse(
            BackdropRefreshPolicy.shouldCapture(
                nowMs = 100, lastCaptureStartMs = 90, force = false,
                scrolling = true, videoPlaying = false, batterySaver = false,
            ),
        )
        assertTrue(
            BackdropRefreshPolicy.shouldCapture(
                nowMs = 200, lastCaptureStartMs = 90, force = false,
                scrolling = true, videoPlaying = false, batterySaver = false,
            ),
        )
    }

    @Test
    fun `sequence guard only accepts newest`() {
        assertTrue(BackdropRefreshPolicy.isCurrent(5, 5))
        assertFalse(BackdropRefreshPolicy.isCurrent(4, 5))
        assertFalse(BackdropRefreshPolicy.isCurrent(6, 5))
    }
}
