# Etched × GeckoView: Headstart Pack

Everything needed to start building: verified facts, corrections to the pasted notes, setup, code skeletons for the parts that make Etched fast (startup, tab restore, tab reopening), the extensions plan, and a full agent prompt.

**Labels:** *Verified* = read in Mozilla docs/javadoc this session. *Unverified* = from memory or inference; the agent must confirm it against the real AAR (`javap`) before relying on it. Code below is a **sketch**: names marked `// UNVERIFIED` may differ.

---

## 1. Verified facts

| Topic | Finding | Source |
|---|---|---|
| Distribution | Gradle repo `https://maven.mozilla.org/maven2/`; artifact `org.mozilla.geckoview:geckoview-<channel>:<version>`; channels Stable/Beta/Nightly; Java 17 required | GeckoView quick-start |
| Runtime | `GeckoRuntime` is once-per-process; open a `GeckoSession` on it, attach to `GeckoView` | quick-start |
| Lite vs Omni | The default `geckoview` build is called **Lite**. **Omni** = Lite **plus the Glean telemetry library** built into `libxul.so`. Nothing about extensions differs | GeckoView architecture doc |
| Threads | Most APIs and delegates run on the Android UI thread. When a page load starts, Gecko **synchronously waits for the UI thread** (`onLoadRequest`). It can be slow if the UI thread is busy, e.g. during first paint | architecture doc |
| View backend | `GeckoView.setViewBackend(BACKEND_SURFACE_VIEW or BACKEND_TEXTURE_VIEW)`. **SurfaceView is the default. TextureView is slower and uses more memory (triple-buffered)** | javadoc + architecture doc |
| Snapshot | `GeckoView.capturePixels()` returns a `GeckoResult<Bitmap>` of the visible page | javadoc |
| Detach | `GeckoView.releaseSession()` detaches and returns the session; `setSession()` attaches | javadoc |
| Hidden sessions | Sessions with `active=false` are deprioritized; `setPriorityHint` can boost one | architecture doc |
| Session state | `GeckoSession.SessionState` has `toString()` (nullable) and static `fromString(String)` (nullable). It is a list of history items + current index | javadoc |
| State delivery | Latest state arrives via `ProgressDelegate.onSessionStateChange`; restore with `session.restoreState(state)` | 2022 StackOverflow answer (re-confirm in the AAR) |
| Session settings | `setSuspendMediaWhenInactive` exists (default **false**); `setUserAgentMode` (mobile/desktop), `setViewportMode`, `setUseTrackingProtection`, `setAllowJavascript` | javadoc |
| Runtime settings | Builder includes `extensionsProcessEnabled` (default false), `extensionsWebAPIEnabled`, `contentBlocking`, `fissionEnabled`, `isolatedProcessEnabled`, `appZygoteProcessEnabled` (API 29+, **must be set before startup**), `lowMemoryDetection`, `globalPrivacyControlEnabled`, `loginAutofillEnabled`, `remoteDebuggingEnabled`, `consoleOutput` (hurts performance if pages log heavily), `crashHandler`, `aboutConfigEnabled`, `preferredColorScheme`, `locales`, `forceUserScalableEnabled`, `translationsOfferPopup`. **There is no content-process preload setting** | javadoc |
| Extensions | `WebExtensionController`: `install(uri)`, `install(uri, method)`, `installBuiltIn`, `ensureBuiltIn`, `list()`, `enable/disable`, `uninstall`, `update`, `setAllowedInPrivateBrowsing`, `setTabActive(session, bool)`, `addOptionalPermissions`. Delegates: `PromptDelegate` (`onInstallPrompt`, `onUpdatePrompt`, `onOptionalPrompt`), `AddonManagerDelegate` (`onReady`), `ExtensionProcessDelegate`, `DebuggerDelegate`. **Extensions must be signed by Mozilla.** An https `.xpi` URL works with `install(uri)` | javadoc + design doc |
| Extension catalog | Firefox for Android supports an open extension ecosystem; 450+ at the Dec 2023 launch, including uBlock Origin; curated, not all of AMO | Mozilla blog |
| Process model | Parent in the app process; content/gpu/socket/extension processes are separate; Android may kill the child processes any time; Gecko never shuts down cleanly on Android | architecture doc |

## 2. Corrections to the pasted notes

| Pasted claim | Verdict |
|---|---|
| "Lite strips out WebExtension support; use Omni if you need extensions" | **Wrong.** Mozilla's doc says Omni is Lite + Glean telemetry. Extensions work in both. Etched should use **Lite**: smaller, and it has no Glean (matches the no-telemetry rule). *Confirm by installing uBlock Origin on a Lite build in the first hour* |
| "Omni has higher cold-start memory because of extension runtime" | Unsupported. The documented difference is Glean |
| "Warm up GeckoRuntime in `Application.onCreate`" | **Risky for first paint.** Most APIs expect the UI thread and Gecko waits on it at load start. Create the runtime right after the first frame is scheduled (Section 4). Test early-init only if startup feels slow |
| "Preload a session so the content process is already spawned" | **Reasonable**: keep one spare pre-opened session for new tabs. Costs memory. *Effect unverified* |
| "Enable `suspendMediaWhenInactive`" | **Correct** (default is false). Turn it on |
| "Target arm64-v8a only" | Sensible. ABI filter in Gradle |
| "Use the Release channel; Nightly/Beta have assertions" | Release/Stable is right for shipping. The "assertions" detail is unverified |
| "Fat AAR is ~240 MB" | Unverified. Irrelevant if you use the arm64 artifact |
| Not mentioned by the notes | **TextureView costs speed and memory.** Don't use it for live blur; use snapshot blur (Section 6) |

---

## 3. Project setup

```kotlin
// settings.gradle.kts
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        maven("https://maven.mozilla.org/maven2/")   // Mozilla's repo
    }
}
```

```kotlin
// app/build.gradle.kts (sketch)
android {
    namespace = "com.etched.browser"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.etched.browser"
        minSdk = 31
        ndk { abiFilters += "arm64-v8a" }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlin { jvmToolchain(17) }
    buildTypes {
        release { isMinifyEnabled = true; isShrinkResources = true }
    }
}
dependencies {
    // EXACT coordinates UNVERIFIED: open https://maven.mozilla.org/maven2/org/mozilla/geckoview/
    // and pick the stable/release, arm64-v8a, NON-omni (Lite) artifact. The quick-start uses
    // geckoview-<channel>; the per-ABI naming (e.g. geckoview-arm64-v8a) must be confirmed there.
    implementation("org.mozilla.geckoview:<geckoview-lite-arm64-artifact>:<stable-version>")
}
```
Record the chosen coordinates and version in `docs/api-notes.md`. Pin the version. Bump it on each Firefox stable release.

Machine-friendly build command (from your earlier agent run):
`nice -n 15 gradle :app:assembleRelease --max-workers=2 --no-daemon -Dorg.gradle.jvmargs="-Xmx2g"`

---

## 4. Startup order (shell first, engine behind)

```kotlin
class EtchedApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // Intentionally empty. No DI graph, no DB, no analytics, no engine.
    }
}

class MainActivity : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Trace.beginSection("etched.shell")
        setContentView(ShellView(this))            // pill + empty content frame, plain Views
        Trace.endSection()

        // 1) tab list from a flat file, off the main thread
        Bg.io.execute {
            val snap = TabStore.readSnapshot(filesDir)        // tabs.json (org.json), one read
            runOnUiThread { shell.showSelectedTab(snap) }     // thumbnail + title + pill URL, no engine yet
        }

        // 2) start Gecko right after the first frame is scheduled
        val decor = window.decorView
        decor.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                decor.viewTreeObserver.removeOnPreDrawListener(this)
                decor.post { Engine.start(applicationContext); Tabs.attachSelected(shell.geckoView) }
                return true
            }
        })
    }
}
```

```kotlin
object Engine {
    lateinit var runtime: GeckoRuntime
    fun start(ctx: Context) {
        if (::runtime.isInitialized) return
        Trace.beginSection("etched.engine")
        val settings = GeckoRuntimeSettings.Builder()
            .consoleOutput(false)                         // verified: console output costs performance
            .remoteDebuggingEnabled(BuildConfig.DEBUG)
            .aboutConfigEnabled(false)
            .globalPrivacyControlEnabled(true)
            .lowMemoryDetection(true)                     // UNVERIFIED semantics; test
            .contentBlocking(                             // ETP level; builder API UNVERIFIED
                ContentBlocking.Settings.Builder().build())
            // .appZygoteProcessEnabled(true)             // optional experiment (API 29+, before startup)
            .build()
        runtime = GeckoRuntime.create(ctx, settings)      // once per process
        Extensions.install(runtime.webExtensionController)
        Trace.endSection()
    }
}
```

Rules that follow from the verified facts:
- Keep the UI thread idle between the first frame and the first page load request. Don't decode bitmaps or inflate big layouts there.
- Don't touch the DB, DataStore or any large SDK before first paint.
- `consoleOutput(false)` in release.

---

## 5. Tabs: persistence, lazy restore, undo, reopen

### 5.1 Data on disk
```
filesDir/tabs.json                 # records: id, url, title, lastActive, pinned, private=false only
filesDir/tabs/<id>.state           # SessionState.toString()
cacheDir/thumbs/<id>.webp          # ~320px wide, LRU
filesDir/closed.json               # ring buffer (25) of closed-tab records
```
Private tabs are never written. Writes are debounced (about 1 s) on a single background executor, atomic (write temp file, rename).

### 5.2 Model
```kotlin
data class TabRecord(val id: String, var url: String, var title: String,
                     var lastActive: Long, var pinned: Boolean)

class TabManager(private val view: GeckoView, private val store: TabStore) {
    private val live = HashMap<String, GeckoSession>()          // sessions that exist in the engine
    private val latestState = HashMap<String, String>()          // newest SessionState string per tab
    private val pendingClose = HashMap<String, Pending>()        // tier 1: closed, still alive, detached

    fun select(id: String) {
        val s = live.getOrPut(id) { openSession(id) }
        if (view.session !== s) { view.releaseSession(); view.setSession(s) }
        s.setActive(true)                                        // verified concept: active=false is deprioritized
        // tell extensions which tab is active
        Engine.runtime.webExtensionController.setTabActive(s, true)
    }

    private fun openSession(id: String): GeckoSession {
        val rec = store.record(id)
        val s = GeckoSession(GeckoSessionSettings.Builder()
            .suspendMediaWhenInactive(true)                      // setter exists; builder form UNVERIFIED
            .build())
        s.progressDelegate = object : GeckoSession.ProgressDelegate {
            override fun onSessionStateChange(session: GeckoSession, state: GeckoSession.SessionState) {
                state.toString()?.let { latestState[id] = it; store.scheduleWrite(id, it) }
            }
        }
        s.open(Engine.runtime)
        // LAZY RESTORE: only the tab being opened gets its saved state back
        val saved = store.readState(id)?.let { GeckoSession.SessionState.fromString(it) }
        if (saved != null) s.restoreState(saved) else s.loadUri(rec.url)
        return s
    }
```

### 5.3 Tier 1: undo within seconds (instant)
```kotlin
    fun close(id: String) {
        val s = live.remove(id)
        if (s != null) {
            if (view.session === s) view.releaseSession()        // detach, do NOT close
            s.setActive(false)
            pendingClose[id] = Pending(s, Handler(Looper.getMainLooper()).also {
                it.postDelayed({ finalizeClose(id) }, UNDO_MS)   // ~6000 ms
            })
        } else store.markClosedFromDormant(id)
        pickNeighbourAndSelect()
        ui.showUndoSnackbar { undo(id) }
    }

    fun undo(id: String) {
        val p = pendingClose.remove(id) ?: return reopenFromHistory(id)   // timer already fired
        p.handler.removeCallbacksAndMessages(null)
        live[id] = p.session
        store.restoreRecord(id)
        select(id)                                               // page returns exactly as it was
    }

    private fun finalizeClose(id: String) {                      // timer fired or memory pressure
        val p = pendingClose.remove(id) ?: return
        store.pushClosed(id, latestState[id])                    // tier 2 data
        p.session.close()
    }
```
Also call `finalizeClose` for all pending closes in `onTrimMemory(>= TRIM_MEMORY_RUNNING_LOW)` and when the app goes to background.

### 5.4 Tier 2: reopen later
```kotlin
    fun reopenFromHistory(id: String) {
        val closed = store.popClosed(id) ?: return
        store.addRecord(closed.record)                           // tab exists again at once
        shell.showThumbnail(closed.record.id)                    // image is on disk: instant
        select(closed.record.id)                                 // creates session + restoreState (openSession above)
    }
```
UI: undo snackbar, "Recently closed" list in the switcher, menu item "Reopen closed tab", long-press the tab count on the pill.

### 5.5 Thumbnails (no engine call from the switcher)
```kotlin
    fun captureThumb(id: String) {
        view.capturePixels().accept { bmp ->                     // GeckoResult<Bitmap>, verified
            if (bmp != null) Bg.io.execute { Thumbs.write(id, bmp) }   // downscale + WebP off the main thread
        }
    }
```
Capture when a tab loses focus, when the switcher opens, and on `onStop`.

### 5.6 Archive and memory
- Archive timer: idle tabs lose their session (`session.close()` after saving state); the record stays dormant.
- Pinned and media-playing tabs are exempt. Private tabs are never archived.
- Keep one **spare empty session** open for "new tab" (optional; costs memory).
- Android may kill Gecko's child processes at any moment; handle `ContentDelegate.onCrash/onKill` by reloading from the latest state. *Delegate names UNVERIFIED.*

---

## 6. Glass and blur (revised)

TextureView is the only backend where live blur is straightforward, and Mozilla documents it as slower and heavier. That fights the whole point of the app. Decision:

- **Keep `SurfaceView` (default).** Browsing stays on the fast path.
- **Sheets and switcher (command sheet, tab switcher, omnibox overlay):** call `capturePixels()` when the overlay starts to open, blur the bitmap off the main thread (`RenderEffect` on API 31+, or a downscaled stack blur), draw it as the backdrop under the glass. Looks like live blur because the page behind is static while the sheet is open.
- **Floating pill over the live page:** translucent tint (`surfaceContainerHigh` at ~78%) with the rim highlight, **no live blur**. Honest limitation of the SurfaceView path. If you later decide the look is worth the cost, `setViewBackend(BACKEND_TEXTURE_VIEW)` is a one-line experiment.
- Reduce-transparency and battery saver: solid tint.

---

## 7. Extensions

```kotlin
object Extensions {
    fun install(c: WebExtensionController) {
        c.promptDelegate = object : WebExtensionController.PromptDelegate {
            override fun onInstallPrompt(ext: WebExtension) =
                Ui.confirmInstall(ext)                    // returns GeckoResult<AllowOrDeny>
            override fun onUpdatePrompt(cur: WebExtension, upd: WebExtension,
                                        perms: Array<String>, origins: Array<String>) =
                Ui.confirmUpdate(cur, upd, perms)         // signature UNVERIFIED
            override fun onOptionalPrompt(ext: WebExtension, perms: Array<String>, origins: Array<String>) =
                Ui.confirmOptional(ext, perms)            // signature UNVERIFIED
        }
        c.setAddonManagerDelegate(object : WebExtensionController.AddonManagerDelegate {
            override fun onReady(ext: WebExtension) { Ui.extensionReady(ext) }
        })
        c.list().accept { list -> Ui.setExtensions(list ?: emptyList()) }   // refresh whenever the manager UI opens
    }

    // uBlock Origin first-run install (AMO "latest" URL pattern UNVERIFIED; extension must be Mozilla-signed)
    fun installUblock(c: WebExtensionController) =
        c.install("https://addons.mozilla.org/firefox/downloads/latest/ublock-origin/latest.xpi")
}
```

Work you must build (Fenix is the reference):
1. **Manager screen:** list, enable/disable, remove, update, "allow in private" (`setAllowedInPrivateBrowsing`), settings page (options URL arrives in metadata after `onReady`).
2. **Toolbar actions + popups:** extension `browser_action` buttons in the pill/sheet; the popup opens in a bottom sheet backed by its own `GeckoSession`. Delegate for actions/popups (`WebExtension.ActionDelegate`) and for extension-created tabs (`TabDelegate`) *exist per my memory; names UNVERIFIED, confirm with `javap`*.
3. **Tab bridge:** call `setTabActive` on selection (verified) so extensions see the active tab.
4. **Catalog:** direct `.xpi` installs for a curated shortlist (uBlock Origin, Dark Reader, Bitwarden, etc.). Whether a third-party app can browse the same AMO Android catalog Fenix uses is **unverified**; test an AMO custom collection later.

---

## 8. Cheap day-one performance checklist
- [ ] `Application.onCreate` empty; no DI framework.
- [ ] Shell is plain Views (existing `ui/` kit); no Compose on the launch path.
- [ ] Tab list = one flat JSON read on a background thread.
- [ ] Engine starts after first frame; UI thread idle until the first load.
- [ ] Only the selected tab is a live session; others dormant.
- [ ] Undo keeps the session alive (tier 1); reopen restores from state + thumbnail (tier 2).
- [ ] Thumbnails come from disk; the switcher never calls the engine.
- [ ] `suspendMediaWhenInactive(true)`, `consoleOutput(false)` in release.
- [ ] arm64 only, R8 + resource shrinking, release builds for any speed judgment.
- [ ] `Trace.beginSection` around startup, restore, reopen.
- [ ] Later, optional: Baseline Profile, `appZygoteProcessEnabled`, spare session, uncompressed native libs.

## 9. APIs to confirm with `javap` before use
`GeckoRuntime.create(Context, GeckoRuntimeSettings)`, `runtime.webExtensionController`, `GeckoSessionSettings.Builder.suspendMediaWhenInactive`, private-mode setter on the session builder, `GeckoSession.setActive`, `GeckoSession.restoreState`, `ProgressDelegate.onSessionStateChange`, `ContentBlocking.Settings.Builder` options, `ContentDelegate` crash/kill callbacks, `WebExtension.ActionDelegate`/`TabDelegate`, `PromptDelegate` exact signatures, exact Maven artifact name for the arm64 Lite AAR.
Command: download the AAR, `unzip classes.jar`, then `javap -classpath classes.jar org.mozilla.geckoview.<Class>`. Write findings to `docs/api-notes.md`.

---

## 10. Agent prompt (paste into your coding agent)

Put `etched_blueprint.md` and this file in `docs/` first.

```
GOAL
Turn the Etched repo into a WORKING GeckoView browser (vertical slice) that I can install on my phone and use. Optimization is secondary: get it working, with the fast-restore and fast-reopen architecture built in from the start.

READ ONLY THESE FIRST (do not explore further): docs/etched_blueprint.md, docs/etched_gecko_headstart.md, then the existing ui/ and harness/ module trees (file names only, open files as needed).

HARD RULES
- Chromium and Aerium are DROPPED. Do not touch the Aerium fork or run any CI. Do NOT poll anything. Do not trigger workflows.
- Work on a new branch `gecko`. First, tag the current state `aerium-archive` so nothing is lost. Do not delete history.
- Be frugal: no re-reading files you already know, no pasting logs into chat, no refactors beyond the tasks.
- Build with: nice -n 15 gradle <tasks> --max-workers=2 --no-daemon -Dorg.gradle.jvmargs="-Xmx2g"
- API names marked UNVERIFIED in the headstart doc must be checked with javap against the real AAR before use. Record deviations in docs/api-notes.md. If an API does not exist, adapt and note it. Do not guess.
- Commit after each numbered task: "gecko: <what>". Do not push unless a remote is already configured.
- If blocked, state the blocker in 2 lines and stop.

TASKS (in order)
1. Setup. Add Mozilla Maven repo, create app module (com.etched.browser, minSdk 31, arm64-v8a only, Java 17). Resolve the exact Maven coordinates for the STABLE/release arm64 LITE (non-omni) GeckoView AAR by reading https://maven.mozilla.org/maven2/org/mozilla/geckoview/ ; pin the version; write coordinates + version to docs/api-notes.md. Hello-world: one Activity with GeckoView loading https://example.org. Build debug, confirm it assembles.
2. Boundary + cleanup. Create :engine-api (pure Kotlin/Java interfaces: TabsApi, NavigationApi, SitesApi, SettingsApi, ExtensionsApi, BrowsingDataApi, Zoom/Find/ForceDark/Share/TabArchive from api-ext) and :engine-gecko. Only :engine-gecko may import org.mozilla.*. Retarget EtchedContractTest from org.chromium.* to org.mozilla.*. Remove engine/ (Aerium contract), engine/bridge, the aerium API stub, Aerium names (Aerogel becomes Private). Keep ui/ and harness/ compiling (harness uses a FakeEngine).
3. Shell first. App class empty. MainActivity shows the Views shell (pill + content frame) immediately, loads tabs.json on a background thread and shows the selected tab's stored thumbnail/title/URL. Start GeckoRuntime right after the first frame is scheduled (OnPreDrawListener + post), per the headstart doc. Add Trace sections. Release config: R8 + shrink resources, consoleOutput(false), remoteDebugging only in debug.
4. Tab model. TabStore (flat tabs.json via org.json, atomic debounced writes on one background executor, per-tab .state files, thumbnails in cacheDir/thumbs as WebP). TabManager with live/dormant tabs and LAZY RESTORE (only selected tab becomes a GeckoSession; others dormant). Persist state from onSessionStateChange. Survive process death: kill the app (adb shell am kill) and verify tabs return.
5. Closing and reopening, both tiers. Tier 1: close detaches the session via releaseSession and keeps it alive in pendingClose for ~6 s with an Undo snackbar; Undo re-attaches it. Finalize on timer, onTrimMemory, and app background (save state, push to closed ring buffer of 25, session.close()). Tier 2: reopen from closed history: thumbnail shown at once, new session, restoreState. "Recently closed" list; menu item; long-press on the pill's tab count.
6. Browsing UX. Pill: domain, tab count, blocking indicator, overflow. Omnibox overlay with search engine suggestions and URL parsing (localhost:3000, IPv6, javascript:/intent: blocked without user gesture). Back/forward/reload/stop, progress, find, desktop site (setUserAgentMode), share. Error page for offline/DNS/SSL.
7. Tab switcher: grid, thumbnails from disk only, swipe to close, new tab, private tabs (never persisted, never archived), archive after idle (setting).
8. Snapshot-blur glass: capturePixels() when a sheet or the switcher starts opening, blur the bitmap off the main thread, use as backdrop under GlassSurface. Pill uses translucent tint without live blur. Keep SurfaceView. Honor reduce-transparency.
9. Extensions. Implement the manager screen (list/enable/disable/remove/update/allow-in-private), install prompts (PromptDelegate), uBlock Origin install from the AMO latest .xpi URL (verify it works; if not, use a different documented route and note it), toolbar action buttons and popup bottom sheet (verify ActionDelegate/TabDelegate names with javap), setTabActive on selection.
10. Settings (minimal): theme/glass intensity, tracking protection level, HTTPS-only if available, clear data (cookies/cache/history), search engine, archive timing, extensions entry, About with "Built on GeckoView" and Solar icon attribution.
11. Release build. Build assembleRelease (R8 on), install on my phone via adb if a device is connected, otherwise leave the APK path. Write docs/manual-test.md: a checklist I run on the phone covering: cold start, page load, 10 tabs, kill app and relaunch, close+undo, close then reopen after 30 s, private tab, uBlock blocks ads on a test page, extension popup, switcher.

DONE WHEN
- debug and release APKs build; unit tests pass (TabStore round trip, closed-ring-buffer logic, URL parsing, boundary test).
- docs/api-notes.md lists every deviation from the headstart doc.
FINAL CHAT ANSWER: max 20 lines: what works, what is unverified/not done, exact adb install command, and top 3 things I should test first.
```
