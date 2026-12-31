// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

/** Raw system insets in px (status/navigation bars + display cutout), all >= 0. */
data class SystemInsetsPx(
    val statusTopPx: Int = 0,
    val navigationBottomPx: Int = 0,
    val cutoutTopPx: Int = 0,
    val cutoutBottomPx: Int = 0,
    val cutoutLeftPx: Int = 0,
    val cutoutRightPx: Int = 0,
    val imeBottomPx: Int = 0,
)

/**
 * Effective layout plan for the web viewport. Pure value object: the shell applies
 * [topMarginPx]/[leftMarginPx]/[rightMarginPx] as native margins around the GeckoView,
 * forwards [forwarded*Px] to Gecko so `env(safe-area-inset-*)` is correct, and drives
 * GeckoView's dynamic-toolbar mechanism with [pillReservationPx]/[pillClippingPx].
 */
data class SafeAreaPlan(
    val topMarginPx: Int = 0,
    val leftMarginPx: Int = 0,
    val rightMarginPx: Int = 0,
    val bottomMarginPx: Int = 0,
    /** Bottom inset forwarded to Gecko (0 when the pill reservation already excludes it). */
    val forwardedTopPx: Int = 0,
    val forwardedBottomPx: Int = 0,
    val forwardedLeftPx: Int = 0,
    val forwardedRightPx: Int = 0,
    /** GeckoView.setDynamicToolbarMaxHeight value (0 = disabled). */
    val pillReservationPx: Int = 0,
    /** GeckoView.setVerticalClipping value (0 = page extends to the bottom of the view). */
    val pillClippingPx: Int = 0,
    /** True when a static themed backdrop must be painted behind the status bar area. */
    val showStatusBackdrop: Boolean = false,
    val edgeToEdgeEffective: Boolean = false,
) {
    /** True when native margins (not compositor clipping) change; applying these resizes the page. */
    fun hasNativeMarginChange(other: SafeAreaPlan): Boolean =
        topMarginPx != other.topMarginPx ||
            leftMarginPx != other.leftMarginPx ||
            rightMarginPx != other.rightMarginPx ||
            bottomMarginPx != other.bottomMarginPx
}

object SafeAreaRules {

    /** Per-site override wins over the global setting; null means "follow global". */
    fun edgeToEdgeEffective(globalEdgeToEdge: Boolean, perSiteOverride: Boolean?): Boolean =
        perSiteOverride ?: globalEdgeToEdge

    /** Pill region = pill height + its bottom margin + navigation/gesture bar inset. */
    fun pillRegionPx(pillHeightPx: Int, pillBottomMarginPx: Int, navigationBottomPx: Int): Int =
        maxOf(0, pillHeightPx) + maxOf(0, pillBottomMarginPx) + maxOf(0, navigationBottomPx)

    /**
     * Bottom inset the window reports: the keyboard wins over the navigation bar, never summed
     * (summing would double-count, since the IME inset already includes the nav area on resize).
     */
    fun effectiveBottomInsetPx(navigationBottomPx: Int, imeBottomPx: Int): Int =
        maxOf(maxOf(0, navigationBottomPx), maxOf(0, imeBottomPx))

    /**
     * Computes the effective plan.
     *
     * - Fullscreen (video/DOM): truly edge-to-edge, real insets forwarded, no reservation.
     * - Safe-area mode (default): native top/left/right margins keep the CSS viewport clear of
     *   the status bar and cutout regardless of `viewport-fit`; forwarded insets are 0 because
     *   the remaining viewport already starts below the bars.
     * - Edge-to-edge mode (opt-in): no native margins; real insets forwarded so `env()` is correct.
     * - Pill reservation:
     *   - `pageExtendsUnderPill=false` (default): reserves exact distance from screen bottom to
     *     pill top while the pill is visible (`pillHiddenFraction=0`) and interpolates to `0` as
     *     the pill hides on scroll, so fixed-bottom elements sit flush at screen bottom (`clipping=0`).
     *     When settled at `clipping=0` with visible nav bars, `forwardedBottomPx = fullBottom` so
     *     `env(safe-area-inset-bottom)` pads content inside `env()`-aware footers without a gap.
     *   - `pageExtendsUnderPill=true`: content always uses full height (`0` reservation/clipping),
     *     forwarding `fullBottom` outside IME/hidden bars.
     * - Visible keyboard zeroes the reservation and shrinks bottom margin via `bottomMarginPx`.
     */
    fun compute(
        system: SystemInsetsPx,
        globalEdgeToEdge: Boolean,
        perSiteOverride: Boolean? = null,
        fullscreen: Boolean = false,
        pillRegionPx: Int = 0,
        pillHiddenFraction: Float = 0f,
        pageExtendsUnderPill: Boolean = false,
        reservePill: Boolean = true,
        chromeOwnsIme: Boolean = false,
        systemBarsHidden: Boolean = false,
        topChromeHeightPx: Int = 0,
    ): SafeAreaPlan {
        val edge = edgeToEdgeEffective(globalEdgeToEdge, perSiteOverride)
        val fullTop = maxOf(system.statusTopPx, system.cutoutTopPx).coerceAtLeast(0)
        val safeTopChrome = topChromeHeightPx.coerceAtLeast(0)
        val fullBottom = maxOf(system.navigationBottomPx, system.cutoutBottomPx).coerceAtLeast(0)
        val fullLeft = maxOf(0, system.cutoutLeftPx)
        val fullRight = maxOf(0, system.cutoutRightPx)
        val imeVisible = !chromeOwnsIme && system.imeBottomPx > 0
        val navHiddenBottom = if (systemBarsHidden) 0 else fullBottom

        if (fullscreen) {
            return SafeAreaPlan(
                forwardedTopPx = fullTop,
                forwardedBottomPx = fullBottom,
                forwardedLeftPx = fullLeft,
                forwardedRightPx = fullRight,
                pillReservationPx = 0,
                pillClippingPx = 0,
                showStatusBackdrop = false,
                edgeToEdgeEffective = true,
            )
        }

        val reservation = if (reservePill && !pageExtendsUnderPill && !imeVisible) {
            maxOf(0, pillRegionPx)
        } else {
            0
        }
        val rawFraction = pillHiddenFraction.coerceIn(0f, 1f)
        // Quantize near the endpoints so settled pill states never leave a 1px drift.
        val settledFraction = when {
            rawFraction <= 0.01f -> 0f
            rawFraction >= 0.99f -> 1f
            else -> rawFraction
        }
        val clipping = if (reservation > 0) {
            (reservation * (1f - settledFraction))
                .toInt()
                .coerceIn(0, reservation)
        } else {
            0
        }

        val imeBottomMargin = if (imeVisible) system.imeBottomPx.coerceAtLeast(0) else 0
        val forwardedBottom = if (imeVisible || clipping > 0) 0 else navHiddenBottom

        return if (edge) {
            SafeAreaPlan(
                topMarginPx = safeTopChrome,
                bottomMarginPx = imeBottomMargin,
                forwardedTopPx = fullTop,
                forwardedBottomPx = forwardedBottom,
                forwardedLeftPx = fullLeft,
                forwardedRightPx = fullRight,
                pillReservationPx = reservation,
                pillClippingPx = clipping,
                showStatusBackdrop = false,
                edgeToEdgeEffective = true,
            )
        } else {
            SafeAreaPlan(
                topMarginPx = fullTop + safeTopChrome,
                leftMarginPx = fullLeft,
                rightMarginPx = fullRight,
                bottomMarginPx = imeBottomMargin,
                forwardedTopPx = 0,
                forwardedBottomPx = forwardedBottom,
                forwardedLeftPx = 0,
                forwardedRightPx = 0,
                pillReservationPx = reservation,
                pillClippingPx = clipping,
                showStatusBackdrop = fullTop > 0,
                edgeToEdgeEffective = false,
            )
        }
    }
}
