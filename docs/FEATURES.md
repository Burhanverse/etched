# Etched Feature Audit (`FEATURES.md`)

Evidence-based inventory audited directly from source code on branch `settings-roadmap`.
Legend: `[x]` Working · `[~]` Partial · `[ ]` Placeholder / Missing.
Items marked `unverified on device` are wired in code/compiled but not yet exercised end-to-end on hardware.

## 1. Browsing core
- [x] **GeckoView 162 Lite engine & session lifecycle** (`Working`) — `engine-gecko/.../GeckoEngine.kt:35-268`: `GeckoRuntime` + `GeckoSession` navigation, back/forward/reload/stop, and `onActivityStop`/`onActivityResume` rebind.
- [x] **URL & search query parser** (`Working`) — `engine-api/.../UrlParser.kt` & `UrlParserTest.kt`: host extraction, URL normalization, safe scheme check (`isSafeNavigationUrl`).
- [x] **Find in page** (`Working`, `unverified on device`) — `CommandSheet.kt:369-396` & `GeckoEngine.kt:468-479`: inline query input wired to `session.finder.find`/`clear`.
- [x] **Desktop mode per tab** (`Working`) — `CommandSheet.kt:444-451` & `GeckoEngine.kt:460-466`: toggles `USER_AGENT_MODE_DESKTOP`/`MOBILE` and reloads.
- [~] **Custom error page & crash recovery** (`Partial`, `unverified on device`) — `GeckoEngine.kt:348-431`: `onLoadError` HTML data URI + `recoverFromKillOrCrash()`, no retry button or offline detection.
- [ ] **SurfaceView rendering backend** (`Placeholder` / `Missing` -> `RM-01`) — `GeckoEngine.kt:141`: currently uses `BACKEND_TEXTURE_VIEW` instead of `BACKEND_SURFACE_VIEW` + snapshot blur; `EtchedTheme`/backdrop guardrails target `SurfaceView`.

## 2. Tabs and sessions
- [x] **Lazy tab snapshot & disk persistence** (`Working`) — `TabManager.kt:70-107`, `TabStore.kt:21-200`, `TabStoreTest.kt`: `tabs.json` + per-tab `<id>.state`, active tab only opened on launch.
- [x] **Stack / Grid / List tab switcher + live search** (`Working`, List `unverified on device`) — `TabSwitcherScreen.kt`: Stack (swipe-to-dismiss), 2-column Grid, compact List (swipe-to-dismiss); in-switcher Stack/Grid/List toggle persisted to `tabLayout`; page behind switcher blurred (`Modifier.blur`, `EtchedBrowserShell.kt`); start-page tabs show a "Start page" preview instead of a blank capture; search filter, 64dp bottom dock.
- [x] **Idle tab archiving** (`Working`, `unverified on device`) — `TabManager.kt:278-314` & `MainActivity.kt:304`: archives non-pinned, non-private tabs older than `archiveAfterHours` on `onStop`.
- [x] **WebP 960px thumbnail store** (`Working`) — `ThumbnailStore.kt:20-108`: async top-cropped 960px `thumbs_v2` WebP write + LRU cache.
- [ ] **Tab pinning UI** (`Missing` -> `RM-02`) — `Models.kt:11` & `TabManager.kt:284`: `TabRecord.pinned` is persisted and respected by archiver, but no UI toggle exists to pin a tab.

## 3. Reopen / undo
- [x] **Tier 1 close + 6s Undo banner** (`Working`) — `TabManager.kt:171-225` & `EtchedBrowserShell.kt:198-224`: detaches session for 6000ms with instant re-attach Undo.
- [x] **Tier 2 closed-tab ring buffer & Reopen** (`Working`) — `TabManager.kt:230-276` & `TabStore.kt:80-98`: persists up to 25 closed tabs (`closed.json`) + `sessionState`; accessible via pill long-press, Command Sheet, and Switcher.

## 4. Menu and shell
- [x] **4-pill floating bottom bar & gestures** (`Working`) — `FloatingPillBar.kt:69-366`: `[+]`, URL/search pill with perimeter comet + horizontal/vertical swipes, `[count]`, `[⋮]`.
- [x] **Frosted Command Sheet (4x2 tiles + 6-button dock)** (`Working`) — `CommandSheet.kt:73-500`: copy-link header, shield chip, 4x2 Solar BoldDuotone tiles, 64dp Solar Linear dock, spring open & velocity drag dismiss.
- [x] **Frosted Omnibox overlay** (`Working`) — `OmniboxOverlay.kt:63-276`: search engine pill, URL/search input, filtered history suggestions.
- [x] **Start page & onboarding** (`Working`, `unverified on device`) — `SecondaryScreens.kt` `StartPage`/`OnboardingScreen`: greeting, search field, 8 shortcuts (bookmarks + recent history, one per host), 3 recently-closed rows, private-tab notice, extensions chip; first launch opens the start page; onboarding uBlock row shows Installing/Installed/Retry.

## 5. Extensions
- [x] **uBlock Origin one-tap & signed `.xpi` install** (`Working`, `unverified on device`) — `GeckoExtensionsManager.kt:184-211` & `ExtensionsScreen.kt:102-195`: installs from AMO latest URL or custom `.xpi` URL with install prompt dialog.
- [x] **Extension enable / disable / private / pin / uninstall / update** (`Working`, `unverified on device`) — `GeckoExtensionsManager.kt:213-246` & `ExtensionsScreen.kt:218-288`.
- [~] **Extension browser-action popup & dot badge** (`Partial`, `unverified on device`) — `GeckoExtensionsManager.kt:97-153` & `EtchedBrowserShell.kt:411-439`: popup sheet + `tertiary` dock dot wired, but `pinnedIds`/`privateAllowedIds` live only in memory (`GeckoExtensionsManager.kt:35-36`) and reset on cold start (`RM-04`).

## 6. Privacy and blocking
- [x] **Private tabs (no disk persistence)** (`Working`) — `TabManager.kt:188-192` & `TabStore.kt:43,84`: private tabs excluded from `tabs.json`, `closed.json`, thumbnails, and history DB.
- [x] **Tracking Protection levels (Off / Standard / Strict)** (`Working`) — `GeckoEngine.kt:96-104` & `SettingsScreen.kt:492-502`.
- [x] **HTTPS-Only mode** (`Working`) — `GeckoEngine.kt:106-110` & `SettingsScreen.kt:505-511`.
- [~] **Global Privacy Control (GPC)** (`Partial` -> `RM-09`) — `GeckoEngine.kt:195`: hardcoded `true` at runtime start; Settings switch is disabled placeholder (`SettingsScreen.kt:513`).

## 7. Settings
- [x] **Live Material You role theme, 9 presets, glass intensity & search** (`Working`) — `EtchedTheme.kt`, `SettingsScaffold.kt`, `SettingsScreen.kt`: Hero Preview, cross-page search, segmented chips, glass bottom-sheet pickers, `uiMode` + `WallpaperManager` refresh.
- [ ] **Toolbar position (Top/Bottom)** (`Placeholder` -> `RM-12`) — `SettingsScreen.kt:465`: disabled `"Soon"` segmented control.
- [ ] **Tabs & startup advanced prefs (Restore, History size, New tab, Undo window)** (`Placeholder` -> `RM-13..RM-16`) — `SettingsScreen.kt:544-580`: disabled `"Soon"` controls; hardcoded `TabStore.MAX_CLOSED = 25`, `UNDO_WINDOW_MS = 6000L`.
- [ ] **Search suggestions & custom search engine** (`Placeholder` -> `RM-17..RM-18`) — `SettingsScreen.kt:610-627`: disabled `"Soon"` controls.
- [ ] **Advanced prefs (Default Desktop, Force Dark, Text Zoom, Debug overlay)** (`Placeholder` -> `RM-19..RM-22`) — `SettingsScreen.kt:748-785`: disabled `"Soon"` controls.

## 8. Downloads
- [~] **In-session download event capture** (`Partial` -> `RM-03`) — `MainActivity.kt:78-86` & `GeckoEngine.kt:343-346`: records `DownloadRecord` in memory only (`completed = false`), never hands off to Android `DownloadManager` or saves files to disk.
- [ ] **Download location & "Ask each time" settings** (`Placeholder` -> `RM-03`) — `SettingsScreen.kt:692-708`: disabled `"Soon"` controls.

## 9. History and bookmarks
- [x] **SQLite bookmarks & history store** (`Working`) — `HistoryBookmarkDb.kt:16-84`: async `etched_places.db`, add/remove/check bookmarks, record visits, Command Sheet sub-drawers.
- [ ] **Bookmark folders / edit / search & history item delete** (`Missing` -> `RM-05`) — `HistoryBookmarkDb.kt` & `CommandSheet.kt`: flat list only, no edit or single-item delete.

## 10. Data and storage
- [x] **Clear browsing data (History, Cache, Cookies, Site Data, Site Settings)** (`Working`, `unverified on device`) — `GeckoEngine.kt:74-93` & `SettingsScreen.kt:660-740`: async cache size + `StorageController.clearData` + SQLite history wipe.
- [ ] **Clear-data time range selector** (`Placeholder` -> `RM-10`) — `SettingsScreen.kt:673`: disabled `"Soon"` row.
- [ ] **Per-site permissions management (Camera, Mic, Location, Notifications)** (`Placeholder` -> `RM-08`) — `SecondaryScreens.kt:173` & `SettingsScreen.kt:726`: empty click / disabled `"Soon"` rows; no `GeckoSession.PermissionDelegate`.

## 11. Platform integration
- [x] **HTTP/HTTPS VIEW intent & Android Share sheet** (`Working`) — `AndroidManifest.xml:23-29` & `MainActivity.kt:173-180,257-262`.
- [x] **Default browser system settings shortcut** (`Working`) — `SettingsScreen.kt:283-287`: launches `ACTION_MANAGE_DEFAULT_APPS_SETTINGS`.
- [ ] **Media playback / Picture-in-Picture / Autofill** (`Missing` -> `RM-06`, `RM-07`) — No `GeckoSession.MediaSessionDelegate`, PiP, or `Autofill` wiring in `GeckoEngine.kt` or `AndroidManifest.xml`.

## 12. Performance
- [x] **Shell-first startup & deferred engine init** (`Working`) — `MainActivity.kt:237-249`: attaches `GeckoEngine.start()` after `OnPreDrawListener` + `Trace` sections (`etched.shell`, `etched.engine`, `etched.tab.restore`, `etched.tab.reopen`).
- [x] **Off-thread 1/4-scale blur, spring motion & release gfxinfo verified** (`Working`) — `MainActivity.kt:277-315`, `MotionTokens.kt`, `ui-diagnosis.md`: release jank `4.60%` (`p99 32ms`), `animator_duration_scale == 0` respected.

## 13. Accessibility
- [x] **48dp touch targets, content descriptions, TalkBack toggle states & WCAG ContrastTest** (`Working`) — `CommandSheet.kt`, `SettingsScaffold.kt`, `ContrastTest.kt`: all Rose/Teal/Violet light+dark pairs pass >= 4.5:1 text and >= 3.0:1 icons.

## 14. Testing and CI
- [x] **Unit test suites (`:engine-api`, `:browser`, `:core-ui`)** (`Working`) — `UrlParserTest`, `TabStoreTest`, `ContrastTest`, `EtchedThemeTest`, `EtchedBoundaryTest` all pass.
- [ ] **Instrumented UI / macrobenchmark & CI workflow** (`Missing` -> `RM-11`) — No `androidTest` or `.github/workflows/` in repo.

## Summary Counts
| Status | Count |
|---|---:|
| Working (`[x]`) | 25 |
| Partial (`[~]`) | 4 |
| Placeholder (`[ ]` with UI) | 9 |
| Missing (`[ ]` no UI) | 4 |
| **Total** | **42** |
