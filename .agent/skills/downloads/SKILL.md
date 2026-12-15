---
name: downloads
description: Invariants for the native Etched download manager (ported/adapted from ClintGecko, GPL-3.0). Load before touching downloads, Gecko routing, notifications, or the Downloads UI.
---

# Downloads

## Invariants
1. **One pipeline:** `onExternalResponse` and long-press link/image actions both enter `DownloadManager.handleExternal` (duplicate check → glass confirm unless auto-start). `.xpi` responses go to extension install, never downloads.
2. **Inline drain:** `blob:`/`data:` (and status-0 with body) bodies are drained to a private cache temp *before* any sheet; the engine stream is never held open while prompting. Plain HTTP(S): close the Gecko body and re-fetch through the segmented engine.
3. **Transport:** `GeckoWebExecutor` is the only HTTP transport (`engine-gecko` only). Initiate `fetch()` on the main thread and bound every fetch (probe ~20s, transfers ~30s) — IO-thread fetches crash Gecko natively and unbounded fetches can stall forever (DL-02/DL-10). Private flag = owning session's private-mode at callback time. Never persist or log `Cookie`/`Authorization` headers; `WebResponse` has no method field, so POST results are indistinguishable from GET (see `docs/api-notes.md` §17).
4. **Length honesty:** received bytes ≠ declared length on unencoded responses ⇒ delete and fail; never publish partials. Resume only with 206 + matching `Content-Range` + strong validator (`ETag` non-weak or `Last-Modified`); otherwise clean restart.
5. **Storage:** single-stream → pending MediaStore item (`IS_PENDING`); segmented → app-private `.part` at offsets, FINALIZING commit, then delete `.part`. Checkpoint partMap/offsets ~1/sec via a single-thread FIFO writer (never disk IO on the main thread, DL-03), never per buffer. Terminal cancel/fail/delete must delete the `.part` and every tracked pending URI (DL-05/DL-09). Free-space check + stale `.part` sweep on lazy init.
6. **Privacy:** private-tab downloads are memory-only (no DB row), purged when the private session closes, masked notifications (`VISIBILITY_SECRET`, "Downloading file"), never resumable after process death. No download DB/channel/service setup before first frame; init lazily.
7. **Lifecycle:** idempotent transitions, stale callbacks rejected by id + generation. Explicit tab close cancels transfers; lazy eviction must not release a session with an active inline drain (`hasActiveInlineDrain`).
8. **Background:** dataSync FGS while active with API 35 `onTimeout` (pause + checkpoint + stopSelf); API 34+ user-initiated job for long segmented transfers. One rate-limited notification queue; actions Pause/Resume/Cancel; tap opens Downloads (or the file on completion). `POST_NOTIFICATIONS` only on first download. APKs open via installer; never auto-open anything.
9. **UI:** Etched UI is Compose + glass kit (not Views, despite older briefs). Confirm/duplicate/options must use `EtchedOverlayKit`, be registered in `OverlayRegistry`, zero outlines, Solar icons, transform/alpha motion, 48dp targets. Host sheet/dialog overlays in the shell's full-screen overlay slot — `fillMaxSize` overlays rendered inside scrollable drawer content land off-screen (DL-15).

## Commands
```bash
bash scripts/guard/check-all.sh
nice -n 15 ionice -c 3 ./gradlew :browser:testDebugUnitTest :app:assembleRelease --max-workers=2 --no-daemon -Dorg.gradle.jvmargs="-Xmx2g"
```

## Done when
- Unit tests + guards pass; manual matrix in `docs/manual-test.md` (Downloads section) checked on device for unverified paths.
