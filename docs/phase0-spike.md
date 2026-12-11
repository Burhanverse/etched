# Phase 0 Feasibility Spike Tracker

Pinned core: `aerium-browser/aerium-browser-core` @ `295b607ca14f74e02abff1947b2017429c02a9bb` (Chromium `160.0.8195.35`).
Fork: `burhancodes/aerium-browser-core` (branch `etched-ci`).

| ID | Unknown | Status | Notes / Verification |
|---|---|---|---|
| U1 | UI stack inside Chromium GN | **Resolved (Views)** | Settled on pure Java Android Views (`ui/` has zero Compose/AppCompat/Material deps and zero `org.chromium.*` imports). |
| U2 | Floating overlay over web viewport without relayout | **Open** | Phase 0/6 Chromium patch spike on `CompositorViewHolder` / browser controls layout. |
| U3 | Live-web backdrop blur vs fallback | **Open** | `GlassSurface` implements translucent tint + rim and solid `surfaceContainerHigh` (92%) fallback (RULE-07). Measure device fps in Phase 0. |
| U4 | Free-runner CI build on our fork | **Ready to run** | `burhancodes/aerium-browser-core` (`etched-ci`) has `etched-core-spike.yml` and parameterized `build.sh`. |
| U5 | `ServiceLoaderUtil` + R8 survival | **Wired** | `EtchedUiService` in `engine/bridge/` carries `@ServiceImpl(UiProvider.class)` and `build.sh` checks `AERIUM_EXPECTED_PROVIDER`. |
| U6 | Chromium bump patch refresh cost | **Open** | Verified `engine/refresh.sh` delegates to core's `refresh.py`. |

## Running the Phase 0 U4 CI Spike
Trigger the stock core spike on `burhancodes/aerium-browser-core` (`etched-ci` branch) manually via GitHub CLI:

```bash
gh workflow run etched-core-spike.yml \
  --repo burhancodes/aerium-browser-core \
  --ref etched-ci \
  -f mode=core-only \
  -f arch=arm64 \
  -f fresh=true
```

Once `Burhanverse/etched` is pushed to GitHub, run with Etched UI wired in:

```bash
gh workflow run etched-core-spike.yml \
  --repo burhancodes/aerium-browser-core \
  --ref etched-ci \
  -f mode=etched-ui \
  -f ui_repo=Burhanverse/etched \
  -f ui_ref=main \
  -f arch=arm64 \
  -f fresh=true
```
