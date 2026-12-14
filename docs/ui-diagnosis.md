# Etched UI Diagnosis (`ui-polish`)

Device: `00323662L001973` (API 37, `1260x2800`, `440dpi` = `2.75px/dp`, nav inset `66px`/`24dp`, `animator_duration_scale=1.0`). Wallpaper seed: `#FB2B37` / `#CE5B78`.

## Issue 1: Material You icon colors — CONFIRMED
- **Color literals:** `EtchedTheme.kt:51-58,77-85,100,134-169,234-236,254,276-277`; `CommandSheet.kt:119` (`Color.Black.copy(alpha = 0.24f)`).
- **Per-icon mixed roles:** `CommandSheet.kt:353-431`, `SettingsScreen.kt:171-292`, `ExtensionsScreen.kt:222-263`, `SecondaryScreens.kt:318-363` pass 4–5 `EtchedBadgeRole`s (`PRIMARY/SECONDARY/TERTIARY/NEUTRAL/DANGER`) to `UiKit.kt:291-315`; `UiKit.kt:430` uses unstyled M3 `Switch`.
- **Dynamic palette & refresh:** `EtchedTheme.kt:173-200` uses `dynamicDark/LightColorScheme` + `Color.White`/lerp instead of `android.R.color.system_*` role table; `MainActivity.kt` lacks `uiMode` / `WallpaperManager` refresh hooks.
- **Resolved device palette:** Light (`surface=neutral1_10`, `primary=accent1_600`, `surfaceContainerHigh=neutral1_100`); Dark (`surface=neutral1_900`, `primary=accent1_200`, `surfaceContainerHigh=neutral1_800`).

## Issue 2: Bottom gap in 3-dot menu — CONFIRMED
- `CommandSheet.kt:137` places `.navigationBarsPadding()` **outside** `GlassSurface`, lifting sheet bottom to `y=2734px` (`2800 - 66px` nav inset) and exposing `24dp` of blurred webpage underneath.
- Combined with `CommandSheet.kt:142` `.padding(bottom = 16.dp)` (`44px`), Settings row (`y=2574..2640`) sits `160px` (`58dp`) above screen bottom; sheet height ~`1730px` (`629dp`, no `80%` maxHeight cap).

## Issue 3: Animations & UX jank — CONFIRMED
- **Layout animators:** Not confirmed (`EtchedBrowserShell.kt:163-170` keeps GeckoView fixed; `FloatingPillBar.kt:259` `AnimatedContent` swaps icon only).
- **Confirmed suspects:**
  1. Full-res `1260x2800` `captureVisiblePixels` (`MainActivity.kt:277-285`) + 12+ nested `hazeEffect(40.dp)` nodes inside `CommandSheet.kt:115,127-439` (Suspects 1, 2, 7).
  2. Instant un-animated overlay swap/composition on open (`EtchedBrowserShell.kt:267-408`, Suspect 5).
  3. Per-frame allocations: `FloatingPillBar.kt:152-193` (`Path`/`PathMeasure`/`Brush`), `GlassSurface.kt:152-182` (`Brush.radialGradient`), `GlassSurface.kt:65-69`; `FloatingPillBar.kt:129-147` runs infinite transition while idle; `UiKit.kt:93,128` ignores `animator_duration_scale == 0` (Suspects 6, 8).

## Release `gfxinfo` (`com.etched.browser`, 20s: 5x menu, 3x switcher, 5x tab swipe)
| Pass | Total | Janky frames | Legacy | p50 | p90 | p95 | p99 | Slow UI / Draw |
|---|---:|---:|---:|---:|---:|---:|---:|---:|
| BEFORE (`0.2.0`) | 561 | 70 (12.48%) | 34.22% | 10ms | 21ms | 40ms | 61ms | 56 / 70 |
| AFTER | _pending_ | _pending_ | _pending_ | _pending_ | _pending_ | _pending_ | _pending_ | _pending_ |
