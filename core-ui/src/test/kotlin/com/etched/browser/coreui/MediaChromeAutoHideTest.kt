// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui

import com.etched.browser.coreui.components.MediaChromeAutoHideController
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaChromeAutoHideTest {

    @Test
    fun `hides after idle timeout only while playing and unblocked`() {
        val controller = MediaChromeAutoHideController()

        assertFalse(controller.onIdleTimeout(mediaActive = false, isPlaying = false, blockedByUi = false))
        assertFalse(controller.onIdleTimeout(mediaActive = true, isPlaying = false, blockedByUi = false))
        assertFalse(controller.onIdleTimeout(mediaActive = true, isPlaying = true, blockedByUi = true))

        assertTrue(controller.onIdleTimeout(mediaActive = true, isPlaying = true, blockedByUi = false))
    }

    @Test
    fun `only viewport tap, pause, stop, or blocking ui reveals hidden media chrome`() {
        val controller = MediaChromeAutoHideController()
        assertTrue(controller.onIdleTimeout(mediaActive = true, isPlaying = true, blockedByUi = false))

        // Continued playback sync keeps both bars hidden.
        assertTrue(controller.syncState(mediaActive = true, isPlaying = true, blockedByUi = false))

        // Clicking on the video reveals both bars.
        assertFalse(controller.onViewportTap())

        // Re-hide after timeout, then pause/stop/overlay reveals cleanly.
        assertTrue(controller.onIdleTimeout(mediaActive = true, isPlaying = true, blockedByUi = false))
        assertFalse(controller.syncState(mediaActive = true, isPlaying = false, blockedByUi = false))

        assertTrue(controller.onIdleTimeout(mediaActive = true, isPlaying = true, blockedByUi = false))
        assertFalse(controller.syncState(mediaActive = true, isPlaying = true, blockedByUi = true))

        assertTrue(controller.onIdleTimeout(mediaActive = true, isPlaying = true, blockedByUi = false))
        assertFalse(controller.reset())
    }
}
