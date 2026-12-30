// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.min

/**
 * Pure geometry for the vertical overlapping card stack tab switcher.
 * Cards overlap top-to-bottom so covered cards expose their frosted header,
 * while the front/active card sits prominently near the bottom.
 */
object VerticalTabStackLayout {

    data class Metrics(
        val cardWidthPx: Float,
        val cardHeightPx: Float,
        val headerHeightPx: Float,
        val restPitchPx: Float,
        val topPadPx: Float,
        val bottomPadPx: Float,
    )

    class MutableCardPose(
        var translationYPx: Float = 0f,
        var scale: Float = 1f,
        var alpha: Float = 1f,
        var zIndex: Float = 0f,
    )

    fun computeMetrics(
        viewportWidthPx: Float,
        viewportHeightPx: Float,
        density: Float,
        fontScale: Float = 1f,
    ): Metrics {
        val safeDensity = density.coerceAtLeast(1f)
        val safeFont = fontScale.coerceIn(1f, 1.5f)
        val isLandscape = viewportHeightPx < viewportWidthPx

        val cardWidthPx = min(viewportWidthPx - 32f * safeDensity, 520f * safeDensity)
            .coerceAtLeast(160f * safeDensity)
        val headerHeightPx = 52f * safeFont * safeDensity

        val rawCardHeight = if (isLandscape) {
            (viewportHeightPx * 0.72f).coerceIn(170f * safeDensity, 280f * safeDensity)
        } else {
            (viewportHeightPx * 0.62f).coerceIn(260f * safeDensity, 460f * safeDensity)
        }
        val maxCardHeight = (viewportHeightPx - 28f * safeDensity)
            .coerceAtLeast(headerHeightPx + 60f * safeDensity)
        val cardHeightPx = rawCardHeight.coerceAtMost(maxCardHeight)

        // Always exceed headerHeightPx so covered cards never hide their header.
        val restPitchPx = headerHeightPx + (if (isLandscape) 22f else 40f) * safeDensity
        val topPadPx = 12f * safeDensity
        val bottomPadPx = 16f * safeDensity

        return Metrics(
            cardWidthPx = cardWidthPx,
            cardHeightPx = cardHeightPx,
            headerHeightPx = headerHeightPx,
            restPitchPx = restPitchPx,
            topPadPx = topPadPx,
            bottomPadPx = bottomPadPx,
        )
    }

    fun maxScrollPx(
        count: Int,
        metrics: Metrics,
        viewportHeightPx: Float,
    ): Float {
        if (count <= 0) return 0f
        val contentHeight = metrics.topPadPx +
            (count - 1).coerceAtLeast(0) * metrics.restPitchPx +
            metrics.cardHeightPx +
            metrics.bottomPadPx
        return (contentHeight - viewportHeightPx).coerceAtLeast(0f)
    }

    fun scrollForTab(
        index: Int,
        count: Int,
        metrics: Metrics,
        viewportHeightPx: Float,
    ): Float {
        if (count <= 0) return 0f
        val safeIdx = index.coerceIn(0, count - 1)
        val desiredTop = (viewportHeightPx - metrics.bottomPadPx - metrics.cardHeightPx)
            .coerceAtLeast(metrics.topPadPx)
        val idealTop = metrics.topPadPx + safeIdx * metrics.restPitchPx
        return (idealTop - desiredTop).coerceIn(0f, maxScrollPx(count, metrics, viewportHeightPx))
    }

    fun visibleIndexRange(
        count: Int,
        scrollOffsetPx: Float,
        viewportHeightPx: Float,
        metrics: Metrics,
        overscan: Int = 2,
    ): IntRange {
        if (count <= 0 || metrics.restPitchPx <= 0f) return IntRange.EMPTY
        val pitch = metrics.restPitchPx
        val minY = -overscan * pitch
        val maxY = viewportHeightPx + overscan * pitch
        val firstRaw = floor((scrollOffsetPx + minY - metrics.topPadPx - metrics.cardHeightPx) / pitch).toInt()
        val lastRaw = ceil((scrollOffsetPx + maxY - metrics.topPadPx) / pitch).toInt()
        val first = firstRaw.coerceIn(0, count - 1)
        val last = lastRaw.coerceIn(0, count - 1)
        return if (first <= last) first..last else IntRange.EMPTY
    }

    fun computeCardPoseInto(
        index: Int,
        scrollOffsetPx: Float,
        spreadFactor: Float,
        viewportHeightPx: Float,
        metrics: Metrics,
        reduceMotion: Boolean,
        out: MutableCardPose,
    ) {
        val baseY = metrics.topPadPx + index * metrics.restPitchPx - scrollOffsetPx
        if (reduceMotion) {
            out.translationYPx = baseY
            out.scale = 1f
            out.alpha = 1f
            out.zIndex = index.toFloat()
            return
        }

        val spread = spreadFactor.coerceIn(0f, 1f)
        val centerY = viewportHeightPx * 0.5f
        val cardCenterY = baseY + metrics.cardHeightPx * 0.5f
        val spreadShift = (cardCenterY - centerY) * 0.20f * spread
        val y = baseY + spreadShift
        val topFraction = (y / (viewportHeightPx * 0.45f).coerceAtLeast(1f)).coerceIn(0f, 1f)
        val scale = 0.94f + 0.06f * topFraction

        out.translationYPx = y
        out.scale = scale
        out.alpha = 1f
        out.zIndex = index.toFloat()
    }
}
