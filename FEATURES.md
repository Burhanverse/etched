# Etched Features

Complete reference of user-facing features available in **Etched `0.7.0`** on Android (`arm64-v8a`, Android 12+ / API 31+, built on GeckoView `162`).

> **Note:** Etched is an independent open-source browser licensed under `GPL-3.0-only`. It is built on Mozilla GeckoView and is not affiliated with Mozilla.

---

## Platform & Architecture

- **Engine:** Mozilla GeckoView `162.0.20261214154921` Lite (`arm64-v8a`) with stock Firefox for Android identity parity.
- **OS support:** Android 12 and newer (`minSdk 31`, `targetSdk 36`, `compileSdk 37`).
- **Signing & builds:** Release APKs use APK Signature Scheme v2 and v3 (`enableV1Signing = false`). Store and F-Droid builds can omit the self-updater with `-Petched.updaterEnabled=false`.
- **Modular codebase:** `:engine-api`, `:engine-gecko`, `:browser`, `:sync-online`, `:sync-mozilla`, `:core-ui`, and `:app`.
- **Privacy defaults:** Zero Etched analytics, telemetry, ads, or remote crash-reporting SDKs. Android cloud backup and device-to-device transfer are disabled (`allowBackup="false"`).

---

## Engine, Web Compatibility & Extensions

- **Stock Gecko rendering:** GeckoView content engine with coherent user-agent and runtime signals (`UserAgentPolicy`), keeping sites working reliably without spoofing other browsers.
- **WebExtensions (`.xpi`):**
  - Browse and install add-ons from Mozilla Add-ons (`addons.mozilla.org`), including one-tap **Install uBlock Origin**.
  - Interactive extension popups, toolbar actions, extension options/settings pages, permission prompts, private-tab allow toggle, and removal.
  - **Etched XT** management page for built-in browser extensions (`etched_shield`, `etched_media`, `etched_theme`) with per-extension enable and private-tab toggles.
- **Built-in browsing tools:**
  - **Reader view** for clean article reading.
  - **Find in page** bar docked above the keyboard with match counts and previous/next navigation.
  - **Pull to refresh** with deliberate sticky resistance, rubber-band drag curve, haptic arm feedback, and inner-scroll/gesture awareness.
  - **Per-tab Desktop mode** and global **Desktop Site by Default** (automatically defaults on for `sw720dp+` tablets/foldables unless you explicitly toggle it).
  - **Text zoom** scaling (`Settings → Advanced`) and **Force Dark Web Pages**.
  - **Error & crash recovery pages** with clear diagnostics, offline messaging, and reload recovery.
  - **External link preview** (optional): open external `http`/`https` links in a temporary private preview sheet before opening a full tab.
- **Passkeys & System Autofill:**
  - Website **passkey** support via Android Credential Manager (`CREDENTIAL_MANAGER_SET_ORIGIN`, `CREDENTIAL_MANAGER_QUERY_CANDIDATE_CREDENTIALS`) and Play Services FIDO2.
  - System **Autofill** forwarding (e.g., Proton Pass, Google Password Manager) in regular tabs; strictly disabled in private tabs and external link previews.

---

## Tabs, Spaces & Navigation

- **Four tab switcher layouts:** Switch between **Cover Flow**, **Grid**, **List**, and **Stack** directly from the tab overview (`Appearance → Tab Switcher Style` or quick toggle).
  - **Vertical Cover Stack:** Smooth card-stack layout with peek strips, continuous depth/scale motion, active card focus, sideways swipe-to-close with undo, and tap-to-open transitions.
  - **Adaptive Grid:** Responsive card grid sized cleanly across phones, landscape screens, and tablets.
- **Tablet tab strip:** Glass tab strip across the top of expanded-width windows (`840dp+`), respecting profiles, private mode, and Spaces. Toggleable in **Settings → Tabs & startup → Show tab strip on tablets**.
- **Spaces, Essentials, Pinned Tabs & Folders:**
  - Organize tabs inside the active profile using **Spaces** (accessible via a frosted drop-down chip in the tab switcher).
  - Pin frequently used sites as **Essentials** in a wrapping icon grid.
  - Create **pinned tabs** and **tab folders** to group related pages.
- **Split View:** Browse two tabs side by side with a touch-friendly resizable divider, safe rotation/background handling, and hinge-aware layout on foldables.
- **Tab lifecycle & recovery:**
  - **Restore Tabs on Launch** (optional) with lazy session restoration, delayed restore progress bar (no flash on instant cached restores), and neutral loading covers (no stale screenshot previews).
  - **Archive Inactive Tabs** after a configurable duration (`Archived Tabs` management list), keeping pinned/active essentials protected.
  - **Undo Close Window** (configurable duration) and persistent **Closed-Tab History Size** limits.
  - **New Tab Behavior:** Open either the customizable **Start Page** or a **Blank** tab.
  - **Exit on back at homepage:** Off by default (backgrounds app); optional double-back exit.
- **Bottom-docked Omnibox & Search:**
  - Animated bottom search bar sitting cleanly above the keyboard (`WindowInsets` IME animation) and navigation area.
  - Merged leading **search engine logo chip** that opens an anchored engine picker.
  - Grouped **live search suggestions**, **"Paste and go"**, **history suggestions**, **bookmark suggestions**, **open-tab suggestions**, and **inline URL autocomplete** (all individually toggleable).
  - **Built-in search engines:** DuckDuckGo (default), Google, Brave Search, Startpage, Kagi, and Ecosia.
  - **Custom search engine:** Configure any name, search URL template (`{q}`), and optional suggestion URL template (`{searchTerms}`).
  - **Separate Private tab search engine:** Choose `"Same as normal tabs"` or any built-in/custom engine exclusively for private tabs, keeping private queries off your normal search engine.
  - **Reverse image search (opt-in, off by default):** After one-time consent disclosing third-party upload, search public `http`/`https` images via **Google Lens** or **Bing Visual Search** (blocks `data:`, `blob:`, `file:`, and local/private IP hosts).

---

## Adaptive, Landscape & Foldable Layouts

- **Shared window classes:** Adapts dynamically to the current window size (`Compact <600dp`, `Medium 600–839dp`, `Expanded 840dp+`; short height `<480dp`), preserving open tabs, typed text, and sheets across fold, unfold, rotation, and multi-window resizing.
- **Content width cap (`560dp`):** Pages, sheets, omnibox, and bottom bar stay comfortably proportioned on large screens while web content spans edge-to-edge.
- **Adaptive grids:** Tabs, homepage shortcuts, and bookmarks scale columns automatically (`GridCells.Adaptive(150dp)`).
- **Short-height landscape support:** Scrollable sheets and menus, side cutout insets, compact cover-stack fit, and IME-friendly omnibox without fullscreen keyboard takeover.
- **Expanded-width desktop-class layouts:** Two-pane **list + detail Settings** and anchored glass popups instead of full-width bottom sheets.
- **Foldable postures (`androidx.window:window:1.5.0`):** Hinge-safe layout avoidance plus **tabletop** and **book** posture adaptations for Split View and video playback.

---

## Privacy & Security

- **Etched Shield** (`Settings → Privacy & security → Etched Shield` and per-site toggle in CommandSheet):
  - **Bundled local filters:** EasyList Core (ads), EasyPrivacy Core (trackers), and EasyList cosmetic rules ship locally inside the APK.
  - **Cosmetic ad hiding:** Domain-indexed, cached CSS/procedural element hiding with bounded observers.
  - **Auto-dismiss cookie banners:** Built-in autoconsent script aimed at rejecting optional cookies (with per-site pause honoring Shield status).
  - **Remote hosts & filter lists (opt-in):** Built-in presets for **StevenBlack Hosts**, **OISD Small**, and **Peter Lowe**, plus custom HTTPS EasyList/hosts URLs.
  - **Custom filter rules:** Write and manage custom blocking/allowing rules.
  - **URL / Domain Tester:** Inspect whether any URL or domain is matched by active rules.
  - **Allowlisted Sites:** Per-profile Shield pause list.
- **Tracking Protection:** `Off`, `Standard` (default), or `Strict` GeckoView Enhanced Tracking Protection (`network.prefetch-next` and `network.predictor.enabled` disabled).
- **Third-party Cookie Policies:**
  - `Allow all`
  - `Block third-party trackers`
  - `Block all third-party`
  - `Isolate cross-site (ETP)` *(default)*
  - `Block all` (shows a warning dialog that sign-ins will stop working)
- **Global Privacy Control (GPC):** Optional toggle (`Off` by default) signaling sites not to sell or share data.
- **Clean tracking links:** Automatically strips known tracking query parameters (`On` by default).
- **Block popups & redirects:** Guards against unsolicited popups and hidden redirects while allowing legitimate sign-in/OAuth flows and providing an **"Open anyway"** action for blocked popups.
- **DNS over HTTPS (DoH):** `Off` (default), `Auto`, or `Strict` modes with **Cloudflare**, **Quad9**, **NextDNS**, **Mullvad**, **AdGuard**, or a **custom HTTPS URL**.
- **HTTPS-Only mode:** Optional toggle (`Off` by default) upgrading navigations to HTTPS.
- **Site permissions & Permission Radar:** Per-site controls for Location, Camera, Microphone, Notifications, and related runtime permissions (`Settings → Privacy & security → Site settings`).
- **Private tabs:**
  - Isolated cookies, storage, history, favicons, thumbnails, and downloads cleared when closed.
  - Protected with `FLAG_SECURE` (blocks screenshots and Recents previews).
  - Autofill disabled, remote search suggestions **Off** by default, and **Open links in apps** always asks before leaving the browser.
  - *Honest limit:* Private tabs do not hide traffic from your ISP, DNS resolver, or visited sites. Downloaded files remain on device.
- **Browsing Profiles & Profile Lock:**
  - Create multiple isolated profiles (custom name and icon) with separate cookies, storage, history, bookmarks, shortcuts, tabs, Spaces, permissions, and per-site app-link choices.
  - Simple single-profile mode toggle if you only want Default.
  - **Per-profile device authentication lock** (biometric or screen lock, including Default): locks on background and when switching away; hides tabs, thumbnails, history, bookmarks, suggestions, essentials, start page, recently closed, media notifications, PiP, split view, links, PWAs, and Recents previews while locked; requires auth to unlock, turn off the lock, or delete a locked profile. If no device screen lock is configured, locked profiles remain protected with a clear message.
  - *Honest limit:* Installed WebExtensions are shared globally across profiles in GeckoView.
- **App Links (`Open links in apps`):**
  - Modes: `Ask` (default), `Always`, or `Never`, plus **Clear remembered app choices**.
  - Intercepts `https://` App Links, `intent://`, and custom schemes early with a frosted-glass confirmation popup displaying the app icon and name (never raw intent URLs) with **Remember for this site**, **Open**, and **Stay**.
  - Prevents Play Store fallback loops by loading `browser_fallback_url` or web URLs in-browser when declined or uninstalled.
  - Keeps typed URLs and sign-in/OAuth flows inside Etched; private tabs always ask.

---

## Translation

- **On-device translation (default):** Powered by Mozilla translation models downloaded via Remote Settings with **Wi-Fi-only model downloads** (`On` by default), **target language** selection, **auto-offer toggle**, **Always translate** / **Never translate** language lists, and **Never translate** site exceptions.
- **Yandex Translate (opt-in):** Disabled by default; requires explicit user consent before sending any page URL or content to Yandex.

---

## Sync, Backup & Data Management

- **Mozilla Sync (Unofficial, opt-in):**
  - The only live two-way sync in Etched.
  - Sign in on Mozilla's own isolated `accounts.firefox.com` page (Etched never reads or stores your password).
  - Tokens, account keys, and Send Tab state are encrypted with non-exportable AES-256-GCM keys in **Android KeyStore**.
  - **Read-only preview by default:** Remote writes stay behind a separate **Allow writing changes** toggle (`Off` by default) with conflict checks and a local safety backup before importing.
  - Supports **Sync bookmarks**, **Auto-sync in background**, **Import into Etched**, and clean sign-out wiping all local tokens/caches.
  - *Disclaimer:* Unofficial integration; may stop working if upstream services change.
- **Backup & Restore (Local folder & WebDAV):**
  - Versioned, timestamped snapshots compressed and encrypted on-device with **AES-256-GCM**, **PBKDF2-HMAC-SHA256 (600,000 iterations)**, and **HKDF-SHA256**.
  - Supports **Local folder** (e.g., Syncthing, Nextcloud app, SD card) and **WebDAV** (direct HTTPS server).
  - Manual backup plus optional **daily/weekly schedule**, configurable **Keep last N backups**, passphrase change, disconnect, and remote backup deletion.
  - Carries profiles, bookmarks, folders, shortcuts, history, Spaces, non-private open/closed tabs, settings (including private search engine), site permissions, translation rules, web apps/shortcuts, and AMO add-ons list.
  - **Never backs up** private tabs, cookies, logins, passwords, page form data, Mozilla account tokens, or encryption keys.
  - **Safe Restore:** Validates archives before previewing, lets you choose **merge** or **replace**, creates an automatic local safety snapshot first, and pauses Mozilla sync writes until you review and re-enable them.
  - Prompts cleanly to reinstall backed-up extensions and pin restored app shortcuts.
- **Full-screen data pages:**
  - **Bookmarks:** Full-screen page with folders, search, edit, organize, adaptive grid/list display, and HTML/file **Import & Export bookmarks**.
  - **History:** Full-screen searchable browsing history with per-item removal and clear controls.
  - **Downloads:** Full-screen page with live search, paste-URL download bar, newest-first list, middle-ellipsized filenames (extensions always visible), **Clear finished**, progress bar shown only while unfinished, and header Settings shortcut returning directly to Downloads.
- **Clear browsing data:** Choose time ranges (**Last hour**, **Last 24 hours**, **Last 7 days**, **All time**) and clear history, cookies/site data, cache, or all.

---

## Downloads, Media & Android Integrations

- **Native download manager:**
  - Supports HTTP/HTTPS `GET`, `POST`, `blob:`, and `data:` downloads (including generated page exports and image long-press downloads).
  - **Pause, resume, cancel, retry, rename, share, delete, and tap-to-open** with persistent progress notifications and `DownloadForegroundService` / `DownloadTransferJobService`.
  - Configurable in **Settings → Downloads:** Download location, **Ask each time**, **Unmetered networks only**, **Speed limit**, **Retries**, **Simultaneous downloads** (default `3`), and **Parallel parts** (segmented downloads, `0 = auto`).
  - Private-tab downloads and `blob:`/`data:` URLs are excluded from persistent history.
- **Media & Picture-in-Picture:**
  - System **Picture-in-Picture (PiP)** and in-app floating mini-player controls.
  - Optional **Background Audio** playback (`MediaPlaybackService` foreground media controls notification).
- **Standalone Web Apps (PWAs) & Site Shortcuts:**
  - **Add to Home screen** as either a standalone Web App (`WebAppActivity`) or a site shortcut.
  - Manage installed apps and site permissions/external link rules in **Settings → Web apps**.
- **Android system integrations:**
  - **Quick Settings Search Tile** (`SearchTileService` — "Search in Etched").
  - **Home Screen Search Widget** (`EtchedSearchWidgetProvider` — lightweight `RemoteViews`, zero extra dependencies).
  - **Share Sheet (`ShareActivity`):** Accepts `ACTION_SEND` (`text/plain`) links/queries directly into Etched while keeping `ACTION_VIEW` on `MainActivity`.
- **In-app GitHub Updater** *(omitted when built with `-Petched.updaterEnabled=false`)*:
  - Release channel selection (`Stable` / prerelease), **Auto-check for updates**, **Notify on launch**, and **Allow metered downloads**.
  - Verifies downloaded APKs against **SHA-256 checksums** and matching release **APK v2/v3 signing certificate**.

---

## Design, Customization & Accessibility

- **Frosted glass UI:** Hardware-accelerated `RenderEffect` backdrop blur (API 31+), subtle monochrome **backdrop film grain** (drawn once on the blur layer, never over content or fallbacks), zero outlines/borders, and clean solid fallback when glass is off or **Reduced Transparency** is active.
- **Themes & live color matching:**
  - **Theme modes:** `System`, `Light`, `Dark`, and pure `Black` (AMOLED).
  - **Material You** dynamic palette with curated fallback accent swatches.
  - **Match active tab colors:** Tints UI accents from the active website's theme color.
  - **Status bar follows page color:** Seamless top edge matching the active webpage.
- **Navigation bars & scrolling:**
  - **Toolbar Position:** `Bottom` or `Top`.
  - **Bottom Bar Style:** `Auto` (docks only when the page owns a bottom bar), `Floating` (pill), or `Docked`.
  - **Immersive Scrolling:** `Off`, `Pill only`, or `Pill + bars`.
  - **Edge-to-Edge Websites:** Safe-area default (`Off`) with global toggle and **per-site overrides**.
  - **Page Extends Under Pill:** Optional toggle controlling whether web content renders behind a hidden pill region.
  - Unified red-gradient perimeter / bar loading indicator matched to the resolved bar mode.
- **Customizable Command Sheet:** Editable paged **4×2 action grid** (`+ Page`, `Del page`, `Reset`, reorder, remove) featuring Find, Reopen, Bookmarks, History, Downloads, Desktop, Translate, Settings, Home screen, Reader, Shield, Extensions, Send, and Copy link, plus the per-site Shield toggle and navigation row.
- **Customizable Homepage (Start Page):** Toggle **Shortcuts** (rows, pin/unpin, hide hosts, fill with most visited) and **Recently closed** (item count, clear), plus reorder section priority.
- **Icons & motion:** **Solar Icons** (`CC BY 4.0` by 480 Design), **consistent 3-tier control sizing** (`48dp` large / `40dp` medium / `32dp` small with `48dp+` touch targets), spring/layer animations respecting **Reduced Motion**, and **TalkBack** live regions/content descriptions.
- **Diagnostics:** Optional **Debug Info Overlay**, **Device & Engine Diagnostics**, **Show Onboarding** replay, and **Glass Audit** screen.

---

## Settings Map

All 21 destinations in **Settings**:

| Group | Page | Purpose |
|---|---|---|
| Personalize | **Appearance** | Theme, Material You, tab colors, status bar, glass, tab switcher style, toolbar, bottom bar, immersive scrolling, edge-to-edge |
| Personalize | **Homepage** | Shortcuts, rows, most visited fill, recently closed, section order |
| Personalize | **Profiles** | Single-profile toggle, create/edit/delete profiles, per-profile lock |
| Browsing | **Tabs & startup** | Archiving, launch restore, tablet tab strip, closed history, undo close, new tab behavior, back exit, pull-to-refresh, link preview, App Links |
| Browsing | **Search** | Normal & private search engines, custom engine, suggestions, autocomplete, reverse image search, clear search history |
| Browsing | **Translation** | Auto-offer, target language, Wi-Fi-only models, language/site rules, Yandex consent |
| Browsing | **Downloads** | Location, ask each time, unmetered only, speed limit, retries, concurrent limit, parallel parts |
| Browsing | **Web apps** | Installed standalone PWAs and site shortcut management |
| Browsing | **Extensions** | Browse add-ons, installed `.xpi` management, Etched XT link |
| Browsing | **Etched XT** | Built-in extension toggles and private-tab allowance |
| Browsing | **Privacy & security** | Tracking protection, cookies, Etched Shield, GPC, link cleaning, popup/redirect blocking, DoH, HTTPS-Only, clear data, site settings |
| Browsing | **Etched Shield** | Bundled filters, cosmetic hiding, autoconsent, remote lists, custom rules, URL tester, allowlist |
| Browsing | **Site settings** | Per-site runtime permissions and Permission Radar |
| Browsing | **Data & storage** | Import/export bookmarks, time-range browsing data clearing |
| System | **Sync & backup** | Hub linking Mozilla sync and Backup & restore |
| System | **Mozilla sync** | Unofficial opt-in Firefox/Zen sync, read-only preview, gated writes |
| System | **Backup & restore** | Local folder & WebDAV encrypted backups, schedule, retention, restore preview |
| System | **Default browser** | System default browser shortcut |
| System | **Advanced** | Desktop default, force dark web, background audio, text zoom, debug overlay, onboarding replay, diagnostics |
| System | **About** | Version, GeckoView info, updater controls, Privacy Policy, Terms, Licenses, source links |
| Diagnostics | **Glass Audit** | Internal surface inspection screen for frosted glass rendering |

---

## Privacy & Legal

- **Privacy Policy:** [PRIVACY.md](PRIVACY.md)
- **Terms of Use:** [TERMS.md](TERMS.md)
- **Open-Source Licenses:** [LICENSES.md](LICENSES.md)
- **License:** `GPL-3.0-only` ([LICENSE](LICENSE))
