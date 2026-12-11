# Etched: Project Blueprint (v3, Aerium core)

An Android browser with a Material You frosted-glass UI and Solar icons, built on **Aerium core** (Chromium + patches, with real Chrome Web Store extension support, including Manifest V2 uBlock Origin). Etched supplies the UI layer and its own Chromium patches. It does not ship the Aerium UI.

> **What changed from v2:** WebView, Brave extraction and GeckoView are dropped. The engine is `aerium-browser/aerium-browser-core`. The earlier "free runners can't build Chromium" claim was too strong: that repo builds Chromium on free GitHub runners using chained, resumable jobs. The earlier "no extensions on Blink" claim no longer applies either.
>
> **Evidence base:** I read the upstream repo at commit `295b607` (2026-12-09), shallow clone. I did **not** build it or run its APK. Anything labelled *Unverified* must be settled in Phase 0.

---

## 1. Vision

- Fast, private, beautiful browser: bottom floating glass pill, grid/stack tab switcher, auto-archive of idle tabs, grouped translucent settings, Material You (Monet), Solar icons.
- **Extensions are now in scope** (they come from the core): install from the Chrome Web Store, pinned toolbar actions, popups that fit a phone.
- Blocking comes from extensions (uBlock Origin / uBlock Origin Lite) plus the core's privacy presets. There is no Brave Shields.
- Non-goals (v1): sync, built-in AI, wallet/crypto, tablet polish, iOS, x86 builds.

---

## 2. Foundation: what Aerium core actually is (verified from the repo)

| Fact | Detail |
|---|---|
| Engine | Chromium **160.0.8195.35**, pinned in `chromium.pin`; official build, PGO phase 2, arm64 |
| Method | 47 patches onto upstream Chromium source (no intermediate browser fork); `build.sh` fetches, patches, compiles |
| License | Core code **GPL-3.0-only**; Chromium stays BSD; name/logo/app id are trademarked and **not licensed** (see NOTICE) |
| Extensions | Chrome Web Store, `.crx`, unpacked from storage; MV2 supported (patches 0008-0013) |
| Privacy | Google background services off, canvas/layout noise, GPC, client-hint reduction, referrer control, tracking params stripped |
| UI contract | `api/` (Java interfaces) + `bridge/` (engine side). A `UiProvider` is found by `ServiceLoaderUtil`; it is compiled into the APK through the GN arg `aerium_ui_java` |
| Build CI | `build.yml`: chained jobs of 350 min each on `ubuntu-24.04` free runners, resumable from a saved build tree; `upstream-watch.yml` checks for new Chromium stable daily |
| Health | ~140 stars, small team working in spare time, one main committer |

### 2.1 The UI contract (`api/`)
`AeriumCore` exposes: `settings()`, `tabs()`, `navigation()`, `browsingData()`, `extensions()`, `sites()`, `prefs()`, `actions()`, `webApps()`.

`UiProvider` provides: `attach(core)`, `surface(Slot)` returning a `SurfaceFactory` (a plain Android `View` built from `Context` + `SurfaceHost`), `branding()`, `toolbar()` (position TOP/BOTTOM + button list), `theme()` (`ThemeTokens`: background, surface, onSurface, accent, haze, cornerRadiusDp).

`Slot`: `SETTINGS, ONBOARDING, MENU, SITE_PANEL, NEW_TAB, TAB_SWITCHER, CLEAR_DATA`.

### 2.2 What the open core wires vs. what Etched must build
| Hook | Wired in open core? | Etched work |
|---|---|---|
| `SETTINGS` | Yes (patch 0016) | Build the surface |
| `SITE_PANEL` | Yes (0017) | Build the surface (replaces "Shields" panel) |
| `ONBOARDING` | Yes (0019) | Build the surface |
| `MENU` | Yes (0020, `MenuSurface`) | Build the command sheet |
| `NEW_TAB` | Header only (0021) | Build header; page body stays Chromium's unless patched |
| `TAB_SWITCHER` | **Declared, no consumer** | Write a Chromium patch that hosts it |
| `CLEAR_DATA` | **Declared, no consumer** | Patch + surface |
| `toolbar()`, `theme()`, `branding()` | **No consumer found in the open repo** | Write patches that read them (Aerium's private UI repo presumably does this) |
| Floating pill / omnibox overlay | Not in the API at all | Patches to Chromium's browser controls |

**Consequence:** screens 2 and 4 are mostly "implement a View". Screens 1 and 3 need our own Chromium patches. That is the real cost of this plan.

### 2.3 What the API does not expose (gap list)
Not present in `api/`: bookmarks, history, downloads, tab thumbnails (only `favicon`), per-tab blocked count, find-in-page, page zoom, translate, force-dark, share. Chromium has all of these internally. Etched adds them as **additive** bridge interfaces in our own repo, never by editing core files.

---

## 3. Architecture

```text
aerium-browser-core  (upstream, pinned fork)     Chromium 160 + 47 patches, api/, bridge/
        │  AERIUM_UI_DIR=<etched repo>
etched/  (our repo, GPL-3.0-only)
├── engine/                 # the contract build.sh reads from AERIUM_UI_DIR
│   ├── patches/            # OUR Chromium patches, one feature each
│   ├── apply.sh            # copies ui/ into the tree, applies patches
│   ├── refresh.sh          # re-bases patches on a new Chromium
│   ├── args.gn             # overrides: aerium_ui_java, package id, etc.
│   └── google_known.txt
├── ui/
│   ├── core-ui/            # theme, GlassSurface, SolarIcons
│   ├── surfaces/           # one factory per Slot
│   └── EtchedUiProvider    # registered for ServiceLoader
├── api-ext/                # additive interfaces for the gap list (Section 2.3)
├── harness/                # standalone Gradle app + FakeAeriumCore for fast UI iteration
└── .agent/  .github/  docs/
```

`build.sh` reads these paths from `AERIUM_UI_DIR/engine/` (apply, refresh, args.gn, google_known, patches). Our `engine/args.gn` overrides keys such as `aerium_ui_java` and `chrome_public_manifest_package`.

---

## 4. Rules (`.agent/rules/repo-rules.md`)

1. **RULE-01 Minimal diff against core.** Never edit files under `aerium-browser-core` directly except in a pinned fork for CI plumbing. All Chromium changes are patches in `engine/patches/`, one feature per patch, named like core's.
2. **RULE-02 No APK patching.** No apktool/smali. Everything compiles through the Chromium GN build.
3. **RULE-03 UI boundary.** `ui/` may import only `com.aeriumbrowser.android.api.*` and `api-ext`. It must not import `org.chromium.*`. Chromium internals are touched only in `engine/patches/` and bridge code.
4. **RULE-04 Bloat stripping.** No sponsored content, promos, telemetry beyond opt-in crash reports, AI wrappers, wallet.
5. **RULE-05 Material You + glass.** No hardcoded surface/text colors outside `ThemeTokens` mapping. Glass overlays use `GlassSurface` (tint 66-78% alpha, 1dp rim of outlineVariant at 25%).
6. **RULE-06 Unified icons.** Solar only (Bold Duotone primary, Linear compact). Typed `SolarIcons` registry.
7. **RULE-07 Blur safety.** Never assume the web view is blurrable. Every glass surface has a solid-tint fallback.
8. **RULE-08 Branding.** Never use the Aerium name, logo, "Aerium Guard", or app id `com.aeriumbrowser.android`. App id `com.etched.browser`; Chromium manifest package overridden. Say "based on Aerium core" in About.
9. **RULE-09 License.** Etched's UI is linked into a GPL-3.0 combined work: publish Etched source with every release under GPL-3.0-only. Record third-party assets in `LICENSES.md`. *(Not legal advice.)*
10. **RULE-10 Security cadence.** Never be more than 14 days behind Aerium's pinned Chromium stable. Pin core by commit + checksum.
11. **RULE-11 Accessibility.** Content descriptions, 48dp targets, 4.5:1 contrast with automatic tint increase.
12. **RULE-12 CI honesty.** A phase is done only when the CI-built APK installs and the demo works on a real device.

---

## 5. UI specification mapped to slots

### 5.1 Toolbar and floating pill (Screen 1): custom patches
- **Tier A (cheap, ships first):** stock Chromium toolbar at `BOTTOM` via `ToolbarSpec`, themed with `ThemeTokens`. Needs the missing consumers for `toolbar()`/`theme()`.
- **Tier B (target):** floating glass pill: left = blocking indicator, center = domain/search, right = tab count + overflow; swipe left/right switch tabs, up opens switcher, down opens command sheet. Implemented as an overlay hosted by a patch to Chromium's browser controls, with the pill itself written as an Etched View.
- Gestures only on the pill, never on web content; every gesture has a tap equivalent.
- *Unverified:* whether Chromium's browser-controls layout lets an overlay float without resizing the viewport. Phase 0 spike.

### 5.2 Command sheet (Screen 2): `MENU` slot
- Built from `MenuHost` (`item(id)`, `select(id)`) so Chromium's menu actions keep working; extra tiles use `TabsApi.setDesktopSite`, `ActionsApi.run`, `SitesApi`, and the `api-ext` interfaces for zoom, find, force-dark, share.
- Tiles: Blocking, Desktop Site, Night Shade, Zoom, Find, Extensions. Bottom chips: Bookmarks, History, Downloads, Settings.
- "Translate" is dropped unless a translate path exists in the core (*Unverified*).

### 5.3 Tab switcher and archive (Screen 3): `TAB_SWITCHER` slot + patch
- Grid and stack layouts; swipe to close; bottom dock (private mode, search tabs, new tab).
- Data from `TabsApi` (`list`, `observe`, `select`, `close`, `move`, `favicon`). **Thumbnails need an `api-ext` addition.**
- Archive: idle tabs (URL, title, favicon, scroll, thumbnail) stored in our own SQLite file (no Room inside the Chromium build) and the live tab closed. Private tabs are never archived.
- The core calls private tabs "Aerogel"; Etched's UI labels them **Private**.

### 5.4 Settings (Screen 4): `SETTINGS` slot
Grouped cards: Appearance (Material You source, glass intensity, theme, tab style), Privacy (guard presets via `PrefsApi`, referrer/WebRTC via `CoreSettings`, clear data via `BrowsingDataApi`), Extensions (`ExtensionsApi`: list, enable, pin, remove, install `.crx`, open options), Browsing (search engine, archive timing, toolbar buttons and position), About (engine version, licenses, "based on Aerium core").

### 5.5 Other slots
`ONBOARDING` (search engine, optional uBlock install, default browser, Material You preview), `SITE_PANEL` (per-site permissions via `SitesApi`, clear site data, usage), `NEW_TAB` header, `CLEAR_DATA`.

### 5.6 Glass technique
`graphicsLayer { renderEffect }` blurs a layer's own content, not what is behind it. Use a backdrop-blur approach where the content is capturable, else a solid tint. **Chrome Android composites web content in its own surface, so blurring live pages is not assumed.** Fallback order: (1) real backdrop blur if Phase 0 proves it, (2) blur of a snapshot taken when an overlay opens, (3) solid `surfaceContainerHigh` at 92%.

### 5.7 Icons
Solar Icon Set (480 Design) is CC BY 4.0: attribution required in About and `LICENSES.md`.

---

## 6. Technical unknowns that decide the project

| # | Unknown | Why it matters | Phase 0 test |
|---|---|---|---|
| U1 | Can the UI be Compose/Kotlin inside Chromium's GN build? | Chromium's Android build is Java-first; Compose needs Kotlin + AndroidX versions that may conflict with Chromium's pinned androidx | Build a one-screen Compose surface into the `SETTINGS` slot. If it fails, UI is **Views (Java/Kotlin without Compose)** |
| U2 | Can a floating overlay sit over the web viewport without relayout? | Decides Tier B pill | Prototype patch to browser controls |
| U3 | Can web content be backdrop-blurred? | Decides glass fidelity | Measure fps on a mid-range device |
| U4 | Free-runner build of our fork | Validates entire delivery model | Run upstream `build.yml` on our fork; record wall time and resume behavior |
| U5 | How `ServiceLoader` registration survives R8 | Our provider must be kept | Check R8 mapping (core's `build.sh` checks for Aerium's class name; adapt the check to ours) |
| U6 | Chromium bump cost for our patches | Maintenance | Rebase onto next stable using `refresh.py`; count conflicts |

**Fallback for U1:** if Compose is not feasible, keep the design system in plain Views with a small custom drawing layer. A standalone Compose `harness/` can still be used for design iteration, but production code would be Views.

---

## 7. Roadmap

- **Phase 0, Feasibility spike (1-2 weeks).** Fork core. U4 first (stock APK from CI on our fork). Then U1, U5 (hello `UiProvider` in `SETTINGS`), U2, U3. Write `docs/spike-report.md`. **Go/no-go.**
- **Phase 1, Scaffold.** Repo layout, `engine/` contract, CI that builds with `AERIUM_UI_DIR`, harness + `FakeAeriumCore`, license files, rebranding (app id, name, icon).
- **Phase 2, Design system.** Theme mapping to `ThemeTokens`, `GlassSurface`, Solar pipeline, gallery in the harness.
- **Phase 3, Wired slots.** Settings, onboarding, site panel, command sheet, new-tab header.
- **Phase 4, Chromium patches.** Toolbar/theme/branding consumers (Tier A), tab switcher + archive, `CLEAR_DATA`.
- **Phase 5, API gaps.** Bookmarks, history, downloads, thumbnails, zoom, find, force-dark, share.
- **Phase 6, Floating pill (Tier B)** and gestures.
- **Phase 7, Polish.** Accessibility audit, performance, startup, R8, release signing.
- **Phase 8, Release + upkeep.** GitHub Releases for Obtainium, upstream-watch for new Chromium, patch refresh routine every stable bump.

---

## 8. Testing and quality
- Harness UI tests against `FakeAeriumCore`; screenshot tests (light/dark/private, blur on/off).
- On-device smoke tests of the CI-built APK each release: install, search, tabs, extension install, private mode, clear data.
- Perf: cold start, tab-switcher jank, memory with 20 tabs, extension popup open time.
- Security: URL display (registrable domain), no auto-launch of `intent:` links, signature fingerprint published, release checks (the core already scans APKs with Exodus and VirusTotal; reuse the workflow).
- Device matrix: one low-end (4 GB), one mid, one Pixel on current Android.

---

## 9. Risk register

| Risk | Likelihood | Impact | Mitigation |
|---|---|---|---|
| Compose cannot be hosted in the Chromium build | Med | Med | Views fallback (U1) |
| Pill/tab-switcher patches break on each Chromium bump | High | High | Few, small patches; refresh tooling; budget time per bump |
| Upstream core is a small hobby project and stalls | Med | High | Pin and fork; keep our diff additive; be prepared to track Chromium ourselves |
| Build takes many hours; slow UI iteration | High | Med | Harness for UI work; build only to verify |
| GPL obligations ignored | Low | High | RULE-09; publish source with each release |
| Trademark misuse | Low | High | RULE-08 |
| Live-web blur not possible | Med | Low | Snapshot/solid fallbacks |
| Free-runner build failures/quotas | Med | Med | Resume support from core; self-hosted runner as backup |

---

## 10. Definition of done (v1.0)
- Installs and updates via GitHub Releases/Obtainium; signing fingerprint published.
- Extensions install from the Chrome Web Store and run (uBlock Origin verified).
- All seven slots plus pill and tab switcher implemented, with glass fallbacks verified.
- No Aerium branding anywhere; "based on Aerium core" in About; full source published.
- Never more than 14 days behind core's Chromium pin.
- Accessibility audit passed.

---

## 11. Decisions needed from the owner
1. Fork or pin: fork `aerium-browser-core` (recommended) or submodule at a pinned commit?
2. License: GPL-3.0-only for Etched (required if shipped in the same APK as the core).
3. Final app id and signing key plan (`com.etched.browser`).
4. Ship Tier A toolbar first, or hold the release for the floating pill?
