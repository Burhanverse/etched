// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.engineapi

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PipPolicyTest {

    @Test
    fun `auto enter requires playing media on currently selected tab`() {
        val playingTab1 = MediaPlaybackState(tabId = "tab-1", isActive = true, isPlaying = true)
        val pausedTab1 = playingTab1.copy(isPlaying = false)

        assertTrue(PipPolicy.shouldAutoEnterPip(supportsPip = true, isInPipMode = false, playingTab1, "tab-1"))
        assertFalse(PipPolicy.shouldAutoEnterPip(supportsPip = true, isInPipMode = false, playingTab1, "tab-2"))
        assertFalse(PipPolicy.shouldAutoEnterPip(supportsPip = true, isInPipMode = false, pausedTab1, "tab-1"))
        assertFalse(PipPolicy.shouldAutoEnterPip(supportsPip = true, isInPipMode = true, playingTab1, "tab-1"))
        assertFalse(PipPolicy.shouldAutoEnterPip(supportsPip = false, isInPipMode = false, playingTab1, "tab-1"))
        assertFalse(PipPolicy.shouldAutoEnterPip(supportsPip = true, isInPipMode = false, null, "tab-1"))
    }

    @Test
    fun `resumes playback on pip return only when activity is started in foreground`() {
        assertTrue(PipPolicy.shouldResumePlaybackOnPipReturn(playbackExpected = true, isActivityStarted = true))
        assertFalse(PipPolicy.shouldResumePlaybackOnPipReturn(playbackExpected = true, isActivityStarted = false))
        assertFalse(PipPolicy.shouldResumePlaybackOnPipReturn(playbackExpected = false, isActivityStarted = true))
    }
}
