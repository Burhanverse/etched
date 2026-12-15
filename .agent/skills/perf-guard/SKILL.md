---
name: perf-guard
description: Use when changing startup, scrolling, animations, backdrop blur, tab restore, or benchmarking release smoothness.
---

# Performance Guard

## Checklist
1. **Main thread UI-only:** Run disk, SQLite, JSON, and bitmap scaling on `BgExecutors.io` (`StrictMode` active in debug).
2. **Startup order:** Paint shell first; start `GeckoEngine` after first frame (`OnPreDrawListener`); install built-in extensions lazily on idle.
3. **Lazy tab restore:** Open only the selected tab on cold start; restore others on selection.
4. **Hot-path discipline:** Zero allocations, layout changes, or logging inside `onDraw` or `ScrollDelegate.onScrollChanged`.
5. **Pre-warming & Overlays:** Keep heavy overlay/icon pre-warming after first frame; overlay open must never block on blur and stacked overlays must not re-blur an already blurred backdrop. Judge smoothness only on `:app:assembleRelease`.
6. **Jank gate:** Never regress janky frames > `1.5x` vs latest `docs/perf-log.md` baseline.

## Commands
```bash
JAVA_HOME=/home/aqua/.sdkman/candidates/java/21.0.6-tem nice -n 15 ionice -c 3 ./gradlew :app:assembleRelease --max-workers=2 --no-daemon -Dorg.gradle.jvmargs="-Xmx2g"
bash scripts/guard/perf.sh
```

## Done When
- `check-ui.sh` (`UI-HOT-ALLOC`, `UI-LAYOUT-ANIM`) passes.
- `perf.sh` passes on release build (jank <= 1.5x `docs/perf-log.md`).
