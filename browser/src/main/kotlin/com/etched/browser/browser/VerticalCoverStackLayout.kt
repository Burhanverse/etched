// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sign

/**
 * Pure geometry for the vertical Cover-style stacked tab switcher.
 * Keeps one centered front card with up to 2 peeking cards above (showing top label strip)
 * and 2 peeking cards below (showing bottom label strip) strictly inside the viewport.
 */
object VerticalCoverStackLayout {

    const val CORNER_RADIUS_DP = 26f
    const val VISIBLE_HALF_WINDOW = 3
    const val PEEK_FULL_ALPHA_DISTANCE = 2.0f
    const val FADE_OUT_END_DISTANCE = 2.55f

    data class Metrics(
        val cardWidthPx: Float,
        val cardHeightPx: Float,
        val headerHeightPx: Float,
        val peekStripHeightPx: Float,
        val cardPitchPx: Float,
        val verticalPadPx: Float,
        val sidePadPx: Float,
        val usableWidthPx: Float,
        val usableHeightPx: Float,
    )

    data class CardBounds(
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float,
        val alpha: Float,
        val isVisible: Boolean,
    )

    class MutablePose(
        var translationYPx: Float = 0f,
        var scale: Float = 1f,
        var alpha: Float = 1f,
        var zIndex: Float = 0f,
    )

    fun frontHeaderAlpha(index: Int, scrollPosition: Float): Float {
        val ad = abs(index.toFloat() - scrollPosition)
        return (1f - ad / 0.35f).coerceIn(0f, 1f)
    }

    fun topPeekLabelAlpha(index: Int, scrollPosition: Float): Float {
        val d = index.toFloat() - scrollPosition
        return if (d < -0.35f) ((-d - 0.35f) / 0.35f).coerceIn(0f, 1f) else 0f
    }

    fun bottomPeekLabelAlpha(index: Int, scrollPosition: Float): Float {
        val d = index.toFloat() - scrollPosition
        return if (d > 0.35f) ((d - 0.35f) / 0.35f).coerceIn(0f, 1f) else 0f
    }

    fun backCoverAlpha(index: Int, scrollPosition: Float): Float {
        val ad = abs(index.toFloat() - scrollPosition)
        return ((ad - 0.10f) / 0.45f).coerceIn(0f, 1f)
    }

    fun computeMetrics(
        containerWidthPx: Float,
        containerHeightPx: Float,
        density: Float,
        fontScale: Float = 1f,
        config: CoverPagingConfig = CoverPagingConfig.Default,
    ): Metrics {
        val safeDensity = density.coerceAtLeast(1f)
        val safeFont = fontScale.coerceIn(1f, 1.4f)
        val isLandscape = containerWidthPx > containerHeightPx

        val verticalPadPx = ((if (isLandscape) 10f else 14f) * safeDensity)
            .coerceAtMost(containerHeightPx * 0.08f)
        val sidePadPx = (18f * safeDensity)
            .coerceAtMost(containerWidthPx * 0.10f)
        val usableW = (containerWidthPx - 2f * sidePadPx).coerceAtLeast(1f)
        val usableH = (containerHeightPx - 2f * verticalPadPx).coerceAtLeast(1f)

        val peekStripHeightPx = if (isLandscape) {
            (36f * safeFont * safeDensity).coerceAtMost(usableH * 0.125f)
        } else {
            (40f * safeFont * safeDensity).coerceAtMost(usableH * 0.145f)
        }

        val cardHeightPx = (usableH - 4.5f * peekStripHeightPx)
            .coerceAtLeast(usableH * 0.36f)
            .coerceAtLeast(1f)

        val cardWidthPx = if (isLandscape) {
            min(usableW * 0.72f, cardHeightPx * 1.65f)
                .coerceAtMost(usableW)
                .coerceAtLeast(1f)
        } else {
            min(usableW * 0.90f, 440f * safeDensity)
                .coerceAtMost(usableW)
                .coerceAtLeast(1f)
        }
        val headerHeightPx = (46f * safeFont * safeDensity).coerceAtMost(cardHeightPx * 0.42f)
        val cardPitchPx = (cardHeightPx * config.pitchCardWidthFraction).coerceAtLeast(1f)

        return Metrics(
            cardWidthPx = cardWidthPx,
            cardHeightPx = cardHeightPx,
            headerHeightPx = headerHeightPx,
            peekStripHeightPx = peekStripHeightPx,
            cardPitchPx = cardPitchPx,
            verticalPadPx = verticalPadPx,
            sidePadPx = sidePadPx,
            usableWidthPx = usableW,
            usableHeightPx = usableH,
        )
    }

    fun computePoseInto(
        index: Int,
        scrollPosition: Float,
        metrics: Metrics,
        reduceMotion: Boolean,
        out: MutablePose,
        config: CoverPagingConfig = CoverPagingConfig.Default,
    ) {
        val d = index.toFloat() - scrollPosition
        val ad = abs(d)

        if (reduceMotion) {
            val rawTy = d * metrics.cardPitchPx
            val maxOffset = (metrics.usableHeightPx * 0.5f - metrics.cardHeightPx * 0.5f)
                .coerceAtLeast(0f)
            out.translationYPx = rawTy.coerceIn(-maxOffset, maxOffset)
            out.scale = 1f
            out.alpha = (1f - ad).coerceIn(0f, 1f)
            out.zIndex = -ad
            return
        }

        val d2 = d * d
        val scale = (1f - config.scaleDropAsymptote * (d2 / (d2 + config.scaleKneeSq)))
            .coerceIn(0.75f, 1f)
        val protrusion = if (ad <= PEEK_FULL_ALPHA_DISTANCE) {
            ad * metrics.peekStripHeightPx
        } else {
            (PEEK_FULL_ALPHA_DISTANCE + ((ad - PEEK_FULL_ALPHA_DISTANCE) * 0.45f).coerceAtMost(0.25f)) *
                metrics.peekStripHeightPx
        }
        val absTy = 0.5f * metrics.cardHeightPx * (1f - scale) + protrusion
        val rawTy = sign(d) * absTy

        val edgeAlpha = if (ad <= PEEK_FULL_ALPHA_DISTANCE) {
            1f
        } else {
            val span = (FADE_OUT_END_DISTANCE - PEEK_FULL_ALPHA_DISTANCE).coerceAtLeast(0.01f)
            (1f - (ad - PEEK_FULL_ALPHA_DISTANCE) / span).coerceIn(0f, 1f)
        }
        val maxCenterOffset = (metrics.usableHeightPx * 0.5f - 0.5f * metrics.cardHeightPx * scale)
            .coerceAtLeast(0f)

        out.translationYPx = rawTy.coerceIn(-maxCenterOffset, maxCenterOffset)
        out.scale = scale
        out.alpha = edgeAlpha
        out.zIndex = -ad
    }

    fun visibleIndexRange(scrollPosition: Float, count: Int): IntRange {
        if (count <= 0) return IntRange.EMPTY
        val center = CoverCarouselLayout.nearestIndex(scrollPosition, count)
        val first = (center - VISIBLE_HALF_WINDOW).coerceAtLeast(0)
        val last = (center + VISIBLE_HALF_WINDOW).coerceAtMost(count - 1)
        return first..last
    }

    fun shouldDismissSideways(
        dxPx: Float,
        velocityXPxPerSec: Float,
        thresholdPx: Float,
        velocityThresholdPxPerSec: Float = 1_200f,
    ): Boolean = abs(dxPx) >= thresholdPx ||
        (dxPx != 0f && sign(dxPx) == sign(velocityXPxPerSec) && abs(velocityXPxPerSec) >= velocityThresholdPxPerSec)

    fun computeRenderedBounds(
        index: Int,
        scrollPosition: Float,
        containerWidthPx: Float,
        containerHeightPx: Float,
        metrics: Metrics,
        reduceMotion: Boolean = false,
        dismissOffsetXPx: Float = 0f,
        openProgress: Float = 0f,
        isOpening: Boolean = false,
        config: CoverPagingConfig = CoverPagingConfig.Default,
    ): CardBounds {
        val pose = MutablePose()
        computePoseInto(
            index = index,
            scrollPosition = scrollPosition,
            metrics = metrics,
            reduceMotion = reduceMotion,
            out = pose,
            config = config,
        )

        val centerX = containerWidthPx * 0.5f
        val centerY = containerHeightPx * 0.5f

        if (isOpening) {
            val p = openProgress.coerceIn(0f, 1f)
            val startLeft = centerX - metrics.cardWidthPx * 0.5f
            val startTop = centerY + pose.translationYPx - metrics.cardHeightPx * 0.5f
            val startRight = startLeft + metrics.cardWidthPx
            val startBottom = startTop + metrics.cardHeightPx
            val l = startLeft * (1f - p)
            val t = startTop * (1f - p)
            val r = startRight + (containerWidthPx - startRight) * p
            val b = startBottom + (containerHeightPx - startBottom) * p
            return CardBounds(l, t, r, b, alpha = 1f, isVisible = true)
        }

        val halfW = metrics.cardWidthPx * pose.scale * 0.5f
        val halfH = metrics.cardHeightPx * pose.scale * 0.5f
        val l = centerX + dismissOffsetXPx - halfW
        val t = centerY + pose.translationYPx - halfH
        val r = centerX + dismissOffsetXPx + halfW
        val b = centerY + pose.translationYPx + halfH
        return CardBounds(l, t, r, b, alpha = pose.alpha, isVisible = pose.alpha > 0f)
    }
}
