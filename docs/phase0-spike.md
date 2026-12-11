# Phase 0 Feasibility Spike Tracker

Pinned core: `aerium-browser/aerium-browser-core` @ `295b607ca14f74e02abff1947b2017429c02a9bb` (Chromium `160.0.8195.35`).
Fork: `burhancodes/aerium-browser-core` (branch `etched-ci`).

## Spike Results (Fill After Run)

| ID | Check | Status | Result / Notes |
|---|---|---|---|
| **U1** | UI stack inside Chromium GN | **Final** | Plain Android Views (pure Java 17; zero Compose, zero `org.chromium.*` in `ui/`). |
| **U4** | CI build on fork (`etched-core-spike.yml`) | Pending | `run_id`: `<id>` · `start_utc`: `<utc>` · `per_job_min`: `<list>` · `total_wall_min`: `<min>` · `resume_worked`: `<y/n>` · `disk_issues`: `<none/notes>` · `apk_size`: `<MB>` |
| **U5** | APK & `ServiceLoader` verification (`verify-apk.sh`) | Pending | `result`: `<PASS/FAIL>` · `cert_sha256`: `<hex>` · `EtchedUiProvider`: `<y/n>` · `ServiceImpl/R8`: `<y/n>` |
| **U2** | Floating pill overlay without viewport relayout | Pending | See [u2-pill-plan.md](u2-pill-plan.md). |
| **U3** | Live-web backdrop blur vs solid fallback | Pending | Device fps / fallback notes: `<notes>` |
| **U6** | Chromium stable bump patch refresh cost | Pending | Rebase conflict count: `<count>` |

## Manual Commands

1. Trigger stock core U4 spike on `burhancodes/aerium-browser-core` (`etched-ci`):
```bash
gh workflow run etched-core-spike.yml \
  --repo burhancodes/aerium-browser-core \
  --ref etched-ci \
  -f mode=core-only -f arch=arm64 -f fresh=true
```

2. Check run status & per-job durations:
```bash
./scripts/spike-status.sh <run-id> burhancodes/aerium-browser-core
```

3. Verify downloaded APK (U5):
```bash
./scripts/verify-apk.sh <path-to-apk>
```
