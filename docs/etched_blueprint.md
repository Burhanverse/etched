# Etched: Project Blueprint (v4, Gecko)

An Android browser built on **GeckoView** (Mozilla's embeddable Firefox engine) with Etched's own Material You frosted-glass UI, Solar icons, and a performance-first shell: instant first paint, lazy tab restore, fast tab reopening.

> **What changed from v3:** Chromium and Aerium core are dropped. Etched is now an ordinary Android app that depends on a published library. There is no engine build, no Chromium patches and no `AERIUM_UI_DIR` contract. The three hardest items in v3 (floating pill, tab switcher, toolbar hooks) were Chromium patches. They are now plain Views in our own Activity.
>
> **Evidence labels:** *Verified* = checked this session against Mozilla docs/blog. *Unverified* = from memory or inference; each one has a Phase 0 test in Section 9. Nothing here has been built or measured on a device yet.

---

## 1. Vision and goals

- Firefox-based mobile browser with a UI that is actually good: bottom floating glass pill, grid/stack tab switcher, auto-archive, grouped translucent settings, Material You, Solar icons.
- **Speed is the product.** Fast restore and instant tab reopening are designed in from the first version; numbers are tuned after the app works (Section 5).
- Extensions are in scope (uBlock Origin first).
- Non-goals (v1): built-in AI, wallet/crypto, tablet polish, iOS, building Gecko from source.

---

## 2. Engine: GeckoView

| Fact | Status |
|---|---|
| Distributed as a Gradle dependency: repository `https://maven.mozilla.org/maven2/`, artifact `org.mozilla.geckoview:geckoview-<channel>:<version>`; channels Stable, Beta, Nightly | Verified |
| Requires Java 17 source/target compatibility | Verified |
| Two engine builds exist: **Lite** (default `geckoview`) and **Omni** (= Lite + Glean telemetry built into `libxul`). Extensions work in both. Etched uses **Lite** (smaller, no Glean) | Verified (architecture doc) |
| Default view backend is `SurfaceView`; `TextureView` exists but is slower and uses more memory (triple-buffered) | Verified |
| Most APIs are expected on the UI thread, and Gecko synchronously waits for the UI thread when a page load starts | Verified |
| `GeckoRuntime` can be created only once per process; a `GeckoSession` is opened on it and attached to a `GeckoView` | Verified |
| License MPL-2.0 (file-level copyleft; Etched's own code may use any license) | Unverified here (well known; confirm in `LICENSES.md` work) |
| Firefox for Android supports an open extension ecosystem; 450+ extensions at the Dec 2023 launch, uBlock Origin among them. The catalog is curated, not "everything on AMO" | Verified (Mozilla blog) |
| Mozilla keeps Manifest V2 alongside V3 | Unverified (check at spike time) |

### 2.1 Honest trade-offs vs the Chromium plan
- **Cold start has a floor you don't control.** Gecko's own init (loading the engine library, starting the parent process) is Mozilla's code. Etched can hide it and avoid adding to it. It cannot make it shorter. This is why the speed plan below is built on perceived startup (UI first, engine behind it) plus lazy work.
- **APK size is large** (the engine library dominates). Expect tens of MB per ABI; measure in Phase 0. Ship arm64-only.
- **GeckoView is an engine, not a browser.** You must build: tab management, session persistence, downloads UI, permission prompts, file chooser, find-in-page UI, PiP, extension management and popups, autofill/password hooks, error pages. Mozilla's Android Components library (used by Fenix) has pieces for most of this. Using it speeds things up but adds startup weight and Mozilla's architecture. Etched's default is **raw GeckoView + small purpose-built components**, borrowing Fenix code as reference. Decide after the Phase 0 numbers (Section 11, Q2).
- **Web compatibility:** a few sites still assume Chromium. Gecko is mainstream enough that this is minor, but keep a "Request desktop site" and a per-site override.
- **Update treadmill:** GeckoView follows Firefox release cadence. Etched bumps a dependency version (small PR, run tests), not a patch set. This is far cheaper than rebasing Chromium patches.

### 2.2 Why this is easier than v3
| v3 problem | v4 status |
|---|---|
| Compose inside Chromium's GN build (U1) | Gone. Normal Gradle app; Compose allowed where it doesn't hurt startup |
| Floating pill needs browser-controls patch (U2) | Gone. A View over the GeckoView in our Activity |
| Tab switcher needs Chromium patch | Gone. Our own screen |
| Chromium build on free runners, day-long first build (U4) | Gone. App builds in minutes, locally or on CI |
| R8 vs ServiceLoader registration (U5) | Gone |
| Rebasing 47+ patches each Chromium release | Gone. Bump one dependency |
| GPL-3.0 forced by linking Aerium core | Gone (see 8) |

---

## 3. Architecture

```text
:app            Single Activity, shell (pill, tab strip/switcher host), navigation
:core-ui        EtchedTheme, GlassSurface, SolarIcons, FloatingPillBar, surfaces  (existing Views kit)
:browser        Tab model, session persistence, archive, closed-tab history, downloads controller
:engine-api     Pure Kotlin/Java interfaces the UI uses (TabsApi, NavigationApi, SettingsApi,
                ExtensionsApi, SitesApi, BrowsingDataApi, + Zoom/Find/ForceDark/Share/TabArchive)
:engine-gecko   GeckoRuntime holder, GeckoSession wrappers, delegates, WebExtensionController glue
:harness        Existing standalone app + FakeCore for UI iteration without an engine
```

Rules of dependency: `:core-ui` and `:app` talk only to `:engine-api`. Only `:engine-gecko` imports `org.mozilla.*`. A unit test enforces this (the existing boundary test is retargeted from `org.chromium.*` to `org.mozilla.*`).

### 3.1 UI toolkit decision
Keep the existing **Views** design system for the startup-critical shell (pill, tab strip, tab switcher, command sheet). Views avoid Compose's runtime/first-composition cost on the launch path. Compose is permitted only for secondary screens (settings, onboarding) if Macrobenchmark shows no startup regression with a Baseline Profile. One toolkit on the critical path, no mixing there.

---

## 4. What carries over from the Aerium-based scaffold

| Keep | Change | Discard |
|---|---|---|
| `ui/` design system: palette, theme, `GlassSurface`, `SolarIcons`, `FloatingPillBar` | Surface factories become plain screens/fragments, no `SurfaceFactory`/`Slot` indirection | `engine/` contract: `apply.sh`, `refresh.sh`, `args.gn`, `core.pin`, `google_known.txt` |
| `api-ext/` (Zoom, Find, ForceDark, Share, TabArchive) | Merge into `:engine-api` | `engine/bridge` (`EtchedUiService`, GN files) |
| `harness/` + `FakeAeriumCore` | Rename to `FakeEngine`; extend for Gecko-shaped events | The fork `burhancodes/aerium-browser-core`, `etched-ci` branch, spike workflow, `build.sh` edits |
| Concept sheets, Solar icons, branding, repo rules (RULE-03/05/06 etc.) | Rewrite engine-specific rules | `phase0-spike.md` U1/U2/U4/U5/U6 rows (replaced in Section 9) |
| Tests (`providesAllSevenScreens`, branding test) | Retarget | Hard-coded Aerium naming ("Aerogel" becomes "Private") |

**License note:** the harness stub contains 27 Aerium API files (GPL-3.0). If those interfaces stay in Etched, Etched stays GPL-3.0. If you want freedom to choose another license later, rewrite `:engine-api` from scratch (small; it is mostly your own shape anyway) and delete `harness/aerium-api-stub/`. Not legal advice.

---

## 5. Performance plan (the core of the project)

### 5.1 Build first, tune after
No baseline or measurement gate. The order is: get a working app, then tune by feel and by numbers when something is slow.

The one exception is architecture. The items in 5.2-5.4 (lazy restore, flat-file tab list, thumbnails off the main thread, shell before engine) are cheap if built in from day one and expensive to retrofit, so they are part of the first working version, not a later optimization.

Cheap prep that costs nothing now: wrap startup, restore and reopen in `Trace.beginSection` markers so tuning later has something to read. Profiling tools (Perfetto, Macrobenchmark, `am start -W`) are added when tuning starts, if at all.

### 5.2 Cold start
1. **Paint the shell before the engine exists.** On launch, draw the pill and the selected tab's **stored thumbnail** immediately. Create `GeckoRuntime` and attach the live view behind it; cross-fade when the first content frame arrives. This is the biggest perceived-speed win and is fully under Etched's control.
2. **Keep `Application.onCreate` nearly empty.** No dependency-injection graph, no analytics, no database open, no reflection scanning. Plain constructors and lazy holders.
3. **Start the engine right after the first frame is scheduled, not in `Application.onCreate`.** `GeckoRuntime.create` is once-per-process, most APIs expect the UI thread, and Gecko waits on the UI thread when a page load starts (all verified). So the shell paints first, then the runtime starts, and the UI thread stays idle until the first load. Try early init only if startup feels slow.
4. **Tab list from a flat file, not a database.** A compact binary/JSON snapshot of tab records (id, url, title, thumbnail path, session state path, last-active) read in one go on a background thread. SQLite (history, bookmarks, archive) opens lazily, never on the launch path.
5. **Settings from a small synchronous-safe store** (defaults baked in, real values applied after first frame) instead of blocking on DataStore at startup.
6. **Baseline Profile + Startup Profile** generated by a Macrobenchmark test and checked into the repo; R8 full mode; resource shrinking; no unused libraries.
7. **Release builds only for measurement.** Debug numbers are meaningless.

### 5.3 Tab restore and reopening
- **Lazy restore:** at launch only the *selected* tab becomes a live `GeckoSession`. Every other tab is a dormant record (url, title, thumbnail, saved session state) and becomes live when selected or when a prefetch rule fires (e.g., the neighbor tab after idle).
- **Persist session state per tab:** GeckoView exposes a serializable session state (history entries, scroll, form data) that can be saved and restored into a new session. *Unverified in detail:* exact API names and size per tab. Phase 0 verifies save, process-kill, restore, and measures cost.
- **Reopen closed tab, two tiers (the way Chromium feels fast):**
  1. **Undo window (a few seconds after close):** don't destroy the session. Detach it from the view and keep it alive in a "pending close" slot. Tapping Undo re-attaches it, so the page returns instantly with scroll, form data and playing state intact. When the timer ends (or memory is low), save its state and close it for real. As far as I know this is how Chrome's undo-close behaves; the same idea works with a detached `GeckoSession`.
  2. **Later reopen:** a ring buffer (e.g., last 25) of closed tabs with saved state and thumbnail. Reopening shows the stored thumbnail at once, creates a session, restores history and scroll, and loads the page. The *image* is instant; live content takes a normal page load, helped by Gecko's HTTP cache. It cannot be as instant as tier 1 because the page was actually closed.
  Also: "Recently closed" list in the switcher, a menu item "Reopen closed tab", and a gesture on the pill (long-press the tab count).
- **Thumbnails:** captured when a tab loses focus or the app backgrounds (off the main thread, small, WebP, LRU on disk). The switcher reads from disk cache and never touches the engine.
- **Archive:** idle tabs (1h/12h/1d/7d/Never) become archived records (same dormant format) and their sessions are closed to free memory. Pinned and media-playing tabs exempt. Private tabs are never persisted or archived.
- **Process death:** Android may kill the app in the background. Because tab state is persisted continuously (debounced writes on navigation and on background), the next launch is the same fast path as a cold start.

### 5.4 Responsiveness
- Main thread does UI only: no disk, no JSON parsing, no bitmap decoding. Enforce with StrictMode in debug.
- Tab list, pill and switcher render from immutable state with diffing; avoid full rebuilds on each progress update (throttle progress to frame rate).
- Gestures on the pill animate with `View` property animators / spring physics on the render thread where possible. No layout passes during drag.
- Once the app works and tuning starts, optionally add Macrobenchmark gates in CI: fail if cold-start TTID or p95 jank regresses by more than a set margin versus the last release.
- **Content-process warmup** (keeping a spare engine process ready for the next tab): *Unverified*; GeckoView may expose preferences for process preallocation. Test whether it cuts new-tab time and what it costs in memory.

---

## 6. Extensions
- GeckoView provides the WebExtension machinery. **Etched must build the user-facing parts:** installed list, enable/disable, pin to toolbar, permission prompts, install from `.xpi`/URL, remove, options page, and the **browser-action popup** (rendered in a sheet backed by its own session). Fenix is the reference implementation.
- Install paths: (1) direct `.xpi` install, (2) the AMO Android catalog. Whether a third-party GeckoView app can read the same curated catalog Fenix uses, or needs its own custom AMO collection, is *Unverified*; Phase 0 tests a custom collection and falls back to direct install links for a short list of recommended extensions (uBlock Origin first).
- Blocking: uBlock Origin plus Firefox's built-in Enhanced Tracking Protection (a GeckoView runtime setting). Per-site toggles are handled in the Site panel.
- Private tabs and extensions: extensions are off in private tabs unless the user allows each one, mirroring Firefox behavior (`setAllowedInPrivateBrowsing`).
- **Verified API surface:** `WebExtensionController.install(uri)` (https `.xpi` works; the extension must be Mozilla-signed), `installBuiltIn`, `list`, `enable/disable`, `uninstall`, `update`, `setTabActive(session, bool)`; delegates `PromptDelegate` (`onInstallPrompt`, `onUpdatePrompt`, `onOptionalPrompt`) and `AddonManagerDelegate.onReady`. Extension metadata (options URL etc.) is only populated after `onReady`; refresh the list each time the manager UI opens. Popup/action and extension-tab delegates are *Unverified*; confirm with `javap`.

---

## 7. UI specification (unchanged design, new plumbing)

- **Screen 1, browsing:** edge-to-edge GeckoView; floating glass pill (blocking indicator, domain/search, tab count, overflow); swipe left/right = switch tab, up = switcher, down = command sheet; every gesture has a tap equivalent; gestures only on the pill.
- **Screen 2, command sheet (redesigned, see `etched_ui_polish.md` Section 2):** a compact glass sheet with a header (favicon, domain, blocked-count chip, tap to copy link), a 4x2 tile grid (Find, Reopen, Bookmarks, History, Downloads, Desktop toggle, This site, Settings), and **one dock row at the bottom in the thumb zone**: Back, Forward, Reload/Stop, Extensions, Share, Bookmark. Height wraps content (about 360dp plus the bottom inset).
- **Screen 3, tab switcher:** cover flow, grid, list and stack (in-switcher toggle), blurred page behind; thumbnails from disk cache; Recently closed; Archive pill; Private mode; search tabs; new tab.
- **Screen 4, settings:** Appearance, Privacy (ETP level, HTTPS-only, clear data), Extensions, Browsing, About ("Built on GeckoView").
- Plus onboarding (search engine, uBlock Origin, default browser, Material You preview), site panel, clear-data.
- **Glass:** keep the default `SurfaceView` (the fast path). `TextureView` allows live blur but is slower and heavier (verified), which fights the app's purpose. Sheets, the tab switcher and the omnibox overlay use **snapshot blur**: `GeckoView.capturePixels()` when the overlay starts to open, blur the bitmap off the main thread, draw it under the glass. The floating pill over the live page uses a translucent tint with the rim highlight and no live blur. `setViewBackend(BACKEND_TEXTURE_VIEW)` stays as a one-line experiment if you later decide the look is worth it. Honor reduce-transparency and battery saver (solid tint).
- Solar icons are CC BY 4.0: attribution in About and `LICENSES.md`.

---

## 8. Rules, licensing and branding
1. **RULE-01** Etched never builds Gecko from source. Engine = Mozilla's published `geckoview` artifact, pinned by version and checksum.
2. **RULE-02** `:core-ui`, `:app`, `:browser` must not import `org.mozilla.*`. Only `:engine-gecko` may. CI test enforces it.
3. **RULE-03** Main thread is UI only. StrictMode on in debug; benchmarks gate releases.
4. **RULE-04** No sponsored content, promos, or telemetry beyond opt-in crash reports. No AI wrappers.
5. **RULE-05** Material You + glass: no hard-coded surface/text colors; every glass surface has a solid fallback.
6. **RULE-06** Solar icons only, typed registry.
7. **RULE-07** Never use Mozilla/Firefox names or logos for Etched's own branding. Say "built on GeckoView". Check Mozilla's trademark policy before using the word "Firefox" anywhere beyond plain compatibility statements. *(Not legal advice.)*
8. **RULE-08** Never be more than 14 days behind GeckoView Stable's security releases.
9. **RULE-09** Accessibility: content descriptions, 48dp targets, 4.5:1 contrast.
10. **RULE-10** Once tuning starts, record notable timings in `docs/perf-log.md`. Not required before the app works.

---

## 9. Roadmap

### Phase 0: Working vertical slice (about 3-5 days, on your phone)
The goal is a real, usable app, not a report. Build it in this order; each row is a check you pass while building, not a separate measurement exercise.
| # | Question | Test | Pass condition |
|---|---|---|---|
| G1 | Does GeckoView run in a minimal Etched app? | Hello-world `GeckoRuntime` + `GeckoSession`, release build on your phone | Loads real pages; APK size noted |
| G2 | Can the shell paint before the engine? | Draw pill + stored thumbnail, create runtime after first frame, cross-fade | First frame earlier than G1's engine-first order |
| G3 | Session state save and restore | Save state, kill process, restore into a new session; restore only the selected tab | Back/forward history and scroll restored; time and bytes per tab measured |
| G4 | Snapshot blur | `capturePixels()` when a sheet starts opening, blur off-thread, draw under the glass | Looks right and the sheet opens without a visible hitch; SurfaceView stays |
| G5 | uBlock Origin | Install from `.xpi`, then from a custom AMO collection; open popup in a sheet | Blocks ads on a test page; popup renders |
| G6 | Warm-start tricks (optional, after the slice works) | Keep one spare pre-opened session for new tabs; try `appZygoteProcessEnabled` (API 29+, must be set before startup). The runtime builder has no content-process preload option (verified) | Keep only if it feels faster and memory is acceptable |
| G7 | Reopen closed tab, both tiers | Undo within seconds (detached session) and reopen later from saved state | Undo is immediate; later reopen shows the thumbnail at once and content loads quickly |

Write results to `docs/spike-report.md` (table above). Decision at the end: raw GeckoView vs Android Components.

- **Phase 1, Scaffold:** new module layout, retarget boundary test, `:engine-api` merge, `FakeEngine`, CI (build + unit tests + one benchmark job), rename Aerium leftovers.
- **Phase 2, Engine glue:** `:engine-gecko`: runtime holder, session wrapper, navigation, progress/title/favicon/security state, prompts, downloads, file chooser, full-screen video.
- **Phase 3, Shell:** pill, omnibox overlay with suggestions, command sheet, error pages, start page.
- **Phase 4, Tabs:** persistence, lazy restore, thumbnails, switcher (grid/stack), archive, reopen closed, private tabs.
- **Phase 5, Extensions UI:** list, install, pin, popups, permissions.
- **Phase 6, Platform:** default-browser role, share targets, PiP, autofill hooks, history/bookmarks.
- **Phase 7, Performance pass:** baseline profile, R8, memory, jank fixes, publish numbers.
- **Phase 8, Release:** signed APK, GitHub Releases/Obtainium, update notices.
- **Later:** Firefox Sync with your Zen setup (needs Mozilla Accounts integration; whether a third-party app can register an OAuth client is *Unverified*), tablet polish.

---

## 10. Risk register
| Risk | Likelihood | Impact | Mitigation |
|---|---|---|---|
| Cold start can't beat stock Firefox because Gecko init dominates | Med | High | Perceived-start design (UI first); tune after the app works; report results honestly |
| GeckoView lacks a ready API for something big (autofill, PiP, passwords) | Med | Med | Scope v1 without it; borrow from Fenix |
| Extension catalog access for third-party apps is restricted | Med | Med | Direct `.xpi` installs for a curated shortlist |
| Live-web blur not possible | Med | Low | Snapshot/solid fallbacks |
| Large APK | High | Low | arm64-only, resource shrinking |
| Security patch lag | Low | High | RULE-08; dependency bump routine |
| Scope creep (rebuilding all of Fenix) | High | High | Non-goals; ship the shell + tabs + uBlock first |

---

## 11. Decisions needed
1. **License:** keep GPL-3.0 (keeps the Aerium API files) or rewrite `:engine-api` and choose freely?
2. **Raw GeckoView or Android Components** (decide after the spike numbers).
3. **Name check:** confirm "Etched" has no trademark conflict before public release.
4. **Repos:** archive the Aerium fork and CI branch, or keep read-only as reference?

## 12. Definition of done (v1.0)
- Tab reopen feels instant: undo within seconds is immediate, and a later reopen shows the page image at once with content following quickly.
- Cold start and jank tuned on your phone; notable numbers recorded in `docs/perf-log.md`.
- Tabs survive process death; only the selected tab is live at launch.
- uBlock Origin installs and blocks; popup works.
- All screens implemented with glass fallbacks verified; accessibility audit passed.
- Source and licenses published; GeckoView within the 14-day security window.
