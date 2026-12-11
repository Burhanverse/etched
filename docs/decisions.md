# Etched Architecture & Kickoff Decisions

## 1. Owner Decisions (Blueprint §11)
1. **Core integration:** Fork `aerium-browser/aerium-browser-core` to `Burhanverse/aerium-browser-core` with a `etched-ci` branch for CI plumbing (`build.sh` package/label/provider parameterization + workflow), keeping `engine/core.pin` pinned to upstream commit `295b607ca14f74e02abff1947b2017429c02a9bb` (`160.0.8195.35`).
2. **License:** `GPL-3.0-only` for all Etched code.
3. **Application ID:** `com.etched.browser` (harness uses `com.etched.browser.harness`).
4. **Release gate:** Hold `v1.0` release until the **Tier B** floating glass pill is implemented.
5. **UI Stack (U1):** Plain Android Views in pure Java 17 (no Jetpack Compose, no AppCompat/Material runtime dependencies in `ui/`), ensuring clean compilation inside Chromium's GN build.

## 2. Concept Mockups (`concepts/`) Translation Table

| Concept Sheet | Etched Surface / Component | Kept Design Elements | Excluded / Adapted |
|---|---|---|---|
| `IMG_20261211_120424_989.jpg` | `FloatingPillBar`, `Slot.NEW_TAB`, `Slot.MENU` | Bottom floating pill (tabs count, domain + blocking indicator + overflow, `+`), command sheet with `< > domain reload`, 3 quick pills, list items, Night Shade, Page Zoom `- 100% +`, Desktop Site | Dropped "Translate" unless core exposes a translate path; added Extensions quick pill (`ExtensionsApi`) |
| `IMG_20261211_120422_031.jpg` | `Slot.TAB_SWITCHER` | "Tabs" header, overflow menu (Archive, New Private Tab, Close All Tabs, Settings), Stack/Grid cards, Private mode empty state, bottom dock (Private toggle, "Search Tabs", `+`) | Renamed "Incognito" / core `aerogel` to **Private** everywhere |
| `IMG_20261211_120419_766.jpg` | `Slot.SETTINGS` (Main + Appearance) | Pastel canvas, grouped white/translucent rounded cards, colorful rounded-square icon badges, 9 accent color dots, Glass/Classic, System/Light/Dark, Stack/Grid | Dropped *Browse for Me*, *Pinch to Summarize*, and *Share anonymous usage stats* (RULE-04) |
| `IMG_20261211_120417_047.jpg` | `Slot.SETTINGS` (Site Settings, Default Browser) | Blocking & tracker toggles, Filter Lists, Night Shade, Swipe to Navigate, Collapse Bottom Bar | Replaced "Ardia" with **Etched**; blocking mapped to core privacy presets + uBlock Origin (`ExtensionsApi`) |
| `IMG_20261211_120414_676.jpg` | `Slot.CLEAR_DATA`, Search Engine, Archive picker | Time range selector, History/Cache/Cookies toggles, destructive Clear Data button, Search Engine list, Archive Inactive Tabs timing | Wired to `BrowsingDataApi` and `TabArchiveApi` |
| `IMG_20261211_120410_844.jpg` | `Slot.SETTINGS` (About) | Centered app icon, name/version, grouped info rows, Open Source Licenses | Replaced Ardia links/AI screens with Etched, "Based on Aerium core", Solar Icons CC BY 4.0, GPL-3.0-only |
| `IMG_20261211_120427_229.jpg` | `Slot.ONBOARDING` | 4-step onboarding: Welcome, Privacy/Blocking, Default Browser, Gesture Cheatsheet | Removed anonymous usage stats toggle (RULE-04); added uBlock Origin extension note |

## 3. `ServiceImpl` Bridge Shim (U5 + RULE-03)
Chromium's `ServiceLoaderUtil` discovers `UiProvider` implementations annotated with `@org.chromium.build.annotations.ServiceImpl(UiProvider.class)`.
To keep `ui/` free of `org.chromium.*` imports (RULE-03):
- `ui/` defines `com.etched.browser.ui.EtchedUiProvider` (pure Java + `com.aeriumbrowser.android.api.*`).
- `engine/bridge/` defines `com.etched.browser.bridge.EtchedUiService extends EtchedUiProvider` annotated with `@ServiceImpl(UiProvider.class)`.
- `engine/args.gn` sets `aerium_ui_java = "//etched/bridge:etched_ui_java"`.
