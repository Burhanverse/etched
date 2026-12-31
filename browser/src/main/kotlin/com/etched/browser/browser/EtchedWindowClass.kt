// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Tara Browser (c) 2026 Kjell Behrends, GPL-3.0 (https://github.com/Kjell6/Tara-Browser)
// Adapted from Midori Android, MPL-2.0 (https://github.com/goastian/midori-android)

package com.etched.browser.browser

/** Material-aligned width classes derived from the current window, never device type. */
enum class WindowWidthClass {
    /** Under 600dp (phones in portrait, narrow multi-window panes). */
    COMPACT,

    /** 600dp..839dp (foldables unfolded, small tablets, wide multi-window). */
    MEDIUM,

    /** 840dp and above (tablets, large landscape foldables, desktop windows). */
    EXPANDED,
}

/** Height classes derived from the current window. */
enum class WindowHeightClass {
    /** Under 480dp (phone landscape, short split-screen panes). */
    COMPACT,

    /** 480dp..899dp (standard phones and small tablets). */
    MEDIUM,

    /** 900dp and above (tall tablets and desktop windows). */
    EXPANDED,
}

/** Immutable snapshot of the current window dimensions and breakpoints in dp. */
data class EtchedWindowMetrics(
    val widthDp: Int,
    val heightDp: Int,
    val widthClass: WindowWidthClass,
    val heightClass: WindowHeightClass,
    val isLandscape: Boolean,
) {
    val isShortHeight: Boolean get() = heightClass == WindowHeightClass.COMPACT
    val isMediumOrWider: Boolean get() = widthClass != WindowWidthClass.COMPACT
    val isExpandedWidth: Boolean get() = widthClass == WindowWidthClass.EXPANDED
    val isCompactPhonePortrait: Boolean get() = widthClass == WindowWidthClass.COMPACT && !isLandscape

    companion object {
        const val WIDTH_MEDIUM_MIN_DP = 600
        const val WIDTH_EXPANDED_MIN_DP = 840
        const val HEIGHT_MEDIUM_MIN_DP = 480
        const val HEIGHT_EXPANDED_MIN_DP = 900

        fun widthClassFor(widthDp: Int): WindowWidthClass = when {
            widthDp >= WIDTH_EXPANDED_MIN_DP -> WindowWidthClass.EXPANDED
            widthDp >= WIDTH_MEDIUM_MIN_DP -> WindowWidthClass.MEDIUM
            else -> WindowWidthClass.COMPACT
        }

        fun heightClassFor(heightDp: Int): WindowHeightClass = when {
            heightDp >= HEIGHT_EXPANDED_MIN_DP -> WindowHeightClass.EXPANDED
            heightDp >= HEIGHT_MEDIUM_MIN_DP -> WindowHeightClass.MEDIUM
            else -> WindowHeightClass.COMPACT
        }

        fun fromDp(widthDp: Int, heightDp: Int): EtchedWindowMetrics {
            val safeW = widthDp.coerceAtLeast(0)
            val safeH = heightDp.coerceAtLeast(0)
            return EtchedWindowMetrics(
                widthDp = safeW,
                heightDp = safeH,
                widthClass = widthClassFor(safeW),
                heightClass = heightClassFor(safeH),
                isLandscape = safeW > safeH,
            )
        }
    }
}

/** Pure adaptive layout policy shared across settings, overlays, grids, and chrome. */
object EtchedAdaptiveLayout {

    /** Reading/chrome max width from Tara Browser's `ZenLayout.MaxContentWidth` (GPL-3.0). */
    const val MAX_CONTENT_WIDTH_DP = 560

    /** Adaptive grid cell minimum width from Midori Android's `GridCells.Adaptive(150.dp)` (MPL-2.0). */
    const val ADAPTIVE_GRID_CELL_MIN_DP = 150

    /** 720dp smallest-width threshold from Tara Browser's `desktopSiteByDefault` (GPL-3.0). */
    const val DESKTOP_DEFAULT_MIN_SW_DP = 720

    const val SHORT_HEIGHT_SHEET_FRACTION = 0.94f
    const val TABLET_COMMAND_POPUP_MAX_WIDTH_DP = 380
    const val SETTINGS_LIST_PANE_WIDTH_DP = 340
    const val TAB_STRIP_HEIGHT_DP = 48

    /** Matches Tara Browser's `desktopSiteByDefault`: true at smallest width 720dp+. */
    fun desktopSiteByDefault(smallestScreenWidthDp: Int): Boolean =
        smallestScreenWidthDp >= DESKTOP_DEFAULT_MIN_SW_DP

    /** User's explicit choice always wins over the smallest-width default. */
    fun effectiveDesktopByDefault(
        userSet: Boolean,
        storedValue: Boolean,
        smallestScreenWidthDp: Int,
    ): Boolean = if (userSet) storedValue else desktopSiteByDefault(smallestScreenWidthDp)

    fun adaptiveColumns(
        availableWidthDp: Int,
        minCellDp: Int = ADAPTIVE_GRID_CELL_MIN_DP,
        spacingDp: Int = 12,
        minColumns: Int = 2,
    ): Int {
        val safeAvail = availableWidthDp.coerceAtLeast(0)
        val safeCell = minCellDp.coerceAtLeast(1)
        val computed = (safeAvail + spacingDp) / (safeCell + spacingDp)
        return computed.coerceAtLeast(minColumns)
    }

    fun maxOverlayHeightDp(
        windowHeightDp: Int,
        defaultFraction: Float,
        isShortHeight: Boolean,
    ): Int {
        val fraction = if (isShortHeight) {
            maxOf(defaultFraction, SHORT_HEIGHT_SHEET_FRACTION)
        } else {
            defaultFraction
        }
        return (windowHeightDp.coerceAtLeast(1) * fraction).toInt().coerceAtLeast(1)
    }

    fun toastMaxWidthDp(windowWidthDp: Int): Int =
        ((windowWidthDp - 32).coerceAtLeast(160)).coerceAtMost(420)

    fun shouldUseAnchoredCommandMenu(widthClass: WindowWidthClass): Boolean =
        widthClass == WindowWidthClass.EXPANDED

    fun shouldUseSettingsListDetail(widthClass: WindowWidthClass): Boolean =
        widthClass == WindowWidthClass.EXPANDED

    fun shouldUseBookmarkGrid(metrics: EtchedWindowMetrics): Boolean =
        metrics.isMediumOrWider || metrics.isLandscape

    fun shouldUseNoExtractUi(metrics: EtchedWindowMetrics): Boolean =
        metrics.isShortHeight

    fun shouldShowTabStrip(
        widthClass: WindowWidthClass,
        settingEnabled: Boolean,
        hideChrome: Boolean,
        isOverlayOpen: Boolean,
    ): Boolean = widthClass == WindowWidthClass.EXPANDED &&
        settingEnabled &&
        !hideChrome &&
        !isOverlayOpen
}
