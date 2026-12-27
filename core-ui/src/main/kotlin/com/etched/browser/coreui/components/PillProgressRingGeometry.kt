// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.components

import androidx.compose.ui.graphics.Color
import com.etched.browser.browser.DockedBarGeometry
import com.etched.browser.engineapi.LoadProgressPhase
import com.etched.browser.engineapi.TabLoadProgress
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.exp
import kotlin.math.pow

/**
 * Pure geometry and color helpers for the single real-progress tracker on the
 * floating pill perimeter and its docked top-edge counterpart.
 */
object PillProgressRingGeometry {

    data class CometPalette(
        val tail: Color,
        val mid: Color,
        val headCore: Color,
        val aura: Color,
        val headGlow: Color,
    )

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

    fun cometAuraAlpha(
        u: Float,
        progress: Float,
        isFinishing: Boolean,
        isDark: Boolean,
    ): Float {
        val clampedU = u.coerceIn(0f, 1f)
        val peak = if (isDark) 0.68f else 0.50f
        val base = clampedU.pow(2.0f) * peak
        val close = closingBlend(progress, isFinishing)
        return (base + (peak * 0.45f - base) * (close * 0.55f)).coerceIn(0f, 1f)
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
        if (loadProgress.phase == LoadProgressPhase.IDLE) 0f else 1f

    fun boostCometPalette(
        primary: Color,
        secondary: Color,
        tertiary: Color,
        isDark: Boolean,
    ): CometPalette {
        val pHsl = rgbToHsl(primary)
        val sHsl = rgbToHsl(secondary)
        val tHsl = rgbToHsl(tertiary)
        val fallbackHue = when {
            pHsl[1] >= 0.03f -> pHsl[0]
            tHsl[1] >= 0.03f -> tHsl[0]
            sHsl[1] >= 0.03f -> sHsl[0]
            else -> 220f
        }
        val midHue = if (pHsl[1] >= 0.03f) pHsl[0] else fallbackHue
        val rawTailHue = if (tHsl[1] >= 0.03f) tHsl[0] else (midHue + 32f) % 360f
        val tailHue = if (shortestHueDistance(rawTailHue, midHue) < 22f) {
            (midHue + 32f) % 360f
        } else {
            rawTailHue
        }

        val baseSat = maxOf(pHsl[1], tHsl[1])
        val midSat = (baseSat * 1.45f).coerceIn(if (isDark) 0.78f else 0.82f, 0.96f)
        val tailSat = (maxOf(tHsl[1], baseSat) * 1.35f).coerceIn(if (isDark) 0.72f else 0.76f, 0.92f)
        val headSat = (midSat * 1.05f).coerceIn(if (isDark) 0.82f else 0.88f, 0.96f)
        val auraSat = (midSat * 1.08f).coerceIn(if (isDark) 0.84f else 0.90f, 0.98f)

        val midLight = if (isDark) pHsl[2].coerceIn(0.62f, 0.76f) else pHsl[2].coerceIn(0.42f, 0.54f)
        val tailLight = if (isDark) tHsl[2].coerceIn(0.56f, 0.70f) else tHsl[2].coerceIn(0.40f, 0.52f)
        val headLight = if (isDark) 0.86f else 0.62f
        val auraLight = if (isDark) 0.66f else 0.52f
        val headGlowLight = if (isDark) 0.80f else 0.58f

        return CometPalette(
            tail = hslToColor(tailHue, tailSat, tailLight, 1f),
            mid = hslToColor(midHue, midSat, midLight, 1f),
            headCore = hslToColor(midHue, headSat, headLight, 1f),
            aura = hslToColor(midHue, auraSat, auraLight, 1f),
            headGlow = hslToColor(midHue, headSat, headGlowLight, 1f),
        )
    }

    private fun shortestHueDistance(a: Float, b: Float): Float {
        val diff = abs(a - b) % 360f
        return if (diff > 180f) 360f - diff else diff
    }

    private fun rgbToHsl(color: Color): FloatArray {
        val r = color.red.coerceIn(0f, 1f)
        val g = color.green.coerceIn(0f, 1f)
        val b = color.blue.coerceIn(0f, 1f)
        val max = maxOf(r, g, b)
        val min = minOf(r, g, b)
        val l = (max + min) / 2f
        val d = max - min
        if (d < 0.0001f) return floatArrayOf(0f, 0f, l)
        val s = if (l > 0.5f) d / (2f - max - min) else d / (max + min)
        val h = when (max) {
            r -> ((g - b) / d + (if (g < b) 6f else 0f)) * 60f
            g -> ((b - r) / d + 2f) * 60f
            else -> ((r - g) / d + 4f) * 60f
        }
        return floatArrayOf((h + 360f) % 360f, s.coerceIn(0f, 1f), l.coerceIn(0f, 1f))
    }

    private fun hslToColor(h: Float, s: Float, l: Float, alpha: Float): Color {
        val hue = ((h % 360f) + 360f) % 360f / 360f
        if (s <= 0.0001f) return Color(red = l, green = l, blue = l, alpha = alpha)
        val q = if (l < 0.5f) l * (1f + s) else l + s - l * s
        val p = 2f * l - q
        return Color(
            red = hueToRgb(p, q, hue + 1f / 3f),
            green = hueToRgb(p, q, hue),
            blue = hueToRgb(p, q, hue - 1f / 3f),
            alpha = alpha,
        )
    }

    private fun hueToRgb(p: Float, q: Float, tRaw: Float): Float {
        var t = tRaw
        if (t < 0f) t += 1f
        if (t > 1f) t -= 1f
        return when {
            t < 1f / 6f -> p + (q - p) * 6f * t
            t < 1f / 2f -> q
            t < 2f / 3f -> p + (q - p) * (2f / 3f - t) * 6f
            else -> p
        }.coerceIn(0f, 1f)
    }
}
