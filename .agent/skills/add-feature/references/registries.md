# Feature Integration Registries

- **New Settings Page:**
  1. Add value to `SettingsDestination` in `core-ui/.../screens/SettingsScreen.kt`.
  2. Add `SearchableSetting` entry in `SETTINGS_INDEX` and handle `when (page)` dispatch using `SettingsPageScaffold`.
  3. Update `FeatureRegistryTest` if needed.
- **New Menu Tile:**
  1. Add `MenuTileSpec` to `COMMAND_SHEET_TILES` in `core-ui/.../screens/CommandSheet.kt` with a `SolarIcons` icon and non-blank `contentDescription`.
  2. Wire `SheetTile` in `CommandSheet` (4x2 grid, 48dp+ target).
- **New Built-in Extension (Etched XT):**
  1. Bundle extension under `app/src/main/assets/extensions/<dir>/`.
  2. Register `BuiltInExtensionSpec` in `BuiltInExtensions.ALL` (`engine-api/.../BuiltInExtensions.kt`).
  3. Wire message delegate (if any) in `GeckoEngine.installBuiltInExtensionsLazy`.
- **New `engine-api` Method:**
  1. Add method/model in `engine-api/.../EngineApi.kt` / `Models.kt`.
  2. Implement in `engine-gecko/.../GeckoEngine.kt` (verify via `geckoview-api-check`).
  3. Update `FakeEngine` in `browser/src/test/.../GoldenCharacterizationTest.kt`.
- **New Overlay Surface:**
  1. Add value to `EtchedOverlay` in `core-ui/.../EtchedBrowserShell.kt` and handle in `when (overlay)`.
  2. Use `GlassSurface` with `snapshot` + `backdropState` and `BackHandler`.
