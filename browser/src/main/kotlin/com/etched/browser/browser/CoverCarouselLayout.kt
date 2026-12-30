// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Pure geometry for the recents-style Cover carousel. Every card pose is
 * a pure, smooth function of `(index - scrollPosition)`: translation,
 * scale, alpha, dim, z-order, and visible label strip width.
 */
object CoverCarouselLayout {

    const val CORNER_RADIUS_DP = 30f
    const val THUMB_ASPECT = 0.48f
    const val COLUMN_HEIGHT_FRACTION = 0.90f
    const val MAX_WIDTH_FRACTION = 0.74f
    const val VISIBLE_RANGE = 2.6f
    const val LABEL_FADE_END_DISTANCE = 0.35f

    /**
     * Only the focused front card displays its favicon and title; back cards fade out
     * quickly as they move away from [scrollPosition] so adjacent labels never overlap.
     */
    fun labelAlpha(index: Int, scrollPosition: Float): Float {
        val ad = abs(index.toFloat() - scrollPosition)
        return (1f - ad / LABEL_FADE_END_DISTANCE).coerceIn(0f, 1f)
    }

    data class Pose(
        val translationXPx: Float,
        val scale: Float,
        val alpha: Float,
        val dimAlpha: Float,
        val zIndex: Float,
        /** Width of the card strip not covered by the focused card (0 when hidden). */
        val visibleStripPx: Float,
    )

    /** Mutable pose reused across frames to avoid per-frame allocations. */
    class MutablePose(
        var translationXPx: Float = 0f,
        var scale: Float = 1f,
        var alpha: Float = 1f,
        var dimAlpha: Float = 0f,
        var zIndex: Float = 0f,
        var visibleStripPx: Float = 0f,
    ) {
        fun toImmutable(): Pose = Pose(
            translationXPx = translationXPx,
            scale = scale,
            alpha = alpha,
            dimAlpha = dimAlpha,
            zIndex = zIndex,
            visibleStripPx = visibleStripPx,
        )
    }

    /** Horizontal card pitch (px) used for 1:1 finger-tracked drag. */
    fun cardPitchPx(
        focusedWidthPx: Float,
        config: CoverPagingConfig = CoverPagingConfig.Default,
    ): Float = (focusedWidthPx * config.pitchCardWidthFraction).coerceAtLeast(1f)

    /**
     * Computes the pose for card [index] at [scrollPosition] into [out] with
     * zero allocations. When [reduceMotion] is true, uses a simple slide and
     * crossfade without parallax or scale curves.
     */
    fun computePoseInto(
        index: Int,
        scrollPosition: Float,
        focusedWidthPx: Float,
        cardPitchPx: Float,
        rtl: Boolean,
        reduceMotion: Boolean,
        out: MutablePose,
        config: CoverPagingConfig = CoverPagingConfig.Default,
    ) {
        val d = index.toFloat() - scrollPosition
        val ad = abs(d)
        val dir = if (rtl) -1f else 1f

        if (reduceMotion) {
            out.translationXPx = dir * d * cardPitchPx
            out.scale = 1f
            out.alpha = (1f - ad).coerceIn(0f, 1f)
            out.dimAlpha = 0f
            out.zIndex = -ad
            out.visibleStripPx = if (ad < 0.5f) focusedWidthPx else 0f
            return
        }

        val d2 = d * d
        val tx = dir * focusedWidthPx * config.txCoeff * d / (1f + config.txCompress * ad)
        val scale = (1f - config.scaleDropAsymptote * (d2 / (d2 + config.scaleKneeSq)))
            .coerceIn(0.75f, 1f)
        val cardScaledW = focusedWidthPx * scale
        val strip = if (ad < 0.5f) {
            cardScaledW
        } else {
            (abs(tx) + cardScaledW / 2f - focusedWidthPx / 2f).coerceIn(0f, cardScaledW)
        }

        out.translationXPx = tx
        out.scale = scale
        out.alpha = 1f
        out.dimAlpha = 0f
        out.zIndex = -ad
        out.visibleStripPx = strip
    }

    fun pose(
        index: Int,
        scrollPosition: Float,
        focusedWidthPx: Float,
        rtl: Boolean,
        reduceMotion: Boolean = false,
        config: CoverPagingConfig = CoverPagingConfig.Default,
    ): Pose {
        val out = MutablePose()
        computePoseInto(
            index = index,
            scrollPosition = scrollPosition,
            focusedWidthPx = focusedWidthPx,
            cardPitchPx = cardPitchPx(focusedWidthPx, config),
            rtl = rtl,
            reduceMotion = reduceMotion,
            out = out,
            config = config,
        )
        return out.toImmutable()
    }

    fun isVisible(
        index: Int,
        scrollPosition: Float,
        config: CoverPagingConfig = CoverPagingConfig.Default,
    ): Boolean = abs(index.toFloat() - scrollPosition) <= config.visibleRange

    /** Swipe-up dismiss: past threshold, or upward fling while moving up. */
    fun shouldDismiss(
        dyPx: Float,
        velocityYPxPerSec: Float,
        thresholdPx: Float,
        velocityThresholdPxPerSec: Float = 1_200f,
    ): Boolean = dyPx <= -thresholdPx || (dyPx < 0f && velocityYPxPerSec <= -velocityThresholdPxPerSec)

    /** Nearest index to [scrollPosition] (for haptics/selection sync). */
    fun nearestIndex(scrollPosition: Float, count: Int): Int =
        if (count <= 0) 0 else scrollPosition.roundToInt().coerceIn(0, count - 1)

    /**
     * Focused card size (px) filling the free area: height = free height
     * * [COLUMN_HEIGHT_FRACTION] - label height; width follows the
     * thumbnail aspect, capped at [MAX_WIDTH_FRACTION] of the container
     * width (then height follows the aspect).
     */
    fun focusedCardSizePx(
        containerWidthPx: Float,
        containerHeightPx: Float,
        labelHeightPx: Float,
    ): Pair<Float, Float> {
        var cardH = (containerHeightPx * COLUMN_HEIGHT_FRACTION - labelHeightPx).coerceAtLeast(1f)
        var cardW = cardH * THUMB_ASPECT
        val maxW = containerWidthPx * MAX_WIDTH_FRACTION
        if (cardW > maxW) {
            cardW = maxW
            cardH = cardW / THUMB_ASPECT
        }
        return cardW to cardH
    }
}
