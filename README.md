# Etched

A frosted-glass, Material You Android browser built on Mozilla GeckoView. Zero telemetry, zero analytics, and zero sponsored content.

## Download

Get the latest signed `arm64-v8a` APK (Android 12+ / API 31+) from [GitHub Releases](https://github.com/Burhanverse/etched/releases/latest). Etched includes an in-app updater with SHA-256 and signature verification.

## Features

- **Engine & Extensions:** Built on **GeckoView 162** Lite (`arm64-v8a`) with Firefox Add-ons (`.xpi` / `uBlock Origin`), extension page support, and per-tab Desktop mode.
- **Privacy:** Etched Shield (EasyList / EasyPrivacy + Tracking Protection), HTTPS-Only mode, private browsing, and local-only data storage.
- **Frosted Glass & Adaptive UI:** Translucent frosted surfaces with `RenderEffect` blur, Material You dynamic colors, live page-color theming for status bar and accents, Solar icons, and an adaptive floating/docked bottom bar.
- **Tabs & Sessions:** Cover, Grid, List, and Stack tab switchers with single-tap style switching, one-tab Cover swipes, lazy tab restoration, undo close, and persistent closed-tab history.
- **Browsing Tools:** On-device page translation (with optional Yandex Translate), find-in-page bar above the keyboard, site icons in the address bar, live search suggestions with quick engine switching, pull-to-refresh, reader view, and customizable homepage shortcuts.
- **Downloads & Media:** Native download manager with pause, resume, and progress notifications, plus Picture-in-Picture and optional background media playback.

## Architecture

Six Gradle modules: `:engine-api` (engine contracts), `:engine-gecko` (GeckoView implementation), `:browser` (tabs, downloads, translation, updater, storage, offline folder sync), `:sync-online` (isolated WebDAV sync backend using `dav4jvm` and Ktor OkHttp), `:core-ui` (Compose glass UI & screens), and `:app` (Android entry point).

## Build & Test

Requires Android SDK (`compileSdk 37`, `minSdk 31`) and JDK 21.

Run unit tests:

```bash
nice -n 15 ionice -c 3 ./gradlew :engine-api:test :browser:testDebugUnitTest :core-ui:testDebugUnitTest --max-workers=2 --no-daemon -Dorg.gradle.jvmargs="-Xmx2g"
```

Build and install the release APK (`com.etched.browser`):

```bash
nice -n 15 ionice -c 3 ./gradlew :app:assembleRelease --max-workers=2 --no-daemon -Dorg.gradle.jvmargs="-Xmx2g"
adb install -r app/build/outputs/apk/release/app-release.apk
```

For store or F-Droid builds without the self-updater, pass `-Petched.updaterEnabled=false`. Release signing keys can be configured via a git-ignored `local.properties` (`keystore.path`, `keystore.password`, `key.alias`, `key.password`).

## Self-Hosting WebDAV Sync

In **Settings → Sync**, choose **Folder** (Syncthing, Nextcloud app, SD card) or **WebDAV** (direct HTTPS). Etched encrypts all sync data end-to-end on the device before upload, using the same vault format for both modes.

### Option A: `dufs` behind a TLS reverse proxy (Caddy)

Run `sigoden/dufs` on an internal Docker network (default port `5000`) with `-A` and read-write auth (`-a user:pass@/:rw`):

```yaml
services:
  dufs:
    image: sigoden/dufs:latest
    command: /data -A -a syncuser:CHANGE_ME@/:rw -p 5000
    volumes:
      - ./data:/data
  caddy:
    image: caddy:latest
    ports: ["80:80", "443:443"]
    volumes: ["./Caddyfile:/etc/caddy/Caddyfile:ro", "caddy_data:/data"]
```

`Caddyfile`:

```caddyfile
sync.example.com {
    reverse_proxy dufs:5000 {
        header_up X-Forwarded-Proto {scheme}
    }
}
```

Enter `https://sync.example.com/` in Etched's WebDAV setup.

### Option B: Nextcloud behind a TLS reverse proxy

1. Set `'overwriteprotocol' => 'https'` and your proxy's IP/subnet in `'trusted_proxies'` in Nextcloud's `config/config.php`.
2. In Nextcloud **Personal settings → Security → App passwords**, create a dedicated app password for Etched (recommended over your main password, especially with 2FA).
3. Use your WebDAV URL: `https://cloud.example.com/remote.php/dav/files/USERNAME/` (or a dedicated subfolder such as `.../EtchedSync/`).

## Privacy & Legal

- **Privacy Policy:** [PRIVACY.md](PRIVACY.md)
- **Terms of Use:** [TERMS.md](TERMS.md)
- **Etched License:** `GPL-3.0-only` ([LICENSE](LICENSE))
- **Mozilla GeckoView:** `MPL-2.0` ([LICENSES.md](LICENSES.md)) — Etched is built on GeckoView and is not affiliated with Mozilla.
- **Solar Icons (`BoldDuotone`, `Outline`, `Broken`, `Linear`):** `CC BY 4.0` by 480 Design ([LICENSES.md](LICENSES.md))
- **Additional attributions:** Haze, AndroidX, EasyList/EasyPrivacy, and GPL-3.0 adapted components are listed in [LICENSES.md](LICENSES.md).
