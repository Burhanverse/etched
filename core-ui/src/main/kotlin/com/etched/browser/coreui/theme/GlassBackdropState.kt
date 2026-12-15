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
) {
    var state: GlassBlurState = GlassBlurState.NONE
        private set
    var capturedAtMs: Long = 0L
        private set
    var nullCount: Int = 0
        private set
    var recycledCount: Int = 0
        private set
    private var consecutiveFailures: Int = 0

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
     * @return `true` when the caller should schedule a single retry on the next frame; `false` when settled in `FAILED`.
     */
    fun onCaptureFailed(): Boolean {
        nullCount++
        consecutiveFailures++
        if (consecutiveFailures == 1) {
            state = GlassBlurState.PENDING
            return true
        }
        state = GlassBlurState.FAILED
        return false
    }

    fun onBitmapRecycled() {
        recycledCount++
        state = GlassBlurState.FAILED
    }

    fun invalidate() {
        state = GlassBlurState.NONE
        consecutiveFailures = 0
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
