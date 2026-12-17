// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

/**
 * Pure geometry for the floating-to-docked bottom bar morph.
 *
 * The total reserved region stays identical in both presentations
 * (content height + floating bottom margin + system bar inset), so the
 * existing dynamic-toolbar reservation/clipping contract never changes
 * during the morph: the page footer does not move, and the bar's own
 * layout only crossfades glass while margins/corner animate.
 */
object DockedBarGeometry {

    /** Control height shared by both presentations (48dp touch targets). */
    const val CONTENT_HEIGHT_DP = 48f

    /** Floating pill bottom margin; becomes the docked bar's top padding. */
    const val BOTTOM_MARGIN_DP = 10f

    /** Floating pill side margin; animates to 0 when docked (edge-to-edge). */
    const val SIDE_MARGIN_DP = 12f

    /** Named top corner radius of the docked bar (bottom corners are square). */
    const val TOP_CORNER_DP = 24f

    /** Morph duration in ms (spec: ~250-300 ms). */
    const val MORPH_DURATION_MS = 280

    /** Total reserved region height; identical floating and docked. */
    fun totalRegionDp(navigationInsetDp: Float): Float =
        CONTENT_HEIGHT_DP + BOTTOM_MARGIN_DP + navigationInsetDp.coerceAtLeast(0f)

    /** Glass bar height at morph fraction [fraction] (0 floating, 1 docked). */
    fun glassHeightDp(fraction: Float, navigationInsetDp: Float): Float {
        val f = fraction.coerceIn(0f, 1f)
        return CONTENT_HEIGHT_DP + (BOTTOM_MARGIN_DP + navigationInsetDp.coerceAtLeast(0f)) * f
    }

    /** Transparent spacer below the glass (floating margin + inset area). */
    fun externalBottomSpacerDp(fraction: Float, navigationInsetDp: Float): Float {
        val f = fraction.coerceIn(0f, 1f)
        return (BOTTOM_MARGIN_DP + navigationInsetDp.coerceAtLeast(0f)) * (1f - f)
    }

    /** Top padding inside the glass bar (the floating bottom margin, moved up). */
    fun topPaddingDp(fraction: Float): Float =
        BOTTOM_MARGIN_DP * fraction.coerceIn(0f, 1f)

    /** Side margin at [fraction]; 12dp floating, 0 edge-to-edge docked. */
    fun sideMarginDp(fraction: Float): Float =
        SIDE_MARGIN_DP * (1f - fraction.coerceIn(0f, 1f))

    /** Bottom corner radius: pill-like (half content height) to square. */
    fun bottomCornerDp(fraction: Float): Float =
        TOP_CORNER_DP * (1f - fraction.coerceIn(0f, 1f))

    /** Soft shadow vertical offset: downward when floating, upward when docked. */
    fun shadowYOffsetDp(fraction: Float): Float =
        3f * (1f - 2f * fraction.coerceIn(0f, 1f))

    /** Fraction of the per-control circle glass still visible. */
    fun circleGlassAlpha(fraction: Float): Float =
        1f - fraction.coerceIn(0f, 1f)

    /** Fraction of the single docked bar glass visible. */
    fun barGlassAlpha(fraction: Float): Float = fraction.coerceIn(0f, 1f)
}
