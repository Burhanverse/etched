# Agent Instructions — Etched

Read [.agent/rules/repo-rules.md](.agent/rules/repo-rules.md) before any edit. Always test `:app` (never build or use `:harness`).
Run `bash scripts/guard/check-all.sh` before every commit.

## Skill Index (load matching `.agent/skills/<name>/SKILL.md`)
- `regression-guard` — before editing **any** existing code or shared component
- `add-feature` — implementing new features, settings, tiles, extensions, or engine APIs
- `ui-consistency` — Compose UI, theme roles, frosted glass, Solar icons, motion, a11y
- `glass-overlays` — dialogs, sheets, anchored menus, snackbars, tooltips, GeckoView prompts
- `media-pip` — fullscreen video, PiP, in-app mini-player, `MediaPlaybackService`, `etched_media`
- `safe-area` — window insets, edge-to-edge, status-bar backdrop, GeckoView margins/dynamic-toolbar, IME, pill reservation
- `downloads` — native download manager, Gecko routing/drain, services, notifications, Downloads UI
- `perf-guard` — startup, scrolling, hot paths, blur, `perf.sh` / `gfxinfo`
- `geckoview-api-check` — before using/changing any `org.mozilla.geckoview` API
- `repo-structure` — adding modules, packages, registries, or moving files
- `release-and-docs` — version bumps, changelog, licenses, release APK, doc sync

Build & test (throttled):
```bash
nice -n 15 ionice -c 3 ./gradlew :engine-api:test :browser:testDebugUnitTest :core-ui:testDebugUnitTest :app:assembleRelease --max-workers=2 --no-daemon -Dorg.gradle.jvmargs="-Xmx2g"
```
