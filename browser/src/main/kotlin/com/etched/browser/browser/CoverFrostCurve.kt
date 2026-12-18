// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

/**
 * Pure, zero-allocation frosted-glass visual math for Cover cards.
 *
 * Secondary cards (`|d| > 0`) and cards dragged up to close (`dismissProgress > 0`)
 * remain 100% opaque (`cardOpacity == 1f`) and transition smoothly from sharp
 * to frosted glass (cached blurred thumbnail + glass tint overlay).
 * When blur is unavailable/disabled or still generating, a solid tinted glass
 * fallback (>= 66% floor) is used instead — never transparency.
 * Any final exit fade is restricted to the last ~10% of the fly-off exit.
 */
object CoverFrostCurve {

    data class FrostVisuals(
        val cardOpacity: Float,
        val blurredLayerAlpha: Float,
        val tintOverlayAlpha: Float,
    )

    class MutableFrostVisuals(
        var cardOpacity: Float = 1f,
        var blurredLayerAlpha: Float = 0f,
        var tintOverlayAlpha: Float = 0f,
    ) {
        fun toImmutable(): FrostVisuals = FrostVisuals(
            cardOpacity = cardOpacity,
            blurredLayerAlpha = blurredLayerAlpha,
            tintOverlayAlpha = tintOverlayAlpha,
        )
    }

    fun computeInto(
        absDistance: Float,
        dismissProgress: Float,
        flyOffProgress: Float,
        blurAvailable: Boolean,
        blurredBitmapReady: Boolean,
        out: MutableFrostVisuals,
        config: CoverPagingConfig = CoverPagingConfig.Default,
    ) {
        val d2 = absDistance * absDistance
        val distanceFrost = d2 / (d2 + config.frostKneeSq)
        val closeFrost = dismissProgress.coerceIn(0f, 1f)
        val effectiveFrost = maxOf(distanceFrost, closeFrost).coerceIn(0f, 1f)

        val fly = flyOffProgress.coerceIn(0f, 1f)
        val cardOpacity = if (fly <= config.exitFadeStartFraction) {
            1f
        } else {
            ((1f - fly) / (1f - config.exitFadeStartFraction)).coerceIn(0f, 1f)
        }

        val blurredLayerAlpha: Float
        val tintOverlayAlpha: Float
        if (blurAvailable && blurredBitmapReady) {
            blurredLayerAlpha = effectiveFrost
            tintOverlayAlpha = (config.frostTintMax * effectiveFrost).coerceIn(0f, 1f)
        } else {
            blurredLayerAlpha = 0f
            tintOverlayAlpha = if (effectiveFrost <= 0.01f) {
                0f
            } else {
                val range = config.frostFallbackTintMax - config.frostFallbackTintFloor
                val floorTarget = config.frostFallbackTintFloor + range * effectiveFrost
                (floorTarget * minOf(1f, effectiveFrost * 2.5f)).coerceIn(0f, 1f)
            }
        }

        out.cardOpacity = cardOpacity
        out.blurredLayerAlpha = blurredLayerAlpha
        out.tintOverlayAlpha = tintOverlayAlpha
    }

    fun compute(
        absDistance: Float,
        dismissProgress: Float,
        flyOffProgress: Float,
        blurAvailable: Boolean,
        blurredBitmapReady: Boolean,
        config: CoverPagingConfig = CoverPagingConfig.Default,
    ): FrostVisuals {
        val out = MutableFrostVisuals()
        computeInto(
            absDistance = absDistance,
            dismissProgress = dismissProgress,
            flyOffProgress = flyOffProgress,
            blurAvailable = blurAvailable,
            blurredBitmapReady = blurredBitmapReady,
            out = out,
            config = config,
        )
        return out.toImmutable()
    }
}
