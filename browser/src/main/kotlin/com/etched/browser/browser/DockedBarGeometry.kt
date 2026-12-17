// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

/**
 * Pure geometry for the floating-to-docked bottom bar morph.
 *
 * Vertical rhythm (docked): top padding + control row + bottom padding +
 * the system navigation/gesture inset counted exactly once (the dock owns
 * inset handling; its glass extends behind the system bar area).
 *
 * The total reserved region stays identical in both presentations
 * (62dp + inset), so the existing dynamic-toolbar reservation/clipping
 * contract never changes during the morph: the page footer does not move.
 * In floating mode the same total is transparent space below the pill.
 */
object DockedBarGeometry {

    /** Control height shared by both presentations (48dp touch targets). */
    const val CONTENT_HEIGHT_DP = 48f

    /** Dock top padding above the control row. */
    const val TOP_PADDING_DP = 8f

    /** Dock bottom padding between the control row and the system inset. */
    const val BOTTOM_PADDING_DP = 6f

    /** Side margin in both modes (the pill's inner margin, kept when docked). */
    const val SIDE_MARGIN_DP = 12f

    /** Pill corner radius (half the control height) in the floating mode. */
    const val PILL_CORNER_DP = 24f

    /** Dock top corner radius: small, because the dock is full-width. */
    const val TOP_CORNER_DP = 14f

    /** Dock tint alpha: stronger than the pill clamp (0.78) for separation. */
    const val DOCK_TINT_ALPHA = 0.88f

    /** Element tint alpha ceiling (the pill glass clamp), one step above the dock. */
    const val ELEMENT_TINT_ALPHA = 0.78f

    /** Morph duration in ms (spec: ~250-300 ms). */
    const val MORPH_DURATION_MS = 280

    /** Total reserved region height; identical floating and docked. */
    fun totalRegionDp(navigationInsetDp: Float): Float =
        CONTENT_HEIGHT_DP + TOP_PADDING_DP + BOTTOM_PADDING_DP + navigationInsetDp.coerceAtLeast(0f)

    /** Glass bar height at morph fraction [fraction] (0 floating, 1 docked). */
    fun glassHeightDp(fraction: Float, navigationInsetDp: Float): Float {
        val f = fraction.coerceIn(0f, 1f)
        val inset = navigationInsetDp.coerceAtLeast(0f)
        return CONTENT_HEIGHT_DP + (TOP_PADDING_DP + BOTTOM_PADDING_DP + inset) * f
    }

    /** Transparent spacer below the glass (floating margin + inset area). */
    fun externalBottomSpacerDp(fraction: Float, navigationInsetDp: Float): Float {
        val f = fraction.coerceIn(0f, 1f)
        val inset = navigationInsetDp.coerceAtLeast(0f)
        return (TOP_PADDING_DP + BOTTOM_PADDING_DP + inset) * (1f - f)
    }

    /** Top padding inside the glass bar at [fraction]. */
    fun topPaddingDp(fraction: Float): Float =
        TOP_PADDING_DP * fraction.coerceIn(0f, 1f)

    /** Bottom padding inside the glass bar (above the inset) at [fraction]. */
    fun bottomPaddingDp(fraction: Float): Float =
        BOTTOM_PADDING_DP * fraction.coerceIn(0f, 1f)

    /** Side margin: the pill's inner margin in both modes. */
    fun sideMarginDp(fraction: Float): Float = SIDE_MARGIN_DP

    /** Dock top corner radius at [fraction]: pill radius morphing to dock radius. */
    fun topCornerDp(fraction: Float): Float {
        val f = fraction.coerceIn(0f, 1f)
        return PILL_CORNER_DP + (TOP_CORNER_DP - PILL_CORNER_DP) * f
    }

    /** Bottom corner radius: pill-like (half content height) to square. */
    fun bottomCornerDp(fraction: Float): Float =
        PILL_CORNER_DP * (1f - fraction.coerceIn(0f, 1f))

    /** Soft shadow vertical offset: downward when floating, upward when docked. */
    fun shadowYOffsetDp(fraction: Float): Float =
        3f * (1f - 2f * fraction.coerceIn(0f, 1f))

    /**
     * Per-element glass stays fully visible in both modes: the elements
     * keep their own containers (tint + soft shadow) while the dock glass
     * crossfades in one elevation step below them. No pop-in/out.
     */
    fun circleGlassAlpha(fraction: Float): Float = 1f

    /** Fraction of the single docked bar glass visible. */
    fun barGlassAlpha(fraction: Float): Float = fraction.coerceIn(0f, 1f)
}
