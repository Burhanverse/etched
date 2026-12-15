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
9. **Added for Link Peek, Local Shield, Media & DoH (`javap` verified):**
   - `GeckoSession.ContentDelegate.onContextMenu(GeckoSession, int, int, ContextElement)` (`element.linkUri`, `element.title`, `element.linkText`).
   - `ContentBlocking.Delegate.onContentBlocked(GeckoSession, ContentBlocking.BlockEvent)` + `ContentBlocking.CookieBehavior.*` (`ACCEPT_ALL`, `ACCEPT_NON_TRACKERS`, `ACCEPT_FIRST_PARTY`, `ACCEPT_FIRST_PARTY_AND_ISOLATE_OTHERS`, `ACCEPT_NONE`).
   - `WebExtensionController.ensureBuiltIn(uri, id)` + `WebExtension.setMessageDelegate(MessageDelegate, nativeApp)` + `WebExtension.Port.postMessage(JSONObject)`.
   - `MediaSession.Delegate.onActivated` / `onMetadata` / `onPlay` / `onPause` / `onStop` / `onDeactivated` + `GeckoSessionSettings.setSuspendMediaWhenInactive(boolean)`.
   - `GeckoRuntimeSettings.setTrustedRecursiveResolverMode(int)` (`TRR_MODE_OFF`, `TRR_MODE_FIRST`, `TRR_MODE_ONLY`), `setTrustedRecursiveResolverUri(String)`, `setDefaultRecursiveResolverUri(String)`.
10. **Background Audio, Fullscreen & PiP (`javap` + device verified in GV 162):**
    - `GeckoView$Display.release()` (triggered by `GeckoView.releaseSession()` on tab switch) and `surfaceDestroyed()` (on backgrounding) both call `GeckoSession.maybeSetActive(false)`, which calls `session.setActive(false)` unless `session.sessionPictureInPicture.keepsActive()` is `true`.
    - `GeckoSession.sessionPictureInPicture` (`PictureInPictureController.SessionPictureInPicture`): `setKeepActive(boolean)` (UI thread; returns `true` if a deactivation was deferred) keeps a backgrounded or detached media session active across tab switches, PiP transitions, and app backgrounding. Note: there is no `GeckoSession.PictureInPictureDelegate` in GV 162; the delegate is `PictureInPictureController.SessionPictureInPicture.Delegate`.
    - `GeckoSession.compositorController` (`CompositorController`): `onPipModeChanged(boolean)`, `addDrawCallback(Runnable)`, `removeDrawCallback(Runnable)`. Only dispatch `onPipModeChanged(false)` once on exit after the restoration cover is mounted (never during PiP preparation).
    - `GeckoSession.exitFullScreen()` exits DOM/video fullscreen cleanly; `ContentDelegate.onFullScreen(GeckoSession, boolean)` and `MediaSession.Delegate.onFullscreen(GeckoSession, MediaSession, boolean, ElementMetadata)` must both agree for fullscreen video presentation.
    - `MediaSession` & `MediaSession.Delegate` (`javap` verified): `seekTo(double, boolean)`, `seekForward()`, `seekBackward()`, `onFeatures(GeckoSession, MediaSession, long)` (`MediaSession.Feature.{PLAY, PAUSE, STOP, SEEK_TO, NEXT_TRACK, PREVIOUS_TRACK}`), `onPositionState(GeckoSession, MediaSession, PositionState)` (`duration`, `position`, `playbackRate`), `ElementMetadata` (`videoTrackCount`, `width`, `height`, `duration`, `source`).
    - `GeckoPreferenceController.setGeckoPref(String, Boolean, int)` (`PREF_BRANCH_USER`) / `clearGeckoUserPref(String)` (`javap` verified in GV 162) disables `media.suspend-background-video.enabled` while in PiP so `GeckoRuntime$LifecycleListener.onPause()` does not tear down the video decoder / `MediaManager` during PiP playback.
11. **Scroll & Immersive / Pull-to-Refresh (`javap` verified in GV 162):**
    - `GeckoSession.ScrollDelegate.onScrollChanged(GeckoSession, int scrollX, int scrollY)` — called on main thread with current scroll coordinates (O(1) accumulator).
    - `GeckoView.onTouchEventForDetailResult(MotionEvent) -> GeckoResult<PanZoomController.InputResultDetail>` (`handledResult()`, `scrollableDirections()`, `overscrollDirections()`).
12. **Built-in & AMO WebExtensions (`javap` verified in GV 162):**
    - `WebExtension.isBuiltIn` (`public final boolean`), `WebExtension.id`, `WebExtension.location`, `WebExtension.metaData` (`name`, `description`, `version`, `creatorName`, `creatorUrl`, `icon`, `optionsPageUrl`, `allowedInPrivateBrowsing`, `enabled`, `disabledFlags`).
    - `WebExtensionController.ensureBuiltIn(String uri, String id) -> GeckoResult<WebExtension>` (skips reinstall if version matches, skips signature check for bundled assets), `list()`, `enable(WebExtension, int)`, `disable(WebExtension, int)`, `setAllowedInPrivateBrowsing(WebExtension, boolean)`.
    - `GeckoRuntimeSettings.Builder.extensionsWebAPIEnabled(boolean)` exposes `mozAddonManager` to AMO.
    - `WebExtensionController.PromptDelegate`: `onInstallPromptRequest(WebExtension, String[] perms, String[] origins, String[] dataCollectionPermissions) -> GeckoResult<WebExtension.PermissionPromptResponse>`, `onUpdatePrompt(WebExtension, String[], String[], String[]) -> GeckoResult<AllowOrDeny>`, `onOptionalPrompt(WebExtension, String[], String[], String[]) -> GeckoResult<AllowOrDeny>`.
    - `WebExtensionController.AddonManagerDelegate`: `onReady`, `onInstalling`, `onInstalled`, `onInstallationFailed(WebExtension, WebExtension.InstallException)`, `onUninstalled`, `onEnabled`, `onDisabled`. `InstallException.ErrorCodes` includes `ERROR_NETWORK_FAILURE`, `ERROR_BLOCKLISTED`, `ERROR_INCOMPATIBLE`, `ERROR_CORRUPT_FILE`, `ERROR_INCORRECT_HASH`, `ERROR_SIGNEDSTATE_REQUIRED`, `ERROR_INVALID_DOMAIN`, `ERROR_SOFT_BLOCKED`, `ERROR_USER_CANCELED`.
    - `GeckoSessionSettings.USER_AGENT_MODE_MOBILE` keeps the default Firefox-for-Android token for `addons.mozilla.org/android/` (device-verified on `00323662L001973`: AMO serves `Add to Firefox` for Android-compatible addons, `Remove` for installed ones, and disabled `Add to Firefox` for desktop-only addons).
13. **`GeckoSession.PromptDelegate` & `PromptInstanceDelegate` (`javap` verified in GV 162):**
    - `PromptDelegate` defines 25 callbacks returning `GeckoResult<PromptResponse>`:
      - Core UI prompts (8): `onAlertPrompt(AlertPrompt)`, `onButtonPrompt(ButtonPrompt)` (`Type.POSITIVE`/`NEGATIVE`, `confirm(int)`), `onTextPrompt(TextPrompt)` (`defaultValue`, `confirm(String)`), `onChoicePrompt(ChoicePrompt)` (`Type.MENU`/`SINGLE`/`MULTIPLE`, `choices: Choice[]`, `confirm(String)` / `confirm(String[])`), `onAuthPrompt(AuthPrompt)` (`authOptions`, `confirm(String)` / `confirm(String, String)`), `onBeforeUnloadPrompt(BeforeUnloadPrompt)` (`confirm(AllowOrDeny)`), `onRepostConfirmPrompt(RepostConfirmPrompt)` (`confirm(AllowOrDeny)`), `onPopupPrompt(PopupPrompt)` (`targetUri`, `confirm(AllowOrDeny)`).
      - Deferred safe-default prompts (17): `onColorPrompt`, `onDateTimePrompt`, `onFilePrompt`, `onFolderUploadPrompt`, `onSharePrompt`, `onRedirectPrompt`, `onRequestCertificate`, `onWebAuthnRelatedOriginPrompt`, `onLoginSave`, `onAddressSave`, `onCreditCardSave`, `onLoginSelect`, `onCreditCardSelect`, `onAddressSelect`, `onSelectIdentityCredentialProvider`, `onSelectIdentityCredentialAccount`, `onShowPrivacyPolicyIdentityCredential` (all support `prompt.dismiss()`).
    - `BasePrompt`: `title`, `dismiss()`, `isComplete()`, `setDelegate(PromptInstanceDelegate)` (`onPromptDismiss(BasePrompt)`, `onPromptUpdate(BasePrompt)`).
14. **Remaining runtime-only unverified items:**
    - `WebExtensionController.PromptDelegate.onUpdatePrompt` / `onOptionalPrompt` runtime triggers, `AMO` desktop-mode UA behavior, `Autofill`, `Link Peek` long-press, and `DoH TRR` resolution on live sites.
