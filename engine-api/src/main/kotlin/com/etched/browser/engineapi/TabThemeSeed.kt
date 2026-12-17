// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.engineapi

/** Where a tab's accent seed came from, highest priority first. */
enum class TabThemeSource(val priority: Int) {
    META(4),
    MANIFEST(3),
    CHROME(2),
    FAVICON(1),
}

/** Parses CSS colors used by meta theme-color / manifest theme_color values. */
object CssColor {
    fun parse(raw: String?): Int? {
        val value = raw?.trim()?.lowercase() ?: return null
        if (value.isEmpty()) return null
        if (value.startsWith("#")) {
            val hex = value.substring(1)
            return when (hex.length) {
                3 -> {
                    val r = hex[0].digitToIntOrNull(16) ?: return null
                    val g = hex[1].digitToIntOrNull(16) ?: return null
                    val b = hex[2].digitToIntOrNull(16) ?: return null
                    argb(255, r * 17, g * 17, b * 17)
                }
                6 -> {
                    val rgb = hex.toIntOrNull(16) ?: return null
                    argb(255, (rgb shr 16) and 0xFF, (rgb shr 8) and 0xFF, rgb and 0xFF)
                }
                8 -> {
                    val argbHex = hex.toLongOrNull(16) ?: return null
                    ((argbHex shr 24) and 0xFF).toInt() shl 24 or
                        (((argbHex shr 16) and 0xFF).toInt() shl 16) or
                        (((argbHex shr 8) and 0xFF).toInt() shl 8) or
                        (argbHex and 0xFF).toInt()
                }
                else -> null
            }
        }
        val rgbMatch = Regex("""^rgba?\(([^)]*)\)$""").find(value) ?: return null
        val parts = rgbMatch.groupValues[1].split(',', '/').map { it.trim() }
        if (parts.size < 3) return null
        fun channel(part: String): Int? {
            if (part.endsWith('%')) {
                val pct = part.dropLast(1).toFloatOrNull() ?: return null
                return (pct * 255f / 100f).toInt().coerceIn(0, 255)
            }
            return part.toFloatOrNull()?.toInt()?.coerceIn(0, 255)
        }
        val r = channel(parts[0]) ?: return null
        val g = channel(parts[1]) ?: return null
        val b = channel(parts[2]) ?: return null
        val a = parts.getOrNull(3)?.let { alpha ->
            if (alpha.endsWith('%')) {
                (alpha.dropLast(1).toFloatOrNull() ?: return null) * 255f / 100f
            } else {
                (alpha.toFloatOrNull() ?: return null) * 255f
            }
        }?.let { kotlin.math.round(it).toInt() }?.coerceIn(0, 255) ?: 255
        return argb(a, r, g, b)
    }

    private fun argb(a: Int, r: Int, g: Int, b: Int): Int =
        (a shl 24) or (r shl 16) or (g shl 8) or b
}

/**
 * Seed usability + replacement rules for tab theming. Pure and unit-testable;
 * palette generation itself lives in core-ui (it produces EtchedRolePalette).
 */
object TabThemeSeedRules {

    /** WCAG relative luminance of an opaque ARGB color. */
    fun relativeLuminance(argb: Int): Double {
        fun lin(c: Int): Double {
            val s = c / 255.0
            return if (s <= 0.04045) s / 12.92 else Math.pow((s + 0.055) / 1.055, 2.4)
        }
        val r = lin((argb shr 16) and 0xFF)
        val g = lin((argb shr 8) and 0xFF)
        val b = lin(argb and 0xFF)
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    /**
     * Rejects near-white, near-black, and near-gray seeds: generating a palette
     * from them would produce a washed-out or invisible accent.
     */
    fun isUsableSeed(argb: Int): Boolean {
        val y = relativeLuminance(argb)
        if (y > 0.92 || y < 0.02) return false
        val r = (argb shr 16) and 0xFF
        val g = (argb shr 8) and 0xFF
        val b = argb and 0xFF
        val spread = maxOf(r, g, b) - minOf(r, g, b)
        return spread >= 24
    }

    /** A lower-priority source never overwrites a higher-priority seed. */
    fun shouldReplace(existing: TabThemeSource?, incoming: TabThemeSource): Boolean =
        existing == null || incoming.priority >= existing.priority
}
