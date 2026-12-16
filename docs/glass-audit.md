# Etched Glass Overlay Audit (`glass-audit.md`)

Static + GeckoView audit on branch `glass-overlays` (from `xt-layout-amo` `eecdaa0`).

**Safe-area re-audit (`fix/safe-area`, 2026-12-16):** the pill/menu/overlay glass pipeline is
unchanged (`capturePixels()` snapshot blur + 66–78% tint floor + `surfaceContainerHigh` solid
fallback); the only shell change near glass is removal of the old translucent status-bar scrim
(alpha followed pill auto-hide) and its replacement with a static role-colored backdrop *outside*
the web surface in safe-area mode. The GeckoView now sits below the status bar and its bottom is
clipped by the dynamic-toolbar reservation, so pill/menu backdrop captures no longer include a
status-bar strip. Before/after pill, menu, and overlay screenshots: `docs/screens/safe-area/`.

## 1. App & UI Overlays
| Kind | Trigger | File:Line | Current Impl | Glass | Planned Fix / Status |
|---|---|---|---|---|---|
| Site Permission Dialog | Web requests Camera/Mic/Loc/Notif | `EtchedBrowserShell.kt` | `EtchedDialog` (`EtchedOverlayHost`) | Yes | Migrated & registered |
| Download Confirm Dialog | Download when "Ask each time" on | `EtchedBrowserShell.kt` | `EtchedDialog` (`EtchedOverlayHost`) | Yes | Migrated & registered |
| Download Confirm Sheet | Native download confirm (ask/auto-start off) | `EtchedBrowserShell.kt` (sheet in `DownloadsScreen.kt`) | `EtchedSheet` (`EtchedOverlayHost`) | Yes | Registered in `OverlayRegistry` |
| Duplicate Download Sheet | Filename already exists | `EtchedBrowserShell.kt` (sheet in `DownloadsScreen.kt`) | `EtchedSheet` (`EtchedOverlayHost`) | Yes | Registered in `OverlayRegistry` |
| Download Options Sheet | Per-item speed limit / parts | `EtchedBrowserShell.kt` (sheet in `DownloadsScreen.kt`) | `EtchedSheet` (`EtchedOverlayHost`) | Yes | Registered in `OverlayRegistry` |
| Extension Popup Frame | Tap extension browser action | `EtchedBrowserShell.kt` | `EtchedSheet` (`EtchedOverlayHost`) | Yes | Migrated & registered (web content inside) |
| Tab Switcher Overflow | Tap 3-dot icon in Tab Switcher | `TabSwitcherScreen.kt` | `EtchedAnchoredMenu` | Yes | Migrated & registered |
| Start Shortcut Menu | Long-press start-page shortcut | `SecondaryScreens.kt` | `EtchedAnchoredMenu` | Yes | Migrated & registered |
| Bookmark Import/Export | Export or import `bookmarks.html` | `MainActivity.kt` | `EtchedSnackbar` | Yes | Migrated & registered |
| Copy Link Feedback | Tap header in Command Sheet | `MainActivity.kt` | `EtchedSnackbar("Link copied")` | Yes | Migrated & registered |
| Undo / Ext Snackbars | Close tab / AMO install event | `EtchedBrowserShell.kt` | `EtchedSnackbar` | Yes | Migrated & registered |
| Extension Install Sheet | AMO / `.xpi` install prompt | `ExtensionsScreen.kt` | `EtchedSheet` | Yes | Migrated & registered |
| Command Sheet | Tap 3-dot on pill | `CommandSheet.kt` | `GlassSurface` sheet | Yes | Registered in `OverlayRegistry` |
| Cast Route Sheet | Tap Cast in Mini-Player | `MediaMiniPlayer.kt` | `GlassSurface` sheet | Yes | Registered in `OverlayRegistry` |
| Link Peek Sheet | Long-press web link | `LinkPeekSheet.kt` | `GlassSurface` sheet | Yes | Registered in `OverlayRegistry` |
| Picker Sheet | 4+ choice setting | `EtchedPageKit.kt` | `EtchedChoiceSheet` | Yes | Delegates to `EtchedChoiceSheet` |
| Tab Switcher / Omnibox | Tap tab count / URL pill | `TabSwitcherScreen.kt`, `OmniboxOverlay.kt` | `SnapshotBlurBackdrop` | Yes | Registered in `OverlayRegistry` |

## 2. GeckoView `PromptDelegate` & Engine Prompts
| Callback / Delegate | Current Status in `GeckoEngine.kt` | Planned Action |
|---|---|---|
| `onAlertPrompt` | Implemented -> `WebPromptQueue` -> `EtchedDialog` | Glass (`WebPromptOverlay`) |
| `onButtonPrompt` | Implemented -> `WebPromptQueue` -> `EtchedDialog` | Glass (`WebPromptOverlay`) |
| `onTextPrompt` | Implemented -> `WebPromptQueue` -> `EtchedDialog` + `EtchedTonalField` | Glass (`WebPromptOverlay`) |
| `onChoicePrompt` | Implemented -> `WebPromptQueue` -> `EtchedChoiceSheet` | Glass (`WebPromptOverlay`) |
| `onAuthPrompt` | Implemented -> `WebPromptQueue` -> `EtchedDialog` | Glass (`WebPromptOverlay`) |
| `onBeforeUnloadPrompt` | Implemented -> `WebPromptQueue` -> `EtchedDialog` | Glass (`WebPromptOverlay`) |
| `onRepostConfirmPrompt` | Implemented -> `WebPromptQueue` -> `EtchedDialog` | Glass (`WebPromptOverlay`) |
| `onPopupPrompt` | Implemented -> `WebPromptQueue` -> `EtchedDialog` | Glass (`WebPromptOverlay`) |
| `onColorPrompt` | Safe default `dismiss()` + debug log | `PLACEHOLDER(RM-26)` |
| `onDateTimePrompt` | Safe default `dismiss()` + debug log | `PLACEHOLDER(RM-27)` |
| `onFilePrompt`, `onFolderUploadPrompt` | Safe default `dismiss()` + debug log | `PLACEHOLDER(RM-28)` |
| `onSharePrompt` | Safe default `dismiss()` + debug log | `PLACEHOLDER(RM-29)` |
| 12 remaining (`Redirect`, `Cert`, `WebAuthn`, `Autocomplete*`, `Identity*`) | Safe default `dismiss()` + debug log | `PLACEHOLDER(RM-30)` |
| `ContentDelegate.onContextMenu` | Implemented -> `LinkPeekSheet` | Glass (`LinkPeekSheet`) |
| `PermissionDelegate` (Content/Media) | Implemented -> `SitePermissionPrompt` -> `EtchedDialog` | Glass (`EtchedDialog`) |
| `onExternalResponse` (Download) | Implemented -> native manager (drain/refetch) -> glass confirm sheet | Glass (`EtchedDialog`) |
| `WebExtensionController.PromptDelegate` | Implemented -> `ExtensionInstallPromptDialog` -> `EtchedSheet` | Glass (`EtchedSheet`) |

## 3. System-Exempt Overlays (Cannot Be Glass)
- Android runtime-permission dialogs (`POST_NOTIFICATIONS`, Camera/Mic/Location OS prompts)
- System document/file picker (`ActivityResultContracts.OpenDocument` / `CreateDocument`)
- Android system share sheet (`Intent.createChooser`) & system Cast settings (`Settings.ACTION_CAST_SETTINGS`)
- Biometric prompt, OS notifications, IME (soft keyboard), and system text-selection floating toolbar
