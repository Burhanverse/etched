# Etched

A frosted-glass, Material You Android browser built on Mozilla GeckoView.

## Screenshots

| Command Sheet | Settings | Appearance |
| :---: | :---: | :---: |
| ![Command Sheet](docs/screens/menu-rose-light.png) | ![Settings](docs/screens/settings-main.png) | ![Appearance](docs/screens/settings-appearance.png) |

## Overview

- **Engine:** Pinned **GeckoView 162** Lite (`arm64-v8a`) with WebExtensions (`uBlock Origin` / `.xpi`), Tracking Protection, and HTTPS-Only mode.
- **Fast Reopen & Sessions:** Lazy tab restoration, 6-second Tier 1 Undo, and persistent Tier 2 closed-tab history (`SessionState`).
- **UI:** Frosted translucent glass over `RenderEffect` snapshot blur, Material You dynamic color roles, and Solar icons.

## Build & Test

Run unit tests (`ContrastTest`, `EtchedBoundaryTest`, `TabStoreTest`, `UrlParserTest`):

```bash
nice -n 15 ionice -c 3 ./gradlew :engine-api:test :browser:testDebugUnitTest :core-ui:testDebugUnitTest --max-workers=2 --no-daemon -Dorg.gradle.jvmargs="-Xmx2g"
```

Build and install the release APK (`com.etched.browser`):

```bash
nice -n 15 ionice -c 3 ./gradlew :app:assembleRelease --max-workers=2 --no-daemon -Dorg.gradle.jvmargs="-Xmx2g"
adb install -r app/build/outputs/apk/release/app-release.apk
```

Build the standalone UI harness (includes live Rose/Teal/Violet × Light/Dark switcher):

```bash
nice -n 15 ionice -c 3 ./gradlew :harness:assembleDebug --max-workers=2 --no-daemon -Dorg.gradle.jvmargs="-Xmx2g"
```

## Status

- Feature inventory: [docs/FEATURES.md](docs/FEATURES.md)
- Roadmap & placeholders: [docs/ROADMAP.md](docs/ROADMAP.md)

## License & Credits

- **Etched:** `GPL-3.0-only` ([LICENSE](LICENSE))
- **Mozilla GeckoView:** `MPL-2.0` ([LICENSES.md](LICENSES.md))
- **Solar Icons (`BoldDuotone` & `Linear`):** `CC BY 4.0` by 480 Design ([LICENSES.md](LICENSES.md))
