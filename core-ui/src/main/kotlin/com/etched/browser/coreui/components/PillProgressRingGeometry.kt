// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.components

import com.etched.browser.browser.DockedBarGeometry
import com.etched.browser.engineapi.LoadProgressPhase
import com.etched.browser.engineapi.TabLoadProgress
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.exp
import kotlin.math.pow

/**
 * Pure geometry and progress-motion helpers for the single real-progress tracker
 * on the floating pill perimeter and its docked top-edge counterpart.
 */
object PillProgressRingGeometry {

    data class RingSegment(
        val start: Float,
        val end: Float,
    )

    data class DockedEdgeGeometry(
        val fillStart: Float,
        val fillEnd: Float,
    )

    fun segmentFraction(progress: Float, isFinishing: Boolean): Float {
        if (isFinishing || progress >= 1f) return 1f
        return progress.coerceIn(0f, 1f)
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
        isFinishing: Boolean,
        isRtl: Boolean,
    ): List<RingSegment> {
        if (totalLength <= 0f) return emptyList()
        val arcLen = totalLength * segmentFraction(progress, isFinishing)
        if (arcLen <= 0.5f) return emptyList()
        if (arcLen >= totalLength - 0.5f) {
            return listOf(RingSegment(0f, totalLength))
        }

        val origin = topCenterOffset(width, height, totalLength)
        val rawStart = if (isRtl) origin - arcLen else origin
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
        isFinishing: Boolean,
        isRtl: Boolean,
    ): DockedEdgeGeometry {
        if (width <= 0f) return DockedEdgeGeometry(0f, 0f)
        val f = segmentFraction(progress, isFinishing)
        if (f <= 0f) return DockedEdgeGeometry(0f, 0f)
        val fillStart = if (isRtl) width * (1f - f) else 0f
        val fillEnd = if (isRtl) width else width * f
        return DockedEdgeGeometry(fillStart = fillStart, fillEnd = fillEnd)
    }

    /**
     * Maps the leading progress tip vector `(dx, dy)` relative to the pill center
     * to a normalized sweep stop in `[0.02f, 1f]` starting at top-center (`-90deg`).
     */
    fun sweepStopForTip(
        dx: Float,
        dy: Float,
        progressFraction: Float,
        isRtl: Boolean,
    ): Float {
        if (progressFraction >= 0.995f) return 1f
        if (progressFraction <= 0.005f) return 0.02f
        val twoPi = (2.0 * PI).toFloat()
        // Angle clockwise from top-center (0, -1): atan2(dx, -dy) in [-PI, PI]
        val signed = if (isRtl) atan2(-dx, -dy) else atan2(dx, -dy)
        val norm = ((signed % twoPi) + twoPi) % twoPi / twoPi
        return norm.coerceIn(0.02f, 1f)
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

    fun closingBlend(progress: Float, isFinishing: Boolean): Float {
        if (isFinishing || progress >= 1f) return 1f
        val t = ((progress - 0.88f) / 0.12f).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    fun cometCoreAlpha(u: Float, progress: Float, isFinishing: Boolean): Float {
        val clampedU = u.coerceIn(0f, 1f)
        val base = clampedU.pow(1.45f)
        val close = closingBlend(progress, isFinishing)
        return (base + (1f - base) * close).coerceIn(0f, 1f)
    }

    fun cometColorPosition(u: Float, progress: Float, isFinishing: Boolean): Float {
        val clampedU = u.coerceIn(0f, 1f)
        val close = closingBlend(progress, isFinishing)
        return (clampedU + (1f - clampedU) * close).coerceIn(0f, 1f)
    }

    fun monotonicTargetProgress(
        currentDisplay: Float,
        incomingProgress: Float,
        isNewGeneration: Boolean,
    ): Float {
        val clamped = incomingProgress.coerceIn(0f, 1f)
        return if (isNewGeneration) clamped else maxOf(currentDisplay.coerceIn(0f, 1f), clamped)
    }

    fun creepProgress(elapsedMs: Long): Float {
        if (elapsedMs <= 0L) return 0.08f
        val sec = elapsedMs / 1000f
        return (0.08f + (0.90f - 0.08f) * (1f - exp(-sec / 2.2f))).coerceIn(0.08f, 0.90f)
    }

    fun loadingTargetProgress(realProgress: Int, elapsedMs: Long): Float =
        maxOf((realProgress / 100f).coerceIn(0f, 0.99f), creepProgress(elapsedMs))
            .coerceIn(0.08f, 0.99f)

    fun stepSmoothProgress(current: Float, target: Float, dtSec: Float): Float {
        if (target <= current) return current.coerceIn(0f, 1f)
        val k = 1f - exp(-dtSec.coerceIn(0f, 0.1f) * 8.5f)
        return (current + (target - current) * k).coerceIn(current, target)
    }

    fun initialVisualProgress(loadProgress: TabLoadProgress, nowMs: Long): Float =
        when (loadProgress.phase) {
            LoadProgressPhase.IDLE -> 0f
            LoadProgressPhase.LOADING -> loadingTargetProgress(
                realProgress = loadProgress.progress,
                elapsedMs = (nowMs - loadProgress.startedAtMs).coerceAtLeast(0L),
            )
            LoadProgressPhase.FINISHING -> 1f
            LoadProgressPhase.CANCELLING -> (loadProgress.progress / 100f).coerceIn(0.08f, 0.99f)
        }

    fun initialVisualAlpha(loadProgress: TabLoadProgress): Float =
        if (loadProgress.phase == LoadProgressPhase.IDLE || !loadProgress.visible) 0f else 1f
}
