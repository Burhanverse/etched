// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.theme

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Single source of truth for Etched UI control dimensions, margins, gaps, and concentric corner
 * radii across every surface.
 */
object EtchedUiTokens {

    /** Unified height for header pills, chips, round buttons, bottom buttons, and bar controls. */
    val ControlHeight: Dp = 48.dp

    /** Unified icon size for interactive controls, buttons, chips, bars, menus, and rows. */
    val ControlIconSize: Dp = 24.dp

    /** Non-interactive micro-indicators only (dropdown chevrons, inline lock badges, edit remove icon). */
    val InlineIndicatorSize: Dp = 16.dp

    /** Unified inner horizontal padding for pills, chips, and action buttons. */
    val ControlPaddingHorizontal: Dp = 16.dp

    /** Unified inner vertical padding for pills, chips, and action buttons. */
    val ControlPaddingVertical: Dp = 12.dp

    /** Gap between icon and text inside pills, chips, and rows. */
    val ControlIconTextGap: Dp = 8.dp

    /** Equal left/right screen margin across all surfaces. */
    val ScreenMargin: Dp = 16.dp

    /** Equal spacing between sibling controls in headers, bars, and button rows. */
    val ControlGap: Dp = 8.dp

    /** Standard vertical gap between sections. */
    val SectionGap: Dp = 16.dp

    /** Standard inner padding for standalone cards. */
    val CardPadding: Dp = 16.dp

    /** Concentric inset inside 56dp capsules (28dp - 4dp = 24dp = 48dp circle). */
    val CompactCapsuleInset: Dp = 4.dp

    /** Concentric inset inside 64dp dock (32dp - 8dp = 24dp = 48dp circle). */
    val DockCapsuleInset: Dp = 8.dp

    /** Concentric inset inside 48dp pill (24dp - 6dp = 18dp = 36dp inner badge). */
    val PillBadgeInset: Dp = 6.dp

    /** Concentric inset inside 24dp anchored menus (24dp - 8dp = 16dp row radius). */
    val MenuInnerPadding: Dp = 8.dp

    /** Concentric inset inside 24dp grouped cards (24dp - 8dp = 16dp row radius). */
    val CardInnerInset: Dp = 8.dp

    /** Concentric inset inside 28dp sheets (28dp - 12dp = 16dp card radius). */
    val SheetInnerInset: Dp = 12.dp

    /** Outer corner radius for sheets, dialogs, and 56dp bar capsules. */
    val SheetCornerRadius: Dp = 28.dp

    /** Outer corner radius for the 64dp CommandSheet dock. */
    val DockCornerRadius: Dp = 32.dp

    /** Outer corner radius for grouped cards, banners, anchored menus, and frosted cards. */
    val CardCornerRadius: Dp = 24.dp

    /** Radius of a 48dp pill (prefer CircleShape on controls so large font scaling keeps pill ends). */
    val PillCornerRadius: Dp = ControlHeight / 2

    /** Inner corners between stacked segmented rows. */
    val SegmentedInnerCornerRadius: Dp = 8.dp

    /** Computes a concentric inner radius from [outerRadius] and [inset], clamped at [minRadius]. */
    fun concentricRadius(outerRadius: Dp, inset: Dp, minRadius: Dp = 8.dp): Dp =
        (outerRadius - inset).coerceAtLeast(minRadius)

    /** Concentric row corner radius inside anchored menus (24dp - 8dp = 16dp). */
    val MenuRowCornerRadius: Dp = concentricRadius(CardCornerRadius, MenuInnerPadding)

    /** Concentric row/tile corner radius inside grouped cards (24dp - 8dp = 16dp). */
    val CardRowCornerRadius: Dp = concentricRadius(CardCornerRadius, CardInnerInset)

    /** Concentric card corner radius inside sheets/dialogs (28dp - 12dp = 16dp). */
    val SheetCardCornerRadius: Dp = concentricRadius(SheetCornerRadius, SheetInnerInset)

    /** Concentric tile corner radius inside sheets with 8dp inset (28dp - 8dp = 20dp). */
    val SheetTileCornerRadius: Dp = concentricRadius(SheetCornerRadius, DockCapsuleInset)

    /** Height of a 56dp capsule hosting 48dp controls with 4dp concentric inset. */
    val CapsuleHeight: Dp = ControlHeight + CompactCapsuleInset * 2

    /** Height of the 64dp CommandSheet dock hosting 48dp controls with 8dp concentric inset. */
    val DockHeight: Dp = ControlHeight + DockCapsuleInset * 2

    /** Diameter of the 36dp inner badge inside a 48dp pill (6dp concentric inset). */
    val PillInnerBadgeSize: Dp = ControlHeight - PillBadgeInset * 2

    /** Standard corner radius for tonal input fields. */
    val FieldCornerRadius: Dp = CardRowCornerRadius

    // Non-control decorative/graphic dimensions
    val DragHandleWidth: Dp = 36.dp
    val DragHandleHeight: Dp = 4.dp
    val HeroBadgeSize: Dp = 76.dp
    val HeroBadgeLargeSize: Dp = 96.dp
    val HeroIconSize: Dp = 38.dp
    val HeroLogoSize: Dp = 60.dp
    val HeroLogoSmallSize: Dp = 46.dp
    val ListThumbSize: Dp = 48.dp
    val AvatarBadgeSize: Dp = 24.dp
    val FaviconBadgeSize: Dp = 20.dp
    val FaviconCornerRadius: Dp = 6.dp
    val AppIconTileSize: Dp = 44.dp
    val AppIconCornerRadius: Dp = 12.dp
    val PreviewGraphicHeight: Dp = 34.dp
}
