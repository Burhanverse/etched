// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.theme

enum class GlassBlurState {
    NONE,
    PENDING,
    READY,
    FAILED,
}

data class GlassBackdropInfo(
    val state: GlassBlurState = GlassBlurState.NONE,
    val capturedAtMs: Long = 0L,
    val nullCount: Int = 0,
    val recycledCount: Int = 0,
    val surfaceName: String = "",
)

data class GlassDrawSpec(
    val state: GlassBlurState,
    val baseTintAlpha: Float,
    val fallbackAlpha: Float,
    val blurOverlayAlpha: Float,
    val useSolidFallback: Boolean,
    val effectiveAlpha: Float,
)

/**
 * Pure state machine governing frosted-glass backdrop lifecycle and solid-fallback invariants.
 * Guarantees that a glass surface never renders fully transparent (`effectiveAlpha >= baseTintAlpha >= 0.66f`).
 */
class GlassSurfaceController(
    val surfaceName: String,
    private val staleAfterMs: Long = 30_000L,
    private val maxRetries: Int = DEFAULT_MAX_RETRIES,
) {
    var state: GlassBlurState = GlassBlurState.NONE
        private set
    var capturedAtMs: Long = 0L
        private set
    var nullCount: Int = 0
        private set
    var recycledCount: Int = 0
        private set
    var consecutiveFailures: Int = 0
        private set

    fun onCaptureRequested() {
        state = GlassBlurState.PENDING
    }

    fun onCaptureSucceeded(nowMs: Long) {
        state = GlassBlurState.READY
        capturedAtMs = nowMs
        consecutiveFailures = 0
    }

    /**
     * Records a null/failed pixel capture.
     * @return `true` when the caller should schedule a retry; `false` when settled in `FAILED`.
     */
    fun onCaptureFailed(): Boolean {
        nullCount++
        consecutiveFailures++
        if (consecutiveFailures <= maxRetries) {
            state = GlassBlurState.PENDING
            return true
        }
        state = GlassBlurState.FAILED
        return false
    }

    /** Bounded backoff delay in ms for the current retry attempt (`consecutiveFailures >= 1`). */
    fun nextRetryDelayMs(): Long {
        val idx = (consecutiveFailures - 1).coerceIn(0, RETRY_BACKOFF_MS.lastIndex)
        return RETRY_BACKOFF_MS[idx]
    }

    fun onBitmapRecycled() {
        recycledCount++
        state = GlassBlurState.FAILED
    }

    fun invalidate() {
        state = GlassBlurState.NONE
        consecutiveFailures = 0
    }

    companion object {
        const val DEFAULT_MAX_RETRIES = 4
        val RETRY_BACKOFF_MS = longArrayOf(80L, 160L, 320L, 600L)
    }

    fun snapshotInfo(): GlassBackdropInfo = GlassBackdropInfo(
        state = state,
        capturedAtMs = capturedAtMs,
        nullCount = nullCount,
        recycledCount = recycledCount,
        surfaceName = surfaceName,
    )

    fun resolveDrawSpec(
        glassEnabled: Boolean,
        reduceTransparency: Boolean,
        requestedBaseAlpha: Float,
        nowMs: Long,
        hasBitmap: Boolean,
        bitmapRecycled: Boolean,
    ): GlassDrawSpec {
        val base = requestedBaseAlpha.coerceIn(0.66f, 0.78f)
        if (bitmapRecycled && state != GlassBlurState.FAILED) {
            onBitmapRecycled()
        }
        val isStale = capturedAtMs > 0L && (nowMs - capturedAtMs) > staleAfterMs
        val effectiveState = if (bitmapRecycled) GlassBlurState.FAILED else state

        if (!glassEnabled || reduceTransparency || effectiveState != GlassBlurState.READY || !hasBitmap || bitmapRecycled || isStale) {
            val fallback = 0.92f
            return GlassDrawSpec(
                state = effectiveState,
                baseTintAlpha = base,
                fallbackAlpha = fallback,
                blurOverlayAlpha = 0f,
                useSolidFallback = true,
                effectiveAlpha = fallback,
            )
        }

        return GlassDrawSpec(
            state = GlassBlurState.READY,
            baseTintAlpha = base,
            fallbackAlpha = 0.92f,
            blurOverlayAlpha = 1f,
            useSolidFallback = false,
            effectiveAlpha = base,
        )
    }
}

/**
 * Pure lifecycle coordinator for backdrop capture & bitmap release across
 * background, lock/unlock, rotation, split-screen, and memory-trim transitions.
 */
class BackdropLifecycleController {
    var isForeground: Boolean = false
        private set
    var hasWindowFocus: Boolean = false
        private set
    var hasValidSurface: Boolean = false
        private set
    var lifecycleEpoch: Int = 0
        private set
    var pendingCapture: Boolean = false
        private set
    var bitmapsReleased: Boolean = false
        private set

    fun onStart() {
        isForeground = true
        if (bitmapsReleased) {
            lifecycleEpoch++
            pendingCapture = true
        }
    }

    fun onResume() {
        isForeground = true
        if (bitmapsReleased || pendingCapture) {
            lifecycleEpoch++
            pendingCapture = true
        }
    }

    fun onWindowFocusChanged(focused: Boolean) {
        hasWindowFocus = focused
        if (focused && isForeground && (bitmapsReleased || pendingCapture)) {
            lifecycleEpoch++
            pendingCapture = true
        }
    }

    private var surfaceWidthPx: Int = 0
    private var surfaceHeightPx: Int = 0

    fun onSurfaceSizeChanged(widthPx: Int, heightPx: Int) {
        val valid = widthPx > 0 && heightPx > 0
        val becameValid = valid && !hasValidSurface
        val resized = valid && hasValidSurface &&
            (widthPx != surfaceWidthPx || heightPx != surfaceHeightPx)
        hasValidSurface = valid
        if (valid) {
            surfaceWidthPx = widthPx
            surfaceHeightPx = heightPx
        }
        if (!valid) {
            lifecycleEpoch++
            pendingCapture = true
        } else if (becameValid) {
            pendingCapture = true
            if (isForeground) lifecycleEpoch++
        } else if (resized) {
            // Rotation / split-screen resize while the surface stays valid:
            // the backdrop region key changes, so the exposed frame filters
            // to tint-only until a fresh capture lands. No epoch bump — the
            // content/theme identity is unchanged, only the region moved.
            pendingCapture = true
        }
    }

    fun onSurfaceDestroyed() {
        hasValidSurface = false
        lifecycleEpoch++
        pendingCapture = true
    }

    fun onConfigurationOrThemeChanged() {
        lifecycleEpoch++
        pendingCapture = true
    }

    fun onStopOrTrimMemory(releaseBitmaps: Boolean = true) {
        if (releaseBitmaps) {
            bitmapsReleased = true
            pendingCapture = true
            lifecycleEpoch++
        }
        isForeground = false
        hasWindowFocus = false
    }

    fun onTrimMemoryWhileVisible() {
        bitmapsReleased = true
        pendingCapture = true
        lifecycleEpoch++
    }

    fun shouldCaptureNow(): Boolean =
        isForeground && hasValidSurface && (pendingCapture || bitmapsReleased)

    fun markCaptureDispatched() {
        pendingCapture = false
        bitmapsReleased = false
    }
}
