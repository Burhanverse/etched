// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.theme

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Generates a full [EtchedRolePalette] from a tab accent seed.
 *
 * Tones are CIE L* targets (Material tonal-palette convention): for each role the
 * HSL lightness is binary-searched until the color's relative luminance matches
 * the tone, so contrast ratios hold for any hue (including yellow/neon seeds
 * where naive HSL lightness fails). Saturation derives from the seed with
 * Material-style clamping; surfaces stay near-neutral with a hint of seed hue.
 * Pure math on ARGB ints — unit-testable, no Android dependencies.
 */
object TabThemePalette {

    fun generate(seedArgb: Int, dark: Boolean): EtchedRolePalette {
        val clampedSeed = com.etched.browser.engineapi.ThemeSeedScorer.normalizeSeedArgb(seedArgb)
        val (h, s, _) = rgbToHsl(clampedSeed)
        // Near-gray seeds (neutral sites) stay near-gray: the 0.30 floor would
        // invent a saturated accent the page never had.
        val satPrimary = if (s < 0.12f) max(s * 1.5f, 0.10f) else s.coerceIn(0.30f, 0.85f)
        val satSecondary = (satPrimary * 0.35f).coerceIn(0.10f, 0.40f)
        val satTertiary = (satPrimary * 0.65f).coerceIn(0.18f, 0.65f)
        val satNeutral = min(satPrimary * 0.10f, 0.10f)

        fun tone(hue: Float, sat: Float, tone: Int): Int = hslAtTone(hue, sat, tone)

        val light = !dark
        return EtchedRolePalette(
            primary = tone(h, satPrimary, if (light) 40 else 80),
            onPrimary = tone(h, satPrimary, if (light) 100 else 20),
            primaryContainer = tone(h, satPrimary, if (light) 90 else 30),
            onPrimaryContainer = tone(h, satPrimary, if (light) 10 else 90),
            secondary = tone(h, satSecondary, if (light) 40 else 80),
            onSecondary = tone(h, satSecondary, if (light) 100 else 20),
            secondaryContainer = tone(h, satSecondary, if (light) 90 else 30),
            onSecondaryContainer = tone(h, satSecondary, if (light) 10 else 90),
            tertiary = tone(h + 60f, satTertiary, if (light) 40 else 80),
            onTertiary = tone(h + 60f, satTertiary, if (light) 100 else 20),
            tertiaryContainer = tone(h + 60f, satTertiary, if (light) 90 else 30),
            onTertiaryContainer = tone(h + 60f, satTertiary, if (light) 10 else 90),
            surface = tone(h, satNeutral, if (light) 98 else 6),
            surfaceContainer = tone(h, satNeutral, if (light) 94 else 12),
            surfaceContainerHigh = tone(h, satNeutral, if (light) 92 else 17),
            surfaceContainerHighest = tone(h, satNeutral, if (light) 90 else 22),
            onSurface = tone(h, satNeutral, if (light) 10 else 90),
            onSurfaceVariant = tone(h, satNeutral, if (light) 30 else 80),
            outline = tone(h, satNeutral, if (light) 50 else 60),
            outlineVariant = tone(h, satNeutral, if (light) 80 else 30),
            scrim = tone(h, satNeutral, 0),
            error = (if (light) BaselineErrorLight else BaselineErrorDark)[0],
            onError = (if (light) BaselineErrorLight else BaselineErrorDark)[1],
            errorContainer = (if (light) BaselineErrorLight else BaselineErrorDark)[2],
            onErrorContainer = (if (light) BaselineErrorLight else BaselineErrorDark)[3],
            isDark = dark,
        )
    }

    /** Per-role ARGB crossfade used for tab-switch color transitions. */
    fun lerp(a: EtchedRolePalette, b: EtchedRolePalette, fraction: Float): EtchedRolePalette {
        val f = fraction.coerceIn(0f, 1f)
        fun c(x: Int, y: Int): Int {
            fun ch(shift: Int): Int {
                val xv = (x ushr shift) and 0xFF
                val yv = (y ushr shift) and 0xFF
                return (xv + (yv - xv) * f).toInt().coerceIn(0, 255)
            }
            return (ch(24) shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
        }
        return EtchedRolePalette(
            primary = c(a.primary, b.primary),
            onPrimary = c(a.onPrimary, b.onPrimary),
            primaryContainer = c(a.primaryContainer, b.primaryContainer),
            onPrimaryContainer = c(a.onPrimaryContainer, b.onPrimaryContainer),
            secondary = c(a.secondary, b.secondary),
            onSecondary = c(a.onSecondary, b.onSecondary),
            secondaryContainer = c(a.secondaryContainer, b.secondaryContainer),
            onSecondaryContainer = c(a.onSecondaryContainer, b.onSecondaryContainer),
            tertiary = c(a.tertiary, b.tertiary),
            onTertiary = c(a.onTertiary, b.onTertiary),
            tertiaryContainer = c(a.tertiaryContainer, b.tertiaryContainer),
            onTertiaryContainer = c(a.onTertiaryContainer, b.onTertiaryContainer),
            surface = c(a.surface, b.surface),
            surfaceContainer = c(a.surfaceContainer, b.surfaceContainer),
            surfaceContainerHigh = c(a.surfaceContainerHigh, b.surfaceContainerHigh),
            surfaceContainerHighest = c(a.surfaceContainerHighest, b.surfaceContainerHighest),
            onSurface = c(a.onSurface, b.onSurface),
            onSurfaceVariant = c(a.onSurfaceVariant, b.onSurfaceVariant),
            outline = c(a.outline, b.outline),
            outlineVariant = c(a.outlineVariant, b.outlineVariant),
            scrim = c(a.scrim, b.scrim),
            error = c(a.error, b.error),
            onError = c(a.onError, b.onError),
            errorContainer = c(a.errorContainer, b.errorContainer),
            onErrorContainer = c(a.onErrorContainer, b.onErrorContainer),
            isDark = if (f < 0.5f) a.isDark else b.isDark,
        )
    }

    internal fun rgbToHsl(argb: Int): Triple<Float, Float, Float> {
        val r = ((argb shr 16) and 0xFF) / 255f
        val g = ((argb shr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f
        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        val l = (maxC + minC) / 2f
        if (maxC == minC) return Triple(0f, 0f, l)
        val d = maxC - minC
        val s = if (l > 0.5f) d / (2f - maxC - minC) else d / (maxC + minC)
        val h = when (maxC) {
            r -> ((g - b) / d + if (g < b) 6f else 0f)
            g -> (b - r) / d + 2f
            else -> (r - g) / d + 4f
        } * 60f
        return Triple(h, s, l)
    }

    internal fun hslToRgb(h: Float, s: Float, l: Float): Int {
        val hue = ((h % 360f) + 360f) % 360f
        val c = (1f - abs(2f * l - 1f)) * s
        val x = c * (1f - abs((hue / 60f) % 2f - 1f))
        val m = l - c / 2f
        val (rp, gp, bp) = when {
            hue < 60f -> Triple(c, x, 0f)
            hue < 120f -> Triple(x, c, 0f)
            hue < 180f -> Triple(0f, c, x)
            hue < 240f -> Triple(0f, x, c)
            hue < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        fun ch(v: Float): Int = ((v + m) * 255f).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (ch(rp) shl 16) or (ch(gp) shl 8) or ch(bp)
    }

    /** CIE L* (0..100) → relative luminance Y. */
    private fun toneToY(tone: Int): Double =
        if (tone > 8) ((tone + 16.0) / 116.0).pow(3.0) else tone / 903.3

    /** Finds the HSL lightness whose color luminance matches the target tone. */
    internal fun hslAtTone(hue: Float, sat: Float, tone: Int): Int {
        if (tone <= 0) return android.graphics.Color.BLACK
        if (tone >= 100) return android.graphics.Color.WHITE
        val targetY = toneToY(tone)
        var lo = 0f
        var hi = 1f
        var best = hslToRgb(hue, sat, 0.5f)
        var bestDiff = Double.MAX_VALUE
        repeat(28) {
            val mid = (lo + hi) / 2f
            val candidate = hslToRgb(hue, sat, mid)
            val y = com.etched.browser.engineapi.TabThemeSeedRules.relativeLuminance(candidate)
            val diff = abs(y - targetY)
            if (diff < bestDiff) {
                bestDiff = diff
                best = candidate
            }
            if (y < targetY) lo = mid else hi = mid
        }
        return best
    }
}
