---
name: media-pip
description: Use when changing Picture-in-Picture, in-app floating video, background media playback, or the etched_media extension.
---

# Media & Picture-in-Picture Invariants

## Checklist
1. **Single renderer:** Keep one `GeckoView` + `GeckoSession` + `SurfaceView` through inline -> in-app PiP -> Android PiP -> return and Overview -> mini -> expanded; never use `TextureView` or remove/re-add `GeckoView`.
2. **Identity & scope:** Bind callbacks to `(tab+profile, session+view, navigationGeneration)` via `MediaIdentityRules`; ignore stale/replaced/private callbacks. Leave webpage fullscreen unhandled by custom shell overlays/gestures.
3. **Privacy boundary:** Private tabs never create in-app PiP, Android PiP, `MediaPlaybackService`, notification, or persisted media state.
4. **In-app PiP -> System PiP flow:** Clicking PiP on the floating `MediaMiniPlayer` pill enters draggable corner-snapping in-app PiP (`isInAppPip`); minimizing the app then transitions into Android System PiP via `PipRules` (active selected regular tab, in-app PiP active, playing, `videoTrackCount > 0`, non-zero size, `[1/2.39..2.39]` aspect clamp, API 35 auto-enter vs API <=34 explicit `onUserLeaveHint`, 2s play retry / 5s keep-alive).
5. **Top-frame video layout (`etched_media`):** Keep `"all_frames": false` and top-frame guard; emit `pip_video_meta` for inline `<video>` elements and validate `requestId` + session `nonce` + `navigationGeneration` via `VideoLayoutProtocolTracker`.
6. **Return restoration gate:** Cover first -> `CompositorController.onPipModeChanged(false)` once -> layout ready -> video restore ack -> `capturePixels()` readback + immediate recycle -> host draw, with 2s `PipRestorationGate` deadline.
7. **Mini-player chrome:** Use `MiniPlayerRules`, glass surfaces (`UI-OUTLINE` / `UI-COLOR` clean), Solar icons only, transform/alpha motion only.
8. **Background service:** `MediaPlaybackService` + `MediaCommandGateway` publish bounded memory-only snapshots, expose seek only on finite duration, validate captured owners on every command, let explicit PiP override & conditionally restore background owner, and clear all state + stop engine playback on `onTaskRemoved`.

## Commands
```bash
bash scripts/guard/check-all.sh
nice -n 15 ionice -c 3 ./gradlew :engine-api:test :browser:testDebugUnitTest :core-ui:testDebugUnitTest :app:assembleRelease --max-workers=2 --no-daemon -Dorg.gradle.jvmargs="-Xmx2g"
```

## Done When
- `MediaIdentityRulesTest`, `PipRulesTest`, `PipRestorationGateTest`, `MiniPlayerAndGestureRulesTest`, `VideoLayoutBridgeTest`, `EtchedBoundaryTest`, and `check-all.sh` pass.
- `docs/FEATURES.md`, `docs/ROADMAP.md`, `docs/api-notes.md`, and `docs/manual-test.md` are in sync.
