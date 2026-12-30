# Privacy Policy — Etched Browser

Etched is an open-source Android web browser built on GeckoView. We do not run servers to collect your browsing history, analytics, or crash reports. This policy explains, based strictly on Etched's source code, what data stays on your device, what leaves it, when, and how you can control or delete it.

---

## 1. Summary

- **No Etched telemetry, analytics, or ads:** Etched includes zero analytics SDKs, ad SDKs, or remote crash-reporting SDKs.
- **Browsing data stays on your device:** Bookmarks, history, tabs, downloads, site permissions, and settings are stored in Android's private app storage (excluded from Android cloud backup and device-to-device transfer).
- **Network connections you should know about:** Websites you visit, **live search suggestions (on by default in regular tabs)**, **GitHub release update checks (on by default in updater-enabled builds)**, **GeckoView's built-in Safe Browsing / Remote Settings / certificate checks**, and optional features you turn on (Yandex Translate, add-ons, remote filter lists, DNS over HTTPS, WebDAV backup, Mozilla sync).

---

## 2. What Stays on Your Device

Unless you turn on **Mozilla sync** or create a **Backup & restore** snapshot, all browser data stays in Android's private, app-sandboxed storage on your phone:

- **Browsing data (`etched_places.db`, `TabStore`):** Bookmarks, folders, homepage shortcuts, browsing history, open regular tabs, recently closed tabs, profiles, and installed web app / site shortcut records.
- **Site data & cache (GeckoView profile):** Cookies (isolated cross-site by default), site storage, HTTP cache, site permissions, and installed add-ons (`.xpi`).
- **Cached icons & thumbnails:** Site favicons (stored under hashed SHA-256 filenames so raw hostnames are not used in file paths) and regular-tab preview thumbnails.
- **Downloads (`etched_downloads.db`, `DownloadStore`):** Download queue metadata and saved files in your chosen folder. Private-tab downloads and `blob:`/`data:` URLs are not persisted to history.
- **Settings & diagnostics:** App preferences (`etched_settings`), per-site app-link choices, per-site theme colors, and a small local lifecycle log (`etched_diag`, containing only event names and timestamps—never URLs or titles).
- **KeyStore-protected secrets:** Your Backup & restore vault key, WebDAV password (if used), and Mozilla sync tokens/keys (if signed in) are wrapped with non-exportable AES-256-GCM keys in **Android KeyStore**. Other local databases and preferences rely on Android's app sandbox and device encryption rather than a separate app-level database password.
- **Android Backup Disabled:** Etched sets `allowBackup="false"` and excludes all app directories from Android cloud backup and cable/device-to-device transfer.

---

## 3. What Leaves Your Device (and Why)

| Feature | Recipient | When It Connects | Default State |
|---|---|---|---|
| **Websites you visit** | The site & its third-party resources | When you load a page | On (user-initiated) |
| **Live search suggestions** | Your chosen search engine (DuckDuckGo by default) | As you type in the address bar (regular tabs) | **On** (regular tabs); **Off** (private tabs) |
| **In-app update check** | GitHub (`api.github.com`, `github.com`) | On app launch/foreground & manual check (sends `User-Agent: Etched/<version>`) | **On** (omitted in no-updater builds) |
| **On-device translation** | Mozilla Remote Settings | Only when you download/update a language model | Off until you translate / download |
| **Yandex web translation** | Yandex (`translate.yandex.com`) | Only after you explicitly grant consent and choose Yandex | **Off** |
| **Add-ons** | Mozilla Add-ons (`addons.mozilla.org`) | When you tap "Install uBlock Origin", install an `.xpi`, or GeckoView checks add-on updates | Off until you install an add-on |
| **Remote filter lists** | GitHub Raw, OISD, Peter Lowe, or your custom HTTPS URL | Only when you enable/refresh a remote filter list in Etched Shield (bundled EasyList/EasyPrivacy are local) | **Off** (bundled lists are local) |
| **DNS over HTTPS (DoH)** | Cloudflare, Quad9, NextDNS, Mullvad, AdGuard, or custom HTTPS URL | Every DNS lookup when enabled | **Off** (uses system/network DNS) |
| **Favicons & web app icons** | The website's own HTTPS origin | When loading a site (no cookies, Auth, or Referer) or adding a site to Home screen | On (direct to site origin) |
| **Backup & restore — Local folder** | None by Etched | Etched writes versioned encrypted backup files when you tap Back up now (or on an optional daily/weekly schedule); any network transfer is handled by your chosen sync app | **Off** |
| **Backup & restore — WebDAV** | Your configured HTTPS WebDAV server | Only when you tap Back up now, restore, or enable an optional daily/weekly schedule | **Off** |
| **Mozilla sync (Unofficial)** | Mozilla Accounts & Firefox Sync servers (`accounts.firefox.com`, `api.accounts.firefox.com`, `oauth.accounts.firefox.com`, `token.services.mozilla.com`, assigned Sync storage node) | Only when you sign in and sync (the only live sync in Etched) | **Off** |
| **GeckoView background services** | Mozilla / Safe Browsing / Certificate Authorities | Safe Browsing list/phishing checks, Remote Settings (ETP lists, blocklists), TLS OCSP/CRLite | Active in GeckoView Lite |

### Built-in Privacy Defaults
- **Tracking Protection:** `Standard` (blocks common trackers) with `network.prefetch-next` and `network.predictor.enabled` disabled.
- **Third-party cookies:** Cross-site cookies are isolated (`ISOLATE_CROSS_SITE`).
- **HTTPS-Only mode & Global Privacy Control (GPC):** **Off** by default; you can turn both on in **Settings → Privacy & security**.

---

## 4. Private Tabs & Profiles (and Their Limits)

- **Private tabs:** Keep browsing history, cookies, site storage, favicons, thumbnails, and downloads out of persistent storage and clear them when closed. Autofill is completely blocked in private tabs, remote search suggestions are off by default, and **Open links in apps** always asks before leaving the browser.
- **What Private tabs do NOT hide:** Your ISP, network operator, DNS resolver, and the websites you visit still see your IP address and traffic. Files you download remain on your device.
- **Profiles:** Each profile has isolated cookies, site storage, history, bookmarks, shortcuts, open/recently closed tabs, site permissions, and per-site app-link choices. **Limit:** Installed WebExtensions (add-ons) are **shared globally** across all profiles in the underlying GeckoView runtime (private tabs still require per-extension permission).

---

## 5. Backup Encryption & Live Sync

- **Backup & restore (Local folder & WebDAV):** Versioned, timestamped snapshots are compressed and encrypted on your device using **AES-256-GCM** with per-chunk subkeys derived from your passphrase via **PBKDF2-HMAC-SHA256 (600,000 iterations)** and **HKDF-SHA256**. Backups include profiles, bookmarks, folders, shortcuts, history, spaces, non-private open/closed tabs, settings, site permissions, translation rules, web apps/site shortcuts, and your AMO add-ons list. **Private tabs, cookies, logins, passwords, page form data, Mozilla account tokens, and encryption keys are never backed up.** Backups are manual by default (with an optional daily/weekly schedule) and keep the last `N` snapshots, pruning older ones only after a new backup is verified. Restoring validates the file before previewing, saves an automatic local safety snapshot first, and pauses Mozilla sync writes until you review and re-enable them.
- **Mozilla sync (Unofficial, opt-in):** The only live sync in Etched. Uses Mozilla's end-to-end encrypted Firefox Sync protocol and an isolated `accounts.firefox.com` WebView sign-in page (Etched never reads or stores your password). Session tokens, account keys, and Send Tab state are encrypted with non-exportable AES-256-GCM keys in Android KeyStore. Remote writes default to **Off** (read-only preview first), a local backup is created before importing, private tabs are never synced, and signing out wipes local tokens, keys, caches, and isolated sign-in session data. It is unofficial and may stop working if upstream services change.

---

## 6. Autofill, Passkeys, & External Apps

- **System Autofill:** In regular tabs, Etched forwards form field structure to your chosen Android autofill service (such as Proton Pass or Google Password Manager). Autofill is disabled in private tabs and external link previews.
- **Passkeys (Credential Manager):** On Android 14+, website passkey requests and the website's origin are passed through Android Credential Manager (and Google Play Services FIDO2 where applicable) to your chosen credential provider.
- **App Links:** Depending on **Settings → Tabs & startup → Open links in apps** (`Ask` by default, `Always`, or `Never`), tapping a supported link can hand that URL to an installed app. Sign-in/OAuth flows and typed URLs stay in Etched.

---

## 7. Android Permissions Used

- `INTERNET` & `ACCESS_NETWORK_STATE`: Load web pages and opt-in network features.
- `CREDENTIAL_MANAGER_SET_ORIGIN` & `CREDENTIAL_MANAGER_QUERY_CANDIDATE_CREDENTIALS`: Allow websites to use passkeys via Android Credential Manager.
- `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MEDIA_PLAYBACK`, `FOREGROUND_SERVICE_DATA_SYNC`, `WAKE_LOCK`: Keep media playback and file downloads running reliably.
- `POST_NOTIFICATIONS`: Show download progress and media controls.
- `MODIFY_AUDIO_SETTINGS`: Audio focus and routing inside GeckoView.
- `REQUEST_INSTALL_PACKAGES`: Only in builds with the GitHub in-app updater enabled (`-Petched.updaterEnabled=true`), to install verified APK updates you approve.
- **Runtime site permissions** (Location, Camera, Microphone, Site Notifications): Denied unless you explicitly grant them for a site.

---

## 8. How to Control or Delete Your Data

- **Turn off live search suggestions:** **Settings → Search** → toggle off **Search suggestions** / **Remote suggestions**.
- **Turn off automatic update checks:** **Settings → About → Update settings** → toggle off **Auto-check for updates** and **Notify on launch**.
- **Enable stronger defaults:** **Settings → Privacy & security** → turn on **HTTPS-Only mode**, **Global Privacy Control**, **Strict** Tracking Protection, or **DNS over HTTPS**.
- **Delete browsing data:** **Settings → Privacy & security → Clear browsing data** (clear history, cookies/site data, cache, or all).
- **Delete a profile or all app data:** Delete a profile in **Settings → Profiles** (wipes its tabs, storage, permissions, and places data), or uninstall Etched / clear app storage in Android Settings to remove everything.
- **Delete remote backup data:** Disconnect a destination and choose **Delete remote backups** in **Settings → Backup & restore** (for Local folder or WebDAV).

---

## 9. Third-Party Privacy Policies

When you use third-party services through Etched, their privacy policies apply:

- **Mozilla (GeckoView, Add-ons, Translation models):** <https://www.mozilla.org/privacy/firefox/>
- **DuckDuckGo:** <https://duckduckgo.com/privacy>
- **Google:** <https://policies.google.com/privacy>
- **Brave Search:** <https://brave.com/privacy/browser/>
- **Startpage:** <https://www.startpage.com/en/privacy-policy/>
- **Kagi:** <https://kagi.com/privacy>
- **Ecosia:** <https://www.ecosia.org/privacy>
- **Yandex Translate:** <https://yandex.com/legal/confidential/>
- **GitHub (Updater):** <https://docs.github.com/site-policy/privacy-policies/github-general-privacy-statement>
- **Cloudflare 1.1.1.1:** <https://developers.cloudflare.com/1.1.1.1/privacy/public-dns-resolver/>
- **Quad9:** <https://www.quad9.net/service/privacy/>
- **NextDNS:** <https://nextdns.io/privacy>
- **Mullvad:** <https://mullvad.net/en/help/privacy-policy/>
- **AdGuard DNS:** <https://adguard-dns.io/en/privacy.html>

---

## 10. Children's Privacy

Etched is a general-audience web browser and does not knowingly collect personal information from children.

## 11. Changes to This Policy

We may update this Privacy Policy as Etched's features change. Material changes will be published in `PRIVACY.md` in the repository with an updated effective date.
