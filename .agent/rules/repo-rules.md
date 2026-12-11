# Etched Repository Rules

These rules are mandatory for all changes in the Etched repository.

1. **RULE-01 Minimal diff against core.** Never edit files under `aerium-browser-core` directly except in a pinned fork (`Burhanverse/aerium-browser-core`) for CI plumbing. All Chromium changes live in `engine/patches/`, one feature per patch.
2. **RULE-02 No APK patching.** No `apktool` or `smali`. Everything compiles through the Chromium GN build.
3. **RULE-03 UI boundary.** `ui/` may import only Android framework classes, `androidx.annotation.*`, `com.aeriumbrowser.android.api.*`, and `com.etched.browser.apiext.*`. It must **never** import `org.chromium.*`. Chromium internals are touched only in `engine/patches/` and `engine/bridge/`.
4. **RULE-04 Bloat stripping.** No sponsored content, promos, telemetry beyond opt-in crash reports, AI wrappers (*Browse for Me*, *Pinch to Summarize*, etc.), or crypto/wallet features.
5. **RULE-05 Material You + glass.** No hardcoded surface/text colors outside `EtchedTheme` / `ThemeTokens` mapping. Glass overlays use `GlassSurface` (tint 66–78% alpha, 1dp rim of `outlineVariant` at 25% alpha).
6. **RULE-06 Unified icons.** Solar icon geometry only (Bold Duotone primary, Linear compact) via the typed `SolarIcons` registry.
7. **RULE-07 Blur safety.** Never assume the web view is blurrable. Every glass surface must have a solid-tint fallback (`surfaceContainerHigh` at 92% alpha in Classic mode or when blur is unavailable).
8. **RULE-08 Branding.** Never use the Aerium name, logo, "Aerium Guard", or app id `com.aeriumbrowser.android` in Etched UI or manifests. App ID is `com.etched.browser`; say "based on Aerium core" in About. Map core's `aerogel` concept to **Private** in all UI labels.
9. **RULE-09 License.** Etched's UI is linked into a GPL-3.0 combined work: publish Etched source with every release under `GPL-3.0-only`. Record third-party assets in `LICENSES.md`.
10. **RULE-10 Security cadence.** Never be more than 14 days behind Aerium's pinned Chromium stable. Pin core by commit + version in `engine/core.pin`.
11. **RULE-11 Accessibility.** Provide content descriptions, minimum 48dp touch targets, and ≥4.5:1 text contrast with automatic tint strengthening.
12. **RULE-12 CI honesty.** A phase is done only when the CI-built APK installs and the demo works on a real device.
