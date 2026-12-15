# Manual On-Device Test Checklist (arm64 Phone)

Install release build:
```bash
adb install -r app/build/outputs/apk/release/app-release.apk
```

1. **Cold start & shell-first paint:** Launch Etched; confirm the shell (pill + start page or stored tab thumbnail) paints immediately, then cross-fades cleanly into live content.
2. **Page load & perimeter comet:** Load `https://example.org` and `https://en.wikipedia.org`; confirm the center pill perimeter comet and `LoadingIndicator` animate and settle cleanly.
3. **Pill gestures, immersive auto-hide & tap equivalents:** Swipe pill left/right to switch tabs (haptic tick), swipe up for Tab Switcher, swipe down for Command Sheet; scroll down >24dp on a long page to auto-hide the pill (and system bars in *Pill + bars* mode), scroll up >12dp or tap the bottom 56dp edge to reveal (with blur ready immediately); test tap equivalents on every button.
4. **10 tabs + lazy restore after process kill:** Open 10 tabs across different sites, then run `adb shell am kill com.etched.browser` and relaunch. Confirm only the active tab loads immediately while the other 9 appear instantly in the switcher and load only when selected.
5. **Close + Undo (Tier 1):** Close an active tab; tap **Undo** within 6 seconds and verify the page returns immediately without reloading.
6. **Close + Reopen after 30s (Tier 2):** Close a tab, wait >30s, then long-press the pill's tab count (or open Switcher -> overflow -> Recently Closed) and reopen it; verify history/scroll restore.
7. **Private tab:** Open a Private tab via Tab Switcher; verify dark Haze glass theme, then force-stop & relaunch to confirm the Private tab was never written to disk.
8. **uBlock Origin & extension popup:** Open Settings -> Extensions -> Install **uBlock Origin**, accept the permission prompt, load a test ad page to confirm blocking, and open its browser-action popup sheet.
8a. **Start page:** Fresh install opens the start page (not a website). Verify greeting, full-width search field, up to 8 Shortcuts (bookmarks first, then recent sites, one per host), up to 3 Recently closed rows that reopen the tab, and the Extensions chip. A Private tab shows the private notice and no shortcuts/closed tabs. During onboarding, the uBlock row pill reads `Installing…` then `Installed` (or `Retry`).
8b. **Tab switcher backdrop & start-page preview:** Open the switcher from the start page; confirm the start page behind it is blurred (Glass on) or plain (Classic). Start-page tabs show a "Start page" preview, not a blank grey capture (layout modes: see item 23).
9. **Haze frosted glass & Classic fallback:** Toggle Glass vs Classic in Settings -> Appearance; confirm frosted sheets/omnibox/switcher render over the `capturePixels()` snapshot and Classic mode switches cleanly to solid `surfaceContainerHigh`.

## Command Sheet & Motion Checklist
10. **Open/close 10×:** Tap `⋮` and scrim 10×; confirm smooth spring open, 120ms blur cross-fade, no bottom gap under the dock, and no stuck/dropped frames.
11. **Drag dismiss & Back press:** Drag the sheet handle/body downward to dismiss with release velocity; reopen and press system Back (also test Back from Bookmarks/History/Downloads/Extensions sub-drawers).
12. **Desktop toggle:** Tap **Desktop** tile; verify `primaryContainer` fill + `onPrimaryContainer` icon/label cross-fade and desktop page reload.
13. **Reopen & Header Copy:** Close a tab, open menu, verify **Reopen** tile is enabled and restores it; tap header row (`encyclopedia.example`) to copy link.
14. **Dock buttons & Extension badge:** Verify **Back / Forward / Reload (Stop while loading) / Extensions / Share / Bookmark** (`primary` filled when saved); confirm `tertiary` dot badge on **Extensions** when uBlock has an active badge, tap = extensions sheet, long-press = extension manager.
15. **Live theme refresh:** With Etched open, change device wallpaper colors and toggle system Dark/Light mode; confirm icons, glass tint, and text contrast update immediately.

## Settings & About Checklist
16. **Settings layout & Live Preview:** Open Settings; confirm no topbar/banner or top-bar search icon and no Live Preview card on Main; open **Appearance**, drag **Glass Intensity** (`66%–78%`) and switch **Material You** / seed swatches / **Theme** / **Toolbar Position (Top/Bottom)**; verify the Live Preview card and pill position update immediately.
17. **Settings search:** Type `"https"` or `"zoom"` in the Settings inline search pill; tap a result and verify it opens the exact sibling page with the matching card highlighted.
18. **Sibling pages (all active, no Soon tags):** Visit Privacy & security (ETP, HTTPS-only, GPC, time-range Clear Data), Tabs & startup (Archive timing, Restore on launch, Closed history size, New tab behavior, Undo window), Search (default engine, suggestions toggle, custom engine URL), Extensions, Downloads (location + Ask each time), Site settings (per-site Camera/Mic/Location/Notifications toggles), Data & storage (async cache size + Clear data), and Advanced (Desktop default, Force dark, Text zoom 100% vs custom, Debug info overlay).
19. **About page:** Open About Etched; confirm clean minimalist layout with version/commit/GeckoView 162, tap **Copy debug info** (confirm no URLs/personal data in clipboard), open **What's new** and **Open-source licenses** (verify GeckoView `MPL-2.0` and Solar Icons `CC BY 4.0` by 480 Design).

## Release UI, Scroll & Newly Completed Features Checklist
20. **SurfaceView smooth scrolling & borderless UI:** Scroll a long Wikipedia article; confirm 120fps/smooth scrolling with no jank, no outlines/borders anywhere on glass cards/sheets/pills, and consistent Solar `Outline` / `Broken` icons on the floating pill bar.
21. **Tab pinning & Bookmarks/History management:** Pin a tab via the `Outline Pin` button in Tab Switcher (stays first, never archived); open Bookmarks/History drawers, search, rename a bookmark, and delete individual entries.
22. **Downloads, PiP, Permissions & Find:** Trigger a download with **Ask each time** enabled (confirm dialog -> DownloadManager), start media playback and press Home to verify Picture-in-Picture, trigger a site permission request (camera/location) to verify the prompt + Site Settings persistence, and use Find on Page to confirm `current/total` match counter + Prev/Next navigation.
23. **Cover-Flow, List & Link Peek:** Open Tab Switcher and switch between **Cover**, **Grid**, **List**, and **Stack**; long-press a link on a webpage to open **Link Peek** and test Open Tab / Background / Copy / Share.
24. **Etched Shield, Remote Hosts, Permission Radar & DoH:** Tap the shield badge in Command Sheet to open **Etched Shield** (`Shield` & `Permissions` tabs), test Pause/Resume (with native ETP sync), per-domain Allow/Block pills, **Manage Etched Shield** (EasyList, EasyPrivacy, **Remote Hosts & Filter Lists** presets or custom GitHub `blob`/HTTPS URL with Refresh/Toggle/Remove, **Test a URL or Domain**, custom rules with All/Block/Allow filters), test **Third-Party Cookies** & **DNS over HTTPS (DoH)** presets/custom URL in Privacy & security, and inspect **Permission Radar**.
25. **Mini-Player, Background Audio & Cast:** Play audio/video on a page; verify the frosted **Media Mini-Player** above the pill, test **Cast** route picker, and background the app to verify **Background Audio** foreground notification controls.
26. **Favicons, Reader, bookmark folders & import/export, shortcut pin/remove:** Visit a few sites, return to the start page and confirm real site icons on shortcuts, tab cards/List rows and the Bookmarks drawer (private tabs show none). Long-press a shortcut: **Pin to front** moves it first with a pin mark; **Remove** hides it and **Restore removed** brings it back (survives restart). Open an article, Menu > **Reader**: page becomes a clean article view with read time; Reader again restores it. In Bookmarks, edit a bookmark, set a folder and check the folder chips filter the list. Settings > Data & storage > **Export bookmarks** saves `bookmarks.html`; **Import bookmarks** with a Chrome/Firefox export shows "Imported N bookmarks" and keeps folders.
