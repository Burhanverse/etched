# Etched Roadmap (`ROADMAP.md`)

Ordered by user value and technical risk: finish partial core flows, performance/blur architecture, and extensions persistence before adding new features.

## Phase 1: Now (Core Completeness, Speed & Extensions)

- **`RM-01` — SurfaceView GeckoView backend + snapshot-only blur**
  - **Effort:** M | **Deps:** none | **Closes:** `FEATURES.md` §1 (SurfaceView rendering backend)
  - **Acceptance criteria:** `GeckoEngine` uses `BACKEND_SURFACE_VIEW`; background/resume never renders black; overlays use snapshot blur with zero `TextureView` overhead; release `gfxinfo` jank <= `4.6%`.
- **`RM-03` — Real Android `DownloadManager` integration + persistence**
  - **Effort:** M | **Deps:** none | **Closes:** `FEATURES.md` §8 (In-session download capture, Download location, Ask each time)
  - **Acceptance criteria:** `onExternalResponse` enqueues real downloads via `DownloadManager` (or custom SAF URI), tracks completion/progress in `downloads` list, and enables Downloads settings controls.
- **`RM-04` — Persist extension pin & private-browsing preferences**
  - **Effort:** S | **Deps:** none | **Closes:** `FEATURES.md` §5 (Extension popup/dot badge persistence)
  - **Acceptance criteria:** `pinnedIds` and `privateAllowedIds` survive cold start (`SharedPreferences`/JSON), re-sync with `WebExtensionController.setAllowedInPrivateBrowsing`, and unit test verifies round-trip.
- **`RM-08` — Per-site `PermissionDelegate` (Camera, Mic, Location, Notifications)**
  - **Effort:** M | **Deps:** none | **Closes:** `FEATURES.md` §10 (Per-site permissions management)
  - **Acceptance criteria:** Sites requesting camera/mic/location/notifications show an Etched glass prompt; decisions persist per origin and are editable in `Site Settings`.
- **`RM-09` — Wire Global Privacy Control (GPC) setting to `GeckoRuntimeSettings`**
  - **Effort:** S | **Deps:** none | **Closes:** `FEATURES.md` §6 (Global Privacy Control)
  - **Acceptance criteria:** `BrowserSettings.gpcEnabled` persists, updates `GeckoRuntimeSettings.globalPrivacyControlEnabled`, and unlocks the Privacy & Security switch.

## Phase 2: Next (Everyday Browser Ergonomics)

- **`RM-02` — Tab pinning UI & archive exclusion**
  - **Effort:** S | **Deps:** none | **Closes:** `FEATURES.md` §2 (Tab pinning UI)
  - **Acceptance criteria:** Long-pressing a tab card in `TabSwitcherScreen` pins/unpins it; pinned tabs show a Solar badge and are never archived by `archiveIdleTabsNow()`.
- **`RM-05` — Bookmark editing, search & single-item history deletion**
  - **Effort:** S | **Deps:** none | **Closes:** `FEATURES.md` §9 (Bookmark/history management)
  - **Acceptance criteria:** Users can search/delete individual bookmarks and history entries in Command Sheet sub-drawers with immediate SQLite + UI update.
- **`RM-10` — Time-range clear browsing data**
  - **Effort:** S | **Deps:** none | **Closes:** `FEATURES.md` §10 (Clear-data time range selector)
  - **Acceptance criteria:** `Data & storage` offers Last hour / 24h / 7d / All time and passes `clearDataFrom` / filtered SQLite deletes accordingly.
- **`RM-11` — GitHub Actions CI + instrumented smoke tests**
  - **Effort:** M | **Deps:** none | **Closes:** `FEATURES.md` §14 (CI workflow & instrumented tests)
  - **Acceptance criteria:** CI runs `:engine-api:test :browser:testDebugUnitTest :core-ui:testDebugUnitTest` and builds `:app:assembleRelease` on every PR.
- **`RM-13`..`RM-16` — Configurable Tabs & Startup preferences**
  - **Effort:** S | **Deps:** none | **Closes:** `FEATURES.md` §7 (Restore on launch, Closed-tab history size, New tab behavior, Undo window)
  - **Acceptance criteria:** All 4 `Tabs & startup` controls persist in `BrowserSettingsStore` and govern `TabManager` (`MAX_CLOSED`, `UNDO_WINDOW_MS`, startup tab, new-tab URL).
- **`RM-19`..`RM-21` — Default Desktop mode, Force Dark web content & Text Zoom**
  - **Effort:** M | **Deps:** none | **Closes:** `FEATURES.md` §7 (Advanced prefs)
  - **Acceptance criteria:** New tabs inherit default desktop UA; Force Dark applies `prefers-color-scheme`/CSS override; Text Zoom slider scales GeckoView font factor (`75%..200%`).

## Phase 3: Later (Platform & Polish)

- **`RM-06` — Picture-in-Picture & MediaSession controls** (`Effort: M`, closes §11)
  - **Acceptance criteria:** Playing video triggers Android PiP on Home/Recents and notification media controls.
- **`RM-07` — Android Autofill & credential manager bridge** (`Effort: M`, closes §11)
  - **Acceptance criteria:** `GeckoSession.Autofill` delegates populate Android Autofill views cleanly.
- **`RM-12` — Top / Bottom FloatingPillBar position toggle** (`Effort: M`, closes §7)
  - **Acceptance criteria:** Selecting Top moves `FloatingPillBar` below status bar and flips Command Sheet / Omnibox anchor cleanly.
- **`RM-17` & `RM-18` — Live Search Suggestions & Custom Search Engine** (`Effort: M`, closes §7)
  - **Acceptance criteria:** Omnibox supports opt-in search suggestions and user-defined `{q}` templates.
- **`RM-22` — In-app FPS / memory debug overlay** (`Effort: S`, closes §7)
  - **Acceptance criteria:** Toggling Debug Info Overlay displays live frame time & active Gecko session count without layout jank.

## Known Unverified Assumptions (Device Verification Needed)
1. Live AMO `latest.xpi` download + WebExtension popup rendering (`uBlock Origin`) has only been verified with `FakeEngine` in `:harness`, not end-to-end on physical phone network.
2. `GeckoSession.finder.find()` visual highlight and `StorageController.clearData()` completion timing under heavy cache have not been verified on device.
3. Tab switcher backdrop `Modifier.blur` over the live `TextureView` GeckoView: frame cost while the switcher is open is unmeasured; re-check under `RM-01` (a `SurfaceView` backend will not be blurred by `RenderEffect`, so switch to snapshot blur there).
4. `GeckoEngine.onActivityResume()` black-screen recovery on `BACKEND_TEXTURE_VIEW` vs `BACKEND_SURFACE_VIEW` needs multi-minute backgrounding verification on Android 17 (`00323662L001973`).
