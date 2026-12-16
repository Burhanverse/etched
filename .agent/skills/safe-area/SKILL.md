---
name: safe-area
description: Use whenever changing window insets, edge-to-edge, status/nav bar handling, GeckoView layout/margins, dynamic-toolbar clipping, IME sizing, fullscreen/PiP chrome, or the floating pill's effect on web content.
---

# Safe Area Invariants

1. **Single source of truth:** all web-viewport inset math goes through `SafeAreaRules.compute`
   (`browser/.../SafeAreaRules.kt`) — never hand-roll inset arithmetic in Compose or Gecko code.
   Pure-rule changes need unit tests in `SafeAreaRulesTest`.
2. **Default is safe, never edge-to-edge:** web content starts below `max(status bar, cutout)`
   (top) and respects cutout sides in landscape via *native margins* on the GeckoView host, so
   fixed/sticky headers work even when a site ignores `env(safe-area-inset-*)`. Edge-to-edge is
   opt-in only (global setting or per-site override, override wins; reset on clear site data).
3. **Fullscreen is the only true edge-to-edge state** (DOM/media fullscreen, `isFullscreen`):
   margins/reservation zeroed, system bars hidden, exact restore on exit — no double inset.
4. **Status-bar backdrop:** static, outside the renderer, Material role color only
   (`surface`), no outlines, no alpha animation tied to scroll/pill state (must not flash/jump).
5. **Pill–viewport bottom sync:** Viewport bottom follows pill state; never a static reservation while the pill is hidden. When *Page extends under pill* is Off (default), content reserves `pillRegionPx` while visible (`0f`) and interpolates via `setDynamicToolbarMaxHeight` + `setVerticalClipping(clipping - reservation)` to `navHiddenBottom` (nav/gesture inset when `PILL_ONLY`, `0` when `systemBarsHidden`) as it hides; when On, content always uses full height (`reservation = 0`). Never animate Android margins per scroll frame.
6. **Insets forwarding:** `GeckoSafeAreaBridge` (in `:engine-gecko` package `org.mozilla.geckoview`) forwards `GeckoDisplay.safeAreaInsetsChanged` and `windowInsetsChanged` explicitly at attach/layout/size-change/resume/focus-restore; in safe-area mode, non-bottom `env()` insets are `0`.
7. **IME:** keyboard visible ⇒ pill reservation/clipping = 0 and `bottomMarginPx = imeBottomPx`; never sum nav + IME insets (`effectiveBottomInsetPx` = max) or forward `bottom > 0`. Address editing / find-in-page (`chromeOwnsIme`) must not resize the website.
8. **First load ordering:** the selected tab's first navigation waits until the engine is started
   and the view is attached and measured with current insets applied; replay insets on first
   `onSizeChanged`.
9. **Glass unchanged:** pill/menu/overlay blur still uses `capturePixels()` snapshots with the
   tint floor and solid fallback; safe-area changes must not make any overlay transparent.
   Pull-to-refresh indicator sits just below the status-bar backdrop; tab thumbnails must not
   contain a status-bar strip (they capture the already-margined surface).
10. **Compat script (RM-31, deferred):** an `env()`-ignoring fixed-header content script may
    only run in edge-to-edge mode, only for bounded top anchors, never in safe-area mode, and
    must cancel broad DOM work while scrolling.

## Commands
```bash
bash scripts/guard/check-all.sh
nice -n 15 ionice -c 3 ./gradlew :browser:testDebugUnitTest --tests "com.etched.browser.browser.SafeAreaRulesTest" --max-workers=2 --no-daemon -Dorg.gradle.jvmargs="-Xmx2g"
```

## Done When
- `SafeAreaRulesTest` + `check-all.sh` pass; device tap tests in `docs/manual-test.md` pass
  (default mode: every top/bottom fixed control visible and tappable); docs synced
  (`safe-area-audit.md`, `api-notes.md`, `FEATURES.md`, `ROADMAP.md`, `manual-test.md`).
