// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.overlays

data class RegisteredOverlay(
    val id: String,
    val componentName: String,
    val kind: String,
    val owner: String,
    val sourceFile: String,
)

/**
 * Canonical registry of all Etched overlay primitives and surface overlays.
 */
object OverlayRegistry {
    val ALL: List<RegisteredOverlay> = listOf(
        RegisteredOverlay("etched_dialog", "EtchedDialog", "Dialog", "EtchedOverlayKit", "overlays/EtchedOverlayKit.kt"),
        RegisteredOverlay("etched_sheet", "EtchedSheet", "Sheet", "EtchedOverlayKit", "overlays/EtchedOverlayKit.kt"),
        RegisteredOverlay("etched_anchored_menu", "EtchedAnchoredMenu", "Menu", "EtchedOverlayKit", "overlays/EtchedOverlayKit.kt"),
        RegisteredOverlay("etched_glass_toast", "GlassToast", "Toast", "EtchedOverlayKit", "overlays/GlassToast.kt"),
        RegisteredOverlay("etched_tooltip", "EtchedTooltip", "Tooltip", "EtchedOverlayKit", "overlays/EtchedOverlayKit.kt"),
        RegisteredOverlay("etched_choice_sheet", "EtchedChoiceSheet", "ChoiceSheet", "EtchedOverlayKit", "overlays/EtchedOverlayKit.kt"),
        RegisteredOverlay("etched_picker_sheet", "EtchedPickerSheet", "ChoiceSheet", "EtchedPageKit", "components/EtchedPageKit.kt"),
        RegisteredOverlay("web_prompt_overlay", "WebPromptOverlay", "GeckoPrompt", "EtchedOverlayKit", "overlays/EtchedOverlayKit.kt"),
        RegisteredOverlay("command_sheet", "CommandSheet", "MenuSheet", "Shell", "screens/CommandSheet.kt"),
        RegisteredOverlay("cast_route_sheet", "CastRouteSheet", "Sheet", "Media", "components/MediaMiniPlayer.kt"),
        RegisteredOverlay("link_peek_sheet", "LinkPeekSheet", "Sheet", "Browsing", "screens/LinkPeekSheet.kt"),
        RegisteredOverlay("download_confirm_sheet", "DownloadConfirmSheet", "Sheet", "Downloads", "EtchedBrowserShell.kt"),
        RegisteredOverlay("duplicate_download_sheet", "DuplicateDownloadSheet", "Sheet", "Downloads", "EtchedBrowserShell.kt"),
        RegisteredOverlay("download_options_sheet", "DownloadOptionsSheet", "Sheet", "Downloads", "EtchedBrowserShell.kt"),
        RegisteredOverlay("tab_switcher", "TabSwitcherScreen", "FullscreenOverlay", "Tabs", "screens/TabSwitcherScreen.kt"),
        RegisteredOverlay("omnibox_overlay", "OmniboxOverlay", "FullscreenOverlay", "Omnibox", "screens/OmniboxOverlay.kt"),
        RegisteredOverlay("etched_docked_bar", "FloatingPillBar(dockedFraction=1, rectangle)", "BottomBar", "Shell", "components/FloatingPillBar.kt"),
        RegisteredOverlay("find_bar", "FindInPageBar", "BottomBar", "Shell", "components/FindInPageBar.kt"),
        RegisteredOverlay("tab_search_cluster", "TabSwitcherSearchCluster", "BottomBar", "Tabs", "screens/TabSwitcherScreen.kt"),
        RegisteredOverlay("tab_style_switcher", "TabStyleSwitcherButton", "HeaderControl", "Tabs", "screens/TabSwitcherScreen.kt"),
        RegisteredOverlay("translate_sheet", "TranslateSheet", "BottomSheet", "Browser", "screens/TranslateSheet.kt"),
        RegisteredOverlay("translate_offer_banner", "TranslateOfferBanner", "Banner", "Browser", "screens/TranslateOfferBanner.kt"),
        RegisteredOverlay("update_sheet", "UpdateSheet", "BottomSheet", "Browser", "screens/UpdateSheet.kt"),
        RegisteredOverlay("update_banner", "UpdateBanner", "Banner", "Browser", "screens/UpdateBanner.kt"),
    )
}
