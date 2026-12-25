// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.components

import com.etched.browser.browser.DockedBarGeometry

/**
 * Pure geometry helpers for the floating pill perimeter comet and its
 * docked top-edge counterpart.
 */
object PillProgressRingGeometry {

    const val MIN_COMET_FRACTION = 0.26f
    private const val MAX_LOADING_FRACTION = 0.96f

    data class RingSegment(
        val start: Float,
        val end: Float,
    )

    data class DockedEdgeGeometry(
        val fillStart: Float,
        val fillEnd: Float,
        val headStart: Float,
        val headEnd: Float,
    )

    fun segmentFraction(progress: Float, isFinishing: Boolean): Float {
        if (isFinishing || progress >= 1f) return 1f
        val p = progress.coerceIn(0f, 1f)
        return (MIN_COMET_FRACTION + p * (MAX_LOADING_FRACTION - MIN_COMET_FRACTION))
            .coerceIn(MIN_COMET_FRACTION, MAX_LOADING_FRACTION)
    }

    /**
     * Perimeter offset from Compose `RoundRect` path start (top-left end of
     * the top-left corner arc) to top-center.
     */
    fun topCenterOffset(width: Float, height: Float, totalLength: Float): Float {
        if (totalLength <= 0f) return 0f
        return ((width - height).coerceAtLeast(0f) / 2f).coerceIn(0f, totalLength)
    }

    fun computePerimeterSegments(
        totalLength: Float,
        width: Float,
        height: Float,
        progress: Float,
        revolutionFraction: Float,
        isFinishing: Boolean,
        isRtl: Boolean,
        animationsEnabled: Boolean,
    ): List<RingSegment> {
        if (totalLength <= 0f) return emptyList()
        val arcLen = totalLength * segmentFraction(progress, isFinishing)
        if (arcLen >= totalLength - 0.5f) {
            return listOf(RingSegment(0f, totalLength))
        }

        val origin = topCenterOffset(width, height, totalLength)
        val rev = ((revolutionFraction % 1f) + 1f) % 1f
        val rawStart = if (animationsEnabled && !isFinishing) {
            if (isRtl) origin - rev * totalLength - arcLen else origin + rev * totalLength
        } else {
            if (isRtl) origin - arcLen else origin
        }
        val start = ((rawStart % totalLength) + totalLength) % totalLength
        val end = start + arcLen
        return if (end <= totalLength) {
            listOf(RingSegment(start, end))
        } else {
            listOf(
                RingSegment(start, totalLength),
                RingSegment(0f, end - totalLength),
            )
        }
    }

    fun computeDockedEdge(
        width: Float,
        progress: Float,
        revolutionFraction: Float,
        isFinishing: Boolean,
        isRtl: Boolean,
        animationsEnabled: Boolean,
    ): DockedEdgeGeometry {
        if (width <= 0f) return DockedEdgeGeometry(0f, 0f, 0f, 0f)
        val p = if (isFinishing) 1f else progress.coerceIn(0f, 1f)
        val fillStart = if (isRtl) width * (1f - p) else 0f
        val fillEnd = if (isRtl) width else width * p

        if (!animationsEnabled || isFinishing) {
            return DockedEdgeGeometry(fillStart, fillEnd, fillStart, fillEnd)
        }

        val rev = ((revolutionFraction % 1f) + 1f) % 1f
        val headLen = width * MIN_COMET_FRACTION
        val travelSpan = width + headLen
        val rawHeadStart = if (isRtl) {
            width - rev * travelSpan
        } else {
            -headLen + rev * travelSpan
        }
        val headStart = rawHeadStart.coerceIn(0f, width)
        val headEnd = (rawHeadStart + headLen).coerceIn(0f, width)
        return DockedEdgeGeometry(
            fillStart = fillStart,
            fillEnd = fillEnd,
            headStart = minOf(headStart, headEnd),
            headEnd = maxOf(headStart, headEnd),
        )
    }

    enum class PillProgressIndicatorMode {
        FLOATING_RING,
        DOCKED_EDGE,
    }

    fun resolveIndicatorMode(
        isTopToolbar: Boolean,
        morphFraction: Float,
    ): PillProgressIndicatorMode =
        if (!isTopToolbar && morphFraction >= 0.5f) {
            PillProgressIndicatorMode.DOCKED_EDGE
        } else {
            PillProgressIndicatorMode.FLOATING_RING
        }

    fun floatingRingAlpha(morphFraction: Float, ringAlpha: Float): Float =
        (1f - morphFraction.coerceIn(0f, 1f)) * ringAlpha.coerceIn(0f, 1f)

    fun dockedRingAlpha(morphFraction: Float, ringAlpha: Float): Float =
        DockedBarGeometry.barGlassAlpha(morphFraction) * ringAlpha.coerceIn(0f, 1f)
}
