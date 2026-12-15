---
name: add-feature
description: Use when implementing a new feature, settings page, menu tile, built-in extension, engine API, or overlay surface in Etched.
---

# Add Feature

## Order Rule
Implement in order: **missing features (no UI) first → partial features → placeholders**.

## Checklist
1. Pick or add an `RM-XX` ID in `docs/ROADMAP.md`.
2. Plan target module (`engine-api` → `engine-gecko` / `browser` → `core-ui` → `app`) and update required registries per [registries.md](references/registries.md). Any new overlay surface MUST use `EtchedOverlayKit`, register in `OverlayRegistry`, and add a `GlassAuditScreen` entry.
3. Implement the smallest vertical slice; never leave a visible stub without `// PLACEHOLDER(RM-XX)`.
4. Add unit/characterization tests (including `BrowserSettingsStoreTest` if adding a setting).
5. Sync `docs/FEATURES.md`, `docs/ROADMAP.md`, `docs/manual-test.md`, and `docs/api-notes.md` (if touching GeckoView) in the same commit.

## Commands
```bash
bash scripts/guard/check-all.sh
nice -n 15 ionice -c 3 ./gradlew :app:assembleRelease --max-workers=2 --no-daemon -Dorg.gradle.jvmargs="-Xmx2g"
```

## Done When
- `scripts/guard/check-all.sh` passes and `:app:assembleRelease` builds.
- Registry tests (`FeatureRegistryTest`, `BuiltInExtensionsTest`) pass.
- Docs (`FEATURES.md`, `ROADMAP.md`, `manual-test.md`) match code.
