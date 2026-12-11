# Etched

A Material You frosted-glass Android browser UI and patch layer built on **Aerium core** (Chromium `160.0.8195.35` with Chrome Web Store & Manifest V2 extension support).

- **Application ID:** `com.etched.browser`
- **License:** `GPL-3.0-only` (see [LICENSE](LICENSE) and [LICENSES.md](LICENSES.md))
- **Architecture & Blueprint:** [docs/etched_blueprint.md](docs/etched_blueprint.md)
- **Decisions:** [docs/decisions.md](docs/decisions.md)

## Repository Layout

```text
etched/
├── engine/                 # Contract read by aerium-browser-core/build.sh (AERIUM_UI_DIR)
│   ├── args.gn             # Package ID + aerium_ui_java overrides
│   ├── apply.sh            # Copies ui/, api-ext/, engine/bridge/ and applies engine/patches/
│   ├── refresh.sh          # Resumed-stage sync & patch refresh
│   ├── core.pin            # Pinned Aerium core commit & Chromium version
│   ├── bridge/             # @ServiceImpl(UiProvider.class) shim (EtchedUiService)
│   └── patches/            # Etched Chromium patches
├── api-ext/                # Additive gap-list interfaces (Zoom, Find, Night Shade, Share, Archive)
├── ui/                     # Pure Java Android Views design system + all 7 Slot surfaces
└── harness/                # Standalone Gradle debug app + FakeAeriumCore for fast UI iteration
```

## Local Development (Harness & Unit Tests)

Run unit tests and build the standalone harness APK (throttled to 2 workers):

```bash
nice -n 15 ionice -c 3 gradle :ui:testDebugUnitTest :harness:assembleDebug \
  --max-workers=2 --no-daemon -Dorg.gradle.jvmargs="-Xmx2g"
```

Install on a connected device/emulator:

```bash
adb install -r harness/build/outputs/apk/debug/harness-debug.apk
```
