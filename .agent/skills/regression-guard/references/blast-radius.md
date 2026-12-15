# Shared Component Blast Radius

When editing any shared symbol below, verify **all** listed consumers in `:app` (never build or use `:harness`):

| Shared File / Symbol | Consumers to Verify |
|---|---|
| `GlassSurface.kt` / `GlassBackdropState.kt` | `FloatingPillBar`, `CommandSheet`, `TabSwitcherScreen`, `OmniboxOverlay`, `SettingsScaffold`, `MediaMiniPlayer`, `CastRouteSheet`, `LinkPeekSheet`, `EtchedBrowserShell` |
| `EtchedTheme.kt` / `EtchedPalette` | All Compose screens & sheets in light + dark + Rose/Teal/Violet/Dynamic wallpaper (`ContrastTest`) |
| `SettingsScaffold.kt` | `SettingsScreen` (all 12 destinations), `EtchedXtScreen`, `EtchedShieldPage`, `AboutScreen` |
| `TabManager.kt` / `TabStore.kt` | Cold start restore, tab switch, pin, Tier 1 close+Undo, Tier 2 close+Reopen, idle archive, private tabs (`GoldenCharacterizationTest`, `TabStoreTest`) |
| `BrowserSettingsStore.kt` | All settings pages, `MainActivity.applyEngineSettings()`, `EtchedBrowserShell` (`BrowserSettingsStoreTest`) |
| `SolarIcons.kt` | Pill bar, Command Sheet tiles & dock, Settings tiles/rows, Tab Switcher, Etched XT |
