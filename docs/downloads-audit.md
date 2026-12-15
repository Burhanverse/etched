# Etched Downloads Audit (`feat/downloads` Task 1)

Audit of Etched's existing download handling on `feat/pip-media` (`465a5d3`) prior to replacing Android `DownloadManager` with the native Etched download engine adapted from ClintGecko (`GPL-3.0`).

## 1. Current Touchpoints

### `:engine-api`
- [`EngineApi.kt`](../engine-api/src/main/kotlin/com/etched/browser/engineapi/EngineApi.kt#L44):
  `EngineSessionListener.onDownloadRequested(url: String, fileName: String, totalBytes: Long)` — receives only `(url, fileName, totalBytes)`; drops `WebResponse` headers (`Content-Disposition`, `Content-Type`, `Content-Length`), status code, `InputStream` body, `Referer`, `User-Agent`, and owning tab private status.
- [`Models.kt`](../engine-api/src/main/kotlin/com/etched/browser/engineapi/Models.kt#L121-L133):
  - `DownloadRecord(id, fileName, url, bytesTotal, completed)` — flat record without status, progress, MIME, URI, host, wait reason, or error fields.
  - `LinkPeekRequest(url, title, linkText)` — long-press link preview model; does not yet capture image `srcUri` / `ContextElement.type` or download action.
- [`AmoOriginPolicy.kt`](../engine-api/src/main/kotlin/com/etched/browser/engineapi/AmoOriginPolicy.kt):
  AMO `.xpi` origin/URL policy used to route extension installs to `GeckoExtensionsManager` instead of downloads.

### `:engine-gecko`
- [`GeckoEngine.kt`](../engine-gecko/src/main/kotlin/com/etched/browser/enginegecko/GeckoEngine.kt#L1733-L1764):
  - `ContentDelegate.onExternalResponse(session: GeckoSession, response: WebResponse)`:
    Currently extracts `response.uri.substringAfterLast('/').ifBlank { "download" }` and calls `listener.onDownloadRequested(response.uri, fileName, 0L)`. Does **not** read `Content-Disposition`, `Content-Length`, `Content-Type`, `response.body`, `response.statusCode`, session `isPrivate`, `User-Agent`, `Referer`, or check `.xpi` extension installs; does not close `response.body` or drain `blob:`/`data:`/`POST` streams.
  - `ContentDelegate.onContextMenu(session, screenX, screenY, element)`:
    Currently checks `element.linkUri` only and emits `listener.onLinkLongPress(LinkPeekRequest(...))`. Ignores `element.type == TYPE_IMAGE` / `element.srcUri` and has no download-link / save-image handoff.
  - `NavigationDelegate.onLoadRequest`:
    Intercepts AMO `.xpi` URLs via `onAmoXpiRequested` (`AmoOriginPolicy.isAmoXpiUrl`). Non-AMO `.xpi` responses arriving via `onExternalResponse` are not yet routed to `extensionsManager.installFromUrl`.
  - Missing Gecko pref: `browser.download.open_pdf_attachments_inline=false` is not yet set, so attachment PDFs render inline instead of triggering `onExternalResponse`.

### `:browser`
- [`DownloadStore.kt`](../browser/src/main/kotlin/com/etched/browser/browser/DownloadStore.kt):
  Reads/writes `filesDir/downloads.json` (capped at `MAX_DOWNLOADS = 100`), storing `id`, `fileName`, `url`, `bytesTotal`, `completed`.
- [`BrowserSettingsStore.kt`](../browser/src/main/kotlin/com/etched/browser/browser/BrowserSettingsStore.kt#L66-L67):
  Persists `downloadLocation` (`"Downloads"` default, `"Downloads/Etched"`) and `downloadAskEachTime` (`false` default).
- [`TabManager.kt`](../browser/src/main/kotlin/com/etched/browser/browser/TabManager.kt#L36,L411-L417):
  Forwards `onDownloadRequested` to `MainActivity` `onDownload` callback and `onLinkLongPress` to `MainActivity` on main thread. `archiveIdleTabsNow()` and `closeTab()` close `EngineTabSession` directly without checking active inline/POST drains or notifying active tab transfers.

### `:core-ui`
- [`EtchedBrowserShell.kt`](../core-ui/src/main/kotlin/com/etched/browser/coreui/EtchedBrowserShell.kt#L1479-L1489):
  Shows an `EtchedDialog` (`"Download file?"`) when `pendingDownloadFileName != null`. Note: Etched's entire UI (`core-ui`) is **Jetpack Compose** (`EtchedOverlayKit`, `EtchedPageKit`, `FloatingPillBar`, `SettingsScaffold`, `Haze`), not Android Views.
- [`CommandSheet.kt`](../core-ui/src/main/kotlin/com/etched/browser/coreui/screens/CommandSheet.kt#L112,L591-L612,L887):
  Has a `"Downloads"` menu tile (`MenuTileSpec("downloads", ...)`), a `SheetSubDrawer.DOWNLOADS` list (currently opens system `ACTION_VIEW_DOWNLOADS` on row tap), and a bottom dock / drawer entry.
- [`SettingsScreen.kt`](../core-ui/src/main/kotlin/com/etched/browser/coreui/screens/SettingsScreen.kt#L142,L275,L1312-L1358):
  `SettingsDestination.DOWNLOADS` (`DownloadsSettingsPage`) with `Download Location` picker (`Downloads` / `Downloads/Etched`), `Ask Each Time` switch, and recorded count summary; registered in `PageRegistry.kt` (`"settings_downloads"`).

### `:app`
- [`MainActivity.kt`](../app/src/main/kotlin/com/etched/browser/MainActivity.kt#L344-L349,L658-L669,L813-L828):
  - `enqueueSystemDownload(url, fileName, totalBytes)` delegates HTTP fetches to `android.app.DownloadManager` (`VISIBILITY_VISIBLE_NOTIFY_COMPLETED`, `setDestinationInExternalPublicDir`) and immediately appends `DownloadRecord(..., completed = true)` to `downloads.json` regardless of whether the download actually succeeded, failed, or came from a private tab.
  - `onOpenSystemDownloads` fires `Intent(DownloadManager.ACTION_VIEW_DOWNLOADS)`.
  - `POST_NOTIFICATIONS` launcher (`requestNotifPermissionLauncher`) is already declared on `MainActivity`.
  - Cold start: `MainActivity` defers `engine.start()` via `OnPreDrawListener` and loads `downloadStore.readDownloads()` off-main-thread on `BgExecutors.io`.

## 2. What Must Survive (Characterization Contract)
1. `BrowserSettingsStore` persistence of `downloadLocation` (`"Downloads"` / `"Downloads/Etched"`) and `downloadAskEachTime` (`Boolean`), plus any newly added download preferences.
2. `DownloadStore` JSON roundtrip and corrupt-file resilience during any migration/compatibility path.
3. `TabManager` forwarding of download requests and `LinkPeekRequest` long-presses, and strict private-tab non-persistence (`tabs.json`, `closed.json`, history, thumbnails).
4. AMO `.xpi` install interception in `onLoadRequest` + extension `.xpi` routing to `GeckoExtensionsManager` rather than file downloads.
5. Cold-start invariant: shell renders first frame before `GeckoEngine.start()`, and no download DB, notification channel, or service initializes on startup.
6. UI toolkit invariant: all new Downloads UI, confirm sheet, snackbar, and settings pages are built in Jetpack Compose using `core-ui`'s `EtchedPage`, `EtchedOverlayKit` (`OverlayRegistry` + `GlassAuditScreen`), `EtchedTheme` roles, `SolarIcons`, zero outlines/borders, and `EtchedMotion`.

## 3. Gaps Addressed by Native Engine
- Replace `android.app.DownloadManager` with `GeckoWebExecutor`-backed segmented + single-stream downloader.
- Support `blob:`, `data:`, `POST` responses (drain immediately into private cache temp file before prompt), cookie/auth-protected URLs (via `GeckoWebExecutor` normal vs `FETCH_FLAGS_PRIVATE` jar, zero cookie persistence), and `browser.download.open_pdf_attachments_inline=false`.
- Lazy SQLite/Room persistence for non-private downloads only; memory-only + masked `VISIBILITY_SECRET` notifications for private tabs.
- Foreground `dataSync` service (with API 35 `onTimeout`), API 34+ user-initiated data-transfer `JobService`, network monitor, rate-limited notification queue, MediaStore `IS_PENDING` / direct seekable write, and Compose glass UI.
