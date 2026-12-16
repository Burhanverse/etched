# Safe-Area Audit (`docs/safe-area-audit.md`)

Branch `fix/safe-area`. Goal: web content must never render under the status bar/cutout or
under the floating pill by default.

## Root cause (verified on device `00323662L001973`, Etched 0.3.0/code 3)

1. **Unconditional edge-to-edge window, no native web margins.** `MainActivity.onCreate`
   calls `enableEdgeToEdge()`; `EtchedBrowserShell` hosts the single `GeckoView` in a
   `Box(Modifier.fillMaxSize())` via `PipVideoViewportHost`/`engineContentSlot` with zero
   top/left/right/bottom margins. Nothing in `core-ui`, `browser`, `app`, or `engine-gecko`
   called `GeckoView.setDynamicToolbarMaxHeight`/`setVerticalClipping`, set GeckoView layout
   margins, or forwarded window insets (repo-wide grep: only `enableEdgeToEdge`,
   `WindowInsets.statusBars/navigationBars` reads for pill/mini-player placement, and the
   immersive `systemBars` hide/show in `EtchedBrowserShell`).
2. **Forwarded `env(safe-area-inset-*)` measured 0 on all sides** on a
   `viewport-fit=cover` page (see before screenshot): `top=0px left=0px right=0px bottom=0px`.
   Sites that rely on `env()` therefore get no inset, and sites that ignore `env()` (fixed
   `top:0`/`bottom:0` headers/footers) rely entirely on where the native view sits — which
   was fullscreen/under the pill.
3. **Bottom fixed UI covered by the pill.** The pill is a Compose overlay drawn over a
   fullscreen GeckoView; with no reservation the page's fixed bottom bar (YouTube bottom
   nav, cookie banners, chat widgets) renders underneath it and cannot be tapped.
   Before screenshots: `docs/screens/safe-area/before-youtube.png` (YouTube bottom nav
   peeking out from under the pill), `docs/screens/safe-area/before-testpage.png`
   (`scripts/qa/safearea.html` fixed footer cut off by the pill, `env()` all zero).
4. **Top strip was accidental, not a designed backdrop.** The only top treatment was a
   translucent `surface.copy(alpha=0.28f)` scrim whose alpha follows pill auto-hide
   (`EtchedBrowserShell`), over the black window background — it fades out on scroll and is
   not tied to page theme, so the region above the page flashes/jumps and its icon contrast
   is incidental.

Note: on this device GeckoView's own layout viewport happened to start below the status
bar for the cover test page, but `env()` was still 0 and the bottom was unprotected; the
fix does not rely on Gecko-internal inset behaviour (see `docs/api-notes.md`).

## Fix summary

- `SafeAreaRules` (pure, unit-tested): safe-area vs edge-to-edge vs fullscreen plans,
  per-site override precedence, pill-region reservation, IME max/combine logic.
- Default safe-area mode: native margins on the GeckoView host
  (`max(statusBar, cutout)` top, cutout sides in landscape) + static themed status-bar
  backdrop (`MaterialTheme.colorScheme.surface`; GeckoView 162 has no theme-color delegate).
- Opt-in `Edge-to-edge websites` + per-site `Allow edge-to-edge`/`Force safe area` override
  (persisted, reset on clear-site-data): no native margins, real insets forwarded.
- Bottom: GeckoView dynamic-toolbar reservation (`setDynamicToolbarMaxHeight` +
  `setVerticalClipping`, signatures javap-verified) driven by pill visibility;
  `Page extends under the pill` off by default.
- Fullscreen (DOM/media): margins and reservation removed, system bars hidden, exact
  restore on exit. IME zeroes the reservation (no double inset).

## Device verification results

Filled in during Task 7 (adb tap tests per site). See `docs/manual-test.md`.
