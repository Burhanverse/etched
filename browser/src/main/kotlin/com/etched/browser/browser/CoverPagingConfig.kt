// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

/**
 * Single configuration object for Cover carousel paging physics,
 * springs, rubber-banding, pose curves, and frosted-glass constants.
 *
 * All values are documented defaults unless fitted against reference captures.
 */
data class CoverPagingConfig(
    // Pitch & drag (defaults)
    val pitchCardWidthFraction: Float = 0.72f,
    val rubberBandCoefficient: Float = 0.55f,
    val axisLockBias: Float = 1.2f,

    // One-tab-per-swipe thresholds (defaults)
    val maxVelocityDpPerSec: Float = 6000f,
    val minFlingVelocityDpPerSec: Float = 180f,
    val dragAdvanceFraction: Float = 0.22f,

    // Critically damped spring (defaults)
    val springDampingRatio: Float = 1.0f,
    val springResponseSec: Float = 0.38f,
    val springMaxOmegaMultiplier: Float = 4.0f,
    val springSettlePositionEps: Float = 0.002f,
    val springSettleVelocityEps: Float = 0.02f,
    val springMaxDtSec: Float = 0.050f,

    // Motion curves & geometry (defaults)
    val focusedCornerRadiusDp: Float = 30f,
    val thumbAspect: Float = 0.48f,
    val columnHeightFraction: Float = 0.90f,
    val maxWidthFraction: Float = 0.74f,
    val visibleRange: Float = 2.6f,
    val scaleDropAsymptote: Float = 0.18666667f,
    val scaleKneeSq: Float = 1.3333334f,
    val txCoeff: Float = 0.232f,
    val txCompress: Float = 0.22f,
    val dismissThresholdDp: Float = 90f,
    val dismissVelocityDpPerSec: Float = 450f,

    // Frosted glass curves (defaults)
    val frostKneeSq: Float = 0.55f,
    val frostTintMax: Float = 0.48f,
    val frostFallbackTintFloor: Float = 0.66f,
    val frostFallbackTintMax: Float = 0.88f,
    val exitFadeStartFraction: Float = 0.90f,
) {
    companion object {
        val Default = CoverPagingConfig()
    }
}
