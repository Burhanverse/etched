// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.overlays

import com.etched.browser.coreui.theme.BackdropLayerKind

data class RegisteredOverlay(
    val id: String,
    val componentName: String,
    val kind: String,
    val owner: String,
    val sourceFile: String,
    val layerKind: BackdropLayerKind,
)

/**
 * Canonical registry of all Etched overlay primitives and surface overlays.
 */
object OverlayRegistry {
    val ALL: List<RegisteredOverlay> = listOf(
        RegisteredOverlay("etched_dialog", "EtchedDialog", "Dialog", "EtchedOverlayKit", "overlays/EtchedOverlayKit.kt", BackdropLayerKind.DIALOG),
        RegisteredOverlay("etched_sheet", "EtchedSheet", "Sheet", "EtchedOverlayKit", "overlays/EtchedOverlayKit.kt", BackdropLayerKind.SHEET),
        RegisteredOverlay("etched_anchored_menu", "EtchedAnchoredMenu", "Menu", "EtchedOverlayKit", "overlays/EtchedOverlayKit.kt", BackdropLayerKind.POPUP),
        RegisteredOverlay("etched_glass_toast", "GlassToast", "Toast", "EtchedOverlayKit", "overlays/GlassToast.kt", BackdropLayerKind.TOAST),
        RegisteredOverlay("etched_tooltip", "EtchedTooltip", "Tooltip", "EtchedOverlayKit", "overlays/EtchedOverlayKit.kt", BackdropLayerKind.POPUP),
        RegisteredOverlay("etched_choice_sheet", "EtchedChoiceSheet", "ChoiceSheet", "EtchedOverlayKit", "overlays/EtchedOverlayKit.kt", BackdropLayerKind.SHEET),
        RegisteredOverlay("etched_picker_sheet", "EtchedPickerSheet", "ChoiceSheet", "EtchedPageKit", "components/EtchedPageKit.kt", BackdropLayerKind.SHEET),
        RegisteredOverlay("web_prompt_overlay", "WebPromptOverlay", "GeckoPrompt", "EtchedOverlayKit", "overlays/EtchedOverlayKit.kt", BackdropLayerKind.DIALOG),
        RegisteredOverlay("command_sheet", "CommandSheet", "MenuSheet", "Shell", "screens/CommandSheet.kt", BackdropLayerKind.SHEET),
        RegisteredOverlay("cast_route_sheet", "CastRouteSheet", "Sheet", "Media", "components/MediaMiniPlayer.kt", BackdropLayerKind.SHEET),
        RegisteredOverlay("link_peek_sheet", "LinkPeekSheet", "Sheet", "Browsing", "screens/LinkPeekSheet.kt", BackdropLayerKind.SHEET),
        RegisteredOverlay("app_link_prompt_sheet", "AppLinkPromptSheet", "Sheet", "Browsing", "overlays/EtchedOverlayKit.kt", BackdropLayerKind.SHEET),
        RegisteredOverlay("download_confirm_sheet", "DownloadConfirmSheet", "Sheet", "Downloads", "ShellOverlays.kt", BackdropLayerKind.SHEET),
        RegisteredOverlay("duplicate_download_sheet", "DuplicateDownloadSheet", "Sheet", "Downloads", "ShellOverlays.kt", BackdropLayerKind.SHEET),
        RegisteredOverlay("download_options_sheet", "DownloadOptionsSheet", "Sheet", "Downloads", "ShellOverlays.kt", BackdropLayerKind.SHEET),
        RegisteredOverlay("tab_switcher", "TabSwitcherScreen", "FullscreenOverlay", "Tabs", "screens/TabSwitcherScreen.kt", BackdropLayerKind.FULLSCREEN_SCREEN),
        RegisteredOverlay("omnibox_overlay", "OmniboxOverlay", "FullscreenOverlay", "Omnibox", "screens/OmniboxOverlay.kt", BackdropLayerKind.FULLSCREEN_SCREEN),
        RegisteredOverlay("etched_docked_bar", "FloatingPillBar(dockedFraction=1, rectangle)", "BottomBar", "Shell", "components/FloatingPillBar.kt", BackdropLayerKind.BROWSER_PAGE),
        RegisteredOverlay("tablet_tab_strip", "TabletTabStrip", "TopBar", "Tabs", "components/TabletTabStrip.kt", BackdropLayerKind.BROWSER_PAGE),
        RegisteredOverlay("find_bar", "FindInPageBar", "BottomBar", "Shell", "components/FindInPageBar.kt", BackdropLayerKind.BROWSER_PAGE),
        RegisteredOverlay("tab_search_cluster", "TabSwitcherSearchCluster", "BottomBar", "Tabs", "screens/TabSwitcherScreen.kt", BackdropLayerKind.FULLSCREEN_SCREEN),
        RegisteredOverlay("tab_style_switcher", "TabStyleSwitcherButton", "HeaderControl", "Tabs", "screens/TabSwitcherScreen.kt", BackdropLayerKind.FULLSCREEN_SCREEN),
        RegisteredOverlay("space_switcher_menu", "SpaceAnchoredMenu", "Menu", "Tabs", "screens/TabSwitcherScreen.kt", BackdropLayerKind.POPUP),
        RegisteredOverlay("translate_sheet", "TranslateSheet", "BottomSheet", "Browser", "screens/TranslateSheet.kt", BackdropLayerKind.SHEET),
        RegisteredOverlay("translate_offer_banner", "TranslateOfferBanner", "Banner", "Browser", "screens/TranslateOfferBanner.kt", BackdropLayerKind.BANNER),
        RegisteredOverlay("update_sheet", "UpdateSheet", "BottomSheet", "Browser", "screens/UpdateSheet.kt", BackdropLayerKind.SHEET),
        RegisteredOverlay("update_banner", "UpdateBanner", "Banner", "Browser", "screens/UpdateBanner.kt", BackdropLayerKind.BANNER),
        RegisteredOverlay("extension_popup_sheet", "ExtensionPopupSheet", "Sheet", "Extensions", "screens/ExtensionsScreen.kt", BackdropLayerKind.SHEET),
        RegisteredOverlay("devtools_panel", "DevToolsPanel", "Panel", "Developer", "screens/DevToolsPanel.kt", BackdropLayerKind.SHEET),
        RegisteredOverlay("panels_drawer", "PanelsDrawerContent", "Drawer", "Shell", "screens/PanelsDrawerContent.kt", BackdropLayerKind.FULLSCREEN_SCREEN),
    )
}
