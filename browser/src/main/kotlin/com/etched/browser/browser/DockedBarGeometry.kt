// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

/**
 * Pure geometry for the floating-to-docked bottom bar morph.
 *
 * PARITY INVARIANT: there is one shared row (same component tree, sizes,
 * margins and gaps in both modes). The mode changes ONLY the container
 * surface behind the row. The row's bottom offset from the screen bottom
 * is [BOTTOM_MARGIN_DP] + system inset in both modes and never moves
 * during the morph; the dock surface is built around the stationary row:
 * dock top = row top − [TOP_PADDING_DP], dock bottom = screen bottom
 * (glass extends behind the system bar area, inset owned once by here).
 *
 * Total measured height grows 58dp+inset → 66dp+inset upward as the
 * surface expands; the Shell's measured-height reservation follows, so
 * floating keeps its original viewport inset and the docked inset equals
 * the dock height exactly.
 */
object DockedBarGeometry {

    /** Control height shared by both presentations (48dp touch targets). */
    const val CONTENT_HEIGHT_DP = 48f

    /**
     * The floating pill's bottom margin: single source for the row's
     * bottom offset in BOTH modes (row bottom = this + system inset).
     */
    const val BOTTOM_MARGIN_DP = 10f

    /** Dock top padding: dock top edge sits this far above the row top. */
    const val TOP_PADDING_DP = 8f

    /** Side margin in both modes (the pill's inner margin, kept when docked). */
    const val SIDE_MARGIN_DP = 12f

    /** Pill corner radius (half the control height) in the floating mode. */
    const val PILL_CORNER_DP = 24f

    /** Dock tint alpha: stronger than the pill clamp (0.78) for separation. */
    const val DOCK_TINT_ALPHA = 0.88f

    /** Element tint alpha ceiling (the pill glass clamp), one step above the dock. */
    const val ELEMENT_TINT_ALPHA = 0.78f

    /** Morph duration in ms (spec: ~250-300 ms). */
    const val MORPH_DURATION_MS = 280

    /**
     * Row bottom offset from the physical screen bottom. Identical in
     * both modes at every morph fraction — the row never moves.
     */
    fun rowBottomOffsetDp(navigationInsetDp: Float): Float =
        BOTTOM_MARGIN_DP + navigationInsetDp.coerceAtLeast(0f)

    /** Total measured bar height at [fraction] (floating 58+inset → docked 66+inset). */
    fun totalRegionDp(fraction: Float, navigationInsetDp: Float): Float {
        val f = fraction.coerceIn(0f, 1f)
        val inset = navigationInsetDp.coerceAtLeast(0f)
        return CONTENT_HEIGHT_DP + BOTTOM_MARGIN_DP + inset + TOP_PADDING_DP * f
    }

    /** Glass dock height at [fraction]: 0-height contribution grows from the row. */
    fun glassHeightDp(fraction: Float, navigationInsetDp: Float): Float {
        val f = fraction.coerceIn(0f, 1f)
        val inset = navigationInsetDp.coerceAtLeast(0f)
        return CONTENT_HEIGHT_DP + (TOP_PADDING_DP + BOTTOM_MARGIN_DP + inset) * f
    }

    /** Transparent spacer below the dock glass at [fraction]. */
    fun externalBottomSpacerDp(fraction: Float, navigationInsetDp: Float): Float {
        val f = fraction.coerceIn(0f, 1f)
        val inset = navigationInsetDp.coerceAtLeast(0f)
        return (BOTTOM_MARGIN_DP + inset) * (1f - f)
    }

    /** Top padding inside the glass (above the stationary row) at [fraction]. */
    fun topPaddingDp(fraction: Float): Float =
        TOP_PADDING_DP * fraction.coerceIn(0f, 1f)

    /**
     * Inside-glass portion of the floating bottom margin at [fraction].
     * The remainder stays in the external spacer, so the row's bottom
     * offset (this + inset·f + external) is constant.
     */
    fun bottomPaddingDp(fraction: Float): Float =
        BOTTOM_MARGIN_DP * fraction.coerceIn(0f, 1f)

    /** Side margin: the pill's inner margin in both modes. */
    fun sideMarginDp(fraction: Float): Float = SIDE_MARGIN_DP

    /**
     * Dock top corner radius at [fraction]: the pill radius morphing to
     * exactly 0. The docked surface is a perfect rectangle edge-to-edge;
     * any residual rounding leaves wedge gaps at the screen corners.
     */
    fun topCornerDp(fraction: Float): Float {
        val f = fraction.coerceIn(0f, 1f)
        return PILL_CORNER_DP * (1f - f)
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
