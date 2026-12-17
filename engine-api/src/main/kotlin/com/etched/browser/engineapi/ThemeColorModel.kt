// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.engineapi

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** Extracted DOM theme signals reported by the built-in etched-theme extension. */
data class DomThemeReport(
    val url: String,
    val metaThemeColor: Int?,
    val hasMetaThemeTag: Boolean,
    val headerBgColor: Int?,
    val rootBgColor: Int?,
    val chromaticHeaderColor: Int? = null,
    val prefersDark: Boolean = false,
    val reason: String = "probe",
)

/** Perceptual HCT (Hue, Chroma, Tone) coordinates derived from sRGB ARGB. */
data class HctColor(
    val hue: Float,
    val chroma: Float,
    val tone: Float,
)

/** Pure CIE Lab + simplified CAM16/HCT perceptual color math (zero dependencies). */
object ColorPerception {

    private fun srgbToLinear(channel8: Int): Double {
        val v = channel8 / 255.0
        return if (v <= 0.04045) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
    }

    /** CIE L*a*b* (D65) for perceptual distance and seam detection. */
    fun toLab(argb: Int): Triple<Double, Double, Double> {
        val r = srgbToLinear((argb shr 16) and 0xFF)
        val g = srgbToLinear((argb shr 8) and 0xFF)
        val b = srgbToLinear(argb and 0xFF)

        val x = (0.4124564 * r + 0.3575761 * g + 0.1804375 * b) / 0.95047
        val y = (0.2126729 * r + 0.7151522 * g + 0.0721750 * b) / 1.00000
        val z = (0.0193339 * r + 0.1191920 * g + 0.9503041 * b) / 1.08883

        fun f(t: Double): Double = if (t > 0.008856) cbrt(t) else 7.787 * t + 16.0 / 116.0
        val fx = f(x)
        val fy = f(y)
        val fz = f(z)

        val l = 116.0 * fy - 16.0
        val a = 500.0 * (fx - fy)
        val bb = 200.0 * (fy - fz)
        return Triple(l, a, bb)
    }

    /** CIE76 ΔE between two opaque ARGB colors. */
    fun deltaE(aArgb: Int, bArgb: Int): Double {
        val (l1, a1, b1) = toLab(aArgb)
        val (l2, a2, b2) = toLab(bArgb)
        val dl = l1 - l2
        val da = a1 - a2
        val db = b1 - b2
        return sqrt(dl * dl + da * da + db * db)
    }

    /**
     * Perceptual HCT coordinates:
     * - Tone = CIE L* (0..100)
     * - Hue & Chroma from CIE L*a*b* cylindrical coordinates scaled cleanly into
     *   Material HCT-like chroma (0..~120) so achromatic neutrals have chroma ≈ 0.
     */
    fun toHct(argb: Int): HctColor {
        val (l, a, b) = toLab(argb)
        val chroma = hypot(a, b).toFloat()
        val rawHue = Math.toDegrees(atan2(b, a)).toFloat()
        val hue = ((rawHue % 360f) + 360f) % 360f
        return HctColor(
            hue = hue,
            chroma = chroma,
            tone = l.toFloat().coerceIn(0f, 100f),
        )
    }

    fun hctDistance(aArgb: Int, bArgb: Int): Double {
        val a = toHct(aArgb)
        val b = toHct(bArgb)
        val rawHueDiff = abs(a.hue - b.hue)
        val hueDiff = min(rawHueDiff, 360f - rawHueDiff)
        val hueWeight = min(a.chroma, b.chroma) / 30f
        val weightedHue = (hueDiff / 180f) * 35f * hueWeight.coerceIn(0.2f, 1.5f)
        return sqrt(
            weightedHue * weightedHue +
                (a.chroma - b.chroma).toDouble().pow(2.0) +
                ((a.tone - b.tone) * 0.8).toDouble().pow(2.0),
        )
    }
}

/** Accent seed candidate from a specific source with optional dominance share [weight]. */
data class SeedCandidate(
    val argb: Int,
    val source: TabThemeSource,
    val weight: Double = 1.0,
)

/**
 * Material HCT-based seed scoring and hysteresis rules for "Match active tab colors".
 * Picks brand-like chromatic colors and rejects washed-out whites, blacks, and grays.
 */
object ThemeSeedScorer {

    const val MIN_USABLE_CHROMA = 16.0f
    const val MIN_USABLE_TONE = 8.0f
    const val MAX_USABLE_TONE = 94.0f
    const val HYSTERESIS_DISTANCE = 12.0

    fun isBrandLikeSeed(argb: Int): Boolean {
        if (!StatusBarColorRules.isUsablePageColor(argb)) return false
        if (!TabThemeSeedRules.isUsableSeed(argb)) return false
        val hct = ColorPerception.toHct(argb)
        return hct.chroma >= MIN_USABLE_CHROMA &&
            hct.tone in MIN_USABLE_TONE..MAX_USABLE_TONE
    }

    /**
     * Trust level of a seed source. Identity colors (explicit meta/manifest
     * theme-color) outrank page chrome (header/top-strip/root background),
     * which outranks the favicon (low trust). A candidate from a lower
     * level never beats a valid higher-level one, saturated or not.
     */
    fun trustLevel(source: TabThemeSource): Int = when (source) {
        TabThemeSource.META, TabThemeSource.MANIFEST -> 2
        TabThemeSource.CHROME -> 1
        TabThemeSource.FAVICON -> 0
    }

    /** Minimum confidence to accept a raw brand color as the accent seed. */
    const val MIN_ACCEPT_CONFIDENCE = 0.55f

    fun confidenceFor(source: TabThemeSource): Float = when (source) {
        TabThemeSource.META -> 0.95f
        TabThemeSource.MANIFEST -> 0.90f
        TabThemeSource.CHROME -> 0.80f
        TabThemeSource.FAVICON -> 0.50f
    }

    /**
     * Score within a trust level: area share (candidate weight) and source
     * position dominate; chroma is only a tiebreaker. This keeps a small
     * saturated badge/graph/button color from out-scoring the page's own
     * large, stable chrome color.
     */
    fun scoreCandidate(candidate: SeedCandidate): Double {
        if (!isBrandLikeSeed(candidate.argb)) return Double.NEGATIVE_INFINITY
        val hct = ColorPerception.toHct(candidate.argb)
        // Target vibrant-but-legible brand chroma ~48 (Material Score pattern).
        val targetChroma = 48.0
        val chromaScore = if (hct.chroma < targetChroma) {
            (hct.chroma / targetChroma) * 55.0
        } else {
            55.0 - min(20.0, (hct.chroma - targetChroma) * 0.25)
        }
        val positionBoost = when (candidate.source) {
            TabThemeSource.META -> 38.0
            TabThemeSource.MANIFEST -> 30.0
            TabThemeSource.CHROME -> 24.0
            TabThemeSource.FAVICON -> 8.0
        }
        val tonePenalty = if (hct.tone < 16f || hct.tone > 86f) 10.0 else 0.0
        val areaShare = candidate.weight.coerceIn(0.0, 1.0)
        return positionBoost + areaShare * 20.0 + chromaScore * 0.15 - tonePenalty
    }

    fun pickBestSeed(candidates: List<SeedCandidate>): SeedCandidate? =
        candidates
            .filter { isBrandLikeSeed(it.argb) }
            .maxWithOrNull(
                compareBy<SeedCandidate> { trustLevel(it.source) }
                    .thenBy { scoreCandidate(it) },
            )

    /**
     * Hysteresis gate: avoids palette flicker while a page loads or when a
     * refined favicon/top-strip sample produces a virtually identical hue.
     */
    fun shouldSwitchSeed(
        currentArgb: Int?,
        currentSource: TabThemeSource?,
        incomingArgb: Int,
        incomingSource: TabThemeSource,
        isLoading: Boolean,
    ): Boolean {
        if (!isBrandLikeSeed(incomingArgb)) return false
        if (currentArgb == null || currentSource == null) return true
        if (incomingSource.priority > currentSource.priority) return true
        if (incomingSource.priority < currentSource.priority) return false
        val dist = ColorPerception.hctDistance(currentArgb, incomingArgb)
        return if (isLoading) dist >= HYSTERESIS_DISTANCE else dist >= 4.0
    }

    /**
     * Derives a low-chroma tinted seed from any usable page color so neutral
     * sites (dark grays, near-blacks) still get a palette tinted by their own
     * hue instead of falling back to the system accent. Achromatic sources
     * have no hue to keep and yield a muted blue-gray seed. Returns null only
     * when the source is not an opaque usable page color at all.
     */
    fun tintedSeedFromPageColor(argb: Int): Int? {
        if (!StatusBarColorRules.isUsablePageColor(argb)) return null
        val (hue, saturation) = rgbToHsl(argb)
        return if (saturation < 0.04f) {
            hslToRgb(222f, 0.10f, 0.55f)
        } else {
            hslToRgb(hue, saturation.coerceIn(0.28f, 0.45f), 0.55f)
        }
    }

    /**
     * Neutral-tinted seed for pages whose identity/chrome colors are
     * present but not brand-like (near-black GitHub dark, white pages):
     * keeps the chrome hue at capped chroma instead of promoting any
     * saturated content color. Falls back to a muted blue-gray hue when
     * the chrome color itself is achromatic. Null only for non-opaque
     * input (no usable color information at all).
     */
    fun neutralTintSeedFromChrome(argb: Int): Int? {
        if (((argb ushr 24) and 0xFF) < 128) return null
        tintedSeedFromPageColor(argb)?.let { return it }
        val (hue, saturation) = rgbToHsl(argb)
        val useHue = if (saturation < 0.02f) 222f else hue
        return hslToRgb(useHue, saturation.coerceIn(0.06f, 0.18f), 0.55f)
    }

    internal fun rgbToHsl(argb: Int): Pair<Float, Float> {
        val r = ((argb shr 16) and 0xFF) / 255f
        val g = ((argb shr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f
        val maxC = maxOf(r, g, b)
        val minC = minOf(r, g, b)
        val lightness = (maxC + minC) / 2f
        if (maxC == minC) return 0f to 0f
        val d = maxC - minC
        val saturation = if (lightness > 0.5f) d / (2f - maxC - minC) else d / (maxC + minC)
        val hue = when (maxC) {
            r -> ((g - b) / d + if (g < b) 6f else 0f)
            g -> (b - r) / d + 2f
            else -> (r - g) / d + 4f
        } * 60f
        return hue to saturation
    }

    internal fun hslToRgb(hue: Float, saturation: Float, lightness: Float): Int {
        val h = ((hue % 360f) + 360f) % 360f
        val c = (1f - abs(2f * lightness - 1f)) * saturation
        val x = c * (1f - abs((h / 60f) % 2f - 1f))
        val m = lightness - c / 2f
        val (rp, gp, bp) = when {
            h < 60f -> Triple(c, x, 0f)
            h < 120f -> Triple(x, c, 0f)
            h < 180f -> Triple(0f, c, x)
            h < 240f -> Triple(0f, x, c)
            h < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        fun ch(v: Float): Int = ((v + m) * 255f).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (ch(rp) shl 16) or (ch(gp) shl 8) or ch(bp)
    }

    /** Clamps any accepted seed into a safe saturation/tone envelope for role palettes. */
    fun normalizeSeedArgb(argb: Int): Int {
        val hct = ColorPerception.toHct(argb)
        if (hct.chroma <= 84f && hct.tone in 18f..82f) return (0xFF shl 24) or (argb and 0x00FFFFFF)
        val r = (argb shr 16) and 0xFF
        val g = (argb shr 8) and 0xFF
        val b = argb and 0xFF
        // Pull extreme brightness slightly inward while preserving hue angle.
        val avg = (r + g + b) / 3f
        val scaleChroma = if (hct.chroma > 84f) 84f / hct.chroma else 1f
        val nr = (avg + (r - avg) * scaleChroma).roundToInt().coerceIn(20, 235)
        val ng = (avg + (g - avg) * scaleChroma).roundToInt().coerceIn(20, 235)
        val nb = (avg + (b - avg) * scaleChroma).roundToInt().coerceIn(20, 235)
        return (0xFF shl 24) or (nr shl 16) or (ng shl 8) or nb
    }
}

/** Smart status bar color choice with seam-avoidance and loading flash filtering. */
object StatusBarColorDecision {

    /**
     * Minimum CIE76 ΔE for a consistent rendered header strip to override
     * explicit theme-color. Kept low: dark pairs like GitHub's
     * meta #1f2328 vs rendered header #010409 differ by ΔE ~12.6 yet show a
     * plainly visible seam, while sub-threshold differences are invisible.
     */
    const val SEAM_OVERRIDE_DELTA_E = 8.0

    data class Inputs(
        val metaThemeColor: Int? = null,
        val manifestThemeColor: Int? = null,
        val renderedTopStrip: Int? = null,
        val renderedTopStripStableCount: Int = 0,
        val domHeaderBg: Int? = null,
        val domRootBg: Int? = null,
        val hostCachedColor: Int? = null,
        val isLoading: Boolean = false,
        val isInternalOrSpecialPage: Boolean = false,
    )

    data class Output(
        val colorArgb: Int?,
        val sourceLabel: String,
        val confidence: Float,
        val reason: String,
    )

    /** True for near-white or near-black colors that often appear as blank first-paint frames. */
    fun isTransientFlashColor(argb: Int): Boolean {
        val r = (argb shr 16) and 0xFF
        val g = (argb shr 8) and 0xFF
        val b = argb and 0xFF
        val isNearWhite = r >= 246 && g >= 246 && b >= 246
        val isNearBlack = r <= 10 && g <= 10 && b <= 10
        return isNearWhite || isNearBlack
    }

    fun resolve(inputs: Inputs): Output {
        if (inputs.isInternalOrSpecialPage) {
            return Output(null, "DEFAULT_INTERNAL", 1.0f, "internal/special page uses app surface")
        }

        val explicitMeta = inputs.metaThemeColor?.takeIf { StatusBarColorRules.isUsablePageColor(it) }
        val explicitManifest = inputs.manifestThemeColor?.takeIf { StatusBarColorRules.isUsablePageColor(it) }
        val explicit = explicitMeta ?: explicitManifest
        val explicitLabel = if (explicitMeta != null) "META" else "MANIFEST"

        val strip = inputs.renderedTopStrip?.takeIf { StatusBarColorRules.isUsablePageColor(it) }
        val stripTrusted = strip != null && (
            inputs.renderedTopStripStableCount >= 2 ||
                (!inputs.isLoading && !isTransientFlashColor(strip))
            )

        if (explicit != null) {
            if (stripTrusted && strip != null) {
                val delta = ColorPerception.deltaE(explicit, strip)
                if (delta >= SEAM_OVERRIDE_DELTA_E) {
                    return Output(
                        colorArgb = strip,
                        sourceLabel = "TOP_STRIP_SEAM_OVERRIDE",
                        confidence = 0.92f,
                        reason = "solid top strip deltaE=${delta.roundToInt()} overrides $explicitLabel to avoid seam",
                    )
                }
            }
            return Output(
                colorArgb = explicit,
                sourceLabel = explicitLabel,
                confidence = 0.95f,
                reason = "explicit $explicitLabel matches top edge or strip is non-solid",
            )
        }

        val domHeader = inputs.domHeaderBg?.takeIf { StatusBarColorRules.isUsablePageColor(it) }
        if (stripTrusted && strip != null) {
            return Output(
                colorArgb = strip,
                sourceLabel = "TOP_STRIP",
                confidence = 0.88f,
                reason = "consistent rendered top strip",
            )
        }

        if (domHeader != null) {
            return Output(
                colorArgb = domHeader,
                sourceLabel = "DOM_HEADER_BG",
                confidence = 0.80f,
                reason = "computed DOM header background",
            )
        }

        val domRoot = inputs.domRootBg?.takeIf { StatusBarColorRules.isUsablePageColor(it) }
        if (domRoot != null) {
            return Output(
                colorArgb = domRoot,
                sourceLabel = "DOM_ROOT_BG",
                confidence = 0.70f,
                reason = "computed DOM root/body background",
            )
        }

        val cached = inputs.hostCachedColor?.takeIf { StatusBarColorRules.isUsablePageColor(it) }
        if (cached != null) {
            return Output(
                colorArgb = cached,
                sourceLabel = "HOST_CACHE",
                confidence = 0.55f,
                reason = "cached host color while loading",
            )
        }

        return Output(null, "NONE", 0f, "no usable candidate yet")
    }
}
