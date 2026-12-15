// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.engineapi

/**
 * Pure Picture-in-Picture decision helpers shared between the Activity controller and tests.
 */
object PipPolicy {

    fun shouldAutoEnterPip(
        supportsPip: Boolean,
        isInPipMode: Boolean,
        mediaState: MediaPlaybackState?,
        selectedTabId: String?,
    ): Boolean {
        if (!supportsPip || isInPipMode) return false
        if (mediaState == null || !mediaState.isPlaying) return false
        return mediaState.tabId.isNotBlank() && mediaState.tabId == selectedTabId
    }

    fun shouldResumePlaybackOnPipReturn(
        playbackExpected: Boolean,
        isActivityStarted: Boolean,
    ): Boolean = playbackExpected && isActivityStarted
}
