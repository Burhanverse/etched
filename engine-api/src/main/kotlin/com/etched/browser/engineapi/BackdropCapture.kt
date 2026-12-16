// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.engineapi

/** Pixel rectangle in view coordinates for a backdrop region capture. */
data class BackdropRegion(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
}

/**
 * Live backdrop capture from the web surface (implemented in :engine-gecko).
 * Returns PNG bytes of the region downscaled so its longest edge is at most
 * [maxDimensionPx], or null when capture is unavailable (no surface, secure
 * content, DRM). Callers decode and blur; implementations must never block.
 */
interface BackdropCapture {
    suspend fun captureRegion(region: BackdropRegion, maxDimensionPx: Int): ByteArray?
}

/** Refresh-rate policy for live backdrop captures. Pure and unit-testable. */
object BackdropRefreshPolicy {

    const val SCROLL_INTERVAL_MS = 33L
    const val VIDEO_INTERVAL_MS = 66L
    const val BATTERY_SAVER_INTERVAL_MS = 120L
    const val SCROLL_IDLE_MS = 180L

    fun intervalMs(scrolling: Boolean, videoPlaying: Boolean, batterySaver: Boolean): Long {
        if (batterySaver) return BATTERY_SAVER_INTERVAL_MS
        if (scrolling) return SCROLL_INTERVAL_MS
        if (videoPlaying) return VIDEO_INTERVAL_MS
        return Long.MAX_VALUE
    }

    /**
     * True when a capture may start now: forced requests (navigation, tab
     * switch, surface show) always pass; otherwise the channel interval must
     * have elapsed since the last *started* capture.
     */
    fun shouldCapture(
        nowMs: Long,
        lastCaptureStartMs: Long,
        force: Boolean,
        scrolling: Boolean,
        videoPlaying: Boolean,
        batterySaver: Boolean,
    ): Boolean {
        if (force) return true
        val interval = intervalMs(scrolling, videoPlaying, batterySaver)
        if (interval == Long.MAX_VALUE) return false
        return nowMs - lastCaptureStartMs >= interval
    }

    /** Sequence guard: only the newest request may publish its bitmap. */
    fun isCurrent(requestSeq: Long, currentSeq: Long): Boolean = requestSeq == currentSeq
}
