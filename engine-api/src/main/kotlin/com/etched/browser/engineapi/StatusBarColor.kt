// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.engineapi

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Exact page-color sources for the status-bar backdrop, highest priority first. */
enum class PageColorSource(val priority: Int) {
    META(3),
    MANIFEST(2),
    SNAPSHOT(1),
}

/**
 * Pure rules for the status-bar-follows-page backdrop: sample acceptance,
 * icon contrast choice, and source priority. All colors are opaque ARGB
 * unless stated otherwise (alpha < 250 is rejected for the backdrop).
 */
object StatusBarColorRules {

    fun isUsablePageColor(argb: Int): Boolean = ((argb ushr 24) and 0xFF) >= 250

    fun shouldReplace(existing: PageColorSource?, incoming: PageColorSource): Boolean =
        existing == null || incoming.priority >= existing.priority

    /**
     * Median color of [samples] (per channel), or null when the samples
     * disagree (image/gradient headers). Acceptance: at least 60% of samples
     * must agree with the median within [AGREE_TOLERANCE] per channel —
     * minority outliers (header text/links) do not reject a uniform top.
     */
    fun medianSample(samples: List<Int>): Int? {
        val usable = samples.filter { isUsablePageColor(it) }
        if (usable.size < 3) return null
        fun channel(shift: Int): Int {
            val values = usable.map { (it shr shift) and 0xFF }.sorted()
            return values[values.size / 2]
        }
        val mr = channel(16)
        val mg = channel(8)
        val mb = channel(0)
        val agreeing = usable.count { px ->
            abs(((px shr 16) and 0xFF) - mr) <= AGREE_TOLERANCE &&
                abs(((px shr 8) and 0xFF) - mg) <= AGREE_TOLERANCE &&
                abs((px and 0xFF) - mb) <= AGREE_TOLERANCE
        }
        if (agreeing * 100 < usable.size * 60) return null
        return (0xFF shl 24) or (mr shl 16) or (mg shl 8) or mb
    }

    const val AGREE_TOLERANCE = 24

    /**
     * True when dark icons (black glyphs) give at least as much WCAG contrast
     * on [argb] as light icons. Crossover at relative luminance ≈ 0.179.
     */
    fun useDarkIcons(argb: Int): Boolean {
        val y = TabThemeSeedRules.relativeLuminance(argb)
        val againstBlack = (y + 0.05) / 0.05
        val againstWhite = 1.05 / (y + 0.05)
        return againstBlack >= againstWhite
    }
}

/** Extended CSS color parsing for theme-color values (hsl + named colors). */
object CssColorNames {
    val NAMED: Map<String, Int> = mapOf(
        "black" to 0xFF000000.toInt(), "white" to 0xFFFFFFFF.toInt(),
        "red" to 0xFFFF0000.toInt(), "green" to 0xFF008000.toInt(),
        "lime" to 0xFF00FF00.toInt(), "blue" to 0xFF0000FF.toInt(),
        "yellow" to 0xFFFFFF00.toInt(), "orange" to 0xFFFFA500.toInt(),
        "purple" to 0xFF800080.toInt(), "pink" to 0xFFFFC0CB.toInt(),
        "brown" to 0xFFA52A2A.toInt(), "gray" to 0xFF808080.toInt(),
        "grey" to 0xFF808080.toInt(), "silver" to 0xFFC0C0C0.toInt(),
        "maroon" to 0xFF800000.toInt(), "olive" to 0xFF808000.toInt(),
        "aqua" to 0xFF00FFFF.toInt(), "cyan" to 0xFF00FFFF.toInt(),
        "teal" to 0xFF008080.toInt(), "navy" to 0xFF000080.toInt(),
        "fuchsia" to 0xFFFF00FF.toInt(), "magenta" to 0xFFFF00FF.toInt(),
        "gold" to 0xFFFFD700.toInt(), "coral" to 0xFFFF7F50.toInt(),
        "crimson" to 0xFFDC143C.toInt(), "indigo" to 0xFF4B0082.toInt(),
        "ivory" to 0xFFFFFFF0.toInt(), "khaki" to 0xFFF0E68C.toInt(),
        "lavender" to 0xFFE6E6FA.toInt(), "salmon" to 0xFFFA8072.toInt(),
        "skyblue" to 0xFF87CEEB.toInt(), "steelblue" to 0xFF4682B4.toInt(),
        "tomato" to 0xFFFF6347.toInt(), "turquoise" to 0xFF40E0D0.toInt(),
        "violet" to 0xFFEE82EE.toInt(), "beige" to 0xFFF5F5DC.toInt(),
        "darkgray" to 0xFFA9A9A9.toInt(), "darkgrey" to 0xFFA9A9A9.toInt(),
        "lightgray" to 0xFFD3D3D3.toInt(), "lightgrey" to 0xFFD3D3D3.toInt(),
        "transparent" to 0x00000000,
    )

    fun parseNamedOrHsl(raw: String): Int? {
        val value = raw.trim().lowercase()
        NAMED[value]?.let { return it }
        val hsl = Regex("""^hsla?\(([^)]*)\)$""").find(value) ?: return null
        val parts = hsl.groupValues[1].split(',', '/').map { it.trim() }
        if (parts.size < 3) return null
        val hue = parts[0].trimEnd('%').toFloatOrNull() ?: return null
        fun pct(part: String): Float? =
            if (part.endsWith('%')) part.dropLast(1).toFloatOrNull()?.div(100f) else null
        val sat = pct(parts[1]) ?: return null
        val light = pct(parts[2]) ?: return null
        val alpha = parts.getOrNull(3)?.let { a ->
            if (a.endsWith('%')) (a.dropLast(1).toFloatOrNull() ?: return null) * 255f / 100f
            else (a.toFloatOrNull() ?: return null) * 255f
        }?.roundToInt()?.coerceIn(0, 255) ?: 255
        return (alpha shl 24) or (hslToRgb(hue, sat.coerceIn(0f, 1f), light.coerceIn(0f, 1f)) and 0x00FFFFFF)
    }

    private fun hslToRgb(h: Float, s: Float, l: Float): Int {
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
        fun ch(v: Float): Int = ((v + m) * 255f).roundToInt().coerceIn(0, 255)
        return (ch(rp) shl 16) or (ch(gp) shl 8) or ch(bp)
    }

    /** Full CSS parse: hex/rgb via [CssColor], then named/hsl here. */
    fun parse(raw: String?): Int? =
        CssColor.parse(raw) ?: raw?.let { parseNamedOrHsl(it) }
}
