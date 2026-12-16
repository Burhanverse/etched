# Etched Repository Structure (`STRUCTURE.md`)

Machine-checked by `scripts/guard/check-structure.sh`. Any new top-level directory must be registered below.

## Allowed Top-Level Directories
- `ALLOW_TOP_DIR: app` — Android application entry point, manifest, resources, `MediaPlaybackService`, `MainActivityPictureInPictureController`, `FullscreenHardwareBridge`, bundled extension & filter assets (`com.etched.browser`)
- `ALLOW_TOP_DIR: assets` — Source brand SVG/icon assets
- `ALLOW_TOP_DIR: browser` — Browser domain state & pure rules: `TabManager`, `TabStore`, `BrowserSettingsStore`, `HistoryBookmarkDb`, `FilterRuleStore`, `DownloadStore`, `download/` (native download manager, transfer engine, SQLite store, notifications), `MediaIdentityRules`, `PipRules`, `PipRestorationGate`, `MiniPlayerRules`, `FullscreenGestureRules`, `SafeAreaRules` (pure web-viewport inset/pill-reservation plans) (`com.etched.browser.browser`)
- `ALLOW_TOP_DIR: core-ui` — Jetpack Compose frosted-glass UI, `EtchedTheme`, `SolarIcons`, `overlays/` (`EtchedOverlayKit`, `OverlayRegistry`, `GlassAuditScreen`), `PipVideoOverlay`, `MediaMiniPlayer`, `FullscreenControlsOverlay`, screens, sheets, components (`com.etched.browser.coreui`)
- `ALLOW_TOP_DIR: docs` — Architecture, feature audit, roadmap, API notes, perf log, manual tests, screenshots
- `ALLOW_TOP_DIR: .internal` — Local internal diagnosis docs, QA scripts/dumps, and test screenshots (gitignored)
- `ALLOW_TOP_DIR: engine-api` — Engine-agnostic interfaces, models, `WebPromptModels`/`WebPromptQueue`, `BuiltInExtensions` registry, `UrlParser` (`com.etched.browser.engineapi`)
- `ALLOW_TOP_DIR: engine-gecko` — GeckoView 162 implementation; **the ONLY module allowed to import `org.mozilla.*`** (`com.etched.browser.enginegecko`)
- `ALLOW_TOP_DIR: gradle` — Gradle wrapper and version/config files
- `ALLOW_TOP_DIR: harness` — Legacy UI test harness (**deprecated: never build, install, or use `:harness`**)
- `ALLOW_TOP_DIR: scripts` — Offline guard, smoke, and perf verification scripts (`scripts/guard/`)
- `ALLOW_TOP_DIR: .agent` — Agent rules (`.agent/rules/`) and skills (`.agent/skills/`)
- `ALLOW_TOP_DIR: .github` — CI workflows

## Module Dependency Rules
- `:engine-api` → Kotlin/JVM + coroutines only; zero Android or GeckoView imports.
- `:engine-gecko` → implements `:engine-api`; **exclusive** owner of `org.mozilla.*`.
- `:browser` → depends on `:engine-api` only; never `:engine-gecko` or `:core-ui`.
- `:core-ui` → depends on `:engine-api` and `:browser`; never `:engine-gecko`.
- `:app` → wires `:engine-gecko`, `:browser`, `:core-ui`, `:engine-api`.

## Package Conventions
- `engine-api/src/main/kotlin/` → `com.etched.browser.engineapi.*`
- `engine-gecko/src/main/kotlin/` → `com.etched.browser.enginegecko.*`
- `browser/src/main/kotlin/` → `com.etched.browser.browser.*`
- `core-ui/src/main/kotlin/` → `com.etched.browser.coreui.*`
- `app/src/main/kotlin/` → `com.etched.browser.*`

## Required Registries
- **Settings pages:** `SettingsDestination` enum + `SETTINGS_INDEX` + `when (page)` dispatch in `SettingsScreen.kt`.
- **Overlay surfaces:** `EtchedOverlay` enum + `when (overlay)` dispatch in `EtchedBrowserShell.kt`, plus `OverlayRegistry.ALL` in `core-ui/.../overlays/OverlayRegistry.kt`.
- **Menu tiles:** `COMMAND_SHEET_TILES` in `CommandSheet.kt`.
- **Built-in extensions (Etched XT):** `BuiltInExtensions.ALL` in `BuiltInExtensions.kt` (must match `app/src/main/assets/extensions/*/`).
- **Icons:** `SolarIcons` enum in `SolarIcons.kt`.
