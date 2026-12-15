---
name: release-and-docs
description: Use when preparing a release build, bumping versions, syncing licenses/changelog, or verifying documentation hygiene.
---

# Release and Docs

## Checklist
1. Bump `versionCode` / `versionName` in `app/build.gradle.kts` and update `core-ui/src/main/assets/CHANGELOG.txt` (latest first).
2. Sync `LICENSES.md` and `core-ui/src/main/assets/LICENSES.txt` for any added dependency/asset; keep GeckoView (`MPL-2.0`) and Solar Icons (`CC BY 4.0`) in About.
3. Keep `README.md` minimal (<= 60 lines) and avoid duplicating content across docs.
4. Sync `docs/FEATURES.md`, `docs/ROADMAP.md`, and `docs/manual-test.md` with actual code/device evidence.
5. Build signed `:app:assembleRelease`, run `scripts/guard/check-all.sh --device`, and complete `docs/manual-test.md`.

## Commands
```bash
bash scripts/guard/check-docs.sh
bash scripts/guard/check-all.sh --device
JAVA_HOME=/home/aqua/.sdkman/candidates/java/21.0.6-tem nice -n 15 ionice -c 3 ./gradlew :app:assembleRelease --max-workers=2 --no-daemon -Dorg.gradle.jvmargs="-Xmx2g"
```

## Done When
- `check-all.sh` passes, signed release APK builds, and `docs/manual-test.md` results are recorded.
