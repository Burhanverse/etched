# Etched × GeckoView API Notes

## Pinned Engine Coordinates
- **Maven Repo:** `https://maven.mozilla.org/maven2/`
- **Artifact:** `org.mozilla.geckoview:geckoview-arm64-v8a:162.0.20261204170453` (Stable, arm64-v8a, **Lite** non-omni build — no Glean telemetry)
- **Verified via:** `maven-metadata.xml` + `javap -cp classes.jar` on the downloaded AAR.

## Verified Signatures & Deviations from `docs/etched_gecko_headstart.md`

1. **`WebExtensionController.PromptDelegate`:**
   - Headstart doc sketched `onInstallPrompt(ext)` returning `AllowOrDeny` and `onUpdatePrompt(cur, upd, perms, origins)`.
   - **Actual GV 162 (`javap`):**
     - `onInstallPromptRequest(WebExtension, String[], String[], String[]) -> GeckoResult<WebExtension.PermissionPromptResponse>`
     - `WebExtension.PermissionPromptResponse(Boolean isPermissionsGranted, Boolean isPrivateModeGranted, Boolean isTechnicalAndInteractionDataGranted)`
     - `onUpdatePrompt(WebExtension, String[], String[], String[]) -> GeckoResult<AllowOrDeny>` (takes 1 `WebExtension`, not 2)
     - `onOptionalPrompt(WebExtension, String[], String[], String[]) -> GeckoResult<AllowOrDeny>`
2. **`WebExtensionController.enable` / `disable`:**
   - Signature: `enable(WebExtension, int source)` and `disable(WebExtension, int source)` using `WebExtensionController.EnableSource.USER`.
3. **`WebExtension.ActionDelegate` & `TabDelegate`:**
   - `onBrowserAction(WebExtension, GeckoSession, WebExtension.Action)`
   - `onPageAction(WebExtension, GeckoSession, WebExtension.Action)`
   - `onTogglePopup(WebExtension, WebExtension.Action) -> GeckoResult<GeckoSession>`
   - `onOpenPopup(WebExtension, WebExtension.Action) -> GeckoResult<GeckoSession>`
   - `TabDelegate.onNewTab(WebExtension, WebExtension.CreateTabDetails) -> GeckoResult<GeckoSession>`
   - `TabDelegate.onOpenOptionsPage(WebExtension)`
4. **`GeckoSession.NavigationDelegate`:**
   - `onLocationChange(GeckoSession, String, List<PermissionDelegate.ContentPermission>, Boolean)` (4 parameters).
   - `onLoadRequest(GeckoSession, LoadRequest) -> GeckoResult<AllowOrDeny>`
   - `onLoadError(GeckoSession, String, WebRequestError) -> GeckoResult<String>`
5. **`GeckoSession.ProgressDelegate` & `ContentDelegate`:**
   - `onSessionStateChange(GeckoSession, GeckoSession.SessionState)` + `session.restoreState(state)` + `session.setActive(boolean)` + `session.getFinder()` all verified.
   - `onCrash(GeckoSession)` and `onKill(GeckoSession)` + `onFirstContentfulPaint(GeckoSession)` all verified.
6. **`GeckoRuntimeSettings.Builder`:**
   - Verified: `consoleOutput(boolean)`, `remoteDebuggingEnabled(boolean)`, `aboutConfigEnabled(boolean)`, `globalPrivacyControlEnabled(boolean)`, `lowMemoryDetection(boolean)`, `extensionsProcessEnabled(boolean)`, `extensionsWebAPIEnabled(boolean)`, `allowInsecureConnections(int)`, `contentBlocking(ContentBlocking.Settings)`, `preferredColorScheme(int)`.
7. **`StorageController`:**
   - `clearData(long)` using `StorageController.ClearFlags.{COOKIES, ALL_CACHES, SITE_DATA, SITE_SETTINGS, ALL}` (global clear; no timestamp parameter in GV 162).
8. **Added in `features-and-ui-fixes` (`javap` verified):**
   - `GeckoView` defaults to `SurfaceView` in `init()` with its `SurfaceHolder.Callback` registered. **Pitfall:** Do NOT call `view.setViewBackend(GeckoView.BACKEND_SURFACE_VIEW)` on a freshly constructed `GeckoView` — in GV 162, `SurfaceViewWrapper.useSurfaceView()` replaces `mSurfaceView` without re-adding `mListenerWrapper` to the new `SurfaceHolder`, leaving webpages black and blocking `onFirstContentfulPaint()`. Also `capturePixels() -> GeckoResult<Bitmap>` works directly on the default `SurfaceView`.
   - `SessionFinder.find(String, int) -> GeckoResult<GeckoSession.FinderResult>` (`FinderResult.current`, `FinderResult.total`).
   - `GeckoRuntimeSettings.setGlobalPrivacyControl(boolean)`, `setAutomaticFontSizeAdjustment(boolean)`, `setFontSizeFactor(float)` (`setFontSizeFactor` throws `IllegalStateException` if `automaticFontSizeAdjustment` is `true`, so only call `setFontSizeFactor` when `percent != 100` after `setAutomaticFontSizeAdjustment(false)`).
   - `GeckoSession.PermissionDelegate` (`onContentPermissionRequest`, `onMediaPermissionRequest`), `MediaSession.Delegate` (`onPlay`, `onPause`, `onStop`, `onDeactivated`), `Autofill.Delegate` (`onSessionStart`, `onSessionCommit`, `onSessionCancel`, `onNodeFocus`, `onNodeBlur`).
9. **Remaining runtime-only unverified items:**
   - `https://addons.mozilla.org/firefox/downloads/latest/ublock-origin/latest.xpi` behavior, PiP entry, Autofill, and `PermissionDelegate` prompts on live sites on a physical phone.
