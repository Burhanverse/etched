// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import kotlin.math.PI
import kotlin.math.abs

/**
 * Pure, zero-allocation physics math for the Cover carousel:
 * strict one-card-per-swipe target selection, iOS rubber-banding with C1
 * derivative, and critically damped spring angular frequency helpers.
 */
object CoverPagingPhysics {

    data class TargetSelection(
        val targetIndex: Int,
        val clampedVelocityPxPerSec: Float,
        val velocityCardsPerSec: Float,
        val dragDeltaCards: Float,
        val step: Int,
        val isFling: Boolean,
    )

    /**
     * iOS rubber-band formula:
     *   offset = (1 - 1 / ((x * c / d) + 1)) * d
     * where x is positive overscroll distance (px), c is [coefficient] (0.55),
     * and d is [dimensionPx] (screen/container width).
     */
    fun rubberBandOffsetPx(
        overscrollPx: Float,
        dimensionPx: Float,
        coefficient: Float,
    ): Float {
        if (overscrollPx <= 0f || dimensionPx <= 0f || coefficient <= 0f) return 0f
        return (1f - 1f / ((overscrollPx * coefficient / dimensionPx) + 1f)) * dimensionPx
    }

    /**
     * Exact derivative d(offset)/dx of [rubberBandOffsetPx] for C1 velocity
     * hand-off when releasing from an overscrolled drag:
     *   d/dx [(1 - 1 / (x*c/d + 1)) * d] = c / (x*c/d + 1)^2.
     */
    fun rubberBandDerivative(
        overscrollPx: Float,
        dimensionPx: Float,
        coefficient: Float,
    ): Float {
        if (overscrollPx <= 0f || dimensionPx <= 0f || coefficient <= 0f) return 1f
        val denom = (overscrollPx * coefficient / dimensionPx) + 1f
        return coefficient / (denom * denom)
    }

    /**
     * Applies iOS rubber-banding to [rawPos] when outside `[0, count - 1]`.
     */
    fun applyRubberBandPosition(
        rawPos: Float,
        count: Int,
        cardPitchPx: Float,
        dimensionPx: Float,
        coefficient: Float,
    ): Float {
        if (count <= 0) return 0f
        val maxPos = (count - 1).toFloat()
        val pitch = cardPitchPx.coerceAtLeast(1f)
        return when {
            rawPos < 0f -> {
                val overscrollPx = -rawPos * pitch
                -rubberBandOffsetPx(overscrollPx, dimensionPx, coefficient) / pitch
            }
            rawPos > maxPos -> {
                val overscrollPx = (rawPos - maxPos) * pitch
                maxPos + rubberBandOffsetPx(overscrollPx, dimensionPx, coefficient) / pitch
            }
            else -> rawPos
        }
    }

    /**
     * Hard one-card-per-swipe target selection:
     * - Velocity is clamped to `±maxVelocityDpPerSec * density`.
     * - If `|v| >= minFlingVelocityDpPerSec`: moves exactly `±1` card in the
     *   direction of velocity, never more.
     * - Otherwise (slow drag): moves `±1` card if `|dragDeltaCards| >= dragAdvanceFraction`
     *   (~22% of card pitch), else springs back to [gestureStartIndex].
     * - Clamped to `[0, count - 1]`.
     */
    fun selectTarget(
        dragDeltaCards: Float,
        gestureStartIndex: Int,
        velocityPxPerSec: Float,
        cardPitchPx: Float,
        density: Float,
        count: Int,
        config: CoverPagingConfig = CoverPagingConfig.Default,
    ): TargetSelection {
        if (count <= 0) {
            return TargetSelection(
                targetIndex = 0,
                clampedVelocityPxPerSec = 0f,
                velocityCardsPerSec = 0f,
                dragDeltaCards = 0f,
                step = 0,
                isFling = false,
            )
        }
        val safeDensity = density.coerceAtLeast(0.5f)
        val safePitch = cardPitchPx.coerceAtLeast(1f)
        val maxPxPerSec = config.maxVelocityDpPerSec * safeDensity
        val clampedPx = velocityPxPerSec.coerceIn(-maxPxPerSec, maxPxPerSec)
        val velDp = clampedPx / safeDensity
        val velCards = clampedPx / safePitch
        val absVelDp = abs(velDp)
        val maxIndex = count - 1
        val clampedStart = gestureStartIndex.coerceIn(0, maxIndex)

        val isFling = absVelDp >= config.minFlingVelocityDpPerSec
        val step = when {
            isFling -> if (velCards > 0f) 1 else -1
            dragDeltaCards >= config.dragAdvanceFraction -> 1
            dragDeltaCards <= -config.dragAdvanceFraction -> -1
            else -> 0
        }
        val target = (clampedStart + step).coerceIn(0, maxIndex)
        return TargetSelection(
            targetIndex = target,
            clampedVelocityPxPerSec = clampedPx,
            velocityCardsPerSec = velCards,
            dragDeltaCards = dragDeltaCards,
            step = target - clampedStart,
            isFling = isFling,
        )
    }

    /** Natural angular frequency omega (rad/s) for a spring response time in seconds. */
    fun baseOmega(responseSec: Float): Float =
        (2.0 * PI / responseSec.toDouble().coerceAtLeast(0.05)).toFloat()

    /**
     * Computes an adaptive critically-damped omega so interior settles with
     * opposing release velocity never overshoot the target.
     */
    fun computeNoOvershootOmega(
        displacement: Float,
        velocity: Float,
        config: CoverPagingConfig = CoverPagingConfig.Default,
    ): Float {
        val base = baseOmega(config.springResponseSec)
        val maxOmega = base * config.springMaxOmegaMultiplier
        if (displacement * velocity >= 0f) return base
        val absX = abs(displacement)
        val needed = if (absX >= 1e-3f) abs(velocity) / absX else maxOmega
        return maxOf(base, needed).coerceAtMost(maxOmega)
    }
}
