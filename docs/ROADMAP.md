# Etched Roadmap (`ROADMAP.md`)

All 22 items (`RM-01`..`RM-22`) from the initial audit have been implemented on `features-and-ui-fixes`. Remaining work is hardware verification of runtime-only GeckoView behaviors.

## Completed Items (`RM-01`..`RM-22`)

- **Phase 1 (Now):** `RM-01` (SurfaceView + snapshot blur), `RM-03` (`DownloadManager` + `DownloadStore` + Downloads settings), `RM-04` (persisted extension pin/private prefs), `RM-08` (`PermissionDelegate` + per-site toggles), `RM-09` (GPC toggle).
- **Phase 2 (Next):** `RM-02` (Tab pinning UI), `RM-05` (Bookmark/history search, rename & single delete), `RM-10` (Clear-data time range), `RM-11` (GitHub Actions CI), `RM-13`..`RM-16` (Restore on launch, closed history cap, new tab behavior, undo window), `RM-19`..`RM-21` (Default Desktop, Force Dark, Text Zoom).
- **Phase 3 (Later):** `RM-06` (MediaSession + PiP), `RM-07` (Autofill bridge), `RM-12` (Top/Bottom toolbar position), `RM-17` & `RM-18` (Search suggestions + Custom search engine), `RM-22` (Debug Info HUD overlay).

## Immersive & Etched XT Deliverables (`immersive-xt`)
- **Glass regression fix:** Guaranteed 66–78% tint + 92% `surfaceContainerHigh` solid fallback (`GlassBackdropState.kt`, `GlassSurface.kt`), 1/8 cropped pill `RenderEffect` blur with double-buffered swap, single retry on null capture, `onAttachedToWindow` & config re-apply.
- **Immersive scroll auto-hide:** `GeckoSession.ScrollDelegate.onScrollChanged` O(1) accumulator + `PillAutoHideController` (24dp down / 12dp up, 56dp edge-tap reveal, `ImmersiveScrollingMode` Off / Pill only / Pill + bars).
- **Pull-to-refresh:** Borderless glass circle indicator driven by `GeckoView.onTouchEventForDetailResult` (`InputResultDetail`) + `PullToRefreshStateMachine` (0.5x resistance, 72dp threshold, haptic tick, 8s timeout).
- **Etched XT:** `BuiltInExtensions` registry (`etched-shield@etched.browser` v1.2.0, `etched-media@etched.browser` v1.5.0), lazy idle `ensureBuiltIn`, `ExtensionPrivateSyncGuard` preventing `onReady` private-browsing restart loops, `onExtensionWired` native-messaging delegate re-attach, dedicated `EtchedXtScreen`, filtered out of regular Extensions UI.

## Guardrail Debt (`Now`, from `docs/guard-baseline.md`)
- **`RM-23` `[UI-OUTLINE]` Replace legacy `OutlinedTextField`s (Effort: S):** Replace the 8 remaining `OutlinedTextField` inputs (and imports) in `CommandSheet.kt` (Bookmarks search/edit, History search, Find on page) and `SettingsScreen.kt` (Custom DoH URL, Custom Search Engine) with borderless tonal `BasicTextField` matching `ExtensionsScreen.kt`. *Acceptance:* `UI-OUTLINE` allowlist entries removed and `check-ui.sh` passes; all 5 text inputs verified on device.
- **`RM-24` `[UI-COLOR]` Video letterbox color in `PipVideoOverlay.kt` (Effort: S):** Decide whether fullscreen/PiP video letterboxing at `PipVideoOverlay.kt:39` should use `MaterialTheme.colorScheme.scrim` (role-only) or remain allowlisted `Color.Black` for true OLED black bars. *Acceptance:* `UI-COLOR` allowlist entry resolved or confirmed by user.
- **`RM-25` (`xt-layout-amo`) — Completed:** Unified all 18 non-browsing pages (`SettingsScreen` main + 11 sibling pages, `EtchedXtScreen`, `EtchedShieldPage`, `ExtensionsScreen`, `ExtensionDetailPage`, `ClearDataScreen`, `SitePanelSheet`, `OnboardingScreen`, `AboutScreen`) onto `EtchedPageKit` + `PageRegistry`, and added Mozilla AMO (`addons.mozilla.org`) "Add to Firefox" WebExtension prompt & install support (verified on `00323662L001973`; update/optional prompt runtime paths remain unverified on device).

## Glass Overlay Kit & GeckoView Prompt Placeholders (`glass-overlays`)
- **Unified Overlay Kit — Completed:** Built `EtchedOverlayKit` (`EtchedOverlayHost`, `EtchedDialog`, `EtchedSheet`, `EtchedAnchoredMenu`, `EtchedSnackbar`, `EtchedTooltip`, `EtchedChoiceSheet`, `WebPromptOverlay`), `OverlayRegistry`, `WebPromptQueue`, and `GlassAuditScreen`; migrated all non-glass dialogs, dropdowns, toasts, extension popup frame, and snackbars; wired all 25 `GeckoSession.PromptDelegate` callbacks (8 core prompts on glass kit, 17 safe defaults).
- **`RM-26` `[PromptDelegate]` Glass Color Picker Prompt (Effort: S):** Replace safe-default `dismiss()` in `GeckoEngine.kt` (`onColorPrompt`) with a glass `EtchedDialog`/`EtchedSheet` color swatch + hex picker. *Acceptance:* `<input type="color">` opens glass picker and updates input value or cancels cleanly.
- **`RM-27` `[PromptDelegate]` Glass Date/Time Picker Prompt (Effort: M):** Replace safe-default `dismiss()` in `GeckoEngine.kt` (`onDateTimePrompt`) with glass date/time wheel/grid sheets. *Acceptance:* `<input type="date|time|datetime-local">` opens glass picker and returns formatted ISO value.
- **`RM-28` `[PromptDelegate]` File & Folder Upload Prompt (Effort: S):** Route `GeckoEngine.kt` (`onFilePrompt`, `onFolderUploadPrompt`) to system `OpenDocument` / `OpenMultipleDocuments` / `OpenDocumentTree` (system-exempt) and complete `GeckoResult` with selected URIs or `dismiss()`. *Acceptance:* `<input type="file">` attaches chosen file and cancels cleanly on Back.
- **`RM-29` `[PromptDelegate]` Web Share API Prompt (Effort: S):** Route `GeckoEngine.kt` (`onSharePrompt`) to Android `Intent.createChooser` (system-exempt) and complete `GeckoResult` with `confirm()`/`dismiss()`. *Acceptance:* `navigator.share(...)` opens Android share sheet and resolves JS promise.
- **`RM-30` `[PromptDelegate]` Remaining GeckoView Prompts (Effort: M):** Implement UX for `onRedirectPrompt`, `onWebAuthnRelatedOriginPrompt`, `onRequestCertificate`, `onLoginSave`/`Select`, `onAddressSave`/`Select`, `onCreditCardSave`/`Select`, and `IdentityCredential` (`FedCM`) prompts currently safe-defaulting to `dismiss()` in `GeckoEngine.kt`. *Acceptance:* Each prompt completes `GeckoResult` cleanly via `EtchedOverlayKit` or system-exempt API.

## Known Unverified Assumptions (Device Verification Needed)
1. Live AMO `latest.xpi` download + WebExtension popup rendering (`uBlock Origin`) and `setAllowedInPrivateBrowsing` persistence across cold starts on physical phone network.
2. `GeckoView.BACKEND_SURFACE_VIEW` + `capturePixels()` + `onActivityResume()` multi-minute backgrounding behavior on Android 17 (`00323662L001973`).
3. `GeckoSession.PermissionDelegate` (Camera/Mic/Location/Notifications), `MediaSession` PiP entry, `AutofillManager` virtual node IDs, and `DownloadManager` file handoff on live websites.
4. `GeckoRuntimeSettings.setFontSizeFactor` visual scaling and `StorageController.clearData` (note: GeckoView 162 `StorageController.clearData(flags)` clears all matching storage globally without a timestamp filter; time-range filtering applies to SQLite `HistoryBookmarkDb`).
5. Favicons (`/favicon.ico` only, so sites that only declare `<link rel=icon>` fall back to the letter), Reader view heuristics on real articles, bookmark DB v1→v2 upgrade on an existing install, `bookmarks.html` import from Chrome/Firefox exports through the system file picker, and start-page shortcut pin/remove persistence.
6. Tab switcher List view and the start-page `Modifier.blur` behind the switcher (frame cost while open, Classic fallback) have not been verified on device.
