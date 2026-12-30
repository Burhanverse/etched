// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.theme

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Role-based control sizing tiers. All interactive touch targets remain at least
 * [EtchedUiTokens.TouchTargetSize] (48dp) via invisible padding.
 */
enum class ControlTier(
    val height: Dp,
    val iconSize: Dp,
    val horizontalPadding: Dp,
    val verticalPadding: Dp,
    val iconTextGap: Dp,
) {
    /** Bottom navigation and primary action circles (48dp / 24dp). */
    LARGE(
        height = EtchedUiTokens.LargeControlHeight,
        iconSize = EtchedUiTokens.LargeControlIconSize,
        horizontalPadding = EtchedUiTokens.LargePaddingHorizontal,
        verticalPadding = EtchedUiTokens.LargePaddingVertical,
        iconTextGap = EtchedUiTokens.LargeIconTextGap,
    ),

    /** Full-screen header pills and buttons such as tab switcher and settings (40dp / 20dp). */
    MEDIUM(
        height = EtchedUiTokens.MediumControlHeight,
        iconSize = EtchedUiTokens.MediumControlIconSize,
        horizontalPadding = EtchedUiTokens.MediumPaddingHorizontal,
        verticalPadding = EtchedUiTokens.MediumPaddingVertical,
        iconTextGap = EtchedUiTokens.MediumIconTextGap,
    ),

    /** Controls inside sheets, cards, and rows (32dp / 18dp). */
    SMALL(
        height = EtchedUiTokens.SmallControlHeight,
        iconSize = EtchedUiTokens.SmallControlIconSize,
        horizontalPadding = EtchedUiTokens.SmallPaddingHorizontal,
        verticalPadding = EtchedUiTokens.SmallPaddingVertical,
        iconTextGap = EtchedUiTokens.SmallIconTextGap,
    );

    /** Invisible side/top/bottom padding added per side to reach [EtchedUiTokens.TouchTargetSize]. */
    val touchInset: Dp
        get() = ((EtchedUiTokens.TouchTargetSize - height) / 2f).coerceAtLeast(0.dp)
}

/**
 * Single source of truth for Etched UI control tiers, touch targets, margins, gaps, and concentric
 * corner radii across every surface.
 */
object EtchedUiTokens {

    /** Minimum interactive touch target size for every control tier. */
    val TouchTargetSize: Dp = 48.dp

    // Tier visual heights and icon sizes
    val LargeControlHeight: Dp = 48.dp
    val LargeControlIconSize: Dp = 24.dp
    val LargePaddingHorizontal: Dp = 16.dp
    val LargePaddingVertical: Dp = 12.dp
    val LargeIconTextGap: Dp = 8.dp

    val MediumControlHeight: Dp = 40.dp
    val MediumControlIconSize: Dp = 20.dp
    val MediumPaddingHorizontal: Dp = 14.dp
    val MediumPaddingVertical: Dp = 10.dp
    val MediumIconTextGap: Dp = 6.dp
    val MediumTouchInset: Dp = (TouchTargetSize - MediumControlHeight) / 2f

    val SmallControlHeight: Dp = 32.dp
    val SmallControlIconSize: Dp = 18.dp
    val SmallPaddingHorizontal: Dp = 12.dp
    val SmallPaddingVertical: Dp = 7.dp
    val SmallIconTextGap: Dp = 6.dp
    val SmallTouchInset: Dp = (TouchTargetSize - SmallControlHeight) / 2f

    /** Large-tier aliases retained for bottom navigation bars and layout parity contracts. */
    val ControlHeight: Dp = LargeControlHeight
    val ControlIconSize: Dp = LargeControlIconSize
    val ControlPaddingHorizontal: Dp = LargePaddingHorizontal
    val ControlPaddingVertical: Dp = LargePaddingVertical
    val ControlIconTextGap: Dp = LargeIconTextGap

    /** Non-interactive micro-indicators only (dropdown chevrons, inline lock badges, edit remove icon). */
    val InlineIndicatorSize: Dp = 16.dp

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
