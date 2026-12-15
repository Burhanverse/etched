# UI Tokens & Component Catalog

- **Theme & Roles:** `core-ui/src/main/kotlin/com/etched/browser/coreui/theme/EtchedTheme.kt` (`EtchedPalette`, `EtchedThemeTokens`, `EtchedContrast`, `EtchedMotion`).
- **Glass:** `core-ui/src/main/kotlin/com/etched/browser/coreui/theme/GlassSurface.kt`, `GlassBackdropState.kt` (`NONE`/`PENDING`/`READY`/`FAILED`, 1/8 cropped pill `RenderEffect`, 1/4 overlay snapshot).
- **Icons:** `core-ui/src/main/kotlin/com/etched/browser/coreui/icons/SolarIcons.kt` (`SolarIcon`, `SolarIcons`).
- **Shell & Bars:** `core-ui/.../EtchedBrowserShell.kt`, `components/FloatingPillBar.kt`, `components/MediaMiniPlayer.kt`, `components/PillAutoHideController.kt`, `components/PullToRefreshController.kt`.
- **Sheets & Overlays:** `screens/CommandSheet.kt`, `screens/OmniboxOverlay.kt`, `screens/TabSwitcherScreen.kt`, `screens/LinkPeekSheet.kt`, `components/CastRouteSheet.kt`.
- **Settings & Info:** `screens/SettingsScaffold.kt` (`SettingsPageScaffold`, `SettingsGlassCard`, `SettingsSwitchRow`, `SettingsSliderRow`, `SettingsNavRow`, `SettingsSegmentedChips`), `screens/SettingsScreen.kt`, `screens/EtchedXtScreen.kt`, `screens/AboutScreen.kt`.
- **Radii & Spacing Tokens:** Cards `24.dp` radius / `16.dp` gaps; Sheet top radius `28.dp`; Tile `20.dp` radius / `80.dp` min height; Touch targets `>= 48.dp`.
